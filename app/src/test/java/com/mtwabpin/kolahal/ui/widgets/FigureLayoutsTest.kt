// LAST_UPDATED: [2026-12-24 Thu 17:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How tiles, columns, a table card and a share place their parts: the pure part of their layouts. */
class FigureLayoutsTest {
    @Test
    fun tilesTakeTheRowsAndColumnsTheirBoxHas() {
        // 4x2, 2x2 and 4x1, less the card's edges and the name line.
        assertEquals(TileGrid(2, 3, 6), tileGrid(6, 363f, 143f))
        assertEquals(TileGrid(2, 2, 4), tileGrid(4, 161f, 143f))
        assertEquals(TileGrid(1, 4, 4), tileGrid(4, 363f, 68f))
        assertEquals("five fit", TileGrid(1, 5, 5), tileGrid(8, 363f, 68f))
        assertEquals("a box too small for one still has one", TileGrid(1, 1, 1), tileGrid(8, 30f, 30f))
        assertEquals("large text", TileGrid(1, 2, 2), tileGrid(6, 363f, 68f, scale = 2f))
    }

    /** Tiles left out are said: on the name line, else under the tiles or after them, where no tile goes for it. */
    @Test
    fun tilesLeftOutAreSaid() {
        fun plan(count: Int, width: Float, height: Float, scale: Float = 1f, named: Boolean = false) =
            tilePlan(count, width, height, scale, named, moreWidthDp = 42f * scale, moreHeightDp = 16f * scale)
        assertEquals("all fit", TilePlan(TileGrid(2, 2, 3), TilesMore.NONE), plan(3, 161f, 143f, named = true))
        assertEquals("a 2x2 with a name, large text", TilePlan(TileGrid(1, 1, 1), TilesMore.NAME), plan(3, 161f, 105f, 1.5f, named = true))
        assertEquals("without a name, a line under them", TilePlan(TileGrid(1, 2, 2), TilesMore.UNDER), plan(4, 363f, 140f, 2.2f))
        assertEquals("a strip, after them", TilePlan(TileGrid(1, 3, 3), TilesMore.END), plan(6, 363f, 80f, 1.5f))
        assertEquals("a strip whose tiles take it all", TilePlan(TileGrid(1, 5, 5), TilesMore.NONE), plan(8, 363f, 68f))
        assertEquals("one cell", TilePlan(TileGrid(1, 1, 1), TilesMore.NONE), plan(6, 68f, 68f))
    }

    @Test
    fun columnsStartBeforeTheCurrentOne() {
        assertEquals(0, columnsFrom(8, 4, -1))
        assertEquals(0, columnsFrom(8, 4, 0))
        assertEquals(2, columnsFrom(8, 4, 3))
        assertEquals("the last ones fill the card", 4, columnsFrom(8, 4, 7))
        assertEquals(0, columnsFrom(8, 8, 5))
    }

    @Test
    fun aMarkCountsTheRowsAfterTheHeader() {
        val rows = List(4) { listOf("$it") }
        assertEquals(2, markedRow(WidgetSpec.Table(WidgetBase(), rows, header = true, mark = 2)))
        assertEquals(1, markedRow(WidgetSpec.Table(WidgetBase(), rows, mark = 2)))
        assertNull(markedRow(WidgetSpec.Table(WidgetBase(), rows, header = true, mark = 4)))
        assertNull(markedRow(WidgetSpec.Table(WidgetBase(), rows, header = true)))
    }

    @Test
    fun theMarkedRowIsAmongThoseDrawn() {
        assertEquals(0, cardTableFrom(8, 5, null))
        assertEquals(0, cardTableFrom(8, 5, 2))
        assertEquals(3, cardTableFrom(8, 5, 7))
        assertEquals(6, cardTableFrom(8, 1, 6))
    }

    @Test
    fun aTablesColumnsFitTheirCard() {
        val natural = listOf(20f, 100f, 30f, 40f)
        val right = listOf(true, false, true, true)
        assertEquals(
            "the room left over is shared by their widths",
            listOf(0 to 40f, 1 to 200f, 2 to 60f, 3 to 80f),
            cardTableColumns(natural, right, null, 380f)
        )
        assertEquals(
            "the words get narrower first",
            listOf(0 to 20f, 1 to 80f, 2 to 30f, 3 to 40f),
            cardTableColumns(natural, right, null, 170f)
        )
        assertEquals(
            "then a column goes, not the strong one",
            listOf(0 to 20f, 1 to 70f, 3 to 40f),
            cardTableColumns(natural, right, 3, 130f)
        )
        assertEquals(
            "numbers alone share the room",
            listOf(0 to 50f, 1 to 50f),
            cardTableColumns(listOf(20f, 20f), listOf(true, true), null, 100f)
        )
    }

    @Test
    fun partsWithoutAColorTakeOnesNoOtherPartHas() {
        assertEquals(
            listOf(ColorRole.LINK, ColorRole.ACCENT, ColorRole.MUTED, ColorRole.WARN),
            shareRoles(listOf(null, null, ColorRole.MUTED, null), ColorRole.LINK)
        )
        assertEquals(
            listOf(ColorRole.WARN, ColorRole.ACCENT, ColorRole.LINK, ColorRole.BAD),
            shareRoles(listOf(ColorRole.WARN, null, null, null), ColorRole.ACCENT)
        )
    }

    /** A 1x2 to a 1x4 and a 2x4 are tall; a 2x2 and a 4x2 are not. */
    @Test
    fun aCardMuchTallerThanWideIsTall() {
        assertTrue(isTall(56.dp, 152.dp))
        assertTrue(isTall(56.dp, 344.dp))
        assertTrue(isTall(152.dp, 344.dp))
        assertFalse(isTall(152.dp, 152.dp))
        assertFalse(isTall(344.dp, 152.dp))
    }

    @Test
    fun aNarrowCardKeepsThePartsThatFitWhole() {
        assertEquals(3, stackedCount(listOf(20, 30, 10), 72, 6, first = true))
        assertEquals("the last one lacks a pixel", 2, stackedCount(listOf(20, 30, 10), 71, 6, first = true))
        assertEquals("the first always stays", 1, stackedCount(listOf(90, 10), 72, 6, first = true))
        assertEquals(0, stackedCount(listOf(90, 10), 72, 6, first = false))
        assertEquals(0, stackedCount(emptyList(), 72, 6, first = true))
    }

    /** A label whose words fit keeps its lines. One with a word that would be broken has one line, which ends in "…". */
    @Test
    fun aButtonsLabelNeverBreaksAWord() {
        val whole = TextStyle(fontSize = 12.sp)
        assertEquals(FittedLabel(whole, 2), labelFit(whole, 2))
        // [fitWords] turns hyphens on where a word is too long at the smallest size.
        assertEquals(FittedLabel(whole.copy(hyphens = Hyphens.None), 1), labelFit(whole.copy(hyphens = Hyphens.Auto), 2))
    }

    /** A stat's label on two lines (40 dp) with its number under it (16 dp), in Bold at 4×1: the number is whole or left out. */
    @Test
    fun aLowCardLeavesOutTheLineItWouldCut() {
        assertEquals("88 dp tall", 2, stackedCount(listOf(40, 16), 64, 0, first = true))
        assertEquals("74 dp tall", 1, stackedCount(listOf(40, 16), 50, 0, first = true))
        assertEquals("with a badge", 2, stackedCount(listOf(20, 20, 16), 54, 0, first = true))
    }

    /** A value under a name on two lines stays, and the name goes. */
    @Test
    fun aNarrowCardNeverDropsItsValue() {
        assertEquals(listOf(0, 1), stackedParts(listOf(32, 36, 16), 74, 6, must = 1))
        assertEquals(listOf(1), stackedParts(listOf(32, 36, 16), 73, 6, must = 1))
        assertEquals("larger than the card", listOf(1), stackedParts(listOf(32, 90), 73, 6, must = 1))
        assertEquals(listOf(0, 1, 2), stackedParts(listOf(20, 30, 10), 72, 6, must = 0))
        assertEquals(emptyList<Int>(), stackedParts(emptyList(), 72, 6, must = 0))
    }

    /** A ring's value is as large as the room to the ring's edge lets it be, and is cut only where it would be tiny. */
    @Test
    fun aRingsValueGetsSmallerToBeWhole() {
        assertEquals("24 dp text, 89 dp wide, in an 85 dp ring", 24f * 85f * 0.74f / 89f, ringValueDp(85f, 89f, 24f)!!, 0.01f)
        assertEquals("it fits as it is", 18f, ringValueDp(101f, 70f, 18f)!!, 0f)
        assertEquals("too long", null, ringValueDp(48f, 160f, 24f))
    }

    /** A scene fades to the words' first line: from 45% down a tall card, and from over the words where they reach higher. */
    @Test
    fun aSceneFadesDownToItsWords() {
        assertEquals(180f to 330f, sceneFade(400f, 330f, 40f))
        assertEquals(50f to 90f, sceneFade(200f, 90f, 40f))
        assertEquals("words from the top on", -39f to 1f, sceneFade(200f, 0f, 40f))
    }

    /** The labels of a row are in one size, the smallest one needs, each on the lines it had. */
    @Test
    fun aRowsLabelsAreInOneSize() {
        val style = TextStyle(fontSize = 14.sp)
        val fits = evenFits(listOf(FittedLabel(style, 2), FittedLabel(style.sized(11f), 2), FittedLabel(style.sized(10f), 1)))
        assertEquals(listOf(10f, 10f, 10f), fits.map { it.style.fontSize.value })
        assertEquals(listOf(2, 2, 1), fits.map { it.lines })
        assertEquals(emptyList<FittedLabel>(), evenFits(emptyList()))
    }
}
