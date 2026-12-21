// LAST_UPDATED: [2026-12-21 Mon 22:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** Bold's lines under its first row keep their details where the details cost no line. */
class BoldLinesTest {
    private fun rows(n: Int, detail: Boolean = true) = List(n) { detail }

    @Test
    fun aFourByTwoKeepsBothLinesAndTheirDetails() {
        // 89 dp under the first row: two lines of 44, with or without details.
        assertEquals(2 to true, boldLines(rows(2), 89, 44, 44, 20, moreLine = false))
    }

    @Test
    fun rowsWithoutDetailsStayOneLine() {
        assertEquals(2 to false, boldLines(rows(2, detail = false), 89, 44, 44, 20, moreLine = false))
        // Only a row that is left out has one: the shown lines stay one line.
        assertEquals(2 to false, boldLines(listOf(false, false, true), 89, 44, 44, 20, moreLine = false))
    }

    @Test
    fun detailsGiveWayWhenTheyWouldCostALine() {
        // At a larger font a line with its detail is 52 dp: only one would fit, so both stay one line.
        assertEquals(2 to false, boldLines(rows(2), 89, 44, 52, 20, moreLine = false))
    }

    @Test
    fun namelessLinesKeepTheirShorterRowsFirst() {
        // With the name hidden the lines may be 34 dp: three fit in 117, but only two with details.
        assertEquals(3 to false, boldLines(rows(3), 117, 34, 44, 20, moreLine = true))
        // With "+3 more" under them, two fit either way.
        assertEquals(2 to true, boldLines(rows(4), 117, 34, 44, 20, moreLine = true))
    }

    @Test
    fun noLinesNoDetails() {
        assertEquals(0 to false, boldLines(rows(2), 30, 44, 44, 20, moreLine = false))
    }
}
