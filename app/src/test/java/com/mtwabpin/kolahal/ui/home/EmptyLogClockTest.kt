// LAST_UPDATED: [2026-12-28 Mon 13:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.tty.emptyClock
import com.mtwabpin.kolahal.ui.tty.emptyClockBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

/** The empty log's clock: its words, its size and its cells in the TTY style. */
class EmptyLogClockTest {
    private val time = ZonedDateTime.of(2026, 12, 28, 13, 5, 40, 0, ZoneOffset.UTC)

    @Test
    fun itsWords() {
        val day = EmptyClockWords(time, clock24 = true, Locale.UK)
        assertEquals(listOf("13:05", "Monday 28 December", "13:05, Monday 28 December"), listOf(day.time, day.date, day.spoken))
        // Without the 24-hour setting, AM or PM is only read out.
        val half = EmptyClockWords(time, clock24 = false, Locale.US)
        assertEquals("1:05", half.time)
        assertEquals("1:05 PM, Monday 28 December", half.spoken)
        assertEquals("lundi 28 décembre", EmptyClockWords(time, clock24 = true, Locale.FRANCE).date)
    }

    /** As large as the room allows, never past the largest, and nothing in a room too low for it. */
    @Test
    fun itsSizeFollowsTheRoom() {
        assertEquals(97.2f, emptyClockSize(360.dp, 600.dp).value, 0.1f)
        assertEquals(104f, emptyClockSize(900.dp, 600.dp).value, 0.1f)
        assertEquals(60f, emptyClockSize(360.dp, 120.dp).value, 0.1f)
        assertEquals(0f, emptyClockSize(360.dp, 60.dp).value, 0f)
    }

    @Test
    fun inTheTtyStyleItIsCellsInTheMiddle() {
        val clock = emptyClock(40, 21, Locale.UK)
        assertTrue(clock.fits)
        assertFalse(clock.seconds)
        val rows = emptyClockBlock(clock, 40, 21, time, clock24 = true).dump().lines()
        assertEquals(21, rows.size)
        assertEquals(7..11, rows.indices.filter { '█' in rows[it] }.let { it.first()..it.last() })
        assertEquals("Monday 28 December", rows[13].trim())
        // Wide enough for the seconds: still without them.
        assertFalse(emptyClock(90, 21, Locale.UK).seconds)
        assertFalse(emptyClock(40, 6, Locale.UK).fits)
        assertFalse(emptyClock(16, 21, Locale.UK).fits)
    }
}
