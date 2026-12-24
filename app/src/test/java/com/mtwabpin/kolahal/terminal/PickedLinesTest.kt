// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which lines are picked after a tap, and what a delete of them says ([PickedLines]). */
class PickedLinesTest {
    @Test
    fun aTapPicksALineAndASecondLetsItGo() {
        val two = PickedLines.toggled(setOf(1L), 2L)!!
        assertEquals(setOf(1L, 2L), two)
        assertEquals(setOf(2L), PickedLines.toggled(two, 1L))
    }

    @Test
    fun lettingTheLastOneGoEndsIt() = assertNull(PickedLines.toggled(setOf(1L), 1L))

    @Test
    fun aDeleteSaysHowMany() {
        assertEquals("Line deleted", PickedLines.deletedText(1))
        assertEquals("3 lines deleted", PickedLines.deletedText(3))
    }
}
