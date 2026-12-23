// LAST_UPDATED: [2026-12-23 Wed 23:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a countdown writes its moment where the room is small ([CountdownMoment]). */
class CountdownMomentTest {
    @Test
    fun theYearIsApartFromTheDay() {
        assertEquals("28 Jan" to "2027", CountdownMoment.parts("28 Jan 2027"))
        assertEquals("28 Jan" to null, CountdownMoment.parts("28 Jan"))
        assertEquals("17:25" to null, CountdownMoment.parts("17:25"))
        assertEquals("5:25 PM" to null, CountdownMoment.parts("5:25 PM"))
    }

    @Test
    fun aLabelThatNamesTheDaySaysIt() {
        assertTrue(CountdownMoment.said("to 28 January", "28 Jan 2027"))
        assertTrue(CountdownMoment.said("January 28th", "28 Jan"))
        assertTrue(CountdownMoment.said("28 de enero", "28 ene."))
        assertTrue(CountdownMoment.said("ends at 17:25", "17:25"))
    }

    @Test
    fun anotherLabelDoesNot() {
        assertFalse(CountdownMoment.said(null, "28 Jan"))
        assertFalse(CountdownMoment.said("", "28 Jan"))
        assertFalse(CountdownMoment.said("Winter tour", "28 Jan"))
        assertFalse(CountdownMoment.said("to 2 January", "28 Jan"))
        assertFalse(CountdownMoment.said("28 days, then January", "28 Jan"))
        assertFalse(CountdownMoment.said("ends at 7:25", "17:25"))
    }

    /** "28 Jan 20…" over "to 28 January" was the tile: now "28 Jan" over "2027". */
    @Test
    fun aSmallTileHasTheDayOnce() {
        assertEquals(CountdownMoment.Short("28 Jan", "2027"), CountdownMoment.short("28 Jan 2027", "to 28 January"))
        assertEquals(CountdownMoment.Short("28 Jan", null), CountdownMoment.short("28 Jan", "to 28 January"))
        assertEquals(CountdownMoment.Short("28 Jan", "2027 · Winter tour"), CountdownMoment.short("28 Jan 2027", "Winter tour"))
        assertEquals(CountdownMoment.Short("17:25", "Kickoff"), CountdownMoment.short("17:25", "Kickoff"))
        assertEquals(CountdownMoment.Short("28 Jan", null), CountdownMoment.short("28 Jan", null))
    }
}
