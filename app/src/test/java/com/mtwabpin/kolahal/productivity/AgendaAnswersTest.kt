// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** What `Agenda` reads with Lab's Answers ([Lab.Feature.ANSWERS]). AgendaTest has what it reads without. */
class AgendaAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private val today = LocalDate.of(2026, 10, 17)

    // ---- shown: what the Agenda card and a script's calendar.events both show ----

    /** The days the words after `agenda` ask for. */
    @Test
    fun theDaysAskedFor() {
        // Wednesday.
        val today = LocalDate.of(2026, 12, 23)
        fun of(line: String) = Agenda.daysOf(line.split(' ').filter { it.isNotEmpty() }, today, 3)
        assertEquals(today to 3, of(""))
        assertEquals(today to 1, of("1"))
        assertEquals(today to 31, of("90"))
        assertEquals(today to 7, of("next 7 days"))
        assertEquals(today to 1, of("today"))
        assertEquals(today.plusDays(1) to 1, of("tomorrow"))
        assertEquals(LocalDate.of(2026, 12, 25) to 1, of("Fri"))
        assertEquals(LocalDate.of(2027, 3, 14) to 1, of("14 march"))
        assertEquals(today to 7, of("week"))
        assertEquals(LocalDate.of(2026, 12, 28) to 7, of("next week"))
        assertEquals(LocalDate.of(2026, 12, 26) to 2, of("weekend"))
        assertEquals("what is left of it", LocalDate.of(2026, 12, 27) to 1, Agenda.daysOf(listOf("weekend"), LocalDate.of(2026, 12, 27), 3))
        for (line in listOf("milk", "14:00", "tomorrow 9:00", "fri milk")) assertEquals(line, null, of(line))
    }
}
