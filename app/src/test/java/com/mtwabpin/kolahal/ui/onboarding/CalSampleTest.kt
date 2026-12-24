// LAST_UPDATED: [2026-12-24 Thu 20:35]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.onboarding

import com.mtwabpin.kolahal.terminal.MonthCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** The tour's sample of `cal` ([calSample]) is a part of what the command prints, in the phone's language and region. */
class CalSampleTest {
    private val christmas = LocalDate.of(2026, 12, 24)

    @Test
    fun theWeekStartsAsTheRegionHasIt() {
        assertEquals(listOf("Mo Tu We Th Fr Sa Su", "21 22 23 24 25 26 27"), calSample(christmas, Locale.UK).drop(1))
        assertEquals(listOf("Su Mo Tu We Th Fr Sa", "20 21 22 23 24 25 26"), calSample(christmas, Locale.US).drop(1))
    }

    @Test
    fun theNamesAreInThePhonesLanguage() {
        val (month, days, _) = calSample(christmas, Locale.GERMANY)
        assertEquals("Dezember 2026", month.trim())
        assertEquals("Mo Di Mi Do Fr Sa So", days)
    }

    /** Every day of two years, in several regions: the lines are the command's own, and the week has the day. */
    @Test
    fun itIsWhatTheCommandPrints() {
        for (locale in listOf(Locale.UK, Locale.US, Locale.FRANCE, Locale.JAPAN, Locale.forLanguageTag("ar-EG"))) {
            for (i in 0L until 730L) {
                val day = LocalDate.of(2026, 1, 1).plusDays(i)
                val command = MonthCalendar.lines(YearMonth.from(day), day, locale)
                val sample = calSample(day, locale)
                assertEquals(command.take(2), sample.take(2))
                assertTrue("$locale $day: $sample", sample[2] in command.drop(2))
                assertTrue("$locale $day: $sample", "${day.dayOfMonth}" in sample[2].trim().split(Regex(" +")))
            }
        }
    }
}
