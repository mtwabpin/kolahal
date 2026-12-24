// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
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
        assertEquals(listOf(listOf("Standup"), listOf("Dinner with Sam"), listOf("Dentist")), days.map { d -> d.rows.map { it.title } })
        assertTrue(AgendaList.days(emptyList(), zone, now, clock24 = true, locale = locale).isEmpty())
        assertEquals("No events in the next 14 days", AgendaList.emptyLine(calendar = true, plans = false))
        assertEquals("No events, reminders or todos in the next 14 days", AgendaList.emptyLine(calendar = true, plans = true))
        // Without calendar access only these are looked at.
        assertEquals("No reminders or todos in the next 14 days", AgendaList.emptyLine(calendar = false, plans = true))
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
        assertEquals(listOf("Trip", "Call"), days[0].rows.map { it.title })
        assertEquals(listOf("Trip"), days[1].rows.map { it.title })
        val row = days[0].rows[0]
        assertFalse(row.now)
        assertEquals("All day", row.shownTime)
        assertEquals("All day, Trip", row.spoken)
    }

    /** An event over several days with times is under each: when it starts, all day between, and until when on its last. */
    @Test
    fun anEventOfSeveralDaysSaysWhatItTakesOfEach() {
        val fair = AgendaEvent(1, "Fair", local(19, 10), local(21, 14), false, where = "Hall 3")
        val days = AgendaList.days(listOf(fair), zone, now, clock24 = true, locale = locale)
        assertEquals(listOf("Today", "Tomorrow", "Mon 21 Dec"), days.map { it.label })
        assertEquals(listOf("Now · from 10:00", "All day", "Until 14:00"), days.map { it.rows.single().shownTime })
        assertEquals(
            listOf("Now, from 10:00, Fair, Hall 3", "All day, Fair, Hall 3", "Until 14:00, Fair, Hall 3"),
            days.map { it.rows.single().spoken },
        )
        // On its last day it is on now until then; on a day it takes whole it says no more than that.
        assertEquals(
            "Now · until 14:00",
            AgendaList.days(listOf(fair), zone, local(21, 9), clock24 = true, locale = locale).single().rows.single().shownTime,
        )
        assertEquals("All day", AgendaList.days(listOf(fair), zone, local(20, 9), clock24 = true, locale = locale)[0].rows.single().shownTime)
        // Past midnight by an hour is a day of its own; up to midnight isn't.
        val party = AgendaEvent(2, "Party", local(19, 22), local(20, 1), false)
        val film = AgendaEvent(3, "Film", local(19, 21), local(20, 0), false)
        assertEquals(
            listOf("21:00–00:00 Film", "From 22:00 Party", "Until 01:00 Party"),
            AgendaList.days(listOf(party, film), zone, now, clock24 = true, locale = locale).flatMap { it.rows }.map { "${it.shownTime} ${it.title}" },
        )
        assertEquals("until 2:00 pm", AgendaList.time(fair, LocalDate.of(2026, 12, 21), zone, clock24 = false, locale = locale).lowercase())
    }

    private fun todo(id: Long, text: String, day: Int, time: LocalTime? = null, tags: List<String> = emptyList()) =
        Todo(id, text, done = false, dueDay = LocalDate.of(2026, 12, day), dueTime = time, tags = tags, rank = id.toInt())

    /** Each reminder and todo says its time, and under its words what it is. */
    @Test
    fun remindersAndTodosSayWhatTheyAre() {
        val days = AgendaList.days(
            emptyList(), zone, now, clock24 = true, locale = locale,
            reminders = listOf(
                Reminder(1, local(19, 11), "Call the bank"),
                Reminder(2, local(20, 8), "Water the plants", repeat = "month:20", time = "08:00"),
            ),
            todos = listOf(
                todo(1, "Pay the rent", 19),
                todo(2, "Pick up the parcel", 19, LocalTime.of(17, 30), tags = listOf("errands")),
                todo(3, "Wrap the presents", 20, tags = listOf("home")),
                todo(4, "Post the letter", 18),
                todo(5, "Renew the pass", 11, LocalTime.of(9, 0)),
                todo(6, "Send the card", 24),
            ),
        )
        assertEquals(listOf("Today", "Tomorrow", "Thu 24 Dec"), days.map { it.label })
        assertEquals(
            listOf(
                Triple("Overdue", "Renew the pass", "Todo, due Fri 11 Dec 09:00"),
                Triple("Overdue", "Post the letter", "Todo, due yesterday"),
                Triple("11:00", "Call the bank", "Reminder"),
                Triple("17:30", "Pick up the parcel", "Todo #errands"),
                Triple("Any time", "Pay the rent", "Todo, due today"),
                Triple("08:00", "Water the plants", "Reminder, on the 20th of every month"),
                Triple("Any time", "Wrap the presents", "Todo #home, due tomorrow"),
                Triple("Any time", "Send the card", "Todo, due Thu 24 Dec"),
            ),
            days.flatMap { it.rows }.map { Triple(it.shownTime, it.title, it.detail) },
        )
        assertTrue(days.flatMap { it.rows }.none { it.now })
        assertEquals("11:00, Call the bank, Reminder", days[0].rows[2].spoken)
    }
}
