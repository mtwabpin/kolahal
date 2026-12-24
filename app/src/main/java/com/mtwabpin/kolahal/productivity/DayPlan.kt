// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The calendar's events, the reminders and the todos with a due day in one list, in the order of the
 * day: what `agenda`, the Agenda window and the Agenda card show. Pure (DayPlanTest).
 */
object DayPlan {
    /** One thing of a day. */
    sealed interface Item

    data class Event(val event: AgendaEvent) : Item

    /** [reminder] at one of its times, [at], in milliseconds: a repeating one has several. */
    data class Remind(val reminder: Reminder, val at: Long) : Item

    /** An open [todo]. [overdue]: its day has passed, so it is under today. */
    data class Task(val todo: Todo, val overdue: Boolean) : Item

    /** Where an item is in its day: overdue todos, all-day events, what has a time, then todos for any time. */
    private enum class Place { OVERDUE, ALL_DAY, TIMED, ANY_TIME }

    /** An item with what sorts it: its [place], then [at] in milliseconds, then [then]. */
    private class Placed(val item: Item, val place: Place, val at: Long = 0, val then: Int = 0)

    /**
     * The [days] days from [from] (today when not given) at [now] (milliseconds), each with its items. Days with
     * nothing are left out. The day is the phone's, in [zone].
     * - Which events count, and under which days, is [Agenda.group]'s: one of several days is under each, all-day
     *   events come before what has a time, and an event that has ended is gone.
     * - A reminder shows from now on, a repeating one on each day it falls on, once a day
     *   ([times]). A snoozed one is at its new time, as the store has it.
     * - An open todo shows on its due day, at its time, or last in the day when it has none. One whose
     *   time has passed stays in its place until the day is over. From the next day it is overdue: first
     *   under today, the oldest first, and only there: a later [from] leaves them out. Todos without a day, and done ones, don't show.
     * - A todo with Remind me has a reminder of its own at the same time. The todo stands for both.
     */
    fun group(
        events: List<AgendaEvent>,
        reminders: List<Reminder>,
        todos: List<Todo>,
        zone: ZoneId,
        now: Long,
        days: Int,
        from: LocalDate = dayOf(now, zone),
    ): List<Pair<LocalDate, List<Item>>> {
        val today = dayOf(now, zone)
        val last = from.plusDays(days.toLong() - 1)
        val byDay = sortedMapOf<LocalDate, MutableList<Placed>>()
        fun put(day: LocalDate, placed: Placed) {
            byDay.getOrPut(day) { ArrayList() } += placed
        }
        for ((day, list) in Agenda.group(events, zone, from, days, now)) for (e in list) {
            put(day, Placed(Event(e), if (Agenda.wholeDay(e, day, zone)) Place.ALL_DAY else Place.TIMED, e.begin))
        }
        // A todo's own reminder carries the todo's words, at the todo's time (TodoStore).
        val own = todos.mapNotNullTo(HashSet()) { t -> TodoReminder.due(t, zone)?.let { it to t.text } }
        for (r in reminders) {
            if (r.repeat == null && (r.at to r.text) in own) continue
            for (at in times(r, zone, now, last)) {
                val day = dayOf(at, zone)
                if (!day.isBefore(from)) put(day, Placed(Remind(r, at), Place.TIMED, at))
            }
        }
        for (t in todos) {
            val due = t.dueDay ?: continue
            // An overdue one is under today: gone when today isn't one of the days.
            if (t.done || due.isAfter(last) || maxOf(due, today).isBefore(from)) continue
            val time = t.dueTime
            when {
                TodoDue.overdue(due, today) -> {
                    // By day and time: a day alone is its start.
                    val since = time?.let { TodoDue.at(due, it, zone) } ?: due.atStartOfDay(zone).toInstant().toEpochMilli()
                    put(today, Placed(Task(t, overdue = true), Place.OVERDUE, since, t.rank))
                }
                time == null -> put(due, Placed(Task(t, overdue = false), Place.ANY_TIME, then = t.rank))
                else -> put(due, Placed(Task(t, overdue = false), Place.TIMED, TodoDue.at(due, time, zone), t.rank))
            }
        }
        // The sort is stable: at one moment, events come before reminders, and those before todos.
        return byDay.map { (day, list) -> day to list.sortedWith(compareBy({ it.place }, { it.at }, { it.then })).map { it.item } }
    }

    /**
     * When [r] goes off from [now] through the day [last], in milliseconds, at most once a day.
     * - The first is the time it is set to. One set for a time that has passed is about to go off, or
     *   move on: that time is left out.
     * - The others are at the time you asked for ([ReminderScheduler.timeOf]) on the days of its rule. A
     *   rule this version can't read has no others, as the alarm then goes off once.
     */
    fun times(r: Reminder, zone: ZoneId, now: Long, last: LocalDate): List<Long> {
        val out = ArrayList<Long>()
        if (r.at >= now && !dayOf(r.at, zone).isAfter(last)) out += r.at
        val rule = r.repeat ?: return out
        runCatching {
            val set = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime()
            val time = ReminderScheduler.timeOf(r, set)
            var after = Instant.ofEpochMilli(maxOf(r.at, now)).atZone(zone).toLocalDateTime()
            while (true) {
                val next = Repeat.next(rule, time, after)
                if (next.toLocalDate().isAfter(last)) break
                out += next.atZone(zone).toInstant().toEpochMilli()
                after = next
            }
        }
        return out.distinctBy { dayOf(it, zone) }
    }

    private fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
