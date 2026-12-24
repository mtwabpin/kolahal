// LAST_UPDATED: [2026-12-25 Fri 00:37]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * The Reminders window's chips (`gui reminders`): a time and how it repeats, chosen by touch, and
 * the words typed in the field that say the same ([typed]). Pure.
 * - A choice becomes a reminder through the words `remind` reads ([words], [due]): a reminder set
 *   by the chips reads back as the parser reads it, and its time shows on the same chip again
 *   ([of], [chipOf]).
 * - A time typed in the field ([typed]) is the same kind of choice, so a chip shows it selected
 *   when it is one of theirs.
 */
object ReminderChoice {
    /** When, as chosen: [In] a while from the moment it is set, or [At] a time on the wall clock. */
    sealed interface Time {
        /** [seconds] from the moment the reminder is set: `in 20 min`. */
        data class In(val seconds: Long) : Time

        /** At [local], to the minute: `tomorrow 9:00`. */
        data class At(val local: LocalDateTime) : Time
    }

    /** How it repeats, as chosen. */
    sealed interface Repeats {
        /** It goes off once. */
        data object Once : Repeats

        /** Every week, on the day of its time ([Time]): the day moves with the time. */
        data object Weekly : Repeats

        /** Every month, on the day of its time: the day moves with the time, as with [Weekly]. */
        data object Monthly : Repeats

        /** Every year, on the date of its time, which moves with it too. */
        data object Yearly : Repeats

        /**
         * As [rule] says ([Repeat]): `day`, `weekdays`, `mon,thu`. Also `month:15` and `year:03-14` for a time on
         * another day: the next time of `month:31` can be 28 February.
         */
        data class Rule(val rule: String) : Repeats
    }

    /** The When row's chips, before Pick…. [tag] names each in tests. */
    enum class TimeChip(val tag: String) {
        IN_15_MIN("in15"),
        IN_1_HOUR("in1h"),
        THIS_EVENING("evening"),
        TOMORROW("tomorrow"),
    }

    /** The Repeat row's chips, before More…. */
    enum class RepeatChip(val tag: String, val label: String, val repeats: Repeats) {
        ONCE("once", "Once", Repeats.Once),
        EVERY_DAY("day", "Every day", Repeats.Rule("day")),
        WEEKDAYS("weekdays", "Weekdays", Repeats.Rule("weekdays")),
        EVERY_WEEK("week", "Every week", Repeats.Weekly),
    }

    /** This evening's time. */
    val EVENING: LocalTime = LocalTime.of(19, 0)

    /** The time [chip] chooses at [now]. Null for This evening once its time has come. */
    fun time(chip: TimeChip, now: LocalDateTime): Time? = when (chip) {
        TimeChip.IN_15_MIN -> Time.In(15 * 60L)
        TimeChip.IN_1_HOUR -> Time.In(60 * 60L)
        TimeChip.THIS_EVENING -> now.toLocalDate().atTime(EVENING).takeIf { it.isAfter(now) }?.let { Time.At(it) }
        TimeChip.TOMORROW -> Time.At(now.toLocalDate().plusDays(1).atTime(TimeSpec.DEFAULT_TIME))
    }

    /** The chips offered at [now]: This evening only while its time is ahead. */
    fun chips(now: LocalDateTime): List<TimeChip> = TimeChip.entries.filter { time(it, now) != null }

    /** The chip that chooses [time] at [now], or null when none does: it then shows as a chip of its own. */
    fun chipOf(time: Time, now: LocalDateTime): TimeChip? = TimeChip.entries.firstOrNull { time(it, now) == time }

    /** The chip that chooses [repeats], or null: More… then shows it. */
    fun repeatChipOf(repeats: Repeats): RepeatChip? = RepeatChip.entries.firstOrNull { it.repeats == repeats }

    /** [chip]'s words: "In 15 min", "In 1 h", "This evening 19:00", "Tomorrow 09:00", the clock as the 24-hour setting says ([clock24], `clock.24h`). */
    fun label(chip: TimeChip, clock24: Boolean, locale: Locale = Locale.getDefault()): String {
        val clock = TimeFormats.clockFormat(clock24, locale)
        return when (chip) {
            TimeChip.IN_15_MIN -> inLabel(15 * 60L)
            TimeChip.IN_1_HOUR -> inLabel(60 * 60L)
            TimeChip.THIS_EVENING -> "This evening ${EVENING.format(clock)}"
            TimeChip.TOMORROW -> "Tomorrow ${TimeSpec.DEFAULT_TIME.format(clock)}"
        }
    }

    /** A while from now, as a chip says it: "In 20 min", "In 1 h", "In 2 h 30 min", else "In 1d 2h". */
    fun inLabel(seconds: Long): String {
        val m = seconds / 60
        return when {
            seconds % 60 != 0L || seconds >= 86_400 -> "In ${TimeSpec.formatDuration(seconds)}"
            m < 60 -> "In $m min"
            m % 60 == 0L -> "In ${m / 60} h"
            else -> "In ${m / 60} h ${m % 60} min"
        }
    }

    /** [time] as its own chip says it: "In 20 min", or its day and clock ("Fri 18 Dec 08:30"). */
    fun label(time: Time, nowMs: Long, zone: ZoneId, clock24: Boolean, locale: Locale = Locale.getDefault()): String =
        when (time) {
            is Time.In -> inLabel(time.seconds)
            is Time.At -> TimeFormats.whenLabel(ms(time.local, zone), nowMs, zone, clock24, locale, capital = true)
        }

    /** The wall-clock time [time] is at [now]. */
    fun local(time: Time, now: LocalDateTime): LocalDateTime = when (time) {
        is Time.In -> now.plusSeconds(time.seconds).withNano(0)
        is Time.At -> time.local
    }

    /** The rule [repeats] stands for, for a time on [day]: null for once. */
    fun rule(repeats: Repeats, day: LocalDate): String? = when (repeats) {
        Repeats.Once -> null
        Repeats.Weekly -> dayWord(day.dayOfWeek)
        Repeats.Monthly -> monthlyRule(day)
        Repeats.Yearly -> yearlyRule(day)
        is Repeats.Rule -> repeats.rule
    }

    /** How [rule] repeats for a time on [day]: a single day that is [day]'s is [Repeats.Weekly], [Repeats.Monthly] or [Repeats.Yearly]. */
    fun repeatsOf(rule: String?, day: LocalDate): Repeats = when (rule) {
        null -> Repeats.Once
        dayWord(day.dayOfWeek) -> Repeats.Weekly
        monthlyRule(day) -> Repeats.Monthly
        yearlyRule(day) -> Repeats.Yearly
        else -> Repeats.Rule(rule)
    }

    /** `mon`, as a rule writes a day. */
    fun dayWord(day: DayOfWeek): String = day.name.lowercase(Locale.ROOT).take(3)

    /**
     * The words `remind` reads as [time] repeating as [repeats], at [now]: `in 900s`, `2026-12-18
     * 09:00`, `every day 09:00`, `every mon 19:00`. One that repeats goes off at [time]'s clock on
     * its days, from the first of them after now.
     */
    fun words(time: Time, repeats: Repeats, now: LocalDateTime): List<String> {
        val at = local(time, now)
        val rule = rule(repeats, at.toLocalDate())
        val clock = String.format(Locale.ROOT, "%02d:%02d", at.hour, at.minute)
        return when {
            rule != null -> listOf("every") + ReminderPhrase.ruleWords(rule).split(' ') + clock
            time is Time.In -> listOf("in", "${time.seconds}s")
            else -> listOf(at.toLocalDate().toString(), clock)
        }
    }

    /** [time] repeating as [repeats], read as `remind` reads it ([words]), at [now]. Null when its time has passed. */
    fun due(time: Time, repeats: Repeats, now: LocalDateTime, nowMs: Long, zone: ZoneId): ReminderPhrase.When? =
        ReminderPhrase.readWhen(words(time, repeats, now), now, nowMs, zone)

    /**
     * What saving [r] in its Edit sheet sets, with [time] repeating as [repeats] chosen there. Null when
     * that has passed.
     * - Both as they were ([of]) and its time still ahead: [r]'s own time and rule, untouched. Read again
     *   from the chips it could be another: they have no seconds, a repeating one whose next time was
     *   moved on (snoozed, or set by a plugin for a later day) would come back to today, and
     *   one a clock change moved for a day would stay at that hour.
     * - Else as [due].
     */
    fun edited(r: Reminder, time: Time, repeats: Repeats, now: LocalDateTime, nowMs: Long, zone: ZoneId): ReminderPhrase.When? {
        if (r.at <= nowMs || of(r, zone) != (time to repeats)) return due(time, repeats, now, nowMs, zone)
        val local = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime()
        return ReminderPhrase.When(r.at, local, consumed = 0, rule = r.repeat, time = r.time, relative = false)
    }

    /** [r]'s time and how it repeats, as the chips show them: its next time, to the minute. */
    fun of(r: Reminder, zone: ZoneId): Pair<Time, Repeats> {
        val at = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime().withSecond(0).withNano(0)
        return Time.At(at) to repeatsOf(r.repeat?.takeIf { Repeat.isValid(it) }, at.toLocalDate())
    }

    /**
     * A time typed in the field, among the reminder's words: where it is in [line] ([start] to
     * [end], in characters), what it reads as ([due], [time], [repeats]), and the words left ([rest]),
     * the reminder's text.
     */
    data class Typed(
        val due: ReminderPhrase.When,
        val start: Int,
        val end: Int,
        val rest: String,
        val time: Time,
        val repeats: Repeats,
    ) {
        /** The time's words as typed: `in 20 min`. */
        fun words(line: String): String = line.substring(start, end)
    }

    /**
     * The time in [line], first or last, as `remind` reads it ([ReminderPhrase.find]), at [now]
     * ([nowMs] in milliseconds) in [zone]. Null when there is none.
     *
     * [original]: the words a reminder had when its sheet opened. A time among those is part of its text
     * ("Standup at 18:30", set for ten minutes before), not one typed now, so it isn't read as one
     * while it stays as it was.
     */
    fun typed(line: String, now: LocalDateTime, nowMs: Long, zone: ZoneId, original: String? = null): Typed? {
        val typed = timeIn(line, now, nowMs, zone) ?: return null
        val own = original?.let { timeIn(it, now, nowMs, zone)?.words(it) }
        return typed.takeIf { own == null || it.words(line) != own }
    }

    /** The time in [line], whatever words it had before. */
    private fun timeIn(line: String, now: LocalDateTime, nowMs: Long, zone: ZoneId): Typed? {
        val spans = WORD.findAll(line).map { it.range }.toList()
        val w = spans.map { line.substring(it) }
        val due = ReminderPhrase.find(w, now, nowMs, zone) ?: return null
        val last = due.from + due.consumed
        val seconds = if (due.relative) TimeSpec.relativeSeconds(w.subList(due.from, last)) else null
        return Typed(
            due = due,
            start = spans[due.from].first,
            end = spans[last - 1].last + 1,
            rest = (w.take(due.from) + w.drop(last)).joinToString(" "),
            time = seconds?.let { Time.In(it) } ?: Time.At(due.local.withSecond(0).withNano(0)),
            repeats = repeatsOf(due.rule, due.local.toLocalDate()),
        )
    }

    /** [line] without the characters from [start] to [end], the space between what is left kept single. */
    fun without(line: String, start: Int, end: Int): String =
        (line.substring(0, start).trimEnd() + " " + line.substring(end).trimStart()).trim()

    /**
     * What will be set, in a line: "In 20 min (16:52) · once", "Tomorrow 09:00 · every day". [due]
     * is [time] repeating as it does ([ReminderChoice.due]).
     */
    fun summary(
        time: Time,
        due: ReminderPhrase.When,
        nowMs: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val repeat = due.rule?.let { runCatching { Repeat.label(it) }.getOrNull() } ?: "once"
        val clock = TimeFormats.clockFormat(clock24, locale)
        val whenWords = if (time is Time.In && due.rule == null) {
            "${inLabel(time.seconds)} (${Instant.ofEpochMilli(due.at).atZone(zone).format(clock)})"
        } else TimeFormats.whenLabel(due.at, nowMs, zone, clock24, locale, capital = true)
        return "$whenWords · $repeat"
    }

    /**
     * The rule for the days chosen in More… ([days]), as `every` would write it: all seven are
     * `day`, Monday to Friday `weekdays`, Saturday and Sunday `weekend`, others `mon,thu`. Null
     * for none.
     */
    fun daysRule(days: Set<DayOfWeek>): String? = when {
        days.isEmpty() -> null
        days.size == 7 -> "day"
        days == WEEKDAYS -> "weekdays"
        days == WEEKEND -> "weekend"
        else -> days.sorted().joinToString(",") { dayWord(it) }
    }

    /** The days [rule] goes off on, when it is a rule of days; empty for a monthly or yearly one. */
    fun daysOf(rule: String?): Set<DayOfWeek> = when {
        rule == null -> emptySet()
        rule == "day" -> DayOfWeek.entries.toSet()
        rule == "weekdays" -> WEEKDAYS
        rule == "weekend" -> WEEKEND
        rule.startsWith("month:") || rule.startsWith("year:") -> emptySet()
        else -> rule.split(',').mapNotNull { d -> DayOfWeek.entries.firstOrNull { dayWord(it) == d } }.toSet()
    }

    /** Every month on [day]'s day of the month: `month:19`. */
    fun monthlyRule(day: LocalDate): String = "month:${day.dayOfMonth}"

    /** Every year on [day]'s date: `year:12-19`. */
    fun yearlyRule(day: LocalDate): String = String.format(Locale.ROOT, "year:%02d-%02d", day.monthValue, day.dayOfMonth)

    /** [time] and [repeats] as words to keep while the window is made again, for [restored]. */
    fun saved(time: Time?, repeats: Repeats): List<String> = listOf(
        when (time) {
            null -> ""
            is Time.In -> time.seconds.toString()
            is Time.At -> time.local.toString()
        },
        when (repeats) {
            Repeats.Once -> ""
            Repeats.Weekly -> "weekly"
            Repeats.Monthly -> "monthly"
            Repeats.Yearly -> "yearly"
            is Repeats.Rule -> repeats.rule
        },
    )

    /** What [saved] kept. */
    fun restored(saved: List<String>): Pair<Time?, Repeats> {
        val (time, repeats) = saved
        return when {
            time.isEmpty() -> null
            'T' in time -> Time.At(LocalDateTime.parse(time))
            else -> Time.In(time.toLong())
        } to when (repeats) {
            "" -> Repeats.Once
            "weekly" -> Repeats.Weekly
            "monthly" -> Repeats.Monthly
            "yearly" -> Repeats.Yearly
            else -> Repeats.Rule(repeats)
        }
    }

    private val WEEKDAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /** A word, as [ReminderPhrase.words] splits a line. */
    private val WORD = Regex("\\S+")

    private fun ms(t: LocalDateTime, zone: ZoneId): Long = t.atZone(zone).toInstant().toEpochMilli()
}
