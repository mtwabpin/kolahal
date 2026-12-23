// LAST_UPDATED: [2026-12-23 Wed 23:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The line height of a text that gets smaller to fit ([fittedLineHeight]). */
class FittedLineHeightTest {
    /** At its largest size a text's lines are as far apart as its style says, and at 11 sp closer. */
    @Test
    fun itFollowsTheSize() {
        val height = fittedLineHeight(20.sp, 16.sp)
        assertTrue(height.isEm)
        assertEquals(20f, height.value * 16, 0.01f)
        assertEquals(13.75f, height.value * 11, 0.01f)
    }

    @Test
    fun linesDoNotTouch() {
        assertEquals(16f, fittedLineHeight(16.sp, 14.sp).value * 14, 0.01f)
        assertEquals(1.1f, fittedLineHeight(14.sp, 14.sp).value, 0.001f)
    }

    @Test
    fun aShareStaysAsItIs() {
        assertEquals(1.05.em, fittedLineHeight(1.05.em, 20.sp))
        assertEquals(TextUnit.Unspecified, fittedLineHeight(TextUnit.Unspecified, 20.sp))
    }
}
