// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** A list on a plugin's page is as tall as its rows need, where its size holds fewer ([listCardDp]). */
class PageListTest {
    /** A 4x2 and a 4x4 card on a page 379 dp wide, and a large card's room around its rows. */
    private val wide = 88
    private val twoRows = 184
    private val fourRows = 376
    private val around = 58

    @Test
    fun twelveTapRowsMakeTheCardTallerThanItsSize() {
        // 12 rows of 44 dp with 2 between two: 550, and the room around them.
        assertEquals(608, listCardDp(fourRows, 12, 44, around, around, twoRows))
        assertEquals(608, listCardDp(twoRows, 12, 44, around, around, twoRows))
        // Every row fits in what is left for the rows: the list draws them all.
        assertEquals(12, WidgetWords.rowsShown(12, 608 - around, 44, 0, gapDp = 2))
    }

    @Test
    fun aListItsSizeHoldsKeepsItsSize() {
        // Three rows take 136 of the 318 a 4x4 card has for them.
        assertEquals(fourRows, listCardDp(fourRows, 3, 44, around, around, twoRows))
        // Exactly the room there is.
        assertEquals(twoRows, listCardDp(twoRows, 3, 40, twoRows - 3 * 42 + 2, around, twoRows))
        // One tap row in a wide card, with 24 dp around it.
        assertEquals(wide, listCardDp(wide, 1, 44, 24, around, twoRows))
    }

    @Test
    fun aWideCardThatGrowsDrawsTheLargeLayout() {
        // Two plain rows don't fit a 4x1 card: it takes at least a 4x2 card's height, which draws large.
        assertEquals(twoRows, listCardDp(wide, 2, 32, 28, around, twoRows))
        // A wide list with a lead draws no rows at its size.
        assertEquals(twoRows, listCardDp(wide, 1, 44, null, around, twoRows))
    }
}
