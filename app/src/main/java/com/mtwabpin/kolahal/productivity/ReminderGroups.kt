// LAST_UPDATED: [2026-12-21 Mon 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The Reminders window's groups, in their order, each with its heading. */
enum class ReminderGroup(val title: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    LATER("Later"),
    REPEATING("Repeating"),
}

/**
 * How the Reminders window (`gui reminders`) sorts and labels the reminders. Pure.
 * - A reminder that fires once goes under the day it is due: Today, Tomorrow or Later. One that is
 *   due already, as when the phone was off at its time, is under Today: it fires the moment it can.
 * - One that repeats goes under Repeating, whatever its next time: it is always there, and the
 *   ones that fire once keep Today for themselves.
 * - Soonest first in each group.
 */
object ReminderGroups {
    /** The group [r] goes in, at [nowMs] in [zone]. */
    fun groupOf(r: Reminder, nowMs: Long, zone: ZoneId): ReminderGroup {
        if (r.repeat != null) return ReminderGroup.REPEATING
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDate()
        return when {
            !day.isAfter(today) -> ReminderGroup.TODAY
            day == today.plusDays(1) -> ReminderGroup.TOMORROW
            else -> ReminderGroup.LATER
        }
    }

    /** [list] in its groups, in [ReminderGroup]'s order, soonest first in each. A group with none is left out. */
    fun of(list: List<Reminder>, nowMs: Long, zone: ZoneId): List<Pair<ReminderGroup, List<Reminder>>> {
        val by = list.sortedWith(compareBy<Reminder>({ it.at }, { it.id })).groupBy { groupOf(it, nowMs, zone) }
        return ReminderGroup.entries.mapNotNull { g -> by[g]?.let { g to it } }
    }

    /**
     * [r]'s time on its row in [group]: the clock alone under Today and Tomorrow ("18:30"), the day
     * and the clock under Later ("Fri 23 Oct 08:00"), and the next time under Repeating ("Today
     * 18:30", "Tomorrow 09:00", "Mon 21 Dec 19:00"). One under Today from an earlier day has its day.
     * The clock follows the 24-hour setting ([clock24], `clock.24h`).
     */
    fun timeLabel(
        r: Reminder,
        group: ReminderGroup,
        nowMs: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val t = Instant.ofEpochMilli(r.at).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val clock = TimeFormats.clockFormat(clock24, locale).format(t)
        val near = t.toLocalDate() == today || t.toLocalDate() == today.plusDays(1)
        return when {
            group == ReminderGroup.REPEATING && t.toLocalDate() == today -> "Today $clock"
            (group == ReminderGroup.TODAY || group == ReminderGroup.TOMORROW) && near -> clock
            else -> TimeFormats.whenLabel(r.at, nowMs, zone, clock24, locale, capital = true)
        }
    }

    /**
     * When a past reminder went off ([at]), on its row under Past and in `remind past`: the day and the
     * clock, "Today 09:00", "Yesterday 18:30", "Sat 12 Dec 09:00", with the year when it isn't this
     * one's ("Thu 31 Dec 2026 21:00"). The clock follows the 24-hour setting ([clock24], `clock.24h`).
     */
    fun pastLabel(
        at: Long,
        nowMs: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = when (t.toLocalDate()) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> t.format(TimeFormats.dayFormat(t.year, today.year, locale))
        }
        return "$day ${TimeFormats.clockFormat(clock24, locale).format(t)}"
    }

    /** How [r] repeats, for its row: "Every Mon", "Every weekday". Null for once, and for a rule that can't be read. */
    fun repeatLabel(r: Reminder): String? =
        r.repeat?.let { rule -> runCatching { Repeat.label(rule) }.getOrNull() }?.replaceFirstChar { it.uppercase() }
}
