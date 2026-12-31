// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.mtwabpin.kolahal.ui.MoveWave
import kotlin.math.floor

/**
 * Material's `LinearWavyProgressIndicator` with no stop dot, drawn here: the same picture ([WavyBarTest] compares the
 * two), but its wave costs less. Material's asks for every frame of the screen for as long as it has a wave speed, also
 * while the wave has no height.
 * - With [waves] the part up to [level] is a wave, [wavelength] long, but flat near both ends of the bar, as Material's.
 * - With [runs] the wave moves by one length a second, paced and only while somebody can be looking ([MoveWave]).
 *   [rests]: it also stands still after a minute without a touch.
 * - [level], 0 to 1, is read while drawing: a level that moves composes nothing.
 */
@Composable
internal fun WavyBar(
    level: () -> Float,
    waves: Boolean,
    runs: Boolean,
    rests: Boolean,
    color: Color,
    track: Color,
    line: Dp,
    wavelength: Dp,
    modifier: Modifier = Modifier,
) {
    val now by rememberUpdatedState(level)
    val wave = rememberWave(level, waves, runs, rests)
    val path = remember { Path() }
    Spacer(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics {}
            .height(WavyProgressIndicatorDefaults.LinearContainerHeight)
            // A layer of its own: a frame of the wave draws the bar again, not the card.
            .graphicsLayer()
            .drawBehind { drawBar(path, now(), wave.swell.value, wave.phase.floatValue, color, track, line.toPx(), wavelength.toPx()) }
    )
}

/** A wave to draw: [swell] is how much of its height it has, 0 to 1, and [phase] how far it has moved, 0 to 1 of its length. */
internal class Wave(val swell: State<Float>, val phase: FloatState)

/**
 * The wave of a [WavyBar] or a [WavyRing] at [level], 0 to 1: with [waves] it has its height, but none near both ends. With
 * [runs] it moves while it has one, paced and only while somebody can be looking ([MoveWave]; so are [rests]).
 */
@Composable
internal fun rememberWave(level: () -> Float, waves: Boolean, runs: Boolean, rests: Boolean): Wave {
    val now by rememberUpdatedState(level)
    val height by remember(waves) {
        derivedStateOf { if (waves) WavyProgressIndicatorDefaults.indicatorAmplitude(now()) else 0f }
    }
    val swell = animateFloatAsState(height, if (height > 0f) GROWS else SHRINKS, label = "wave")
    val phase = remember { mutableFloatStateOf(0f) }
    if (runs && height > 0f) MoveWave(phase, PERIOD_MS, rests)
    return remember(swell, phase) { Wave(swell, phase) }
}

/** The bar at [level], its wave [swell] (0 to 1) of its height and moved by [phase] of a [wavelength]. */
private fun DrawScope.drawBar(
    path: Path, level: Float, swell: Float, phase: Float, color: Color, track: Color, line: Float, wavelength: Float,
) {
    // The lines' round ends reach this far past them.
    val cap = line / 2
    val last = size.width - cap
    if (last <= cap) return
    val mid = size.height / 2
    val head = size.width * level
    val end = head.coerceIn(cap, last)
    val gap = if (head < cap) 0f else minOf(head - cap, WavyProgressIndicatorDefaults.LinearIndicatorTrackGapSize.toPx()) + line
    // Right to left, Material's is turned around, not mirrored.
    rotate(if (layoutDirection == LayoutDirection.Rtl) 180f else 0f) {
        if (last > end + gap) drawLine(track, Offset(maxOf(cap, end + gap), mid), Offset(last, mid), line, StrokeCap.Round)
        // Shorter than its own round end: nothing yet, as Material's.
        if (end <= cap) return@rotate
        if (swell == 0f) drawLine(color, Offset(cap, mid), Offset(end, mid), line, StrokeCap.Round)
        else {
            path.wave(cap, end, mid, height = (size.height - line) * swell, shift = phase * wavelength, half = wavelength / 2)
            drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round))
        }
    }
}

/**
 * A wave around [mid] from x [from] to [to]: arcs [half] a wavelength long, down and up in turns, moved left by [shift].
 * Each is a quadratic curve whose control point is [height] from the middle, so the arc's top is at half of that.
 */
private fun Path.wave(from: Float, to: Float, mid: Float, height: Float, shift: Float, half: Float) {
    rewind()
    var arc = floor((from + shift) / half).toInt()
    var x = from
    while (true) {
        val start = arc * half - shift
        val side = if (arc % 2 == 0) height else -height
        // Where on the arc, 0 to 1, this piece of it starts and ends: the first and the last arc are cut.
        val a = ((x - start) / half).coerceIn(0f, 1f)
        val b = ((to - start) / half).coerceIn(a, 1f)
        fun y(t: Float) = mid + 2 * t * (1 - t) * side
        if (x == from) moveTo(x, y(a))
        val next = start + b * half
        quadraticTo((x + next) / 2, y(a) + (1 - 2 * a) * side * (b - a), next, y(b))
        if (b < 1f || next >= to) return
        x = next
        arc++
    }
}

/** How long a wave takes to move by its length. */
private const val PERIOD_MS = 1000

/** How the wave gets its height and loses it, as Material's does. */
private val GROWS = tween<Float>(500, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
private val SHRINKS = tween<Float>(500, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f))
