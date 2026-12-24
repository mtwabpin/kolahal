// LAST_UPDATED: [2026-12-25 Fri 00:37]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.ReminderChoice.Repeats
import com.mtwabpin.kolahal.productivity.ReminderChoice.RepeatChip
import com.mtwabpin.kolahal.productivity.ReminderChoice.Time
import com.mtwabpin.kolahal.productivity.ReminderChoice.TimeChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** The Reminders window's chips: which chip a time is, what a choice sets, and a time typed among the words. */
class ReminderChoiceTest {
    private val zone = ZoneId.of("UTC")

    // Monday 14 Dec 2026, 16:32
    private val now = LocalDateTime.of(2026, 12, 14, 16, 32)
    private val nowMs = ms(now)

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private fun typed(line: String) = ReminderChoice.typed(line, now, nowMs, zone)
    private fun due(time: Time, repeats: Repeats = Repeats.Once) = ReminderChoice.due(time, repeats, now, nowMs, zone)

    @Test
    fun eachChipChoosesItsTime() {
        assertEquals(Time.In(900), ReminderChoice.time(TimeChip.IN_15_MIN, now))
        assertEquals(Time.In(3600), ReminderChoice.time(TimeChip.IN_1_HOUR, now))
        assertEquals(Time.At(LocalDateTime.of(2026, 12, 14, 19, 0)), ReminderChoice.time(TimeChip.THIS_EVENING, now))
        assertEquals(Time.At(LocalDateTime.of(2026, 12, 15, 9, 0)), ReminderChoice.time(TimeChip.TOMORROW, now))
        // This evening is gone once its time has come.
        val late = LocalDateTime.of(2026, 12, 14, 19, 0)
        assertNull(ReminderChoice.time(TimeChip.THIS_EVENING, late))
        assertEquals(listOf(TimeChip.IN_15_MIN, TimeChip.IN_1_HOUR, TimeChip.TOMORROW), ReminderChoice.chips(late))
    }

    @Test
    fun aTimeShowsOnItsChip() {
        assertEquals(TimeChip.IN_15_MIN, ReminderChoice.chipOf(Time.In(900), now))
        assertEquals(TimeChip.IN_1_HOUR, ReminderChoice.chipOf(Time.In(3600), now))
        assertEquals(TimeChip.TOMORROW, ReminderChoice.chipOf(Time.At(LocalDateTime.of(2026, 12, 15, 9, 0)), now))
        assertEquals(TimeChip.THIS_EVENING, ReminderChoice.chipOf(Time.At(LocalDateTime.of(2026, 12, 14, 19, 0)), now))
        assertNull(ReminderChoice.chipOf(Time.In(1200), now))
        assertNull(ReminderChoice.chipOf(Time.At(LocalDateTime.of(2026, 12, 15, 9, 30)), now))

        assertEquals(RepeatChip.ONCE, ReminderChoice.repeatChipOf(Repeats.Once))
        assertEquals(RepeatChip.EVERY_DAY, ReminderChoice.repeatChipOf(Repeats.Rule("day")))
        assertEquals(RepeatChip.WEEKDAYS, ReminderChoice.repeatChipOf(Repeats.Rule("weekdays")))
        assertEquals(RepeatChip.EVERY_WEEK, ReminderChoice.repeatChipOf(Repeats.Weekly))
        assertNull(ReminderChoice.repeatChipOf(Repeats.Rule("mon,thu")))
    }

    @Test
    fun theWordsOnTheChips() {
        assertEquals("In 15 min", ReminderChoice.label(TimeChip.IN_15_MIN, clock24 = true, Locale.ENGLISH))
        assertEquals("In 1 h", ReminderChoice.label(TimeChip.IN_1_HOUR, clock24 = true, Locale.ENGLISH))
        assertEquals("This evening 19:00", ReminderChoice.label(TimeChip.THIS_EVENING, clock24 = true, Locale.ENGLISH))
        assertEquals("Tomorrow 9:00 AM", ReminderChoice.label(TimeChip.TOMORROW, clock24 = false, Locale.ENGLISH))
        assertEquals("In 20 min", ReminderChoice.inLabel(1200))
        assertEquals("In 2 h 30 min", ReminderChoice.inLabel(9000))
        assertEquals("In 2d", ReminderChoice.inLabel(2 * 86_400L))
    }

    /** A choice is set as `remind` reads its words, and a reminder set so shows on the same chips again. */
    @Test
    fun aChoiceIsSetAsRemindReadsIt() {
        val soon = due(Time.In(900))!!
        assertEquals(nowMs + 900_000L, soon.at)
        assertNull(soon.rule)

        val tomorrow = Time.At(LocalDateTime.of(2026, 12, 15, 9, 0))
        assertEquals(ms(LocalDateTime.of(2026, 12, 15, 9, 0)), due(tomorrow)!!.at)
        // Every day at its clock: the first after now, which is tomorrow's here.
        val daily = due(tomorrow, Repeats.Rule("day"))!!
        assertEquals("day", daily.rule)
        assertEquals("09:00", daily.time)
        // Every week on its time's day: Tuesday.
        val weekly = due(tomorrow, Repeats.Weekly)!!
        assertEquals("tue", weekly.rule)
        assertEquals(ms(LocalDateTime.of(2026, 12, 15, 9, 0)), weekly.at)
        assertEquals("month:15", due(tomorrow, Repeats.Rule("month:15"))!!.rule)
        assertEquals("year:12-15", due(tomorrow, Repeats.Rule("year:12-15"))!!.rule)
        assertEquals("mon,thu", due(tomorrow, Repeats.Rule("mon,thu"))!!.rule)
        // A time that has passed sets nothing.
        assertNull(due(Time.At(LocalDateTime.of(2026, 12, 14, 9, 0))))

        // Set, then read back for the edit sheet: the same chips.
        val r = Reminder(1, weekly.at, "bins", weekly.rule, weekly.time)
        val (time, repeats) = ReminderChoice.of(r, zone)
        assertEquals(TimeChip.TOMORROW, ReminderChoice.chipOf(time, now))
        assertEquals(Repeats.Weekly, repeats)
        val once = Reminder(2, ms(LocalDateTime.of(2026, 12, 14, 19, 0)), "x")
        assertEquals(TimeChip.THIS_EVENING, ReminderChoice.chipOf(ReminderChoice.of(once, zone).first, now))
        assertEquals(Repeats.Once, ReminderChoice.of(once, zone).second)
        assertEquals(Repeats.Rule("day"), ReminderChoice.of(Reminder(3, daily.at, "x", "day", "09:00"), zone).second)
    }

    /** A time typed among the words: where it is, the words left, and the chips it shows on. */
    @Test
    fun aTypedTime() {
        val first = typed("in 20 min call mom")!!
        assertEquals("in 20 min", first.words("in 20 min call mom"))
        assertEquals("call mom", first.rest)
        assertEquals(Time.In(1200), first.time)
        assertEquals(Repeats.Once, first.repeats)
        assertNull(ReminderChoice.chipOf(first.time, now))

        val line = "Call mom  in 15 min"
        val last = typed(line)!!
        assertEquals("in 15 min", last.words(line))
        assertEquals("Call mom", last.rest)
        assertEquals(TimeChip.IN_15_MIN, ReminderChoice.chipOf(last.time, now))
        assertEquals("Call mom", ReminderChoice.without(line, last.start, last.end))

        val bins = typed("every mon 19:00 bins")!!
        assertEquals("bins", bins.rest)
        assertEquals(Repeats.Weekly, bins.repeats)
        // Today is Monday, and 19:00 is still ahead.
        assertEquals(Time.At(LocalDateTime.of(2026, 12, 14, 19, 0)), bins.time)
        assertEquals(Repeats.Rule("mon,thu"), typed("every mon,thu 19:00 bins")!!.repeats)

        assertEquals(TimeChip.TOMORROW, ReminderChoice.chipOf(typed("dentist tomorrow 9am")!!.time, now))
        assertNull(typed("call mom"))
        assertNull(typed(""))
        // A time alone has no text yet.
        assertEquals("", typed("in 20 min")!!.rest)
    }

    /** Edit and Remind again: a time the reminder's words had already is its text; one typed since is a time. */
    @Test
    fun aTimeAmongTheRemindersOwnWordsIsText() {
        fun edited(line: String, original: String) = ReminderChoice.typed(line, now, nowMs, zone, original)
        assertNull(edited("Standup at 18:30", "Standup at 18:30"))
        assertNull(edited("Team standup at 18:30", "Standup at 18:30"))
        assertNull(edited("18:30 dentist", "18:30 dentist"))
        // Another time typed over it, or after it.
        assertEquals("at 19:30", edited("Standup at 19:30", "Standup at 18:30")!!.words("Standup at 19:30"))
        val after = edited("Standup at 18:30 in 20 min", "Standup at 18:30")!!
        assertEquals(Time.In(1200), after.time)
        assertEquals("Standup at 18:30", after.rest)
        // Words without a time: one typed is read, as in the composer.
        assertEquals("dentist", edited("dentist tomorrow 9am", "dentist")!!.rest)
    }

    /** Edit, then Save with only the words changed: the reminder keeps its own time, to the second, and its rule. */
    @Test
    fun aTimeLeftAloneStaysAsItWas() {
        fun edited(r: Reminder, at: Long = nowMs, change: (Pair<Time, Repeats>) -> Pair<Time, Repeats> = { it }): ReminderPhrase.When? {
            val (time, repeats) = change(ReminderChoice.of(r, zone))
            val local = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
            return ReminderChoice.edited(r, time, repeats, local, at, zone)
        }

        // Set for 16:45:20: the chips say 16:45, and in that minute "16:45" has passed.
        val once = Reminder(1, ms(LocalDateTime.of(2026, 12, 14, 16, 45, 20)), "x")
        assertEquals(once.at, edited(once)!!.at)
        assertEquals(once.at, edited(once, at = ms(LocalDateTime.of(2026, 12, 14, 16, 45, 10)))!!.at)

        // Every day at 18:00, today's snoozed, so its next is tomorrow's: it stays tomorrow's.
        val daily = Reminder(2, ms(LocalDateTime.of(2026, 12, 15, 18, 0)), "x", "day", "18:00")
        assertEquals(daily.at, edited(daily)!!.at)
        assertEquals("day" to "18:00", edited(daily)!!.let { it.rule to it.time })
        // Moved for a day by a clock change: it goes back to its own hour after.
        val moved = Reminder(3, ms(LocalDateTime.of(2026, 12, 15, 3, 30)), "x", "day", "02:30")
        assertEquals("02:30", edited(moved)!!.time)

        // Another time or repeat chosen: read from the chips, as in the composer.
        val evening = Time.At(LocalDateTime.of(2026, 12, 14, 19, 0))
        assertEquals(ms(evening.local), edited(daily) { evening to it.second }!!.at)
        assertNull(edited(daily) { it.first to Repeats.Once }!!.rule)
        // Its time has come while the sheet was open.
        assertNull(edited(once, at = once.at))
        assertEquals(ms(LocalDateTime.of(2026, 12, 16, 18, 0)), edited(daily, at = daily.at)!!.at)
    }

    @Test
    fun withoutTheTimeWords() {
        assertEquals("call mom", ReminderChoice.without("in 20 min call mom", 0, 9))
        assertEquals("call mom", ReminderChoice.without("call mom in 20 min", 9, 18))
        assertEquals("buy milk", ReminderChoice.without("buy tomorrow milk", 4, 12))
    }

    @Test
    fun whatWillBeSet() {
        val soon = due(Time.In(1200))!!
        assertEquals("In 20 min (16:52) · once", ReminderChoice.summary(Time.In(1200), soon, nowMs, zone, true, Locale.ENGLISH))
        val tomorrow = Time.At(LocalDateTime.of(2026, 12, 15, 9, 0))
        assertEquals(
            "Tomorrow 09:00 · every day",
            ReminderChoice.summary(tomorrow, due(tomorrow, Repeats.Rule("day"))!!, nowMs, zone, true, Locale.ENGLISH),
        )
        assertEquals(
            "Tomorrow 09:00 · every Tue",
            ReminderChoice.summary(tomorrow, due(tomorrow, Repeats.Weekly)!!, nowMs, zone, true, Locale.ENGLISH),
        )
    }

    /** Every month and every year go by the day of the time, also when another day is picked afterwards, as Every week does. */
    @Test
    fun aMonthlyOneFollowsItsDay() {
        val day = LocalDate.of(2026, 12, 19)
        val other = day.plusDays(9)
        val monthly = ReminderChoice.repeatsOf("month:19", day)
        assertEquals(Repeats.Monthly, monthly)
        assertEquals("month:28", ReminderChoice.rule(monthly, other))
        assertEquals("month:28", due(Time.At(other.atTime(8, 30)), monthly)!!.rule)
        assertEquals(ms(other.atTime(8, 30)), due(Time.At(other.atTime(8, 30)), monthly)!!.at)
        val yearly = ReminderChoice.repeatsOf("year:12-19", day)
        assertEquals(Repeats.Yearly, yearly)
        assertEquals("year:12-28", ReminderChoice.rule(yearly, other))
        // A rule for another day than the time's own stays as it is.
        val last = ReminderChoice.repeatsOf("month:31", LocalDate.of(2027, 2, 28))
        assertEquals("month:31", ReminderChoice.rule(last, other))
    }

    /** What the chips chose reads back as it was, when the window is made again. */
    @Test
    fun aChoiceIsKept() {
        val times = listOf(null, Time.In(900), Time.At(now.withMinute(0)), Time.At(now))
        val repeats = listOf(Repeats.Once, Repeats.Weekly, Repeats.Monthly, Repeats.Yearly, Repeats.Rule("mon,thu"), Repeats.Rule("month:31"))
        for (time in times) for (r in repeats) assertEquals(time to r, ReminderChoice.restored(ReminderChoice.saved(time, r)))
    }

    @Test
    fun theDaysOfMore() {
        assertNull(ReminderChoice.daysRule(emptySet()))
        assertEquals("day", ReminderChoice.daysRule(DayOfWeek.entries.toSet()))
        assertEquals("weekdays", ReminderChoice.daysRule(DayOfWeek.entries.take(5).toSet()))
        assertEquals("weekend", ReminderChoice.daysRule(setOf(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)))
        assertEquals("mon,thu", ReminderChoice.daysRule(setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY)))
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), ReminderChoice.daysOf("mon,thu"))
        assertEquals(5, ReminderChoice.daysOf("weekdays").size)
        assertEquals(emptySet<DayOfWeek>(), ReminderChoice.daysOf("month:15"))
        val day = LocalDate.of(2026, 12, 19)
        assertEquals("month:19", ReminderChoice.monthlyRule(day))
        assertEquals("year:12-19", ReminderChoice.yearlyRule(day))
        // Each is a rule `remind` reads back.
        for (rule in listOf("month:19", "year:12-19", "mon,thu", "weekend")) {
            assertNotNull(rule, due(Time.At(day.atTime(8, 30)), Repeats.Rule(rule)))
        }
    }
}
