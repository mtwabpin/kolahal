// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Events, reminders and todos in one list ([DayPlan]): which ones show, on which day, and in what order. */
class DayPlanTest {
    private val zone = ZoneId.of("Asia/Tokyo")

    // Sat 19 Dec 2026, 10:15.
    private val today = LocalDate.of(2026, 12, 19)
    private fun at(d: Int, h: Int, m: Int = 0, z: ZoneId = zone) =
        LocalDateTime.of(2026, 12, d, h, m).atZone(z).toInstant().toEpochMilli()

    private fun utcDay(d: Int) = LocalDate.of(2026, 12, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val now = at(19, 10, 15)

    private fun todo(id: Long, text: String, day: Int?, time: LocalTime? = null, done: Boolean = false, remind: Boolean = false) =
        Todo(id, text, done, dueDay = day?.let { LocalDate.of(2026, 12, it) }, dueTime = time, remind = remind, rank = id.toInt())

    private fun name(item: DayPlan.Item) = when (item) {
        is DayPlan.Event -> item.event.title
        is DayPlan.Remind -> item.reminder.text
        is DayPlan.Task -> item.todo.text
    }

    /** Each day of the month with its items' names. */
    private fun plan(
        events: List<AgendaEvent> = emptyList(),
        reminders: List<Reminder> = emptyList(),
        todos: List<Todo> = emptyList(),
        days: Int = 14,
        nowMs: Long = now,
        z: ZoneId = zone,
    ) = DayPlan.group(events, reminders, todos, z, nowMs, days).map { (day, items) -> day.dayOfMonth to items.map(::name) }

    /** Overdue todos, all-day events, what has a time by its time, then todos for any time. */
    @Test
    fun aDayIsInItsOrder() {
        val days = plan(
            events = listOf(
                AgendaEvent(1, "Lunch", at(19, 13), at(19, 14), false),
                AgendaEvent(2, "Holiday", utcDay(19), utcDay(20), true),
                AgendaEvent(3, "Standup", at(19, 10), at(19, 11), false),
                AgendaEvent(4, "Dinner", at(20, 19), at(20, 22), false),
            ),
            reminders = listOf(Reminder(1, at(19, 11), "Call the bank"), Reminder(2, at(20, 8), "Water the plants")),
            todos = listOf(
                todo(1, "Pay the rent", 19),
                todo(2, "Pick up the parcel", 19, LocalTime.of(17, 30)),
                todo(3, "Wrap the presents", 20),
                todo(4, "Post the letter", 18),
            ),
        )
        assertEquals(
            listOf(
                19 to listOf("Post the letter", "Holiday", "Standup", "Call the bank", "Lunch", "Pick up the parcel", "Pay the rent"),
                20 to listOf("Water the plants", "Dinner", "Wrap the presents"),
            ),
            days,
        )
    }

    /** Overdue todos are under today alone, the oldest first; on one day, the one for the whole day before one at a time. */
    @Test
    fun overdueTodosAreOnTodayOnceTheOldestFirst() {
        val todos = listOf(
            todo(1, "Yesterday at 9", 18, LocalTime.of(9, 0)),
            todo(2, "Yesterday", 18),
            todo(3, "Last week", 12),
            todo(4, "Today", 19),
        )
        assertEquals(listOf(19 to listOf("Last week", "Yesterday", "Yesterday at 9", "Today")), plan(todos = todos))
        val overdue = DayPlan.group(emptyList(), emptyList(), todos, zone, now, 14).single().second.filterIsInstance<DayPlan.Task>()
        assertEquals(listOf(true, true, true, false), overdue.map { it.overdue })
    }

    /** A todo whose time has passed today isn't overdue yet: it keeps its place until midnight. */
    @Test
    fun aTodoStaysAtItsTimeUntilTheDayIsOver() {
        val call = todo(1, "Call", 19, LocalTime.of(9, 0))
        val items = DayPlan.group(emptyList(), emptyList(), listOf(call), zone, now, 14).single().second
        assertEquals(listOf(DayPlan.Task(call, overdue = false)), items)
        val midnight = DayPlan.group(emptyList(), emptyList(), listOf(call), zone, at(20, 0), 14).single()
        assertEquals(LocalDate.of(2026, 12, 20) to listOf(DayPlan.Task(call, overdue = true)), midnight)
    }

    @Test
    fun whatIsDoneUndatedPastOrTooFarIsLeftOut() {
        val days = plan(
            reminders = listOf(Reminder(1, at(19, 10), "Past"), Reminder(2, at(22, 0), "Too far"), Reminder(3, at(21, 23, 59), "Last minute")),
            todos = listOf(todo(1, "Done", 19, done = true), todo(2, "No day", null), todo(3, "Too far", 22), todo(4, "Last day", 21)),
            days = 3,
        )
        assertEquals(listOf(21 to listOf("Last minute", "Last day")), days)
    }

    /** A repeating reminder is on each day it falls on, from now on. Today's is gone once it went off. */
    @Test
    fun aRepeatingReminderIsOnEachOfItsDays() {
        val daily = Reminder(1, at(20, 8), "Water the plants", repeat = "day", time = "08:00")
        assertEquals(listOf(20, 21, 22), plan(reminders = listOf(daily), days = 4).map { it.first })
        val weekdays = Reminder(2, at(21, 9), "Standup notes", repeat = "weekdays", time = "09:00")
        assertEquals(listOf(21, 22, 23, 24, 25), plan(reminders = listOf(weekdays), days = 8).map { it.first })
        // It went off a moment ago and hasn't moved on yet: from its next day.
        val due = Reminder(3, at(19, 10, 14), "Stretch", repeat = "day", time = "10:14")
        assertEquals(listOf(20, 21), plan(reminders = listOf(due), days = 3).map { it.first })
        // Set to another time today than its rule's: once today.
        val moved = Reminder(4, at(19, 11), "Walk", repeat = "day", time = "18:00")
        assertEquals(listOf(19 to listOf("Walk"), 20 to listOf("Walk")), plan(reminders = listOf(moved), days = 2))
        assertEquals(listOf(at(19, 11), at(20, 18)), DayPlan.times(moved, zone, now, today.plusDays(1)))
    }

    /** A rule from a newer version goes off once, at the time it is set to. */
    @Test
    fun aRuleItCannotReadIsOnce() {
        val odd = Reminder(1, at(20, 8), "Odd", repeat = "fortnight", time = "08:00")
        assertEquals(listOf(20 to listOf("Odd")), plan(reminders = listOf(odd)))
    }

    /** A todo with Remind me has a reminder of its own: the two are one row. Another reminder at that time stays. */
    @Test
    fun aTodoStandsForItsOwnReminder() {
        val parcel = todo(1, "Pick up the parcel", 19, LocalTime.of(17, 30), remind = true)
        val own = Reminder(7, at(19, 17, 30), "Pick up the parcel")
        val other = Reminder(8, at(19, 17, 30), "Close the window")
        val items = DayPlan.group(emptyList(), listOf(own, other), listOf(parcel), zone, now, 14).single().second
        assertEquals(listOf(DayPlan.Remind(other, other.at), DayPlan.Task(parcel, overdue = false)), items)
        // Without the todo the reminder shows as any other.
        assertEquals(listOf(19 to listOf("Pick up the parcel")), plan(reminders = listOf(own)))
    }

    /** One that began yesterday and is still on is first among what has a time. */
    @Test
    fun anEventOverMidnightIsUnderToday() {
        val shift = AgendaEvent(1, "Night shift", at(18, 22), at(19, 12), false)
        assertEquals(
            listOf(19 to listOf("Night shift", "Call", "Nap")),
            plan(events = listOf(shift), reminders = listOf(Reminder(1, at(19, 12), "Nap")), todos = listOf(todo(1, "Call", 19, LocalTime.of(9, 0)))),
        )
    }

    /** The day is the phone's: the same reminder is on another day in another zone, a todo's day is the same in both. */
    @Test
    fun theDayIsThePhones() {
        val late = listOf(Reminder(1, at(19, 23), "Late"))
        val rent = listOf(todo(1, "Rent", 20))
        assertEquals(listOf(19 to listOf("Late"), 20 to listOf("Rent")), plan(reminders = late, todos = rent))
        // 23:00 in Tokyo is 03:00 the next day in Auckland.
        val auckland = ZoneId.of("Pacific/Auckland")
        assertEquals(listOf(20 to listOf("Late", "Rent")), plan(reminders = late, todos = rent, z = auckland))
    }

    /** Where the clocks change, a repeating reminder keeps its time on the clock, and each day has it once. */
    @Test
    fun aRepeatingReminderKeepsItsTimeWhenTheClocksChange() {
        val berlin = ZoneId.of("Europe/Berlin")
        fun on(day: LocalDate, h: Int, m: Int) = day.atTime(h, m).atZone(berlin).toInstant().toEpochMilli()
        // 02:30 is there twice on 25 October 2026.
        val autumn = LocalDate.of(2026, 10, 24)
        val twice = Reminder(1, on(autumn, 2, 30), "Night", repeat = "day", time = "02:30")
        assertEquals(
            listOf(on(autumn, 2, 30), on(autumn.plusDays(1), 2, 30), on(autumn.plusDays(2), 2, 30)),
            DayPlan.times(twice, berlin, on(autumn, 0, 0), autumn.plusDays(2)),
        )
        // And not at all on 28 March 2027: it goes off at 03:30 there, as the alarm does.
        val spring = LocalDate.of(2027, 3, 27)
        val none = Reminder(2, on(spring, 2, 30), "Night", repeat = "day", time = "02:30")
        assertEquals(
            listOf(on(spring, 2, 30), on(spring.plusDays(1), 3, 30), on(spring.plusDays(2), 2, 30)),
            DayPlan.times(none, berlin, on(spring, 0, 0), spring.plusDays(2)),
        )
    }

    /** With only events it is the calendar's own list, an event of several days under each. */
    @Test
    fun withoutPlansItIsTheCalendar() {
        val trip = AgendaEvent(1, "Trip", utcDay(19), utcDay(21), true)
        val call = AgendaEvent(2, "Call", at(19, 11), at(19, 12), false)
        val events = listOf(call, trip)
        assertEquals(
            Agenda.group(events, zone, today, 14, now),
            DayPlan.group(events, emptyList(), emptyList(), zone, now, 14).map { (day, items) -> day to items.map { (it as DayPlan.Event).event } },
        )
        assertTrue(plan().isEmpty())
    }
}
