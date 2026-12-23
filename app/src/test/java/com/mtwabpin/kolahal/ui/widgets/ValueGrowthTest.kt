// LAST_UPDATED: [2026-12-23 Wed 23:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** How large a value gets in a card with room to spare ([ValueGrowth]). */
class ValueGrowthTest {
    @Test
    fun asLargeAsItFits() {
        assertEquals(57f, ValueGrowth.size(32f, 57f) { true }, 0f)
        assertEquals(45f, ValueGrowth.size(32f, 57f) { it <= 47f }, 0f)
    }

    /** A value that has no more room, and a theme whose value is large already, keep their size. */
    @Test
    fun neverUnderItsOwnSize() {
        assertEquals(32f, ValueGrowth.size(32f, 57f) { false }, 0f)
        assertEquals(32f, ValueGrowth.size(32f, 57f) { it <= 32f }, 0f)
        assertEquals(60f, ValueGrowth.size(60f, 57f) { true }, 0f)
    }
}
