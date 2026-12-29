// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The widgets' bar: it looks as Material's own, and asks for frames only while its wave moves. */
class WavyBarTest {
    @get:Rule
    val compose = createComposeRule()

    private fun picture(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    /**
     * How many pixels of [a] have nothing like them in [b] within [reach] pixels, and the other way round. Like it is a
     * color less than half way from the bar's to the ground's, so a soft edge counts for the side it is nearer to.
     */
    private fun apart(a: PixelMap, b: PixelMap, reach: Int = 0): Int {
        assertEquals(a.width to a.height, b.width to b.height)
        fun off(p: Color, q: Color) = maxOf(abs(p.red - q.red), abs(p.green - q.green), abs(p.blue - q.blue)) > 0.4f
        fun alone(from: PixelMap, to: PixelMap) = (0 until from.height).sumOf { y ->
            (0 until from.width).count { x ->
                off(from[x, y], to[x, y]) && (-reach..reach).all { dy ->
                    (-reach..reach).all { dx ->
                        off(from[x, y], to[(x + dx).coerceIn(0, to.width - 1), (y + dy).coerceIn(0, to.height - 1)])
                    }
                }
            }
        }
        return alone(a, b) + alone(b, a)
    }

    @Test
    fun itLooksAsMaterialsOwn() {
        var level by mutableFloatStateOf(0f)
        var waves by mutableStateOf(true)
        var direction by mutableStateOf(LayoutDirection.Ltr)
        val color = Color(0xFFEBBCBA)
        val track = color.copy(alpha = 0.24f)
        compose.setContent {
            GuiTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Column(Modifier.width(231.dp)) {
                        val line = if (waves) 4.dp else 6.dp
                        val stroke = with(LocalDensity.current) { Stroke(line.toPx(), cap = StrokeCap.Round) }
                        Box(Modifier.testTag("material").background(Color.Black).padding(4.dp)) {
                            LinearWavyProgressIndicator(
                                progress = { level },
                                modifier = Modifier.fillMaxWidth(),
                                color = color,
                                trackColor = track,
                                stroke = stroke,
                                trackStroke = stroke,
                                stopSize = 0.dp,
                                amplitude = if (waves) WavyProgressIndicatorDefaults.indicatorAmplitude else STILL,
                                wavelength = 20.dp,
                                waveSpeed = 0.dp,
                            )
                        }
                        Box(Modifier.testTag("ours").background(Color.Black).padding(4.dp)) {
                            WavyBar({ level }, waves, runs = false, rests = false, color, track, line, 20.dp)
                        }
                    }
                }
            }
        }
        val wrong = mutableListOf<String>()
        for (d in LayoutDirection.entries) for (w in listOf(true, false)) for (l in listOf(0f, 0.004f, 0.02f, 0.08f, 0.13f, 0.4f, 0.5f, 0.777f, 0.94f, 0.97f, 1f)) {
            compose.runOnUiThread { direction = d; waves = w; level = l }
            compose.waitForIdle()
            // Material cuts its wave by its length along the curve, this one by its width, as a flat bar is: on the same
            // wave each end is up to 0.4 dp off, about a pixel, so a pixel or two of its corner can be alone.
            val many = apart(picture("material"), picture("ours"), reach = 1)
            if (many > if (w) 4 else 0) wrong += "$d ${if (w) "wave" else "flat"} at $l: $many pixels"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** Whether the bar's picture changes in 300 ms, half way along. */
    private fun moves(runs: Boolean): Boolean {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuiTheme {
                Box(Modifier.width(231.dp).testTag("bar").background(Color.Black)) {
                    WavyBar({ 0.5f }, waves = true, runs = runs, rests = true, Color.Red, Color.DarkGray, 4.dp, 20.dp)
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val before = picture("bar")
        compose.mainClock.advanceTimeBy(300)
        return apart(before, picture("bar")) > 0
    }

    @Test
    fun aPlayingWaveMoves() = assertTrue(moves(runs = true))

    @Test
    fun aStillWaveStands() = assertFalse(moves(runs = false))

    /** Near the start of a song the wave has no height: nothing of it moves, so nothing is drawn. */
    @Test
    fun aFlatWaveAsksForNoFrames() {
        compose.mainClock.autoAdvance = false
        var level by mutableFloatStateOf(0.02f)
        compose.setContent {
            GuiTheme {
                Box(Modifier.width(231.dp).testTag("bar").background(Color.Black)) {
                    WavyBar({ level }, waves = true, runs = true, rests = true, Color.Red, Color.DarkGray, 4.dp, 20.dp)
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val flat = picture("bar")
        compose.mainClock.advanceTimeBy(300)
        assertEquals(0, apart(flat, picture("bar")))
        compose.runOnUiThread { level = 0.3f }
        compose.mainClock.advanceTimeBy(1_000)
        val waving = picture("bar")
        compose.mainClock.advanceTimeBy(300)
        assertNotEquals(0, apart(waving, picture("bar")))
    }
}
