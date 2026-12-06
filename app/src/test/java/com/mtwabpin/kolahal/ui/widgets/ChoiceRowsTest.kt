// LAST_UPDATED: [2026-12-05 Sat 03:14]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows of a toolbar's choices in Arrange widgets ([choicesPerRow]): one row while every word fits,
 * else rows of the same count. And the page tabs' row over them ([pageTabsScroll]): shared while each
 * tab gets 48 dp, else it scrolls.
 */
class ChoiceRowsTest {
    private val gap = 2f

    /** Six looks in the toolbar's width at the usual font size: one row. */
    @Test
    fun oneRowWhileTheWidestWordFits() {
        assertEquals(6, choicesPerRow(6, widthDp = 379f, needDp = 40f, gapDp = gap))
        // Just fits: six buttons and five gaps.
        assertEquals(6, choicesPerRow(6, widthDp = 6 * 50f + 5 * gap, needDp = 50f, gapDp = gap))
        assertEquals(2, choicesPerRow(2, widthDp = 331f, needDp = 120f, gapDp = gap))
    }

    /** Where only five of six fit in a row, they are three and three, not five and one. */
    @Test
    fun rowsOfTheSameCount() {
        assertEquals(3, choicesPerRow(6, widthDp = 379f, needDp = 70f, gapDp = gap))
        assertEquals(3, choicesPerRow(6, widthDp = 6 * 50f + 5 * gap - 1f, needDp = 50f, gapDp = gap))
        // Four fit: still two rows of three.
        assertEquals(3, choicesPerRow(6, widthDp = 331f, needDp = 80f, gapDp = gap))
        // Two fit: three rows of two.
        assertEquals(2, choicesPerRow(6, widthDp = 331f, needDp = 120f, gapDp = gap))
    }

    /** A count that doesn't divide: the rows are as even as they can be, the last one shorter. */
    @Test
    fun aCountThatDoesNotDivide() {
        assertEquals(3, choicesPerRow(5, widthDp = 331f, needDp = 80f, gapDp = gap))
        assertEquals(4, choicesPerRow(7, widthDp = 379f, needDp = 70f, gapDp = gap))
    }

    /**
     * Short words don't make buttons under 48 dp: on a 360 dp phone (331 dp of toolbar) seven or eight
     * pages, whose names fit 40 dp, are two rows of four, not one row of 45 or 40 dp buttons.
     */
    @Test
    fun noButtonUnder48Dp() {
        assertEquals(4, choicesPerRow(7, widthDp = 331f, needDp = 40f, gapDp = gap))
        assertEquals(4, choicesPerRow(8, widthDp = 331f, needDp = 38f, gapDp = gap))
        // Just 48 dp each: one row.
        assertEquals(6, choicesPerRow(6, widthDp = 6 * 48f + 5 * gap, needDp = 30f, gapDp = gap))
        assertEquals(3, choicesPerRow(6, widthDp = 6 * 48f + 5 * gap - 1f, needDp = 30f, gapDp = gap))
        // Ten pages: two rows of five, as before.
        assertEquals(5, choicesPerRow(10, widthDp = 331f, needDp = 40f, gapDp = gap))
    }

    /** A word wider than the space has a row to itself, and one choice or none is one row. */
    @Test
    fun atLeastOneToARow() {
        assertEquals(1, choicesPerRow(3, widthDp = 100f, needDp = 400f, gapDp = gap))
        assertEquals(1, choicesPerRow(1, widthDp = 100f, needDp = 40f, gapDp = gap))
        assertEquals(1, choicesPerRow(0, widthDp = 100f, needDp = 40f, gapDp = gap))
    }

    /**
     * The page tabs share the width while each gets 48 dp, else they scroll: on a 360 dp phone (328 dp
     * of row, 268 dp beside a 58 dp +) five pages share it and six scroll; at ten, without +, they scroll.
     */
    @Test
    fun thePageTabsScrollOnceATabWouldBeUnder48Dp() {
        assertFalse(pageTabsScroll(268f, 5, gap))
        assertTrue(pageTabsScroll(268f, 6, gap))
        assertTrue(pageTabsScroll(328f, 10, gap))
        // Just 48 dp each: shared.
        assertFalse(pageTabsScroll(6 * MIN_TAB_DP + 5 * gap, 6, gap))
        assertTrue(pageTabsScroll(6 * MIN_TAB_DP + 5 * gap - 1f, 6, gap))
        assertFalse(pageTabsScroll(268f, 1, gap))
    }

    /** The row scrolls as little as shows the chosen tab whole, and not at all when it shows. */
    @Test
    fun theChosenTabIsBroughtIntoView() {
        // A view 300 px wide, scrolled to 100.
        assertEquals(100, tabScrollTarget(150..249, 100, 300))
        assertEquals(50, tabScrollTarget(50..149, 100, 300))
        assertEquals(450, tabScrollTarget(600..749, 100, 300))
    }
}
