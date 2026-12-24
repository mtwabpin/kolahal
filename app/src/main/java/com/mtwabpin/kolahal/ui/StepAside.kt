// LAST_UPDATED: [2026-12-24 Thu 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.settings.PEEK_FADE_MS
import kotlinx.coroutines.flow.collectLatest

/**
 * A panel of sliders over what they change. While a finger drags one, everything else on the panel goes away and that
 * slider stays where it is, on a ground of its own, as Settings shows home while a look slider is dragged. When the
 * finger lifts, the rest comes back. Only what is drawn changes, never the layout: the slider can't move under the finger.
 *
 * To use it: [rememberStepAside], given to the panel's content with [LocalStepAside]; [stepAsideGround] as the panel's
 * background; [stepsAside] on each of its parts; and [StepAsideWhileDragged] beside each slider. Outside one, they do nothing.
 */
@Stable
internal class StepAside {
    /** The part whose slider a finger drags now. */
    var held by mutableStateOf<String?>(null)
        private set

    /** [held], and after that the same part until the rest is back. */
    var alone by mutableStateOf<String?>(null)
        private set

    /** Off, nothing steps aside. */
    var enabled = true
        set(value) {
            field = value
            if (!value) held = null
        }

    internal var color by mutableStateOf(Color.Unspecified)

    /** How much of the rest shows, 1 to 0. */
    internal val rest = Animatable(1f)

    fun hold(part: String) {
        if (!enabled || held != null) return
        held = part
        alone = part
    }

    fun release(part: String) {
        if (held == part) held = null
    }

    /** How much of [part] shows: read it only while drawing, so a fade composes nothing. */
    fun shown(part: String?): Float = if (part != null && part == alone) 1f else rest.value

    internal suspend fun fade() {
        rest.animateTo(if (held == null) 1f else 0f, tween(PEEK_FADE_MS))
        if (held == null) alone = null
    }
}

/** The [StepAside] of the panel around, or null where nothing steps aside. */
internal val LocalStepAside = compositionLocalOf<StepAside?> { null }

/** A panel's [StepAside]. [color]: the panel's own. With [enabled] off, as with a screen reader on, everything stays. */
@Composable
internal fun rememberStepAside(color: Color, enabled: Boolean = true): StepAside {
    val aside = remember { StepAside() }
    LaunchedEffect(aside, enabled, color) {
        aside.enabled = enabled
        aside.color = color
    }
    LaunchedEffect(aside) { snapshotFlow { aside.held }.collectLatest { aside.fade() } }
    return aside
}

/** The panel's background in [shape], which goes with the rest. What it covers gets no touches through it. */
internal fun Modifier.stepAsideGround(aside: StepAside, color: Color, shape: Shape): Modifier =
    drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), color, alpha = aside.rest.value) }
        .pointerInput(Unit) {}

/**
 * On a part of the panel: it goes away while a finger drags the slider of another part, and takes no touches then.
 * [part] names one with a slider of its own ([StepAsideWhileDragged]), which stays, on the panel's color.
 */
@Composable
internal fun Modifier.stepsAside(part: String? = null): Modifier {
    val aside = LocalStepAside.current ?: return this
    return this
        .graphicsLayer { alpha = aside.shown(part) }
        .then(
            if (part == null) Modifier else Modifier.drawBehind {
                if (aside.alone != part) return@drawBehind
                val over = GROUND_OVER.toPx()
                val ground = Size(size.width, size.height + 2 * over)
                translate(top = -over) { drawOutline(STEP_ASIDE_SHAPE.createOutline(ground, layoutDirection, this), aside.color) }
            },
        )
        .pointerInput(aside, part) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (aside.held.let { it != null && it != part }) event.changes.forEach { it.consume() }
                }
            }
        }
}

/** Beside a slider: the panel steps aside for [part] while a finger drags it, which [interactions], the slider's own, say. */
@Composable
internal fun StepAsideWhileDragged(part: String, interactions: InteractionSource) {
    val aside = LocalStepAside.current ?: return
    val dragged by interactions.collectIsDraggedAsState()
    LaunchedEffect(aside, part, dragged) { if (dragged) aside.hold(part) else aside.release(part) }
    // The slider can go in the middle of a drag, as on a rotation.
    DisposableEffect(aside, part) { onDispose { aside.release(part) } }
}

/** The corners of a slider's ground while it is alone. */
internal val STEP_ASIDE_SHAPE = RoundedCornerShape(28.dp)

/** How far that ground goes over and under the slider's part. */
private val GROUND_OVER = 4.dp
