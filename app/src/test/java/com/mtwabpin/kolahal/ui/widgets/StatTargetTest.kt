// LAST_UPDATED: [2026-12-12 Sat 08:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.ui.widgets.StatWide.Split
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a stat's target goes, what its bar shows past it ([StatTarget]), and the room the target and a badge take in a wide card ([StatWide]). */
class StatTargetTest {
    @Test
    fun theTargetIsWrittenAfterOf() {
        assertEquals("of 8,000", StatTarget.words("8,000"))
    }

    /** A 4×1 card has the target after the value; a 2×1 one has no room there. */
    @Test
    fun aWideCardHasItAfterTheValueFromItsWidth() {
        assertTrue(StatTarget.afterValue(363f))
        assertFalse(StatTarget.afterValue(161f))
    }

    @Test
    fun aLargeCardHasItAfterTheValueWhenTheLineHoldsBoth() {
        assertTrue(StatTarget.fitsAfter(161f, 80f, 60f))
        // 120 + 4 + 60 is more than the line.
        assertFalse(StatTarget.fitsAfter(161f, 120f, 60f))
    }

    /** Only a stat with a target goes past 1, and the mark is where the target is on the full bar. */
    @Test
    fun pastTheTargetTheBarHasAMark() {
        assertTrue(StatTarget.over("8,000", 1.12f))
        assertFalse(StatTarget.over("8,000", 1f))
        assertFalse(StatTarget.over("8,000", 0.78f))
        assertFalse(StatTarget.over(null, 1.12f))
        assertFalse(StatTarget.over("8,000", null))
        assertEquals(0.5f, StatTarget.mark(2f), 0.001f)
        assertEquals(0.893f, StatTarget.mark(1.12f), 0.001f)
    }

    /** A target under the label takes the next smaller value's place, and needs the column even without a label. */
    @Test
    fun aTargetUnderTheLabelTakesTheNextValuesPlace() {
        val w = StatWide.Widths(value = 60f, smalls = listOf(50f, 50f), lines = listOf(60f, 60f), label = 50f, target = 60f)
        assertEquals(Split(column = true, between = 0, inColumn = false, columnDp = 80.5f), StatWide.split(161f, w, label = true, targetUnder = true))
        assertTrue(StatWide.split(161f, StatWide.Widths(60f, target = 60f), label = false, targetUnder = true).column)
    }

    /** A badge sits at the top of the end column, so the card has one even without a label. */
    @Test
    fun aBadgeKeepsTheColumn() {
        val w = StatWide.Widths(value = 80f, smalls = listOf(60f, 60f), lines = listOf(80f, 80f))
        assertEquals(Split(column = true, between = 2, inColumn = false, columnDp = 64f), StatWide.split(300f, w, label = false, badge = true))
        // Under 150 dp there is no column: the badge goes at the end of the value's line.
        assertEquals(Split(column = false, between = 0, inColumn = false), StatWide.split(140f, w, label = true, badge = true))
    }
}
