// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Material's `CircularWavyProgressIndicator`, drawn here: the same picture ([WavyRingTest] compares the two), but its wave
 * costs less, as [WavyBar]'s does.
 * - With [waves] the part up to [level] is a wave, but flat near the ring's start and near its end, as Material's.
 * - With [runs] the wave moves by one length a second, paced and only while somebody can be looking ([rememberWave]).
 * - [level], 0 to 1, is read while drawing: a level that moves composes nothing.
 *
 * [modifier] gives it its size.
 */
@Composable
internal fun WavyRing(
    level: () -> Float,
    waves: Boolean,
    runs: Boolean,
    color: Color,
    track: Color,
    line: Dp,
    modifier: Modifier = Modifier,
) {
    val now by rememberUpdatedState(level)
    val wave = rememberWave(level, waves, runs, rests = false)
    val paths = remember { RingPaths() }
    Spacer(
        modifier
            .clearAndSetSemantics {}
            // A layer of its own: a frame of the wave draws the ring again, not the card.
            .graphicsLayer()
            .drawBehind { with(paths) { draw(now(), wave.swell.value, wave.phase.floatValue, color, track, line.toPx()) } }
    )
}

/** A ring's paths, kept from one drawing to the next: while the wave only moves, no shape is made again. */
private class RingPaths {
    /** How many waves go around the ring. */
    private var count = 0
    private var circle: RoundedPolygon? = null
    private var star: RoundedPolygon? = null
    private var morph: Morph? = null

    /** What the outlines are made for. */
    private var side = -1f
    private var line = -1f
    private var swell = -1f

    private val round = Outline()
    private val wavy = Outline()
    private val rest = Path()
    private val done = Path()

    /** The ring at [level], its wave [swell] (0 to 1) of its height and moved by [phase] of a wave's length. */
    fun DrawScope.draw(level: Float, swell: Float, phase: Float, color: Color, track: Color, line: Float) {
        if (size.minDimension <= line) return
        shape(size.minDimension, line, swell, WavyProgressIndicatorDefaults.CircularWavelength.toPx(), size.center)
        val stroke = Stroke(line, cap = StrokeCap.Round)
        val end = level * wavy.length
        // The track keeps a gap from the wave, and the lines' round ends reach past them. A short wave has less of both.
        val apart = 2 * minOf(end, line / 2) + minOf(end, WavyProgressIndicatorDefaults.CircularIndicatorTrackGapSize.toPx())
        rest.rewind()
        round.measure.getSegment(level * round.length + apart, round.length - apart, rest)
        drawPath(rest, track, style = stroke)
        // The wave moves on its outline, which is turned back as far: its start and its end stay where they are.
        val moved = phase / count
        val from = moved * wavy.length + wavy.length / count / 2
        done.rewind()
        wavy.measure.getSegment(from, from + end, done)
        rotate(-360f * moved, wavy.center) { drawPath(done, color, style = stroke) }
    }

    /** Makes the outlines for a ring [side] across, or keeps those there are. */
    private fun shape(side: Float, line: Float, swell: Float, wavelength: Float, center: Offset) {
        val across = side - line
        val waves = maxOf(LEAST_WAVES, (PI * across / wavelength).roundToInt())
        if (waves != count) {
            count = waves
            // Material's shapes: a circle, and a star with round tips.
            val from = RoundedPolygon.circle(waves).normalized()
            val to = RoundedPolygon.star(
                waves,
                innerRadius = 0.75f,
                rounding = CornerRounding(0.35f, smoothing = 0.4f),
                innerRounding = CornerRounding(0.5f),
            ).normalized()
            circle = from
            star = to
            morph = Morph(from, to)
        }
        val from = circle ?: return
        val to = star ?: return
        val both = morph ?: return
        val same = side == this.side && line == this.line
        if (same && swell == this.swell) return
        if (!same) round.set(from.cubics, Offset(from.centerX, from.centerY), across, center, before = 0.0)
        val middle = Offset(from.centerX + (to.centerX - from.centerX) * swell, from.centerY + (to.centerY - from.centerY) * swell)
        // The outline between the two starts between two tips: it is turned so that a tip is at the top.
        wavy.set(both.asCubics(swell), middle, across, center, before = PI / waves)
        this.side = side
        this.line = line
        this.swell = swell
    }
}

/** The outline of a shape around a ring, clockwise and twice over, so a piece of it can go past its end. */
private class Outline {
    val measure = PathMeasure()
    private val path = Path()

    /** How long it is, once around. */
    var length = 0f
        private set

    /** What it turns around. */
    var center = Offset.Zero
        private set

    /**
     * Takes the shape of [cubics], which has [middle] in its middle and is 1 across: [across] wide, centered at [at] by its
     * bounds, and starting [before] (an angle) before the top.
     */
    fun set(cubics: List<Cubic>, middle: Offset, across: Float, at: Offset, before: Double) {
        val first = cubics.firstOrNull() ?: return
        val turn = -PI / 2 - before - atan2(first.anchor0Y - middle.y, first.anchor0X - middle.x)
        val c = (cos(turn) * across).toFloat()
        val s = (sin(turn) * across).toFloat()
        fun toX(x: Float, y: Float) = (x - middle.x) * c - (y - middle.y) * s
        fun toY(x: Float, y: Float) = (x - middle.x) * s + (y - middle.y) * c
        path.rewind()
        path.moveTo(toX(first.anchor0X, first.anchor0Y), toY(first.anchor0X, first.anchor0Y))
        repeat(2) {
            for (q in cubics) path.cubicTo(
                toX(q.control0X, q.control0Y), toY(q.control0X, q.control0Y),
                toX(q.control1X, q.control1Y), toY(q.control1X, q.control1Y),
                toX(q.anchor1X, q.anchor1Y), toY(q.anchor1X, q.anchor1Y),
            )
        }
        path.close()
        center = at - path.getBounds().center
        path.translate(center)
        measure.setPath(path, forceClosed = true)
        length = measure.length / 2
    }
}

/** The fewest waves around a ring, as Material's. */
private const val LEAST_WAVES = 5
