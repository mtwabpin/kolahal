// LAST_UPDATED: [2026-12-12 Sat 08:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.ui.widgets.StatWide.Split
import com.mtwabpin.kolahal.ui.widgets.StatWide.Widths
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a wide stat puts its smaller values ([StatWide]): always in the order the script gave them, at their full width. */
class StatWideTest {
    /** A 4×1 card with three: two beside the value, in order, and the third under the label at the end. */
    @Test
    fun theSmallerValuesKeepTheirOrder() {
        val w = Widths(value = 80f, smalls = listOf(40f, 90f, 85f), lines = listOf(60f, 120f, 100f), label = 40f)
        assertEquals(Split(column = true, between = 2, inColumn = true, columnDp = 104f), StatWide.split(350f, w, label = true))
        // Room for all three beside the value: the label is alone in its column.
        assertEquals(3, StatWide.split(450f, w, label = true).between)
        assertFalse(StatWide.split(450f, w, label = true).inColumn)
    }

    /**
     * A value with a long change ("18.9M ↑ +200K, 30 days") keeps its width: the smaller values give
     * way, and the first one goes under the label, where its line fits.
     */
    @Test
    fun theValueNeverGivesWay() {
        val w = Widths(value = 213f, smalls = listOf(85f, 60f), lines = listOf(110f, 95f), label = 75f)
        val split = StatWide.split(347f, w, label = true)
        assertEquals(Split(column = true, between = 0, inColumn = true, columnDp = 122f), split)
        assertTrue(w.value + StatWide.GAP_DP + split.columnDp <= 347f)
    }

    /** A smaller value that doesn't fit whole is left out, never cut: here the second one, and the third with it. */
    @Test
    fun aValueThatDoesNotFitIsLeftOut() {
        val w = Widths(value = 100f, smalls = listOf(60f, 140f, 50f), lines = listOf(90f, 200f, 80f), label = 60f)
        val split = StatWide.split(347f, w, label = true)
        assertEquals(1, split.between)
        // Its line is wider than the column: it isn't under the label either.
        assertFalse(split.inColumn)
    }

    /** A 2×1 card: no room beside the value, so the first smaller value is under the label when its line fits. */
    @Test
    fun aNarrowCardHasTheFirstUnderTheLabel() {
        val w = Widths(value = 40f, smalls = listOf(50f, 50f), lines = listOf(70f, 70f), label = 50f)
        assertEquals(Split(column = true, between = 0, inColumn = true, columnDp = 76f), StatWide.split(152f, w, label = true))
        assertFalse(StatWide.split(152f, w.copy(lines = listOf(100f, 100f)), label = true).inColumn)
        assertEquals(Split(column = true, between = 0, inColumn = false, columnDp = 76f), StatWide.split(152f, Widths(40f, label = 50f), label = true))
    }

    @Test
    fun withoutALabelAndWithRoomThereIsNoColumn() {
        assertEquals(Split(column = false, between = 2, inColumn = false), StatWide.split(300f, Widths(80f, listOf(60f, 60f)), label = false))
        assertTrue(StatWide.split(152f, Widths(100f, listOf(60f)), label = false).column)
    }

    /** A page gives the card the large layout when its wide one leaves a value out. */
    @Test
    fun aPageFindsTheStatThatLeavesAValueOut() {
        fun stat(more: Int, target: String? = null) = WidgetSpec.Stat(
            WidgetBase(), value = "42", label = "Unlocks today",
            more = (1..more).map { WidgetSpec.Small("$it", "value $it") }, target = target,
        )
        fun widths(more: Int) = Widths(value = 40f, smalls = List(more) { 60f }, lines = List(more) { 70f }, label = 120f)
        assertTrue(StatWide.leavesOut(stat(3), widths(3), 296f, label = true))
        assertFalse(StatWide.leavesOut(stat(2), widths(2), 296f, label = true))
        assertFalse(StatWide.leavesOut(stat(3), widths(3), 400f, label = true))
        // A target under the label takes the place of the value that would go there.
        assertTrue(StatWide.leavesOut(stat(2, target = "8,000"), widths(2).copy(target = 60f), 200f, label = true))
        assertFalse(StatWide.leavesOut(stat(0, target = "8,000"), widths(0).copy(target = 60f), 200f, label = true))
    }

    /** In a large card on a page the smaller values keep their full width: those that don't fit go to the next row. */
    @Test
    fun aLargeCardOnAPageWrapsItsValues() {
        assertEquals(0, StatWide.rows(emptyList(), 300f))
        assertEquals(1, StatWide.rows(listOf(90f, 90f, 90f), 300f))
        assertEquals(2, StatWide.rows(listOf(120f, 120f, 120f), 300f))
        // One wider than the card still takes a row of its own.
        assertEquals(2, StatWide.rows(listOf(400f, 50f), 300f))
    }

    /** On a page there is no column: the label under the value keeps 120 dp of the row, and the smaller values take the rest. */
    @Test
    fun onAPageTheLabelUnderTheValueKeepsItsRoom() {
        val w = Widths(value = 60f, smalls = listOf(80f, 80f, 80f), label = 50f, under = 200f)
        assertEquals(Split(column = false, between = 2, inColumn = false), StatWide.split(347f, w, label = true, side = false))
        // A short label needs no more than the value.
        assertEquals(3, StatWide.split(347f, w.copy(under = 40f), label = true, side = false).between)
    }

    /** Under 150 dp there is no column: the values that fit go beside the value, the label under it. */
    @Test
    fun underTheColumnsWidthThereIsNoColumn() {
        assertEquals(Split(column = false, between = 0, inColumn = false), StatWide.split(140f, Widths(80f, listOf(60f, 60f, 60f)), label = true))
    }
}
