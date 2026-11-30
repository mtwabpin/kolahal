/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Where a log line is while it is swiped, and what it needs to look lifted. Nothing is made until the line's
 * first drag: a line nobody swipes holds this object and one empty state, and draws as it always did.
 * - [offset] is read in layout and draw, so the line moves and lifts without composing again.
 * - [side] is read in composition: it changes only when the direction does.
 */
@Stable
internal class LineDrag {
    private var anim by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    private var direction: State<Float>? = null
    private var clip: Path? = null
    private var shape: Path? = null
    private var matrix: Matrix? = null
    private var paint: android.graphics.Paint? = null

    /**
     * Where the revealed label's icon is in its text, set when the label is laid out ([placeIcon]): across from the
     * text's start, and down from the text's middle.
     */
    private var iconX = Float.NaN
    private var iconY = Float.NaN

    /** How far the line is moved across, in pixels: 0 until the first drag. */
    val offset: Float get() = anim?.value ?: 0f

    /** The way the line is moved: -1, 0 or 1. */
    val side: Float
        get() {
            val a = anim ?: return 0f
            val s = direction ?: derivedStateOf { sign(a.value) }.also { direction = it }
            return s.value
        }

    /** The line's position as an animation, made on the first drag. */
    fun animatable(): Animatable<Float, AnimationVector1D> = anim ?: Animatable(0f).also { anim = it }

    /** Takes where the label's icon is: its first character for a line moving [right], its last otherwise. */
    fun placeIcon(layout: TextLayoutResult, right: Boolean) {
        val length = layout.layoutInput.text.length
        if (length == 0) return
        val box = layout.getBoundingBox(if (right) 0 else length - 1)
        iconX = box.center.x
        iconY = box.center.y - layout.size.height / 2f
    }

    /**
     * Draws the line lifted by [lift] (0 to 1): a [surface] card with rounded corners and a soft shadow, the line
     * drawn inside it, clipped to its corners. The card fades in as the line lifts.
     */
    fun drawLifted(scope: ContentDrawScope, lift: Float, surface: Color) = with(scope) {
        val r = min(LineLift.CORNER.toPx() * lift, size.height / 2f)
        val p = paint ?: android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).also { paint = it }
        p.color = surface.copy(alpha = surface.alpha * lift).toArgb()
        p.setShadowLayer(
            LineLift.SHADOW_BLUR.toPx() * lift,
            0f,
            LineLift.SHADOW_DROP.toPx() * lift,
            Color.Black.copy(alpha = LineLift.SHADOW_ALPHA * lift).toArgb(),
        )
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, p) }
        val path = clip ?: Path().also { clip = it }
        path.reset()
        path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        clipPath(path) { this@with.drawContent() }
    }

    /**
     * Draws the shape behind the label's icon for a line moved [moved] pixels, in the line's box, where the label's
     * text starts [inset] pixels in and is centered from top to bottom: a small circle that grows as the line moves,
     * and turns into a cookie once the line is past a third, where letting go acts.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun drawIconShape(scope: DrawScope, moved: Float, color: Color, inset: Float) = with(scope) {
        if (iconX.isNaN()) return@with
        val limit = size.width / 3f
        val most = min(LineLift.ICON_SHAPE.toPx(), size.height)
        val across = most * LineLift.grown(moved, limit)
        val turned = LineLift.turned(moved, limit, LineLift.TURN.toPx())
        val path = shape ?: Path().also { shape = it }
        val m = matrix ?: Matrix().also { matrix = it }
        ACT_MORPH.toPath(turned, path)
        m.reset()
        m.scale(across, across)
        path.transform(m)
        path.translate(Offset(inset + iconX, size.height / 2f + iconY) - path.getBounds().center)
        drawPath(path, color.copy(alpha = color.alpha * (LineLift.SHAPE_ALPHA + LineLift.SHAPE_ALPHA_TURNED * turned)))
    }
}

/** The shape behind a swipe's icon: a circle, then a cookie once letting go would act. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val ACT_MORPH: Morph by lazy { Morph(MaterialShapes.Circle, MaterialShapes.Cookie4Sided) }

/** How a swiped line lifts and how its action's icon grows. Pure, so the numbers are tested on the JVM (LineLiftTest). */
internal object LineLift {
    /** The corners of a fully lifted line. */
    val CORNER = 16.dp

    /** How far the line moves before it is fully lifted. */
    val FULL = 48.dp

    val SHADOW_BLUR = 10.dp
    val SHADOW_DROP = 3.dp
    const val SHADOW_ALPHA = 0.25f

    /** The icon's shape at its largest. A short line gets one as tall as the line. */
    val ICON_SHAPE = 28.dp

    /** How far past a third the line moves while the circle turns into a cookie. */
    val TURN = 12.dp

    /** The shape's color, faint behind the icon so the icon (the same color) shows over it; a little stronger turned. */
    const val SHAPE_ALPHA = 0.16f
    const val SHAPE_ALPHA_TURNED = 0.12f

    /** How lifted a line moved [moved] pixels is (0 to 1), when it is fully lifted at [full] pixels. */
    fun lift(moved: Float, full: Float): Float = if (full <= 0f) 1f else (abs(moved) / full).coerceIn(0f, 1f)

    /** How grown the icon's shape is (0.4 to 1) for a line moved [moved] pixels, fully grown at [limit] (a third). */
    fun grown(moved: Float, limit: Float): Float =
        if (limit <= 0f) 1f else 0.4f + 0.6f * (abs(moved) / limit).coerceIn(0f, 1f)

    /** How far the circle has turned into a cookie (0 to 1): none up to [limit], all [turn] pixels past it. */
    fun turned(moved: Float, limit: Float, turn: Float): Float = when {
        abs(moved) <= limit -> 0f
        turn <= 0f -> 1f
        else -> ((abs(moved) - limit) / turn).coerceIn(0f, 1f)
    }
}
