// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month

/**
 * The times that `remind`, `timer`, `alarm` and a todo's `due` read without Lab's Answers ([com.mtwabpin.kolahal.data.Lab.Feature.ANSWERS]): those of
 * 1.16.0, in the same words. [TimeSpec] asks here while the switch is off, and has the parts both use. When the feature stays
 * for good, this goes. Pure.
 */
internal object PlainTimes {
    private const val MAX_DURATION_S = TimeSpec.MAX_DURATION_S
    private val DEFAULT_TIME: LocalTime get() = TimeSpec.DEFAULT_TIME

    private fun parseDuration(raw: String) = TimeSpec.parseDuration(raw)
    private fun parseClock(raw: String, allowBareHour: Boolean) = TimeSpec.parseClock(raw, allowBareHour)

    /**
     * Returns the duration in seconds when [tokens] start with one (`2h`, `in 10m`, `in 20 min`), else
     * null. Callers add it to the real clock, because across a DST change, wall-clock math on
     * [TimeSpec.Parsed.at] is one hour off.
     */
    fun relativeSeconds(tokens: List<String>): Long? {
        val first = tokens.getOrNull(0)?.lowercase() ?: return null
        if (first == "at") return null
        if (first == "in") return parseDuration(tokens.getOrNull(1)?.lowercase() ?: return null)
            ?: spelledDuration(tokens.getOrNull(1), tokens.getOrNull(2))
        return parseDuration(first)
    }

    /** A unit's words and its length in seconds, for [spelledDuration]. */
    private val UNIT_WORDS: Map<String, Long> = buildMap {
        for (w in listOf("s", "sec", "secs", "second", "seconds")) put(w, 1L)
        for (w in listOf("m", "min", "mins", "minute", "minutes")) put(w, 60L)
        for (w in listOf("h", "hr", "hrs", "hour", "hours")) put(w, 3_600L)
        for (w in listOf("d", "day", "days")) put(w, 86_400L)
    }

    /**
     * A number and its unit as two words (`20 min`, `2 hours`, `1 day`), in seconds, or null. Read only
     * after `in` ([parseWhen]): `remind 2 days off` is about two days off, `remind in 2 days …` is in two days.
     */
    private fun spelledDuration(number: String?, unit: String?): Long? {
        val n = number?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull() ?: return null
        val seconds = UNIT_WORDS[unit?.lowercase() ?: return null] ?: return null
        return n.takeIf { it in 1..MAX_DURATION_S / seconds }?.times(seconds)
    }

    /** Parses a weekday: "fri", "friday" (at least three letters). */
    private fun weekday(token: String): DayOfWeek? {
        val t = token.lowercase()
        if (t.length < 3) return null
        return DayOfWeek.entries.firstOrNull { it.name.lowercase().startsWith(t) }
    }

    /** Parses a month: "dec", "december" (at least three letters). */
    private fun month(token: String): Month? {
        val t = token.lowercase().trimEnd('.')
        if (t.length < 3) return null
        return Month.entries.firstOrNull { it.name.lowercase().startsWith(t) }
    }

    /** Parses a day of the month: "3", "3rd", "21st". */
    private fun dayOfMonth(token: String): Int? =
        token.lowercase().removeSuffix("st").removeSuffix("nd").removeSuffix("rd")
            .removeSuffix("th")
            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()
            ?.takeIf { it in 1..31 }

    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val YEAR = Regex("^\\d{4}$")

    private val LEAP_YEAR: LocalDate = LocalDate.of(2028, 1, 1)
    private val DAY_NUMBER = Regex("^\\d+(st|nd|rd|th)?$", RegexOption.IGNORE_CASE)

    /**
     * True when the tokens from the third one look like a date, valid or not: a month and a number in
     * either order, or `2027-12-03`.
     */
    private fun looksLikeDate(tokens: List<String>): Boolean {
        val a = tokens.getOrNull(2) ?: return false
        if (ISO_DATE.matches(a)) return true
        val b = tokens.getOrNull(3) ?: return false
        return (month(a) != null && DAY_NUMBER.matches(b)) || (DAY_NUMBER.matches(a) && month(b) != null)
    }

    /** A date read from the tokens, how many tokens it used, and whether it gave a year. */
    private data class Day(val date: LocalDate, val used: Int, val yearGiven: Boolean)

    /** Parses `dec 3`, `3 dec`, `december 3rd`, any of these with a year after it (`dec 3 2027`), or `2027-12-03`. */
    private fun parseDate(tokens: List<String>, i: Int, today: LocalDate): Day? {
        val a = tokens.getOrNull(i) ?: return null
        if (ISO_DATE.matches(a)) return runCatching { Day(LocalDate.parse(a), 1, true) }.getOrNull()
        val b = tokens.getOrNull(i + 1) ?: return null
        val (m, d) = month(a)?.let { m -> dayOfMonth(b)?.let { m to it } }
            ?: dayOfMonth(a)?.let { d -> month(b)?.let { it to d } }
            ?: return null
        val year = tokens.getOrNull(i + 2)?.takeIf { YEAR.matches(it) }?.toInt()
        // Without a year, use this year, or the next year that has the date (29 February).
        val date =
            if (year != null) runCatching { LocalDate.of(year, m, d) }.getOrNull() else nextWith(
                today.year,
                m,
                d
            )
        return Day(date ?: return null, if (year != null) 3 else 2, year != null)
    }

    /** Returns [month] [day] in [from], or in the first later year that has that day. Null when no year does. */
    private fun nextWith(from: Int, month: Month, day: Int): LocalDate? =
        (from..from + 8).firstNotNullOfOrNull { y ->
            runCatching {
                LocalDate.of(
                    y,
                    month,
                    day
                )
            }.getOrNull()
        }

    /**
     * Parses the start of [tokens]: `10m`, `in 2h`, `in 20 min`, `1h30m`, `18:30`, `at 6pm`, `tomorrow 9:00`,
     * `today 17:00`, `fri 8am`, `dec 3`, `on 3 dec 2027 at 10:00`, `2027-12-03`.
     * If the time has already passed:
     * - a clock time means tomorrow
     * - a weekday means next week
     * - a date without a year means next year
     *
     * Returns null when the tokens don't start with a time.
     */
    fun parseWhen(tokens: List<String>, now: LocalDateTime): TimeSpec.Parsed? {
        var i = 0
        val first = tokens.getOrNull(0)?.lowercase() ?: return null
        if (first == "in" || first == "at" || first == "on") i = 1
        val head = tokens.getOrNull(i)?.lowercase() ?: return null

        if (first != "at" && first != "on") parseDuration(head)?.let {
            return TimeSpec.Parsed(
                now.plusSeconds(
                    it
                ).withNano(0), i + 1
            )
        }
        // `in 20 min`: the number and its unit as two words.
        if (first == "in") return spelledDuration(head, tokens.getOrNull(2))
            ?.let { TimeSpec.Parsed(now.plusSeconds(it).withNano(0), 3) }

        parseDate(tokens, i, now.toLocalDate())?.let { day ->
            var j = i + day.used
            val at = tokens.getOrNull(j)?.lowercase() == "at"
            if (at) j++
            // Accept a bare hour only after `at`: `dec 3 2 tickets` is about two tickets.
            val time = tokens.getOrNull(j)?.let { parseClock(it, allowBareHour = at) }
            var whenAt = day.date.atTime(time ?: DEFAULT_TIME)
            // If the date has passed this year, use the next year that has the day (29 February
            // returns after four years).
            if (!day.yearGiven && !whenAt.isAfter(now)) {
                whenAt = nextWith(
                    day.date.year + 1,
                    day.date.month,
                    day.date.dayOfMonth
                )?.atTime(whenAt.toLocalTime()) ?: return null
            }
            if (!whenAt.isAfter(now)) return null
            return TimeSpec.Parsed(whenAt, if (time != null) j + 1 else i + day.used)
        }

        val weekday = weekday(head)
        val day: LocalDate? = when (head) {
            "today" -> now.toLocalDate()
            "tomorrow", "tmrw", "tmr" -> now.toLocalDate().plusDays(1)
            // Today's weekday name means today, if its time is still ahead.
            else -> weekday?.let { dow ->
                var d = now.toLocalDate()
                while (d.dayOfWeek != dow) d = d.plusDays(1)
                d
            }
        }
        if (day != null) {
            var j = i + 1
            if (tokens.getOrNull(j)?.lowercase() == "at") j++
            val time = tokens.getOrNull(j)?.let { parseClock(it, allowBareHour = true) }
            var at = day.atTime(time ?: DEFAULT_TIME)
            if (weekday != null && !at.isAfter(now)) at = at.plusWeeks(1)
            // "today 9:00" typed at 10:00 is in the past. Refuse it instead of firing at once.
            if (!at.isAfter(now)) return null
            return TimeSpec.Parsed(at, if (time != null) j + 1 else i + 1)
        }

        val time = parseClock(head, allowBareHour = first == "at") ?: return null
        var at = now.toLocalDate().atTime(time)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return TimeSpec.Parsed(at, i + 1)
    }

    /**
     * Parses a todo's due day at the start of [tokens] (`todo add … due <when>`, `todo due <n> <when>`):
     * `today`, `tomorrow`, `fri`, `dec 19`, `19 dec 2027`, `2027-12-19`, each with a time after it if
     * you like (`fri 18:30`, `tomorrow at 9`, `19 dec 6pm`); `on` may come first. A time alone
     * (`18:30`, `at 9`) is today's, or tomorrow's once it has passed; a span (`3d`, `in 2h`) counts from now,
     * and has a time unless it is whole days.
     * Unlike [parseWhen], a day alone has no time, and a day is never refused for being past:
     * - a weekday is the next one, today's included;
     * - a date without a year is this year's, or next year's once it has passed;
     * - a date with a year may be past: the todo is overdue.
     * Returns null when the tokens don't start with a day or a time.
     */
    fun parseDue(tokens: List<String>, now: LocalDateTime): TimeSpec.Due? {
        var i = 0
        val first = tokens.getOrNull(0)?.lowercase() ?: return null
        if (first == "in" || first == "at" || first == "on") i = 1
        val head = tokens.getOrNull(i)?.lowercase() ?: return null
        val today = now.toLocalDate()

        if (first != "at" && first != "on") parseDuration(head)?.let { seconds ->
            val at = now.plusSeconds(seconds)
            return TimeSpec.Due(at.toLocalDate(), if (seconds % 86_400 == 0L) null else at.toLocalTime().withSecond(0).withNano(0), i + 1)
        }
        if (first == "in") return null

        // A time after the day, `at` before it if you like. A bare hour only after `at`, or after a day's name.
        fun timeAfter(j0: Int, bareHour: Boolean): Pair<LocalTime?, Int> {
            var j = j0
            val at = tokens.getOrNull(j)?.lowercase() == "at"
            if (at) j++
            val time = tokens.getOrNull(j)?.let { parseClock(it, allowBareHour = at || bareHour) }
            return if (time != null) time to j + 1 else null to j0
        }

        parseDate(tokens, i, today)?.let { day ->
            var date = day.date
            if (!day.yearGiven && date.isBefore(today)) date = nextWith(date.year + 1, date.month, date.dayOfMonth) ?: return null
            val (time, end) = timeAfter(i + day.used, bareHour = false)
            return TimeSpec.Due(date, time, end)
        }

        val weekday = weekday(head)
        val named: LocalDate? = when (head) {
            "today" -> today
            "tomorrow", "tmrw", "tmr" -> today.plusDays(1)
            else -> weekday?.let { dow ->
                var d = today
                while (d.dayOfWeek != dow) d = d.plusDays(1)
                d
            }
        }
        if (named != null) {
            val (time, end) = timeAfter(i + 1, bareHour = true)
            return TimeSpec.Due(named, time, end)
        }

        val time = parseClock(head, allowBareHour = first == "at") ?: return null
        val day = if (now.toLocalTime().isBefore(time)) today else today.plusDays(1)
        return TimeSpec.Due(day, time, i + 1)
    }

    /**
     * Parses `every day 8:00`, `every weekday`, `every weekend`, `every mon,thu 19:00`,
     * `every month 1st`, `every year mar 14`. Each can have a time, with or without `at`. The default
     * time is 9:00. Returns null when [tokens] don't start with `every` and one of these.
     */
    fun parseRepeat(tokens: List<String>, now: LocalDateTime): TimeSpec.Repeating? {
        if (tokens.getOrNull(0)?.lowercase() != "every") return null
        val head = tokens.getOrNull(1)?.lowercase() ?: return null
        val today = now.toLocalDate()
        var j = 2
        val rule = when (head) {
            "day", "days", "daily" -> "day"
            "weekday", "weekdays" -> "weekdays"
            "weekend", "weekends" -> "weekend"
            "month" -> {
                val n = tokens.getOrNull(2)?.let(::dayOfMonth)
                if (n != null) j = 3
                "month:${n ?: today.dayOfMonth}"
            }

            "year" -> {
                // Parse in a leap year, so 29 February is a valid date. Other years use the 28th ([Repeat]).
                val day = parseDate(tokens, 2, LEAP_YEAR)
                // It looks like a date but isn't valid here (`feb 30`, or `mar 14 2027`, because it
                // repeats every year). Treat it as a mistake, not as the reminder's words.
                if (day?.yearGiven == true || (day == null && looksLikeDate(tokens))) return null
                if (day != null) j = 2 + day.used
                val d = day?.date ?: today
                // Use plain digits in any phone language, because the rule is stored and read back.
                String.format(java.util.Locale.ROOT, "year:%02d-%02d", d.monthValue, d.dayOfMonth)
            }

            else -> head.split(',').map { weekday(it) ?: return null }.distinct().sorted()
                .joinToString(",") { it.name.lowercase().take(3) }
        }
        val at = tokens.getOrNull(j)?.lowercase() == "at"
        if (at) j++
        val time = tokens.getOrNull(j)?.let { parseClock(it, allowBareHour = at) }
        if (time != null) j++ else if (at) return null
        return TimeSpec.Repeating(rule, Repeat.next(rule, time ?: DEFAULT_TIME, now), j)
    }
}
