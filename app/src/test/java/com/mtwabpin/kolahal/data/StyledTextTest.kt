// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.data.StyledText.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Styled text in log lines: what the log draws, and the plain text everything else sees. */
class StyledTextTest {
    private fun styles(text: String) =
        StyledText.lines(text).flatMap { it.spans }.associate { it.text to it.styles }

    @Test
    fun stylesWrapPiecesOfALine() {
        val text =
            StyledText.wrap(Style.BOLD, "12") + " new · " + StyledText.wrap(Style.CODE, "v0.11.4")
        assertTrue(StyledText.has(text))
        assertEquals(
            mapOf(
                "12" to setOf(Style.BOLD),
                " new · " to emptySet(),
                "v0.11.4" to setOf(Style.CODE)
            ), styles(text)
        )
        assertEquals("12 new · v0.11.4", StyledText.plain(text))
    }

    @Test
    fun stylesNest() {
        val text = StyledText.wrap(Style.BOLD, "a " + StyledText.wrap(Style.ITALIC, "b") + " c")
        assertEquals(setOf(Style.BOLD, Style.ITALIC), styles(text)["b"])
        assertEquals(setOf(Style.BOLD), styles(text)["a "])
    }

    @Test
    fun plainTextIsLeftAlone() {
        val text = "Show HN: *nix tools in __50__ lines"
        assertFalse(StyledText.has(text))
        assertEquals(text, StyledText.plain(text))
        assertEquals(
            listOf(StyledText.Line(0, "", listOf(StyledText.Span(text, emptySet())))),
            StyledText.lines(text)
        )
    }

    /** A script that cuts a styled string: the style runs on to the end, half a marker is dropped. */
    @Test
    fun aStringCutShortStillReads() {
        val open = StyledText.open(Style.BOLD) + "bold and on"
        assertEquals(setOf(Style.BOLD), styles(open)["bold and on"])
        val half = StyledText.wrap(Style.STRIKE, "gone").dropLast(1)
        assertEquals("gone", StyledText.plain(half))
        assertFalse(StyledText.plain(half).any { it.isSurrogate() })
    }

    @Test
    fun colorsByRoleNest() {
        val text = StyledText.color(
            StyledText.ColorRole.BAD,
            "down " + StyledText.color(StyledText.ColorRole.MUTED, "(2m)") + " now"
        )
        val spans = StyledText.lines(text).single().spans
        assertEquals(
            listOf(StyledText.ColorRole.BAD, StyledText.ColorRole.MUTED, StyledText.ColorRole.BAD),
            spans.map { it.color })
        assertEquals("down (2m) now", StyledText.plain(text))
        assertEquals(StyledText.ColorRole.GOOD, StyledText.ColorRole.named(" Good "))
        assertEquals(null, StyledText.ColorRole.named("#ff0000"))
    }

    /** fmt.table: one line per row; each cell keeps its pieces and its side; the header is marked. */
    @Test
    fun tables() {
        val t = StyledText.table(
            listOf(
                listOf("Coin", "Price"),
                listOf("BTC", StyledText.color(StyledText.ColorRole.GOOD, "64,210")),
                listOf("ETH")
            ),
            header = true, align = "lr",
        )
        val rows = StyledText.lines(t).map { it.row!! }
        assertEquals(listOf(true, false, false), rows.map { it.header })
        assertEquals(
            listOf("Coin", "Price"),
            rows[0].cells.map { c -> c.spans.joinToString("") { it.text } })
        assertEquals(listOf(false, true), rows[1].cells.map { it.right })
        assertEquals(StyledText.ColorRole.GOOD, rows[1].cells[1].spans.single().color)
        // A short row gets empty cells, so every row has as many as the widest.
        assertEquals(2, rows[2].cells.size)
        assertEquals("Coin\tPrice\nBTC\t64,210\nETH\t", StyledText.plain(t))
    }

    /** A cell is one line, styles stay in their cell, and a table in a cell can't add rows or cells. */
    @Test
    fun aCellStaysACell() {
        val inner = StyledText.table(listOf(listOf("x", "y")), header = false)
        val t = StyledText.table(
            listOf(
                listOf(
                    StyledText.open(Style.BOLD) + "open",
                    "two\nlines",
                    inner
                )
            ), header = false
        )
        val row = StyledText.lines(t).single().row!!
        assertEquals(3, row.cells.size)
        assertEquals(setOf(Style.BOLD), row.cells[0].spans.single().styles)
        assertEquals(emptySet<Style>(), row.cells[1].spans.single().styles)
        assertEquals("two lines", row.cells[1].spans.single().text)
        assertEquals("xy", row.cells[2].spans.joinToString("") { it.text })
    }

    /**
     * A row mark with no cell after it, as a cut string or a web page's text may hold, makes no row: its words
     * are an ordinary line, and a line always reads as one line. A cell mark inside a link's address is no cell.
     */
    @Test
    fun aRowWithoutCellsIsAnOrdinaryLine() {
        val cell = String(Character.toChars(StyledText.BASE + 0x14))
        for (mark in listOf(0x12, 0x13).map { String(Character.toChars(StyledText.BASE + it)) }) {
            assertEquals(listOf(StyledText.Line(0, "", emptyList())), StyledText.lines(mark))
            val line = StyledText.lines(mark + "hello").single()
            assertEquals(null, line.row)
            assertEquals("hello", line.spans.single().text)
            assertEquals("hello", StyledText.plain(mark + "hello"))
            val address = String(Character.toChars(StyledText.LINK)) + "https://a.example/$cell" + String(Character.toChars(StyledText.LINK_TEXT))
            assertEquals(null, StyledText.lines(mark + address + "a").single().row)
            // With a cell it is a row, though the cell is empty.
            assertEquals(1, StyledText.lines(mark + cell).single().row!!.cells.size)
        }
    }

    /** Up to 8 columns and 50 rows besides the header; more rows end with a "+N more" line. */
    @Test
    fun aTableHasLimits() {
        val t = StyledText.table(List(60) { r -> List(10) { c -> "$r.$c" } }, header = true)
        val lines = StyledText.lines(t)
        assertEquals(52, lines.size)
        assertEquals(8, lines.first().row!!.cells.size)
        assertEquals(null, lines.last().row)
        assertEquals("+9 more", lines.last().spans.single().text)
        // A row that [StyledText.table] didn't write is read with as many cells, and a chart with as many labels as columns.
        val cell = String(Character.toChars(StyledText.CELL))
        assertEquals(8, StyledText.lines(String(Character.toChars(StyledText.BASE + 0x12)) + cell.repeat(300)).single().row!!.cells.size)
        val chart = String(Character.toChars(StyledText.COLUMNS)) + "1" + cell + "said" + cell.repeat(300)
        assertEquals(StyledText.COLUMNS_MAX, StyledText.lines(chart).single().columns!!.labels.size)
    }

    /** A body splits before its table: the text above it, then the table and what follows. */
    @Test
    fun aBodySplitsAtItsTable() {
        val table = StyledText.table(listOf(listOf("a")), header = false)
        assertEquals("plain" to null, StyledText.splitAtBlocks("plain"))
        assertEquals("above" to "$table\nbelow", StyledText.splitAtBlocks("above\n$table\nbelow"))
        assertTrue(StyledText.hasBlock(table))
        assertFalse(StyledText.hasBlock(StyledText.list(listOf("a"), numbered = false)))
        assertEquals("", StyledText.table(emptyList(), header = true))
    }

    @Test
    fun lists() {
        val bullets = StyledText.list(listOf("milk", "bread"), numbered = false)
        assertEquals("• milk\n• bread", StyledText.plain(bullets))
        assertEquals(listOf(1, 1), StyledText.lines(bullets).map { it.level })
        val numbered =
            StyledText.list(listOf("eggs", StyledText.wrap(Style.BOLD, "tea")), numbered = true)
        assertEquals("1. eggs\n2. tea", StyledText.plain(numbered))
        assertEquals(listOf("1.", "2."), StyledText.lines(numbered).map { it.prefix })
        assertEquals(
            "  ◦ skim",
            StyledText.plain(StyledText.list(listOf("skim"), numbered = false, level = 2))
        )
    }

    /** Text from outside loses every marker, and nothing else: no bullet for an item mark, emoji kept. */
    @Test
    fun stripTakesOutTheMarkersOnly() {
        val styled = StyledText.wrap(Style.BOLD, "Win") + " a " + StyledText.color(
            StyledText.ColorRole.BAD,
            "prize"
        ) + " 😀"
        assertEquals("Win a prize 😀", StyledText.strip(styled))
        assertEquals(
            "milk",
            StyledText.strip(StyledText.list(listOf("milk"), numbered = false)).trim()
        )
        assertFalse(StyledText.has(StyledText.strip(styled)))
        val plain = "No styles here 😀"
        assertSame(plain, StyledText.strip(plain))
    }

    /** A plugin's code with a link marker in it shows whole: each marker is a visible character, and nothing after it is hidden. */
    @Test
    fun shownHidesNoPartOfTheText() {
        val (start, end) = StyledText.link("https://a.example", "x").let { it.substring(0, 2) to it.substringAfter("example").take(2) }
        val shown = StyledText.shown("--[[$start]] evil() --[[$end]] 😀\nlocal a = 1")
        assertEquals("--[[�]] evil() --[[�]] 😀\nlocal a = 1", shown)
        assertEquals(shown, StyledText.plain(shown))
        assertSame("local a = 1", StyledText.shown("local a = 1"))
    }
}

/** fmt.tag, fmt.link, fmt.bar, fmt.bars and fmt.ranges: what the log draws, and the plain text everything else sees. */
class StyledTextBlocksTest {
    private val good = StyledText.ColorRole.GOOD

    @Test
    fun aTagIsAStyleWithAColor() {
        val text = StyledText.tag(StyledText.ColorRole.BAD, "LIVE\nnow") + " IND v NZ"
        val (tag, rest) = StyledText.lines(text).single().spans
        assertEquals("LIVE now", tag.text)
        assertEquals(setOf(Style.TAG), tag.styles)
        assertEquals(StyledText.ColorRole.BAD, tag.color)
        assertEquals(" IND v NZ", rest.text)
        assertEquals("LIVE now IND v NZ", StyledText.plain(text))
    }

    @Test
    fun aLinkCarriesItsAddressAndShowsItsText() {
        val text = "412 " + StyledText.link(
            "https://example.org/a b",
            "A story"
        ) + " · " + StyledText.link("https://news.ycombinator.com/item?id=1", "138 comments")
        val spans = StyledText.lines(text).single().spans
        assertEquals(listOf("412 ", "A story", " · ", "138 comments"), spans.map { it.text })
        assertEquals(
            listOf(
                null,
                "https://example.org/ab",
                null,
                "https://news.ycombinator.com/item?id=1"
            ), spans.map { it.url })
        assertEquals("412 A story · 138 comments", StyledText.plain(text))
        assertEquals("412 A story · 138 comments", StyledText.strip(text))
        assertEquals(
            listOf("https://example.org/ab", "https://news.ycombinator.com/item?id=1"),
            StyledText.linkTexts(text).map { it.second })
    }

    /** Styles work inside a link's text; a link inside a link's text is dropped. */
    @Test
    fun linksKeepStylesAndDontNest() {
        val inner = StyledText.link("https://b.example", "inner")
        val text = StyledText.link(
            "https://a.example",
            StyledText.wrap(Style.BOLD, "bold") + " and " + inner
        )
        val spans = StyledText.lines(text).single().spans
        assertEquals(listOf("bold", " and inner"), spans.map { it.text })
        assertEquals(setOf("https://a.example"), spans.map { it.url }.toSet())
        assertEquals(setOf(Style.BOLD), spans[0].styles)
    }

    /** The log checks each address: one it keeps can change, one it drops leaves its text as plain text. */
    @Test
    fun mapLinksChangesOrDropsAddresses() {
        val text = StyledText.link(
            "javascript:alert(1)",
            "bad"
        ) + " " + StyledText.link("https://ok.example", "ok") + " end"
        val mapped = StyledText.mapLinks(text) { if (it.startsWith("https://")) "$it/" else null }
        val spans = StyledText.lines(mapped).single().spans
        assertEquals(listOf("bad ", "ok", " end"), spans.map { it.text })
        assertEquals(listOf(null, "https://ok.example/", null), spans.map { it.url })
        assertEquals(listOf("https://ok.example/"), StyledText.linkTexts(mapped).map { it.second })
    }

    @Test
    fun aBarIsALineWithNoText() {
        val body = "Unhealthy\n" + StyledText.bar(168.0, 300.0, StyledText.ColorRole.BAD)
        val (text, bar) = StyledText.lines(body)
        assertEquals("Unhealthy", text.spans.single().text)
        val m = bar.meter!!
        assertEquals(0f, m.from)
        assertEquals(0.56f, m.to, 0.001f)
        assertEquals(StyledText.ColorRole.BAD, m.color)
        assertEquals("Unhealthy", StyledText.plain(body))
        assertEquals(
            "Unhealthy" to StyledText.bar(168.0, 300.0, StyledText.ColorRole.BAD),
            StyledText.splitAtBlocks(body)
        )
        assertTrue(StyledText.hasBlock(body))
        assertEquals(null, bar.row)
    }

    /** Past the end, below zero, not a number, no scale: the bar stays between empty and full. */
    @Test
    fun aBarStaysInItsTrack() {
        fun to(s: String) = StyledText.lines(s).single().meter!!.to
        assertEquals(1f, to(StyledText.bar(5.0)))
        assertEquals(0f, to(StyledText.bar(-1.0)))
        assertEquals(0f, to(StyledText.bar(Double.NaN)))
        assertEquals(0f, to(StyledText.bar(3.0, 0.0)))
        assertEquals(0.5f, to(StyledText.bar(0.5)))
    }

    @Test
    fun barsShareOneScale() {
        val body = StyledText.bars(
            listOf(
                StyledText.BarRow("Mon", 42.0),
                StyledText.BarRow("Tue", 21.0, "21 unlocks")
            ), color = good
        )
        val meters = StyledText.lines(body).map { it.meter!! }
        assertEquals(listOf(1f, 0.5f), meters.map { it.to })
        assertEquals(listOf("Mon", "Tue"), meters.map { m -> m.label.joinToString("") { it.text } })
        assertEquals(
            listOf("42", "21 unlocks"),
            meters.map { m -> m.end.joinToString("") { it.text } })
        assertEquals(setOf(good), meters.map { it.color }.toSet())
        assertEquals("Mon\t42\nTue\t21 unlocks", StyledText.plain(body))
        // A set top.
        assertEquals(
            0.42f,
            StyledText.lines(StyledText.bars(listOf(StyledText.BarRow("a", 42.0)), max = 100.0))
                .single().meter!!.to,
            0.001f
        )
    }

    @Test
    fun rangesRunFromLowToHigh() {
        val body = StyledText.ranges(
            listOf(
                StyledText.RangeRow("Sat", 23.0, 31.0),
                StyledText.RangeRow("Sun", 30.0, 22.0),
                StyledText.RangeRow("Mon", 20.0, 25.0)
            ),
            unit = "°",
        )
        val meters = StyledText.lines(body).map { it.meter!! }
        // The scale runs from the lowest low (20) to the highest high (31). A row given high first is turned round.
        assertEquals(3f / 11, meters[0].from, 0.001f)
        assertEquals(1f, meters[0].to, 0.001f)
        assertEquals(2f / 11, meters[1].from, 0.001f)
        assertEquals(10f / 11, meters[1].to, 0.001f)
        assertEquals(0f, meters[2].from)
        assertEquals("Sat\t23°\t31°\nSun\t22°\t30°\nMon\t20°\t25°", StyledText.plain(body))
    }

    /** A bar's texts are one line each and can't start rows or bars; more than 50 rows end with "+N more". */
    @Test
    fun barsHaveLimits() {
        val body = StyledText.bars(List(60) {
            StyledText.BarRow(
                "row\n$it" + StyledText.bar(1.0),
                it.toDouble()
            )
        })
        val lines = StyledText.lines(body)
        assertEquals(51, lines.size)
        assertEquals("row 0", lines.first().meter!!.label.joinToString("") { it.text })
        assertEquals("+10 more", lines.last().spans.single().text)
        assertEquals("", StyledText.bars(emptyList()))
    }

    @Test
    fun numbersReadAsWritten() {
        assertEquals("42", StyledText.number(42.0))
        assertEquals("3.5", StyledText.number(3.5))
        assertEquals("0.125", StyledText.number(0.1249999))
        assertEquals("-2", StyledText.number(-2.0))
    }

    /** fmt.stats: values with their labels, as a line of its own; plain text reads "24° Tokyo · 60% humidity". */
    /** A column chart: its heights on one scale, its labels and its words; plain text keeps the words only. */
    @Test
    fun columnsAreAChartWithWords() {
        val chart = StyledText.columns(
            listOf(0.0, 30.0, 60.0, 15.0),
            listOf("00", "Now"),
            "Chrome by hour today: 01:00 30m, 02:00 60m"
        )
        val body = "Today\n" + chart + "\nlater"
        val line = StyledText.lines(body)[1].columns!!
        assertEquals(listOf(0f, 0.5f, 1f, 0.25f), line.heights)
        assertEquals(listOf("00", "Now"), line.labels.map { l -> l.joinToString("") { it.text } })
        assertEquals(
            "Today\nChrome by hour today: 01:00 30m, 02:00 60m\nlater",
            StyledText.plain(body)
        )
        assertTrue(StyledText.hasBlock(chart))
        assertEquals("Today" to chart + "\nlater", StyledText.splitAtBlocks(body))
        // Only the newest columns are kept; nothing to scale is all 0.
        assertEquals(
            StyledText.COLUMNS_MAX,
            StyledText.lines(StyledText.columns(List(100) { it.toDouble() }, emptyList(), "x"))
                .single().columns!!.heights.size
        )
        assertEquals(
            listOf(0f, 0f),
            StyledText.lines(StyledText.columns(listOf(0.0, 0.0), emptyList(), "x"))
                .single().columns!!.heights
        )
        assertEquals("", StyledText.columns(emptyList(), emptyList(), "x"))
        // Slots past the values stay empty: the hours still to come.
        assertEquals(
            listOf(1f, null, null),
            StyledText.lines(StyledText.columns(listOf(5.0), emptyList(), "x", slots = 3))
                .single().columns!!.heights
        )
    }

    @Test
    fun statsAreALineOfBigNumbers() {
        val body = "Now\n" + StyledText.stats(
            listOf(
                "24°" to "Tokyo, clear",
                StyledText.color(StyledText.ColorRole.GOOD, "60%") to "humidity",
                "12" to ""
            )
        ) + "\nlater"
        val lines = StyledText.lines(body)
        val stats = lines[1].stats!!
        assertEquals(
            listOf("24°", "60%", "12"),
            stats.map { s -> s.value.joinToString("") { it.text } })
        assertEquals(
            listOf("Tokyo, clear", "Humidity", ""),
            stats.map { s -> s.label.joinToString("") { it.text } })
        assertEquals(StyledText.ColorRole.GOOD, stats[1].value.single().color)
        assertEquals("Now\n24° Tokyo, clear · 60% Humidity · 12\nlater", StyledText.plain(body))
        assertTrue(StyledText.hasBlock(body))
        assertEquals(
            "Now" to StyledText.stats(
                listOf(
                    "24°" to "Tokyo, clear",
                    StyledText.color(StyledText.ColorRole.GOOD, "60%") to "humidity",
                    "12" to ""
                )
            ) + "\nlater", StyledText.splitAtBlocks(body)
        )
        // Up to 5; a value is one line.
        assertEquals(
            5,
            StyledText.lines(StyledText.stats(List(7) { "v$it\nx" to "l" })).single().stats!!.size
        )
        assertEquals(
            "v0 x",
            StyledText.lines(StyledText.stats(listOf("v0\nx" to "l")))
                .single().stats!!.single().value.single().text
        )
        assertEquals("", StyledText.stats(emptyList()))
    }

    // ---- styled text outside the log: a widget's text ----------------------------------------

    private fun bold(s: String) = StyledText.wrap(Style.BOLD, s)
    private fun italic(s: String) = StyledText.wrap(Style.ITALIC, s)
    private fun green(s: String) = StyledText.color(StyledText.ColorRole.GOOD, s)

    /** Each piece of [text] as (words, styles, color). */
    private fun pieces(text: String) =
        StyledText.lines(text).flatMap { it.spans }.map { Triple(it.text, it.styles, it.color) }

    /** The styles of each piece of [text], by its words. */
    private fun stylesIn(text: String) =
        StyledText.lines(text).flatMap { it.spans }.associate { it.text to it.styles }

    /** inline keeps bold, italic, underline, strike and colors, and what the text shows stays the same. */
    @Test
    fun inlineKeepsWeightSlantLinesAndColor() {
        val text = "a " + bold("b") + " " + italic("c") + " " + StyledText.wrap(
            Style.UNDERLINE,
            "d"
        ) + " " + StyledText.wrap(Style.STRIKE, "e") + " " + green("f") + " g"
        val kept = StyledText.inline(text)
        assertEquals("a b c d e f g", StyledText.plain(kept))
        assertEquals(
            listOf(
                Triple("a ", emptySet(), null),
                Triple("b", setOf(Style.BOLD), null),
                Triple(" ", emptySet(), null),
                Triple("c", setOf(Style.ITALIC), null),
                Triple(" ", emptySet(), null),
                Triple("d", setOf(Style.UNDERLINE), null),
                Triple(" ", emptySet(), null),
                Triple("e", setOf(Style.STRIKE), null),
                Triple(" ", emptySet(), null),
                Triple("f", emptySet<Style>(), StyledText.ColorRole.GOOD),
                Triple(" g", emptySet(), null),
            ),
            pieces(kept),
        )
        // Plain text is left alone: the same object comes back.
        assertSame("no styles", StyledText.inline("no styles"))
        // Every color role stays.
        StyledText.ColorRole.entries.forEach {
            assertEquals(
                it,
                pieces(StyledText.inline(StyledText.color(it, "x"))).single().third
            )
        }
    }

    /** `fmt.mono` stays on a card with the other styles, however they are nested, and older texts keep their markers. */
    @Test
    fun monoIsAStyleOfItsOwn() {
        fun mono(s: String) = StyledText.wrap(Style.MONO, s)
        val all = setOf(Style.BOLD, Style.MONO)
        for (text in listOf(bold(mono(green("Fe"))), green(mono(bold("Fe"))), mono(green(bold("Fe"))))) {
            assertEquals(listOf(Triple("Fe", all, StyledText.ColorRole.GOOD)), pieces(StyledText.inline(text)))
            assertEquals("Fe", StyledText.plain(text))
            assertEquals("Fe", StyledText.strip(text))
        }
        assertEquals(6, Style.MONO.ordinal)
        assertTrue("its markers are before a list item's", StyledText.close(Style.MONO).codePointAt(0) < StyledText.item(1).codePointAt(0))
    }

    /** What only the log draws loses its marks and keeps its words: a link, a tag, a code chip, a table, a bar, big numbers, a list. */
    @Test
    fun inlineDropsWhatOnlyTheLogDraws() {
        val link = StyledText.inline(
            "see " + StyledText.link(
                "https://example.com/x",
                bold("the page")
            ) + " now"
        )
        assertEquals("see the page now", StyledText.plain(link))
        assertEquals(emptyList<String>(), StyledText.linkTexts(link).map { it.second })
        assertFalse(link.contains("example.com"))
        assertEquals(setOf(Style.BOLD), stylesIn(link)["the page"])

        val tag = StyledText.inline(
            StyledText.tag(StyledText.ColorRole.BAD, "LIVE") + " " + StyledText.wrap(
                Style.CODE,
                "v1.2"
            )
        )
        assertEquals("LIVE v1.2", StyledText.plain(tag))
        // The tag's color stays. Its chip and the code's shade go.
        assertEquals(
            listOf(
                Triple("LIVE", emptySet<Style>(), StyledText.ColorRole.BAD),
                Triple(" v1.2", emptySet(), null)
            ), pieces(tag)
        )

        val blocks = "Top\n" + StyledText.table(
            listOf(listOf("a", bold("b")), listOf("c", "d")),
            header = false
        ) + "\n" +
                StyledText.meter(
                    0.0,
                    0.5,
                    StyledText.ColorRole.GOOD,
                    "Overs",
                    "",
                    "40/50"
                ) + "\n" + StyledText.bar(0.5) + "\n" +
                StyledText.stats(listOf("24°" to "Tokyo")) + "\n" + StyledText.list(
            listOf(
                "one",
                italic("two")
            ), numbered = true
        )
        val kept = StyledText.inline(blocks)
        assertEquals(StyledText.plain(blocks), StyledText.plain(kept))
        assertEquals(
            "Top\na\tb\nc\td\nOvers\t40/50\n24° Tokyo\n1. one\n2. two",
            StyledText.plain(kept)
        )
        assertFalse(StyledText.hasBlock(kept))
        assertTrue(
            StyledText.lines(kept)
                .all { it.level == 0 && it.row == null && it.meter == null && it.stats == null })
        // A style inside a list item stays. A style inside a table cell goes with the table.
        assertEquals(setOf(Style.ITALIC), stylesIn(kept)["two"])
        assertTrue(pieces(kept).none { it.first == "b" })
    }

    /** inline gives one fixed form: run again on its own result, it changes nothing. Nothing is left open. */
    @Test
    fun inlineGivesTheSameTextWhenRunTwice() {
        val nested = bold("a " + italic("b " + green("c") + " d") + " e") + green(
            "f " + StyledText.color(
                StyledText.ColorRole.BAD,
                "g"
            ) + " h"
        )
        val open =
            StyledText.open(Style.BOLD) + "left open\n" + StyledText.open(Style.ITALIC) + "second line" + StyledText.close(
                Style.STRIKE
            )
        val stray =
            "x" + StyledText.close(Style.BOLD) + "y" + StyledText.item(1) + "z" + StyledText.link(
                "https://example.com",
                ""
            ) + bold("")
        val mixed = StyledText.tag(StyledText.ColorRole.INFO, "NEW") + StyledText.link(
            "https://example.com",
            green("go")
        ) + "\n" + StyledText.list(listOf(bold("x")), numbered = false, level = 2)
        for (text in listOf(
            nested,
            open,
            stray,
            mixed,
            bold("a") + bold("b") + " " + bold("c"),
            "plain",
            "",
            "a\n\nb",
            green("multi\nline")
        )) {
            val once = StyledText.inline(text)
            assertEquals(once, StyledText.inline(once))
            assertEquals(StyledText.plain(text), StyledText.plain(once))
            // take leaves the form alone too.
            assertEquals(once, StyledText.take(once, 1000))
        }
        // Pieces with the same styles are one piece.
        assertEquals(
            bold("ab") + " " + bold("c"),
            StyledText.inline(bold("a") + bold("b") + " " + bold("c"))
        )
        // A style left open ends with its line, and goes on in the next: each line's piece is closed.
        assertEquals(
            bold("left open") + "\n" + StyledText.wrap(
                Style.BOLD,
                StyledText.wrap(Style.ITALIC, "second line")
            ), StyledText.inline(open)
        )
        // Styles are written in one order, the color outside.
        assertEquals(
            StyledText.inline(bold(italic(green("x")))),
            StyledText.inline(green(italic(bold("x"))))
        )
        assertEquals(green(bold(italic("x"))), StyledText.inline(italic(bold(green("x")))))
        // A marker with no words leaves nothing.
        assertEquals("xyz", StyledText.inline(stray))
    }

    /** Only the first styled pieces keep their styles, so markers can't make a short text long. */
    @Test
    fun inlineKeepsALimitedNumberOfStyledPieces() {
        val many = (1..50).joinToString(" ") { bold("w$it") }
        val kept = StyledText.inline(many)
        assertEquals(StyledText.plain(many), StyledText.plain(kept))
        assertEquals(32, pieces(kept).count { it.second.isNotEmpty() })
        assertEquals(setOf(Style.BOLD), stylesIn(kept)["w32"])
        assertTrue(StyledText.plain(kept).endsWith("w49 w50"))
        assertEquals(kept, StyledText.inline(kept))
        assertEquals(
            bold("a") + " b c",
            StyledText.inline(bold("a") + " " + italic("b") + " " + green("c"), maxRuns = 1)
        )
        assertEquals("a b", StyledText.inline(bold("a") + " " + italic("b"), maxRuns = 0))
        // 500 characters in the most styled pieces stay far under the 4000 units a stored text may have.
        val worst = (1..32).joinToString("") {
            StyledText.color(
                StyledText.ColorRole.WARN,
                bold(italic(StyledText.wrap(Style.UNDERLINE, StyledText.wrap(Style.STRIKE, "x"))))
            ) + "y"
        } + "z".repeat(436)
        assertEquals(500, StyledText.plain(worst).length)
        assertTrue(StyledText.inline(worst).length <= 500 + 32 * 20)
    }

    /** With tags, inline and take keep a tag with its color, as a list row's texts draw it; all else is as without. */
    @Test
    fun withTagsATagKeepsItsMark() {
        val live = StyledText.tag(StyledText.ColorRole.ACCENT, "67'")
        val text = "Arsenal v Chelsea " + live + " " + StyledText.link("https://example.com", bold("report"))
        val kept = StyledText.inline(text, tags = true)
        assertEquals(
            listOf(
                Triple("Arsenal v Chelsea ", emptySet(), null),
                Triple("67'", setOf(Style.TAG), StyledText.ColorRole.ACCENT),
                Triple(" ", emptySet(), null),
                Triple("report", setOf(Style.BOLD), null),
            ),
            pieces(kept),
        )
        // The tag is written as fmt.tag writes it, and the form is fixed.
        assertTrue(kept.startsWith("Arsenal v Chelsea $live "))
        assertEquals(kept, StyledText.inline(kept, tags = true))
        // Without tags, the same text loses the chip and keeps the tag's words and color.
        assertEquals(
            Triple("67'", emptySet<Style>(), StyledText.ColorRole.ACCENT),
            pieces(StyledText.inline(text))[1]
        )
        // A cut inside a tag closes it, and the tag keeps its mark.
        val cut = StyledText.take(StyledText.tag(StyledText.ColorRole.BAD, "LIVE NOW"), 4, tags = true)
        assertEquals(StyledText.tag(StyledText.ColorRole.BAD, "LIV…"), cut)
        assertEquals(StyledText.inline(cut), StyledText.take(StyledText.tag(StyledText.ColorRole.BAD, "LIVE NOW"), 4))
    }

    /** take counts what shows, not the markers, and ends a longer text in "…" with nothing left open. */
    @Test
    fun takeCutsWhatShowsAndClosesItsStyles() {
        // Plain text is cut as before.
        assertSame("short", StyledText.take("short", 5))
        assertEquals("abcd…", StyledText.take("abcdefgh", 5))
        assertEquals("a…", StyledText.take("a😀bc", 3))
        // Markers are not counted: 5 characters show, so nothing is cut.
        assertEquals(bold("ab") + green("cde"), StyledText.take(bold("ab") + green("cde"), 5))
        // A cut inside a styled piece: the "…" is in the piece, and the piece is closed.
        val cut = StyledText.take(bold("abcdef") + " tail", 4)
        assertEquals(bold("abc…"), cut)
        assertEquals("abc…", StyledText.plain(cut))
        // A cut between two pieces: the "…" goes with the piece before.
        assertEquals(bold("abc…"), StyledText.take(bold("abc") + italic("defgh"), 4))
        assertEquals("ab" + italic("c…"), StyledText.take("ab" + italic("cdefgh"), 4))
        // A cut never ends in half an emoji, also inside a styled piece.
        assertEquals(green("ab…"), StyledText.take(green("ab😀cd"), 4))
        // What shows is never longer than the limit.
        val long =
            (1..40).joinToString(" ") { if (it % 2 == 0) bold("word$it") else green("word$it") }
        for (max in listOf(1, 2, 7, 24, 60, 200)) {
            val taken = StyledText.take(StyledText.inline(long), max)
            assertEquals(max, StyledText.plain(taken).length)
            assertTrue(StyledText.plain(taken).endsWith("…"))
            assertEquals(taken, StyledText.inline(taken))
        }
        // Text that only the log draws comes back in inline's form, cut or not.
        assertEquals("go", StyledText.take(StyledText.link("https://example.com", "go"), 10))
        assertEquals(
            "LIV…",
            StyledText.plain(StyledText.take(StyledText.tag(StyledText.ColorRole.BAD, "LIVE NOW"), 4))
        )
    }

    /** hasMarker tells a marker from other private-use characters, which plain text may hold. */
    @Test
    fun hasMarkerFindsMarkersOnly() {
        assertTrue(StyledText.hasMarker(bold("a")))
        assertTrue(StyledText.hasMarker("a" + StyledText.close(Style.TAG)))
        assertTrue(StyledText.hasMarker(StyledText.link("https://example.com", "x")))
        assertTrue(StyledText.hasMarker(StyledText.bar(0.5)))
        assertFalse(StyledText.hasMarker("plain 😀 text"))
        assertFalse(StyledText.hasMarker(""))
        // A character next to the markers' range is no marker, though it starts with the same half.
        val near = String(Character.toChars(0x10FB80))
        assertTrue(StyledText.has(near))
        assertFalse(StyledText.hasMarker("a${near}b"))
        assertEquals("a${near}b", StyledText.inline("a${near}b"))
    }

    /** A label that stands on its own starts with a capital: its first visible letter, past styles and a link's address. */
    @Test
    fun aLabelStartsWithACapital() {
        assertEquals("Unlocks today", StyledText.capitalized("unlocks today"))
        assertEquals("Unlocks today", StyledText.capitalized("Unlocks today"))
        assertEquals("3 days ago", StyledText.capitalized("3 days ago"))
        assertEquals("iOS 18", StyledText.capitalized("iOS 18"))
        assertEquals(
            "macOS and eBay keep their capitals inside",
            "macOS update",
            StyledText.capitalized("macOS update")
        )
        assertEquals("eBay orders", StyledText.capitalized("eBay orders"))
        assertEquals("km/h", StyledText.capitalized("km/h"))
        assertEquals("kg", StyledText.capitalized("kg"))
        assertEquals("Été", StyledText.capitalized("été"))
        assertEquals("Bg", StyledText.capitalized("bg"))
        assertEquals("v1.2", StyledText.capitalized("v1.2"))
        assertEquals("x86 build", StyledText.capitalized("x86 build"))
        // A domain or a file name is written as it is; a dot that ends a sentence is no such word.
        assertEquals("aqicn.org", StyledText.capitalized("aqicn.org"))
        assertEquals("explainxkcd.com", StyledText.capitalized("explainxkcd.com"))
        assertEquals("Done.", StyledText.capitalized("done."))
        assertEquals("In 3 days", StyledText.capitalized("in 3 days"))
        assertEquals("Min left", StyledText.capitalized("min left"))
        assertEquals("min", StyledText.capitalized("min"))
        assertEquals(" mph ", StyledText.capitalized(" mph "))
        assertEquals("", StyledText.capitalized(""))
        assertEquals(" É", StyledText.capitalized(" é"))
        assertEquals(
            StyledText.plain(
                StyledText.capitalized(
                    StyledText.link(
                        "https://x.org",
                        "read more"
                    )
                )
            ), "Read more"
        )
        assertEquals(
            StyledText.linkTexts(
                StyledText.capitalized(
                    StyledText.link(
                        "https://x.org",
                        "read more"
                    )
                )
            ), listOf("Read more" to "https://x.org")
        )
    }

    /**
     * A label that starts with a tag's chip keeps the chip's words as written, and nothing after the
     * chip is capitalized in its place. A tag later in the label leaves the first word to capitalize.
     */
    @Test
    fun aTagAtTheStartKeepsItsLetters() {
        val nightly = StyledText.tag(StyledText.ColorRole.MUTED, "nightly")
        assertEquals("$nightly build 41", StyledText.capitalized("$nightly build 41"))
        assertEquals(" $nightly build", StyledText.capitalized(" $nightly build"))
        val empty = StyledText.tag(StyledText.ColorRole.MUTED, "")
        assertEquals("An empty chip shows nothing to keep", "$empty Build", StyledText.capitalized("$empty build"))
        assertEquals("Build $nightly", StyledText.capitalized("build $nightly"))
        assertEquals(
            "A bold word is no chip",
            StyledText.wrap(Style.BOLD, "Rust") + " crate",
            StyledText.capitalized(StyledText.wrap(Style.BOLD, "rust") + " crate"),
        )
    }
}
