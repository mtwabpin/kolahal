// LAST_UPDATED: [2026-12-25 Fri 01:30]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A table (`kind = "table"`, [WidgetSpec.Table]), as a widget and as a card of a plugin's page: what
 * `fmt.table` takes, kept by its rules, and the row and the column it marks.
 */
class TableCardTest {
    private fun page(vararg cards: Map<String, Any?>) =
        PageParser.parse(mapOf("title" to "Habits", "cards" to cards.toList()), { it.replace("s3cret", "•••") }, { it })

    private fun table(vararg fields: Pair<String, Any?>): WidgetSpec.Table =
        page(mapOf("kind" to "table", *fields)).cards.single().spec as WidgetSpec.Table

    private fun refused(vararg fields: Pair<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { page(mapOf("kind" to "table", *fields)) }.message

    private val habits = listOf(
        listOf("Habit", "Streak", "Longest"),
        listOf("Floss", "4 days", "12 days"),
        listOf("Read", "1 day", "9 days"),
    )

    @Test
    fun aPageCardMayBeATable() {
        val card = page(mapOf("kind" to "table", "title" to "The last 30 days", "rows" to habits, "header" to true, "align" to "LRR"))
            .cards.single()
        val spec = card.spec as WidgetSpec.Table
        assertEquals("The last 30 days", spec.base.title)
        assertEquals(habits, spec.rows)
        assertTrue(spec.header)
        assertEquals("lrr", spec.align)
        assertEquals(WidgetKind.TABLE, WidgetJson.kindOf(spec))
        // Without header and align: none.
        val plain = table("rows" to habits)
        assertFalse(plain.header)
        assertNull(plain.align)
        assertNull(plain.base.title)
    }

    /** The rows are kept as `fmt.table` keeps them: 50 and the header, 8 cells a row, each one line. */
    @Test
    fun itKeepsWhatFmtTableKeeps() {
        val many = List(60) { listOf("Row $it") }
        assertEquals(StyledText.TABLE_ROWS + 1, table("rows" to many, "header" to true).rows.size)
        assertEquals(StyledText.TABLE_ROWS, table("rows" to many).rows.size)
        assertEquals(StyledText.TABLE_COLUMNS, table("rows" to listOf(List(10) { "c$it" })).rows.single().size)
        // A row may be shorter than the others: its cells keep their places.
        assertEquals(listOf(listOf("a", "b"), listOf("c")), table("rows" to listOf(listOf("a", "b"), listOf("c"))).rows)
        // Numbers become text, nothing an empty cell, a line break a space, a secret is masked.
        assertEquals(
            listOf("3", "2.5", "", "two lines", "key •••"),
            table("rows" to listOf(listOf(3, 2.5, null, "two\nlines", "key s3cret"))).rows.single(),
        )
        // A long cell is cut at 80, with "…".
        val long = table("rows" to listOf(listOf("x".repeat(100)))).rows.single().single()
        assertEquals(WidgetParser.MAX_CELL, long.length)
        assertTrue(long.endsWith("…"))
        // No rows: a table with nothing to show.
        assertEquals(emptyList<List<String>>(), table("rows" to emptyList<Any>()).rows)
    }

    /** A cell keeps the styles a list row's texts keep: bold stays, a link keeps its words. */
    @Test
    fun aCellKeepsTheStylesACardDraws() {
        val bold = StyledText.wrap(StyledText.Style.BOLD, "Floss")
        val link = "see " + StyledText.link("https://example.com/x", "here")
        val (b, l) = table("rows" to listOf(listOf(bold, link))).rows.single()
        assertEquals("Floss", StyledText.plain(b))
        assertTrue(StyledText.hasMarker(b))
        assertEquals("see here", StyledText.plain(l))
        assertEquals(emptyList<Pair<String, String>>(), StyledText.linkTexts(l))
    }

    @Test
    fun aMistakeIsAnErrorThatSaysWhatToPass() {
        assertEquals(
            "page: card 1: rows is needed: a list of rows, each a list of cells, as fmt.table takes them",
            refused("title" to "Habits"),
        )
        assertEquals(
            "page: card 1: rows must be a list of rows, each a list of cells; row 2 is 'Read'",
            refused("rows" to listOf(listOf("Floss"), "Read")),
        )
        assertEquals("page: card 1: cell 2 of row 1 must be text, not a table", refused("rows" to listOf(listOf("Floss", mapOf("a" to 1)))))
        assertEquals(
            "page: card 1: align must be a letter for each column, l or r, such as \"lrr\", not 'lcr'",
            refused("rows" to habits, "align" to "lcr"),
        )
        assertEquals("page: card 1: header must be true or false, not 'yes'", refused("rows" to habits, "header" to "yes"))
        assertEquals("page: card 1: a table takes no size: it is as tall as its rows", refused("rows" to habits, "size" to "4x2"))
    }

    /** A page's table takes the fields every card has. */
    @Test
    fun itTakesTheCommonFields() {
        val base = table(
            "title" to "Habits", "rows" to habits, "badge" to "3", "note" to "Today", "footer" to "This month", "tap" to mapOf("args" to "all"),
            "menu" to listOf(mapOf("label" to "Clear", "args" to "clear")),
        ).base
        assertEquals("3", base.badge)
        assertEquals("Today", base.note)
        assertEquals("This month", base.footer)
        assertEquals(WidgetTap(args = "all"), base.tap)
        assertEquals("Clear", base.menu.single().label)
    }

    /** Lua's `{ "Read", nil, 5 }` keeps no nil: it arrives with the keys 1 and 3, and its second cell is empty. */
    @Test
    fun aNilInALuaRowIsAnEmptyCell() {
        val rows = Json.normalizeLua(mapOf(1.0 to mapOf(1.0 to "Read", 3.0 to 5.0), 2.0 to mapOf(1.0 to "Walk", 2.0 to "yes", 3.0 to 2.0)))
        assertEquals(listOf(listOf("Read", "", "5"), listOf("Walk", "yes", "2")), table("rows" to rows).rows)
        assertEquals(
            "page: card 1: rows must be a list of rows, each a list of cells; row 1 is a table",
            refused("rows" to listOf(mapOf("name" to "Read"))),
        )
    }

    /** `mark` is a row from 1 after the header, `strong` a column from 1. One that isn't there marks nothing. */
    @Test
    fun itMarksARowAndAColumn() {
        val spec = table("rows" to habits, "header" to true, "mark" to 2, "strong" to 3)
        assertEquals(2, spec.mark)
        assertEquals(3, spec.strong)
        assertNull(table("rows" to habits, "header" to true, "mark" to 3).mark)
        assertEquals(3, table("rows" to habits, "mark" to 3).mark)
        assertNull(table("rows" to habits, "strong" to 4).strong)
        assertEquals("page: card 1: mark must be a whole number from 1, the row to mark, not 0", refused("rows" to habits, "mark" to 0))
        assertEquals(
            "page: card 1: strong must be a whole number from 1, the column to draw bold, not 1.5",
            refused("rows" to habits, "strong" to 1.5),
        )
    }

    /** A widget may be a table, named by its description or by its `@widget` line. */
    @Test
    fun aWidgetMayBeATable() {
        val raw = mapOf("kind" to "table", "rows" to habits, "header" to true)
        val spec = WidgetParser.parse(raw, WidgetKind.STAT, { it }, { it })
        assertEquals(WidgetSpec.Table(WidgetBase(), habits, header = true), spec)
        assertEquals(spec, WidgetParser.parse(raw - "kind", WidgetKind.TABLE, { it }, { it }))
        assertEquals(WidgetKind.TABLE, WidgetKind.named("Table"))
        assertTrue(WidgetKind.TABLE in WidgetKind.forScripts)
    }

    /** It reads back from a page's stored form and from a widget's. */
    @Test
    fun itsStoredFormReadsBack() {
        val shown = page(
            mapOf("kind" to "stat", "value" to 4),
            mapOf("kind" to "table", "title" to "Days", "rows" to habits, "header" to true, "align" to "lr", "mark" to 1, "strong" to 2),
        )
        assertEquals(shown, PageJson.decode(PageJson.encode(shown)))
        val spec = shown.cards[1].spec
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
    }
}
