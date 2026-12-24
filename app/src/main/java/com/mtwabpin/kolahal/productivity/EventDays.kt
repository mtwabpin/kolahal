// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The days an event with times covers, and what it takes of each: an event that goes on past midnight is on every
 * one of its days, as calendars show it. `agenda`, the Agenda window and the agenda cards read it here. Times are in
 * milliseconds, and an end is exclusive: an event that ends at midnight isn't on the day that starts then.
 * Pure (EventDaysTest).
 */
object EventDays {
    /** What an event takes of one of its days. */
    enum class Part {
        /** It starts and ends on it: "10:00–11:00". */
        INSIDE,

        /** It starts on it and goes on after midnight: "From 22:00". */
        START,

        /** It has begun before, or as the day starts, and goes on to its end: "All day". */
        WHOLE,

        /** It has begun before and ends on it: "Until 14:00". */
        END,
    }

    /** The day an event starts on. */
    fun first(begin: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()

    /** The last day an event is on: the day it starts for one with no length. */
    fun last(begin: Long, end: Long, zone: ZoneId): LocalDate = first(maxOf(begin, end - 1), zone)

    /** What an event takes of [day], one of its days. */
    fun part(day: LocalDate, begin: Long, end: Long, zone: ZoneId): Part {
        val starts = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return when {
            first(begin, zone) == last(begin, end, zone) -> Part.INSIDE
            begin <= starts && end >= next -> Part.WHOLE
            begin < starts -> Part.END
            else -> Part.START
        }
    }
}
