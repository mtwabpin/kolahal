// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a row of a plugin's Stored data lays out of a value, closed ([preview]) and open ([opened]): a long one only its start. */
class PluginDataPreviewTest {
    @Test
    fun aShortValueIsDrawnWhole() {
        assertEquals("on" to false, preview("on"))
        val edge = "x".repeat(PREVIEW_CHARS)
        assertEquals(edge to false, preview(edge))
    }

    @Test
    fun aLongValueIsDrawnAsItsStartWithAnEllipsis() {
        val (drawn, shortened) = preview("y".repeat(PREVIEW_CHARS) + "the end")
        assertTrue(shortened)
        assertEquals("y".repeat(PREVIEW_CHARS) + "…", drawn)
        assertFalse("the end" in drawn)
    }

    @Test
    fun anOpenRowDrawsAValueWholeUpToItsLimits() {
        val chars = "x".repeat(OPEN_CHARS)
        assertEquals(chars to false, opened(chars))
        assertEquals(chars to true, opened(chars + "y"))
        val lines = List(OPEN_LINES) { "a" }.joinToString("\n")
        assertEquals(lines to false, opened(lines))
        assertEquals(lines to true, opened(lines + "\nb"))
        assertEquals("The first 20,000 of 800,001 characters", openedNote(20_000, 800_001))
    }

    /** A character made of two UTF-16 units at the cut isn't split. */
    @Test
    fun theCutKeepsACharacterWhole() {
        val (drawn, shortened) = preview("a".repeat(PREVIEW_CHARS - 1) + "😀" + "more")
        assertTrue(shortened)
        assertEquals("a".repeat(PREVIEW_CHARS - 1) + "…", drawn)
    }
}
