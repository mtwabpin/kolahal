// LAST_UPDATED: [2026-12-24 Thu 20:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.PlainStart
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.gesture.Gestures
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.LivePreview
import com.mtwabpin.kolahal.terminal.SetupChecks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UndoOffer
import com.mtwabpin.kolahal.ui.home.HeldNotice
import com.mtwabpin.kolahal.ui.home.HomeCalls
import com.mtwabpin.kolahal.ui.home.HomeState
import com.mtwabpin.kolahal.ui.home.LocalCoveredTop
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.home.LogArea
import com.mtwabpin.kolahal.ui.home.UnderCover
import com.mtwabpin.kolahal.ui.home.rememberHasPinned
import com.mtwabpin.kolahal.ui.home.rememberNoticeRoom
import com.mtwabpin.kolahal.ui.home.pinchToZoomFont
import com.mtwabpin.kolahal.ui.home.swipeDownOnStillLog
import com.mtwabpin.kolahal.ui.home.rememberFontSizeToast
import com.mtwabpin.kolahal.ui.home.rememberLineSwipes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.wallpaper.CoverWallpaper
import kotlinx.coroutines.launch

/**
 * Home on the character grid (`home.style tty`): the header, the pinned line, the log, the bands,
 * the suggestions, the prompt and the key bar, each a part of one grid whose columns line up from
 * top to bottom ([LocalTtyFrame]). It is laid out as the GUI's home ([com.mtwabpin.kolahal.ui.home.GuiHome])
 * and takes the same state, the same calls and the same settings, so a switch between the two keeps
 * where the log is, what is typed and what is open. The widgets page beside it stays the GUI's.
 * - The log comes from [logArea] (the TTY log, or a search's results), the prompt, the suggestions,
 *   the app selector and the key bar from [prompt], [suggestions], [selector] and [keyBar], made by
 *   [com.mtwabpin.kolahal.ui.home.TerminalScreen]. The prompt is always on the grid; each of the others
 *   is on the grid or the GUI's own (`tty.suggestions`, `tty.selector`, `tty.keybar`), and goes in
 *   the same place either way, so the grid's columns around it stay where they are.
 * - [preview]: Settings draws home under it while a look setting changes; with [previewTyping]
 *   it looks as if something were typed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TtyHome(
    state: HomeState,
    calls: HomeCalls,
    config: Config,
    configVersion: Int,
    preview: Boolean,
    previewTyping: Boolean,
    /** The shader a preview shows home with, if any. */
    previewShader: String?,
    /** Whether a one-off that plays now plays over a preview too. */
    previewPlays: Boolean,
    hasInput: Boolean,
    status: Status,
    unlocks: Int,
    profiles: List<Profile>,
    todoCount: Int,
    nowPlaying: NowPlaying?,
    pinnedLines: List<StatusLine>,
    search: TerminalViewModel.LogSearch?,
    filter: LogFilter?,
    filterCount: Int,
    undoOffer: UndoOffer?,
    asksForHome: Boolean,
    livePreview: LivePreview?,
    selectorFade: FloatState,
    prompt: @Composable (typing: Boolean) -> Unit,
    suggestions: @Composable (always: Boolean) -> Unit,
    /** A search's chips, right above the prompt; nothing while there is no search. */
    searchChips: @Composable () -> Unit,
    selector: @Composable () -> Unit,
    /** The key bar's rows; home shows and hides them under the prompt (`keybar.show`, `keybar.auto`). */
    keyBar: @Composable () -> Unit,
    logArea: LogArea,
    /** Lab's quick menu over the log, when it is on: the GUI style's, in this style too; told whether the notice shows. */
    quickMenu: (@Composable (notice: Boolean) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val grid = rememberTtyGrid()
    // The grid's width comes from home's own width. Read once it is measured; until then the
    // window's, so the first frame is already close.
    val window = LocalWindowInfo.current.containerSize.width
    var widthPx by remember { mutableIntStateOf(window) }
    val margin = with(density) { GRID_MARGIN.roundToPx() }
    val frame = remember(grid, widthPx, margin) { TtyFrame.of(grid, widthPx, margin) }
    val fontSizeToast = rememberFontSizeToast()
    val saveFontSize by rememberUpdatedState(calls.onSaveFontSize)
    // Made once: a new modifier on each rebuild would stop the log's list from skipping recomposition.
    val pinch = remember(fontSizeToast) {
        Modifier.pinchToZoomFont(
            onChange = { Term.fontSize = it },
            onEnd = { from, to -> saveFontSize(to); fontSizeToast(from, to) })
    }
    val doubleTapOn = remember(configVersion) {
        Gestures.isSet(config[Keys.GESTURE_DOUBLE_TAP])
    }
    // screen.shader: a shader over all of it, the background too. Settings' preview of home has none.
    val shaderName = remember(configVersion) { if (PlainStart.on) ShaderCatalog.OFF else config[Keys.SCREEN_SHADER] }
    // The GUI's app selector (tty.selector gui) is drawn over the picture of a shader that isn't for text, so its
    // icons look as without one. The grid's has no icons: it stays under the shader with the rest of the grid.
    val selectorOnGrid = remember(configVersion) { config[Keys.TTY_SELECTOR] == "tty" }
    val over = rememberOverShader((if (preview) previewShader else shaderName).takeIf { !selectorOnGrid })
    val shader = if (preview && previewShader != null) rememberPeekShader(previewShader, grid, frame.cols, frame.originX, over) else rememberTtyShader(
        shaderName, grid, frame.cols, frame.originX, on = !preview, over = over,
    )

    val played = if (preview) rememberPlayedShader(frame.cols, frame.originX, on = previewPlays)
    else rememberPlayedOnHome(frame.cols, frame.originX, on = !PlainStart.on)
    val shaderMeta = rememberShaderMeta(if (preview) previewShader else shaderName)
    val share = WallpaperChoice.homeShare(
        remember(configVersion) { config[Keys.LOG_WALLPAPER] }, shaderMeta.takeIf { shader != Modifier }
    )
    // Nothing of the phone's wallpaper shows on this page: a live one needn't draw behind it.
    if (!preview) CoverWallpaper(share == 0 && Term.bg.alpha == 1f && LocalTerminalShown.current)

    CompositionLocalProvider(LocalTtyFrame provides frame) {
        Column(
            Modifier
                .fillMaxSize()
                .then(played)
                .then(shader)
                // Marked while a shader reads it, so text and pictures keep their colors ([ShaderMeta.PAGE_ALPHA]).
                .page(
                    // A scene brings its own ground: the phone's wallpaper doesn't show through it ([WallpaperChoice.homeShare]).
                    wallpaper = share,
                    marked = shader != Modifier || played != Modifier,
                )
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .add(WindowInsets(bottom = remember(configVersion) { config[Keys.PROMPT_BOTTOM_PADDING].dp }))
                        // A keyboard over a preview is the page's: home under it stays as it is.
                        .let { if (preview) it else it.union(WindowInsets.ime) },
                )
                .onSizeChanged { widthPx = it.width }
                .testTag("tty-home"),
        ) {
            // A hardware keyboard has these keys already, so the bar follows the on-screen keyboard only.
            val typing = if (preview) previewTyping else (state.promptFocused && WindowInsets.isImeVisible)
            val searching = typing || hasInput
            val showHeader = remember(configVersion) { config[Keys.HEADER_SHOW] }
            // In a page's picture of home, the place of what the page has over it stays free.
            val covered = LocalCoveredTop.current
            UnderCover(covered) {
                if (showHeader) TtyHeader(
                    status = status,
                    unlocks = unlocks,
                    profiles = profiles,
                    todoCount = todoCount,
                    config = config,
                    version = configVersion,
                    onTarget = calls.onHeaderTap,
                    onProfileTap = calls.onProfileTap,
                    onCommand = calls.onHeaderCommand,
                    onSwipeDown = { calls.onGesture(Keys.GESTURE_SWIPE_DOWN) },
                ) else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars.union(WindowInsets.displayCutout)))
            }
            // What's playing and the pinned status lines; hidden while typing, so the suggestions have the room. The rows
            // expand when the first item comes and shrink when the last goes, as they do when typing starts and stops.
            val pinned by rememberHasPinned(nowPlaying, pinnedLines)
            AnimatedVisibility(
                visible = !searching && pinned && covered == null,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                TtyPinned(
                    nowPlaying = nowPlaying,
                    lines = pinnedLines,
                    config = config,
                    version = configVersion,
                    onMediaToggle = calls.onMediaToggle,
                    onMediaNext = calls.onMediaNext,
                    onPinTap = calls.onPinTap,
                    onPinLongPress = calls.onPinLongPress,
                    onRefresh = calls.onRefreshPinned,
                    onMediaLongPress = calls.onMediaLongPress,
                    keepLast = true,
                )
            }
            // What a swipe each way does on a line, as in the gui style: while both are the defaults, with the log
            // first and the pages right of it (in the order home shows), a line swiped as the page turns toward them is
            // copied, not deleted; in a right-to-left layout the sides swap with the page.
            val swipes = rememberLineSwipes(config, configVersion)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val ime = WindowInsets.ime
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(
                            // The selector's area, for the widgets page's selector; only with the keyboard
                            // down, as the strip shows only then.
                            if (!preview) Modifier.onGloballyPositioned {
                                if (ime.getBottom(density) == 0) calls.onSelectorArea(
                                    Rect(0f, it.positionInWindow().y, it.size.width.toFloat(), it.positionInWindow().y + it.size.height),
                                )
                            } else Modifier,
                        ),
                ) {
                    val results = search?.takeIf { !it.isEmpty && !preview }
                    // What was just done, with Undo after a delete or a clear, or "Copied" after a swipe copy: a band
                    // drawn over the log's bottom rows, not a row of its own, so the grid stays where it is when it
                    // comes and goes. While it shows, the log scrolls on into as much room as it covers, so the rows
                    // under it can come up above it ([NoticeRoom]). The jump chip sits right above it.
                    val notice = undoOffer?.text ?: state.swipeNote.takeIf { state.swipeNoteShown }
                    val held = remember { HeldNotice() }
                    val noticeShown = held.update(notice, undo = undoOffer != null)
                    // Read here, so the band is built again when they change (it would skip for the same holder).
                    val noticeText = held.text
                    val noticeUndo = held.undo
                    val room = rememberNoticeRoom(noticeShown)
                    val swipeDown = rememberUpdatedState<() -> Unit> { calls.onGesture(Keys.GESTURE_SWIPE_DOWN) }
                    val logModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - selectorFade.floatValue }
                        .onSizeChanged { calls.onLogWidth(it.width) }
                        .testTag("log")
                        .then(room.modifier)
                        .then(pinch)
                        // A swipe down on a log too short to scroll runs gesture.swipe-down, as on the header and the prompt.
                        .then(if (preview) Modifier else Modifier.swipeDownOnStillLog(state.scroll.list, swipeDown))
                        .pointerInput(doubleTapOn) {
                            detectTapGestures(
                                onDoubleTap = if (doubleTapOn) { _ -> calls.onGesture(Keys.GESTURE_DOUBLE_TAP) } else null,
                            ) { calls.onFocusPrompt() }
                        }
                    val resultsModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - selectorFade.floatValue }
                    logArea(results, swipes, logModifier, resultsModifier)
                    // The notice (made above, with the log), and the jump chip right above it.
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(),
                    ) {
                        // Scrolled away from the newest lines: a chip over the log's bottom jumps back down.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.scroll.awayFromBottom && results == null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.graphicsLayer { alpha = 1f - selectorFade.floatValue },
                        ) {
                            val scope = rememberCoroutineScope()
                            TtyJumpLatest {
                                state.scroll.followNewest = true
                                scope.launch { state.scroll.list.animateScrollToItem(0) }
                            }
                        }
                        // After the log in TalkBack's order, as it is drawn over the log's bottom.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = noticeShown,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            // As much room as it covers, for the log to scroll on into.
                            modifier = Modifier.onSizeChanged { room.max = it.height },
                        ) {
                            TtyNotice(noticeText, undo = noticeUndo, onUndo = calls.onUndo)
                        }
                    }
                    OverShaderBox(over) {
                        selector()
                        quickMenu?.invoke(noticeShown)
                    }
                }
                // Behind the build flag, so R8 removes the updater from the Play build.
                if (BuildConfig.SELF_UPDATE && !preview) TtyUpdateProgress()
                search?.let { TtySearchSummary(it) } ?: filter?.let { TtyFilterBar(it, filterCount, onClear = calls.onClearFilter) }
                val suggestionsAuto = remember(configVersion) { config[Keys.SUGGESTIONS_AUTO] }
                suggestions(!suggestionsAuto || typing)
                searchChips()
            }
            val keyBarAuto = remember(configVersion) { config[Keys.KEYBAR_AUTO] }
            val keyBarOn = remember(configVersion) { config[Keys.KEYBAR_SHOW] }
            if (!preview) {
                val context = LocalContext.current
                // Android's page for the home app: for Android 9, and when its dialog doesn't make Kolahal home.
                val homeSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } }
                val askHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    if (result.resultCode != Activity.RESULT_OK) homeSettings()
                    calls.onRefreshIsHome()
                }
                TtyDefaultHomeBand(asksForHome && livePreview == null) {
                    SetupChecks.homeRoleRequest(context)?.let { askHome.launch(it) } ?: homeSettings()
                }
            }
            TtyLivePreviewBand(if (!preview) livePreview else null)
            prompt(typing)
            // Under the prompt, so it sits on the keyboard like an extra row of keys.
            AnimatedVisibility(
                visible = keyBarOn && (!keyBarAuto || typing),
                enter = expandVertically(expandFrom = Alignment.Bottom) + slideInVertically { it },
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + slideOutVertically { it },
            ) {
                keyBar()
            }
        }
    }
}
