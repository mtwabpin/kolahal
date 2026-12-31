// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A list on a plugin's page ([PageListRows], [pageListWords]), and the forms and rows of one on the widgets page. */
class PageListTest {
    private val page = WidgetTap(args = "open", toPage = true)

    /** An arrow is only where a tap opens a page: the row's own tap, or the card's where it has none. */
    @Test
    fun onlyARowThatOpensAPageHasAnArrow() {
        fun row(tap: WidgetTap?) = WidgetSpec.Row("Row", tap = tap)
        assertTrue(PageListRows.opensPage(row(page), cardTap = null))
        assertFalse("runs in place", PageListRows.opensPage(row(WidgetTap(args = "run")), cardTap = null))
        assertFalse("a link", PageListRows.opensPage(row(WidgetTap(url = "https://example.org")), cardTap = null))
        assertFalse("a form comes first", PageListRows.opensPage(row(page.copy(form = WidgetForm(title = "Edit", fields = emptyList()))), cardTap = null))
        assertFalse("no tap", PageListRows.opensPage(row(null), cardTap = null))
        // A contents card's item asks with its tap alone.
        assertTrue(PageListRows.opensPage(page))
        assertFalse(PageListRows.opensPage(null))
        assertFalse(PageListRows.opensPage(WidgetTap(args = "run")))
        // The card's tap is every row's that has none.
        assertTrue(PageListRows.opensPage(row(null), cardTap = page))
        assertFalse(PageListRows.opensPage(row(WidgetTap(args = "run")), cardTap = page))
    }

    @Test
    fun aLongValueAndLargeTextPutTheValuesUnderTheWords() {
        assertFalse(PageListRows.trailingUnder(60f, 300f, largeText = false))
        assertTrue(PageListRows.trailingUnder(121f, 300f, largeText = false))
        assertTrue(PageListRows.trailingUnder(60f, 300f, largeText = true))
        assertFalse("nothing to put there", PageListRows.trailingUnder(0f, 300f, largeText = true))
    }

    /** The card's button leads its menu, once. */
    @Test
    fun aCardsMenuStartsWithItsButton() {
        val add = WidgetTap(args = "add", label = "Add")
        val sort = WidgetTap(args = "sort", label = "Sort")
        assertNull(cardMenu("Todo", WidgetBase()))
        assertEquals(listOf(add, sort), cardMenu("Todo", WidgetBase(button = WidgetButton("add", add), menu = listOf(sort)))?.entries)
        assertEquals(listOf(sort, add), cardMenu("Todo", WidgetBase(button = WidgetButton("add", add), menu = listOf(sort, add)))?.entries)
    }

    @Test
    fun aTableATextAnAgendaAndSwitchesOnAPageAreLaidOutLargeAtAnyHeight() {
        // WidgetCard lays them out at this height or more on a page: the large layout, at a page's widths.
        assertEquals(WidgetSizes.Box.LARGE, WidgetSizes.box(296, LARGE_LAYOUT_DP))
        assertEquals(WidgetSizes.Box.WIDE, WidgetSizes.box(296, LARGE_LAYOUT_DP - 1))
        assertTrue(growsOnPage(WidgetSpec.Table(WidgetBase(), rows = emptyList())))
        assertTrue(growsOnPage(WidgetSpec.Text(WidgetBase(), text = "Title text")))
        assertTrue(growsOnPage(WidgetSpec.Agenda(WidgetBase(), events = emptyList())))
        assertTrue(growsOnPage(WidgetSpec.Toggles(WidgetBase(), items = emptyList())))
        // A stat keeps its wide layout while every value fits in it.
        assertFalse(growsOnPage(WidgetSpec.Stat(WidgetBase(), value = "1")))
        assertFalse(growsOnPage(null))
        // Its sections are items of the page's list, and no card draws them.
        assertFalse(growsOnPage(WidgetSpec.Contents(WidgetBase(), listOf(WidgetSpec.Section("A", items = listOf(WidgetSpec.SectionItem("a")))))))
    }

    /** For a screen reader a page's list says its heading and how many rows follow it, each an item of its own. */
    @Test
    fun aListOnAPageSaysItsHeadingAndHowManyRows() {
        val stories = List(25) { WidgetSpec.Row(title = "Story ${it + 1}", detail = "${it + 2} points") }
        assertEquals("Front page: 25 items", pageListWords("Front page", WidgetSpec.Rows(WidgetBase(title = "Front page"), items = stories)))
        assertEquals("News, 1: 1 item", pageListWords("News", WidgetSpec.Rows(WidgetBase(badge = "1"), items = stories.take(1))))
        // The lead is a segment of its own, and so are an empty list's words.
        val led = WidgetSpec.Rows(WidgetBase(), items = stories.take(2), lead = WidgetSpec.Lead(value = "3", unit = "due", label = "Next at 9:00"))
        assertEquals("Reminders: 2 items", pageListWords("Reminders", led))
        assertEquals("News", pageListWords("News", WidgetSpec.Rows(WidgetBase(), items = emptyList(), empty = "No stories")))
    }

    /** On the widgets page a list without a tap, a menu or a second line has lower rows, so more of them show. */
    @Test
    fun aListWithNothingToTapHasLowerRows() {
        val pairings = List(3) { WidgetSpec.Row("Firouzja – Gukesh") }
        assertEquals(PLAIN_ROW_DP, listRowLeastDp(pairings, details = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings.map { it.copy(tap = WidgetTap(args = "game 1")) }, details = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings.map { it.copy(menu = listOf(WidgetTap(args = "open"))) }, details = false))
        assertEquals(TAP_ROW_DP, listRowLeastDp(pairings, details = true))
    }

    /** Only a card taller than the sizes a plugin offers has a form of its own; one on a page never does. */
    @Test
    fun aListHasAFormOfItsOwnOnlyInATallCard() {
        assertEquals(ListForm.NARROW, listForm(56.dp, 348.dp, page = false))
        assertEquals(ListForm.TALL, listForm(152.dp, 348.dp, page = false))
        // 2x2 (Plain and Split), 4x2 and 4x4.
        assertNull(listForm(152.dp, 156.dp, page = false))
        assertNull(listForm(184.dp, 184.dp, page = false))
        assertNull(listForm(344.dp, 156.dp, page = false))
        assertNull(listForm(344.dp, 348.dp, page = false))
        assertNull(listForm(56.dp, 348.dp, page = true))
    }

    private val ways = listOf(2 to true, 1 to true, 2 to false, 1 to false)

    /** Rows of 20 dp a title's line and 16 a detail's. */
    private fun plan(count: Int, room: Float, more: Float = 0f, grow: Float = 0f) =
        tallRows(count, room, more, 0f, grow, ways, cutLines = 2) { lines, details ->
            List(count) { 20f * lines + if (details) 16f else 0f }
        }

    @Test
    fun detailsShowWhereEveryRowFitsWithThem() {
        assertEquals(TallRows(2, true, List(3) { 56f }, false), plan(3, 200f))
        // One line each, so the details stay.
        assertEquals(TallRows(1, true, List(5) { 36f }, false), plan(5, 200f))
        // No room for the details: one line each is what fits.
        assertEquals(TallRows(1, false, List(10) { 20f }, false), plan(10, 200f))
    }

    @Test
    fun rowsLeftOutAreCountedUnderTheOthers() {
        val cut = plan(20, 200f, more = 20f)
        assertEquals(2, cut.lines)
        assertFalse(cut.details)
        assertEquals(4, cut.shown)
        assertTrue(cut.moreLine)
        // With "+3 more" elsewhere the rows take its room.
        assertEquals(5, plan(20, 200f).shown)
        assertFalse(plan(20, 200f).moreLine)
    }

    /** Rows share what is left, up to a limit, and never get lower. */
    @Test
    fun rowsGrowToShareTheRoom() {
        assertEquals(List(3) { 60f }, plan(3, 180f, grow = 70f).heights)
        assertEquals(List(3) { 60f }, plan(3, 400f, grow = 60f).heights)
        assertEquals(List(3) { 56f }, plan(3, 400f, grow = 44f).heights)
    }

    /** A narrow list's marks are in one place in every row: beside the titles, beside the end texts, alone, or nowhere. */
    @Test
    fun aNarrowListsMarksAreInOnePlace() {
        fun marks(ends: List<Float>, titlesFit: Boolean = false, same: Boolean = false) =
            narrowMarks(listOf(24f, 24f), ends, titlesFit, same, 56f)
        assertEquals(NarrowMarks.TITLE, marks(listOf(40f, 40f), titlesFit = true))
        assertEquals(NarrowMarks.END, marks(listOf(20f, 26f), same = true))
        assertEquals(NarrowMarks.ALONE, marks(listOf(20f, 40f)))
        assertEquals(NarrowMarks.HIDDEN, marks(listOf(20f, 40f), same = true))
        assertEquals(NarrowMarks.HIDDEN, marks(listOf(0f, 20f), same = true))
        assertEquals(NarrowMarks.END, narrowMarks(listOf(0f, 0f), listOf(40f, 40f), titlesFit = true, same = false, widthDp = 56f))
    }

    /** A line breaks at a space and after a hyphen, so these are the pieces that must fit ([fitWords]). */
    @Test
    fun aWordEndsAtASpaceOrAHyphen() {
        fun words(text: String) = wordRanges(text).map { text.substring(it) }
        assertEquals(listOf("Pay", "electricity", "bill"), words("Pay electricity  bill"))
        assertEquals(listOf("blue-", "heron-", "42"), words("blue-heron-42"))
        assertEquals(emptyList<String>(), words(" "))
    }

    /** What a narrow row has before its end text, and when the text goes under it. */
    @Test
    fun aNarrowRowsEndTextGoesUnderAMarkItDoesNotFitBeside() {
        assertEquals(0f, narrowMarkDp(WidgetSpec.Row("a", trailing = "1"), DoneMark.CHECK), 0f)
        assertEquals(18f, narrowMarkDp(WidgetSpec.Row("a", done = true), DoneMark.CHECK), 0f)
        assertEquals(0f, narrowMarkDp(WidgetSpec.Row("a", done = true), DoneMark.DOT), 0f)
        assertEquals(24f, narrowMarkDp(WidgetSpec.Row("a", icon = "sun"), DoneMark.CHECK), 0f)
        assertFalse(narrowStacks(18f, 30f, 56f))
        assertTrue(narrowStacks(24f, 50f, 56f))
        assertFalse(narrowStacks(0f, 90f, 56f))
    }

    /** A terminal's newest texts that fit, each on as many lines as it takes; the last one always shows. */
    @Test
    fun theNewestWrappedLinesShow() {
        assertEquals(3, newestShown(listOf(1, 1, 1), 5))
        assertEquals(2, newestShown(listOf(4, 2, 1), 5))
        assertEquals(1, newestShown(listOf(1, 4), 3))
        assertEquals(0, newestShown(emptyList(), 3))
    }
}
