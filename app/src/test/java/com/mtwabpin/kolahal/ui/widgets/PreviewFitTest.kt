// LAST_UPDATED: [2026-12-27 Sun 14:02]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a card's settings page draws the card ([PreviewFit]): at its real size, or smaller so all of it shows. */
class PreviewFitTest {
    /** A card that fits is at its real size. */
    @Test
    fun aCardThatFitsIsAtItsRealSize() {
        assertEquals(1f, PreviewFit.scale(180f, 90f, 395f, 500f), 0f)
        assertEquals(1f, PreviewFit.scale(395f, 500f, 395f, 500f), 0f)
    }

    /** A card taller than the room is as tall as the room, and keeps its shape. */
    @Test
    fun aTallCardIsAsTallAsTheRoom() {
        assertEquals(0.5f, PreviewFit.scale(400f, 400f, 900f, 200f), 0.0001f)
    }

    /** A card wider than the room is as wide as the room. */
    @Test
    fun aWideCardIsAsWideAsTheRoom() {
        assertEquals(0.25f, PreviewFit.scale(800f, 100f, 200f, 500f), 0.0001f)
    }

    /** Every size, on a phone and on a wide short screen, fits in the room. */
    @Test
    fun everySizeFitsOnAPhoneAndAWideScreen() {
        // Page width and room under the top bar and over the Size bar, in dp.
        listOf(395 to 560f, 884 to 240f, 1264 to 520f).forEach { (pageDp, room) ->
            WidgetSize.entries.forEach { size ->
                val w = WidgetLayout.widthDp(pageDp, size.span).toFloat()
                val h = WidgetSizes.heightDp(size, pageDp).toFloat()
                val s = PreviewFit.scale(w, h, pageDp.toFloat(), room)
                assertTrue("$size on $pageDp: ${w * s} wide", w * s <= pageDp + 0.01f)
                assertTrue("$size on $pageDp: ${h * s} tall", h * s <= room + 0.01f)
                assertTrue("$size on $pageDp is drawn smaller than it fits", s == 1f || w * s >= pageDp - 0.01f || h * s >= room - 0.01f)
            }
        }
    }

    /** A tall card leaves the first heading in view; in a short window, where it scrolls away, only its line. */
    @Test
    fun aTallCardLeavesRoomForTheSettings() {
        assertEquals(504f, PreviewFit.atTop(600f, short = false), 0f)
        assertEquals(144f, PreviewFit.atTop(200f, short = true), 0f)
        assertEquals("a card is never drawn lower than this", PreviewFit.LEAST_DP, PreviewFit.atTop(120f, short = false), 0f)
    }

    /** A scrolled page leaves a tall card its share of the page, and a low one its size. */
    @Test
    fun aCardLosesWhatIsOverItsShare() {
        assertEquals(0f, PreviewFit.loss(93f, 600f), 0f)
        assertEquals(0f, PreviewFit.loss(168f, 600f), 0.001f)
        assertEquals(26f, PreviewFit.loss(194f, 600f), 0.001f)
        assertEquals(228f, PreviewFit.loss(396f, 600f), 0.001f)
        assertEquals("on a small page it keeps the least height", 12f, PreviewFit.loss(100f, 200f), 0.001f)
    }

    /** A card with no size yet is drawn as it is. */
    @Test
    fun noSizeIsDrawnAsItIs() {
        assertEquals(1f, PreviewFit.scale(0f, 0f, 100f, 100f), 0f)
    }
}
