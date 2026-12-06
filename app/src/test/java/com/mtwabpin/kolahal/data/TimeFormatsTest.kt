// LAST_UPDATED: [2026-12-03 Thu 23:44]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.withDefaultLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The clock and the day as every command, log line and worker writes them. */
class TimeFormatsTest {
    private val today = LocalDate.of(2026, 10, 20)
    private val evening = LocalDateTime.of(2026, 10, 20, 22, 40)
    private val morning = LocalDateTime.of(2026, 10, 20, 9, 5)

    @Test
    fun theClockFollowsThe24HourSetting() {
        assertEquals("22:40", TimeFormats.clockFormat(clock24 = true, Locale.US).format(evening))
        assertEquals("09:05", TimeFormats.clockFormat(clock24 = true, Locale.US).format(morning))
        assertEquals(
            "10:40 PM",
            TimeFormats.clockFormat(clock24 = false, Locale.US).format(evening)
        )
        assertEquals("9:05 AM", TimeFormats.clockFormat(clock24 = false, Locale.US).format(morning))
    }

    /** A feed item's age: now, minutes, hours, days, then the day, with the year only in another year. */
    @Test
    fun anAgeStepsFromMinutesToTheDay() {
        val utc = java.time.ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 12, 10, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun ago(minutes: Long) = TimeFormats.age(now - minutes * 60_000, now, utc, Locale.UK)
        assertEquals("now", ago(0))
        assertEquals("now", TimeFormats.age(now + 5 * 60_000, now, utc, Locale.UK))
        assertEquals("1 min", ago(1))
        assertEquals("12 min", ago(12))
        assertEquals("59 min", ago(59))
        assertEquals("1 h", ago(60))
        assertEquals("2 h", ago(150))
        assertEquals("23 h", ago(24 * 60 - 1))
        assertEquals("1 d", ago(24 * 60))
        assertEquals("3 d", ago(3 * 24 * 60 + 5))
        assertEquals("6 d", ago(7 * 24 * 60 - 1))
        assertEquals("3 Dec", ago(7 * 24 * 60))
        val lastYear = LocalDateTime.of(2025, 12, 3, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals("3 Dec 2025", TimeFormats.age(lastYear, now, utc, Locale.UK))
    }

    @Test
    fun theDayIsShort() {
        assertEquals("Tue 20 Oct", TimeFormats.dayFormat(Locale.UK).format(today))
        assertEquals("Tue 20 Oct", TimeFormats.dayFormat(Locale.UK).format(evening))
    }

    /** Workers and call lines use SimpleDateFormat, commands use java.time: one pattern, one text. */
    @Test
    fun bothKindsOfFormatterWriteTheSame() {
        val utc = TimeZone.getTimeZone("UTC")
        val at = Date(evening.toInstant(ZoneOffset.UTC).toEpochMilli())
        fun old(pattern: String) =
            SimpleDateFormat(pattern, Locale.US).apply { timeZone = utc }.format(at)
        assertEquals(
            TimeFormats.clockFormat(clock24 = true, Locale.US).format(evening),
            old(TimeFormats.clock(true))
        )
        assertEquals(
            TimeFormats.clockFormat(clock24 = false, Locale.US).format(evening),
            old(TimeFormats.clock(false))
        )
        assertEquals(TimeFormats.dayFormat(Locale.US).format(evening), old(TimeFormats.DAY))
        // A longer pattern built on the day, as a call line has it.
        assertEquals("Tue 20 Oct, ", old("${TimeFormats.DAY}, "))
    }

    @Test
    fun aNearDayGoesByItsName() {
        assertEquals("today", TimeFormats.dayLabel(today, today, Locale.UK))
        assertEquals("yesterday", TimeFormats.dayLabel(today.minusDays(1), today, Locale.UK))
        assertEquals("Sun 18 Oct", TimeFormats.dayLabel(today.minusDays(2), today, Locale.UK))
        // Only days gone by have a name: tomorrow is a day like any other.
        assertEquals("Wed 21 Oct", TimeFormats.dayLabel(today.plusDays(1), today, Locale.UK))
    }

    /** `unlocks` starts its rows with a capital. Only the two words change: a day stays as its language writes it. */
    @Test
    fun aCapitalIsForTheTwoWordsOnly() {
        assertEquals("Today", TimeFormats.dayLabel(today, today, Locale.UK, capital = true))
        assertEquals(
            "Yesterday",
            TimeFormats.dayLabel(today.minusDays(1), today, Locale.UK, capital = true)
        )
        assertEquals(
            "Sun 18 Oct",
            TimeFormats.dayLabel(today.minusDays(2), today, Locale.UK, capital = true)
        )
        // French writes days and months in small letters.
        val french = TimeFormats.dayLabel(today.minusDays(2), today, Locale.FRANCE, capital = true)
        assertEquals(TimeFormats.dayFormat(Locale.FRANCE).format(today.minusDays(2)), french)
        assertTrue(french, french.first().isLowerCase())
    }

    /** With no locale given, the phone's language now is used, not the one at start-up. */
    @Test
    fun theLanguageIsReadWhenTheTextIsWritten() {
        val day = today.minusDays(2)
        withDefaultLocale(Locale.UK) {
            assertEquals("Sun 18 Oct", TimeFormats.dayLabel(day, today))
            assertEquals("Sun 18 Oct", TimeFormats.dayFormat().format(day))
        }
        withDefaultLocale(Locale.GERMANY) {
            assertEquals(
                TimeFormats.dayFormat(Locale.GERMANY).format(day),
                TimeFormats.dayLabel(day, today)
            )
            assertEquals(
                TimeFormats.clockFormat(false, Locale.GERMANY).format(evening),
                TimeFormats.clockFormat(false).format(evening)
            )
        }
    }

    /** When something is due: the time today, "tomorrow" (or "Tomorrow" at a line's start), the day this year, the day and year in another. */
    @Test
    fun whenSomethingIsDue() {
        val zone = ZoneOffset.UTC
        fun ms(y: Int, m: Int, d: Int, h: Int) =
            LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()

        val now = ms(2026, 12, 30, 10)
        assertEquals(
            "18:00",
            TimeFormats.whenLabel(
                ms(2026, 12, 30, 18),
                now,
                zone,
                clock24 = true,
                locale = Locale.US
            )
        )
        assertEquals(
            "tomorrow 09:00",
            TimeFormats.whenLabel(
                ms(2026, 12, 31, 9),
                now,
                zone,
                clock24 = true,
                locale = Locale.US
            )
        )
        assertEquals(
            "Tomorrow 09:00",
            TimeFormats.whenLabel(
                ms(2026, 12, 31, 9),
                now,
                zone,
                clock24 = true,
                locale = Locale.US,
                capital = true
            )
        )
        assertEquals(
            "Mon 28 Dec 08:00",
            TimeFormats.whenLabel(
                ms(2026, 12, 28, 8),
                now,
                zone,
                clock24 = true,
                locale = Locale.US
            )
        )
        // In another year, the year too: a reminder a year ahead must not read as this year.
        assertEquals(
            "Sat 2 Jan 2027 08:00",
            TimeFormats.whenLabel(ms(2027, 1, 2, 8), now, zone, clock24 = true, locale = Locale.US)
        )
        assertEquals("h:mm", TimeFormats.lineClock(false))
    }
}
