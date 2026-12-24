// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.home.OnlyDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The days the log can go to ([LogDays]), and what its calendar offers ([OnlyDays]). */
class LogDaysTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val friday = LocalDate.of(2026, 12, 25)

    private fun at(day: LocalDate, hour: Int) = LocalDateTime.of(day, java.time.LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun eachDaysFirstLine() {
        val lines = listOf(
            3L to at(friday.minusDays(4), 23),
            4L to at(friday.minusDays(1), 0),
            5L to at(friday.minusDays(1), 9),
            9L to at(friday, 1),
        )
        assertEquals(mapOf(friday.minusDays(4) to 3L, friday.minusDays(1) to 4L, friday to 9L), LogDays.firstLines(lines, zone))
        assertEquals(emptyMap<LocalDate, Long>(), LogDays.firstLines(emptyList(), zone))
    }

    /** A clock set back: the log names no day twice, so neither does this ([buildRows]). */
    @Test
    fun aLineOfAnEarlierDayIsNoNewDay() {
        val lines = listOf(1L to at(friday, 1), 2L to at(friday.minusDays(1), 9), 3L to at(friday, 2), 4L to at(friday.plusDays(1), 2))
        assertEquals(mapOf(friday to 1L, friday.plusDays(1) to 4L), LogDays.firstLines(lines, zone))
    }

    @Test
    fun onlyDaysWithLinesCanBePicked() {
        val offered = OnlyDays(setOf(friday, LocalDate.of(2027, 1, 2)))
        assertTrue(offered.isSelectableDate(FormDays.millis(friday)))
        assertFalse(offered.isSelectableDate(FormDays.millis(friday.minusDays(1))))
        assertTrue(offered.isSelectableYear(2027))
        assertFalse(offered.isSelectableYear(2025))
    }
}
