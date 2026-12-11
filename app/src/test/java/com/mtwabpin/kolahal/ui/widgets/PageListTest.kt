// LAST_UPDATED: [2026-12-12 Sat 01:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A list on a plugin's page is as tall as its rows, whatever its size ([pageListDp], [rowsDp]). */
class PageListTest {
    @Test
    fun rowsAreAsTallAsTheirHeightsAndTheGapsBetweenThem() {
        assertEquals(0, rowsDp(emptyList()))
        assertEquals(44, rowsDp(listOf(44)))
        // 12 rows of 44 dp with 2 between two: taller than a 4x4 card, which keeps no floor on a page.
        assertEquals(550, rowsDp(List(12) { 44 }))
        // Two rows of 32 dp: far less than a 4x2 card.
        assertEquals(66, rowsDp(List(2) { 32 }))
        assertEquals(44 + 2 + 64 + 2 + 32, rowsDp(listOf(44, 64, 32)))
    }

    @Test
    fun aListOnAPageIsLaidOutLargeAtAnyHeight() {
        // WidgetCard lays a page's list out at this height or more: the large layout, at a page's widths.
        assertEquals(WidgetSizes.Box.LARGE, WidgetSizes.box(296, LARGE_LAYOUT_DP))
        assertEquals(WidgetSizes.Box.WIDE, WidgetSizes.box(296, LARGE_LAYOUT_DP - 1))
        assertTrue(growsOnPage(WidgetSpec.Rows(WidgetBase(), items = emptyList())))
        assertFalse(growsOnPage(WidgetSpec.Stat(WidgetBase(), value = "1")))
        assertFalse(growsOnPage(null))
    }
}
