// LAST_UPDATED: [2026-12-12 Sat 01:19]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.ApiDocs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A table on a plugin's page (`kind = "table"`, [WidgetSpec.Table]): what `fmt.table` takes, kept by
 * its rules, on a page alone. `widget.show` refuses it, and the stored form reads it back only
 * within a page ([PageJson]).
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
        // Its title and nothing else of a widget's: no tap, menu or look.
        assertEquals(
            "page: card 1: a table card has no field 'tap'; use kind, title, rows, header, align",
            refused("rows" to habits, "tap" to mapOf("args" to "a")),
        )
    }

    /** A widget can't be a table, whether its description or its `@widget` line names it. */
    @Test
    fun aWidgetRefusesATable() {
        val raw = mapOf("kind" to "table", "rows" to habits)
        assertEquals(
            "widget: a table is for a plugin's page: show it with page.show",
            assertThrows(IllegalArgumentException::class.java) { WidgetParser.parse(raw, WidgetKind.STAT, { it }, { it }) }.message,
        )
        assertEquals(
            "widget: a table is for a plugin's page: show it with page.show",
            assertThrows(IllegalArgumentException::class.java) { WidgetParser.parse(raw - "kind", WidgetKind.TABLE, { it }, { it }) }.message,
        )
        assertNull(WidgetKind.named("table"))
        assertEquals(WidgetKind.TABLE, WidgetKind.named("Table", page = true))
        assertFalse(WidgetKind.TABLE in WidgetKind.forScripts)
    }

    /** A page keeps its table through its stored form; a widget's stored state never reads one back. */
    @Test
    fun onlyAPageReadsATableBack() {
        val shown = page(
            mapOf("kind" to "stat", "value" to 4),
            mapOf("kind" to "table", "title" to "Days", "rows" to habits, "header" to true, "align" to "lr"),
        )
        assertEquals(shown, PageJson.decode(PageJson.encode(shown)))
        val spec = shown.cards[1].spec
        val stored = WidgetJson.encode(spec)
        assertTrue(stored.isNotEmpty())
        assertNull(WidgetJson.decode(stored))
        assertEquals(spec, WidgetJson.decode(stored, page = true))
    }

    /** Its field names keep the rules every widget's field name keeps ([WidgetParser.FIELDS]). */
    @Test
    fun itsFieldNamesAreNoKeywords() {
        val names = WidgetFields.namesOf(WidgetFields.commonOf(WidgetKind.TABLE) + WidgetFields.ownOf(WidgetKind.TABLE))
        assertEquals(listOf("kind", "title", "rows", "header", "align"), names)
        assertEquals(emptySet<String>(), names.toSet() intersect (ApiDocs.luaKeywords + listOf("status", "notify")).toSet())
        assertTrue(names.all { Regex("[a-z][A-Za-z]*").matches(it) })
    }
}
