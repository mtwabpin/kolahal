// LAST_UPDATED: [2026-12-21 Mon 13:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a closed row of a plugin's Stored data lays out of a value ([preview]): a long one only its start. */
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

    /** A character made of two UTF-16 units at the cut isn't split. */
    @Test
    fun theCutKeepsACharacterWhole() {
        val (drawn, shortened) = preview("a".repeat(PREVIEW_CHARS - 1) + "😀" + "more")
        assertTrue(shortened)
        assertEquals("a".repeat(PREVIEW_CHARS - 1) + "…", drawn)
    }
}
