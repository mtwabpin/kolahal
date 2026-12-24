// LAST_UPDATED: [2026-12-24 Thu 16:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/**
 * A table on a plugin's page ([TableBody]): how wide its columns are, how tall a row is, the rows it
 * draws, and what a screen reader hears.
 */
class PageTableTest {
    private val habits = WidgetSpec.Table(
        WidgetBase(title = "Habits"),
        rows = listOf(
            listOf("Habit", "Streak", "Longest"),
            listOf("Floss", "4 days", "12 days"),
            listOf("Read", "1 day", "9 days"),
        ),
        header = true,
        align = "lrr",
    )

    /** Columns that fit share the room left by the width of their widest cell: the last ends at the card's edge. */
    @Test
    fun columnsThatFitFillTheCard() {
        assertEquals(listOf(155, 62, 63), tableColumns(listOf(100, 40, 40), room = 300, gap = 10, least = 56))
        assertEquals(listOf(300), tableColumns(listOf(120), room = 300, gap = 10, least = 56))
        assertEquals("shoe sizes: three even columns", listOf(93, 93, 94), tableColumns(listOf(20, 20, 20), room = 300, gap = 10, least = 56))
        assertEquals("empty cells", listOf(280, 0, 0), tableColumns(listOf(0, 0, 0), room = 300, gap = 10, least = 56))
        assertEquals(emptyList<Int>(), tableColumns(emptyList(), room = 300, gap = 10, least = 56))
    }

    /** A table too wide cuts its widest columns to one width, so it fits, and the narrow ones (numbers) stay whole. */
    @Test
    fun theWidestColumnsAreCutBeforeTheTableGrows() {
        assertEquals(listOf(200, 40, 40), tableColumns(listOf(400, 40, 40), room = 300, gap = 10, least = 56))
        assertEquals(listOf(120, 120, 40), tableColumns(listOf(400, 300, 40), room = 300, gap = 10, least = 56))
        val widths = tableColumns(listOf(400, 300, 40), room = 300, gap = 10, least = 56)
        assertEquals(300, widths.sum() + 10 * 2)
    }

    /** A cut column keeps its longest word whole: its cells wrap between words, and a table that can't do that scrolls. */
    @Test
    fun aCutColumnKeepsItsLongestWord() {
        assertEquals(listOf(150, 120, 40), tableColumns(listOf(400, 300, 40), room = 300, gap = 10, least = 56, words = listOf(150, 90, 40)))
        // A word wider than the column would be is the column's width; one narrower changes nothing.
        assertEquals(listOf(120, 120, 40), tableColumns(listOf(400, 300, 40), room = 300, gap = 10, least = 56, words = listOf(60, 60, 40)))
    }

    /**
     * A header wider than its column's cells takes a second line before another column is cut: a
     * date range keeps its line beside "Unlocks a day" over numbers.
     */
    @Test
    fun aWideHeaderWrapsBeforeAColumnIsCut() {
        assertEquals(
            listOf(150, 65, 45, 51),
            tableColumns(listOf(150, 65, 45, 80), room = 347, gap = 12, least = 56, headed = listOf(150, 65, 45, 50)),
        )
        // Where that isn't enough, the columns are cut from the narrower widths.
        assertEquals(
            listOf(151, 65, 45, 50),
            tableColumns(listOf(200, 65, 45, 80), room = 347, gap = 12, least = 56, headed = listOf(200, 65, 45, 50)),
        )
    }

    /** No column is cut below the least width: a table still too wide is wider than the card, and scrolls. */
    @Test
    fun aTableStillTooWideScrolls() {
        val widths = tableColumns(listOf(30) + List(7) { 200 }, room = 300, gap = 10, least = 56)
        assertEquals(listOf(30) + List(7) { 56 }, widths)
        assertEquals(true, widths.sum() + 10 * 7 > 300)
    }

    /** A row is as tall as its line and its room, at least its least height. */
    @Test
    fun aRowGrowsWithTheFont() {
        assertEquals(32, tableRowDp(20, 32))
        assertEquals(48, tableRowDp(40, 32))
        assertEquals(28, tableRowDp(16, 28))
    }

    /** The rows are the log's table's: a cell for every column, each on its side, the header first. */
    @Test
    fun itsRowsAreTheLogsTable() {
        val ragged = WidgetSpec.Table(WidgetBase(), listOf(listOf("Day", "Low"), listOf("Sat")), header = true, align = "lr")
        val rows = tableRows(ragged)
        assertEquals(listOf(true, false), rows.map { it.header })
        assertEquals(listOf(2, 2), rows.map { it.cells.size })
        assertEquals(listOf(false, true), rows[1].cells.map { it.right })
        assertEquals(2, tableColumnCount(ragged))
        assertEquals(8, tableColumnCount(WidgetSpec.Table(WidgetBase(), listOf(List(10) { "c" }))))
        assertEquals(listOf(listOf("Sat")), tableBody(ragged))
        assertEquals(ragged.rows, tableBody(ragged.copy(header = false)))
    }

    /** A screen reader hears each row with its columns' names, as the log's table is said. */
    @Test
    fun aScreenReaderHearsEachRowWithItsHeaders() {
        assertEquals(
            "Habits: Habit Floss, Streak 4 days, Longest 12 days. Habit Read, Streak 1 day, Longest 9 days",
            WidgetWords.description("Habits", habits, 0L, ZoneId.of("UTC")),
        )
        assertEquals(
            "Habits: Nothing to show",
            WidgetWords.description("Habits", habits.copy(rows = habits.rows.take(1)), 0L, ZoneId.of("UTC")),
        )
    }

    /** One cell wide, a row is its name with the rank before it, over its strong value or its last one. */
    @Test
    fun aNarrowTablesRowIsANameOverAValue() {
        assertEquals(listOf(0, 1) to 3, narrowTableCells(listOf(true, false, true, true), strong = 3))
        assertEquals(listOf(0) to 2, narrowTableCells(listOf(false, true, true), strong = null))
        assertEquals(listOf(0) to 1, narrowTableCells(listOf(false, true), strong = 0))
        assertEquals(listOf(0) to null, narrowTableCells(listOf(false), strong = null))
    }
}
