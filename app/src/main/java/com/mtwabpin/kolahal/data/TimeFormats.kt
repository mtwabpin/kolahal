// LAST_UPDATED: [2026-12-28 Mon 13:06]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * How Kolahal writes a time of day, a day and a span of time, in one place:
 * - the clock: `22:40`, or `10:40 PM` without the 24-hour setting ([Keys.CLOCK_24H]);
 * - the day: `Tue 20 Oct`;
 * - a day by its name when it is near: `today`, `yesterday`;
 * - a span of time: `6h 7m` ([duration]), in the terminal and on the cards alike.
 *
 * [clock] and [DAY] are patterns. [DateTimeFormatter] and [java.text.SimpleDateFormat] read them
 * the same way, so code that needs a longer pattern (`Tue 20 Oct, `) builds on them.
 *
 * A plugin gets the same words from `fmt.clock`, `fmt.day`, `fmt.ago` and `fmt.duration`, worked
 * out at a [Now].
 */
object TimeFormats {
    /**
     * A moment as the phone sees it: [ms] since 1970, the phone's time zone and language, and the
     * 24-hour setting ([Keys.CLOCK_24H]). A plugin's words for a time are worked out at one.
     */
    data class Now(val ms: Long, val zone: ZoneId, val locale: Locale, val clock24: Boolean) {
        /** The day it is, in [zone]. */
        val today: LocalDate get() = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

        companion object {
            /** This moment on this phone, with [clock24] as the setting says. */
            fun system(clock24: Boolean): Now =
                Now(System.currentTimeMillis(), ZoneId.systemDefault(), Locale.getDefault(), clock24)
        }
    }

    /** The pattern for a day: `Tue 20 Oct`. */
    const val DAY = "EEE d MMM"

    /** The pattern for a day in full, without the year: `Tuesday 20 October`. The empty log's clock has it under the time. */
    const val DAY_IN_FULL = "EEEE d MMMM"

    /** The pattern for a time of day: `22:40` with [clock24], `10:40 PM` without; with [seconds], `22:40:05`. */
    fun clock(clock24: Boolean, seconds: Boolean = false): String = when {
        seconds -> if (clock24) "HH:mm:ss" else "h:mm:ss a"
        else -> if (clock24) "HH:mm" else "h:mm a"
    }

    /** A formatter for [clock] in [locale]. */
    fun clockFormat(clock24: Boolean, locale: Locale = Locale.getDefault()): DateTimeFormatter =
        DateTimeFormatter.ofPattern(clock(clock24), locale)

    /**
     * The pattern for the time beside a log line: `22:40`, or `10:40` without the 24-hour setting.
     * No AM or PM, as a line is short and the day is above it. The next alarm uses it too.
     */
    fun lineClock(clock24: Boolean): String = if (clock24) "HH:mm" else "h:mm"

    /** A formatter for [DAY] in [locale]. */
    fun dayFormat(locale: Locale = Locale.getDefault()): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DAY, locale)

    /** A formatter for a day of [year] seen in [thisYear]: [DAY], with the year when they differ (`Thu 2 Dec 2027`). */
    fun dayFormat(
        year: Int,
        thisYear: Int,
        locale: Locale = Locale.getDefault()
    ): DateTimeFormatter =
        DateTimeFormatter.ofPattern(if (year == thisYear) DAY else "$DAY yyyy", locale)

    /**
     * When something is due, seen from [now]: `18:30` today, `tomorrow 09:00`, `Fri 23 Oct 08:00`,
     * or `Thu 2 Dec 2027 08:00` in another year. With [capital], `Tomorrow`, at the start of a line.
     * [at] and [now] are in milliseconds. `reminders` and the reminders card both say it this way.
     */
    fun whenLabel(
        at: Long,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        capital: Boolean = false
    ): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = clockFormat(clock24, locale).format(t)
        return when (t.toLocalDate()) {
            today -> time
            today.plusDays(1) -> (if (capital) "Tomorrow " else "tomorrow ") + time
            else -> t.format(dayFormat(t.year, today.year, locale)) + " " + time
        }
    }

    /**
     * [day] as seen from [today]: `today`, `yesterday`, or the day itself (`Tue 20 Oct`).
     * With [capital], the two words start with a capital letter: `Today`, `Yesterday`. The day
     * itself stays as [locale] writes it.
     */
    fun dayLabel(
        day: LocalDate,
        today: LocalDate,
        locale: Locale = Locale.getDefault(),
        capital: Boolean = false
    ): String = when (day) {
        today -> if (capital) "Today" else "today"
        today.minusDays(1) -> if (capital) "Yesterday" else "yesterday"
        else -> day.format(dayFormat(locale))
    }

    /**
     * [day] as a heading names it, seen from [today]: `Today`, `Tomorrow`, `Yesterday`, or the day
     * itself (`Tue 20 Oct`), with the year when it isn't [today]'s (`Thu 2 Dec 2027`). The Agenda
     * card, its line in the log (`page.log`) and the Agenda window head their days so, and a todo's
     * due day and `fmt.day` say a day so.
     */
    fun dayName(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String =
        when (day) {
            today -> TODAY
            today.plusDays(1) -> TOMORROW
            today.minusDays(1) -> "Yesterday"
            else -> day.format(dayFormat(day.year, today.year, locale))
        }

    /** The headings of the day it is and the next ([dayName]). */
    const val TODAY = "Today"
    const val TOMORROW = "Tomorrow"

    /**
     * How long ago [at] was, seen from [now], as a feed's item says it: `now`, `12 min`, `2 h`,
     * `3 d`, then the day (`3 Dec`), with the year when it isn't [now]'s year (`3 Dec 2025`). A time
     * after [now] (a clock ahead) is `now`. The Feeds screen and the log's feed lines both say it so;
     * a log line works it out when it is drawn, so its age stays true for days.
     */
    fun age(
        at: Long,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val minutes = (now - at) / 60_000
        return when {
            minutes < 1 -> "now"
            minutes < 60 -> "$minutes min"
            minutes < 24 * 60 -> "${minutes / 60} h"
            minutes < 7 * 24 * 60 -> "${minutes / (24 * 60)} d"
            else -> {
                val day = Instant.ofEpochMilli(at).atZone(zone)
                val year = Instant.ofEpochMilli(now).atZone(zone).year
                day.format(DateTimeFormatter.ofPattern(if (day.year == year) "d MMM" else "d MMM yyyy", locale))
            }
        }
    }

    /**
     * A time span as people say it: `4h 12m`, `3h` for a whole hour, or `38m`. Under a minute is `0m`.
     * The one form Kolahal writes a span of time in: `usage`, `top` and the daily limit, and the cards
     * ([com.mtwabpin.kolahal.ui.widgets.WidgetWords.hoursAndMinutes]): "Sunrise in 6h 7m", "5h 30m behind".
     */
    fun duration(ms: Long): String {
        val minutes = ms / 60_000
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "${m}m"
            m == 0L -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }
}
