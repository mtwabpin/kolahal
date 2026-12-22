// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How far along a trip is, and what is left of it ([TripWords]). */
class TripWordsTest {
    private val now = 1_800_000_000L

    /** A trip whose stops are [departs] and [arrives] minutes from now. */
    private fun trip(departs: Int?, arrives: Int?, progress: Float? = null, left: String? = null) = WidgetSpec.Trip(
        WidgetBase(),
        from = WidgetSpec.Stop(code = "LIS", at = departs?.let { now + it * 60 }),
        to = WidgetSpec.Stop(code = "ARN", at = arrives?.let { now + it * 60 }),
        progress = progress,
        left = left,
    )

    private fun check(spec: WidgetSpec.Trip, along: Float?, left: String?) {
        val place = TripWords.along(spec, now)
        if (along == null) assertNull(place) else assertEquals(along, place!!, 0.001f)
        assertEquals(left, TripWords.left(spec, now))
    }

    @Test
    fun byTheClock() {
        check(trip(30, 120), 0f, "Leaves in 30m")
        check(trip(-60, 180), 0.25f, "3h left")
        check(trip(-60, 0), 1f, "Arrived")
        check(trip(-300, -60), 1f, "Arrived")
        check(trip(12 * 24 * 60, 13 * 24 * 60), 0f, "Leaves in 12 days")
    }

    @Test
    fun withATimeMissing() {
        check(trip(null, null), null, null)
        check(trip(null, 60), null, "Arrives in 1h")
        check(trip(null, -60), 1f, "Arrived")
        check(trip(30, null), 0f, "Leaves in 30m")
        check(trip(-30, null), null, null)
    }

    @Test
    fun itsOwnProgressAndWordsWin() {
        check(trip(-60, 180, progress = 0.6f), 0.6f, "3h left")
        // Late: the times have passed, and it is still on its way.
        check(trip(-300, -10, progress = 0.8f), 0.8f, null)
        check(trip(-60, 30, progress = 1f), 1f, "Arrived")
        // Early: it left before its time.
        check(trip(10, 60, progress = 0.1f), 0.1f, "1h left")
        check(trip(null, null, progress = 0.4f), 0.4f, null)
        check(trip(-60, 180, left = "2 stops"), 0.25f, "2 stops")
    }

    /** A started minute counts, so the last one is "1m", not "0m". Times the wrong way round don't break it. */
    @Test
    fun theEdges() {
        val soon = trip(-60, 0).let { it.copy(to = it.to.copy(at = now + 20)) }
        assertEquals("1m left", TripWords.left(soon, now))
        check(trip(-10, -20), 1f, "Arrived")
        check(trip(20, 10), 0f, "Leaves in 20m")
    }
}
