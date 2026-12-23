// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.withDefaultLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

class TimeSpecTest {
    // Saturday 17 Oct 2026, 14:20
    private val now = LocalDateTime.of(2026, 10, 17, 14, 20, 0)
    private fun parse(s: String) = TimeSpec.parseWhen(s.split(" "), now)

    @Test
    fun theSmallHoursEndAtSix() {
        assertEquals(true, TimeSpec.inTheSmallHours(LocalDateTime.of(2026, 10, 18, 0, 0)))
        assertEquals(true, TimeSpec.inTheSmallHours(LocalDateTime.of(2026, 10, 18, 5, 59)))
        assertEquals(false, TimeSpec.inTheSmallHours(LocalDateTime.of(2026, 10, 18, 6, 0)))
        assertEquals(false, TimeSpec.inTheSmallHours(LocalDateTime.of(2026, 10, 18, 23, 0)))
    }

    /** A bare hour after a day word could be the text's first word instead, at the default time. */
    @Test
    fun aBareHourAfterADayWordReadsTwoWays() {
        fun other(s: String): TimeSpec.Reading? {
            val tokens = s.split(" ")
            return TimeSpec.otherReading(tokens, TimeSpec.parseWhen(tokens, now)!!.consumed, now)
        }
        assertEquals(
            TimeSpec.Reading(LocalDateTime.of(2026, 10, 18, 9, 0), "2 tickets"),
            other("tomorrow 2 tickets")
        )
        assertEquals(
            TimeSpec.Reading(LocalDateTime.of(2026, 10, 23, 9, 0), "3 things to buy"),
            other("fri 3 things to buy")
        )
        assertEquals(
            TimeSpec.Reading(LocalDateTime.of(2026, 10, 18, 9, 0), "2 tickets"),
            other("on tomorrow 2 tickets")
        )
        // It says what it means: there's no other way to read these.
        assertNull(other("tomorrow at 2 tickets"))
        assertNull(other("tomorrow 2am tickets"))
        assertNull(other("tomorrow 2:00 tickets"))
        assertNull(other("at 5 tickets"))
        assertNull(other("5:30 tickets"))
    }

    /** What a tap on the question sets is what it said, even after midnight. */
    @Test
    fun exactWordsReadBackAsTheSameTime() {
        val at = LocalDateTime.of(2026, 10, 18, 2, 0)
        assertEquals("2026-10-18 02:00 2 tickets", TimeSpec.exactWords(at, "2 tickets"))
        val tokens = TimeSpec.exactWords(at, "2 tickets").split(" ")
        val parsed = TimeSpec.parseWhen(tokens, now.withHour(23))!!
        assertEquals(at, parsed.at)
        assertEquals(listOf("2", "tickets"), tokens.drop(parsed.consumed))
    }

    @Test
    fun minutes() = assertEquals(TimeSpec.Parsed(now.plusMinutes(10), 1), parse("10m tea"))
    @Test
    fun hours() = assertEquals(now.plusHours(2), parse("2h call")?.at)
    @Test
    fun combined() = assertEquals(TimeSpec.Parsed(now.plusMinutes(90), 1), parse("1h30m stretch"))
    @Test
    fun inPrefix() = assertEquals(TimeSpec.Parsed(now.plusMinutes(5), 2), parse("in 5m x"))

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
    fun clockLaterToday() =
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 18, 30), 1), parse("18:30 gym"))

    @Test
    fun clockPassedMeansTomorrow() =
        assertEquals(LocalDateTime.of(2026, 10, 18, 9, 0), parse("9:00 x")?.at)

    @Test
    fun ampm() = assertEquals(LocalDateTime.of(2026, 10, 17, 18, 0), parse("6pm x")?.at)
    @Test
    fun atBareHour() =
        assertEquals(TimeSpec.Parsed(LocalDateTime.of(2026, 10, 17, 17, 0), 2), parse("at 17 x"))

    @Test
    fun tomorrowWithTime() = assertEquals(
        TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 9, 0), 2),
        parse("tomorrow 9:00 call mom")
    )

    @Test
    fun tomorrowAtTime() = assertEquals(
        TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 7, 15), 3),
        parse("tomorrow at 7:15 run")
    )

    @Test
    fun tomorrowDefaultsToNine() = assertEquals(
        TimeSpec.Parsed(LocalDateTime.of(2026, 10, 18, 9, 0), 1),
        parse("tomorrow call mom")
    )

    @Test
    fun weekday() = assertEquals(
        TimeSpec.Parsed(LocalDateTime.of(2026, 10, 23, 8, 0), 2),
        parse("fri 8am standup")
    )

    @Test
    fun sameWeekdayIsNextWeek() =
        assertEquals(LocalDateTime.of(2026, 10, 24, 9, 0), parse("saturday x")?.at)

    /** Today's own name, with a time still ahead today, is today. */
    @Test
    fun sameWeekdayLaterIsToday() =
        assertEquals(LocalDateTime.of(2026, 10, 17, 18, 0), parse("sat 18:00 x")?.at)

    @Test
    fun dates() {
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2026, 12, 3, 9, 0), 2),
            parse("dec 3 dentist")
        )
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2026, 12, 3, 10, 30), 3),
            parse("3 december 10:30 dentist")
        )
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2026, 12, 3, 10, 0), 5),
            parse("on dec 3rd at 10 dentist")
        )
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2027, 12, 3, 9, 0), 3),
            parse("dec 3 2027 dentist")
        )
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2027, 1, 5, 8, 0), 2),
            parse("2027-01-05 8am x")
        )
        // Gone this year: next year's.
        assertEquals(LocalDateTime.of(2027, 3, 14, 9, 0), parse("mar 14 x")?.at)
        // A bare number after a date is not an hour.
        assertEquals(
            TimeSpec.Parsed(LocalDateTime.of(2026, 12, 3, 9, 0), 2),
            parse("dec 3 2 tickets")
        )
        assertNull(parse("dec 3 2025 x"))
        assertNull(parse("feb 30 x"))
        assertNull(parse("may I ask"))
    }

    private fun every(s: String) = TimeSpec.parseRepeat(s.split(" "), now)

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

    /** 29 February is a yearly date, the 28th in other years. */
    @Test
    fun aYearlyReminderOnTheTwentyNinth() {
        assertEquals(
            TimeSpec.Repeating("year:02-29", LocalDateTime.of(2027, 2, 28, 9, 0), 4),
            every("every year feb 29 leap day")
        )
        assertEquals(
            TimeSpec.Repeating("year:02-29", LocalDateTime.of(2027, 2, 28, 9, 0), 4),
            every("every year 29 feb leap day")
        )
    }

    /** Meant as a date but not one: not today's date, with the date as the reminder's words. */
    @Test
    fun aYearlyDateThatCantBeIsRefused() {
        for (line in listOf(
            "every year feb 30 x",
            "every year 31 apr x",
            "every year mar 40 x",
            "every year mar 14 2027 x",
            "every year 2027-03-14 x"
        )) {
            assertNull(line, every(line))
        }
    }

    /** No date at all still means today's, every year. */
    @Test
    fun aYearlyReminderWithoutADateIsToday() {
        for (line in listOf("every year march madness", "every year may 5k run")) {
            val r = every(line)!!
            assertEquals(line, "year:10-17", r.rule)
            assertEquals(line, 2, r.consumed)
        }
    }

    @Test
    fun todayPassedIsRejected() = assertNull(parse("today 9:00 x"))
    @Test
    fun bareNumberIsNotATime() = assertNull(parse("2 tickets"))
    @Test
    fun wordsAreNotATime() = assertNull(parse("buy milk"))
    @Test
    fun empty() = assertNull(TimeSpec.parseWhen(emptyList(), now))

    @Test
    fun durations() {
        assertEquals(600L, TimeSpec.parseDuration("10m"))
        assertEquals(5400L, TimeSpec.parseDuration("1h30m"))
        assertEquals(90L, TimeSpec.parseDuration("90s"))
        assertEquals(86_400L, TimeSpec.parseDuration("1d"))
        assertEquals(1500L, TimeSpec.parseDuration("25", bareMinutes = true))
        assertNull(TimeSpec.parseDuration("25"))
        assertNull(TimeSpec.parseDuration("0m"))
        assertNull(TimeSpec.parseDuration("abc"))
    }

    @Test
    fun clocks() {
        assertEquals(LocalTime.of(0, 5), TimeSpec.parseClock("12:05am"))
        assertEquals(LocalTime.of(12, 0), TimeSpec.parseClock("12pm"))
        assertEquals(LocalTime.of(0, 0), TimeSpec.parseClock("12:00am"))
        assertEquals("a dot for the colon", LocalTime.of(7, 30), TimeSpec.parseClock("7.30"))
        assertEquals(LocalTime.of(7, 0), TimeSpec.parseClock("7", allowBareHour = true))
        assertNull(TimeSpec.parseClock("7"))
        assertNull(TimeSpec.parseClock("24:00"))
        assertNull(TimeSpec.parseClock("13pm"))
        assertNull(TimeSpec.parseClock("9:60"))
    }

    @Test
    fun formatting() {
        assertEquals("2h 10m", TimeSpec.formatDuration(7800))
        assertEquals("45s", TimeSpec.formatDuration(45))
        assertEquals("1d 1h", TimeSpec.formatDuration(90_000))
        assertEquals("5m", TimeSpec.formatDuration(300))
        assertEquals("30s", TimeSpec.formatDuration(30))
        assertEquals("2m", TimeSpec.formatDuration(120))
        assertEquals("1m 30s", TimeSpec.formatDuration(90))
        assertEquals("1h 30m", TimeSpec.formatDuration(5_400))
        assertEquals("2h", TimeSpec.formatDuration(7_200))
        // Past ten minutes the seconds don't matter, and past a day the minutes don't.
        assertEquals("12m", TimeSpec.formatDuration(750))
    }

    @Test
    fun refs() {
        val list = listOf(10L, 20L, 30L)
        assertEquals(20L, pickRef("2", list) { it })
        assertEquals(30L, pickRef("#30", list) { it })
        assertNull(pickRef("#2", list) { it })
        assertNull(pickRef("4", list) { it })
        assertNull(pickRef("x", list) { it })
    }

    @Test
    fun relativeSecondsOnlyForDurations() {
        assertEquals(7200L, TimeSpec.relativeSeconds(listOf("2h", "call")))
        assertEquals(600L, TimeSpec.relativeSeconds(listOf("in", "10m", "x")))
        assertNull(TimeSpec.relativeSeconds(listOf("18:30", "x")))
        assertNull(TimeSpec.relativeSeconds(listOf("at", "6pm")))
    }

    /** A number too big for a time is refused: not wrapped round to a few hours, not an error from Java. */
    @Test
    fun aHugeDurationIsRefused() {
        assertEquals(36_500L * 86_400, TimeSpec.parseDuration("36500d"))
        assertNull(TimeSpec.parseDuration("213503982334602d"))
        assertNull(TimeSpec.parseDuration("1000000000000d"))
        assertNull(TimeSpec.parseDuration("99999999999999999999m"))
        assertNull(TimeSpec.parseDuration("1d99999999999999h"))
        assertNull(TimeSpec.parseDuration("999999999999", bareMinutes = true))
        assertNull(parse("1000000000000d x"))
        assertNull(parse("in 213503982334602d x"))
    }

    /** A yearly rule is stored in plain digits, whatever the phone's language: it's read back later. */
    @Test
    fun aYearlyRuleIsInPlainDigits() {
        for (tag in listOf("fa", "ar", "bn")) {
            withDefaultLocale(Locale.forLanguageTag(tag)) {
                assertEquals(tag, "year:10-17", every("every year march madness")!!.rule)
                assertEquals(tag, "year:03-14", every("every year mar 14 birthday")!!.rule)
            }
        }
    }

    /** 29 February without a year is the next one there is, as any date without a year is the next it comes. */
    @Test
    fun leapDayIsTheNextOne() {
        assertEquals(LocalDateTime.of(2028, 2, 29, 9, 0), parse("feb 29 x")!!.at)
        assertEquals(LocalDateTime.of(2028, 2, 29, 18, 0), parse("29 feb at 18:00 x")!!.at)
        // In a leap year after it: the one four years on, not 28 February.
        val after = LocalDateTime.of(2028, 3, 1, 9, 0)
        assertEquals(
            LocalDateTime.of(2032, 2, 29, 9, 0),
            TimeSpec.parseWhen("feb 29 x".split(" "), after)!!.at
        )
        // With a year that has none: no date.
        assertNull(parse("feb 29 2027 x"))
        assertNull(parse("feb 30 x"))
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
