// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The Agenda window's list (`gui agenda`): the events, reminders and todos of the next [DAYS] days
 * under their days, and each one's words. Pure (AgendaListTest).
 * - The days and their order are [DayPlan.group]'s: a day with nothing is left out, an event that has
 *   ended is gone, and overdue todos are first under today.
 * - A day is "Today", "Tomorrow", then its date ("Mon 22 Dec"), as the Reminders window and the
 *   Agenda card say them.
 * - An event's time is its range in the clock's words ("10:00–11:00", "10:00 AM–11:00 AM"), as
 *   `agenda` writes it, or "All day". One that goes on past midnight is under each of its days: "From 22:00",
 *   "All day" and "Until 14:00" ([time]). One that is on now says so first ("Now · 10:00–11:00").
 * - A reminder has its time, and a todo its time, "Any time" or "Overdue". Under its text each says
 *   what it is: "Reminder, every day", "Todo #home, due today".
 */
object AgendaList {
    /** How many days the window shows, today first. */
    const val DAYS = 14

    /** What the window says with nothing in those days, over [emptyLine]. */
    const val EMPTY = "Nothing planned"

    /** What was looked at, and how far ahead: the events, with [calendar] access, and with [plans] the reminders and todos. */
    fun emptyLine(calendar: Boolean, plans: Boolean): String {
        val what = when {
            !plans -> "No events"
            calendar -> "No events, reminders or todos"
            else -> "No reminders or todos"
        }
        return "$what in the next $DAYS days"
    }

    const val ALL_DAY = "All day"
    const val NOW = "Now"
    const val ANY_TIME = "Any time"
    const val OVERDUE = "Overdue"

    /**
     * One row: its [time] ("10:00–11:00", "All day", "Any time"), its [title], what is under it
     * ([detail]: an event's place, else what it is), and whether it is on [now], as only an event can be.
     */
    data class Row(val item: DayPlan.Item, val time: String, val title: String, val detail: String?, val now: Boolean) {
        /** The line over the title: the time, after "Now · " while it is on ("Now · until 14:00"). */
        val shownTime: String get() = if (now) "$NOW · $timeAfterNow" else time

        /** The time after another word: "from 22:00", "until 14:00". */
        private val timeAfterNow: String get() = time.replaceFirstChar { it.lowercase() }

        /** What a screen reader says for the row: "Now, 10:00 to 11:00, Standup, Room 2". */
        val spoken: String
            get() = listOfNotNull(
                NOW.takeIf { now },
                (if (now) timeAfterNow else time).replace("–", " to "),
                title,
                detail,
            ).joinToString(", ")
    }

    /** One day of the list: its [label] ("Today", "Tomorrow", "Mon 22 Dec") and its rows, at least one. */
    data class Day(val date: LocalDate, val label: String, val rows: List<Row>)

    /**
     * The list at [now] (milliseconds) of [events], as [Agenda.query] read them from today for [DAYS]
     * days, with [reminders] and [todos] as their stores have them.
     */
    fun days(
        events: List<AgendaEvent>,
        zone: ZoneId,
        now: Long,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        reminders: List<Reminder> = emptyList(),
        todos: List<Todo> = emptyList(),
    ): List<Day> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return DayPlan.group(events, reminders, todos, zone, now, DAYS).map { (day, list) ->
            Day(day, label(day, today, locale), list.map { item ->
                when (item) {
                    is DayPlan.Event -> row(item.event, zone, now, clock24, locale, day)
                    is DayPlan.Remind -> Row(
                        item,
                        TimeFormats.clockFormat(clock24, locale).format(Instant.ofEpochMilli(item.at).atZone(zone)),
                        item.reminder.text,
                        reminderWords(item.reminder),
                        now = false,
                    )
                    is DayPlan.Task -> Row(
                        item,
                        todoTime(item, clock24, locale),
                        item.todo.text,
                        todoWords(item, today, clock24, locale),
                        now = false,
                    )
                }
            })
        }
    }

    /** What a reminder says it is: "Reminder", or "Reminder, every day" for one that repeats. */
    fun reminderWords(r: Reminder): String =
        "Reminder" + r.repeat?.let { rule -> runCatching { Repeat.label(rule) }.getOrNull() }?.let { ", $it" }.orEmpty()

    /** [task]'s time: "17:30", "Any time", or "Overdue". */
    fun todoTime(task: DayPlan.Task, clock24: Boolean, locale: Locale = Locale.getDefault()): String = when {
        task.overdue -> OVERDUE
        else -> task.todo.dueTime?.let { TimeFormats.clockFormat(clock24, locale).format(it) } ?: ANY_TIME
    }

    /**
     * What a todo says it is, with its tags: "Todo #errands" at a time, "Todo, due today" on a day
     * alone, and when it was due once it is overdue: "Todo, due yesterday", "Todo, due Fri 18 Dec 09:00".
     */
    fun todoWords(task: DayPlan.Task, today: LocalDate, clock24: Boolean, locale: Locale = Locale.getDefault()): String {
        val t = task.todo
        val what = if (t.tags.isEmpty()) "Todo" else "Todo " + TodoTags.words(t.tags)
        val day = t.dueDay ?: return what
        if (!task.overdue && t.dueTime != null) return what
        val due = TodoDue.words(day, t.dueTime, today, clock24, locale)
        // "Yesterday", "Today" and "Tomorrow" are inside a sentence here; a weekday's name keeps its capital.
        val near = !day.isBefore(today.minusDays(1)) && !day.isAfter(today.plusDays(1))
        return "$what, due " + if (near) due.replaceFirstChar { it.lowercase() } else due
    }

    /** "Today", "Tomorrow", or the day: "Mon 22 Dec", as the Agenda card heads it ([TimeFormats.dayName]). */
    fun label(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String =
        TimeFormats.dayName(day, today, locale)

    /**
     * [e]'s row under [day] (the day it starts when not given) at [now]. It is on now under today alone, and an event
     * that takes the whole day never is.
     */
    fun row(
        e: AgendaEvent,
        zone: ZoneId,
        now: Long,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        day: LocalDate = EventDays.first(e.begin, zone),
    ): Row = Row(
        DayPlan.Event(e),
        time(e, day, zone, clock24, locale),
        e.title,
        e.where,
        now = e.begin <= now && now < e.end && day == EventDays.first(now, zone) && !Agenda.wholeDay(e, day, zone),
    )

    /**
     * When [e] is on [day], one of its days: its range, or its start alone when it has no length. One that goes on past
     * midnight has "From 22:00" on its first day, "All day" on those between and "Until 14:00" on its last.
     */
    fun time(e: AgendaEvent, day: LocalDate, zone: ZoneId, clock24: Boolean, locale: Locale = Locale.getDefault()): String {
        if (Agenda.wholeDay(e, day, zone)) return ALL_DAY
        val clock = TimeFormats.clockFormat(clock24, locale)
        fun at(ms: Long) = clock.format(Instant.ofEpochMilli(ms).atZone(zone))
        return when (EventDays.part(day, e.begin, e.end, zone)) {
            EventDays.Part.START -> "From ${at(e.begin)}"
            EventDays.Part.END -> "Until ${at(e.end)}"
            else -> if (e.end <= e.begin) at(e.begin) else "${at(e.begin)}–${at(e.end)}"
        }
    }
}
