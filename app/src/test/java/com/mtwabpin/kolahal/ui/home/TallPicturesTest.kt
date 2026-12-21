// LAST_UPDATED: [2026-12-21 Mon 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * The size math for very tall and very wide pictures ([TallPictures]), with xkcd 3338 (740 by
 * 12,433 pixels) as the tall one.
 */
class TallPicturesTest {
    private val comicW = 740
    private val comicH = 12_433

    /** The log of a phone 1080 pixels wide, 2400 tall: 75% of it is 1800. */
    private val log = TallPictures.logPlace(1080, 1800)

    @Test
    fun inTheLogATallPictureShowsItsTopAsTallAsTheLogIsWide() {
        assertEquals(PicturePlace(1080, 1080, cover = false), log)
        assertTrue(TallPictures.isTall(comicW, comicH, log))
        // Its top square: 740 by 740 of its own pixels.
        assertEquals(PicturePart(0, 0, 740, 740), TallPictures.part(comicW, comicH, log))
        // Read whole at that size: 740 is less than the log's 1080, so it is never shrunk.
        assertEquals(1, TallPictures.sampleSize(740, 740, 1080, LogImages.MAX_PIXELS.toLong()))
        // On its side, the log is lower than it is wide: the top is as tall as 75% of the screen.
        val landscape = TallPictures.logPlace(2400, 810)
        assertEquals(PicturePlace(2400, 810, cover = false), landscape)
        assertEquals(PicturePart(0, 0, 740, 249), TallPictures.part(comicW, comicH, landscape))
    }

    @Test
    fun inTheLogAPictureUpToThreeWidthsTallShowsWhole() {
        // A portrait photo, a comic of three panels down, three widths exactly: whole, as before.
        assertNull(TallPictures.part(1000, 1500, log))
        assertNull(TallPictures.part(600, 1800, log))
        assertFalse(TallPictures.isTall(600, 1800, log))
        // Just over three widths: its top.
        assertTrue(TallPictures.isTall(600, 1801, log))
    }

    @Test
    fun aWidePictureThatShowsWholeKeepsFittingTheWidth() {
        // 20,000 by 500: a strip across the log, and across a card with fit.
        assertFalse(TallPictures.isWide(20_000, 500, log))
        assertNull(TallPictures.part(20_000, 500, log))
        assertNull(TallPictures.part(20_000, 500, PicturePlace(900, 330, cover = false)))
    }

    @Test
    fun aWidgetCardWithFitShowsTheTopOfAPictureFarTallerThanIt() {
        // A 4x2 card's picture place: about 900 by 330 pixels.
        val card = PicturePlace(900, 330, cover = false)
        assertTrue(TallPictures.isTall(comicW, comicH, card))
        // Its top at the card's width: as many of its rows as the card's shape takes.
        assertEquals(PicturePart(0, 0, 740, 271), TallPictures.part(comicW, comicH, card))
        // A square comic, and one a little taller than wide, still show whole there.
        assertNull(TallPictures.part(740, 740, card))
        assertNull(TallPictures.part(740, 1200, card))
        // Two widths tall: more than three times the card's shape, but not three widths: whole.
        assertNull(TallPictures.part(500, 1000, card))
        // In a tall card (1x2, twice as tall as wide), the rule is three times its shape: six widths.
        val narrow = PicturePlace(300, 600, cover = false)
        assertNull(TallPictures.part(300, 1800, narrow))
        assertEquals(PicturePart(0, 0, 300, 600), TallPictures.part(300, 1801, narrow))
    }

    @Test
    fun aPlaceThatCoversShowsTheStartOfAPictureFarWiderThanIt() {
        val square = PicturePlace(168, 168, cover = true)
        assertTrue(TallPictures.isWide(20_000, 500, square))
        assertEquals(PicturePart(0, 0, 500, 500), TallPictures.part(20_000, 500, square))
        // And the top of a tall one.
        assertEquals(PicturePart(0, 0, 740, 740), TallPictures.part(comicW, comicH, square))
        // A 16:9 photo in a square thumbnail: cropped in the middle, as before.
        assertNull(TallPictures.part(1600, 900, square))
    }

    @Test
    fun aDecodeIsCappedByItsPixels() {
        // The comic's top square for a 56 dp thumbnail (168 pixels; decoded up to 504 wide, 84,672 pixels).
        val s = TallPictures.sampleSize(740, 740, 504, 84_672)
        assertEquals(4, s)
        assertTrue((740 / s) * (740 / s) <= 84_672)
        // A huge picture's whole width for a 1080 place: halved while it stays 1080 wide.
        assertEquals(16, TallPictures.sampleSize(20_000, 500, 1080, Long.MAX_VALUE))
        // And further where its pixels are too many.
        val big = TallPictures.sampleSize(20_000, 20_000, 1080, LogImages.MAX_PIXELS.toLong())
        assertTrue((20_000 / big).toLong() * (20_000 / big) <= LogImages.MAX_PIXELS.toLong())
        // A small picture is never shrunk.
        assertEquals(1, TallPictures.sampleSize(100, 100, 1080, LogImages.MAX_PIXELS.toLong()))
    }

    @Test
    fun onAPageATallPictureIsDrawnInSlices() {
        val page = TallPictures.pagePlace(935)
        assertEquals(PicturePlace(935, 935, cover = false), page)
        assertTrue(TallPictures.isTall(comicW, comicH, page))
        // At 935 pixels wide, the comic is read at its own width, 1024 rows a slice: 13 slices.
        val slices = TallPictures.slices(comicW, comicH, 935)
        assertEquals(13, slices.size)
        assertEquals(PicturePart(0, 0, 740, 1024), slices.first())
        assertEquals(PicturePart(0, 12 * 1024, 740, comicH - 12 * 1024), slices.last())
        // They cover the whole picture, one under the other.
        assertEquals(comicH, slices.sumOf { it.height })
        slices.zipWithNext { a, b -> assertEquals(a.top + a.height, b.top) }
        // Drawn at 935 pixels, each slice's rows start where the one above ends: no gap, no overlap.
        val rows = slices.map { TallPictures.sliceRows(it, comicW, 935) }
        rows.zipWithNext { a, b -> assertEquals(a.last + 1, b.first) }
        assertEquals(0, rows.first().first)
        // Together as tall as the picture drawn 935 wide.
        assertEquals((comicH.toDouble() * 935 / comicW).roundToInt(), rows.last().last + 1)
        // Every slice is under 4 MB at its decoded size.
        slices.forEach { assertTrue(it.width.toLong() * it.height * 4 <= 4L * 1024 * 1024) }
    }

    @Test
    fun aVeryWidePictureIsSlicedNoWiderThanATextureAllows() {
        // 20,000 wide drawn 1080 wide: read at a sixteenth, 1250 wide, 16,384 of its rows a slice.
        assertEquals(16, TallPictures.sliceSample(20_000, 1080))
        assertEquals(1, TallPictures.slices(20_000, 2000, 1080).size)
        // Even for a very wide place, a slice is never wider than SLICE_WIDTH_PX.
        val s = TallPictures.sliceSample(20_000, 10_000)
        assertTrue(20_000 / s <= TallPictures.SLICE_WIDTH_PX)
        assertTrue(TallPictures.slices(0, 10, 100).isEmpty())
    }

    @Test
    fun placesOfAnotherShapeHaveAnotherKey() {
        assertEquals(PicturePlace(100, 100, false).key, PicturePlace(200, 200, false).key)
        assertNotEquals(PicturePlace(100, 100, false).key, PicturePlace(100, 100, true).key)
        assertNotEquals(PicturePlace(100, 100, false).key, PicturePlace(100, 50, false).key)
        assertNotEquals(pictureKey("u", 100, 1f, 10), pictureKey("u", 100, 1f, 10, PicturePlace(100, 100, false)))
    }
}
