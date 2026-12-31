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
        assertEquals("Deleted line", PickedLines.deletedText(1))
        assertEquals("Deleted 3 lines", PickedLines.deletedText(3))
    }
}
