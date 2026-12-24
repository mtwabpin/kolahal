// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** Questions about a day: `date 14 march`, `days until christmas`. */
class DayPhraseTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    // Wednesday.
    private val today = LocalDate.of(2026, 12, 23)

    private fun date(s: String) = DayPhrase.date(s.split(" "), today, Locale.UK)
    private fun ask(s: String) = DayPhrase.question(s, today, Locale.UK)
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    @Test
    fun aDayIsItsWeekdayAndHowFarAwayItIs() {
        assertEquals(DayPhrase.Answer("Sun 14 Mar 2027", "In 81 days (11 weeks 4 days), week 10", day(2027, 3, 14)), date("14 march"))
        assertEquals(DayPhrase.Answer("Fri 25 Dec", "In 2 days, week 52", day(2026, 12, 25)), date("fri"))
        assertEquals(day(2027, 1, 1), date("next fri")?.day)
        assertEquals(day(2027, 1, 13), date("in 3 weeks")?.day)
        assertEquals(day(2027, 1, 13), date("3 weeks from now")?.day)
        assertEquals(DayPhrase.Answer("Thu 24 Sept", "90 days ago (12 weeks 6 days), week 39", day(2026, 9, 24)), date("90 days ago"))
        assertEquals("Today, week 52", date("today")?.label)
        assertEquals("Tomorrow, week 52", date("tomorrow")?.label)
        assertEquals("Yesterday, week 52", date("yesterday")?.label)
        assertEquals(day(2026, 12, 18), date("last fri")?.day)
        assertEquals(day(2020, 2, 29), date("2020-02-29")?.day)
    }

    @Test
    fun daysUntilAndSince() {
        assertEquals(DayPhrase.Answer("81 days", "Until Sunday 14 March 2027", day(2027, 3, 14)), date("until 14 march"))
        assertEquals(DayPhrase.Answer("20 days", "Since Thursday 3 December 2026", day(2026, 12, 3)), date("since 3 dec"))
        assertEquals("the last 14 March", day(2026, 3, 14), date("since 14 march")?.day)
        assertEquals(day(2026, 12, 18), date("since fri")?.day)
        assertEquals("Since Wednesday 1 January 2020", date("until 1 jan 2020")?.label)
        assertEquals("2,548 days", date("until 1 jan 2020")?.value)
    }

    @Test
    fun fromOneDayToAnother() {
        assertEquals(
            DayPhrase.Answer("73 days", "Friday 1 January 2027 to Monday 15 March 2027", null),
            date("1 jan to 15 march"),
        )
        // Over the end of the year.
        assertEquals("7 days", date("from 28 dec to 4 jan")?.value)
        assertEquals("30 days", date("between 2026-06-01 and 2026-07-01")?.value)
    }

    @Test
    fun namedDays() {
        assertEquals(day(2026, 12, 25), date("christmas")?.day)
        assertEquals(day(2026, 12, 31), date("new year's eve")?.day)
        assertEquals(day(2027, 1, 1), date("until new year")?.day)
        assertEquals(day(2027, 2, 14), date("Valentine’s Day")?.day)
        assertEquals(day(2025, 12, 25), date("since christmas")?.day)
    }

    @Test
    fun questionsInWords() {
        assertEquals("81 days", ask("days until 14 march")?.value)
        assertEquals("2 days", ask("how many days until christmas?")?.value)
        assertEquals("2 days", ask("How long until Christmas")?.value)
        assertEquals("11 weeks 4 days", ask("weeks until 14 march")?.value)
        assertEquals("20 days", ask("days since 3 dec")?.value)
        assertEquals("Sun 14 Mar 2027", ask("what day is 14 march")?.value)
        assertEquals("Fri 25 Dec", ask("when is christmas")?.value)
        assertEquals("Sat 1 Jan 2000", ask("what day was 2000-01-01")?.value)
    }

    @Test
    fun wordsThatAskAboutNoDay() {
        for (line in listOf("tokyo", "new york", "utc", "+5:30", "14:00", "nowhere", "until", "to do", "14", "in 2 hours")) {
            assertNull(line, date(line))
        }
        for (line in listOf("days", "days gone", "what day", "days until dawn", "when is dinner", "14 march", "")) {
            assertNull(line, ask(line))
        }
    }
}
