// LAST_UPDATED: [2026-12-23 Wed 23:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where an agenda says "+3 more" ([AgendaMore]). */
class AgendaMoreTest {
    /** A 4x1 card holds one event with its day's heading: "+2 more" ends the heading, as there is no line for it. */
    @Test
    fun aLowCardSaysItInTheHeading() {
        assertEquals(AgendaMore.Shown(1, true), AgendaMore.shown(listOf(1, 2), 56, 0, 44, 20, headingFits = true))
        assertEquals(AgendaMore.Shown(1, false), AgendaMore.shown(listOf(1, 2), 56, 0, 44, 20, headingFits = false))
    }

    /** The line under the events would leave an event out: the heading says it, and the event shows. */
    @Test
    fun theLineNeverCostsAnEvent() {
        assertEquals(AgendaMore.Shown(3, true), AgendaMore.shown(listOf(4), 136, 0, 44, 20, headingFits = true))
        assertEquals(AgendaMore.Shown(2, false), AgendaMore.shown(listOf(4), 136, 0, 44, 20, headingFits = false))
    }

    @Test
    fun theLineStaysWhereItHasRoom() {
        assertEquals(AgendaMore.Shown(3, false), AgendaMore.shown(listOf(4), 156, 0, 44, 20, headingFits = true))
        assertEquals(AgendaMore.Shown(4, false), AgendaMore.shown(listOf(4), 176, 0, 44, 20, headingFits = true))
    }

    @Test
    fun aDatedAgendaSaysItUnderItsEventsOrAtTheirEnd() {
        assertEquals(AgendaMore.Place.NONE, AgendaMore.place(0, 40, 18, wide = true))
        assertEquals(AgendaMore.Place.LINE, AgendaMore.place(2, 18, 18, wide = false))
        assertEquals(AgendaMore.Place.END, AgendaMore.place(2, 10, 18, wide = true))
        assertEquals(AgendaMore.Place.NONE, AgendaMore.place(2, 10, 18, wide = false))
    }
}
