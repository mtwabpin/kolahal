// LAST_UPDATED: [2026-12-25 Fri 00:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.animation.ValueAnimator
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderPhone
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.tty.CellBuffer
import com.mtwabpin.kolahal.terminal.tty.CellStyle
import com.mtwabpin.kolahal.terminal.tty.CellWidth
import com.mtwabpin.kolahal.terminal.tty.screens.PlacedRows
import com.mtwabpin.kolahal.terminal.tty.screens.ScreenData
import com.mtwabpin.kolahal.terminal.tty.screens.ScreenEnv
import com.mtwabpin.kolahal.terminal.tty.screens.ShownLog
import com.mtwabpin.kolahal.terminal.tty.screens.TtyKey
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreen
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.theme.page
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

/** Back after this long away from home, a screen closes instead of going on. */
private const val RESUME_WITHIN_MS = 30_000L

/** The most frames a second a screen gets in battery saver, and on a warm phone. */
private const val SAVER_FPS = 15

/** The longest a screen may rest between frames ([TtyScreen.restMs]). */
private const val MAX_REST_MS = 5_000L

/**
 * Runs the screen [name] (`matrix`, `clock`…) over home, on one grid that fills the page, in the
 * terminal's font, size and theme.
 * - The frame loop runs only while home is resumed, its window has focus and the log page is
 *   shown: the screen off, another app or the widgets page pause it. Back within 30 s, the same
 *   screen goes on; later, it closes.
 * - It closes on a tap, Back, or any key the screen doesn't use. [onClose] gets null for a tap,
 *   Back or the program's end; for a key, the character it typed ("" for none, and for q), which
 *   goes on into the prompt, so typing is never lost.
 * - In battery saver a screen gets at most 15 frames a second. With Android's "Remove animations"
 *   on, or when the phone is hot, a moving screen shows one still frame and a hint instead.
 * - It never keeps the screen on.
 *
 * A screen that says it rests ([TtyScreen.restMs]) is woken only after that; one that places its rows
 * ([PlacedRows]) has each drawn where it says.
 *
 * As the idle screensaver ([saver]), any touch or key only closes it: a key is not typed into the
 * prompt ([onClose] gets null), and leaving home, turning the page or the screen going off closes
 * it at once instead of pausing it.
 *
 * [data] is what `boot`, `top` and `decode` show; [clock24] is `clock.24h`;
 * [shader] is `screen.shader` ([rememberTtyShader]).
 * [seeThrough]: home shows under the screen, which draws little or nothing itself (`decode` in the gui style).
 * [make] makes the screen for [name]: one of Kolahal's, or a script's (`tty.screen`).
 */
@Composable
fun TtyScreenHost(
    name: String,
    data: ScreenData,
    clock24: Boolean,
    onClose: (typed: String?) -> Unit,
    modifier: Modifier = Modifier,
    saver: Boolean = false,
    shader: String = ShaderCatalog.OFF,
    seeThrough: Boolean = false,
    make: (String) -> TtyScreen? = TtyScreens::named,
) {
    val close by rememberUpdatedState(onClose)
    val screen = remember(name) { make(name) }
    if (screen == null) {
        LaunchedEffect(name) { close(null) }
        return
    }
    val state = remember(screen) { HostState() }
    val context = LocalContext.current
    val grid = rememberTtyGrid()
    val metrics = grid.metrics
    val painter = grid.painter
    // The grid's area: the page less the system bars and the camera cutout.
    var area by remember { mutableStateOf(IntSize.Zero) }
    var areaX by remember { mutableIntStateOf(0) }
    var areaY by remember { mutableIntStateOf(0) }
    val cols = if (area.width > 0) metrics.cols(area.width) else 0
    val rows = if (area.height > 0) metrics.rows(area.height) else 0
    // Each frame that changed a row bumps this, and the draw below reads it, so only the drawing runs again.
    var frames by remember { mutableIntStateOf(0) }

    val shown = LocalTerminalShown.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Why a moving screen shows one still frame; null when it moves, and for a screen that never does.
    val still = remember(screen) {
        val heat = ShaderPhone.heat(context.getSystemService(PowerManager::class.java))
        if (screen.animated) whyStill(ValueAnimator.areAnimatorsEnabled(), ShaderPhone.hot(heat)) else null
    }
    val fps = remember(screen) {
        val power = context.getSystemService(PowerManager::class.java)
        val fewer = power?.isPowerSaveMode == true || ShaderPhone.warm(ShaderPhone.heat(power))
        (if (fewer) minOf(screen.fps, SAVER_FPS) else screen.fps).coerceIn(1, 60)
    }

    LaunchedEffect(state, cols, rows, shown, focused) {
        // The screensaver doesn't wait for home to come back: it is over once home is left.
        if (saver && state.started && (!shown || !focused)) {
            close(null)
            return@LaunchedEffect
        }
        if (cols == 0 || rows == 0 || !shown || !focused) return@LaunchedEffect
        val buffer = state.buffer
        if (!state.started) {
            buffer.resize(cols, rows)
            screen.start(
                ScreenEnv(
                    cols, rows, Random(SystemClock.uptimeMillis()), System::currentTimeMillis, clock24, data,
                    cellW = metrics.cellW,
                    cellH = metrics.cellH,
                    log = { data.log?.read(metrics.cellW, metrics.cellH)?.let(state::inArea) },
                )
            )
            state.started = true
        } else if (buffer.cols != cols || buffer.rows != rows) {
            buffer.resize(cols, rows)
            screen.resize(cols, rows)
            state.stillDrawn = false
        }
        if (still != null) {
            if (!state.stillDrawn) {
                screen.still(buffer)
                hint(buffer, still)
                state.stillDrawn = true
                frames++
            }
            // A still frame that shows something that changes is drawn again now and then.
            if (screen.stillEveryMs > 0) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    screen.still(buffer)
                    if (!buffer.dirty.isEmpty) {
                        hint(buffer, still)
                        frames++
                    }
                    delay(screen.stillEveryMs)
                }
            }
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (state.pausedAt != 0L && SystemClock.uptimeMillis() - state.pausedAt > RESUME_WITHIN_MS) {
                close(null)
                return@repeatOnLifecycle
            }
            if (state.pausedAt != 0L) screen.resumed()
            state.pausedAt = 0L
            val frameMs = 1_000L / fps
            var last = -1L
            var rest = 0L
            try {
                while (true) {
                    val now = withFrameNanos { it } / 1_000_000L
                    // A long gap (a pause) counts as one frame, so nothing jumps.
                    val delta = if (last < 0) frameMs else (now - last).coerceIn(0L, 250L + rest)
                    last = now
                    state.time += delta
                    val going = screen.frame(buffer, state.time, delta)
                    if (!buffer.dirty.isEmpty) frames++
                    if (!going) {
                        close(null)
                        break
                    }
                    // Sleep until about the next frame this screen wants, rather than wake at every vsync.
                    // Frame times are in System.nanoTime's time base.
                    // In a test, frames have their own clock: there `spent` means nothing, and is left out, so
                    // that the loop still waits between frames.
                    val spent = (System.nanoTime() / 1_000_000L - now).takeIf { it in 0L..250L } ?: 0L
                    // A screen at rest sleeps longer.
                    rest = screen.restMs.coerceIn(0L, MAX_REST_MS)
                    delay((maxOf(frameMs, rest) - spent - 4).coerceAtLeast(0L))
                }
            } finally {
                state.pausedAt = SystemClock.uptimeMillis()
            }
        }
    }
    // The screen takes the focus from the prompt, so a hardware keyboard's keys come here (and the
    // on-screen keyboard goes down). Its focus target is attached after the first frame.
    LaunchedEffect(screen) {
        withFrameNanos { }
        runCatching { state.focus.requestFocus() }
    }
    androidx.compose.runtime.DisposableEffect(screen) {
        onDispose { screen.stop() }
    }
    // The screensaver closes as home goes: another app, the screen off, the recent apps.
    if (saver) androidx.compose.runtime.DisposableEffect(lifecycle) {
        val watch = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) close(null) }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }
    BackHandler { close(null) }
    val shaderLook = rememberTtyShader(shader, grid, home = false)
    // A one-off shader is drawn here then, not on home.
    if (!seeThrough) androidx.compose.runtime.DisposableEffect(Unit) {
        ShaderPlay.cover(true)
        onDispose { ShaderPlay.cover(false) }
    }

    val played = rememberPlayedShader(on = !seeThrough)

    Box(
        modifier
            .fillMaxSize()
            .then(played)
            .then(shaderLook)
            // Marked while a shader reads it ([ShaderMeta.PAGE_ALPHA]).
            .then(if (seeThrough) Modifier else Modifier.page(marked = shaderLook != Modifier || played != Modifier))
            .semantics {
                contentDescription = if (saver) "Screensaver: ${screen.title}" else screen.title
                onClick(label = "close") { close(null); true }
            }
            .pointerInput(screen, metrics) {
                // Any touch is the screen's: a tap that it doesn't use closes it. Nothing reaches home below.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    val col = ((down.position.x - areaX - state.originX) / metrics.cellW).toInt()
                    val row = ((down.position.y - areaY - state.originY) / metrics.cellH).toInt()
                    if (!screen.tap(col, row)) close(null)
                }
            }
            .onKeyEvent { e -> onKey(e, screen, saver, close) }
            .focusRequester(state.focus)
            .focusable(),
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .onPlaced {
                    val at = it.positionInParent()
                    areaX = at.x.toInt()
                    areaY = at.y.toInt()
                    area = it.size
                    state.place = it
                }
                .drawBehind {
                    if (frames < 0 || !state.started) return@drawBehind
                    val buffer = state.buffer
                    // The leftover pixels go evenly to both sides, so the grid sits in the middle.
                    state.originX = ((size.width - buffer.cols * metrics.cellW) / 2f).toInt().coerceAtLeast(0)
                    state.originY = ((size.height - buffer.rows * metrics.cellH) / 2f).toInt().coerceAtLeast(0)
                    drawIntoCanvas {
                        val canvas = it.nativeCanvas
                        val x = state.originX.toFloat()
                        val y = state.originY.toFloat()
                        if (screen !is PlacedRows) {
                            painter.draw(canvas, buffer, x, y)
                        } else {
                            // Each row where the screen wants it.
                            for (row in 0 until buffer.rows) {
                                val top = screen.rowTop(row)
                                if (top == PlacedRows.UNPLACED) painter.draw(canvas, buffer, x, y, row, row + 1)
                                else painter.draw(canvas, buffer, screen.rowLeft.toFloat(), (top - row * metrics.cellH).toFloat(), row, row + 1)
                            }
                        }
                    }
                },
        )
    }
}

/** What the host keeps for one screen across recompositions and pauses. */
private class HostState {
    val buffer = CellBuffer(1, 1)
    val focus = FocusRequester()
    var started = false
    var stillDrawn = false

    /** The screen's own time, in ms: it stands still while the screen is paused. */
    var time = 0L

    /** When the loop last stopped (uptime ms), or 0 while it runs. */
    var pausedAt = 0L

    /** Where the grid's first cell is in its area, in px. */
    var originX = 0
    var originY = 0

    /** Where the area itself is. */
    var place: LayoutCoordinates? = null

    /** [log]'s place in the window as its place in the area. Null while the area has none. */
    fun inArea(log: ShownLog): ShownLog? {
        val at = place?.takeIf { it.isAttached }?.positionInWindow() ?: return null
        return log.minus(at.x.roundToInt(), at.y.roundToInt())
    }
}

/** Why a screen that moves stands still: Android's animations are off, or the phone is [hot]. Null when it may move. */
internal fun whyStill(animations: Boolean, hot: Boolean): String? = when {
    !animations -> "Animations are off"
    hot -> "The phone is hot"
    else -> null
}

/**
 * The rows that say why nothing moves ([whyStill]) and that a tap closes the screen: one where it fits in [cols]. With
 * large text the two are on rows of their own, and what is still too wide goes on below, broken between words.
 */
internal fun hintRows(why: String, cols: Int): List<String> {
    val one = "$why · $TAP_TO_CLOSE"
    if (CellWidth.total(one) <= cols) return listOf(one)
    return listOf(why, TAP_TO_CLOSE).flatMap { text ->
        text.split(' ').fold(emptyList<String>()) { rows, word ->
            val longer = rows.lastOrNull()?.let { "$it $word" }
            if (longer != null && CellWidth.total(longer) <= cols) rows.dropLast(1) + longer else rows + word
        }
    }
}

private const val TAP_TO_CLOSE = "tap to close"

/** The bottom rows say [why] nothing moves. */
private fun hint(buffer: CellBuffer, why: String) {
    val texts = hintRows(why, buffer.cols).takeLast(buffer.rows)
    val top = buffer.rows - texts.size
    buffer.fill(0, top, buffer.cols, texts.size, CellBuffer.EMPTY, CellStyle.PLAIN)
    texts.forEachIndexed { i, text ->
        val col = ((buffer.cols - CellWidth.total(text)) / 2).coerceAtLeast(0)
        buffer.put(col, top + i, text, CellStyle.of(Ink.DIM))
    }
}

/**
 * A hardware key: the screen's if it uses it; else it closes the screen. A key that types a
 * character goes on into the prompt, except q (which quits, as in less and top) and a space.
 * Back and the phone's own keys (volume, media) are left to Android.
 *
 * The screensaver ([saver]) closes on any key and types nothing. The phone's own keys close it
 * too, and still do their job (the volume changes).
 */
private fun onKey(e: KeyEvent, screen: TtyScreen, saver: Boolean, close: (String?) -> Unit): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Back) return false
    if (saver) {
        close(null)
        return !e.nativeKeyEvent.isSystem
    }
    if (e.nativeKeyEvent.isSystem) return false
    val code = e.utf16CodePoint
    val typed = code > 0x20 && !Character.isISOControl(code) && !e.isCtrlPressed && !e.isAltPressed && !e.isMetaPressed
    val key = when {
        typed -> TtyKey.Typed(code.toChar())
        e.key == Key.Enter || e.key == Key.NumPadEnter -> TtyKey.Named.ENTER
        e.key == Key.Escape -> TtyKey.Named.ESCAPE
        e.key == Key.Spacebar -> TtyKey.Named.SPACE
        e.key == Key.DirectionUp -> TtyKey.Named.UP
        e.key == Key.DirectionDown -> TtyKey.Named.DOWN
        e.key == Key.DirectionLeft -> TtyKey.Named.LEFT
        e.key == Key.DirectionRight -> TtyKey.Named.RIGHT
        e.key == Key.Tab -> TtyKey.Named.TAB
        e.key == Key.Delete || e.key == Key.Backspace -> TtyKey.Named.DELETE
        else -> TtyKey.Named.OTHER
    }
    if (screen.key(key)) return true
    // "" says a key closed it, so the prompt takes the focus back for the keyboard.
    close(if (typed && code != 'q'.code) String(Character.toChars(code)) else "")
    return true
}
