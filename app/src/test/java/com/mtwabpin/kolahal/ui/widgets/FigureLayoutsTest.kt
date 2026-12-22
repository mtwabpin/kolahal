// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            "the room left over goes to the words",
            listOf(0 to 20f, 1 to 140f, 2 to 30f, 3 to 40f),
            cardTableColumns(natural, right, null, 230f)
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
}
