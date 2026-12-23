// LAST_UPDATED: [2026-12-23 Wed 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.logEntry
import com.mtwabpin.kolahal.terminal.Gutter
import com.mtwabpin.kolahal.terminal.LineModel
import com.mtwabpin.kolahal.terminal.LineOptions
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.terminal.lineModel
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.withValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How each kind of log line is drawn: its prefix, colors and weight, its details and body under it. */
class LogLineTextTest {
    private val indents = LineIndents(text = 10.sp, code = 12.sp, bullet = 8.sp)

    /** [entry] drawn as the log draws it, from its model. With [icon], its notification's icon is saved. */
    private fun render(
        entry: LogEntry,
        unread: Boolean = false,
        icon: Boolean = false,
        source: Boolean = true
    ): AnnotatedString {
        val shown =
            if (icon) entry.copy(ctx = entry.ctx + mapOf(LogContext.ICON to "chat")) else entry
        val model = lineModel(
            LogRow.Entry(shown, false, Gutter.COMMAND, unread = unread, showSource = source),
            LineOptions(TimeMode.OFF, 0),
            hasIcon = { icon },
        )
        return renderLine(model.body as LineModel.Body.Words, indents, model.source)
    }

    /** The style over [part] of [text]: what the spans that cover all of it say, merged. */
    private fun AnnotatedString.at(part: String) = spanStyles.filter { r ->
        val i = text.indexOf(part)
        i >= 0 && r.start <= i && r.end >= i + part.length
    }.map { it.item }.reduce { a, b -> a.merge(b) }

    @Test
    fun aCommandIsItsPromptAndItsLineInBold() {
        val text = render(logEntry(LogKind.COMMAND, "torch on"))
        assertEquals("$ torch on", text.text)
        assertEquals(Term.prompt, text.at("$ ").color)
        assertEquals(Term.fg, text.at("torch on").color)
        assertEquals(FontWeight.Bold, text.at("torch on").fontWeight)
    }

    /** An error shows in the error color, its styles taken off. */
    @Test
    fun anErrorIsPlainInItsColor() {
        val text = render(
            logEntry(
                LogKind.ERROR,
                "bad " + StyledText.wrap(StyledText.Style.BOLD, "thing")
            )
        )
        assertEquals("bad thing", text.text)
        assertEquals(Term.error, text.at("bad thing").color)
        assertTrue(text.spanStyles.none { it.item.fontWeight == FontWeight.Bold })
    }

    /** An info line's first line in its color, and the lines after it dimmed, as details under it. */
    @Test
    fun anInfoLinesDetailsAreDimmed() {
        val text = render(logEntry(LogKind.INFO, "Installed Clock\ncom.example.clock"))
        assertTrue(
            text.text,
            text.text.startsWith("Installed Clock") && text.text.endsWith("com.example.clock")
        )
        assertEquals(Term.info, text.at("Installed Clock").color)
        assertEquals(Term.dim, text.at("com.example.clock").color)
        // Two paragraphs: the details are indented as a block of their own.
        assertEquals(2, text.paragraphStyles.size)
    }

    /** A trailing profile tag takes its profile's color, in bold. */
    @Test
    fun aProfileTagIsInItsColor() {
        val text = render(logEntry(LogKind.OUTPUT, "Chrome [W]"))
        assertEquals(Term.profileColor(ProfileKind.WORK), text.at("[W]").color)
        assertEquals(FontWeight.Bold, text.at("[W]").fontWeight)
        assertEquals(Term.fg, text.at("Chrome").color)
        // Or before a last word with no space in it, as an update's ↑.
        val updated = render(logEntry(LogKind.INFO, "Updated Maps [W] ↑"))
        assertEquals("Updated Maps [W] ↑", updated.text)
        assertEquals(Term.profileColor(ProfileKind.WORK), updated.at("[W]").color)
        assertEquals(FontWeight.Bold, updated.at("[W]").fontWeight)
        assertEquals(Term.info, updated.at("Updated Maps").color)
        assertEquals(Term.info, updated.at("↑").color)
        // Only at the end: a bracket in the middle is text.
        val middle = render(logEntry(LogKind.OUTPUT, "a [W] b c"))
        assertTrue(middle.spanStyles.none { it.item.color == Term.profileColor(ProfileKind.WORK) })
    }

    /**
     * A script's line: unread gets a bullet, a title with a body is bold (a title alone isn't), a link
     * takes the link color, and its source ends it.
     */
    @Test
    fun aScriptLine() {
        val plain = render(logEntry(LogKind.SCRIPT, "News", source = "hn"))
        assertEquals("News · hn", plain.text)
        assertEquals(Term.script, plain.at("News").color)
        assertEquals(Term.dim, plain.at("hn").color)
        assertEquals(
            "unread",
            "• News · hn",
            render(logEntry(LogKind.SCRIPT, "News", source = "hn"), unread = true).text
        )
        assertEquals(
            "without its source",
            "News",
            render(logEntry(LogKind.SCRIPT, "News", source = "hn"), source = false).text
        )
        val alone = render(
            logEntry(
                LogKind.SCRIPT,
                "News",
                ctx = LogContext.of(
                    LogContext.TITLE to "1",
                    LogContext.URL to "https://example.com/"
                )
            )
        )
        assertEquals(null, alone.at("News").fontWeight)
        assertEquals(Term.link, alone.at("News").color)
        val heading = render(
            logEntry(
                LogKind.SCRIPT,
                "News",
                ctx = LogContext.of(LogContext.TITLE to "1", LogContext.BODY to "Three new stories")
            )
        )
        assertEquals(FontWeight.Bold, heading.at("News").fontWeight)
    }

    /** A notification's line ends with its app's icon, read out as the app's name. */
    @Test
    fun aNotificationEndsWithItsIcon() {
        val text = render(logEntry(LogKind.SCRIPT, "Message", source = "Chat"), icon = true)
        assertEquals("Message\u00A0Chat", text.text)
        assertTrue(text.getStringAnnotations(0, text.length).any { it.item == "notif-icon" })
    }

    /** A script with `@icon` ends its line with that icon, read out as the script's name. */
    @Test
    fun aScriptsIconEndsItsLine() {
        val model = lineModel(
            LogRow.Entry(logEntry(LogKind.SCRIPT, "12°C", source = "weather"), false, Gutter.COMMAND),
            LineOptions(TimeMode.OFF, 0),
            scriptIcon = { if (it == "weather") "sun" else null },
        )
        val text = renderLine(model.body as LineModel.Body.Words, indents, model.source)
        assertEquals("12°C weather", text.text)
        assertTrue(text.getStringAnnotations(0, text.length).any { it.item == "script-icon" })
    }

    /**
     * A feed item's line starts with its title, no icon, and its grey line is a dimmed paragraph
     * lined up under it. The site doesn't end the title too. A line logged with a feed's icon
     * address ignores it.
     */
    @Test
    fun aFeedLineStartsWithItsTitle() {
        val published = System.currentTimeMillis() - 3 * 3_600_000L - 60_000
        val entry = logEntry(
            LogKind.SCRIPT,
            "Battery rules",
            source = "The Verge",
            ctx = LogContext.of(
                LogContext.URL to "https://example.com/a",
                "site-icon" to "https://example.com/icon.png",
                LogContext.COMMENTS to "1",
                LogContext.PUBLISHED to published.toString(),
            ),
        )
        val model = lineModel(LogRow.Entry(entry, false, Gutter.COMMAND), LineOptions(TimeMode.OFF, 0))
        val text = renderLine(model.body as LineModel.Body.Words, indents, model.source)
        assertTrue(text.text, text.text.startsWith("Battery rules"))
        assertTrue(text.text, text.text.endsWith("The Verge · 3 h · 1 comment"))
        assertEquals(1, Regex("The Verge").findAll(text.text).count())
        assertTrue(text.getStringAnnotations(0, text.length).none { it.tag == "androidx.compose.foundation.text.inlineContent" })
        assertEquals(Term.dim, text.at("The Verge · 3 h").color)
        assertEquals(0.sp, text.paragraphStyles.last().item.textIndent?.firstLine)
    }

    /** A script's styles: bold in the text color, italic, underline, code on a chip, and colors by role. */
    @Test
    fun stylesAndColors() {
        val styled = StyledText.wrap(
            StyledText.Style.BOLD,
            "big"
        ) + " " + StyledText.wrap(StyledText.Style.ITALIC, "aside") + " " +
                StyledText.wrap(StyledText.Style.UNDERLINE, "under") + " " + StyledText.wrap(
            StyledText.Style.CODE,
            "code"
        ) + " " +
                StyledText.color(StyledText.ColorRole.BAD, "red")
        val text =
            render(logEntry(LogKind.SCRIPT, styled, ctx = LogContext.of(LogContext.TITLE to "1")))
        assertEquals("big aside under code red", text.text)
        assertEquals(Term.fg, text.at("big").color)
        assertEquals(FontStyle.Italic, text.at("aside").fontStyle)
        assertEquals(TextDecoration.Underline, text.at("under").textDecoration)
        assertEquals(Term.surface, text.at("code").background)
        assertEquals(Term.error, text.at("red").color)
    }

    /** A body is muted under its title; its list items get their bullet or number in the accent color. */
    @Test
    fun aBodyWithAList() {
        val body = "Top stories\n" + StyledText.list(
            listOf("one", "two"),
            numbered = false
        ) + "\n" + StyledText.list(listOf("first"), numbered = true)
        val text = render(
            logEntry(
                LogKind.SCRIPT,
                "News",
                ctx = LogContext.of(LogContext.TITLE to "1", LogContext.BODY to body)
            )
        )
        assertTrue(
            text.text,
            "Top stories" in text.text && "• one" in text.text && "• two" in text.text && "1. first" in text.text
        )
        assertEquals(Term.dim, text.at("Top stories").color)
        assertEquals(Term.prompt, text.at("• ").color)
        assertEquals(Term.dim, text.at("one").color)
        // The title's paragraph, the plain line's, and one per item.
        assertTrue(text.paragraphStyles.size >= 4)
    }

    /**
     * Lines that line columns up use the terminal font, and wrap under their own indent. With the
     * phone's font for the terminal (`font.sans all`) the two fonts differ, so each line shows which.
     */
    @Test
    fun alignedLinesUseTheCodeFont() {
        withValue(Term::sans, Term.Sans.ALL) {
            assertNotEquals(Term.text, Term.code)
            val aligned = logEntry(LogKind.OUTPUT, "a  b", ctx = LogContext(LogContext.ALIGNED))
            val plain = logEntry(LogKind.OUTPUT, "a b")
            assertEquals(Term.code, aligned.style())
            assertEquals(Term.text, plain.style())
            assertEquals(indents.code, render(aligned).paragraphStyles[0].item.textIndent?.restLine)
            assertEquals(indents.text, render(plain).paragraphStyles[0].item.textIndent?.restLine)
        }
    }

    // ---- a widget's text --------------------------------------------------------------------

    @Test
    fun aWidgetsMonoTextIsInTheTerminalFont() {
        val text = widgetText("a " + StyledText.wrap(StyledText.Style.BOLD, StyledText.wrap(StyledText.Style.MONO, "Fe")))
        assertEquals(Term.code.fontFamily, text.at("Fe").fontFamily)
        assertEquals(FontWeight.Bold, text.at("Fe").fontWeight)
        assertEquals("nothing behind it", Color.Unspecified, text.at("Fe").background)
        assertEquals(1, text.spanStyles.size)
    }

    /** A card draws weight, slant, lines and color, and leaves plain pieces to the Text's own style. */
    @Test
    fun aWidgetsTextHasWeightSlantLinesAndColor() {
        val text = widgetText(
            "a " + StyledText.wrap(
                StyledText.Style.BOLD,
                "bold"
            ) + " " + StyledText.wrap(StyledText.Style.ITALIC, "slant") + " " +
                    StyledText.wrap(StyledText.Style.UNDERLINE, "under") + " " + StyledText.wrap(
                StyledText.Style.STRIKE,
                "struck"
            ) + " " +
                    StyledText.color(StyledText.ColorRole.GOOD, "green") + " " +
                    StyledText.color(
                        StyledText.ColorRole.BAD,
                        StyledText.wrap(
                            StyledText.Style.BOLD,
                            StyledText.wrap(
                                StyledText.Style.UNDERLINE,
                                StyledText.wrap(StyledText.Style.STRIKE, "all")
                            )
                        )
                    ),
        )
        assertEquals("a bold slant under struck green all", text.text)
        assertEquals(FontWeight.Bold, text.at("bold").fontWeight)
        assertEquals(FontStyle.Italic, text.at("slant").fontStyle)
        assertEquals(TextDecoration.Underline, text.at("under").textDecoration)
        assertEquals(TextDecoration.LineThrough, text.at("struck").textDecoration)
        assertEquals(Term.palette.good, text.at("green").color)
        assertEquals(Term.error, text.at("all").color)
        assertEquals(FontWeight.Bold, text.at("all").fontWeight)
        assertEquals(
            TextDecoration.combine(
                listOf(
                    TextDecoration.Underline,
                    TextDecoration.LineThrough
                )
            ), text.at("all").textDecoration
        )
        // Six styled pieces, and nothing over the plain ones: they keep the color of their Text.
        assertEquals(6, text.spanStyles.size)
        assertTrue(text.spanStyles.none { it.start == 0 })
        // Plain text comes back plain, and lines stay lines.
        assertEquals(AnnotatedString("no styles"), widgetText("no styles"))
        val lines = widgetText(StyledText.wrap(StyledText.Style.BOLD, "one\ntwo"))
        assertEquals("one\ntwo", lines.text)
        assertEquals(2, lines.spanStyles.count { it.item.fontWeight == FontWeight.Bold })
    }

    /** A card's text is never a link, and what only the log draws shows as its words. */
    @Test
    fun aWidgetsTextIsNeverALink() {
        val text = widgetText(
            "see " + StyledText.link(
                "https://example.com/x",
                StyledText.wrap(StyledText.Style.BOLD, "the page")
            ) + " " +
                    StyledText.tag(
                        StyledText.ColorRole.BAD,
                        "LIVE"
                    ) + " " + StyledText.wrap(StyledText.Style.CODE, "v1.2"),
        )
        assertEquals("see the page LIVE v1.2", text.text)
        assertEquals(0, text.getLinkAnnotations(0, text.length).size)
        assertEquals(0, text.getStringAnnotations(0, text.length).size)
        assertEquals(FontWeight.Bold, text.at("the page").fontWeight)
        // The link's own look is not there either: no underline, and no link color.
        assertEquals(null, text.at("the page").textDecoration)
        assertNotEquals(Term.link, text.at("the page").color)
        // A tag keeps its color, and has no chip. Code has no shade and no font of its own.
        assertEquals(Term.error, text.at("LIVE").color)
        assertEquals(null, text.at("LIVE").fontWeight)
        assertTrue(text.spanStyles.none { it.item.background != androidx.compose.ui.graphics.Color.Unspecified || it.item.fontFamily != null })
        // A table, a bar and a list show as the words that plain text has.
        val blocks = StyledText.table(
            listOf(listOf("a", "b")),
            header = false
        ) + "\n" + StyledText.meter(0.0, 0.5, null, "Overs", "", "40/50") + "\n" + StyledText.list(
            listOf("one"),
            numbered = false
        )
        assertEquals("a\tb\nOvers\t40/50\n• one", widgetText(blocks).text)
        assertEquals(0, widgetText(blocks).spanStyles.size)
    }

    /** A list row's text keeps its tags as the log draws them: bold, smaller, in their color, marked for the chip. Never a link. */
    @Test
    fun aRowsTextKeepsItsTags() {
        val text = widgetText(
            "Arsenal v Chelsea " + StyledText.tag(StyledText.ColorRole.BAD, "LIVE") + " " +
                    StyledText.tag(StyledText.ColorRole.ACCENT, "HT") + " " +
                    StyledText.link("https://example.com/x", "report"),
            tags = true,
        )
        assertEquals("Arsenal v Chelsea LIVE HT report", text.text)
        assertEquals(Term.error, text.at("LIVE").color)
        assertEquals(Term.prompt, text.at("HT").color)
        assertEquals(FontWeight.Bold, text.at("LIVE").fontWeight)
        assertEquals(TAG_SIZE, text.at("LIVE").fontSize.value, 0.001f)
        val chips = text.getStringAnnotations(TAG_CHIP, 0, text.length)
        assertEquals(listOf(18 to 22, 23 to 25), chips.map { it.start to it.end })
        assertEquals(0, text.getLinkAnnotations(0, text.length).size)
        // Without tags, a tag has no chip.
        assertEquals(
            0,
            widgetText("a " + StyledText.tag(StyledText.ColorRole.BAD, "LIVE")).getStringAnnotations(TAG_CHIP, 0, 6).size
        )
    }
}
