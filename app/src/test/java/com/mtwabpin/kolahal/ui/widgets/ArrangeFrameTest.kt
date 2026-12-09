// LAST_UPDATED: [2026-12-09 Wed 15:40]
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
}
