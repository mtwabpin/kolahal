// LAST_UPDATED: [2026-12-22 Tue 14:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** When a button shows that its run goes on: not for a quick run, and never for a moment only. */
class WorkingTimesTest {
    @Test
    fun theSignWaitsForARunThatTakesAWhile() {
        assertEquals(300L, WorkingTimes.showIn(since = 1_000, now = 1_000))
        assertEquals(100L, WorkingTimes.showIn(since = 1_000, now = 1_200))
        assertEquals(0L, WorkingTimes.showIn(since = 1_000, now = 1_300))
    }

    /** A page opened again during a run shows the sign at once. */
    @Test
    fun aRunThatGoesOnForLongShowsAtOnce() {
        assertEquals(0L, WorkingTimes.showIn(since = 1_000, now = 60_000))
    }

    @Test
    fun theSignStaysForHalfASecondAtLeast() {
        assertEquals(500L, WorkingTimes.hideIn(shownAt = 1_300, now = 1_300))
        assertEquals(490L, WorkingTimes.hideIn(shownAt = 1_300, now = 1_310))
        assertEquals(0L, WorkingTimes.hideIn(shownAt = 1_300, now = 1_800))
        assertEquals(0L, WorkingTimes.hideIn(shownAt = 1_300, now = 90_000))
    }
}
