/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.home

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * How a row feels under the finger, drawn only: nothing changes in its layout or composition.
 * - Held, after a moment, it lifts a little until a long press would open its menu: it shrinks to
 *   [PressFeel.SCALE], its corners round and, on a [surface], it sits on a card with a soft [shadow]. Then it
 *   settles back on [settle], also when the finger lifts, moves away or the row is scrolled or swiped. With the
 *   phone's animations off it doesn't lift.
 * - With [tick], a line that is swiped ticks the moment it crosses a third of its width, where letting go acts,
 *   and again if it crosses back ([PressFeel.acts]).
 * - [gutter], when given, is the log line's gutter bar, drawn here so it lifts with the line.
 *
 * Nothing is made until the row is first pressed: the node keeps a few fields and draws its content as it is.
 */
internal fun Modifier.pressLift(
    settle: FiniteAnimationSpec<Float>,
    surface: Color = Color.Unspecified,
    shadow: Boolean = false,
    gutter: Color = Color.Unspecified,
    tick: Boolean = false,
): Modifier = this then PressLiftElement(settle, surface, shadow, gutter, tick)

/** How a held row lifts and when a swiped line ticks. Pure, so it is tested on the JVM (PressFeelTest). */
internal object PressFeel {
    /** How small a held row gets. */
    const val SCALE = 0.98f

    /** Its corners, fully lifted. */
    val CORNER = 12.dp

    /** How long a press waits before the row starts to lift: a tap is over by then. */
    const val WAIT_MS = 100L

    /** How far a row lifted by [held] (0 to 1) is scaled. */
    fun scale(held: Float): Float = 1f - (1f - SCALE) * held.coerceIn(0f, 1f)

    /** Whether a line moved [moved] pixels in a row [width] pixels wide acts when let go: past a third. */
    fun acts(moved: Float, width: Int): Boolean = width > 0 && abs(moved) > width / 3f
}

/** The tick as the line crosses a third: the segment tick where the phone has it (Android 14), the clock tick before. */
private val CROSSING_TICK =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK
    else HapticFeedbackConstants.CLOCK_TICK

private data class PressLiftElement(
    val settle: FiniteAnimationSpec<Float>,
    val surface: Color,
    val shadow: Boolean,
    val gutter: Color,
    val tick: Boolean,
) : ModifierNodeElement<PressLiftNode>() {
    override fun create() = PressLiftNode(settle, surface, shadow, gutter, tick)

    override fun update(node: PressLiftNode) {
        node.settle = settle
        node.surface = surface
        node.shadow = shadow
        node.gutter = gutter
        node.tick = tick
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressLift"
    }
}

private class PressLiftNode(
    var settle: FiniteAnimationSpec<Float>,
    var surface: Color,
    var shadow: Boolean,
    var gutter: Color,
    var tick: Boolean,
) : Modifier.Node(), PointerInputModifierNode, DrawModifierNode, LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    /** How lifted the row is (0 to 1), made on the first press that lasts. */
    private var held: Animatable<Float, AnimationVector1D>? = null
    private var hold: Job? = null

    /** The press may still lift the row: it hasn't moved, been taken by a scroll or swipe, or reached a long press. */
    private var pressing = false

    /** A finger is on the row. */
    private var down = false
    private var downAt = Offset.Zero
    private var placed: LayoutCoordinates? = null

    /** The line is past a third, where letting go acts. */
    private var acts = false
    private var clip: Path? = null
    private var paint: android.graphics.Paint? = null

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // Watched after everything else had its turn, and never consumed: the row's own gestures go on as before.
        if (pass != PointerEventPass.Final) return
        val changes = pointerEvent.changes
        when (pointerEvent.type) {
            PointerEventType.Press ->
                if (!down && changes.size == 1 && changes[0].changedToDownIgnoreConsumed()) {
                    down = true
                    downAt = changes[0].position
                    acts = actsNow()
                    lift()
                } else settleBack()

            PointerEventType.Release -> if (changes.none { it.pressed }) {
                down = false
                settleBack()
            }

            PointerEventType.Move -> if (pressing) {
                val c = changes.firstOrNull()
                val slop = currentValueOf(LocalViewConfiguration).touchSlop
                if (c == null || c.isConsumed || (c.position - downAt).getDistance() > slop) settleBack()
            }
        }
    }

    override fun onCancelPointerInput() {
        down = false
        settleBack()
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        placed = coordinates
        // A line moves by its swipe while a finger is on it: tick as it crosses a third, either way.
        if (!tick || !down) return
        val now = actsNow()
        if (now != acts) {
            acts = now
            currentValueOf(LocalView).performHapticFeedback(CROSSING_TICK)
        }
    }

    override fun onDetach() {
        // Its animations end with it: a row used again later starts flat.
        down = false
        pressing = false
        hold = null
        held = null
    }

    private fun actsNow(): Boolean {
        val c = placed ?: return false
        if (!c.isAttached) return false
        return PressFeel.acts(c.positionInParent().x, c.size.width)
    }

    private fun lift() {
        hold?.cancel()
        pressing = true
        hold = coroutineScope.launch {
            // With the phone's animations off, the row doesn't lift.
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@launch
            delay(PressFeel.WAIT_MS)
            val a = held ?: Animatable(0f).also {
                held = it
                invalidateDraw()
            }
            val longPress = currentValueOf(LocalViewConfiguration).longPressTimeoutMillis
            val rise = (longPress - PressFeel.WAIT_MS).coerceAtLeast(1L).toInt()
            a.animateTo(1f, tween(rise, easing = FastOutSlowInEasing))
            // A long press opens the menu now: the row settles back under it.
            pressing = false
            a.animateTo(0f, settle)
        }
    }

    private fun settleBack() {
        if (!pressing) return
        pressing = false
        hold?.cancel()
        val a = held ?: return
        if (a.value == 0f) return
        hold = coroutineScope.launch { a.animateTo(0f, settle) }
    }

    override fun ContentDrawScope.draw() {
        val p = held?.value ?: 0f
        if (p == 0f) {
            drawGutter()
            drawContent()
            return
        }
        scale(PressFeel.scale(p)) {
            val r = min(PressFeel.CORNER.toPx() * p, size.height / 2f)
            if (surface.isSpecified) {
                val card = paint ?: android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).also { paint = it }
                card.color = surface.copy(alpha = surface.alpha * p).toArgb()
                if (shadow) card.setShadowLayer(
                    SHADOW_BLUR.toPx() * p,
                    0f,
                    SHADOW_DROP.toPx() * p,
                    Color.Black.copy(alpha = SHADOW_ALPHA * p).toArgb(),
                ) else card.clearShadowLayer()
                drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, card) }
            }
            val path = clip ?: Path().also { clip = it }
            path.reset()
            path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
            clipPath(path) {
                drawGutter()
                this@draw.drawContent()
            }
        }
    }

    private fun DrawScope.drawGutter() {
        if (gutter.isSpecified) drawRect(gutter, topLeft = Offset.Zero, size = Size(2.dp.toPx(), size.height))
    }

    private companion object {
        val SHADOW_BLUR = 10.dp
        val SHADOW_DROP = 3.dp
        const val SHADOW_ALPHA = 0.25f
    }
}
