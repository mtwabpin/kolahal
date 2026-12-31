// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.KeyBarKey
import com.mtwabpin.kolahal.terminal.Scramble
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.LocalBottomCorners
import com.mtwabpin.kolahal.ui.theme.LocalHomePage
import com.mtwabpin.kolahal.ui.theme.ScreenCorners
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.cornerX
import com.mtwabpin.kolahal.ui.theme.windowBottomCorners
import kotlin.math.roundToInt

/** The room each end of the prompt keeps from the screen's edge, and from a rounded corner past what it hides. */
private val PROMPT_PAD = 12.dp

/** Room kept clear past what a rounded corner hides, as the header keeps at the top. */
private val CORNER_GAP = 4.dp

/**
 * How far an end of the prompt moves in for the screen's rounded bottom corners, in pixels. It is
 * separate from Compose so it can be tested.
 */
internal object PromptEnds {
    /**
     * The pixels added to an end's [pad] where the screen's corner hides [hidden] pixels over the
     * line's text ([ScreenCorners]). The end then stands [gap] past what is hidden, as the header's
     * ends do (HeaderLayout.zones), and never nearer the edge than [pad]. 0 where the corner hides
     * nothing.
     */
    fun extra(hidden: Int, pad: Int, gap: Int): Int =
        if (hidden > 0) (hidden + gap - pad).coerceAtLeast(0) else 0
}

/**
 * The prompt line's vertical swipes, in both styles: one that ends more than 48 dp up runs [onUp]
 * (`gesture.swipe-up`), one that ends more than 48 dp down runs [onDown] (`gesture.swipe-down`).
 * A null action means it is set to none; with both null no detector is added, so nothing can misfire. The
 * line's taps, and dragging along the text to move the cursor or select, are not vertical drags,
 * so they work as before.
 */
internal fun Modifier.promptSwipes(onUp: (() -> Unit)?, onDown: (() -> Unit)?): Modifier =
    if (onUp == null && onDown == null) this else pointerInput(onUp, onDown) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                val swipe = 48.dp.toPx()
                when {
                    total < -swipe -> onUp?.invoke()
                    total > swipe -> onDown?.invoke()
                }
            },
        ) { _, dy -> total += dy }
    }

/**
 * What makes two taps a double tap on the prompt. It is separate from Compose so it can be tested.
 * The limits are Android's: the long-press time, the touch slop, the double-tap times and the
 * double-tap slop.
 */
internal object PromptTaps {
    /**
     * A press is a tap when it is let go before [longPressMs] and never moved more than [touchSlop]
     * from where it went down ([farthest] is the most it moved). A longer press is a long press, and a
     * press that moves is a drag.
     */
    fun isTap(downMs: Long, upMs: Long, farthest: Float, longPressMs: Long, touchSlop: Float): Boolean =
        upMs - downMs < longPressMs && farthest <= touchSlop

    /**
     * A tap that goes down at [downMs], ([x], [y]), makes a double tap with the tap before it, let go
     * at [lastUpMs] after going down at ([lastX], [lastY]): it comes from [minGapMs] to [maxGapMs]
     * after that one was let go, and no more than [doubleTapSlop] away from it.
     */
    fun isSecondTap(
        lastUpMs: Long,
        lastX: Float,
        lastY: Float,
        downMs: Long,
        x: Float,
        y: Float,
        minGapMs: Long,
        maxGapMs: Long,
        doubleTapSlop: Float,
    ): Boolean {
        val gap = downMs - lastUpMs
        val dx = x - lastX
        val dy = y - lastY
        return gap in minGapMs..maxGapMs && dx * dx + dy * dy <= doubleTapSlop * doubleTapSlop
    }
}

/**
 * Android's double-tap slop (ViewConfiguration's DOUBLE_TAP_SLOP): how far apart two taps may be.
 * Compose's ViewConfiguration has no such value.
 */
private val DOUBLE_TAP_SLOP = 100.dp

/**
 * A double tap on the prompt runs [onDoubleTap] (`gesture.prompt-double-tap`), when [armed] says so
 * at the second tap (the prompt is empty). A null action means it is set to none: then no detector
 * is added, so nothing can misfire. Both taps must go down where [within] says (given the place in
 * what this is put on): the line's own buttons are not the prompt. The detector keeps the first
 * [armed] and [within] it is given, so they must read what they need as it is then, not a copy
 * taken when they were made.
 *
 * It reads the touches on the Initial pass, before the text field, and consumes none but the second
 * tap on a prompt that is [armed]: the field would open its Paste bar on it. So the first tap
 * focuses the field, and a long press, a drag or a selection work as they did. The action runs when
 * the second tap is let go.
 *
 * The keyboard is the exception: after the first tap it waits ([wait]) until no second one can come,
 * or that one would go to its keys. Not with the keyboard up already ([keyboardUp]).
 */
internal fun Modifier.promptDoubleTap(
    armed: () -> Boolean,
    within: (Offset) -> Boolean = { true },
    wait: KeyboardWait? = null,
    keyboardUp: () -> Boolean = { false },
    onDoubleTap: (() -> Unit)?,
): Modifier =
    if (onDoubleTap == null) this else pointerInput(onDoubleTap) {
        val config = viewConfiguration
        val doubleTapSlop = DOUBLE_TAP_SLOP.toPx()
        // The last tap that may be the first of a double tap: when it was let go, and where it went down.
        var lastUpMs = -1L
        var lastX = 0f
        var lastY = 0f
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            wait?.pressed(config.longPressTimeoutMillis)
            val follows = lastUpMs >= 0 && within(down.position) && PromptTaps.isSecondTap(
                lastUpMs, lastX, lastY,
                down.uptimeMillis, down.position.x, down.position.y,
                config.doubleTapMinTimeMillis, config.doubleTapTimeoutMillis, doubleTapSlop,
            )
            if (follows && armed()) down.consume()
            // How far the finger itself moved, added up event by event. Each event's two positions are
            // worked out from where the line is at that event, so a line sliding up with the keyboard
            // under a still finger adds nothing, as in Compose's own drag detectors.
            var travel = Offset.Zero
            var farthest = 0f
            var oneFinger = true
            var upMs = -1L
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.size > 1) oneFinger = false
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                travel += change.position - change.previousPosition
                farthest = maxOf(farthest, travel.getDistance())
                if (!change.pressed) {
                    upMs = change.uptimeMillis
                    break
                }
            }
            val tap = upMs >= 0 && oneFinger && within(down.position) &&
                PromptTaps.isTap(down.uptimeMillis, upMs, farthest, config.longPressTimeoutMillis, config.touchSlop)
            if (tap && follows) {
                // A third tap starts again: it is the first of the next double tap.
                lastUpMs = -1L
                val runs = armed()
                if (runs) {
                    wait?.doubleTap()
                    onDoubleTap()
                } else wait?.end(show = true)
            } else if (tap) {
                lastUpMs = upMs
                lastX = down.position.x
                lastY = down.position.y
                // A second tap too far from the first: the keyboard waited long enough.
                if (wait?.isWaiting == true) wait.end(show = true)
                else if (armed() && !keyboardUp()) wait?.firstTap(config.doubleTapTimeoutMillis)
            } else {
                lastUpMs = -1L
                wait?.end(show = true)
            }
        }
    }

/**
 * A long press on the prompt runs [onLongPress] (`gesture.prompt-long-press`), when [armed] says so (the prompt is empty),
 * as soon as it is one: the finger is still down. A null action means it is set to none: then no detector is added. The
 * finger must go down where [within] says, as for [promptDoubleTap], and stay within the touch slop. The detector keeps the
 * first [armed] and [within] it is given, too.
 *
 * It reads the touches on the Initial pass and consumes none before it runs, so taps, swipes and drags work as they did.
 * What is left of the touch then is its own: letting go is no tap on the text field, which would bring the keyboard up.
 * The field has a long press of its own at the same moment, its Paste bar, which [LongPressLeft] keeps away.
 */
internal fun Modifier.promptLongPress(
    armed: () -> Boolean,
    within: (Offset) -> Boolean = { true },
    onLongPress: (() -> Unit)?,
): Modifier =
    if (onLongPress == null) this else pointerInput(onLongPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!within(down.position) || !armed()) return@awaitEachGesture
            // Added up event by event, as in [promptDoubleTap]: the line may slide under a still finger.
            var travel = Offset.Zero
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull()
                    if (change == null || change.id != down.id || !change.pressed) break
                    travel += change.position - change.previousPosition
                    if (travel.getDistance() > viewConfiguration.touchSlop) break
                }
            }
            if (ended != null || !armed()) return@awaitEachGesture
            onLongPress()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }

/**
 * Around the prompt's text field: while [armed], its own long press never comes, so `gesture.prompt-long-press` has it alone
 * ([promptLongPress]). With no such action ([on] is false) the field is as ever. [armed] is asked at each touch, so typing
 * composes nothing here. [promptLongPress] and [promptDoubleTap] go on what is around this, as they need the usual time.
 */
@Composable
internal fun LongPressLeft(on: Boolean, armed: () -> Boolean, field: @Composable () -> Unit) {
    val usual = LocalViewConfiguration.current
    val now by rememberUpdatedState(armed)
    val left = remember(usual) {
        object : ViewConfiguration by usual {
            override val longPressTimeoutMillis: Long get() = if (now()) NO_LONG_PRESS_MS else usual.longPressTimeoutMillis
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides if (on) left else usual, content = field)
}

/** A long press after an hour: none. */
private const val NO_LONG_PRESS_MS = 3_600_000L

/**
 * [extra] more pixels of room before the content ([atStart]) or after it, inside what comes before
 * this in the chain, so a tap target there grows by it. [extra] is read when laid out, so a change
 * measures again without composing.
 */
private fun Modifier.room(atStart: Boolean, extra: () -> Int) = layout { measurable, constraints ->
    val px = extra().coerceAtLeast(0)
    val p = measurable.measure(constraints.offset(horizontal = -px))
    layout(constraints.constrainWidth(p.width + px), p.height) { p.placeRelative(if (atStart) px else 0, 0) }
}

/**
 * What the prompt asks of the on-screen keyboard, in both styles. With no [suggestions] (`keyboard.suggestions`) it is a
 * password's field: that is the reliable way to turn corrections and suggestions off. But some keyboards have no voice typing
 * there and don't say the key under the finger, so with a [screenReader] on it is a text field, which asks for no corrections.
 */
internal fun promptKeyboard(suggestions: Boolean, screenReader: Boolean) = KeyboardOptions(
    autoCorrectEnabled = suggestions,
    capitalization = KeyboardCapitalization.None,
    keyboardType = if (suggestions || screenReader) KeyboardType.Text else KeyboardType.Password,
    imeAction = ImeAction.Go,
)

/**
 * The prompt line: `$ ` (quick actions), the text field, the clear button while there is text, and
 * the key bar toggle. When the line stands where the screen's rounded bottom corners cut it (the
 * keyboard down, the line at the screen's bottom), the `$` and the toggle move in past what the
 * corners hide over the line's text, 4 dp clear, as the header does at the top
 * ([LocalBottomCorners], [PromptEnds]); their tap targets keep reaching where they did. A line above
 * the corners keeps its place.
 */
@Composable
internal fun Prompt(
    vm: TerminalViewModel,
    focus: FocusRequester,
    /** Text shown read-only instead of the typed input. Used when Settings previews home as if typing. */
    previewText: String? = null,
    keyboardOptions: KeyboardOptions,
    onFocus: (Boolean) -> Unit,
    height: Dp,
    keyBarOn: Boolean,
    onQuick: () -> Unit,
    onToggleKeyBar: () -> Unit,
    onTapPrompt: () -> Unit,
    /** `gesture.swipe-up` on the line, or null when none is set. */
    onSwipeUp: (() -> Unit)?,
    /** `gesture.swipe-down` on the line, or null when none is set. */
    onSwipeDown: (() -> Unit)?,
    /** `gesture.prompt-double-tap` on the empty text field, or null when none is set. */
    onDoubleTap: (() -> Unit)?,
    /** `gesture.prompt-long-press` on the empty text field, or null when none is set. */
    onLongPress: (() -> Unit)?,
    /** The keyboard, which waits for a second tap ([promptDoubleTap]). */
    wait: KeyboardWait,
    keyboardUp: () -> Boolean,
    configVersion: Int,
    scramble: Scramble?,
) {
    // The rest of the best match, after what is typed (`prompt.ghost`).
    val ghost = if (previewText != null) null else rememberGhost(vm, configVersion, scramble)
    val pull = remember { GhostPull() }
    // Where the typed text ends in the field, in pixels. Kept without state: the field is laid out before what reads it ([GhostLine]).
    val typedEnd = remember { floatArrayOf(0f) }
    val promptStyle = Term.promptText.copy(fontSize = (Term.fontSize + 2).sp)
    // Use drawn icons, like the header does. As text, ✕ and ⌨ come from a fallback symbol font
    // and look hand-drawn.
    val iconSize = (Term.fontSize + 6).dp
    // The screen's rounded bottom corners: a test's, else the window's, read where the line is placed.
    val view = LocalView.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val givenCorners = LocalBottomCorners.current
    val homePage = LocalHomePage.current
    // The line's place in the window, once it is placed. Its x is on home's page, which slides while
    // home turns to the widgets page (cornerX), so the ends keep their place on the page as it slides.
    var placed by remember { mutableStateOf<IntRect?>(null) }
    // The rows of the line's text (or its icons, if taller), centered in the line.
    val contentPx = with(density) { maxOf(promptStyle.lineHeight.toPx(), iconSize.toPx()) }.toInt()
    val pad = with(density) { PROMPT_PAD.roundToPx() }
    val gap = with(density) { CORNER_GAP.roundToPx() }
    // The pixels the start (the `$`) and the end (the toggle) move in. They change only when the
    // line moves into the corners or out, so the keyboard's animation measures the line again only then.
    val ends by remember(givenCorners, view, rtl, contentPx, pad, gap) {
        derivedStateOf {
            val at = placed ?: return@derivedStateOf 0 to 0
            val corners = givenCorners ?: windowBottomCorners(view)
            val top = at.top + (at.height - contentPx) / 2
            val bottom = top + contentPx
            val left = PromptEnds.extra(ScreenCorners.hiddenBottomLeft(corners.left, top, bottom, edge = at.left), pad, gap)
            val right = PromptEnds.extra(ScreenCorners.hiddenBottomRight(corners.right, top, bottom, edge = at.right), pad, gap)
            if (rtl) right to left else left to right
        }
    }
    val longPress = if (previewText == null) onLongPress else null
    // The text field's left and right sides on the line, in pixels, once it is placed ([promptDoubleTap]).
    val fieldSides = remember { floatArrayOf(0f, 0f) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            // The line is as tall as [height] or the text, whichever is taller. The $, ✕ and ⌨
            // targets fill this height, so a tap anywhere in it hits them.
            .height(IntrinsicSize.Min)
            .onPlaced {
                val x = cornerX(it, homePage).roundToInt()
                val y = it.positionInWindow().y.roundToInt()
                placed = IntRect(x, y, x + it.size.width, y + it.size.height)
            }
            // A swipe up on the prompt line runs gesture.swipe-up, a swipe down gesture.swipe-down
            // (as on the header). Only on the line itself: the navigation bar under it is padding
            // outside it. With both set to none the detector is not added at all, so it cannot misfire.
            .promptSwipes(onSwipeUp, onSwipeDown)
            // A swipe right takes the ghost text while it shows; any other sideways swipe turns home's page.
            .ghostSwipe(ghost, pull, vm::takeGhost)
            // A double tap on the empty prompt runs gesture.prompt-double-tap: anywhere on the line's
            // height, between the text field's sides, so a tap just over or under the text counts and
            // the `$` and the buttons at the end keep their own taps. The line's and the field's own
            // taps work as before, but the keyboard comes up a moment later. Not while Settings
            // previews home.
            .promptDoubleTap(
                armed = { vm.input.text.isEmpty() },
                within = { at -> at.x >= fieldSides[0] && at.x < fieldSides[1] },
                wait = wait,
                keyboardUp = keyboardUp,
                onDoubleTap = if (previewText == null) onDoubleTap else null,
            )
            // A long press there runs gesture.prompt-long-press.
            .promptLongPress(
                armed = { vm.input.text.isEmpty() },
                within = { at -> at.x >= fieldSides[0] && at.x < fieldSides[1] },
                onLongPress = longPress,
            )
            // A hardware keyboard's focus passes the row by: it only leads to the field in it.
            .focusProperties { canFocus = false }
            .clickable(onClick = onTapPrompt)
            // The vertical space comes from [height] (centered), so small values really make the line
            // shorter. There is no side padding: the $ and ⌨ targets reach the screen edges and pad
            // their own text and icon.
            .padding(top = 2.dp, bottom = 2.dp),
    ) {
        // A tap on `$` opens quick actions (settings, battery, profiles, …), within thumb reach.
        // A screen reader hears "Quick actions", not "dollar".
        Text(
            "$ ",
            style = promptStyle.copy(color = Term.prompt, fontWeight = FontWeight.Bold),
            modifier = Modifier
                .testTag("prompt-quick")
                .semantics { contentDescription = "Quick actions" }
                .clickable(onClickLabel = "Open", role = Role.Button, onClick = onQuick)
                // Past a rounded corner, the `$` moves in; the target still reaches the screen edge.
                .room(atStart = true) { ends.first }
                .fillMaxHeight()
                .padding(start = PROMPT_PAD, end = 2.dp)
                .wrapContentHeight(),
        )
        LongPressLeft(on = longPress != null, armed = { vm.input.text.isEmpty() }) {
            BasicTextField(
                value = previewText?.let { TextFieldValue(it, TextRange(it.length)) } ?: vm.input,
                onValueChange = if (previewText == null) vm::onInputChange else { _ -> },
                readOnly = previewText != null,
                singleLine = true,
                textStyle = promptStyle,
                cursorBrush = SolidColor(Term.prompt),
                keyboardOptions = keyboardOptions,
                keyboardActions = KeyboardActions(onGo = { vm.submit() }),
                onTextLayout = { typedEnd[0] = it.getCursorRect(it.layoutInput.text.length).left },
                decorationBox = { field -> GhostLine(ghost, pull, promptStyle, { typedEnd[0] }, field) },
                modifier = Modifier.noAutofill()
                    .fieldName("Command")
                    .weight(1f)
                    // Where the field is on the line, for the double tap. Kept without state: nothing is drawn from it.
                    .onPlaced {
                        fieldSides[0] = it.positionInParent().x
                        fieldSides[1] = fieldSides[0] + it.size.width
                    }
                    .testTag("prompt")
                    .ghostAction(ghost, vm::takeGhost)
                    .focusRequester(focus)
                    .onFocusChanged { onFocus(it.isFocused) }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            e.key == Key.DirectionUp -> {
                                vm.historyUp(); true
                            }

                            e.key == Key.DirectionDown -> {
                                vm.historyDown(); true
                            }

                            // At the end of the line, as in fish. Anywhere else it moves the cursor.
                            e.key == Key.DirectionRight && !e.isShiftPressed && !e.isCtrlPressed -> vm.fillGhost()

                            // To what is before the prompt, as on any screen.
                            e.key == Key.Tab && e.isShiftPressed -> false

                            e.key == Key.Tab -> {
                                vm.complete(); true
                            }

                            e.key == Key.Escape -> {
                                vm.escape(); true
                            }

                            e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                                vm.submit(); true
                            }

                            e.isCtrlPressed && e.key == Key.L -> {
                                vm.clearScreen(); true
                            }

                            e.isCtrlPressed && e.key == Key.U -> {
                                vm.escape(); true
                            }

                            e.isCtrlPressed && e.key == Key.A -> {
                                vm.onKeyBar(KeyBarKey.HOME); true
                            }

                            e.isCtrlPressed && e.key == Key.E -> {
                                vm.onKeyBar(KeyBarKey.END); true
                            }

                            else -> false
                        }
                    },
            )
        }
        // The clear button. Without the key bar, touch typing has no Esc key.
        if ((previewText ?: vm.input.text).isNotEmpty()) {
            // The touch target extends to the left. The icon sits at its right end, close to ⌨.
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .testTag("prompt-clear")
                    .fillMaxHeight()
                    .clickable(onClickLabel = "clear the prompt", role = Role.Button) { vm.escape() }
                    .padding(start = 16.dp, end = 8.dp),
            ) {
                Image(
                    painterResource(R.drawable.ic_close),
                    contentDescription = "Clear",
                    colorFilter = ColorFilter.tint(Term.dim),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        // The key bar toggle (keybar.show). It is dim while the bar is off. The icon lines up with
        // the log's right edge, and the touch target reaches the screen edge.
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier
                .testTag("keybar-toggle")
                .fillMaxHeight()
                .clickable(onClickLabel = "toggle key bar", role = Role.Button, onClick = onToggleKeyBar)
                // Its color alone says whether the bar shows.
                .semantics { stateDescription = if (keyBarOn) "On" else "Off" }
                // Past a rounded corner, the icon moves in; the target still reaches the screen edge.
                .room(atStart = false) { ends.second }
                .padding(start = 8.dp, end = PROMPT_PAD),
        ) {
            Image(
                painterResource(R.drawable.ic_keyboard),
                contentDescription = "Key bar",
                colorFilter = ColorFilter.tint(if (keyBarOn) Term.prompt else Term.dim),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
