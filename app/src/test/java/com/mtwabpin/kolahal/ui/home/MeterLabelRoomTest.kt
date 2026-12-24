// LAST_UPDATED: [2026-12-25 Fri 00:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room that labels before bars get ([meterLabelRoom]). */
class MeterLabelRoomTest {
    @Test
    fun theNumbersAndATrackKeepTheirRoom() {
        assertEquals(700, meterLabelRoom(width = 1000, others = 180, track = 120))
        for (width in 420..1200 step 60) {
            val label = meterLabelRoom(width, others = 180, track = 120)
            assertTrue("at $width", label + 180 + 120 <= width)
        }
    }

    @Test
    fun aLabelAlwaysStarts() = assertEquals(120, meterLabelRoom(width = 300, others = 260, track = 120))
}
