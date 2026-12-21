// LAST_UPDATED: [2026-12-21 Mon 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** The Agenda window's days and rows ([AgendaList]): which days, their names, and each event's words. */
class AgendaListTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val locale = Locale.UK

    // Sat 19 Dec 2026, 10:15.
    private fun local(d: Int, h: Int, m: Int = 0) =
        LocalDateTime.of(2026, 12, 1, h, m).plusDays(d - 1L).atZone(zone).toInstant().toEpochMilli()

    private fun utcDay(d: Int) = LocalDate.of(2026, 12, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private val now = local(19, 10, 15)

    @Test
    fun daysAreTodayTomorrowThenTheirDateAndEmptyDaysAreLeftOut() {
        val events = listOf(
            AgendaEvent(1, "Standup", local(19, 10), local(19, 11), false, where = "Room 2"),
            AgendaEvent(2, "Dinner with Sam", local(20, 19), local(20, 21), false),
            AgendaEvent(3, "Dentist", local(22, 9), local(22, 9, 30), false),
            AgendaEvent(4, "Breakfast", local(19, 8), local(19, 9), false),
            // Day 15 from today (2 Jan): past the window's 14 days.
            AgendaEvent(5, "Far away", local(19 + AgendaList.DAYS, 9), local(19 + AgendaList.DAYS, 10), false),
        )
        val days = AgendaList.days(events, zone, now, clock24 = true, locale = locale)
        assertEquals(listOf("Today", "Tomorrow", "Tue 22 Dec"), days.map { it.label })
        assertEquals(listOf(listOf("Standup"), listOf("Dinner with Sam"), listOf("Dentist")), days.map { d -> d.rows.map { it.event.title } })
        assertTrue(AgendaList.days(emptyList(), zone, now, clock24 = true, locale = locale).isEmpty())
        assertEquals("Nothing on your calendar in the next 14 days", AgendaList.EMPTY)
        // A day in the next year has its year, as the Agenda card heads it.
        assertEquals("Sat 2 Jan 2027", AgendaList.label(LocalDate.of(2027, 1, 2), LocalDate.of(2026, 12, 30), locale))
    }

    @Test
    fun anEventOnNowSaysSoAndAScreenReaderHearsOneLine() {
        val standup = AgendaList.row(AgendaEvent(1, "Standup", local(19, 10), local(19, 11), false, where = "Room 2"), zone, now, true, locale)
        assertTrue(standup.now)
        assertEquals("10:00–11:00", standup.time)
        assertEquals("Now · 10:00–11:00", standup.shownTime)
        assertEquals("Now, 10:00 to 11:00, Standup, Room 2", standup.spoken)

        val later = AgendaList.row(AgendaEvent(2, "Lunch", local(19, 12, 30), local(19, 13, 30), false), zone, now, true, locale)
        assertFalse(later.now)
        assertEquals("12:30–13:30", later.shownTime)
        assertEquals("12:30 to 13:30, Lunch", later.spoken)

        // At its end it isn't on any more.
        assertFalse(AgendaList.row(AgendaEvent(3, "Call", local(19, 9), local(19, 10, 15), false), zone, now, true, locale).now)
    }

    @Test
    fun theClockSettingAndAnEventWithNoLength() {
        val e = AgendaEvent(1, "Gym", local(19, 18), local(19, 19, 30), false)
        assertEquals("6:00 pm–7:30 pm", AgendaList.row(e, zone, now, clock24 = false, locale = locale).time.lowercase())
        val reminder = AgendaEvent(2, "Bins out", local(19, 20), local(19, 20), false)
        assertEquals("20:00", AgendaList.row(reminder, zone, now, true, locale).time)
    }

    @Test
    fun allDayEventsComeFirstAreNeverOnNowAndRepeatOnEachDay() {
        val trip = AgendaEvent(1, "Trip", utcDay(19), utcDay(21), true)
        val call = AgendaEvent(2, "Call", local(19, 11), local(19, 12), false)
        val days = AgendaList.days(listOf(call, trip), zone, now, clock24 = true, locale = locale)
        assertEquals(listOf("Today", "Tomorrow"), days.map { it.label })
        assertEquals(listOf("Trip", "Call"), days[0].rows.map { it.event.title })
        assertEquals(listOf("Trip"), days[1].rows.map { it.event.title })
        val row = days[0].rows[0]
        assertFalse(row.now)
        assertEquals("All day", row.shownTime)
        assertEquals("All day, Trip", row.spoken)
    }
}
