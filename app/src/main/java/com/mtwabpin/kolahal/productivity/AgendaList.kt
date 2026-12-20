// LAST_UPDATED: [2026-12-20 Sun 11:03]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The Agenda window's list (`gui agenda`): the events of the next [DAYS] days under their days, and
 * each event's words. Pure (AgendaListTest).
 * - The days and the events in them are [Agenda.group]'s: a day with nothing is left out, all-day
 *   events come first, and an event that has ended is gone.
 * - A day is "Today", "Tomorrow", then its date ("Mon 22 Dec"), as the Reminders window and the
 *   Agenda card say them.
 * - An event's time is its range in the clock's words ("10:00–11:00", "10:00 AM–11:00 AM"), as
 *   `agenda` writes it, or "All day". One that is on now says so first ("Now · 10:00–11:00").
 */
object AgendaList {
    /** How many days the window shows, today first. */
    const val DAYS = 14

    /** What the window says with no event in those days. */
    const val EMPTY = "Nothing on your calendar in the next $DAYS days"

    const val TODAY = "Today"
    const val TOMORROW = "Tomorrow"
    const val ALL_DAY = "All day"
    const val NOW = "Now"

    /** One event's row: its [time] ("10:00–11:00", "All day"), and whether it is on [now]. */
    data class Row(val event: AgendaEvent, val time: String, val now: Boolean) {
        /** The line over the title: the time, after "Now · " while it is on. */
        val shownTime: String get() = if (now) "$NOW · $time" else time

        /** What a screen reader says for the row: "Now, 10:00 to 11:00, Standup, Room 2". */
        val spoken: String
            get() = listOfNotNull(
                NOW.takeIf { now },
                time.replace("–", " to "),
                event.title,
                event.where,
            ).joinToString(", ")
    }

    /** One day of the list: its [label] ("Today", "Tomorrow", "Mon 22 Dec") and its rows, at least one. */
    data class Day(val date: LocalDate, val label: String, val rows: List<Row>)

    /** The list at [now] (milliseconds) of [events], as [Agenda.query] read them from today for [DAYS] days. */
    fun days(
        events: List<AgendaEvent>,
        zone: ZoneId,
        now: Long,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
    ): List<Day> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return Agenda.group(events, zone, today, DAYS, now).map { (day, list) ->
            Day(day, label(day, today, locale), list.map { row(it, zone, now, clock24, locale) })
        }
    }

    /** "Today", "Tomorrow", or the day: "Mon 22 Dec". */
    fun label(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (day) {
        today -> TODAY
        today.plusDays(1) -> TOMORROW
        else -> day.format(TimeFormats.dayFormat(locale))
    }

    /** [e]'s row at [now]. An event with no length has its start alone. An all-day event is never on now. */
    fun row(e: AgendaEvent, zone: ZoneId, now: Long, clock24: Boolean, locale: Locale = Locale.getDefault()): Row {
        if (e.allDay) return Row(e, ALL_DAY, now = false)
        val clock = TimeFormats.clockFormat(clock24, locale)
        fun at(ms: Long) = clock.format(Instant.ofEpochMilli(ms).atZone(zone))
        val time = if (e.end <= e.begin) at(e.begin) else "${at(e.begin)}–${at(e.end)}"
        return Row(e, time, now = e.begin <= now && now < e.end)
    }
}
