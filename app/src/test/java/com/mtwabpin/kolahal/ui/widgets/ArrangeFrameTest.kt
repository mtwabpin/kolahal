// LAST_UPDATED: [2026-12-11 Fri 13:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.geometry.Offset
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import org.junit.Assert.assertEquals
import org.junit.Test

/** The frame of Arrange widgets ([ArrangeFrame]): how small it draws home's page, and a handle's touch target. */
class ArrangeFrameTest {
    /**
     * On a tall phone the room under the frame decides: the frame is as tall as is left between the
     * room above and the room below, and keeps the page's shape. Px of a 2.625 density phone, 1080 by 2400.
     */
    @Test
    fun aTallPhoneIsLimitedByTheRoomUnderTheFrame() {
        val top = 24f * 2.625f + 8f * 2.625f
        val bottom = (ArrangeFrame.ROOM_DP + 24) * 2.625f
        val s = ArrangeFrame.scale(1080f, 2400f, 1080f, 2400f, top, bottom, 36f * 2.625f)
        assertEquals((2400f - top - bottom) / 2400f, s, 0.0001f)
        // The frame and the room under it fill the screen's height, never more.
        assertEquals(2400f - bottom, top + 2400f * s, 0.01f)
    }

    /** On a short wide screen the pages at the sides decide; nothing is ever larger than [ArrangeFrame.MAX_SCALE]. */
    @Test
    fun theSidesAndTheMostLimitIt() {
        // Room for the sides only: (1000 - 2 * 300) / 1000.
        assertEquals(0.4f, ArrangeFrame.scale(1000f, 5000f, 1000f, 1000f, 0f, 0f, 300f), 0.0001f)
        // Room for everything: the most.
        assertEquals(ArrangeFrame.MAX_SCALE, ArrangeFrame.scale(1000f, 5000f, 1000f, 1000f, 10f, 10f, 10f), 0f)
    }

    /**
     * Over home: Arrange starts a little larger and clear, and ends as laid out; home starts whole and has
     * faded out before Arrange settles, a little smaller. Past either end nothing goes further.
     */
    @Test
    fun overHomeArrangeZoomsOutAndHomeFades() {
        assertEquals(ArrangeFrame.OVER_HOME_FROM, ArrangeFrame.overHomeScale(0f), 0f)
        assertEquals(1f, ArrangeFrame.overHomeScale(1f), 0.0001f)
        assertEquals(0f, ArrangeFrame.overHomeAlpha(0f), 0f)
        assertEquals(1f, ArrangeFrame.overHomeAlpha(1.2f), 0f)
        assertEquals(1f, ArrangeFrame.homeAlpha(0f), 0f)
        assertEquals(0.5f, ArrangeFrame.homeAlpha(ArrangeFrame.HOME_GONE / 2), 0.0001f)
        assertEquals(0f, ArrangeFrame.homeAlpha(ArrangeFrame.HOME_GONE), 0f)
        assertEquals(1f, ArrangeFrame.homeScale(-0.1f), 0f)
        assertEquals(ArrangeFrame.HOME_TO, ArrangeFrame.homeScale(1f), 0.0001f)
    }

    /** A screen too small for the room keeps a frame that can still be seen; a page not measured yet gets the most. */
    @Test
    fun theLeastAndAPageNotMeasured() {
        assertEquals(ArrangeFrame.MIN_SCALE, ArrangeFrame.scale(100f, 100f, 1000f, 2000f, 80f, 80f, 10f), 0f)
        assertEquals(ArrangeFrame.MAX_SCALE, ArrangeFrame.scale(100f, 100f, 0f, 0f, 0f, 0f, 0f), 0f)
    }

    /** A handle's 48 dp on the screen is more of the page the smaller it is drawn. */
    @Test
    fun aTouchTargetStaysTheSameOnTheScreen() {
        assertEquals(200f, ArrangeFrame.pagePx(126f, 0.63f), 0.001f)
        assertEquals(126f, ArrangeFrame.pagePx(126f, 1f), 0f)
        // Never divided by less than the smallest scale.
        assertEquals(126f / ArrangeFrame.MIN_SCALE, ArrangeFrame.pagePx(126f, 0f), 0.001f)
    }

    /**
     * A held widget over a page at the frame's side drops on it: the page before on the left, the one
     * after on the right, the other way round right to left. Over the frame, above or below it: none.
     */
    @Test
    fun aDropOnThePageAtTheSide() {
        // The frame from 100 to 900 across, 200 to 1800 down.
        fun step(x: Float, y: Float, rtl: Boolean = false) = ArrangeFrame.dropStep(x, y, 100f, 200f, 900f, 1800f, rtl)
        assertEquals(-1, step(50f, 1000f))
        assertEquals(1, step(950f, 1000f))
        assertEquals(0, step(500f, 1000f))
        assertEquals(0, step(100f, 1000f))
        assertEquals("under the frame: the Remove target and the bar", 0, step(50f, 1900f))
        assertEquals(0, step(950f, 100f))
        assertEquals(1, step(50f, 1000f, rtl = true))
        assertEquals(-1, step(950f, 1000f, rtl = true))
    }

    private val add = ArrangeFrame.ADD
    private fun pages(n: Int) = (1..n).map { if (it == 1) WidgetPage("panel") else WidgetPage("panel:$it") }

    /**
     * The default order, as home's: the log on the right, page 1 left of it and the others further out.
     * The card that adds a page is where the next page would be, the far left; none with ten pages.
     */
    @Test
    fun theDefaultOrderRunsAsHomes() {
        assertEquals(listOf(add, 0), ArrangeFrame.slots(emptyList(), pages(1), assistant = false))
        assertEquals(listOf(add, 2, 1, 0), ArrangeFrame.slots(emptyList(), pages(3), assistant = false))
        assertEquals("the Assistant is no widgets page", listOf(add, 2, 1, 0), ArrangeFrame.slots(emptyList(), pages(3), assistant = true))
        assertEquals((9 downTo 0).toList(), ArrangeFrame.slots(emptyList(), pages(WidgetPages.MAX), assistant = false))
    }

    /** With home.pages, its order; the card goes where home would put a page not listed, beyond its neighbor. */
    @Test
    fun aCustomOrderRunsAsHomes() {
        // The log first, then page 1, page 3 and page 2: a new page goes beside page 3, its neighbor, away from the log.
        assertEquals(listOf(0, 2, add, 1), ArrangeFrame.slots(listOf("log", "widgets", "widgets:3", "widgets:2"), pages(3), false))
        assertEquals(listOf(0, 1, add), ArrangeFrame.slots(listOf("log", "widgets", "widgets:2"), pages(2), false))
        // Page 2 left of the log, page 1 right of it.
        assertEquals(listOf(add, 1, 0), ArrangeFrame.slots(listOf("widgets:2", "log", "widgets"), pages(2), false))
    }

    /**
     * The page dropped on is the one beside the frame in home's order, the one before or after it in the
     * pager: not past the first or the last, nor the card that adds one. A right-to-left layout's pager
     * runs from the right, as home's does: [ArrangeFrame.dropStep] already turns the side into a step.
     */
    @Test
    fun theDropIsOnAPageOnly() {
        val slots = listOf(add, 2, 1, 0)
        assertEquals(1, ArrangeFrame.dropPage(3, -1, slots))
        assertEquals(null, ArrangeFrame.dropPage(3, 1, slots))
        assertEquals(2, ArrangeFrame.dropPage(2, -1, slots))
        assertEquals(0, ArrangeFrame.dropPage(2, 1, slots))
        assertEquals("the card that adds a page", null, ArrangeFrame.dropPage(1, -1, slots))
        assertEquals(null, ArrangeFrame.dropPage(2, 0, slots))
    }

    /**
     * Held over the page beside the frame, the pager turns one slot that way, on through every page, either
     * way. Over the frame, past the first or the last page, or over the card that adds a page (a widget
     * can't go there), it doesn't turn. Each turn's drop is beside the slot it turned to.
     */
    @Test
    fun aHeldWidgetTurnsThroughEveryPage() {
        // Page 3, page 2, page 1 from the left, the card that adds one beyond page 3; the frame on page 1.
        val slots = listOf(add, 2, 1, 0)
        assertEquals(2, ArrangeFrame.turnSlot(3, -1, slots))
        assertEquals("beside page 2 now: page 3", 2, ArrangeFrame.dropPage(2, -1, slots))
        assertEquals(1, ArrangeFrame.turnSlot(2, -1, slots))
        assertEquals("not onto the card that adds a page", null, ArrangeFrame.turnSlot(1, -1, slots))
        assertEquals("nothing to drop on there", null, ArrangeFrame.dropPage(1, -1, slots))
        assertEquals("and back", 2, ArrangeFrame.turnSlot(1, 1, slots))
        assertEquals(3, ArrangeFrame.turnSlot(2, 1, slots))
        assertEquals("past the last page", null, ArrangeFrame.turnSlot(3, 1, slots))
        assertEquals("over the frame", null, ArrangeFrame.turnSlot(2, 0, slots))
        // With the card at the other end (a right-to-left order), the same.
        val other = listOf(0, 1, 2, add)
        assertEquals("not onto the card at that end either", null, ArrangeFrame.turnSlot(2, 1, other))
        assertEquals("past the first page", null, ArrangeFrame.turnSlot(0, -1, other))
    }

    /**
     * A held widget's move on the page is the finger's move on the screen, larger by as much as the page
     * is drawn smaller, and the page's scroll since it was lifted. Every page in the frame shows at the
     * same place, so a page the pager turned to, scrolled to its top, takes the same sum.
     */
    @Test
    fun aHeldWidgetMovesOnWhicheverPageIsInTheFrame() {
        val start = Offset(300f, 800f)
        // 50 right and 100 down on a page drawn at half its size: 100 and 200 on the page.
        assertEquals(Offset(100f, 200f), ArrangeFrame.heldMove(start, Offset(350f, 900f), 0.5f, 0, 0))
        // The page scrolled 40 down meanwhile, under a finger that rested: 40 further down the page.
        assertEquals(Offset(0f, 40f), ArrangeFrame.heldMove(start, start, 0.5f, 0, 40))
        // Lifted on a page scrolled 300 down; the page turned to is at its top: 300 higher on it.
        assertEquals(Offset(100f, -100f), ArrangeFrame.heldMove(start, Offset(350f, 900f), 0.5f, 300, 0))
    }

    /**
     * A chosen widget in a frame from 100 to 500 on the screen: shown whole, the page stays; above or below
     * it, the page scrolls the way that brings its nearer edge in; taller than the frame and over all of it,
     * the page stays too.
     */
    @Test
    fun aChosenWidgetScrollsThePageTheShorterWay() {
        assertEquals(0f, ArrangeFrame.intoView(120f, 300f, 100f, 500f), 0f)
        assertEquals(0f, ArrangeFrame.intoView(100f, 500f, 100f, 500f), 0f)
        assertEquals("above", -40f, ArrangeFrame.intoView(60f, 200f, 100f, 500f), 0f)
        assertEquals("below", 80f, ArrangeFrame.intoView(400f, 580f, 100f, 500f), 0f)
        assertEquals("all off below", 300f, ArrangeFrame.intoView(700f, 800f, 100f, 500f), 0f)
        assertEquals("taller, over all of it", 0f, ArrangeFrame.intoView(50f, 600f, 100f, 500f), 0f)
        assertEquals("taller, its top shows", 50f, ArrangeFrame.intoView(150f, 700f, 100f, 500f), 0f)
    }

    /**
     * Home's page zooming out into the frame: a 1080 by 2400 page, framed at 0.75, 135 from the pager's
     * left and 100 from the top. At 0 the frame is home's page, where home shows it; at 1 it is at rest;
     * halfway its edges are halfway; below 0 it stays at home's size.
     */
    @Test
    fun theFrameStartsAsHomesPageAndEndsAtRest() {
        val s = 0.75f
        val left = 135f
        val top = 100f
        // Where the frame shows on the screen at [p]: its left, top and width.
        fun shown(p: Float): Triple<Float, Float, Float> {
            val z = ArrangeFrame.zoom(p, left, top, s)
            return Triple(z.x + left * z.scale, top + z.y, 1080f * s * z.scale)
        }
        val home = shown(0f)
        assertEquals(0f, home.first, 0.01f)
        assertEquals(0f, home.second, 0.01f)
        assertEquals(1080f, home.third, 0.01f)
        val rest = ArrangeFrame.zoom(1f, left, top, s)
        assertEquals(1f, rest.scale, 0f)
        assertEquals(0f, rest.x, 0f)
        assertEquals(0f, rest.y, 0f)
        val half = shown(0.5f)
        assertEquals(left / 2, half.first, 0.01f)
        assertEquals(top / 2, half.second, 0.01f)
        assertEquals((1080f + 1080f * s) / 2, half.third, 0.01f)
        val below = ArrangeFrame.zoom(-0.1f, left, top, s)
        assertEquals(1f / s, below.scale, 0.0001f)
        // A spring past 1 goes on the same way: smaller than at rest.
        assertEquals(true, ArrangeFrame.zoom(1.02f, left, top, s).scale < 1f)
    }
}
