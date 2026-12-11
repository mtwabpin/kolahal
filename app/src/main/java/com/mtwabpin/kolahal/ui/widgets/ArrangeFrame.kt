// LAST_UPDATED: [2026-12-11 Fri 13:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.geometry.Offset
import com.mtwabpin.kolahal.data.HomeEntry
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import kotlin.math.abs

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
     * How the pager of Arrange widgets is drawn while home's page zooms out into the frame, or back:
     * [scale] on both axes from the pager's top left corner, then moved by [x] and [y] pixels.
     */
    class Zoom(val scale: Float, val x: Float, val y: Float)

    /**
     * The pager's [Zoom] at [progress]: 0 is home's page, 1 the frame at rest. At rest the frame is
     * [left] pixels from the pager's left side and [top] pixels from the screen's top (the pager's
     * top), drawn at [scale] of home's page ([ArrangeFrame.scale]).
     * - At 0 the frame fills the screen, as home's page does: drawn 1 / [scale] as large, with its top
     *   left corner in the screen's. The pages beside it are off the screen then.
     * - At 1 nothing moves. In between, the frame's edges move in straight lines.
     * - Past 1 (a spring that overshoots) it goes on the same way; below 0 it stays as at 0, so the
     *   page is never drawn larger than home's.
     */
    fun zoom(progress: Float, left: Float, top: Float, scale: Float): Zoom {
        val p = progress.coerceAtLeast(0f)
        val from = 1f / scale.coerceAtLeast(MIN_SCALE)
        return Zoom(from + (1f - from) * p, -left * from * (1f - p), -top * (1f - p))
    }

    /**
     * How large Arrange widgets starts, opened from home another way than by a long-press on a widgets
     * page (the `widgets` command, a quick action, a log line's action): it zooms out from this into
     * place as it fades in over home ([overHomeScale]).
     */
    const val OVER_HOME_FROM = 1.08f

    /** How small home gets as Arrange widgets comes in over it ([homeScale]). */
    const val HOME_TO = 0.94f

    /** The part of the way in by which home has faded out ([homeAlpha]). */
    const val HOME_GONE = 0.6f

    /**
     * How large Arrange widgets is drawn, around the screen's middle, at [progress] of its way in over
     * home: 0 just opened ([OVER_HOME_FROM]), 1 at rest. Back to home, the same way back.
     */
    fun overHomeScale(progress: Float): Float = OVER_HOME_FROM + (1f - OVER_HOME_FROM) * progress.coerceIn(0f, 1f)

    /** How opaque Arrange widgets is at [progress] of its way in over home. */
    fun overHomeAlpha(progress: Float): Float = progress.coerceIn(0f, 1f)

    /**
     * How opaque home is under Arrange widgets at [progress] of its way in: gone by [HOME_GONE], so the
     * two are never seen half and half for long.
     */
    fun homeAlpha(progress: Float): Float = (1f - progress / HOME_GONE).coerceIn(0f, 1f)

    /** How large home is drawn under Arrange widgets at [progress] of its way in: it moves away, to [HOME_TO]. */
    fun homeScale(progress: Float): Float = 1f + (HOME_TO - 1f) * progress.coerceIn(0f, 1f)

    /** In [slots], the card that adds a page. */
    const val ADD = -1

    /**
     * The overview's pages from the left, as home's pager shows them ([HomeOrder.of] with `home.pages`'
     * ids [order], and [assistant]): each a page's index in [pages], or [ADD] for the card that adds
     * one, where that page would appear on home (a page that might be added, [WidgetPages.added]). With
     * the default order that is the far left, away from the log. No card with [WidgetPages.MAX] pages.
     * The pager lays them out as home's does: from the right in a right-to-left layout.
     */
    fun slots(order: List<String>, pages: List<WidgetPage>, assistant: Boolean): List<Int> {
        val all = WidgetPages.added(pages) ?: pages
        return HomeOrder.of(order, all, assistant).entries
            .filterIsInstance<HomeEntry.Widgets>()
            .map { if (it.index >= pages.size) ADD else it.index }
    }

    /**
     * The page a held widget is dropped on: the page's index at [step] ([dropStep]) from the slot
     * [current] of [slots]. Null for none: the frame itself, past the first or the last page, or the
     * card that adds a page.
     */
    fun dropPage(current: Int, step: Int, slots: List<Int>): Int? =
        if (step == 0) null else slots.getOrNull(current + step)?.takeIf { it != ADD }

    /** How long a held widget rests over a page beside the frame before the pager turns to it, in milliseconds. */
    const val TURN_MS = 600L

    /**
     * The slot of [slots] the pager turns to while a widget is held at [step] ([dropStep]) from the slot
     * [current]: the page beside the frame. Null for none: over the frame, past the first or the last page,
     * and over the card that adds a page ([ADD]), where a widget can't go.
     */
    fun turnSlot(current: Int, step: Int, slots: List<Int>): Int? =
        if (step == 0) null else (current + step).takeIf { slots.getOrNull(it)?.let { s -> s != ADD } == true }

    /**
     * How far a held widget has moved on the page in the frame, in the page's pixels: the finger from
     * [start] to [now] in the window, on a page drawn at [scale], and the page scrolled from [scrollFrom]
     * to [scroll] meanwhile. Every page in the frame shows at the same place, so it holds on a page the
     * pager turned to while the widget was held.
     */
    fun heldMove(start: Offset, now: Offset, scale: Float, scrollFrom: Int, scroll: Int): Offset =
        (now - start) / scale.coerceAtLeast(MIN_SCALE) + Offset(0f, (scroll - scrollFrom).toFloat())

    /**
     * How far the frame's page scrolls, in screen pixels, to show a chosen widget from [top] to [bottom]
     * in the frame from [shownTop] to [shownBottom]: none when it shows whole, or when it is taller than
     * the frame and fills it; otherwise the shorter way that brings an edge in, as Compose scrolls a list
     * to show something.
     */
    fun intoView(top: Float, bottom: Float, shownTop: Float, shownBottom: Float): Float {
        val above = top - shownTop
        val below = bottom - shownBottom
        return when {
            above >= 0f && below <= 0f -> 0f
            above < 0f && below > 0f -> 0f
            abs(above) < abs(below) -> above
            else -> below
        }
    }
}
