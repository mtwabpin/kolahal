// LAST_UPDATED: [2026-12-12 Sat 01:31]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

/** Sizes of script widgets: the height a size starts with, the smallest a widget may be, and which layout a box gets. Pure. */
object WidgetSizes {
    /** One row is as tall as one cell is wide, and at least this. */
    const val MIN_ROW_DP = 88

    /** A script widget is at least this many of the page's columns wide: one cell. */
    const val MIN_SPAN = 3
    const val MIN_HEIGHT_DP = 72

    /**
     * The height [size] starts with on a page [pageDp] wide (inside its margins).
     * - One row is as tall as one cell is wide ([WidgetLayout.widthDp] of 3 columns), and at least [MIN_ROW_DP].
     * - Rows have the gap between widgets ([WidgetLayout.GAP_DP]) between them, so two 1-row widgets
     *   beside one 2-row widget end at the same line.
     */
    fun heightDp(size: WidgetSize, pageDp: Int): Int {
        val row = maxOf(MIN_ROW_DP, WidgetLayout.widthDp(pageDp, MIN_SPAN))
        return size.rows * row + (size.rows - 1) * WidgetLayout.GAP_DP
    }

    /**
     * The height [size] has on a plugin's page, at any width: rows of [MIN_ROW_DP] with the gap
     * between them (88, 184 and 376 dp for 4x1, 4x2 and 4x4). On the widgets page a row is as tall
     * as a cell is wide ([heightDp]), which keeps a 1x1 square there; a page's card is never a cell
     * wide, and that rule would only make it taller as the window gets wider: a phone on its side
     * would draw a 4x2 card taller than the screen.
     */
    fun pageHeightDp(size: WidgetSize): Int = heightDp(size, 0)

    /** The layout a card draws: each kind has one for each. */
    enum class Box { SMALL, WIDE, LARGE }

    /** The layout for a box as measured. A card draws for the box it gets, not for the size it asked for. */
    fun box(widthDp: Int, heightDp: Int): Box = when {
        heightDp >= LARGE_DP -> Box.LARGE
        widthDp >= LARGE_DP -> Box.WIDE
        else -> Box.SMALL
    }

    private const val LARGE_DP = 150
}
