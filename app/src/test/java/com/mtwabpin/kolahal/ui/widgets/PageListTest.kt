// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A list on a plugin's page is as tall as its rows, whatever its size ([pageListDp], [rowsDp]). */
class PageListTest {
    @Test
    fun rowsAreAsTallAsTheirHeights() {
        assertEquals(0, rowsDp(emptyList()))
        assertEquals(44, rowsDp(listOf(44)))
        // 12 rows of 44 dp, touching with a hairline between two: taller than a 4x4 card, which keeps no floor on a page.
        assertEquals(528, rowsDp(List(12) { 44 }))
        // Two rows of 32 dp: far less than a 4x2 card.
        assertEquals(64, rowsDp(List(2) { 32 }))
        assertEquals(44 + 64 + 32, rowsDp(listOf(44, 64, 32)))
    }

    @Test
    fun aRowWhoseTitleTakesTwoLinesIsAsTallAsThem() {
        // One line: the list's own row height.
        assertEquals(44, pageRowDp(44, 1, 20, 16))
        // Two lines of 20 dp and a second line of 16, with 4 dp over and under them.
        assertEquals(64, pageRowDp(44, 2, 40, 16))
        // Two lines and no second line, in a list of plain rows.
        assertEquals(48, pageRowDp(32, 2, 40, 0))
        // Never less than the list's own row height, as with a large font.
        assertEquals(60, pageRowDp(60, 2, 40, 0))
    }

    @Test
    fun aListATableATextAndAnAgendaOnAPageAreLaidOutLargeAtAnyHeight() {
        // WidgetCard lays them out at this height or more on a page: the large layout, at a page's widths.
        assertEquals(WidgetSizes.Box.LARGE, WidgetSizes.box(296, LARGE_LAYOUT_DP))
        assertEquals(WidgetSizes.Box.WIDE, WidgetSizes.box(296, LARGE_LAYOUT_DP - 1))
        assertTrue(growsOnPage(WidgetSpec.Rows(WidgetBase(), items = emptyList())))
        assertTrue(growsOnPage(WidgetSpec.Table(WidgetBase(), rows = emptyList())))
        assertTrue(growsOnPage(WidgetSpec.Text(WidgetBase(), text = "Title text")))
        assertTrue(growsOnPage(WidgetSpec.Agenda(WidgetBase(), events = emptyList())))
        // A stat keeps its wide layout while every value fits in it.
        assertFalse(growsOnPage(WidgetSpec.Stat(WidgetBase(), value = "1")))
        assertFalse(growsOnPage(null))
    }

    /** For a screen reader a page's list says its heading and how many rows follow it, each an item of its own. */
    @Test
    fun aListOnAPageSaysItsHeadingAndHowManyRows() {
        val stories = List(25) { WidgetSpec.Row(title = "Story ${it + 1}", detail = "${it + 2} points") }
        assertEquals("Front page: 25 items", pageListWords("Front page", WidgetSpec.Rows(WidgetBase(title = "Front page"), items = stories)))
        assertEquals("News, 1: 1 item", pageListWords("News", WidgetSpec.Rows(WidgetBase(badge = "1"), items = stories.take(1))))
        assertEquals(
            "Reminders: 3 due, Next at 9:00, 2 items",
            pageListWords(
                "Reminders",
                WidgetSpec.Rows(WidgetBase(), items = stories.take(2), lead = WidgetSpec.Lead(value = "3", unit = "due", label = "Next at 9:00")),
            ),
        )
        // An empty list says its words.
        assertEquals("News: No stories", pageListWords("News", WidgetSpec.Rows(WidgetBase(), items = emptyList(), empty = "No stories")))
    }

    /**
     * On a page the one-line rows of every list share one height, whether a row has a tap, a menu or
     * a trailing value or none: Live chess's pairings as tall as its boards. On the widgets page a
     * list without a tap or a menu keeps its lower rows.
     */
    @Test
    fun aPagesOneLineRowsShareOneHeight() {
        val pairings = List(3) { WidgetSpec.Row("Firouzja – Gukesh") }
        val boards = pairings.map { it.copy(trailing = "½–½", tap = WidgetTap(args = "game 1")) }
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings, details = false, page = true))
        assertEquals(TAP_ROW_DP, listRowLeastDp(boards, details = false, page = true))
        assertEquals(PLAIN_ROW_DP, listRowLeastDp(pairings, details = false, page = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(boards, details = false, page = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings.map { it.copy(menu = listOf(WidgetTap(args = "open"))) }, details = false, page = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings, details = true, page = false))
    }
}
