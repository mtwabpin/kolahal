// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A `trip` card ([TripBody]): the clock moves it between its two times, and its own `progress` wins over the clock. */
@RunWith(AndroidJUnit4::class)
class TripCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<Pair<WidgetSpec.Trip, DpSize>?>(null)

    private fun show(spec: WidgetSpec.Trip, size: DpSize = WIDE) {
        if (shown == null) compose.setContent {
            KolahalTheme {
                GuiTheme {
                    shown?.let { (spec, size) ->
                        Box(Modifier.width(size.width)) {
                            WidgetCard(title = "To Stockholm", height = size.height, spec = spec, note = null, description = "")
                        }
                    }
                }
            }
        }
        shown = spec to size
        compose.waitForIdle()
    }

    /** A flight that left [gone] minutes ago and lands in [toGo]. Null leaves both times out. */
    private fun trip(gone: Int?, toGo: Int = 0, progress: Float? = null): WidgetSpec.Trip {
        val now = System.currentTimeMillis() / 1000
        return WidgetSpec.Trip(
            WidgetBase(title = "To Stockholm", icon = "plane"),
            from = WidgetSpec.Stop(name = "Lisbon", code = "LIS", at = gone?.let { now - it * 60 }),
            to = WidgetSpec.Stop(name = "Stockholm", code = "ARN", at = gone?.let { now + toGo * 60 }),
            progress = progress,
        )
    }

    /** Where the mark is on its line, from 0 to 1. */
    private fun place(): Float {
        val line = compose.onNodeWithTag(TRIP_LINE_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val mark = compose.onNodeWithTag(TRIP_MARK_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        return (mark.left - line.left) / ((line.right - line.left) - (mark.right - mark.left))
    }

    private fun says(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()

    /** A quarter, then three quarters of the way by the clock, with what is left. */
    @Test
    fun theClockMovesIt() {
        for ((name, size) in SIZES) {
            show(trip(gone = 60, toGo = 180), size)
            assertEquals("$name: a quarter", 0.25f, place(), 0.03f)
            show(trip(gone = 180, toGo = 60), size)
            assertEquals("$name: three quarters", 0.75f, place(), 0.03f)
        }
        says("1h left")
    }

    /** Its own progress places it, whatever the times say: a late one has not arrived. */
    @Test
    fun itsOwnProgressWins() {
        show(trip(gone = 60, toGo = 180, progress = 0.6f))
        assertEquals(0.6f, place(), 0.03f)
        show(trip(gone = 300, toGo = -10, progress = 0.8f))
        assertEquals(0.8f, place(), 0.03f)
        compose.onNodeWithText("Arrived", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Before the start it waits, after the end it has arrived, and with no times the mark is in the middle and no time is said. */
    @Test
    fun timesAheadPassedAndMissing() {
        show(trip(gone = -30, toGo = 120))
        assertEquals(0f, place(), 0.03f)
        says("Leaves in 30m")
        show(trip(gone = 300, toGo = -60))
        assertEquals(1f, place(), 0.03f)
        says("Arrived")
        show(trip(gone = null))
        assertEquals(0.5f, place(), 0.03f)
        says("LIS")
        says("ARN")
        compose.onNodeWithText("Arrived", useUnmergedTree = true).assertDoesNotExist()
    }

    private companion object {
        val WIDE = DpSize(352.dp, 184.dp)

        /** On a phone 384 dp wide, the narrowest common one. The 4x2 is last: its words are checked. */
        val SIZES = mapOf(
            "2x2" to DpSize(172.dp, 184.dp),
            "4x1" to DpSize(352.dp, 84.dp),
            "4x2" to WIDE,
        )
    }
}
