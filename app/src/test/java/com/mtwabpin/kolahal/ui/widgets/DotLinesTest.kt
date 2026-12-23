// LAST_UPDATED: [2026-12-23 Wed 23:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where an empty card's detail breaks ([DotLines]). */
class DotLinesTest {
    private fun wrap(text: String, room: Int, lines: Int = 2) = DotLines.wrap(text, lines) { it.length <= room }

    /** "Next: IND v NZ · Sat" over "14:00" was the wrap: the day and its time stay together. */
    @Test
    fun breaksBetweenTheParts() {
        assertEquals("Next: IND v NZ\nSat 14:00", wrap("Next: IND v NZ · Sat 14:00", 22))
        assertEquals("a · b\nccc", wrap("a · b · ccc", 6))
    }

    @Test
    fun oneLineStaysAsItIs() {
        assertEquals("Next: IND v NZ · Sat 14:00", wrap("Next: IND v NZ · Sat 14:00", 26))
        assertEquals("Next: IND v NZ · Sat 14:00", wrap("Next: IND v NZ · Sat 14:00", 22, lines = 1))
        assertEquals("Tap + to add one", wrap("Tap + to add one", 8))
    }

    @Test
    fun wrapsAsAnyTextWhereThePartsDontFit() {
        assertEquals("a long part · b", wrap("a long part · b", 6))
        assertEquals("Next: India v Australia · Sat\u00A014:00", wrap("Next: India v Australia · Sat 14:00", 20))
        assertEquals("aaaa · bbbb · cccc", wrap("aaaa · bbbb · cccc", 5))
    }
}
