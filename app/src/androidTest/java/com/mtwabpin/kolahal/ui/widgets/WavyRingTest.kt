// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The widgets' moving ring: it looks as Material's own, and asks for frames only while its wave moves. */
class WavyRingTest {
    @get:Rule
    val compose = createComposeRule()

    private fun picture(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    /** At the sizes of a card's ring, of rings inside each other and of a small one, with an odd and an even number of waves. */
    @Test
    fun itLooksAsMaterialsOwn() {
        var level by mutableFloatStateOf(0f)
        var shape by mutableStateOf(120.dp to 14.dp)
        val color = Color(0xFFEBBCBA)
        val track = color.copy(alpha = 0.24f)
        compose.setContent {
            GuiTheme {
                // Each picture from a fresh start: once Material's wave has grown or shrunk, it stands half a wave further.
                key(shape, level) {
                    Row {
                        val (side, line) = shape
                        val stroke = with(LocalDensity.current) { Stroke(line.toPx(), cap = StrokeCap.Round) }
                        Box(Modifier.testTag("material").background(Color.Black)) {
                            CircularWavyProgressIndicator(
                                progress = { level },
                                modifier = Modifier.size(side),
                                color = color,
                                trackColor = track,
                                stroke = stroke,
                                trackStroke = stroke,
                                waveSpeed = 0.dp,
                            )
                        }
                        Box(Modifier.testTag("ours").background(Color.Black)) {
                            WavyRing({ level }, waves = true, runs = false, color, track, line, Modifier.size(side))
                        }
                    }
                }
            }
        }
        val wrong = mutableListOf<String>()
        for (s in listOf(120.dp to 14.dp, 96.dp to 4.dp, 72.dp to 9.dp, 40.dp to 5.dp, 24.dp to 4.dp)) {
            for (l in listOf(0f, 0.004f, 0.02f, 0.08f, 0.13f, 0.4f, 0.5f, 0.777f, 0.94f, 0.97f, 1f)) {
                compose.runOnUiThread { shape = s; level = l }
                compose.waitForIdle()
                val many = wavesApart(picture("material"), picture("ours"), reach = 1)
                if (many > SPECKS) wrong += "${s.first} across, ${s.second} wide, at $l: $many pixels"
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    private fun show(level: () -> Float, runs: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GuiTheme {
                Box(Modifier.testTag("ring").background(Color.Black)) {
                    WavyRing(level, waves = true, runs = runs, Color.Red, Color.DarkGray, 6.dp, Modifier.size(120.dp))
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    /** How many pixels of the ring change in 300 ms. */
    private fun moved(): Int {
        val before = picture("ring")
        compose.mainClock.advanceTimeBy(300)
        return wavesApart(before, picture("ring"))
    }

    @Test
    fun aMovingWaveMoves() {
        show({ 0.5f })
        assertNotEquals(0, moved())
    }

    @Test
    fun aStillWaveStands() {
        show({ 0.5f }, runs = false)
        assertEquals(0, moved())
    }

    /** Near the ring's start the wave has no height: nothing of it moves, so nothing is drawn. */
    @Test
    fun aFlatWaveAsksForNoFrames() {
        var level by mutableFloatStateOf(0.02f)
        show({ level })
        assertEquals(0, moved())
        compose.runOnUiThread { level = 0.3f }
        compose.mainClock.advanceTimeBy(1_000)
        assertNotEquals(0, moved())
    }

    /** The wave moves along the ring's right half, up to a level of a half: its ends stay at the top and at the bottom. */
    @Test
    fun aMovingWaveKeepsItsEnds() {
        show({ 0.5f })
        repeat(4) {
            compose.mainClock.advanceTimeBy(130)
            val now = picture("ring")
            val middle = now.height / 2
            val left = (0 until now.width / 4).any { x -> now[x, middle].red > 0.8f }
            val right = (now.width * 3 / 4 until now.width).any { x -> now[x, middle].red > 0.8f }
            assertFalse("the wave is on the left", left)
            assertTrue("no wave on the right", right)
        }
    }

    private companion object {
        /** So many pixels may differ from Material's ring: a few on its soft edge do, on the widest line. */
        const val SPECKS = 12
    }
}
