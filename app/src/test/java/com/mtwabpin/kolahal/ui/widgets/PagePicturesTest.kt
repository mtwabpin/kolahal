// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** On a plugin's page, a picture that shows whole makes its card as tall as its shape ([PagePictures]). */
class PagePicturesTest {
    private val comic = WidgetSpec.Image(WidgetBase(), image = "https://example.com/c.png", alt = "A comic", fit = "fit")

    /** Its own shape at the card's width, a long comic too, up to [PagePictures.MAX_DP]. */
    @Test
    fun aPictureWantsItsOwnShape() {
        // A strip of 740 by 250 at 296 dp wide.
        assertEquals(100, PagePictures.wantDp(296, 740, 250))
        // A tall comic of 500 by 1200.
        assertEquals(710, PagePictures.wantDp(296, 500, 1200))
        // A long comic, as xkcd 3338 (740 by 12,433): as tall as its shape, drawn in slices.
        assertEquals(4973, PagePictures.wantDp(296, 740, 12_433))
        assertEquals(2960, PagePictures.wantDp(296, 100, 1000))
        // Longer than a layout can measure: up to MAX_DP.
        assertEquals(PagePictures.MAX_DP, PagePictures.wantDp(296, 100, 1_000_000))
        assertNull(PagePictures.wantDp(296, 0, 10))
    }

    /** The card grows or shrinks by what the picture lacks or has over, and then stays. */
    @Test
    fun theCardTakesThePicturesHeight() {
        val pictures = PagePictures()
        // Until the picture tells its shape: its size's height.
        assertEquals(184, pictures.heightDp(comic, 184))
        // 140 dp of it is the picture's: a picture that wants 120 makes the card 20 dp lower.
        pictures.tell(comic, placeDp = 140, wantDp = 120)
        assertEquals(164, pictures.heightDp(comic, 184))
        // At its height, it tells the same, and nothing changes; nor does a dp of rounding.
        pictures.tell(comic, placeDp = 120, wantDp = 120)
        assertEquals(164, pictures.heightDp(comic, 184))
        pictures.tell(comic, placeDp = 119, wantDp = 120)
        assertEquals(164, pictures.heightDp(comic, 184))
        // A tall one grows it.
        pictures.tell(comic, placeDp = 120, wantDp = 710)
        assertEquals(754, pictures.heightDp(comic, 184))
        // Never lower than a large card, so it keeps its layout.
        pictures.tell(comic, placeDp = 710, wantDp = 4)
        assertEquals(PagePictures.LEAST_DP, pictures.heightDp(comic, 184))
        assertEquals(WidgetSizes.Box.LARGE, WidgetSizes.box(296, PagePictures.LEAST_DP))
    }

    /** A cropped picture, and any other card, keep their size's height. */
    @Test
    fun otherCardsKeepTheirSize() {
        val pictures = PagePictures()
        val cropped = comic.copy(fit = "crop")
        assertEquals(184, pictures.heightDp(cropped, 184))
        pictures.tell(cropped, placeDp = 140, wantDp = 100)
        assertEquals(184, pictures.heightDp(cropped, 184))
        assertEquals(88, pictures.heightDp(WidgetSpec.Text(WidgetBase(), "Hi"), 88))
        // A picture that hasn't been given a height yet changes nothing.
        val other = comic.copy(image = "https://example.com/d.png")
        pictures.tell(other, placeDp = 140, wantDp = 100)
        assertEquals(184, pictures.heightDp(other, 184))
    }
}
