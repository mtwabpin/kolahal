// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.commands.CommandParsing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToLong
import com.mtwabpin.kolahal.data.Lab

/**
 * Pure parsing of the times and durations that the user types after `remind`, `timer`, `alarm` and a todo's `due`.
 * Without Lab's Answers ([Lab.Feature.ANSWERS]) [relativeSeconds], [parseWhen], [parseDue] and [parseRepeat] read what they
 * read before it ([PlainTimes]).
 */
object TimeSpec {
    private val DURATION = Regex("^(?:(\\d+)d)?(?:(\\d+)h)?(?:(\\d+)m(?:in)?)?(?:(\\d+)s)?$")
    private val CLOCK = Regex("^(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a|p)?$")

    /**
     * Converts "10m", "2h", "1h30m", "90s" or "1d" to seconds. A bare number counts as minutes only
     * when [bareMinutes] is true (`timer 5`), because `remind 2 tickets` must not mean two minutes.
     */
    fun parseDuration(raw: String, bareMinutes: Boolean = false): Long? {
        val s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        if (s.all { it.isDigit() }) return if (bareMinutes) s.toLongOrNull()
            ?.takeIf { it in 1..MAX_DURATION_S / 60 }?.times(60) else null
        val m = DURATION.find(s) ?: return null
        val (d, h, min, sec) = m.destructured
        if (d.isEmpty() && h.isEmpty() && min.isEmpty() && sec.isEmpty()) return null
        // Each part is at most [MAX_DURATION_S]. Bigger values overflowed into a few hours, or later
        // gave a time that a date can't hold.
        fun part(digits: String, unit: Long) = if (digits.isEmpty()) 0L else digits.toLongOrNull()
            ?.takeIf { it <= MAX_DURATION_S / unit }?.times(unit)

        val total = (part(d, 86_400) ?: return null) + (part(h, 3_600) ?: return null) +
                (part(min, 60) ?: return null) + (part(sec, 1) ?: return null)
        return total.takeIf { it in 1..MAX_DURATION_S }
    }

    /** The longest duration accepted: a hundred years. */
    const val MAX_DURATION_S = 100L * 366 * 86_400

    /** Parses "18:30", "9:05", "6pm" or "6:30pm". A bare hour ("9") is accepted only when [allowBareHour] is true. */
    fun parseClock(raw: String, allowBareHour: Boolean = false): LocalTime? {
        val s = raw.trim().lowercase()
        val m = CLOCK.find(s) ?: return null
        val (hRaw, minRaw, ampm) = m.destructured
        if (minRaw.isEmpty() && ampm.isEmpty() && !allowBareHour) return null
        var hour = hRaw.toInt()
        val minute = minRaw.toIntOrNull() ?: 0
        if (minute > 59) return null
        if (ampm.isNotEmpty()) {
            if (hour !in 1..12) return null
            if (ampm.startsWith("p") && hour != 12) hour += 12
            if (ampm.startsWith("a") && hour == 12) hour = 0
        }
        if (hour > 23) return null
        return LocalTime.of(hour, minute)
    }

    /** A point in time, and how many leading tokens described it. The other tokens are the reminder text. */
    data class Parsed(val at: LocalDateTime, val consumed: Int)

    /**
     * Returns the duration in seconds when [tokens] start with one (`2h`, `1h 30m`, `in 10m`, `in 20 min`,
     * `in half an hour`), else null. Callers add it to the real clock, because across a DST change,
     * wall-clock math on [Parsed.at] is one hour off.
     */
    fun relativeSeconds(tokens: List<String>): Long? = if (!Lab.has(Lab.Feature.ANSWERS)) PlainTimes.relativeSeconds(tokens) else when (tokens.firstOrNull()?.lowercase()) {
        null, "at", "on" -> null
        "in" -> span(tokens, 1)?.seconds
        else -> span(tokens, 0, twoWords = false)?.seconds
    }

    /** A unit's words and its length in seconds, for [span]. */
    private val UNIT_WORDS: Map<String, Long> = buildMap {
        for (w in listOf("s", "sec", "secs", "second", "seconds")) put(w, 1L)
        for (w in listOf("m", "min", "mins", "minute", "minutes")) put(w, 60L)
        for (w in listOf("h", "hr", "hrs", "hour", "hours")) put(w, 3_600L)
        for (w in listOf("d", "day", "days")) put(w, 86_400L)
        for (w in listOf("w", "wk", "wks", "week", "weeks")) put(w, 604_800L)
    }

    /** A duration at some place in the words: its length, and how many words it took. */
    data class Span(val seconds: Long, val used: Int)

    /** One part of a duration: its length, the unit it ends in, and how many words it took. */
    private class Part(val seconds: Long, val unit: Long, val used: Int)

    private val NUMBER = Regex("^\\d{1,12}(?:\\.\\d{1,3})?$")
    private val NUMBER_UNIT = Regex("^(\\d{1,12}(?:\\.\\d{1,3})?)([a-z]+)$")

    /**
     * The duration that starts at word [i]: `1h30m`, `1h 30m`, `90secs`, `1.5h`, and with [twoWords] also a
     * number and its unit apart (`20 min`, `1 hour 30 minutes`, `1 hour and 5 min`), `an hour` and `half an hour`.
     * Each part is of a smaller unit than the one before it, so in `10m 2h meeting` the duration is `10m`.
     * [twoWords] is for places where a number can't be text: `remind 2 days off` is about two days off,
     * `remind in 2 days …` is in two days. Null when none starts there.
     */
    fun span(tokens: List<String>, i: Int, twoWords: Boolean = true): Span? {
        var at = i
        var total = 0L
        var unit = Long.MAX_VALUE
        while (true) {
            val from = if (total > 0 && twoWords && tokens.getOrNull(at)?.lowercase() == "and") at + 1 else at
            val part = part(tokens, from, twoWords)?.takeIf { it.unit < unit } ?: break
            total += part.seconds
            unit = part.unit
            at = from + part.used
        }
        return if (total in 1..MAX_DURATION_S) Span(total, at - i) else null
    }

    private fun part(tokens: List<String>, i: Int, twoWords: Boolean): Part? {
        val word = CommandParsing.plainDigits(tokens.getOrNull(i)?.lowercase() ?: return null)
        parseDuration(word)?.let { seconds ->
            val unit = when (word.last()) {
                's' -> 1L
                'h' -> 3_600L
                'd' -> 86_400L
                else -> 60L
            }
            return Part(seconds, unit, 1)
        }
        NUMBER_UNIT.matchEntire(word)?.let { m ->
            val unit = UNIT_WORDS[m.groupValues[2]] ?: return null
            return times(m.groupValues[1], unit)?.let { Part(it, unit, 1) }
        }
        if (!twoWords) return null
        fun unitAt(j: Int) = tokens.getOrNull(j)?.lowercase()?.let(UNIT_WORDS::get)
        return when (word) {
            "a", "an", "one" -> unitAt(i + 1)?.let { Part(it, it, 2) }
            "half" -> {
                val j = if (tokens.getOrNull(i + 1)?.lowercase() in setOf("a", "an")) i + 2 else i + 1
                unitAt(j)?.takeIf { it > 1 }?.let { Part(it / 2, it / 2, j + 1 - i) }
            }

            else -> {
                if (!NUMBER.matches(word)) return null
                val unit = unitAt(i + 1) ?: return null
                times(word, unit)?.let { Part(it, unit, 2) }
            }
        }
    }

    /** [number] (`20`, `1.5`) units of [unit] seconds, or null when that is nothing or too long. */
    private fun times(number: String, unit: Long): Long? =
        (number.toDouble() * unit).takeIf { it <= MAX_DURATION_S }?.roundToLong()?.takeIf { it >= 1 }

    /** `2 months`, `a year` at word [i], after `in`: how many months, and the words it took. The calendar counts them, so they have no length in seconds. */
    private fun months(tokens: List<String>, i: Int): Pair<Long, Int>? {
        val word = tokens.getOrNull(i)?.lowercase() ?: return null
        val n = if (word in setOf("a", "an", "one")) 1L else word.takeIf { w -> w.length <= 4 && w.all(Char::isDigit) }?.toLongOrNull()
        val each = when (tokens.getOrNull(i + 1)?.lowercase()) {
            "month", "months" -> 1L
            "year", "years" -> 12L
            else -> return null
        }
        return n?.times(each)?.takeIf { it in 1..1_200 }?.let { it to 2 }
    }

    /** Parses a weekday: "fri", "friday" (at least three letters), "fridays". */
    private fun weekday(token: String): DayOfWeek? {
        val t = token.lowercase().trimEnd(',')
        if (t.length < 3) return null
        return DayOfWeek.entries.firstOrNull { it.name.lowercase().startsWith(t) || t == it.name.lowercase() + "s" }
    }

    /** Parses a month: "dec", "december" (at least three letters). */
    private fun month(token: String): Month? {
        val t = token.lowercase().trimEnd('.', ',')
        if (t.length < 3) return null
        return Month.entries.firstOrNull { it.name.lowercase().startsWith(t) }
    }

    /** Parses a day of the month: "3", "3rd", "21st". */
    private fun dayOfMonth(token: String): Int? =
        token.lowercase().trimEnd(',').removeSuffix("st").removeSuffix("nd").removeSuffix("rd")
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

    /**
     * Parses `dec 3`, `3 dec`, `december 3rd`, `the 3rd of december`, any of these with a year after it
     * (`dec 3 2027`), `2027-12-03`, or `3/12` in the phone's order ([numericDate]).
     */
    private fun parseDate(tokens: List<String>, i: Int, today: LocalDate): Day? {
        val from = if (tokens.getOrNull(i)?.lowercase() == "the") i + 1 else i
        val a = tokens.getOrNull(from) ?: return null
        if (ISO_DATE.matches(a)) return runCatching { Day(LocalDate.parse(a), from + 1 - i, true) }.getOrNull()
        numericDate(a, today)?.let { return it.copy(used = from + 1 - i) }
        // `3rd of december`.
        val second = if (tokens.getOrNull(from + 1)?.lowercase() == "of" && dayOfMonth(a) != null) from + 2 else from + 1
        val b = tokens.getOrNull(second) ?: return null
        val (m, d) = month(a)?.let { m -> dayOfMonth(b)?.let { m to it } }
            ?: dayOfMonth(a)?.let { d -> month(b)?.let { it to d } }
            ?: return null
        val year = tokens.getOrNull(second + 1)?.takeIf { YEAR.matches(it) }?.toInt()
        // Without a year, use this year, or the next year that has the date (29 February).
        val date =
            if (year != null) runCatching { LocalDate.of(year, m, d) }.getOrNull() else nextWith(
                today.year,
                m,
                d
            )
        return Day(date ?: return null, second + (if (year != null) 2 else 1) - i, year != null)
    }

    private val NUMERIC_DATE = Regex("^(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?$")

    /**
     * Parses `14/3`, `3/14` or `14/3/2027`. A number past 12 is the day; otherwise the phone's language says
     * which comes first. `24/7` is no date.
     */
    private fun numericDate(token: String, today: LocalDate): Day? {
        if (token == "24/7") return null
        val (x, y, yearText) = NUMERIC_DATE.matchEntire(token)?.destructured ?: return null
        val a = x.toInt()
        val b = y.toInt()
        val dayFirst = a > 12 || (b <= 12 && !monthFirst(Locale.getDefault()))
        val day = if (dayFirst) a else b
        val month = (if (dayFirst) b else a).takeIf { it in 1..12 }?.let(Month::of) ?: return null
        if (yearText.isEmpty()) return nextWith(today.year, month, day)?.let { Day(it, 1, false) }
        val year = yearText.toInt() + if (yearText.length == 2) 2000 else 0
        return runCatching { Day(LocalDate.of(year, month, day), 1, true) }.getOrNull()
    }

    /** Whether [locale] writes the month before the day in a short date (`3/14/27`). */
    private fun monthFirst(locale: Locale): Boolean =
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
            .let { it.indexOfFirst { c -> c == 'M' || c == 'L' } < it.indexOf('d') }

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

    /** Default time for a day given without a time ("tomorrow", "fri"). */
    val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)

    /** When a part of the day is, given without a clock time: `tomorrow morning`, `fri evening`. */
    private val PERIODS: Map<String, LocalTime> = mapOf(
        "morning" to DEFAULT_TIME,
        "afternoon" to LocalTime.of(15, 0),
        "evening" to LocalTime.of(18, 0),
        "night" to LocalTime.of(20, 0),
    )

    /** Whether [word] is a part of the day (`morning`), for the end of a line ([ReminderPhrase]). */
    internal fun isPeriod(word: String): Boolean = word.lowercase() in PERIODS

    /** When `tonight` is: the first of these still to come. */
    private val TONIGHT = listOf(20, 21, 22, 23).map { LocalTime.of(it, 0) }

    /** A time of day at some place in the words, how many it took, and whether it says which half of the day it means. */
    private class Clock(val time: LocalTime, val used: Int, val exact: Boolean)

    /** The time of day at word [i]: `18:30`, `6pm`, `6 pm`, `noon`, `midnight`; a bare hour (`9`) only when [bareHour] is true. */
    private fun clockAt(tokens: List<String>, i: Int, bareHour: Boolean): Clock? {
        val word = tokens.getOrNull(i)?.lowercase()?.trimEnd(',') ?: return null
        when (word) {
            "noon", "midday" -> return Clock(LocalTime.NOON, 1, true)
            "midnight" -> return Clock(LocalTime.MIDNIGHT, 1, true)
        }
        val half = tokens.getOrNull(i + 1)?.lowercase()?.replace(".", "")?.trimEnd(',')
        if ((half == "am" || half == "pm") && word.lastOrNull()?.isDigit() == true) {
            parseClock(word + half)?.let { return Clock(it, 2, true) }
        }
        return parseClock(word, bareHour)?.let { Clock(it, 1, !word.last().isDigit() || it.hour > 12) }
    }

    /**
     * The time of day at word [i], after a day: a clock time ([clockAt]), with `at` before it if you like, a
     * part of the day (`morning`), or both (`evening at 7`). A bare hour counts after `at`, or when [bareHour]
     * is true. An hour that doesn't say which half of the day it is belongs to the part of the day before it, and
     * to the evening when [night] is true (`tonight 9`). A night's 12, midnight and 1 to 4 are the hours after midnight
     * ([After.nextDay]). Gives the time and the word after it, or null and [i].
     */
    internal fun timeAfter(tokens: List<String>, i: Int, bareHour: Boolean, night: Boolean = false): After {
        fun clock(from: Int, bare: Boolean, late: Boolean, night: Boolean): After? {
            val at = tokens.getOrNull(from)?.lowercase() == "at"
            val j = if (at) from + 1 else from
            val c = clockAt(tokens, j, bareHour = at || bare) ?: return null
            val time = if (night && !c.exact && c.time.hour == 12) c.time.minusHours(12) else c.time
            return when {
                night && time.hour <= NIGHT_END -> After(time, j + c.used, nextDay = true)
                late && !c.exact && time.hour in 1..11 -> After(time.plusHours(12), j + c.used)
                else -> After(time, j + c.used)
            }
        }
        clock(i, bareHour, night, night)?.let { return it }
        val word = tokens.getOrNull(i)?.lowercase()?.trimEnd(',')
        val period = PERIODS[word] ?: return After(null, i)
        return clock(i + 1, bare = false, late = word != "morning", night = word == "night") ?: After(period, i + 1)
    }

    /**
     * What [timeAfter] read: a [time], or null, and the word after it ([end]). [nextDay]: it is one of a night's hours
     * after midnight, which are on the day after the one the night is named by.
     */
    internal data class After(val time: LocalTime?, val end: Int, val nextDay: Boolean = false)

    /** The last hour that is the night's rather than the evening's: `tonight 4` is 4:00, `tonight 5` 17:00. */
    private const val NIGHT_END = 4

    /** A [Repeat] rule of nights, as the days on which their hours after midnight are. Null for one by the date (`month:1`). */
    internal fun nextDays(rule: String): String? {
        val days = when {
            rule == "day" -> return rule
            rule == "weekdays" -> DayOfWeek.entries.take(5)
            rule == "weekend" -> DayOfWeek.entries.drop(5)
            ':' in rule -> return null
            else -> rule.split(',').map { weekday(it) ?: return null }
        }
        return days.map { it.plus(1) }.sorted().joinToString(",") { it.name.lowercase().take(3) }
    }

    /**
     * A day given by a name, how many words it took, and whether it was `tonight`. [later] is the next day of that
     * name after one whose time has passed: a week on for `fri`, a month on for `the 1st`, none for `today`.
     */
    private class Named(val day: LocalDate, val used: Int, val night: Boolean = false, val later: (LocalDate) -> LocalDate? = { null })

    private val ORDINAL = Regex("^\\d{1,2}(st|nd|rd|th)$")

    /**
     * The day that word [i] names: `today`, `tonight`, `tomorrow`, `day after tomorrow`, `fri`, `this fri`,
     * `this weekend`, `next fri` (the one in next week), `next week` (its Monday), `next month` (the 1st),
     * `the 14th`. `14th` alone counts only when [bareOrdinal] is true: `remind 1st aid kit` names no day.
     */
    private fun namedDay(tokens: List<String>, i: Int, today: LocalDate, bareOrdinal: Boolean): Named? {
        fun word(j: Int) = tokens.getOrNull(j)?.lowercase()?.trimEnd(',')
        val head = word(i) ?: return null
        fun coming(dow: DayOfWeek, used: Int) =
            Named(today.with(TemporalAdjusters.nextOrSame(dow)), used) { it.plusWeeks(1) }
        when (head) {
            "today" -> return Named(today, 1)
            "tonight" -> return Named(today, 1, night = true)
            "tomorrow", "tmrw", "tmr" -> return Named(today.plusDays(1), 1)
            "the", "day" -> {
                val j = if (head == "the") i + 1 else i
                if (word(j) == "day" && word(j + 1) == "after" && word(j + 2) == "tomorrow") {
                    return Named(today.plusDays(2), j + 3 - i)
                }
            }

            // `this evening`: today, and the time is read after it.
            "this" -> {
                val next = word(i + 1) ?: return null
                if (next in PERIODS) return Named(today, 1, night = next == "night")
                if (next == "weekend") return coming(DayOfWeek.SATURDAY, 2)
                return weekday(next)?.let { coming(it, 2) }
            }

            "next" -> {
                val monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                return when (val next = word(i + 1) ?: return null) {
                    "week" -> Named(monday, 2)
                    "month" -> Named(today.with(TemporalAdjusters.firstDayOfNextMonth()), 2)
                    "year" -> Named(today.with(TemporalAdjusters.firstDayOfNextYear()), 2)
                    else -> weekday(next)?.let { Named(monday.with(TemporalAdjusters.nextOrSame(it)), 2) }
                }
            }
        }
        val j = if (head == "the") i + 1 else i
        if ((head == "the" || bareOrdinal) && word(j)?.let(ORDINAL::matches) == true) {
            val n = dayOfMonth(tokens[j]) ?: return null
            fun from(day: LocalDate): LocalDate? = (0L..12L).firstNotNullOfOrNull { months ->
                val month = java.time.YearMonth.from(day).plusMonths(months)
                if (month.isValidDay(n)) month.atDay(n).takeUnless { it.isBefore(day) } else null
            }
            return from(today)?.let { Named(it, j + 1 - i) { passed -> from(passed.plusDays(1)) } }
        }
        return weekday(head)?.let { coming(it, 1) }
    }

    /** `in the morning`: the time of the part of the day it names, or null. */
    private fun inThePeriod(tokens: List<String>): LocalTime? =
        if (tokens.size >= 3 && tokens[0].lowercase() == "in" && tokens[1].lowercase() == "the") PERIODS[tokens[2].lowercase()] else null

    /**
     * Parses the start of [tokens]: `10m`, `in 2h`, `in 20 min`, `in half an hour`, `in 2 weeks`, `1h30m`, `18:30`,
     * `at 6pm`, `6 pm`, `noon`, `tomorrow 9:00`, `today 17:00`, `tonight`, `tomorrow morning`, `in the evening`,
     * `fri 8am`, `next fri`, `the 1st`, `dec 3`, `on 3 dec 2027 at 10:00`, `2027-12-03`.
     * If the time has already passed:
     * - a clock time means tomorrow
     * - a weekday means next week, and a day of the month (`the 1st`) next month
     * - a date without a year means next year
     *
     * Returns null when the tokens don't start with a time.
     */
    fun parseWhen(tokens: List<String>, now: LocalDateTime): Parsed? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return PlainTimes.parseWhen(tokens, now)
        val first = tokens.getOrNull(0)?.lowercase() ?: return null
        val today = now.toLocalDate()
        fun coming(time: LocalTime) = today.atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
        if (first == "in") {
            span(tokens, 1)?.let { return Parsed(now.plusSeconds(it.seconds).withNano(0), 1 + it.used) }
            months(tokens, 1)?.let { (n, used) -> return Parsed(now.plusMonths(n).withNano(0), 1 + used) }
            return inThePeriod(tokens)?.let { Parsed(coming(it), 3) }
        }
        val i = if (first == "at" || first == "on") 1 else 0
        if (i == 0) span(tokens, 0, twoWords = false)?.let {
            return Parsed(now.plusSeconds(it.seconds).withNano(0), it.used)
        }

        parseDate(tokens, i, today)?.let { day ->
            // Accept a bare hour only after `at`: `dec 3 2 tickets` is about two tickets.
            val (time, end, nextDay) = timeAfter(tokens, i + day.used, bareHour = false)
            val after = if (nextDay) 1L else 0L
            var whenAt = day.date.plusDays(after).atTime(time ?: DEFAULT_TIME)
            // If the date has passed this year, use the next year that has the day (29 February
            // returns after four years).
            if (!day.yearGiven && !whenAt.isAfter(now)) {
                whenAt = nextWith(
                    day.date.year + 1,
                    day.date.month,
                    day.date.dayOfMonth
                )?.plusDays(after)?.atTime(whenAt.toLocalTime()) ?: return null
            }
            if (!whenAt.isAfter(now)) return null
            return Parsed(whenAt, end)
        }

        namedDay(tokens, i, today, bareOrdinal = first == "on")?.let { named ->
            val (time, end, nextDay) = timeAfter(tokens, i + named.used, bareHour = true, night = named.night)
            // `tonight 1`: the next 1:00 there is, also when it is past midnight already.
            if (nextDay && named.night && time != null) return Parsed(coming(time), end)
            val after = if (nextDay) 1L else 0L
            val clock = time ?: if (named.night) TONIGHT.firstOrNull { today.atTime(it).isAfter(now) } ?: return null else DEFAULT_TIME
            var at = named.day.plusDays(after).atTime(clock)
            // Today's weekday name means today, if its time is still ahead.
            if (!at.isAfter(now)) at = named.later(named.day)?.plusDays(after)?.atTime(clock) ?: return null
            // "today 9:00" typed at 10:00 is in the past. Refuse it instead of firing at once.
            if (!at.isAfter(now)) return null
            return Parsed(at, end)
        }

        val clock = clockAt(tokens, i, bareHour = first == "at") ?: return null
        return Parsed(coming(clock.time), i + clock.used)
    }

    /** A todo's due day, its time of day when one was given, and how many leading tokens described them. */
    data class Due(val day: LocalDate, val time: LocalTime?, val consumed: Int)

    /**
     * Parses a todo's due day at the start of [tokens] (`todo add … due <when>`, `todo due <n> <when>`):
     * `today`, `tomorrow`, `fri`, `next fri`, `next week`, `the 1st`, `dec 19`, `19 dec 2027`, `2027-12-19`, each with
     * a time after it if you like (`fri 18:30`, `tomorrow at 9`, `19 dec 6pm`, `tomorrow evening`); `on` may come first.
     * A time alone (`18:30`, `at 9`) is today's, or tomorrow's once it has passed; a span (`3d`, `2 weeks`, `in 2h`)
     * counts from now, and has a time unless it is whole days.
     * Unlike [parseWhen], a day alone has no time, and a day is never refused for being past:
     * - a weekday is the next one, today's included;
     * - a date without a year is this year's, or next year's once it has passed;
     * - a date with a year may be past: the todo is overdue.
     * Returns null when the tokens don't start with a day or a time.
     */
    fun parseDue(tokens: List<String>, now: LocalDateTime): Due? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return PlainTimes.parseDue(tokens, now)
        val first = tokens.getOrNull(0)?.lowercase() ?: return null
        val today = now.toLocalDate()
        fun coming(time: LocalTime) = if (now.toLocalTime().isBefore(time)) today else today.plusDays(1)
        val i = if (first == "in" || first == "at" || first == "on") 1 else 0

        if (first != "at" && first != "on") {
            span(tokens, i)?.let { span ->
                val at = now.plusSeconds(span.seconds)
                return Due(
                    at.toLocalDate(),
                    if (span.seconds % 86_400 == 0L) null else at.toLocalTime().withSecond(0).withNano(0),
                    i + span.used,
                )
            }
            months(tokens, i)?.let { (n, used) -> return Due(today.plusMonths(n), null, i + used) }
        }
        if (first == "in") return inThePeriod(tokens)?.let { Due(coming(it), it, 3) }

        // A bare hour only after `at`, or after a day's name.
        parseDate(tokens, i, today)?.let { day ->
            var date = day.date
            if (!day.yearGiven && date.isBefore(today)) date = nextWith(date.year + 1, date.month, date.dayOfMonth) ?: return null
            val (time, end, nextDay) = timeAfter(tokens, i + day.used, bareHour = false)
            return Due(if (nextDay) date.plusDays(1) else date, time, end)
        }

        namedDay(tokens, i, today, bareOrdinal = true)?.let { named ->
            val (time, end, nextDay) = timeAfter(tokens, i + named.used, bareHour = true, night = named.night)
            if (nextDay && time != null) return Due(if (named.night) coming(time) else named.day.plusDays(1), time, end)
            return Due(named.day, time ?: TONIGHT.first().takeIf { named.night }, end)
        }

        val clock = clockAt(tokens, i, bareHour = first == "at") ?: return null
        return Due(coming(clock.time), clock.time, i + clock.used)
    }

    /** A repeating reminder: its [Repeat] rule, its first time, and how many leading tokens described it. */
    data class Repeating(val rule: String, val at: LocalDateTime, val consumed: Int)

    /**
     * Parses `every day 8:00`, `every weekday`, `every weekend`, `every mon,thu 19:00`,
     * `every mon and thu`, `every month 1st`, `every month on the 1st`, `every year mar 14`, `every morning`. Each can have
     * a time, with or without `at`, or a part of the day (`every mon evening`). The default time is 9:00.
     * Returns null when [tokens] don't start with `every` and one of these.
     */
    fun parseRepeat(tokens: List<String>, now: LocalDateTime): Repeating? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return PlainTimes.parseRepeat(tokens, now)
        val (rule, j) = repeatRule(tokens, now.toLocalDate()) ?: return null
        val (time, end, nextDay) = timeAfter(tokens, j, bareHour = false)
        if (time == null && tokens.getOrNull(j)?.lowercase() == "at") return null
        val days = if (nextDay) nextDays(rule) ?: return null else rule
        return Repeating(days, Repeat.next(days, time ?: DEFAULT_TIME, now), end)
    }

    /** The [Repeat] rule that [tokens] start with (`every weekday`), without its time, and the word after it. Null when they don't. */
    internal fun repeatRule(tokens: List<String>, today: LocalDate): Pair<String, Int>? {
        if (tokens.getOrNull(0)?.lowercase() != "every") return null
        val head = tokens.getOrNull(1)?.lowercase() ?: return null
        var j = 2
        val rule = when (head) {
            "day", "days", "daily" -> "day"
            "weekday", "weekdays" -> "weekdays"
            "weekend", "weekends" -> "weekend"
            // `every morning`: every day, and the time is read from the same word.
            in PERIODS -> {
                j = 1
                "day"
            }

            "month" -> {
                var k = 2
                if (tokens.getOrNull(k)?.lowercase() == "on") k++
                if (tokens.getOrNull(k)?.lowercase() == "the") k++
                val n = tokens.getOrNull(k)?.let(::dayOfMonth)
                if (n != null) j = k + 1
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
                String.format(Locale.ROOT, "year:%02d-%02d", d.monthValue, d.dayOfMonth)
            }

            else -> {
                fun days(word: String?) = word?.split(',')?.filter { it.isNotEmpty() }?.map { weekday(it) }
                    ?.takeIf { it.isNotEmpty() && null !in it }?.filterNotNull()
                val all = ArrayList(days(head) ?: return null)
                // `mon, thu`, `mon and thu`.
                while (true) {
                    val and = tokens.getOrNull(j)?.lowercase() in setOf("and", "&")
                    if (!and && !tokens[j - 1].endsWith(',')) break
                    val at = if (and) j + 1 else j
                    all += days(tokens.getOrNull(at)) ?: break
                    j = at + 1
                }
                all.distinct().sorted().joinToString(",") { it.name.lowercase().take(3) }
            }
        }
        return rule to j
    }

    private val SMALL_HOURS_END: LocalTime = LocalTime.of(6, 0)

    /**
     * True for a time before 6:00. If the user typed the time, it is worth asking: `remind tomorrow 2 tickets`
     * more likely means two tickets than 2 AM.
     */
    fun inTheSmallHours(at: LocalDateTime): Boolean = at.toLocalTime().isBefore(SMALL_HOURS_END)

    data class Reading(val at: LocalDateTime, val text: String)

    /**
     * The other way to read [tokens], whose first [consumed] tokens gave the time. A bare hour after a
     * day word becomes the first word of the text, and the time becomes the default time. Returns null
     * for any other kind of time.
     */
    fun otherReading(tokens: List<String>, consumed: Int, now: LocalDateTime): Reading? {
        val hour = tokens.getOrNull(consumed - 1) ?: return null
        if (!hour.all(Char::isDigit) || tokens.getOrNull(consumed - 2)
                ?.lowercase() == "at"
        ) return null
        val at =
            parseWhen(tokens.take(consumed - 1) + DEFAULT_TIME.toString(), now)?.at ?: return null
        return Reading(at, tokens.drop(consumed - 1).joinToString(" "))
    }

    /** Words for [at] and [text] that mean the same whenever they run. A "tomorrow" would change at midnight. */
    fun exactWords(at: LocalDateTime, text: String): String =
        "${at.toLocalDate()} ${at.toLocalTime()} $text"

    /** Formats seconds: 7800 -> "2h 10m", 45 -> "45s", 90000 -> "1d 1h". */
    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val d = s / 86_400
        val h = s % 86_400 / 3_600
        val m = s % 3_600 / 60
        val sec = s % 60
        return when {
            d > 0 -> "${d}d" + if (h > 0) " ${h}h" else ""
            h > 0 -> "${h}h" + if (m > 0) " ${m}m" else ""
            m > 0 -> "${m}m" + if (sec > 0 && m < 10) " ${sec}s" else ""
            else -> "${sec}s"
        }
    }
}
