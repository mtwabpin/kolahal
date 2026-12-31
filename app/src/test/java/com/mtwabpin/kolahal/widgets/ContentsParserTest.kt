// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A `contents` card of a plugin's page: what the parser takes and refuses, which sections start open, and what it says is done. */
class ContentsParserTest {
    private fun page(card: Map<String, Any?>) =
        PageParser.parse(mapOf("title" to "Chemistry", "cards" to listOf(card)), { it.replace("s3cret", "•••") }, { it })

    private fun contents(vararg sections: Any?) = mapOf("kind" to "contents", "sections" to sections.toList())
    private fun section(vararg items: Any?, title: String = "Molecules") = mapOf("title" to title, "items" to items.toList())
    private fun item(title: String, vararg more: Pair<String, Any?>) = mapOf("title" to title) + more

    private fun parse(card: Map<String, Any?>) = page(card).cards.single().spec as WidgetSpec.Contents

    /** What the parser says of [card], after "page: card 1: ". */
    private fun refused(card: Map<String, Any?>): String {
        val said = assertThrows(IllegalArgumentException::class.java) { page(card) }.message.orEmpty()
        assertTrue(said, said.startsWith("page: card 1: "))
        return said.removePrefix("page: card 1: ")
    }

    private fun items(n: Int) = Array(n) { item("Item ${it + 1}") }

    @Test
    fun aContentsCardIsReadAndStored() {
        val given = contents(
            mapOf(
                "title" to "Molecules", "detail" to "2 lessons", "open" to true,
                "items" to listOf(
                    item("Atoms s3cret", "detail" to "Their parts", "done" to true),
                    item("Shells", "done" to 0.4, "now" to true, "tap" to mapOf("args" to "shells", "page" to "plugin")),
                ),
            ),
            section(item("Rust"), title = "Reactions"),
        )
        val spec = parse(given)
        assertEquals(
            WidgetSpec.Contents(
                WidgetBase(),
                listOf(
                    WidgetSpec.Section(
                        "Molecules", "2 lessons", open = true,
                        items = listOf(
                            WidgetSpec.SectionItem("Atoms •••", "Their parts", done = 1f),
                            WidgetSpec.SectionItem("Shells", done = 0.4f, now = true, tap = WidgetTap(args = "shells", toPage = true)),
                        ),
                    ),
                    WidgetSpec.Section("Reactions", items = listOf(WidgetSpec.SectionItem("Rust"))),
                ),
            ),
            spec,
        )
        val page = page(given)
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
    }

    /** As many items as a card may have fit into a page with a short text each: 35 characters of title, detail and args. */
    @Test
    fun sixHundredItemsFitIntoAPage() {
        val items = Array(60) { item("Fourteen chars", "detail" to "Twelve chars", "done" to 0.45, "tap" to mapOf("args" to "lesson 12", "page" to "plugin")) }
        val page = page(contents(*Array(10) { section(*items, title = "Section $it") }))
        val stored = PageJson.encode(page)
        assertTrue("${stored.length}", stored.toByteArray().size <= PageParser.MAX_BYTES)
        assertEquals(page, PageJson.decode(stored))
    }

    @Test
    fun doneIsHeldFromZeroToOne() {
        fun done(v: Any?) = parse(contents(section(item("a", "done" to v)))).sections[0].items[0].done
        assertEquals(1f, done(true))
        assertEquals(0f, done(false))
        assertEquals(1f, done(7))
        assertEquals(0f, done(-1))
        assertEquals(0.25f, done(0.25))
        assertNull(done(null))
        assertEquals("item 1 of sections: item 1 of items: done must be a number from 0 to 1, or true, not 'half'", refused(contents(section(item("a", "done" to "half")))))
    }

    /** Its texts are a list row's: as long, and cut. */
    @Test
    fun aLongTextIsCutAsARowsIs() {
        val spec = parse(contents(mapOf("title" to "x".repeat(200), "detail" to "y".repeat(200), "items" to listOf(item("z".repeat(200), "detail" to "w".repeat(200))))))
        val section = spec.sections[0]
        val lengths = listOf(section.title, section.detail, section.items[0].title, section.items[0].detail).map { it!!.length }
        assertEquals(listOf(WidgetParser.MAX_ROW_TITLE, WidgetParser.MAX_DETAIL, WidgetParser.MAX_ROW_TITLE, WidgetParser.MAX_DETAIL), lengths)
    }

    @Test
    fun theLimitsAreErrorsAndNotCuts() {
        // 60 sections, 60 items in one, 600 in all.
        assertEquals(60, parse(contents(*Array(60) { section(item("a"), title = "S$it") })).sections.size)
        assertEquals(600, parse(contents(*Array(10) { section(*items(60), title = "S$it") })).sections.sumOf { it.items.size })
        assertEquals("sections has 61 sections: give 60 at most", refused(contents(*Array(61) { section(item("a"), title = "S$it") })))
        assertEquals("item 2 of sections: items has 61 items: give 60 at most", refused(contents(section(item("a")), section(*items(61)))))
        assertEquals(
            "sections has 601 items: give 600 at most",
            refused(contents(*Array(10) { section(*items(60), title = "S$it") }, section(item("one more")))),
        )
        assertEquals("now is true on 2 items: give it to one at most", refused(contents(section(item("a", "now" to true)), section(item("b", "now" to true)))))
    }

    @Test
    fun aWrongFieldSaysWhereItIs() {
        for ((card, said) in listOf(
            mapOf("kind" to "contents") to "sections is needed: a list of sections, each { title, detail, open, items }",
            contents() to "sections is empty: give 1 to 60 sections",
            contents("Molecules") to "item 1 of sections: must be { title, detail, open, items }, not 'Molecules'",
            contents(mapOf("items" to listOf(item("a")))) to "item 1 of sections: title is needed: the section's name",
            contents(mapOf("title" to "a")) to "item 1 of sections: items is needed: a list of items, each { title, detail, done, now, tap }",
            contents(section()) to "item 1 of sections: items is empty: give 1 to 60 items",
            contents(section(mapOf("done" to 1))) to "item 1 of sections: item 1 of items: title is needed: the item's text",
            contents(section(item("a", "progress" to 1))) to "item 1 of sections: item 1 of items: no field 'progress'; use title, detail, done, now, tap",
            contents(section(item("a", "now" to 1))) to "item 1 of sections: item 1 of items: now must be true or false, not 1",
            contents(section(item("a", "tap" to mapOf("page" to "plugin")))) to "item 1 of sections: item 1 of items: tap: ",
            contents(section(item("a"))) + ("title" to "Contents") to "a contents widget has no field 'title'; use kind, sections",
            contents(section(item("a"))) + ("size" to "4x4") to "a contents card takes no size: it is as tall as its rows",
        )) refused(card).let { assertTrue("$it\n$said", it.startsWith(said)) }
    }

    @Test
    fun itIsAPagesAlone() {
        val card = contents(section(item("a")))
        val e = assertThrows(IllegalArgumentException::class.java) { WidgetParser.parse(card, WidgetKind.STAT, { it }, { it }) }
        assertEquals("widget: contents is a card of a page: show it with page.show", e.message)
        assertNull(WidgetJson.decode(WidgetJson.encode(parse(card))))
    }

    // ---- the words, and what starts open ------------------------------------------------------

    private fun at(done: Float?, now: Boolean = false) = WidgetSpec.SectionItem("a", done = done, now = now)
    private fun of(vararg sections: WidgetSpec.Section) = WidgetSpec.Contents(WidgetBase(), sections.toList())
    private fun with(vararg items: WidgetSpec.SectionItem, open: Boolean = false) = WidgetSpec.Section("s", open = open, items = items.toList())

    @Test
    fun aSectionCountsWhatIsDone() {
        assertEquals("3 of 6", ContentsWords.count(with(at(1f), at(1f), at(1f), at(0.99f), at(0f), at(null))))
        assertEquals("0 of 1", ContentsWords.count(with(at(null))))
        assertTrue(ContentsWords.hasDone(of(with(at(null)), with(at(0f)))))
        assertFalse(ContentsWords.hasDone(of(with(at(null)), with(at(null)))))
    }

    @Test
    fun anItemSaysHowMuchIsDone() {
        assertEquals("Done", ContentsWords.said(at(1f), rings = true))
        assertEquals("40% done", ContentsWords.said(at(0.4f), rings = true))
        assertEquals("Not done", ContentsWords.said(at(0f), rings = true))
        assertEquals("Not done", ContentsWords.said(at(null), rings = true))
        assertEquals("Current, 40% done", ContentsWords.said(at(0.4f, now = true), rings = true))
        assertEquals("Current, not done", ContentsWords.said(at(null, now = true), rings = true))
        assertEquals("Current", ContentsWords.said(at(null, now = true), rings = false))
        assertNull(ContentsWords.said(at(null), rings = false))
        // Begun is never 0%, and not done never 100%.
        assertEquals(listOf("1%", "99%", null, null, null), listOf(0.001f, 0.999f, 0f, 1f, null).map(ContentsWords::percent))
    }

    @Test
    fun theSectionWithNowStartsOpenElseTheFirst() {
        val plain = with(at(1f))
        val here = with(at(0f), at(0f, now = true))
        assertEquals(setOf(0), ContentsWords.startOpen(of(plain, plain)))
        assertEquals(setOf(1), ContentsWords.startOpen(of(plain, here, plain)))
        // `open` says it, on one or on several.
        assertEquals(setOf(0), ContentsWords.startOpen(of(with(at(1f), open = true), here)))
        assertEquals(setOf(0, 2), ContentsWords.startOpen(of(with(at(1f), open = true), here, with(at(0f), open = true))))
    }
}
