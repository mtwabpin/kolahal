// LAST_UPDATED: [2026-12-21 Mon 13:56]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The words a card and its `page.log` line share ([CardWords]): a value with its unit, a change's
 * arrow, and an agenda's days, which the card ([WidgetWords.agenda]) and the line both take from here.
 */
class CardWordsTest {
    private val london: ZoneId = ZoneId.of("Europe/London")

    /** A moment in December 2026 in London, in seconds. */
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, london).toEpochSecond()

    @Test
    fun aValueAndItsUnitAndAChangesArrow() {
        assertEquals("12 km", CardWords.joined("12", "km"))
        assertEquals("21°", CardWords.joined("21", "°"))
        assertEquals("68", CardWords.joined("68", null))
        assertEquals("↑", CardWords.arrow("up"))
        assertEquals("↓", CardWords.arrow("down"))
        assertEquals("→", CardWords.arrow("flat"))
        assertNull(CardWords.arrow("sideways"))
    }

    /**
     * An agenda's days from today, as many as it has: an event that ended is left out, one that goes
     * on from an earlier day is under today, all-day events come first, and the card lists the same.
     */
    @Test
    fun anAgendasDaysAreTheCardsDays() {
        val now = at(12, 15)
        val agenda = WidgetSpec.Agenda(
            WidgetBase(),
            listOf(
                WidgetSpec.Event("Gym", at(12, 18, 30)),
                WidgetSpec.Event("Lunch", at(12, 12), ends = at(12, 14)),
                WidgetSpec.Event("Trip", at(10, 9), ends = at(13, 18)),
                WidgetSpec.Event("Holiday", at(13, 0), ends = at(14, 0), allDay = true),
                WidgetSpec.Event("Dentist", at(13, 9)),
                WidgetSpec.Event("Far", at(20, 9)),
            ),
            days = 3,
        )
        val days = CardWords.agendaDays(agenda, now, london)
        assertEquals(listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13)), days.map { it.date })
        assertEquals(listOf(listOf("Trip", "Gym"), listOf("Holiday", "Dentist")), days.map { d -> d.events.map { it.title } })
        val card = WidgetWords.agenda(agenda, now, london, clock24 = true)
        assertEquals(days.map { it.date }, card.map { it.date })
        assertEquals(days.map { d -> d.events }, card.map { d -> d.lines.map { it.event } })
    }
}
