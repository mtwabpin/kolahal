// LAST_UPDATED: [2026-12-12 Sat 01:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.ui.widgets.StatWide.Split
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a wide stat puts its smaller values ([StatWide]): always in the order the script gave them. */
class StatWideTest {
    /** A 4×1 card with three: two beside the value, in order, and the third under the label at the end. */
    @Test
    fun theSmallerValuesKeepTheirOrder() {
        assertEquals(Split(column = true, between = 2, inColumn = true), StatWide.split(350f, 3, label = true))
        // Room for all three beside the value: the label is alone in its column.
        assertEquals(Split(column = true, between = 3, inColumn = false), StatWide.split(400f, 3, label = true))
    }

    /** A 2×1 card: no room beside the value, so the first smaller value is under the label, as before. */
    @Test
    fun aNarrowCardHasTheFirstUnderTheLabel() {
        assertEquals(Split(column = true, between = 0, inColumn = true), StatWide.split(152f, 2, label = true))
        assertEquals(Split(column = true, between = 0, inColumn = false), StatWide.split(152f, 0, label = true))
    }

    @Test
    fun withoutALabelAndWithRoomThereIsNoColumn() {
        assertEquals(Split(column = false, between = 2, inColumn = false), StatWide.split(300f, 2, label = false))
        assertEquals(Split(column = true, between = 0, inColumn = true), StatWide.split(152f, 1, label = false))
    }

    /**
     * On a 360 dp phone a page's 4x1 stat has 296 dp for its content: one value beside the big one
     * and one under the label, so a third is left out, and the page gives the card the large layout.
     */
    @Test
    fun aPageFindsTheStatThatLeavesAValueOut() {
        fun stat(more: Int, target: String? = null, badge: String? = null) = WidgetSpec.Stat(
            WidgetBase(badge = badge), value = "42", label = "Unlocks today",
            more = (1..more).map { WidgetSpec.Small("$it", "value $it") }, target = target,
        )
        assertTrue(StatWide.leavesOut(stat(3), 296f, label = true))
        assertFalse(StatWide.leavesOut(stat(2), 296f, label = true))
        // From 400 dp all three fit beside the big one.
        assertFalse(StatWide.leavesOut(stat(3), 400f, label = true))
        // A target under the label takes the place of the value that would go there.
        assertTrue(StatWide.leavesOut(stat(2, target = "8,000"), 200f, label = true))
        assertFalse(StatWide.leavesOut(stat(0, target = "8,000"), 200f, label = true))
    }

    /** Under 150 dp there is no column: the values that fit go beside the value, the label under it. */
    @Test
    fun underTheColumnsWidthThereIsNoColumn() {
        assertEquals(Split(column = false, between = 0, inColumn = false), StatWide.split(140f, 3, label = true))
    }
}
