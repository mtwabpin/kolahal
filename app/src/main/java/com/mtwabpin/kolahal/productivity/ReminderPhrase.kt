// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The words after `remind`, read: when the reminder is due, how it repeats, and its text
 * ([TimeSpec]). The `remind` command and the Reminders window (`gui reminders`) read them here, so
 * they read the same words the same way and say the same when they can't. Pure.
 */
object ReminderPhrase {
    /** What the command says for words that don't start with a time. */
    const val USAGE =
        "Usage: remind <when> <text>\nWhen: 10m, in 20 min, 2h, 18:30, tomorrow 9:00, fri 8am, dec 3 10:00 or every mon 19:00"

    /** What it says for `every` and words that aren't a rule. */
    const val USAGE_EVERY =
        "Usage: remind every <when> [time] <text>\nWhen: day, weekday, weekend, mon,thu, month 1st or year dec 3\n'at' may come before the time"

    /** What the Reminders window's When field says for words that aren't a time. */
    const val NOT_A_TIME =
        "Can't read this time\nFor example: in 20 min, 18:30, tomorrow 9:00, fri 8am, dec 3 10:00 or every mon 19:00"

    /** [line] in words, as the prompt splits them. */
    fun words(line: String): List<String> = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * When a reminder is due, read from the start of the words.
     * - [at]: in milliseconds. A duration (`10m`, `in 20 min`) is added to the real clock.
     * - [local]: the same on the wall clock, as read.
     * - [consumed]: how many words it took.
     * - [rule] and [time]: how it repeats ([Repeat]) and the time of day it repeats at (`19:00`),
     *   or both null for once.
     * - [relative]: it was a duration.
     * - [from]: the word it starts at: 0 when it comes first (`in 20 min call mom`), more when it
     *   comes after the text (`call mom in 20 min`).
     */
    data class When(
        val at: Long,
        val local: LocalDateTime,
        val consumed: Int,
        val rule: String?,
        val time: String?,
        val relative: Boolean,
        val from: Int = 0,
    ) {
        /**
         * A time before 6:00 that was typed, not a duration: `remind tomorrow 2 tickets` more likely
         * means two tickets. The command asks first.
         */
        val askFirst: Boolean get() = !relative && TimeSpec.inTheSmallHours(local)
    }

    /** Words read as a reminder ([Good]), or what is wrong with them ([Bad]). */
    sealed interface Read

    /** A reminder: when it is due, and its [text]. */
    data class Good(val due: When, val text: String) : Read

    /** Words that aren't a reminder, and the [message] that says why, as the command logs it. */
    data class Bad(val message: String) : Read

    /**
     * Reads [w], the words after `remind`, at [now] ([nowMs] in milliseconds) in [zone]. The time
     * comes first, or else last, after the text ([find]); the text is the other words.
     */
    fun read(w: List<String>, now: LocalDateTime, nowMs: Long, zone: ZoneId): Read {
        val due = find(w, now, nowMs, zone)
            ?: return Bad(if (w.firstOrNull()?.lowercase() == "every") USAGE_EVERY else USAGE)
        // `tomorrow 9:00 to call mom`: the text is "call mom".
        val text = withoutTo(w.take(due.from) + w.drop(due.from + due.consumed)).joinToString(" ")
        if (text.isBlank()) return Bad(
            "Reminder text missing\nType it after the time: remind ${w.take(due.consumed).joinToString(" ")} <text>"
        )
        return Good(due, text)
    }

    /**
     * The words after `remind` without the `me` or `me to` people say after it: `remind me to call mom at 6pm`
     * is `remind call mom at 6pm`. With Lab's Answers only.
     */
    fun withoutMe(w: List<String>): List<String> =
        if (Lab.has(Lab.Feature.ANSWERS) && w.size > 1 && w[0].lowercase(Locale.ROOT) == "me") withoutTo(w.drop(1)) else w

    /** A reminder's words without the `to` they start with, except in "to do": `to call mom` is `call mom`. */
    private fun withoutTo(w: List<String>): List<String> =
        if (Lab.has(Lab.Feature.ANSWERS) && w.size > 1 && w[0].lowercase(Locale.ROOT) == "to" && w[1].lowercase(Locale.ROOT) != "do") w.drop(1) else w

    /**
     * The time in [w]: at the start (`in 20 min call mom`), or else the last words, when they are a
     * time and nothing else (`call mom in 20 min`, `bins every mon 19:00`); the longest such end
     * wins. Null when neither is a time. The text may be empty: `in 20 min` alone is a time.
     */
    fun find(w: List<String>, now: LocalDateTime, nowMs: Long, zone: ZoneId): When? {
        start(w, now, nowMs, zone)?.let { return it }
        // [endsWithATime] for each end, its clock time looked for once: the suggestions read a line on each key.
        val lastClock = w.indices.lastOrNull { isTimeAt(w, it) } ?: -1
        for (k in 1 until w.size) {
            if (k > lastClock && !startsAnEnd(w, k)) continue
            val tail = w.subList(k, w.size)
            start(tail, now, nowMs, zone)?.takeIf { it.consumed == tail.size }?.let { return it.copy(from = k) }
        }
        return null
    }

    /**
     * Whether the last words [tail] may be a time after the text: they start with in, at, on, every, this, next or
     * the, or are today, tomorrow, tonight or noon, or hold a clock time (8am, 6 pm, 18:30), or a part of the day
     * after another word (fri evening). So "call mom in 20 min", "gym on fri", "gym fri 8am", "rent next week" and
     * "bins every mon 19:00" end in a time, but "dry clothes in the sun" and "pack for sat" stay text: a day's name
     * alone at the end is too often a word.
     * Without Lab's Answers only in, at, on, every, today, tomorrow, tonight and a clock time in one word do that.
     */
    internal fun endsWithATime(tail: List<String>): Boolean {
        if (tail.isEmpty()) return false
        return startsAnEnd(tail, 0) || tail.indices.any { isTimeAt(tail, it) }
    }

    /** Whether the word of [w] at [k] is one that a time at the end starts with. */
    private fun startsAnEnd(w: List<String>, k: Int): Boolean {
        val word = w[k].lowercase(Locale.ROOT)
        if (!Lab.has(Lab.Feature.ANSWERS)) return word in PLAIN_END_STARTS
        return word in END_STARTS || (word == "day" && w.getOrNull(k + 1)?.lowercase(Locale.ROOT) == "after")
    }

    /** Whether a clock time (8am, 18:30), an hour with its half after a space (6 pm) or a word before a part of the day is at [i] of [w]. */
    private fun isTimeAt(w: List<String>, i: Int): Boolean {
        if (isClock(w[i])) return true
        if (!Lab.has(Lab.Feature.ANSWERS)) return false
        val next = w.getOrNull(i + 1) ?: return false
        return TimeSpec.isPeriod(next) || (HOUR.matches(w[i]) && next.lowercase(Locale.ROOT) in HALVES)
    }

    internal fun isClock(word: String) = CLOCK_WORD.matches(word.lowercase(Locale.ROOT))

    private val PLAIN_END_STARTS = setOf("in", "at", "on", "every", "today", "tomorrow", "tonight")
    private val END_STARTS = PLAIN_END_STARTS + setOf("this", "next", "the", "noon", "midday", "midnight")

    private val HOUR = Regex("^\\d{1,2}(?:[:.]\\d{2})?$")
    private val HALVES = setOf("am", "pm", "a.m.", "p.m.")

    /** A clock time written as one: 8am, 8:30pm, 18:30, 7.15. A bare number isn't one. */
    private val CLOCK_WORD = Regex("^\\d{1,2}(?:[:.]\\d{2})?(?:am|pm|a|p)$|^\\d{1,2}[:.]\\d{2}$")

    /** Reads [w] as a time alone: every word is part of it. Null when they aren't a time. */
    fun readWhen(w: List<String>, now: LocalDateTime, nowMs: Long, zone: ZoneId): When? =
        start(w, now, nowMs, zone)?.takeIf { it.consumed == w.size }

    /** The time at the start of [w], or null. `every` must be followed by a rule. */
    private fun start(w: List<String>, now: LocalDateTime, nowMs: Long, zone: ZoneId): When? {
        val repeating = TimeSpec.parseRepeat(w, now)
        if (w.firstOrNull()?.lowercase() == "every" && repeating == null) return null
        val parsed = repeating?.let { TimeSpec.Parsed(it.at, it.consumed) } ?: TimeSpec.parseWhen(w, now) ?: return null
        val relative = if (repeating == null) TimeSpec.relativeSeconds(w) else null
        val at = relative?.let { nowMs + it * 1000 } ?: parsed.at.atZone(zone).toInstant().toEpochMilli()
        return When(at, parsed.at, parsed.consumed, repeating?.rule, repeating?.at?.toLocalTime()?.toString(), relative != null)
    }

    /**
     * What [due] is, in a line, as the command says it once it is set: "Tomorrow 09:00, in 14h 2m",
     * then how it repeats (", then every Mon").
     */
    fun said(due: When, nowMs: Long, zone: ZoneId, clock24: Boolean, locale: Locale = Locale.getDefault()): String {
        val then = due.rule?.let { ", then ${Repeat.label(it)}" }.orEmpty()
        val label = TimeFormats.whenLabel(due.at, nowMs, zone, clock24, locale, capital = true)
        return "$label, in ${TimeSpec.formatDuration((due.at - nowMs + 999) / 1000)}$then"
    }

    /**
     * Words that [read] as [r]'s time, for the Edit sheet's When field: `today 18:30`,
     * `tomorrow 9:00am`, `15 dec 09:00`, `5 jan 2028 09:00`, or `every mon,thu 19:00` for a repeating
     * one. The clock is written as the 24-hour setting says ([clock24], `clock.24h`), in a form
     * [TimeSpec.parseClock] reads.
     */
    fun whenWords(r: Reminder, nowMs: Long, zone: ZoneId, clock24: Boolean): String {
        val t = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime()
        val clock = DateTimeFormatter.ofPattern(if (clock24) "HH:mm" else "h:mma", Locale.ENGLISH)
        fun clock(time: LocalTime) = time.format(clock).lowercase(Locale.ROOT)
        val rule = r.repeat?.takeIf { Repeat.isValid(it) }
        if (rule != null) {
            val time = r.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: t.toLocalTime()
            return "every ${ruleWords(rule)} ${clock(time)}"
        }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val date = t.toLocalDate()
        val day = when (date) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> "${date.dayOfMonth} ${monthWord(date.month)}" + if (date.year != today.year) " ${date.year}" else ""
        }
        return "$day ${clock(t.toLocalTime())}"
    }

    /**
     * A [Repeat] rule ([Repeat.isValid]) as the words after `every` that read as it, without the
     * time: `day`, `weekday`, `weekend`, `mon,thu`, `month 15`, `year mar 14`.
     */
    fun ruleWords(rule: String): String = when {
        rule == "day" -> "day"
        rule == "weekdays" -> "weekday"
        rule == "weekend" -> "weekend"
        rule.startsWith("month:") -> "month ${rule.removePrefix("month:")}"
        rule.startsWith("year:") -> rule.removePrefix("year:").split('-').map { it.toInt() }
            .let { (m, d) -> "year ${monthWord(Month.of(m))} $d" }
        else -> rule
    }

    /** `dec`, as [TimeSpec] reads a month, whatever the phone's language. */
    private fun monthWord(m: Month): String = m.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase(Locale.ROOT)
}
