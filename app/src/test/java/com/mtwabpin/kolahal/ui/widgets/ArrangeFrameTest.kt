// LAST_UPDATED: [2026-12-09 Wed 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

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

    /** The page dropped on is one of the pages: not past the first or the last, nor the card that adds one. */
    @Test
    fun theDropIsOnAPageOnly() {
        assertEquals(1, ArrangeFrame.dropPage(2, -1, 3))
        assertEquals(null, ArrangeFrame.dropPage(2, 1, 3))
        assertEquals(null, ArrangeFrame.dropPage(0, -1, 3))
        assertEquals(1, ArrangeFrame.dropPage(0, 1, 3))
        assertEquals(null, ArrangeFrame.dropPage(1, 0, 3))
    }
}
