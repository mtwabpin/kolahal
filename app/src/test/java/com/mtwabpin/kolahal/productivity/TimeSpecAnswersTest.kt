// LAST_UPDATED: [2026-12-25 Fri 00:18]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.withDefaultLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/** What `TimeSpec` reads with Lab's Answers ([Lab.Feature.ANSWERS]). TimeSpecTest has what it reads without. */
class TimeSpecAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    // Saturday 17 Oct 2026, 14:20

    private val now = LocalDateTime.of(2026, 10, 17, 14, 20, 0)

    private fun parse(s: String) = TimeSpec.parseWhen(s.split(" "), now)

    private fun every(s: String) = TimeSpec.parseRepeat(s.split(" "), now)

    /** The Arabic, Persian and Hindi keyboards type digits of their own. On Android they threw here. */
    @Test
    fun digitsOfOtherScripts() {
        assertEquals(TimeSpec.Parsed(now.plusMinutes(20), 3), parse("in ٢٠ min call mom"))
        assertEquals(5_400L, TimeSpec.relativeSeconds("in १.५ hours".split(" ")))
        assertEquals(5_400L, TimeSpec.relativeSeconds("۹۰mins tea".split(" ")))
    }

    /** After `in`, a number and its unit may be two words: `in 20 min call mom`. Without `in`, the number is text. */
    @Test
    fun inANumberAndItsUnit() {
        assertEquals(TimeSpec.Parsed(now.plusMinutes(20), 3), parse("in 20 min call mom"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(1), 3), parse("in 1 minute x"))
        assertEquals(TimeSpec.Parsed(now.plusHours(2), 3), parse("in 2 hours x"))
        assertEquals(TimeSpec.Parsed(now.plusHours(1), 3), parse("in 1 HR x"))
        assertEquals(TimeSpec.Parsed(now.plusDays(3), 3), parse("in 3 days x"))
        assertEquals(TimeSpec.Parsed(now.plusSeconds(30), 3), parse("in 30 sec x"))
        assertEquals(1_200L, TimeSpec.relativeSeconds("in 20 min call mom".split(" ")))
        assertEquals(7_200L, TimeSpec.relativeSeconds("in 2 hours".split(" ")))
        // No unit, an unknown one, zero, or no `in`: no time.
        assertNull(parse("in 20 call mom"))
        assertNull(parse("in 20 parsecs x"))
        assertNull(parse("in 0 min x"))
        assertNull(parse("in 99999999999999 days x"))
        assertNull(parse("2 days off"))
        assertNull(TimeSpec.relativeSeconds("2 days off".split(" ")))
    }

    /** The ways people write a duration: apart, in two parts, in words, with a unit's longer names. */
    @Test
    fun durationsAsPeopleWriteThem() {
        assertEquals(TimeSpec.Parsed(now.plusWeeks(2), 3), parse("in 2 weeks dentist"))
        assertEquals(TimeSpec.Parsed(now.plusHours(1), 3), parse("in an hour x"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(30), 4), parse("in half an hour x"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(90), 5), parse("in 1 hour 30 min x"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(65), 6), parse("in 1 hour and 5 minutes x"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(90), 3), parse("in 1.5 hours x"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(90), 2), parse("1h 30m stretch"))
        assertEquals(TimeSpec.Parsed(now.plusMinutes(10), 1), parse("10mins tea"))
        assertEquals(TimeSpec.Parsed(now.plusHours(2), 1), parse("2hrs tea"))
        // The calendar counts months and years.
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 12, 17, 14, 20), 3), parse("in 2 months x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2027, 10, 17, 14, 20), 3), parse("in a year x"))
        assertNull(TimeSpec.relativeSeconds("in 2 months".split(" ")))
        assertEquals(5_400L, TimeSpec.relativeSeconds("1h 30m x".split(" ")))
        // A second duration that isn't of a smaller unit is text, and so is a number and its unit without `in`.
        assertEquals(TimeSpec.Parsed(now.plusMinutes(10), 1), parse("10m 2h meeting"))
        assertEquals(TimeSpec.Parsed(now.plusHours(1), 1), parse("1h 30 min workout"))
        assertNull(parse("in a while x"))
        assertNull(parse("in half x"))
    }

    /** `7 pm` is seven in the evening, not seven in the morning with a text that starts with "pm". */
    @Test
    fun amAndPmApartFromTheirHour() {
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 19, 0), 3), parse("tomorrow 7 pm call"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 18, 0), 2), parse("6 pm call"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 7, 30), 4), parse("at 7:30 a.m. run".replace("at ", "tomorrow at ")))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 12, 3, 18, 0), 4), parse("dec 3 6 pm x"))
    }

    @Test
    fun partsOfTheDay() {
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 20, 0), 1), parse("tonight bins"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 21, 0), 2), parse("tonight 9 bins"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 22, 30), 3), parse("tonight at 10:30 bins"))
        // Eight has passed: the next hour of the night.
        assertEquals(LocalDateTime.of(2026, 10, 17, 22, 0), TimeSpec.parseWhen(listOf("tonight", "x"), now.withHour(21))?.at)
        assertNull(TimeSpec.parseWhen(listOf("tonight", "x"), now.withHour(23)))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 9, 0), 2), parse("tomorrow morning run"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 23, 18, 0), 2), parse("fri evening x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 23, 19, 0), 4), parse("fri evening at 7 x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 18, 0), 2), parse("this evening x"))
        assertNull("it has passed", parse("this morning x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 9, 0), 3), parse("in the morning x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 12, 0), 1), parse("noon lunch"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 12, 0), 2), parse("tomorrow noon lunch"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 0, 0), 1), parse("midnight x"))
    }

    /** After `tonight` or `night`, 12, midnight and 1 to 4 are the hours after midnight: of the night that comes, or the one it is. */
    @Test
    fun theSmallHoursOfTheNight() {
        fun oct(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 10, d, h, m)
        // Typed on Saturday the 17th at 14:20, and in the evening.
        for (typed in listOf(now, oct(17, 23, 10))) {
            fun at(s: String) = TimeSpec.parseWhen(s.split(" "), typed)
            assertEquals(TimeSpec.Parsed(oct(18, 0), 2), at("tonight 12 bins"))
            assertEquals(TimeSpec.Parsed(oct(18, 0), 3), at("tonight at 12 bins"))
            assertEquals(TimeSpec.Parsed(oct(18, 0, 30), 2), at("tonight 12:30 bins"))
            assertEquals(TimeSpec.Parsed(oct(18, 0), 3), at("tonight at midnight x"))
            assertEquals(TimeSpec.Parsed(oct(18, 1), 2), at("tonight 1 x"))
            assertEquals(TimeSpec.Parsed(oct(18, 4), 3), at("tonight at 4 x"))
            assertEquals(TimeSpec.Parsed(oct(18, 2), 2), at("tonight 2am x"))
            assertEquals(TimeSpec.Parsed(oct(18, 1, 30), 4), at("this night at 1:30 x"))
            assertEquals(TimeSpec.Parsed(oct(19, 1), 4), at("tomorrow night at 1 x"))
            assertEquals(TimeSpec.Parsed(oct(24, 0), 4), at("fri night at midnight x"))
        }
        // After midnight the night is the one it is, until its hour has passed.
        fun late(s: String) = TimeSpec.parseWhen(s.split(" "), oct(18, 0, 30))
        assertEquals(oct(18, 1), late("tonight 1 x")?.at)
        assertEquals(oct(18, 4), late("this night at 4 x")?.at)
        assertEquals(oct(19, 0), late("tonight at midnight x")?.at)
        assertEquals(oct(19, 0, 15), late("tonight 12:15 x")?.at)
        assertEquals(oct(18, 21), late("tonight 9 x")?.at)
        // The other hours are the evening's, and noon stays noon.
        assertEquals(oct(17, 17), parse("tonight 5 x")?.at)
        assertEquals(oct(17, 23), parse("tonight 11 x")?.at)
        assertNull("noon has passed", parse("tonight 12pm x"))
    }

    /** A day's own midnight and small hours are at its start, as ever: only `night` moves them. */
    @Test
    fun midnightOfADayIsItsStart() {
        fun both(s: String) = parse(s)
        assertNull("it has passed", both("today at midnight x"))
        assertNull("it has passed", both("today 1 x"))
        assertEquals(LocalDateTime.of(2026, 10, 18, 0, 0), both("tomorrow at midnight x")?.at)
        assertEquals(LocalDateTime.of(2026, 10, 18, 1, 0), both("tomorrow at 1 x")?.at)
        assertEquals(LocalDateTime.of(2026, 10, 23, 0, 0), both("fri at midnight x")?.at)
        assertEquals(LocalDateTime.of(2026, 10, 18, 0, 0), both("midnight x")?.at)
        assertEquals(LocalDateTime.of(2026, 10, 23, 13, 0), both("fri afternoon at 1 x")?.at)
    }

    /** `every fri night at 1` rings on Saturday mornings, `every weekday night at 1` on Tuesday to Saturday. */
    @Test
    fun theSmallHoursOfNightsThatRepeat() {
        fun rule(s: String) = TimeSpec.parseRepeat(s.split(" "), now)
        assertEquals(TimeSpec.Repeating("sat", LocalDateTime.of(2026, 10, 24, 1, 0), 5), rule("every fri night at 1 x"))
        assertEquals(TimeSpec.Repeating("day", LocalDateTime.of(2026, 10, 18, 1, 0), 4), rule("every night at 1 x"))
        assertEquals("mon,sat", rule("every fri,sun night at midnight x")?.rule)
        assertEquals("tue,wed,thu,fri,sat", rule("every weekday night at 1 x")?.rule)
        assertEquals("mon,sun", rule("every weekend night at 1 x")?.rule)
        assertEquals("fri", rule("every fri night at 9 x")?.rule)
        assertEquals("fri", rule("every fri at 1 x")?.rule)
    }

    /** `next fri` is Friday of next week, `this fri` the coming one. */
    @Test
    fun daysByOtherNames() {
        // From Wednesday 14 October.
        val wed = now.withDayOfMonth(14)
        fun from(s: String) = TimeSpec.parseWhen(s.split(" "), wed)
        fun oct(d: Int, h: Int = 9) = LocalDateTime.of(2026, 10, d, h, 0)
        assertEquals(TimeSpec.Parsed(oct(16), 2), from("this fri x"))
        assertEquals(TimeSpec.Parsed(oct(23), 2), from("next friday x"))
        assertEquals(TimeSpec.Parsed(oct(19), 2), from("next mon x"))
        assertEquals(TimeSpec.Parsed(oct(23, 8), 3), from("next fri 8am x"))
        assertEquals(TimeSpec.Parsed(oct(19), 2), from("next week x"))
        assertEquals(TimeSpec.Parsed(oct(17), 2), from("this weekend x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 11, 1, 9, 0), 2), from("next month x"))
        assertEquals(TimeSpec.Parsed(oct(16), 3), from("day after tomorrow x"))
        assertEquals(TimeSpec.Parsed(oct(16, 18), 5), from("the day after tomorrow 6pm x"))
        assertNull(from("next door neighbour"))
    }

    @Test
    fun aDayOfTheMonth() {
        // Saturday 17 October, 14:20: the 17th's nine o'clock has passed, its six in the evening not.
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 11, 1, 9, 0), 2), parse("the 1st rent"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 31, 9, 0), 3), parse("on the 31st x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 20, 9, 0), 2), parse("on 20th x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 11, 17, 9, 0), 2), parse("the 17th x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 18, 0), 3), parse("the 17th 6pm x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2027, 3, 14, 9, 0), 4), parse("the 14th of march x"))
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2027, 3, 14, 9, 0), 3), parse("march 14, 2027 x"))
        assertNull(parse("1st aid kit"))
    }

    /** `3/12` is in the phone's order; a number past 12 can only be the day. */
    @Test
    fun datesInNumbers() {
        withDefaultLocale(Locale.UK) {
            assertEquals(LocalDateTime.of(2026, 12, 3, 9, 0), parse("3/12 x")?.at)
            assertEquals(LocalDateTime.of(2027, 3, 14, 9, 0), parse("3/14 x")?.at)
            assertEquals(LocalDateTime.of(2027, 12, 3, 9, 0), parse("3/12/27 x")?.at)
        }
        withDefaultLocale(Locale.US) {
            assertEquals(LocalDateTime.of(2026, 12, 3, 9, 0), parse("12/3 x")?.at)
            assertEquals(LocalDateTime.of(2027, 3, 14, 18, 0), parse("14/3/2027 6pm x")?.at)
        }
        assertNull(parse("24/7 support"))
        assertNull(parse("31/2 x"))
        assertNull(parse("40/50 x"))
    }

    @Test
    fun repeats() {
        assertEquals(
            TimeSpec.Repeating("day", LocalDateTime.of(2026, 10, 18, 8, 0), 3),
            every("every day 8:00 pills")
        )
        assertEquals(
            TimeSpec.Repeating("weekdays", LocalDateTime.of(2026, 10, 19, 9, 0), 2),
            every("every weekday standup")
        )
        assertEquals(
            TimeSpec.Repeating("mon,thu", LocalDateTime.of(2026, 10, 19, 19, 0), 4),
            every("every thu,monday at 19:00 bins")
        )
        assertEquals(
            TimeSpec.Repeating("weekend", LocalDateTime.of(2026, 10, 17, 18, 0), 3),
            every("every weekend 6pm run")
        )
        assertEquals(
            TimeSpec.Repeating("month:1", LocalDateTime.of(2026, 11, 1, 9, 0), 3),
            every("every month 1st rent")
        )
        // No day: today's, from next month once today's 09:00 has gone.
        assertEquals(
            TimeSpec.Repeating("month:17", LocalDateTime.of(2026, 11, 17, 9, 0), 2),
            every("every month rent")
        )
        assertEquals(
            TimeSpec.Repeating("month:17", LocalDateTime.of(2026, 10, 17, 9, 0), 2),
            TimeSpec.parseRepeat("every month rent".split(" "), now.withHour(7)),
        )
        assertEquals(
            TimeSpec.Repeating("year:03-14", LocalDateTime.of(2027, 3, 14, 9, 0), 4),
            every("every year mar 14 mum's birthday")
        )
        // Days apart, a part of the day, and the words people put around a date.
        for (line in listOf("every mon and thu 19:00 bins", "every mon, thu 19:00 bins", "every mondays,thursdays 19:00 bins")) {
            assertEquals(line, "mon,thu", every(line)!!.rule)
            assertEquals(line, LocalDateTime.of(2026, 10, 19, 19, 0), every(line)!!.at)
        }
        assertEquals(TimeSpec.Repeating("day", LocalDateTime.of(2026, 10, 18, 9, 0), 2), every("every morning pills"))
        assertEquals(TimeSpec.Repeating("day", LocalDateTime.of(2026, 10, 17, 18, 0), 2), every("every evening pills"))
        assertEquals(TimeSpec.Repeating("mon", LocalDateTime.of(2026, 10, 19, 18, 0), 3), every("every mon evening x"))
        assertEquals(TimeSpec.Repeating("day", LocalDateTime.of(2026, 10, 17, 18, 0), 4), every("every day 6 pm x"))
        assertEquals("month:1", every("every month on the 1st rent")!!.rule)
        assertEquals("month:1", every("every month the 1st rent")!!.rule)
        assertEquals(2, every("every mon and call mom")!!.consumed)
        assertNull(every("every blue moon"))
        assertNull(every("every day at nonsense"))
        assertNull(every("daily x"))
    }

    /**
     * A todo's due day (`todo … due <when>`): a day alone has no time, a weekday may be today, a
     * date without a year is the next one, and a date with a year may be past (the todo is overdue).
     */
    @Test
    fun aDueDayWithOrWithoutATime() {
        // Saturday 17 Oct 2026, 14:20.
        fun due(s: String) = TimeSpec.parseDue(s.split(" "), now)
        fun day(m: Int, d: Int, y: Int = 2026) = java.time.LocalDate.of(y, m, d)
        assertEquals(TimeSpec.Due(day(10, 17), null, 1), due("today"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(9, 0), 2), due("tomorrow 9:00"))
        assertEquals(TimeSpec.Due(day(10, 23), null, 1), due("fri"))
        // Today's weekday is today, whatever the time.
        assertEquals(TimeSpec.Due(day(10, 17), null, 1), due("sat"))
        assertEquals(TimeSpec.Due(day(10, 23), LocalTime.of(18, 0), 3), due("fri at 6pm"))
        assertEquals(TimeSpec.Due(day(12, 19), null, 2), due("dec 19"))
        assertEquals(TimeSpec.Due(day(12, 19), null, 3), due("on dec 19"))
        assertEquals(TimeSpec.Due(day(12, 19), LocalTime.of(18, 30), 3), due("19 dec 18:30"))
        // A date gone by this year is next year's; with its year it stays, overdue.
        assertEquals(TimeSpec.Due(day(10, 1, 2027), null, 2), due("oct 1"))
        assertEquals(TimeSpec.Due(day(10, 1), null, 1), due("2026-10-01"))
        // A time alone: today's while it is ahead, else tomorrow's.
        assertEquals(TimeSpec.Due(day(10, 17), LocalTime.of(18, 30), 1), due("18:30"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(9, 0), 2), due("at 9"))
        // A span: whole days give a day alone.
        assertEquals(TimeSpec.Due(day(10, 20), null, 1), due("3d"))
        assertEquals(TimeSpec.Due(day(10, 17), LocalTime.of(16, 20), 2), due("in 2h"))
        assertEquals(TimeSpec.Due(day(10, 20), null, 3), due("in 3 days"))
        assertEquals(TimeSpec.Due(day(10, 31), null, 2), due("2 weeks"))
        assertEquals(TimeSpec.Due(day(12, 17), null, 3), due("in 2 months"))
        // Other names of a day, and a part of it.
        assertEquals(TimeSpec.Due(day(10, 19), null, 2), due("next week"))
        assertEquals(TimeSpec.Due(day(11, 1), null, 2), due("the 1st"))
        assertEquals(TimeSpec.Due(day(11, 1), null, 1), due("1st"))
        assertEquals(TimeSpec.Due(day(10, 17), LocalTime.of(20, 0), 1), due("tonight"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(1, 0), 2), due("tonight 1"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(0, 0), 3), due("tonight at midnight"))
        assertEquals(TimeSpec.Due(day(10, 24), LocalTime.of(2, 0), 4), due("fri night at 2"))
        assertEquals(TimeSpec.Due(day(10, 17), LocalTime.of(0, 0), 3), due("today at midnight"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(18, 0), 2), due("tomorrow evening"))
        assertEquals(TimeSpec.Due(day(10, 18), LocalTime.of(19, 0), 3), due("tomorrow 7 pm"))
        // Words that are no day.
        assertNull(due("milk"))
        assertNull(due("2 tickets"))
        assertNull(due("in fri"))
        // A bare hour after a date is no time: the words after it are left over.
        assertEquals(TimeSpec.Due(day(12, 19), null, 2), due("dec 19 2"))
    }
}
