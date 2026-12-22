// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.terminal.HeaderTarget
import com.mtwabpin.kolahal.terminal.KeyBarKey
import com.mtwabpin.kolahal.terminal.LogAction
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.tty.screens.LogDecode
import com.mtwabpin.kolahal.terminal.tty.screens.ShownLogSource
import com.mtwabpin.kolahal.ui.ActionMenu
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * How home is drawn (`home.style`): [GUI] as text, chips and cards; [TTY] on a strict character
 * grid, like a terminal: home's log page and its parts, but for the ones [TtyParts] leaves to the
 * GUI. The widgets page stays as it is.
 */
internal enum class HomeStyle {
    GUI, TTY;

    companion object {
        /** The style `home.style`'s [value] names; the GUI for anything else. */
        fun of(value: String): HomeStyle = if (value == "tty") TTY else GUI
    }
}

/**
 * Which of home's parts are drawn on the character grid, in either style. Each is set by its own key
 * (`tty.suggestions`, `tty.selector`, `tty.keybar`, `tty.quick-actions`, `tty.menu`): `tty` puts it
 * on the grid; `gui`, the default, draws it with the GUI's own composable. Either way it goes in the
 * place home's style has for it.
 */
@Immutable
internal data class TtyParts(
    val suggestions: Boolean = false,
    val selector: Boolean = false,
    val keyBar: Boolean = false,
    val quickActions: Boolean = false,
    /** The menu a long press opens (on a line, an app or the pinned header), and the `script secret` box. */
    val menu: Boolean = false,
) {
    companion object {
        val NONE = TtyParts()

        /** The parts on the grid, where [value] reads a key's value (`Config.get`). The same in both styles. */
        fun of(value: (ConfigKey<String>) -> String): TtyParts {
            fun grid(key: ConfigKey<String>) = value(key) == "tty"
            return TtyParts(
                suggestions = grid(Keys.TTY_SUGGESTIONS),
                selector = grid(Keys.TTY_SELECTOR),
                keyBar = grid(Keys.TTY_KEYBAR),
                quickActions = grid(Keys.TTY_QUICK_ACTIONS),
                menu = grid(Keys.TTY_MENU),
            )
        }
    }
}

/**
 * Draws home's log in place of the GUI's list: the log, or a search's [results] in its place when
 * there are any. The lists' modifiers come from home's body: [log] (the "log" tag, the selector's
 * fade, pinch to zoom, taps on empty space) and [found] (the fade). [swipes]: what a swipe each way
 * does on a line ([com.mtwabpin.kolahal.terminal.LineSwipes]).
 */
internal typealias LogArea = @Composable (
    results: com.mtwabpin.kolahal.terminal.TerminalViewModel.LogSearch?,
    swipes: com.mtwabpin.kolahal.terminal.LineSwipes,
    log: androidx.compose.ui.Modifier,
    found: androidx.compose.ui.Modifier,
) -> Unit

/**
 * Which long lines are open (`log.fold`), by entry id. It sits above home's body, so a line stays
 * open when it is scrolled away and back, and survives the app being stopped.
 */
@Stable
internal class FoldState(open: Set<Long> = emptySet()) {
    private var ids by mutableStateOf(open)

    fun isOpen(id: Long): Boolean = id in ids

    /** Opens the line [id] if it is folded, and folds it if it is open. */
    fun toggle(id: Long) {
        ids = if (id in ids) ids - id else ids + id
    }

    companion object {
        val Saver: Saver<FoldState, Any> = listSaver(
            save = { it.ids.toList() },
            restore = { FoldState(it.toSet()) },
        )
    }
}

@Composable
internal fun rememberFoldState(): FoldState = rememberSaveable(saver = FoldState.Saver) { FoldState() }

/**
 * What home keeps while it is on screen, whichever body draws it: where the log is scrolled, which
 * lines are open, the prompt's focus, the open long-press menu, and the "Copied" notice after a
 * swipe copy.
 */
@Stable
internal class HomeState(
    val scroll: LogScroll,
    val folds: FoldState,
    private val scope: CoroutineScope,
    /**
     * Puts the on-screen keyboard away and returns once it is gone, or after a short timeout. Does
     * nothing when it is down already. A sheet opens only after it ([open]).
     */
    private val keyboardDown: suspend () -> Unit = {},
) {
    val focus = FocusRequester()

    /** Whether the log's lines animate now: a deleted line fades out, and in again on Undo ([LineMotion]). */
    val motion = LineMotion()

    /**
     * Deletes a line, or brings one back ([change]), with the lines moving: their motion is on first, and the
     * change comes two frames later, once every line on screen has it. A line's file is written fast enough
     * to change the log in the very frame its motion would come otherwise, and the lines would jump.
     */
    fun moveLines(change: () -> Unit) {
        motion.start()
        scope.launch {
            withFrameNanos {}
            withFrameNanos {}
            change()
        }
    }

    /** Whether the prompt has the focus. */
    var promptFocused by mutableStateOf(false)

    /** The long-press menu that is open, if any. */
    var menu by mutableStateOf<ActionMenu?>(null)

    /** Counts the swipes that say what they did ([swiped]). Each one shows its [swipeNote] for [COPIED_MS]. */
    var swipeNotes by mutableIntStateOf(0)

    /** What the last of them did: "Copied", "Starred" or "Unstarred". */
    var swipeNote by mutableStateOf("")

    /** Whether [swipeNote] shows, where Undo shows after a delete. */
    var swipeNoteShown by mutableStateOf(false)

    /** A swipe [did] something that shows no other way: [swipeNote] says so. */
    fun swiped(did: String) {
        swipeNote = did
        swipeNotes++
    }

    /** The sheet [open] is waiting to show: a newer ask cancels it, so the last one wins. */
    private var opening: Job? = null

    /**
     * Opens the sheet [build] makes, once the on-screen keyboard is down ([keyboardDown]). A sheet is
     * a window of its own that takes the focus, and Android hides the keyboard when it does: both
     * moving at once made the sheet and home jump. So the keyboard goes first, then the sheet slides
     * up once. [build] runs while the keyboard goes. A sheet asked for during the wait replaces the
     * earlier ask, so two taps open one sheet. The keyboard stays down when the sheet closes.
     *
     * The menu is set on the main thread: a test's effects run unconfined, so set where [build]
     * ended, the sheet's dialog could be composed on the IO thread, which can't make one.
     */
    fun open(build: suspend () -> ActionMenu) {
        opening?.cancel()
        opening = scope.launch {
            val made = async { build() }
            keyboardDown()
            val shown = made.await()
            withContext(Dispatchers.Main.immediate) { menu = shown }
        }
    }

    /** The sheet [open] waits to show doesn't show: home was left while it waited. */
    fun cancelOpening() {
        opening?.cancel()
        opening = null
    }

    /** Closes the open sheet, and the one [open] waits to show doesn't show. A Home press does this. */
    fun closeSheets() {
        cancelOpening()
        menu = null
    }

    /**
     * Opens a menu titled [title] ([open]). The menu's actions ask the system for an app's shortcuts,
     * so [build] runs off the main thread, and the menu shows when they are ready.
     */
    fun showMenu(
        title: String,
        id: Long?,
        url: String? = null,
        detail: String? = null,
        build: () -> List<LogAction>
    ) {
        open {
            val actions = withContext(Dispatchers.IO) { build() }
            ActionMenu(title, actions, id, url = url, detail = detail)
        }
    }
}

/**
 * Home's [HomeState], with the log's scroll effects ([rememberLogScroll]). [rows] are the log's
 * rows, newest first.
 */
@Composable
internal fun rememberHomeState(
    rows: List<LogRow>,
    jumpTo: Long?,
    onJumpDone: () -> Unit,
    onAtNewest: () -> Unit,
    onLoadOlder: () -> Unit,
    /** The [HomeState]'s keyboardDown. Taken once, so it must read the current keyboard itself. */
    keyboardDown: suspend () -> Unit = {},
): HomeState {
    val scroll = rememberLogScroll(rows, jumpTo, onJumpDone, onAtNewest, onLoadOlder)
    val folds = rememberFoldState()
    val scope = rememberCoroutineScope()
    return remember(scroll, folds, scope) { HomeState(scroll, folds, scope, keyboardDown) }
}

/**
 * Counts a sheet over home as open while this is composed ([TerminalViewModel.sheetShown]). The sheet's
 * window takes the focus from home's, and MainActivity reads the count to tell a Home press then.
 */
@Composable
internal fun SheetShown(vm: TerminalViewModel) {
    DisposableEffect(vm) {
        vm.sheetShown(true)
        onDispose { vm.sheetShown(false) }
    }
}

/**
 * What a card's own full screen window calls while it is open, with what closes it: on home it counts as a
 * sheet and closes on a Home press ([HomeWindow]). Nothing elsewhere: a plugin's page, the editor's reference.
 */
internal val LocalHomeWindow = staticCompositionLocalOf<@Composable (onClose: () -> Unit) -> Unit> { { _ -> } }

/** Counts a window over home as open while this is composed ([SheetShown]), and closes it on a Home press. */
@Composable
internal fun HomeWindow(vm: TerminalViewModel, onClose: () -> Unit) {
    SheetShown(vm)
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(vm) { vm.sheetCloses.drop(1).collect { close() } }
}

/**
 * The calls home's body makes into the view model, one by one, so no body takes the whole view
 * model. [TerminalScreen] makes them once.
 */
@Immutable
internal class HomeCalls(
    val onHeaderTap: (HeaderTarget) -> Unit,
    /** A tap on a header module that runs a command (`header.<module>.tap`). */
    val onHeaderCommand: (String) -> Unit,
    val onProfileTap: (Profile) -> Unit,
    val onGesture: (ConfigKey.Text) -> Unit,
    val onMediaToggle: () -> Unit,
    val onMediaNext: () -> Unit,
    val onPinTap: (String) -> Unit,
    val onPinLongPress: (String) -> Unit,
    val onMediaLongPress: (NowPlaying) -> Unit,
    val onRefreshPinned: () -> Unit,
    val apps: (LogEntry) -> List<AppEntry>,
    val onTap: (LogEntry) -> Unit,
    val onLineLongPress: (LogEntry) -> Unit,
    val onShowInLog: (LogEntry) -> Unit,
    val onAppTap: (AppEntry) -> Unit,
    val onAppLongPress: (AppEntry) -> Unit,
    /** A swipe on a line that does what `log.swipe-left` or `log.swipe-right` sets. */
    val onSwipe: (LogEntry, com.mtwabpin.kolahal.terminal.LineSwipe) -> Unit,
    /** Whether that swipe does something on the line ([com.mtwabpin.kolahal.terminal.TerminalViewModel.swipeDoes]). */
    val swipeDoes: (LogEntry, com.mtwabpin.kolahal.terminal.LineSwipe) -> Boolean,
    val onAction: (LogEntry, Int) -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onLogWidth: (Int) -> Unit,
    val onSelectorArea: (Rect) -> Unit,
    val onShowHidden: () -> Unit,
    val onClearFilter: () -> Unit,
    val onUndo: () -> Unit,
    val onRefreshIsHome: () -> Unit,
    val onKeyBar: (KeyBarKey) -> Unit,
    val onInsert: (String) -> Unit,
    val onSaveFontSize: (Int) -> Unit,
    /** Puts the focus in the prompt and brings up the keyboard. */
    val onFocusPrompt: () -> Unit,
    /** The tty home's log says here which lines show, for the screen that takes them over (`decode`). Null in a preview. */
    val shownLog: ShownLogSource? = null,
    /** `decode` in the gui style, where the log draws the effect itself. Null in a preview. */
    val logDecode: LogDecode? = null,
)
