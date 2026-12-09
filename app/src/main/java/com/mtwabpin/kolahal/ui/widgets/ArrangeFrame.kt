// LAST_UPDATED: [2026-12-09 Wed 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

/**
 * The frame of Arrange widgets: the page being arranged, scaled down, with the pages before and after
 * it at its sides ([WidgetsScreen]). Pure, so it can be unit tested; sizes are in pixels unless named
 * in dp.
 */
internal object ArrangeFrame {
    /** The largest the frame is, as a part of home's page, so the pages beside it show. */
    const val MAX_SCALE = 0.78f

    /** The smallest it gets, on a screen too small for the rest. */
    const val MIN_SCALE = 0.2f

    /**
     * The room under the frame, in dp, above the navigation bar. It holds the page's name, the notes
     * and the bottom bar, or a chosen widget's toolbar in their place: the toolbar of one of Kolahal's
     * own widgets is the tallest, at the usual font size. So the frame stays where it is when a
     * widget is chosen; a taller toolbar scrolls.
     */
    const val ROOM_DP = 232

    /** The room above the frame, under the status bar, in dp. */
    const val TOP_DP = 8

    /** The space between two pages, in dp. */
    const val GAP_DP = 12

    /** The least of each page beside the frame that shows, in dp. */
    const val PEEK_DP = 24

    /** The corners of the frame and of the pages beside it, in dp. */
    const val CORNER_DP = 20

    /**
     * How much the frame shows home's page ([pageWidth] by [pageHeight]) scaled down, on a screen
     * [width] by [height]: [top] is the room above it, [bottom] the room under it, and [side] the room
     * at each side for the pages beside it. The largest scale that fits all of them, at most
     * [MAX_SCALE] and at least [MIN_SCALE]. The frame keeps the page's shape.
     */
    fun scale(width: Float, height: Float, pageWidth: Float, pageHeight: Float, top: Float, bottom: Float, side: Float): Float {
        if (pageWidth <= 0f || pageHeight <= 0f) return MAX_SCALE
        val byWidth = (width - 2 * side) / pageWidth
        val byHeight = (height - top - bottom) / pageHeight
        return minOf(MAX_SCALE, byWidth, byHeight).coerceAtLeast(MIN_SCALE)
    }

    /**
     * How many pixels of the page make [screenPx] on the screen at [scale]: a handle's touch target
     * stays 48 dp on the screen.
     */
    fun pagePx(screenPx: Float, scale: Float): Float = screenPx / scale.coerceAtLeast(MIN_SCALE)

    /**
     * Which page beside the frame a held widget is over, with the finger at [x], [y] in the window and
     * the frame from [left] to [right] and from [top] to [bottom] there: -1 the page before, 1 the page
     * after, 0 neither (over the frame, or above or below it). [rtl]: the pages run from the right, so
     * the page before is on the right.
     */
    fun dropStep(x: Float, y: Float, left: Float, top: Float, right: Float, bottom: Float, rtl: Boolean): Int {
        if (y < top || y > bottom) return 0
        val toStart = if (rtl) 1 else -1
        return when {
            x < left -> toStart
            x > right -> -toStart
            else -> 0
        }
    }

    /**
     * The page a held widget is dropped on: [step] ([dropStep]) from the page at [current], when that
     * is one of [count] pages. Null for none: the frame itself, or past the first or the last page.
     */
    fun dropPage(current: Int, step: Int, count: Int): Int? =
        if (step == 0) null else (current + step).takeIf { it in 0 until count }
}
