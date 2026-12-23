// LAST_UPDATED: [2026-12-23 Wed 23:17]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which of a stat's smaller values are on one line ([SmallsFit]). */
class SmallsFitTest {
    private val weather = listOf("62%", "9 km/h", "UV 3")

    private fun line(parts: List<String>, room: Int) = SmallsFit.line(parts) { it.length <= room }

    /** "62% · 9…" was the line: now each value on it is whole. */
    @Test
    fun asManyAsFitWhole() {
        assertEquals("62% · 9 km/h · UV 3", line(weather, 30))
        assertEquals("62% · 9 km/h", line(weather, 12))
        assertEquals("62%", line(weather, 11))
    }

    @Test
    fun theFirstStaysWhereNoneFits() {
        assertEquals("62%", line(weather, 2))
        assertEquals("", line(emptyList(), 10))
    }
}
