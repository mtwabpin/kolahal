// LAST_UPDATED: [2026-12-12 Sat 09:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.TAG_CHIP
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * Styled text on a card: the few fields that keep their styles are drawn with them, as plain
 * words for a screen reader, and never as a link. A list row's tags are on chips.
 */
@RunWith(AndroidJUnit4::class)
class StyledWidgetTextTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun bold(s: String) = StyledText.wrap(StyledText.Style.BOLD, s)
    private fun italic(s: String) = StyledText.wrap(StyledText.Style.ITALIC, s)
    private fun good(s: String) = StyledText.color(StyledText.ColorRole.GOOD, s)

    /** [spec]'s card, [width] by [height], with the description a script's card has. */
    private fun show(spec: WidgetSpec, width: Dp = 320.dp, height: Dp = 200.dp) {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Box(Modifier.width(width)) {
                        WidgetCard(
                            title = spec.base.title ?: "card",
                            height = height,
                            spec = spec,
                            note = null,
                            description = WidgetWords.description(
                                spec.base.title,
                                spec,
                                0L,
                                ZoneId.systemDefault()
                            ),
                        )
                    }
                }
            }
        }
    }

    private val hasWords = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    private val hasDescription =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)

    /** Every text the card draws, with its styles. */
    private fun drawn(): List<AnnotatedString> =
        compose.onAllNodes(hasWords, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.Text] }

    /** Waits for the text that reads [words], and returns it with its styles. */
    private fun text(words: String): AnnotatedString {
        compose.waitFor("the card doesn't draw “$words”, it draws ${drawn().map { it.text }}") { drawn().any { it.text == words } }
        return drawn().first { it.text == words }
    }

    private fun said(): List<String> =
        compose.onAllNodes(hasDescription, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }

    /** The description as `widget.show` checks it and as the card reads it back from what is stored. */
    private fun stored(kind: WidgetKind, vararg fields: Pair<String, Any?>): WidgetSpec =
        WidgetJson.decode(
            WidgetJson.encode(
                WidgetParser.parse(
                    mapOf(*fields),
                    kind,
                    { it },
                    { it })
            )
        )!!

    /** A text widget: bold and a color in its lines, a slant in its caption. The words are plain for a screen reader. */
    @Test
    fun aTextCardDrawsItsStyles() {
        show(
            stored(
                WidgetKind.TEXT,
                "title" to "Quote",
                "text" to "Be " + bold("kind") + " to " + good("all") + ".",
                "caption" to italic("Anon")
            )
        )
        val lines = text("Be kind to all.")
        assertEquals(listOf(3 to 7, 11 to 14), lines.spanStyles.map { it.start to it.end })
        assertEquals(FontWeight.Bold, lines.spanStyles[0].item.fontWeight)
        assertEquals(colorOf(StyledText.ColorRole.GOOD), lines.spanStyles[1].item.color)
        assertEquals(FontStyle.Italic, text("Anon").spanStyles.single().item.fontStyle)
        // The title is plain, and so is what a screen reader hears.
        assertEquals(0, text("Quote").spanStyles.size)
        assertEquals(listOf("Quote: Be kind to all., Anon"), said())
    }

    /** A list's row: its title, its second line and the text at its end keep their styles. */
    @Test
    fun aRowDrawsItsStyles() {
        show(
            stored(
                WidgetKind.LIST, "title" to "Prices",
                "items" to listOf(
                    mapOf(
                        "title" to bold("BTC"),
                        "detail" to good("up 1.2%"),
                        "trailing" to StyledText.wrap(StyledText.Style.STRIKE, "67,000") + " 67,120"
                    )
                ),
            ),
        )
        assertEquals(FontWeight.Bold, text("BTC").spanStyles.single().item.fontWeight)
        assertEquals(
            colorOf(StyledText.ColorRole.GOOD),
            text("Up 1.2%").spanStyles.single().item.color
        )
        val end = text("67,000 67,120")
        assertEquals(TextDecoration.LineThrough, end.spanStyles.single().item.textDecoration)
        assertEquals(0 to 6, end.spanStyles.single().let { it.start to it.end })
        assertEquals(listOf("Prices: BTC, Up 1.2%, 67,000 67,120"), said())
    }

    /** A row's tag is on its chip, clear of the words before it: its words bold, in its color, marked for the chip. A screen reader hears the words. */
    @Test
    fun aRowDrawsItsTagsAsChips() {
        show(
            stored(
                WidgetKind.LIST, "title" to "Matches",
                "items" to listOf(
                    mapOf(
                        "title" to "Liverpool v Everton " + StyledText.tag(StyledText.ColorRole.ACCENT, "HT"),
                        "trailing" to StyledText.tag(StyledText.ColorRole.GOOD, "FT"),
                    )
                ),
            ),
        )
        // An en space before the chip, in place of the plain one, and a thin space before a chip that starts a text ([spacedChips]).
        val title = text("Liverpool v Everton\u2002HT")
        val chip = title.getStringAnnotations(TAG_CHIP, 0, title.length).single()
        assertEquals(20 to 22, chip.start to chip.end)
        val style = title.spanStyles.single { it.start == 20 }.item
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(colorOf(StyledText.ColorRole.ACCENT), style.color)
        val end = text("\u2009FT")
        assertEquals(1, end.getStringAnnotations(TAG_CHIP, 0, end.length).size)
        assertEquals(listOf("Matches: Liverpool v Everton HT, FT"), said())
    }

    /** A row with a color's dot and a row without one start their titles at the same place. */
    @Test
    fun rowTitlesLineUpWithOrWithoutADot() {
        show(
            stored(
                WidgetKind.LIST, "title" to "Matches",
                "items" to listOf(
                    mapOf("title" to "Liverpool v Everton", "color" to "accent"),
                    mapOf("title" to "Arsenal v Chelsea"),
                ),
            ),
        )
        text("Arsenal v Chelsea")
        fun left(words: String) =
            compose.onNode(hasText(words), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        assertEquals(left("Liverpool v Everton"), left("Arsenal v Chelsea"), 0.5f)
    }

    /** A stat's label keeps its styles. Its value, like every other text, is plain. */
    @Test
    fun aStatsLabelDrawsItsStyles() {
        show(
            stored(
                WidgetKind.STAT,
                "title" to "Weather",
                "value" to bold("24"),
                "unit" to "°C",
                "label" to good("Sunny") + " today"
            ), height = 220.dp
        )
        assertEquals(
            colorOf(StyledText.ColorRole.GOOD),
            text("Sunny today").spanStyles.single().item.color
        )
        assertEquals(0, text("24").spanStyles.size)
        assertEquals(listOf("Weather: 24°C, Sunny today"), said())
    }

    /** A link, a tag and a code chip in a styled field show as their words. Nothing on the card opens a link. */
    @Test
    fun aCardsTextIsNeverALink() {
        val link = StyledText.link("https://example.com/x", bold("the page"))
        show(
            stored(
                WidgetKind.TEXT,
                "title" to "Note",
                "text" to "see $link " + StyledText.tag(StyledText.ColorRole.BAD, "LIVE"),
                "caption" to StyledText.wrap(StyledText.Style.CODE, "v1.2")
            )
        )
        val lines = text("see the page LIVE")
        assertEquals(0, lines.getLinkAnnotations(0, lines.length).size)
        assertEquals(0, lines.getStringAnnotations(0, lines.length).size)
        assertEquals(FontWeight.Bold, lines.spanStyles.first().item.fontWeight)
        assertEquals(0, text("v1.2").spanStyles.size)
        assertTrue(drawn().none { it.getLinkAnnotations(0, it.length).isNotEmpty() })
        assertEquals(listOf("Note: see the page LIVE, v1.2"), said())
    }
}
