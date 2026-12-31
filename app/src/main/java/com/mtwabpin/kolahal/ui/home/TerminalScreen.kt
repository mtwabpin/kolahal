// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.HomeScramble
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.gesture.Gestures
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.KeyBarKey
import com.mtwabpin.kolahal.terminal.LineSwipe
import com.mtwabpin.kolahal.terminal.Scramble
import com.mtwabpin.kolahal.terminal.ScrambledLog
import com.mtwabpin.kolahal.terminal.Suggestion
import com.mtwabpin.kolahal.terminal.ScriptActions
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.terminal.lineDetail
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.scripts.SecretDialog
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.tty.MovesOverShaderBox
import com.mtwabpin.kolahal.ui.tty.PromptKeys
import com.mtwabpin.kolahal.ui.tty.TtyHome
import com.mtwabpin.kolahal.ui.tty.TtyKeyBar
import com.mtwabpin.kolahal.ui.tty.TtyLog
import com.mtwabpin.kolahal.ui.tty.TtyPrompt
import com.mtwabpin.kolahal.ui.tty.TtySearchChips
import com.mtwabpin.kolahal.ui.tty.TtySearchResults
import com.mtwabpin.kolahal.ui.tty.TtySecretSheet
import com.mtwabpin.kolahal.ui.tty.TtySheet
import com.mtwabpin.kolahal.ui.tty.TtySuggestionList
import com.mtwabpin.kolahal.ui.tty.TtySuggestionStrip
import com.mtwabpin.kolahal.ui.tty.WithTtyFrame
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The text the prompt shows when Settings previews home while typing. One letter matches many items. */
private const val PREVIEW_INPUT = "s"

/** The longest a sheet waits for the on-screen keyboard to go down before it opens ([HomeState.open]). */
internal const val KEYBOARD_DOWN_MS = 400L

/** How long "Copied" shows after a line is copied by a swipe. */
internal const val COPIED_MS = 2_000L

/** How long a line that a swipe deletes may still be there, out of sight, before it slides back: it couldn't be deleted. */
internal const val STILL_THERE_MS = 1_500L

/**
 * selector.rail: the fluid full-list app selector on an edge of home. It shows only while the
 * keyboard is down, over the log and over the widgets page.
 * When [showList] is true, the list is open so its rows are visible.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeAppSelector(
    vm: TerminalViewModel,
    onLongPress: (com.mtwabpin.kolahal.apps.AppEntry) -> Unit,
    showList: Boolean = false,
    /** Set while the list is open, so the page behind fades out. Null: a scrim dims the page instead. */
    fade: androidx.compose.runtime.MutableFloatState? = null,
    /** Where the strip goes, if only in part of the height ([AppSelector]'s stripArea). The list uses the whole height. */
    stripArea: ClosedFloatingPointRange<Float>? = null,
    /** Drawn on the character grid: `tty.selector tty`, in either style ([TtyParts.selector]). */
    tty: Boolean = false,
) {
    val configVersion by vm.config.version.collectAsStateWithLifecycle()
    val config = vm.config
    val railOn = remember(configVersion) { config[Keys.SELECTOR_RAIL] }
    if (!railOn) return
    val apps by vm.apps.collectAsStateWithLifecycle()
    val prefsVersion by vm.appPrefsVersion.collectAsStateWithLifecycle()
    val pinnedKeys = remember(apps, prefsVersion) { vm.pinnedKeys() }
    AppSelector(
        apps = apps,
        pinned = pinnedKeys,
        // While the keyboard is up, the selector closes and its strip and list leave composition. Its state, its sorted
        // apps and its measured letters are kept for when the keyboard goes down.
        active = !WindowInsets.isImeVisible,
        onLaunch = vm::launchApp,
        onLongPress = onLongPress,
        heightDp = remember(configVersion) { config[Keys.SELECTOR_HEIGHT] },
        showHandle = remember(configVersion) { config[Keys.SELECTOR_HANDLE] },
        letters = remember(configVersion) { config[Keys.SELECTOR_LETTERS] },
        left = remember(configVersion) { config[Keys.SELECTOR_SIDE] == "left" },
        position = remember(configVersion) { config[Keys.SELECTOR_POSITION] },
        actions = remember(configVersion) { config[Keys.SELECTOR_ACTIONS] },
        icons = remember(configVersion) { config[Keys.SELECTOR_ICONS] },
        rowHeightDp = remember(configVersion) { config[Keys.SELECTOR_ROW_HEIGHT] },
        showList = showList,
        browse = remember(configVersion) { config[Keys.SELECTOR_BROWSE] },
        filter = remember(configVersion) { config[Keys.SELECTOR_FILTER] },
        systemFont = remember(configVersion) { config[Keys.SELECTOR_SYSTEM_FONT] },
        fade = fade,
        stripArea = stripArea,
        tty = if (tty) rememberTtyGrid() else null,
    )
}

/** Whether the terminal page is showing. False while the widgets page beside it is showing. */
val LocalTerminalShown = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Whether the page that is showing beside the terminal has text fields of its own (the Assistant,
 * the Apps page): the on-screen keyboard is then that page's, and the terminal leaves it up.
 */
val LocalPageTypes = androidx.compose.runtime.compositionLocalOf { false }

/**
 * How home comes back after Arrange widgets took its place: kept by the window above home, so it
 * outlives home's screen. [TerminalScreen] sets it as it goes and reads it as it is built again.
 */
class HomeReturn {
    /**
     * Whether the on-screen keyboard was up on the log when home's screen went. Null while home is
     * shown, and before it ever went.
     */
    internal var keyboard: Boolean? = null
}

/**
 * How the prompt starts its input ([InterceptPlatformTextInput]). A text field that takes the focus
 * starts its input and brings up the on-screen keyboard (with a hardware keyboard, its bar), and
 * putting the keyboard away later only hides it again once it showed. With [quiet], the next start
 * puts it away in the same moment, so it never comes up; the field gets its input as always. After a
 * tap that may be the first of a double tap, the start waits ([wait]), and is quiet if it was one.
 */
private class PromptInput(private val wait: KeyboardWait, private val keyboard: () -> SoftwareKeyboardController?) : PlatformTextInputInterceptor {
    /** The next start of the prompt's input keeps the on-screen keyboard down. Used once. */
    var quiet = false

    override suspend fun interceptStartInputMethod(
        request: PlatformTextInputMethodRequest,
        nextHandler: PlatformTextInputSession,
    ): Nothing {
        if (!wait.comesUp()) quiet = true
        // startInputMethod never returns: it suspends until the input is canceled.
        if (!quiet) return nextHandler.startInputMethod(request)
        quiet = false
        coroutineScope {
            // Up to where it asks for the keyboard, at once: the ask to put it away comes after it,
            // before either is carried out, and wins.
            launch(start = CoroutineStart.UNDISPATCHED) { nextHandler.startInputMethod(request) }
            keyboard()?.hide()
            awaitCancellation()
        }
    }
}

/**
 * Home. With [preview], it is drawn under Settings while the user changes a look setting
 * (TerminalViewModel.Peek). A preview takes no focus, keyboard or events. With `typing`, it looks as
 * if [PREVIEW_INPUT] were typed.
 *
 * [back]: where home leaves how it was when Arrange widgets takes its place, so it comes back that
 * way: the keyboard up again only if it was up on the log, and down on a widgets page.
 *
 * [screenReader]: one is on, so home says what a typed command answers ([SpokenAnswer]).
 *
 * This reads what home shows from the view model and keeps home's state ([HomeState]) above the
 * body that draws it ([GuiHome], or [com.mtwabpin.kolahal.ui.tty.TtyHome] on the grid). The body
 * gets only what it shows and the calls it makes
 * ([HomeCalls]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalScreen(
    vm: TerminalViewModel,
    preview: TerminalViewModel.Peek? = null,
    back: HomeReturn? = null,
    screenReader: Boolean = rememberScreenReader(),
) {
    // An install or update may change icons, so suggestions.icons loads the icons of those apps again.
    val appsRepo =
        com.mtwabpin.kolahal.apps.AppRepository.get(LocalContext.current)
    val packageChanges by appsRepo.packageChanges.collectAsStateWithLifecycle()
    if (preview == null) LaunchedEffect(packageChanges) {
        AppIcons.sync(
            packageChanges,
            appsRepo.takeChanged()
        )
    }
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val unlocks by vm.unlocksToday.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    // `scramble`: its state is read before home's first frame, and what home is made from (the log's
    // rows, a search's, the pinned lines, what is playing, a sheet) is scrambled here, in the same
    // composition that reads it. So no frame shows them as they are while it is on, in either style.
    val scrambleSeed by HomeScramble.get(LocalContext.current).seed.collectAsStateWithLifecycle()
    val scramble = remember(scrambleSeed) { scrambleSeed?.let(::Scramble) }
    val scrambled = remember(scramble) { scramble?.let(::ScrambledLog) }
    val configVersion by vm.config.version.collectAsStateWithLifecycle()
    val config = vm.config
    // With header.pinned off, home doesn't follow the pins or the player at all: the line has nothing to show, so it
    // isn't composed, and a pinned plugin's `refresh` doesn't run.
    val showPinned = remember(configVersion) { config[Keys.HEADER_PINNED] }
    val pinned = if (showPinned) vm.pinned.collectAsStateWithLifecycle().value else emptyList()
    val pinnedLines = remember(pinned, scramble) { scramble?.let { scrambledPins(pinned, it) } ?: pinned }
    val followed by com.mtwabpin.kolahal.script.LineFollower.get(LocalContext.current).followed.collectAsStateWithLifecycle()
    val playing = if (showPinned) vm.nowPlaying.collectAsStateWithLifecycle().value else null
    val nowPlaying = remember(playing, scramble) { playing?.let { np -> scramble?.let { scrambledMedia(np, it) } ?: np } }
    val logRows by vm.rows.collectAsStateWithLifecycle()
    val rows = remember(logRows, scrambled) { scrambled?.rows(logRows) ?: logRows }
    val reversedRows = remember(rows) { rows.asReversed() }
    // A tap, a swipe or a sheet works on the line itself, never on its scrambled copy: nothing
    // scrambled is stored, run or copied. A copy that is no longer shown gets nothing.
    val scrambledNow by rememberUpdatedState(scrambled)
    val real: (LogEntry) -> LogEntry? = remember {
        { e -> if (Scramble.of(e) == null) e else scrambledNow?.real(e) }
    }
    // When a result is tapped: once its line is loaded, the log scrolls to it (with a few newer lines
    // below it) and highlights it briefly ([LogScroll]).
    val jumpTo by vm.jumpTo.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val hasHardwareKeyboard = LocalConfiguration.current.keyboard != Configuration.KEYBOARD_NOKEYS

    // Read through updated state, so a keyboard attached later (configChanges=keyboard) is seen.
    val currentKeyboard by rememberUpdatedState(keyboard)
    val currentHasHardwareKeyboard by rememberUpdatedState(hasHardwareKeyboard)
    // Before a sheet opens, the on-screen keyboard goes down ([HomeState.open]). The keyboard's height
    // is read only inside the wait, never here, so its slide doesn't rebuild home on every frame.
    val imeInsets by rememberUpdatedState(WindowInsets.ime)
    val density by rememberUpdatedState(LocalDensity.current)
    val keyboardDown = remember<suspend () -> Unit> {
        {
            val height = { imeInsets.getBottom(density) }
            // Down already, or a hardware keyboard and no on-screen one: no wait.
            if (height() > 0) {
                currentKeyboard?.hide()
                // If the keyboard never says it is gone, the sheet opens anyway.
                withTimeoutOrNull(KEYBOARD_DOWN_MS) { snapshotFlow(height).first { it == 0 } }
            }
        }
    }
    // Where the log is scrolled, which lines are open, the prompt's focus and the menu, for any body.
    val state = rememberHomeState(
        reversedRows,
        // A preview only looks: home's own log keeps its older lines, and the line it is to jump to.
        if (preview == null) jumpTo else null,
        onJumpDone = vm::jumpDone,
        onAtNewest = if (preview == null) vm::atNewest else ({}),
        onLoadOlder = if (preview == null) vm::loadOlder else ({}),
        keyboardDown = keyboardDown,
    )

    // Home built again after Arrange widgets: whether the keyboard was up on the log when home went,
    // read once. Null for a home built for the first time.
    val returning = remember { back?.keyboard }
    // How the prompt starts its input: as always, or once without bringing up the keyboard.
    // The keyboard waits after a tap on the empty prompt that may be the first of two.
    val waitScope = rememberCoroutineScope()
    val keyboardWait = remember { KeyboardWait(waitScope) { currentKeyboard } }
    val promptInput = remember { PromptInput(keyboardWait) { currentKeyboard } }
    val keyboardUp = remember { { imeInsets.getBottom(density) > 0 } }

    // Puts the focus in the prompt and brings up the on-screen keyboard. It reads the keyboard
    // through the updated state above: the effect below starts once and must call the current one.
    // With [show] false, only the focus moves. Home passes that when a hardware keyboard is attached.
    fun focusPrompt(show: Boolean = true) {
        runCatching { state.focus.requestFocus() }
        if (show) keyboardWait.show()
    }
    if (preview == null) LaunchedEffect(Unit) {
        // Home was pressed on another page: scroll and focus now that the terminal is shown.
        // Scrolls are requested for the list's next layout, never forced inside this one.
        vm.consumeArrival()?.let { a ->
            state.scroll.toNewest()
            if (a.focus) {
                androidx.compose.runtime.withFrameNanos { } // the prompt's focus target is attached after the first frame
                focusPrompt(show = !currentHasHardwareKeyboard)
            }
        }
        vm.events.collect { e ->
            when (e) {
                UiEvent.ScrollToBottom -> state.scroll.toNewest()
                // The window in front handles these (WindowAsks), so they work from every page (setup, script manager).
                UiEvent.RequestNotificationPermission, UiEvent.RequestContactsPermission, UiEvent.PickContact, UiEvent.RequestCalendarPermission, UiEvent.RequestCallLogPermission,
                UiEvent.RequestTermuxPermission,
                UiEvent.PickFont, UiEvent.PickBackupFolder, UiEvent.PickScriptFolder, is UiEvent.PickPluginFolder,
                UiEvent.ExportBackup, UiEvent.ImportBackup, UiEvent.ImportScripts, is UiEvent.ExportScript,
                UiEvent.PickTextFile, is UiEvent.NewTextFile, is UiEvent.OpenTextFile, is UiEvent.OpenWindow,
                is UiEvent.OpenScriptEditor, is UiEvent.OpenShaderEditor -> Unit

                UiEvent.ShowQuick, is UiEvent.RemindOfLine -> Unit // opened by the collector below, where the menu lives
                UiEvent.FocusPrompt -> focusPrompt(show = !currentHasHardwareKeyboard)
                UiEvent.HideKeyboard -> keyboardWait.hide()
                is UiEvent.NotDeleted -> {
                    // No Undo offer comes to end the motion a delete starts ([HomeState.moveLines]).
                    state.motion.stop()
                    state.swiped(if (e.lines == 1) "Couldn't delete the line" else "Couldn't delete ${e.lines} lines")
                }
            }
        }
    }
    // Typing `/words` at the prompt searches: the matching lines replace the log until the search ends.
    val found by vm.search.collectAsStateWithLifecycle()
    val search = remember(found, scrambled) {
        found?.let { f -> scrambled?.let { f.copy(rows = it.rows(f.rows, search = true)) } ?: f }
    }
    // Not while the widgets page is showing: there, Back returns to the terminal.
    if (preview == null) BackHandler(enabled = search != null && LocalTerminalShown.current) { vm.escape() }
    val filter by vm.filter.collectAsStateWithLifecycle()
    val filterCount by vm.filterCount.collectAsStateWithLifecycle()
    // Back leaves `log only …`, the same way it leaves a search.
    if (preview == null) BackHandler(enabled = search == null && filter != null && LocalTerminalShown.current) {
        vm.filterLog(
            null
        )
    }
    // Puts the focus in the prompt without bringing up the on-screen keyboard ([PromptInput]).
    fun focusPromptQuietly() {
        promptInput.quiet = !state.promptFocused
        runCatching { state.focus.requestFocus() }
        // Not focused: no input starts, and the next one, a tap's, brings the keyboard up as always.
        if (!state.promptFocused) promptInput.quiet = false
    }
    // Keyboard-first: take focus at once when a physical keyboard is attached. Home built again
    // after Arrange widgets keeps the on-screen keyboard as it was left: the prompt taking the focus
    // brought it up (its bar), for a moment over the widgets page. So the prompt's input then
    // starts quiet ([PromptInput]).
    if (preview == null) LaunchedEffect(hasHardwareKeyboard) {
        if (!hasHardwareKeyboard) return@LaunchedEffect
        if (returning == false) focusPromptQuietly() else runCatching { state.focus.requestFocus() }
    }
    // The widgets page has no prompt, so the on-screen keyboard is hidden over it. The prompt keeps
    // the focus, so a hardware keyboard still types into it. A page with fields of its own
    // ([LocalPageTypes]) keeps the keyboard: it is that page's.
    val terminalShown = LocalTerminalShown.current
    val pageTypes = LocalPageTypes.current
    val imeUp = WindowInsets.isImeVisible
    if (preview == null) LaunchedEffect(terminalShown, pageTypes, imeUp) {
        if (!terminalShown) keyboardWait.end(show = false)
        if (!terminalShown && !pageTypes && imeUp) currentKeyboard?.hide()
    }
    // Home left a page with fields of its own (Ask, the Apps page's search) for one without. A field tapped
    // there still has the focus, or nothing has it: what is typed on the log would go into a field out of
    // sight, or nowhere. So the keyboard goes down and that field lets go of the focus. With a hardware
    // keyboard the prompt takes it, quietly. A prompt that has the focus keeps it and the keyboard. A screen
    // over the log (`top`) keeps the focus too: its keys are its own.
    val focusManager = LocalFocusManager.current
    val currentPageTypes by rememberUpdatedState(pageTypes)
    if (preview == null) LaunchedEffect(Unit) {
        snapshotFlow { currentPageTypes }.drop(1).collect { types ->
            if (types || state.promptFocused || vm.ttyScreen.value != null) return@collect
            currentKeyboard?.hide()
            if (currentHasHardwareKeyboard) focusPromptQuietly() else focusManager.clearFocus()
        }
    }
    // Arrange widgets takes home's place: home leaves whether the keyboard was up on the log, as of
    // its last frame, for when it is built again.
    val keyboardUpOnLog by rememberUpdatedState(imeUp && terminalShown)
    if (preview == null && back != null) DisposableEffect(back) {
        back.keyboard = null
        onDispose { back.keyboard = keyboardUpOnLog }
    }
    // Built again: the keyboard comes back up only if it was up on the log and home is on the log
    // again.
    val currentTerminalShown by rememberUpdatedState(terminalShown)
    if (preview == null && returning != null) LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { } // the prompt's focus target is attached after the first frame
        if (returning == true && currentTerminalShown) focusPrompt(show = !currentHasHardwareKeyboard)
    }

    // The prompt's text is read only where it shows ([PromptSuggestions], [Prompt]). If it were read
    // here, every key press would rebuild all of home.
    val hasInput by remember(preview?.typing) { derivedStateOf { preview?.typing == true || vm.input.text.isNotEmpty() } }
    // The same for the preview of `theme …` or `font …` typed at the prompt: home is rebuilt only when it changes.
    // It also compares with the saved settings, hence the config version.
    val livePreview by remember(configVersion) { derivedStateOf { vm.livePreview } }
    if (preview == null) LaunchedEffect(Unit) {
        vm.events.collect {
            when (it) {
                UiEvent.ShowQuick -> state.open { ActionMenu("Quick actions", vm.quickActions(), null, systemFont = true, quick = true) }
                is UiEvent.RemindOfLine -> state.open { ActionMenu("Remind me", it.choices, null, systemFont = true, detail = it.text, ownWords = false) }
                else -> Unit
            }
        }
    }
    // How home is drawn (home.style). Everything here is the same for every style, so a switch
    // keeps where the log is scrolled, which lines are open, what is typed and the open menu.
    val style = remember(configVersion) { HomeStyle.of(config[Keys.HOME_STYLE]) }
    val tty = style == HomeStyle.TTY
    // Each style has a prompt of its own, so the one that had the focus goes with a switch. With a hardware
    // keyboard the new one takes it, quietly: what is typed next would go nowhere.
    val drawnTty = remember { booleanArrayOf(tty) }
    if (preview == null) LaunchedEffect(tty) {
        if (drawnTty[0] == tty) return@LaunchedEffect
        drawnTty[0] = tty
        if (currentHasHardwareKeyboard && terminalShown && vm.ttyScreen.value == null) focusPromptQuietly()
    }
    // tty.*: the parts drawn on the grid, in either style. The others are the GUI's own, in their place.
    val parts = remember(configVersion) { TtyParts.of { config[it] } }
    // While home is scrambled a sheet is too, but for the quick actions, which show the phone's state.
    val menu = state.menu
    val shownMenu = remember(menu, scramble) {
        menu?.let { m -> if (scramble == null || m.quick) m else scrambledMenu(m, scramble) }
    }
    // A Home press closes the open sheet, and a sheet that is still waiting for the keyboard never
    // opens. Nor does one asked for just before home is left for another app.
    if (preview == null) LaunchedEffect(Unit) { vm.sheetCloses.drop(1).collect { state.closeSheets() } }
    if (preview == null) LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        state.cancelOpening()
        keyboardWait.end(show = false)
    }
    shownMenu?.let {
        if (preview == null) SheetShown(vm)
        val onGrid = if (it.quick) parts.quickActions else parts.menu
        if (onGrid) TtySheet(it, onDismiss = { state.menu = null })
        else ActionSheet(it, onDismiss = { state.menu = null })
    }
    // `script secret <name> <NAME>` opens a masked input box for the value, over home.
    val secretPrompt by vm.scriptActions.secretPrompt.collectAsStateWithLifecycle()
    if (preview == null) secretPrompt?.let { p -> TerminalSecretPrompt(vm, p, parts.menu) }
    // screen.saver: a screen over home after some idle minutes, while nothing is open and nothing is typed.
    // With keyboard.on-home the keyboard is up whenever home shows, so only text in the prompt is typing.
    val keyboardOnHome = remember(configVersion) { config[Keys.FOCUS_ON_HOME] }
    if (preview == null) ScreenSaverWatch(
        vm,
        sheetOpen = state.menu != null || secretPrompt != null,
        typing = hasInput || (imeUp && !keyboardOnHome),
    )
    val zone = rememberZoneChanges()
    val lineTimeFormat = remember(configVersion, zone) {
        com.mtwabpin.kolahal.terminal.lineTimeFormat(config[Keys.CLOCK_24H])
    }
    // The day dividers also depend on the time zone, so the rows are rebuilt when it changes, even if
    // the change happened while another screen was up. `told` is true only for a change after this
    // screen was built, because the count belongs to the app, not to this screen.
    val firstZone = remember { zone }
    if (preview == null) LaunchedEffect(zone) { vm.onZoneChanged(told = zone != firstZone) }
    // They also depend on the day: at midnight, today's first lines need a divider, and "Yesterday" moves.
    val today = rememberToday()
    if (preview == null) LaunchedEffect(today) { vm.onDayChanged(today) }
    // A swipe copy shows "Copied" where Undo shows after a delete, for COPIED_MS, and a star "Starred".
    LaunchedEffect(state.swipeNotes) {
        if (state.swipeNotes == 0) return@LaunchedEffect
        state.swipeNoteShown = true
        kotlinx.coroutines.delay(COPIED_MS)
        state.swipeNoteShown = false
    }
    val hiddenLines by vm.hiddenLines.collectAsStateWithLifecycle()
    val rowsLoaded by vm.rowsLoaded.collectAsStateWithLifecycle()
    val undoOffer by vm.undo.collectAsStateWithLifecycle()
    val freshScreens by vm.freshScreens.collectAsStateWithLifecycle()
    state.motion.Follow(undoOffer, freshScreens)
    val isHome by vm.isHome.collectAsStateWithLifecycle()
    val canBeHome by vm.canBeHome.collectAsStateWithLifecycle()
    val askForHome = remember(configVersion) { config[Keys.HOME_ASK_DEFAULT] }
    val asksForHome = showsHomeBand(isHome, canBeHome, askForHome)
    val todoCount by vm.todoCount.collectAsStateWithLifecycle()
    val appContext = LocalContext.current.applicationContext
    // Made once, so the body's lines and lists can skip recomposition.
    val calls = remember(vm, state) {
        HomeCalls(
            onHeaderTap = vm::onHeaderTap,
            onHeaderCommand = vm::onHeaderCommand,
            onProfileTap = vm::onProfileTap,
            onGesture = vm::onGesture,
            onMediaToggle = vm::mediaToggle,
            onMediaNext = vm::mediaNext,
            onPinTap = vm::onPinTap,
            onPinLongPress = { name ->
                state.showMenu(
                    "$name ▸ ${vm.pinned.value.firstOrNull { it.name == name }?.text.orEmpty()}",
                    null
                ) { vm.scriptActions.statusActions(name) }
            },
            // As on a script's turn, a long press opens a sheet: Next track, Previous track, Open the player.
            onMediaLongPress = { np -> state.showMenu(np.line, null) { mediaActions(appContext, np) } },
            onRefreshPinned = { vm.refreshPinned() },
            apps = { e -> real(e)?.let(vm::appsOf).orEmpty() },
            // While lines are being picked, a tap or a long press on one picks it or lets it go.
            onTap = { e -> real(e)?.let { if (!vm.picked.toggle(it)) vm.onTap(it) } },
            onLineLongPress = { shown ->
                real(shown)?.let { e ->
                    if (!vm.picked.toggle(e)) state.showMenu(
                        StyledText.plain(e.text),
                        e.id,
                        e.ctx.url,
                        lineDetail(e, config[Keys.CLOCK_24H])
                    ) { vm.actionsFor(e) }
                }
            },
            onShowInLog = { e -> real(e)?.let(vm::showInLog) },
            onAppTap = { app -> if (!vm.picked.on) vm.launchApp(app) },
            // A long-press on an app opens its menu, wherever the app shows: in a line, in the search
            // results, in the selector and in the suggestions.
            onAppLongPress = { app -> if (!vm.picked.on) state.showMenu(app.label, null) { vm.appActions(app) } },
            onSwipe = { shown, does ->
                real(shown)?.let { e ->
                    // A deleted line fades out while the lines around it close the gap ([LineMotion]).
                    if (does == LineSwipe.DELETE && vm.swipeDoes(e, does)) state.moveLines { vm.swipe(e, does) }
                    else vm.swipe(e, does)
                    // A starred line looks the same as any other, so the star says so as a copy does.
                    when (does) {
                        LineSwipe.COPY -> state.swiped("Copied")
                        LineSwipe.STAR -> state.swiped(if (e.starred) "Unstarred" else "Starred")
                        else -> Unit
                    }
                }
            },
            swipeDoes = { shown, does -> !vm.picked.on && real(shown)?.let { vm.swipeDoes(it, does) } == true },
            onAction = { e, index -> real(e)?.let { if (!vm.picked.toggle(it)) vm.runLineAction(it, index) } },
            onOpenUrl = { url -> if (!vm.picked.on) vm.openUrl(url) },
            onLogWidth = if (preview == null) vm::onLogWidth else ({}),
            onSelectorArea = { vm.selectorArea = it },
            onShowHidden = { vm.showHidden() },
            onClearFilter = { vm.filterLog(null) },
            // A deleted line fades in again while the lines around it open its place; a clear comes back at once.
            onUndo = { if (vm.undo.value?.oneLine == true) state.moveLines(vm::undo) else vm.undo() },
            onRefreshIsHome = { vm.refreshIsHome() },
            onKeyBar = { vm.onKeyBar(it) },
            onInsert = { vm.insert(it) },
            onSaveFontSize = vm::saveFontSize,
            onFocusPrompt = { focusPrompt() },
            shownLog = if (preview == null) vm.shownLog else null,
            logDecode = if (preview == null) vm.logDecode else null,
        )
    }

    // The prompt in the style home is drawn in. The suggestions, the app selector and the key bar on
    // the grid or as the GUI draws them ([parts]); each body puts them in their places.
    val prompt: @Composable (Boolean) -> Unit = { typing ->
        // keybar.auto: the bar shows only while typing, so an idle home shows more of the log.
        val keyBarAuto = remember(configVersion) { config[Keys.KEYBAR_AUTO] }
        val keyBarOn = remember(configVersion) { config[Keys.KEYBAR_SHOW] }
        val onToggleKeyBar = {
            config.set(Keys.KEYBAR_SHOW, if (keyBarOn) "off" else "on")
            // With keybar.auto the bar shows only while typing, so turning it on also brings up the keyboard.
            if (!keyBarOn && keyBarAuto && !typing) focusPrompt()
        }
        // Same prompt.height while typing or not, so the line doesn't jump under the finger when the keyboard opens.
        val height = remember(configVersion) { config[Keys.PROMPT_HEIGHT_TYPING].dp }
        val keyboardOptions = remember(configVersion, screenReader) { promptKeyboard(config[Keys.IME_SUGGESTIONS], screenReader) }
        // gesture.swipe-up and gesture.swipe-down on the prompt line. Set to none, the line has no
        // detector for it, so it cannot misfire.
        val swipeUp: (() -> Unit)? = remember(configVersion) {
            if (!Gestures.isSet(config[Keys.GESTURE_SWIPE_UP])) null
            else { { vm.onGesture(Keys.GESTURE_SWIPE_UP) } }
        }
        val swipeDown: (() -> Unit)? = remember(configVersion) {
            if (!Gestures.isSet(config[Keys.GESTURE_SWIPE_DOWN])) null
            else { { vm.onGesture(Keys.GESTURE_SWIPE_DOWN) } }
        }
        // gesture.prompt-double-tap on the empty prompt. Set to none, the field has no detector for it.
        val promptDoubleTap: (() -> Unit)? = remember(configVersion) {
            if (!Gestures.isSet(config[Keys.GESTURE_PROMPT_DOUBLE_TAP])) null
            else { { vm.onGesture(Keys.GESTURE_PROMPT_DOUBLE_TAP) } }
        }
        // gesture.prompt-long-press on the empty prompt, the same. The finger is still down, so it is felt.
        val haptics = currentHaptics()
        val promptLongPress: (() -> Unit)? = remember(configVersion, haptics) {
            if (!Gestures.isSet(config[Keys.GESTURE_PROMPT_LONG_PRESS])) null
            else { { haptics.play(Haptic.PRESS); vm.onGesture(Keys.GESTURE_PROMPT_LONG_PRESS) } }
        }
        // The prompt starts its input through [promptInput], which can keep the on-screen keyboard down.
        // Its field asks for the keyboard through [keyboardWait].
        InterceptPlatformTextInput(promptInput) { CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboardWait) {
            if (tty) {
                val keys = remember(vm) {
                    PromptKeys(
                        onSubmit = vm::submit,
                        onHistoryUp = vm::historyUp,
                        onHistoryDown = vm::historyDown,
                        onComplete = vm::complete,
                        onEscape = vm::escape,
                        onClearScreen = vm::clearScreen,
                        onKeyBar = vm::onKeyBar,
                        onRight = vm::fillGhost,
                    )
                }
                TtyPrompt(
                    value = if (preview?.typing == true) TextFieldValue(PREVIEW_INPUT, TextRange(PREVIEW_INPUT.length)) else vm.input,
                    onValueChange = if (preview?.typing == true) { _ -> } else vm::onInputChange,
                    readOnly = preview?.typing == true,
                    focus = state.focus,
                    keyboardOptions = keyboardOptions,
                    onFocus = { state.promptFocused = it },
                    height = height,
                    keyBarOn = keyBarOn,
                    keys = keys,
                    onQuick = { vm.openQuick() },
                    onToggleKeyBar = onToggleKeyBar,
                    onTapPrompt = { focusPrompt() },
                    onSwipeUp = swipeUp,
                    onSwipeDown = swipeDown,
                    onDoubleTap = promptDoubleTap,
                    onLongPress = promptLongPress,
                    wait = keyboardWait,
                    keyboardUp = keyboardUp,
                    ghost = if (preview == null) rememberGhost(vm, configVersion, scramble) else null,
                    onTakeGhost = vm::takeGhost,
                )
            } else Prompt(
                vm = vm,
                focus = state.focus,
                previewText = if (preview?.typing == true) PREVIEW_INPUT else null,
                keyboardOptions = keyboardOptions,
                onFocus = { state.promptFocused = it },
                height = height,
                keyBarOn = keyBarOn,
                onQuick = { vm.openQuick() },
                onToggleKeyBar = onToggleKeyBar,
                onTapPrompt = { focusPrompt() },
                onSwipeUp = swipeUp,
                onSwipeDown = swipeDown,
                onDoubleTap = promptDoubleTap,
                onLongPress = promptLongPress,
                wait = keyboardWait,
                keyboardUp = keyboardUp,
                configVersion = configVersion,
                scramble = scramble,
            )
        } }
    }
    val suggestions: @Composable (Boolean) -> Unit = { always ->
        // [selector] suggestions.style: list (default, bottom-anchored above the prompt) or chips.
        PromptSuggestions(
            vm,
            previewTyping = preview?.typing == true,
            always = always,
            configVersion = configVersion,
            onAppLongPress = calls.onAppLongPress,
            tty = parts.suggestions,
            scramble = scramble,
        )
        // [/selector]
    }
    val searchChips: @Composable () -> Unit = {
        if (preview == null) {
            PickedLinesBar(vm, state, tty)
            SearchChips(vm, tty)
        }
    }
    val selector: @Composable () -> Unit = {
        // [selector] selector.rail: fluid full-list app selector on an edge of the log, keyboard down only.
        HomeAppSelector(
            vm,
            onLongPress = calls.onAppLongPress,
            // While its row-height slider in Settings is dragged, open the list so its rows are visible.
            showList = preview?.key == Keys.SELECTOR_ROW_HEIGHT.key,
            fade = if (preview == null) vm.selectorFade else null,
            tty = parts.selector,
        )
        // [/selector]
    }
    // The bar itself; each body shows and hides it under the prompt (keybar.show, keybar.auto).
    val keyBar: @Composable () -> Unit = {
        val specs = remember(configVersion) { listOf(config[Keys.KEYBAR], config[Keys.KEYBAR2]) }
        val rowHeight = remember(configVersion) { config[Keys.KEYBAR_HEIGHT].dp }
        val onKey: (KeyBarKey) -> Unit = { key ->
            if (key == KeyBarKey.KBD) calls.onFocusPrompt() else calls.onKeyBar(key)
        }
        // On the gui style's home there is no grid around it: it measures one of its own.
        if (parts.keyBar) WithTtyFrame { TtyKeyBar(specs, rowHeight, onKey = onKey, onText = calls.onInsert) }
        else KeyBar(specs, rowHeight, onKey = onKey, onText = calls.onInsert)
    }
    // The header says while home is scrambled, and the parts that show more than the rows read it.
    // The GUI style's log lines end with a script's `@icon`; the TTY style stays text only.
    val scriptIcons by vm.scriptIcons.collectAsStateWithLifecycle()
    // The lines picked to copy, star or delete together.
    val pickedNow by vm.picked.ids.collectAsStateWithLifecycle()
    val picked = pickedNow.takeIf { preview == null }
    if (preview == null) PickedLinesEnd(vm, picking = picked != null)
    // A tap on the line that names a day goes to another. Not over a filter's lines, which aren't all of a day's, nor on scrambled dates.
    val onDayTap = remember(vm) { { day: java.time.LocalDate -> currentKeyboard?.hide(); vm.logDays.ask(day) } }.takeIf { preview == null && filter == null && scramble == null }
    if (preview == null) LogDayDialog(vm, state.scroll)
    CompositionLocalProvider(LocalScramble provides scramble, LocalScriptIcons provides scriptIcons, LocalDayTap provides onDayTap, LocalPicked provides picked) {
        if (tty) TtyHome(
            state = state,
            calls = calls,
            config = config,
            configVersion = configVersion,
            preview = preview != null,
            previewTyping = preview?.typing == true,
            previewShader = preview?.shader,
            previewPlays = preview?.plays == true,
            hasInput = hasInput,
            status = status,
            unlocks = unlocks,
            profiles = profiles,
            todoCount = todoCount,
            nowPlaying = nowPlaying,
            pinnedLines = pinnedLines,
            search = search,
            filter = filter,
            filterCount = filterCount,
            undoOffer = undoOffer,
            asksForHome = asksForHome,
            livePreview = livePreview,
            selectorFade = vm.selectorFade,
            prompt = prompt,
            suggestions = suggestions,
            searchChips = searchChips,
            selector = selector,
            keyBar = keyBar,
            // The log on the character grid, or a search's results in its place.
            logArea = { results, swipes, log, found ->
                if (results != null) TtySearchResults(
                    search = results,
                    menuEntryId = state.menu?.entryId,
                    calls = calls,
                    config = config,
                    configVersion = configVersion,
                    timeFormat = lineTimeFormat,
                    today = today,
                    swipes = swipes,
                    modifier = found,
                    list = state.scroll.rememberResults(),
                ) else TtyLog(
                    rows = reversedRows,
                    state = state,
                    calls = calls,
                    config = config,
                    configVersion = configVersion,
                    hiddenLines = hiddenLines,
                    rowsLoaded = rowsLoaded,
                    timeFormat = lineTimeFormat,
                    today = today,
                    swipes = swipes,
                    modifier = log,
                )
            },
        ) else MovesOverShaderBox { GuiHome(
            state = state,
            calls = calls,
            config = config,
            configVersion = configVersion,
            preview = preview != null,
            previewTyping = preview?.typing == true,
            previewShader = preview?.shader,
            previewPlays = preview?.plays == true,
            hasInput = hasInput,
            status = status,
            unlocks = unlocks,
            profiles = profiles,
            todoCount = todoCount,
            nowPlaying = nowPlaying,
            pinnedLines = pinnedLines,
            followed = followed?.name,
            rows = reversedRows,
            hiddenLines = hiddenLines,
            rowsLoaded = rowsLoaded,
            search = search,
            filter = filter,
            filterCount = filterCount,
            undoOffer = undoOffer,
            asksForHome = asksForHome,
            livePreview = livePreview,
            timeFormat = lineTimeFormat,
            today = today,
            selectorFade = vm.selectorFade,
            prompt = prompt,
            suggestions = suggestions,
            searchChips = searchChips,
            selector = selector,
            keyBar = keyBar,
        ) }
    }
    if (preview == null && screenReader) SpokenAnswer(vm.typedAnswer.said, hidden = scramble != null)
}

/**
 * Says the first line of what a typed command answered ([com.mtwabpin.kolahal.terminal.TypedAnswer]): a row added to the log
 * isn't read out by itself. It shows nothing, over a corner of home. An answer from before home came up isn't said again.
 * [hidden]: home is scrambled, and says nothing readable.
 */
@Composable
private fun SpokenAnswer(said: StateFlow<String>, hidden: Boolean) {
    val answer by remember(said) { said.drop(1) }.collectAsStateWithLifecycle("")
    Box(
        Modifier
            .size(1.dp)
            .testTag("spoken-answer")
            .announced()
            .semantics { if (answer.isNotEmpty() && !hidden) contentDescription = answer },
    )
}

/**
 * The suggestions for the prompt's text, shown while typing or when [always] is true. The text is
 * read here, so a key press rebuilds only this, not all of home.
 */
@Composable
private fun PromptSuggestions(
    vm: TerminalViewModel,
    previewTyping: Boolean,
    always: Boolean,
    configVersion: Int,
    onAppLongPress: (com.mtwabpin.kolahal.apps.AppEntry) -> Unit,
    /** On the character grid (`tty.suggestions tty`, in either style): no icons, the same settings otherwise. */
    tty: Boolean,
    /** `scramble`: the rows that name something of the user's are scrambled, and apps show no icon. */
    scramble: Scramble?,
) {
    val inputText = if (previewTyping) PREVIEW_INPUT else vm.input.text
    val shows = always || inputText.isNotEmpty()
    // Hidden, they aren't worked out: an idle home would rank every app again on each return.
    // On the grid they appear and go at once, as a shell's completion menu does.
    if (tty) {
        if (shows) PromptSuggestionList(vm, inputText, configVersion, onAppLongPress, tty = true, scramble)
        return
    }
    // Otherwise, whether they show at all (suggestions.auto: when the keyboard comes up) expands them up from
    // the prompt and shrinks them back, as the key bar does. What they list follows the keys at once.
    val motion = MaterialTheme.motionScheme
    androidx.compose.animation.AnimatedVisibility(
        visible = shows,
        enter = androidx.compose.animation.expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom) +
                androidx.compose.animation.fadeIn(motion.defaultEffectsSpec()),
        exit = androidx.compose.animation.shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Bottom) +
                androidx.compose.animation.fadeOut(motion.defaultEffectsSpec()),
    ) {
        PromptSuggestionList(vm, inputText, configVersion, onAppLongPress, tty = false, scramble)
    }
}

/**
 * The chips over the prompt while the log is searched (`/words`): a day, links, starred lines and the kinds of
 * source. They are read from the prompt's text and written to it, so a typed `@yesterday` marks its chip.
 */
@Composable
private fun SearchChips(vm: TerminalViewModel, tty: Boolean) {
    val text = vm.input.text
    val searching = text.startsWith("/")
    // At midnight, Today and Yesterday are other days.
    val today = rememberToday()
    // Nothing to read in a line that is no search; as the row goes, its chips are off.
    val asked = if (searching) text else "/"
    val chips = remember(asked, today) { vm.searchChips(asked) }
    if (tty) {
        if (searching) TtySearchChips(chips, vm::onSearchChip)
        return
    }
    val motion = MaterialTheme.motionScheme
    androidx.compose.animation.AnimatedVisibility(
        visible = searching,
        enter = androidx.compose.animation.expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom) +
                androidx.compose.animation.fadeIn(motion.defaultEffectsSpec()),
        exit = androidx.compose.animation.shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Bottom) +
                androidx.compose.animation.fadeOut(motion.defaultEffectsSpec()),
    ) {
        LogSearchChips(chips, vm::onSearchChip)
    }
}

/** The suggestions [PromptSuggestions] shows for [inputText]. */
@Composable
private fun PromptSuggestionList(
    vm: TerminalViewModel,
    inputText: String,
    configVersion: Int,
    onAppLongPress: (com.mtwabpin.kolahal.apps.AppEntry) -> Unit,
    tty: Boolean,
    scramble: Scramble?,
) {
    val config = vm.config
    val apps by vm.apps.collectAsStateWithLifecycle()
    val maxSuggestions = remember(configVersion) { config[Keys.SUGGESTIONS] }
    val commandNames by vm.commandNames.collectAsStateWithLifecycle()
    val prefsVersion by vm.appPrefsVersion.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val loaded by vm.suggestionsLoaded.collectAsStateWithLifecycle()
    val suggestions =
        remember(inputText, apps, maxSuggestions, commandNames, prefsVersion, contacts, loaded) {
            vm.rowsFor(inputText).take(maxSuggestions)
        }
    // Scrambled, a row shows its scrambled copy, and a tap or a long press goes to the real one by its key.
    val shown = remember(suggestions, scramble) {
        if (scramble == null) suggestions else suggestions.mapIndexed { i, s -> scrambledSuggestion(s, i, scramble) }
    }
    val onPick: (Suggestion) -> Unit = remember(suggestions) {
        { picked -> suggestions.firstOrNull { it.key == picked.key }?.let(vm::onSuggestion) }
    }
    val onAppHeld: (com.mtwabpin.kolahal.apps.AppEntry) -> Unit = remember(suggestions, onAppLongPress) {
        { held ->
            suggestions.firstNotNullOfOrNull { (it as? Suggestion.App)?.app?.takeIf { app -> app.key == held.key } }
                ?.let(onAppLongPress)
        }
    }
    val showIcons = remember(configVersion) { config[Keys.SUGGEST_ICONS] } && scramble == null
    val chips = remember(configVersion) { config[Keys.SUGGESTIONS_STYLE] } == "chips"
    // On the gui style's home there is no grid around them: they measure one of their own.
    if (tty) WithTtyFrame {
        if (chips) TtySuggestionStrip(
            shown,
            rows = remember(configVersion) { config[Keys.SUGGESTION_ROWS] },
            onPick = onPick,
        ) else TtySuggestionList(
            shown,
            onPick = onPick,
            onAppLongPress = onAppHeld,
            wrapHelp = remember(configVersion) { config[Keys.SUGGESTIONS_WRAP] },
        )
    } else if (chips) {
        SuggestionStrip(
            shown,
            rows = remember(configVersion) { config[Keys.SUGGESTION_ROWS] },
            onPick = onPick,
            icons = showIcons
        )
    } else {
        SuggestionList(
            shown,
            onPick = onPick,
            onAppLongPress = onAppHeld,
            icons = showIcons,
            wrapHelp = remember(configVersion) { config[Keys.SUGGESTIONS_WRAP] },
        )
    }
}

/**
 * The box that `script secret` opens, on the character grid when [onGrid] (`tty.menu`). It closes if the script or
 * its `@secret` line is gone.
 */
@Composable
private fun TerminalSecretPrompt(vm: TerminalViewModel, prompt: ScriptActions.SecretPrompt, onGrid: Boolean) {
    val scripts by vm.scriptList.collectAsStateWithLifecycle()
    val secret = remember(scripts, prompt) {
        scripts.firstOrNull { it.name == prompt.script }
            ?.let { s -> ScriptMeta.secrets(s.code).firstOrNull { it.name == prompt.name } }
    }
    if (secret == null) {
        LaunchedEffect(prompt) { vm.scriptActions.closeSecretPrompt() }
        return
    }
    val isSet by produceState(false, prompt) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            vm.scriptActions.secretStore.isSet(
                prompt.script,
                secret
            )
        }
    }
    if (onGrid) {
        TtySecretSheet(prompt.script, secret, isSet, onDismiss = vm.scriptActions::closeSecretPrompt) { value ->
            vm.scriptActions.closeSecretPrompt()
            vm.scriptActions.setSecret(prompt.script, secret, value)
        }
        return
    }
    GuiTheme {
        SecretDialog(
            prompt.script,
            secret,
            isSet,
            onDismiss = vm.scriptActions::closeSecretPrompt
        ) { value ->
            vm.scriptActions.closeSecretPrompt()
            vm.scriptActions.setSecret(prompt.script, secret, value)
        }
    }
}
