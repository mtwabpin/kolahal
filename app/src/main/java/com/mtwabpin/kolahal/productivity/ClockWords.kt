// LAST_UPDATED: [2026-12-24 Thu 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import com.mtwabpin.kolahal.data.Lab

/**
 * The words after `timer` and `alarm`, read as people write them: the time first or last, its number and unit
 * apart or together (`timer 10 min tea`, `timer tea 10m`, `alarm weekdays 6:30 gym`). Pure.
 * Without Lab's Answers the time is the first word, and the others are the label.
 */
object ClockWords {
    /** A timer's length in seconds, and its label, empty when it has none. */
    data class Timer(val seconds: Long, val label: String)

    /**
     * Reads the words after `timer`: a duration ([TimeSpec.span]) or a number of minutes, then the label, or
     * the label first (`tea 5m`). `for` or `in` may come before the duration. Null when there is no duration.
     */
    fun timer(w: List<String>): Timer? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return w.firstOrNull()?.let { TimeSpec.parseDuration(it, bareMinutes = true) }?.let { Timer(it, w.drop(1).joinToString(" ")) }
        fun lengthAt(i: Int): TimeSpec.Span? {
            val at = if (w.getOrNull(i)?.lowercase() in setOf("for", "in")) i + 1 else i
            val span = TimeSpec.span(w, at)
                ?: w.getOrNull(at)?.let { TimeSpec.parseDuration(it, bareMinutes = true) }?.let { TimeSpec.Span(it, 1) }
                ?: return null
            return span.copy(used = at + span.used - i)
        }
        lengthAt(0)?.let { return Timer(it.seconds, w.drop(it.used).joinToString(" ")) }
        for (i in 1 until w.size) {
            lengthAt(i)?.takeIf { it.used == w.size - i }?.let { return Timer(it.seconds, w.take(i).joinToString(" ")) }
        }
        return null
    }

    /** What the words after `alarm` ask for. */
    sealed interface Alarm {
        /** An alarm the clock app can set: at [time], the next time it comes, or on the days of [rule] ([Repeat]). */
        data class At(val time: LocalTime, val rule: String?, val label: String) : Alarm

        /** A single day the clock app can't be given: it knows a time, and days that repeat. */
        data class OtherDay(val at: LocalDateTime, val label: String) : Alarm

        /** A time today that has passed. */
        data class Passed(val time: LocalTime) : Alarm
    }

    /** A clock time without its colon: `730`, `0630`, `1845`. */
    private val JOINED = Regex("^([01]?\\d|2[0-3])([0-5]\\d)$")

    /** Words that start days that repeat without an `every` before them. */
    private val REPEATS = setOf("daily", "everyday", "weekday", "weekdays", "weekend", "weekends")

    /**
     * Reads the words after `alarm` at [now]:
     * - `7am`, `7 am`, `7`, `730`, `noon`, `in 8h`;
     * - with days, before or after the time: `weekdays 7:00`, `every mon,wed 7am`, `7am every day`;
     * - with one day: `tomorrow 7am`, `7am fri`. It is an alarm when that is the next time the clock shows it;
     * - the label after them, or before them (`gym 6:30`).
     * Null when there is no time.
     */
    fun alarm(w: List<String>, now: LocalDateTime): Alarm? {
        if (!Lab.has(Lab.Feature.ANSWERS)) {
            return w.firstOrNull()?.let { TimeSpec.parseClock(it, allowBareHour = true) }?.let { Alarm.At(it, null, w.drop(1).joinToString(" ")) }
        }
        read(w, now)?.let { return it }
        // Days that aren't days of the week (`every month 1st`): not a label.
        if (w.firstOrNull()?.lowercase() == "every") return null
        for (i in 1 until w.size) {
            val label = w.take(i).joinToString(" ")
            when (val read = read(w.drop(i), now)) {
                is Alarm.At -> if (read.label.isEmpty()) return read.copy(label = label)
                is Alarm.OtherDay -> if (read.label.isEmpty()) return read.copy(label = label)
                is Alarm.Passed -> return read
                null -> Unit
            }
        }
        return null
    }

    private fun read(w: List<String>, now: LocalDateTime): Alarm? {
        val first = w.firstOrNull()?.lowercase() ?: return null
        fun label(from: Int) = w.drop(from).joinToString(" ")
        if (first == "in") {
            val span = TimeSpec.span(w, 1) ?: return null
            return once(now.plusSeconds(span.seconds).withSecond(0).withNano(0), label(1 + span.used), now)
        }
        days(w, 0, now.toLocalDate())?.let { (rule, end) ->
            val (time, after, nextDay) = clock(w, end)
            val days = if (nextDay) TimeSpec.nextDays(rule) ?: return null else rule
            return time?.let { Alarm.At(it, days, label(after)) }
        }
        val (time, end) = clock(w, 0)
        if (time != null) {
            days(w, end, now.toLocalDate())?.let { (rule, after) -> return Alarm.At(time, rule, label(after)) }
            // `7am fri`: the day after the time.
            val day = TimeSpec.parseDue(w.drop(end), now)?.takeIf { it.time == null } ?: return Alarm.At(time, null, label(end))
            return on(w.subList(end, end + day.consumed) + time.toString(), time, label(end + day.consumed), now)
        }
        val day = TimeSpec.parseDue(w, now) ?: return null
        val at = day.time ?: return null
        return on(w.take(day.consumed), at, label(day.consumed), now)
    }

    /** The alarm for one day: [words] are the day and its time. */
    private fun on(words: List<String>, time: LocalTime, label: String, now: LocalDateTime): Alarm =
        TimeSpec.parseWhen(if (words[0].lowercase() == "on") words else listOf("on") + words, now)?.let { once(it.at, label, now) } ?: Alarm.Passed(time)

    /** An alarm at [at], which the clock app can set when it is within a day: it sets the next time the clock shows that. */
    private fun once(at: LocalDateTime, label: String, now: LocalDateTime): Alarm =
        if (at.isAfter(now.plusDays(1))) Alarm.OtherDay(at, label) else Alarm.At(at.toLocalTime(), null, label)

    private fun clock(w: List<String>, i: Int): TimeSpec.After {
        val at = if (w.getOrNull(i)?.lowercase() == "at") i + 1 else i
        val half = w.getOrNull(at + 1)?.lowercase()?.replace(".", "")
        JOINED.matchEntire(w.getOrNull(at).orEmpty())?.takeIf { it.value.length >= 3 && half != "am" && half != "pm" }?.let { m ->
            return TimeSpec.After(LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()), at + 1)
        }
        return TimeSpec.timeAfter(w, i, bareHour = true)
    }

    /** The days that repeat at word [i], as a [Repeat] rule of days of the week, and the word after them. */
    private fun days(w: List<String>, i: Int, today: LocalDate): Pair<String, Int>? {
        val first = w.getOrNull(i)?.lowercase()?.let { if (it == "on") return days(w, i + 1, today) else it } ?: return null
        val words = when {
            first == "every" -> w.drop(i)
            first == "daily" || first == "everyday" -> return "day" to i + 1
            // `mon,wed` and `mondays` repeat; `mon` alone is the coming Monday.
            first in REPEATS || ',' in first.dropLast(1) || DayOfWeek.entries.any { first.trimEnd(',') == it.name.lowercase() + "s" } ->
                listOf("every") + w.drop(i)

            else -> return null
        }
        val (rule, end) = TimeSpec.repeatRule(words, today) ?: return null
        if (ReminderChoice.daysOf(rule).isEmpty()) return null
        return rule to i + end - (words.size - (w.size - i))
    }
}
