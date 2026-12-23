// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.abs

/**
 * Questions about a day, for `date <day>` and lines such as `days until 14 march`: which weekday it is, and how far
 * away it is. A day is written as `remind` and `todo` take it ([TimeSpec.parseDue]). Pure.
 */
object DayPhrase {
    /**
     * An answer: the [value], in a few words (`Sun 14 Mar 2027`, `81 days`), and what it is of ([label]). [day] is the
     * day asked about, or null for a span between two days.
     */
    data class Answer(val value: String, val label: String, val day: LocalDate?)

    private val UNTIL = setOf("until", "till", "til", "to", "before")
    private val SINCE = setOf("since", "from")

    /** Days with a name and the same date each year. */
    private val NAMED: Map<String, MonthDay> = mapOf(
        "christmas" to MonthDay.of(12, 25),
        "christmas day" to MonthDay.of(12, 25),
        "xmas" to MonthDay.of(12, 25),
        "christmas eve" to MonthDay.of(12, 24),
        "new year" to MonthDay.of(1, 1),
        "new years" to MonthDay.of(1, 1),
        "new years day" to MonthDay.of(1, 1),
        "new years eve" to MonthDay.of(12, 31),
        "halloween" to MonthDay.of(10, 31),
        "valentines" to MonthDay.of(2, 14),
        "valentines day" to MonthDay.of(2, 14),
    )

    /**
     * What the words after `date` ask, seen from [today]:
     * - a day (`14 march`, `next fri`, `in 3 weeks`, `90 days ago`, `christmas`): its weekday and date, and how far away it is;
     * - `until 14 march` and `since 3 dec`: the number of days;
     * - `3 dec to 14 march`: the days from one to the other.
     * Null when they name no day.
     */
    fun date(words: List<String>, today: LocalDate, locale: Locale = Locale.getDefault()): Answer? {
        val w = clean(words)
        if (w.isEmpty()) return null
        if (w.size > 1 && w[0] in UNTIL) day(w.drop(1), today)?.let { return count(it, today, locale) }
        if (w.size > 1 && w[0] in SINCE) day(w.drop(1), today, past = true)?.let { return count(it, today, locale) }
        day(w, today)?.let { return about(it, today, locale) }
        val from = if (w[0] == "from" || w[0] == "between") 1 else 0
        for (i in from + 1 until w.size - 1) {
            if (w[i] !in SPAN_WORDS) continue
            val a = day(w.subList(from, i), today) ?: continue
            // `3 dec to 14 march`: the second day is the first one of its name after the first.
            val b = day(w.drop(i + 1), if (a.isAfter(today)) a else today) ?: continue
            return Answer(days(abs(ChronoUnit.DAYS.between(a, b))), "${full(a, locale)} to ${full(b, locale)}", null)
        }
        return null
    }

    private val SPAN_WORDS = setOf("to", "until", "till", "and", "-", "–")

    /** `days until 14 march`, `how many weeks since 3 dec`, `how long until christmas`. */
    private val COUNT = Regex(
        "^(?:how many )?(days?|weeks?) (?:is it |are there |left )?(until|till|til|to|before|since|from) (.+)$|^how long (?:is it )?(until|till|til|to|before|since) (.+)$"
    )

    /** `what day is 14 march`, `what date is next fri`, `when is christmas`. */
    private val WHICH = Regex("^(?:what|which) (?:day|date|weekday)(?: of the week)? (?:is|was|will be)(?: it)?(?: on)? (.+)$|^when(?: is|'s| was) (.+)$")

    /** Answers [line], a whole line that asks about a day in words, or null when it is no such question. */
    fun question(line: String, today: LocalDate, locale: Locale = Locale.getDefault()): Answer? {
        val text = clean(line.trim().split(Regex("\\s+"))).joinToString(" ")
        COUNT.matchEntire(text)?.let { m ->
            val how = m.groupValues[2] + m.groupValues[4]
            val day = day((m.groupValues[3] + m.groupValues[5]).split(' '), today, past = how in SINCE) ?: return null
            return count(day, today, locale, weeks = m.groupValues[1].startsWith("week"))
        }
        val m = WHICH.matchEntire(text) ?: return null
        return day((m.groupValues[1] + m.groupValues[2]).split(' '), today)?.let { about(it, today, locale) }
    }

    /** The words in lower case, without a question mark at the end. */
    private fun clean(words: List<String>): List<String> =
        words.map { it.lowercase(Locale.ROOT) }.toMutableList().apply {
            if (isNotEmpty()) this[lastIndex] = last().trimEnd('?')
        }.filter { it.isNotEmpty() }

    private val UNITS = mapOf(
        "day" to ChronoUnit.DAYS,
        "week" to ChronoUnit.WEEKS,
        "month" to ChronoUnit.MONTHS,
        "year" to ChronoUnit.YEARS,
    )

    /**
     * The day that all of [w] name, seen from [today]; with [past], the last one of that name (`since 14 march`), else
     * the next. Null when they name none.
     */
    private fun day(w: List<String>, today: LocalDate, past: Boolean = false): LocalDate? {
        if (w == listOf("yesterday")) return today.minusDays(1)
        if (w == listOf("now")) return today
        val name = w.joinToString(" ") { it.replace("'", "").replace("’", "") }
        NAMED[name]?.let { md ->
            val thisYear = md.atYear(today.year)
            return if (past) (if (thisYear.isAfter(today)) thisYear.minusYears(1) else thisYear)
            else if (thisYear.isBefore(today)) thisYear.plusYears(1) else thisYear
        }
        // `90 days ago`, `2 weeks from now`.
        val later = w.takeLast(2).let { it == listOf("from", "now") || it == listOf("from", "today") }
        if ((w.size == 3 && w[2] == "ago") || (w.size == 4 && later)) {
            val n = if (w[0] == "a" || w[0] == "one") 1L else w[0].takeIf { it.length <= 6 }?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
            val unit = UNITS[w[1].removeSuffix("s")] ?: return null
            return runCatching { today.plus(if (later) n else -n, unit) }.getOrNull()?.takeIf { it.year in 1..9999 }
        }
        if (w.size == 2 && w[0] == "last") {
            return w.drop(1).let { read(it, today.minusDays(7)) }?.takeIf { it.isBefore(today) }
        }
        val day = read(w, today) ?: return null
        if (!past || !day.isAfter(today) || w[0] in setOf("in", "next", "tomorrow")) return day
        // The last one: read from a week, a month and a year ago, the first that has passed.
        return listOf(today.minusDays(7), today.minusMonths(1), today.minusYears(1))
            .firstNotNullOfOrNull { read(w, it)?.takeUnless { d -> d.isAfter(today) } } ?: day
    }

    private fun read(w: List<String>, today: LocalDate): LocalDate? =
        TimeSpec.parseDue(w, today.atTime(LocalTime.MIDNIGHT))?.takeIf { it.consumed == w.size && it.time == null }?.day

    /** What day [day] is: `Sun 14 Mar 2027`, and `in 81 days, week 10` under it. */
    private fun about(day: LocalDate, today: LocalDate, locale: Locale): Answer {
        val n = ChronoUnit.DAYS.between(today, day)
        val away = when {
            n == 0L -> "Today"
            n == 1L -> "Tomorrow"
            n == -1L -> "Yesterday"
            n > 0 -> "In ${days(n)}"
            else -> "${days(-n)} ago"
        }
        val value = TimeFormats.dayFormat(day.year, today.year, locale).format(day)
        return Answer(value, "$away${weeks(abs(n), " (", ")")}, week ${day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", day)
    }

    /** How many days there are until [day], or since: `81 days`, `until Sunday 14 March 2027`. With [weeks], in weeks. */
    private fun count(day: LocalDate, today: LocalDate, locale: Locale, weeks: Boolean = false): Answer {
        val n = ChronoUnit.DAYS.between(today, day)
        val inWeeks = weeks(abs(n), "", "")
        val value = if (weeks && inWeeks.isNotEmpty()) inWeeks else days(abs(n))
        return Answer(value, "${if (n < 0) "Since" else "Until"} ${full(day, locale)}", day)
    }

    private fun full(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale).format(day)

    private fun days(n: Long): String = if (n == 1L) "1 day" else String.format(Locale.ROOT, "%,d days", n)

    /** [n] days in weeks, between [before] and [after]: `11 weeks 4 days`. Empty under two weeks, where the days say enough. */
    private fun weeks(n: Long, before: String, after: String): String {
        if (n < 14) return ""
        val rest = if (n % 7 == 0L) "" else " " + days(n % 7)
        return before + String.format(Locale.ROOT, "%,d weeks", n / 7) + rest + after
    }
}
