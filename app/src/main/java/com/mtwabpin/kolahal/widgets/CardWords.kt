// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The words a card and its line in the log (`page.log`, [PageText]) share, so a page says the same
 * thing in both. The card's words ([com.mtwabpin.kolahal.ui.widgets.WidgetWords]) and the log line
 * call these. The log line is made in the plugin's process, which has no UI, so they are here. Pure,
 * so JVM tests cover it.
 */
object CardWords {
    /** What an empty list says without its own `empty` text. */
    const val NOTHING = "Nothing to show"

    /** What an agenda with no event to show says without its own `empty` text. */
    const val NO_EVENTS = "No events"

    /** A value with its unit: "24°C", "68%", but "12 km". A unit that starts with a letter gets a space. */
    fun joined(value: String, unit: String?): String = when {
        unit.isNullOrEmpty() -> value
        unit.first().isLetter() -> "$value $unit"
        else -> value + unit
    }

    /** The arrow beside a change. An unknown trend has none. */
    fun arrow(trend: String?): String? = when (trend) {
        "up" -> "↑"
        "down" -> "↓"
        "flat" -> "→"
        else -> null
    }

    /** A clock of [seconds] left: "0:05", "4:12", "1:04:12". */
    fun clockText(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        val sec = (s % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$sec" else "$m:$sec"
    }

    /**
     * The time from [since] to [now], both in seconds, as a card that counts up shows it: a number and
     * its unit. In [style] "clock" it is hours, minutes and seconds, "1:24:07", with no unit, and the
     * hours go on past a day; else whole days, "12" and "days". Before [since] it is 0.
     */
    fun passed(since: Long, now: Long, style: String?): Pair<String, String?> {
        val passed = (now - since).coerceAtLeast(0)
        if (style == "clock") return String.format(Locale.ROOT, "%d:%02d:%02d", passed / 3600, passed / 60 % 60, passed % 60) to null
        val days = passed / 86_400
        return "$days" to if (days == 1L) "day" else "days"
    }

    /** A share's part in words: its own `text`, else its percent of the [sum] of all parts. */
    fun partText(part: WidgetSpec.Part, sum: Float): String? =
        part.text ?: if (sum > 0f) "${(part.value / sum * 100).roundToInt()}%" else null

    /** One day of an agenda, its [date], with its [events] in the order they show. */
    data class AgendaEvents(val date: LocalDate, val events: List<WidgetSpec.Event>)

    /**
     * The events [spec] shows at [now] (seconds), by day in the time zone [zone], the first day first.
     * - The days are today and the ones after it, as many as the agenda's `days`.
     * - An event that has ended is left out. One with no `ends` is over when its day is.
     * - An event that began on an earlier day and still goes on is under today.
     * - In a day, all-day events come first, then the others by their start. Events at the same
     *   moment stay in the plugin's order. On Kolahal's Agenda card, overdue todos come before them
     *   all, and todos for any time after ([WidgetSpec.Plan]).
     */
    fun agendaDays(spec: WidgetSpec.Agenda, now: Long, zone: ZoneId): List<AgendaEvents> {
        fun day(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate()
        val today = day(now)
        val last = today.plusDays(spec.days.coerceIn(WidgetParser.MIN_DAYS, WidgetParser.MAX_DAYS) - 1L)
        val byDay = java.util.TreeMap<LocalDate, MutableList<WidgetSpec.Event>>()
        for (event in spec.events) {
            val began = day(event.starts)
            val ends = event.ends
            val over = if (ends != null) ends <= now else began.isBefore(today)
            if (over) continue
            val on = if (began.isBefore(today)) today else began
            if (!on.isAfter(last)) byDay.getOrPut(on) { ArrayList() } += event
        }
        // A stable sort: events at the same moment stay in the plugin's order.
        return byDay.map { (date, events) -> AgendaEvents(date, events.sortedWith(compareBy({ placeOf(it) }, { it.starts }))) }
    }

    /** Where [event] is in its day: overdue todos, all-day events, what has a time, then todos for any time. */
    private fun placeOf(event: WidgetSpec.Event): Int = when (event.plan?.place) {
        WidgetSpec.Plan.Place.OVERDUE -> 0
        WidgetSpec.Plan.Place.ANY_TIME -> 3
        else -> if (event.allDay) 1 else 2
    }

    /**
     * When [event] is, beside its title, at [now] (seconds) in the time zone [zone]: "all day", "now"
     * for one with an end that has begun, else its start as [clock] writes it. A todo without a time
     * says "any time", or "overdue"; the ask for the calendar has no time.
     */
    fun agendaTime(event: WidgetSpec.Event, now: Long, zone: ZoneId, clock: DateTimeFormatter): String = when {
        event.plan?.kind == WidgetSpec.Plan.Kind.ASK -> ""
        event.plan?.place == WidgetSpec.Plan.Place.OVERDUE -> "overdue"
        event.plan?.place == WidgetSpec.Plan.Place.ANY_TIME -> "any time"
        event.allDay -> "all day"
        event.ends != null && event.starts <= now -> "now"
        else -> Instant.ofEpochSecond(event.starts).atZone(zone).format(clock)
    }
}
