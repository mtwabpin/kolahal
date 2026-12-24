// LAST_UPDATED: [2026-12-24 Thu 18:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * The cards that show several figures: tiles, columns, a table and a share. What each draws at each
 * size, a tile's own tap, and the current column and the marked row, which are always in view.
 */
@RunWith(AndroidJUnit4::class)
class FigureKindsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** What is drawn: [spec]'s card, [width] by [height], in [look]. */
    private data class Card(val spec: WidgetSpec, val width: Dp, val height: Dp, val look: WidgetLook = WidgetLook.PLAIN, val font: Float = 1f)

    /** The sizes on a phone 411 dp wide: one cell, two and four. */
    private val cell = 92.dp
    private val two = 193.dp
    private val four = 395.dp

    private val openWindow = WidgetTap(args = "air", label = "Open the window")

    private val home = WidgetSpec.Tiles(
        WidgetBase(title = "Home"),
        listOf(
            WidgetSpec.Tile("Living room", "21.4", unit = "°C", icon = "temp", trend = "up"),
            WidgetSpec.Tile("Bedroom", "18.9", unit = "°C", icon = "temp", color = ColorRole.LINK),
            WidgetSpec.Tile("Air", "912", unit = "ppm", icon = "wind", color = ColorRole.WARN, trend = "up", tap = openWindow),
            WidgetSpec.Tile("Humidity", "48", unit = "%", icon = "drop"),
            WidgetSpec.Tile("Power", "340", unit = "W", icon = "bolt", trend = "down"),
            WidgetSpec.Tile("Water", "118", unit = "L", icon = "drop"),
        ),
    )

    private val weather = WidgetSpec.Columns(
        WidgetBase(title = "Weather"),
        List(8) { i ->
            WidgetSpec.Moment("${10 + i}", icon = "cloud", value = "${i + 1}°", detail = "${i + 1}0%", level = i / 8f, now = i == 1)
        },
    )

    private val league = WidgetSpec.Table(
        WidgetBase(title = "League"),
        rows = listOf(
            listOf("#", "Team", "P", "GD", "Pts"),
            listOf("1", "Harbor City", "17", "+21", "39"),
            listOf("2", "Eastfield", "17", "+14", "35"),
            listOf("3", "Mill Rovers", "17", "+9", "33"),
            listOf("4", "Northgate", "16", "+6", "29"),
            listOf("5", "Old Quay", "17", "+2", "27"),
            listOf("6", "Westbrook", "17", "-3", "22"),
            listOf("7", "Stonebridge", "16", "-11", "17"),
            listOf("8", "Lakeside", "17", "-19", "12"),
        ),
        header = true,
        align = "rlrrr",
        mark = 3,
        strong = 5,
    )

    private val budget = WidgetSpec.Share(
        WidgetBase(title = "December budget"),
        listOf(
            WidgetSpec.Part("Rent", 950f, "€950"),
            WidgetSpec.Part("Food", 410f, "€410"),
            WidgetSpec.Part("Fun", 0f, "€0"),
            WidgetSpec.Part("Left", 460f, "€460", ColorRole.MUTED),
        ),
        value = "25%",
        unit = "left",
        label = "€1,360 of €1,820",
    )

    private var card by mutableStateOf(Card(home, four, two))
    private val taps = mutableListOf<WidgetTap>()
    private var cardTaps = 0

    @Before
    fun setUp() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    val c = card
                    CompositionLocalProvider(
                        LocalWidgetLook provides c.look,
                        LocalDensity provides Density(LocalDensity.current.density, c.font),
                    ) {
                        Box(Modifier.width(c.width)) {
                            WidgetCard(
                                title = c.spec.base.title.orEmpty(),
                                height = c.height,
                                spec = c.spec,
                                note = null,
                                description = WidgetWords.description(c.spec.base.title, c.spec, 0L, ZoneId.systemDefault()),
                                onClick = { cardTaps++ },
                                onTap = { taps += it },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun show(c: Card) {
        card = c
        compose.waitForIdle()
    }

    private fun count(matcher: SemanticsMatcher): Int =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun count(text: String): Int = count(hasText(text))

    private fun bounds(matcher: SemanticsMatcher): Rect =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot

    /** A 4×2 card has its name and every tile, in two rows of three; a 4×1 as many as fit, and a 1×1 the first one. */
    @Test
    fun tilesFillTheirCard() {
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL)) {
            show(Card(home, four, two, look))
            assertEquals(1, count("Home"))
            home.items.forEach {
                assertEquals("${it.label} in $look", 1, count(it.label))
                assertEquals("${it.label}'s value in $look", 1, count("${it.value}\u00A0${it.unit}"))
            }
            assertTrue("the fourth starts the second row", bounds(hasText("Humidity")).top > bounds(hasText("Air")).bottom)
        }
        show(Card(home, four, cell))
        assertEquals("no name line", 0, count("Home"))
        assertEquals(1, count("Living room"))
        assertEquals("the last one doesn't fit", 0, count("Water"))

        show(Card(home, cell, cell))
        assertEquals(1, count("Living room"))
        assertEquals(0, count("Bedroom"))
    }

    /** With large text fewer tiles fit, and "+2 more" says so: on the name line, or after the tiles of a strip without one. */
    @Test
    fun tilesLeftOutAtLargeTextAreSaid() {
        val number = home.copy(items = home.items.take(3))
        show(Card(number, two, two))
        assertEquals("all three at the usual size", 0, count(hasText(" more", substring = true)))
        show(Card(number, two, two, font = 2f))
        assertEquals("the first alone", listOf(1, 0, 0), number.items.map { count(it.label) })
        assertEquals(1, count("+2 more"))
        assertEquals("on the name's line", bounds(hasText("Home")).center.y, bounds(hasText("+2 more")).center.y, 4f)
        show(Card(home, four, cell, font = 1.5f))
        val shown = home.items.count { count("${it.value}\u00A0${it.unit}") == 1 }
        assertTrue("$shown tiles", shown in 2..5)
        assertEquals("$shown tiles", 1, count("+${home.items.size - shown} more"))
    }

    /** The value in a share's ring is whole at large text too. */
    @Test
    fun aSharesValueIsWholeInItsRing() {
        val spent = budget.copy(value = "$914.10", unit = null)
        for (font in listOf(1f, 1.3f, 1.5f, 2f)) {
            show(Card(spent, two, two, font = font))
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText("$914.10") and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val ring = bounds(hasTestTag(SHARE_RING_TAG))
            val value = bounds(hasText("$914.10"))
            val drawn = layouts.single()
            // Not didOverflowWidth: the layout that semantics hands out has its paragraph as wide as the room, so a text
            // narrower than its room counts as cut there. The line's own width is what is drawn.
            val line = drawn.getLineRight(0) - drawn.getLineLeft(0)
            assertFalse(
                "font $font: cut in the ring $ring, at $value, a line of $line px in ${drawn.size}",
                drawn.isLineEllipsized(0) || line > drawn.size.width + 1f
            )
            assertTrue("font $font: $value touches the ring $ring", value.width <= ring.width * 0.8f)
        }
    }

    /** A tap on a tile with an action runs that one; on any other tile it is the card's. */
    @Test
    fun aTileTakesItsOwnTap() {
        compose.onNode(hasClickLabel("Open the window")).assertExists()
        compose.onNode(hasText("Air"), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf(openWindow), taps)
        assertEquals(0, cardTaps)

        compose.onNode(hasText("Power"), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf(openWindow), taps)
        assertEquals(1, cardTaps)
    }

    /** A large card has each column's level and detail; a card one row tall has the names and the values alone. */
    @Test
    fun columnsHaveTheirLevelsWhereThereIsRoom() {
        show(Card(weather, four, two))
        assertEquals(1, count("Weather"))
        assertEquals(8, count(hasTestTag(COLUMN_LEVEL_TAG)))
        weather.items.forEach {
            assertEquals(it.top, 1, count(it.top))
            assertEquals(it.top, 1, count(it.value!!))
            assertEquals(it.top, 1, count(it.detail!!))
        }
        show(Card(weather, four, cell))
        assertEquals(0, count(hasTestTag(COLUMN_LEVEL_TAG)))
        assertEquals(1, count("10"))
        assertEquals(1, count("1°"))
        assertEquals(0, count("10%"))
    }

    /** Columns that don't all fit start at the one before the current one. */
    @Test
    fun theCurrentColumnIsInView() {
        val day = WidgetSpec.Columns(
            WidgetBase(title = "Day"),
            List(12) { i -> WidgetSpec.Moment("h$i", value = "10:00", now = i == 8) },
        )
        show(Card(day, two, two))
        assertEquals(0, count("h0"))
        assertEquals(0, count("h6"))
        assertEquals(1, count("h7"))
        assertEquals(1, count("h8"))
    }

    /** A 4×2 table has its header and the rows from the top; a 4×4 has all of them; a 2×2 leaves a column out, not the strong one. */
    @Test
    fun aTableShowsTheRowsAndColumnsThatFit() {
        show(Card(league, four, two))
        assertEquals(1, count("League"))
        assertEquals(1, count("Team"))
        assertEquals(1, count("Harbor City"))
        assertEquals(0, count("Lakeside"))

        show(Card(league, four, four))
        league.rows.drop(1).forEach { assertEquals(it[1], 1, count(it[1])) }

        show(Card(league, two, two))
        assertEquals(1, count("Team"))
        assertEquals(1, count("Pts"))
        assertEquals(0, count("GD"))
    }

    /** The marked row is filled, and is in view also when it is the last one or the card is one row tall. */
    @Test
    fun theMarkedRowIsInView() {
        fun marks(team: String) {
            val fill = bounds(hasTestTag(TABLE_MARK_TAG))
            val words = bounds(hasText(team))
            assertTrue("$team at $words in $fill", words.center.y in fill.top..fill.bottom)
        }
        show(Card(league, four, two))
        marks("Mill Rovers")
        show(Card(league.copy(mark = 8), four, two))
        marks("Lakeside")
        assertEquals("the header stays", 1, count("Team"))
        assertEquals(0, count("Harbor City"))
        show(Card(league.copy(mark = 8), four, cell))
        marks("Lakeside")
        show(Card(league.copy(mark = null), four, two))
        assertEquals(0, count(hasTestTag(TABLE_MARK_TAG)))
    }

    /** A wide share is a bar with the parts' names and values, also a part of 0; a 2×2 is a ring with the value in it. */
    @Test
    fun aShareIsABarOrARing() {
        show(Card(budget, four, two))
        assertEquals(1, count(hasTestTag(SHARE_BAR_TAG)))
        assertEquals(0, count(hasTestTag(SHARE_RING_TAG)))
        assertEquals(1, count("December budget"))
        assertEquals(1, count("€1,360 of €1,820"))
        budget.items.forEach {
            assertEquals(it.label, 1, count(it.label))
            assertEquals(it.label, 1, count(it.text!!))
        }
        show(Card(budget, four, cell))
        assertEquals(1, count(hasTestTag(SHARE_BAR_TAG)))
        assertEquals(1, count("Rent"))

        show(Card(budget, two, two))
        assertEquals(0, count(hasTestTag(SHARE_BAR_TAG)))
        assertEquals(1, count(hasTestTag(SHARE_RING_TAG)))
        assertEquals(1, count("25%"))
        assertEquals(1, count("Rent"))
        assertEquals("no room for the values", 0, count("€950"))

        show(Card(budget.copy(items = budget.items.map { it.copy(value = 0f) }), four, two))
        assertEquals(1, count(WidgetWords.NOTHING))
    }

    /** One cell wide and four rows tall: a share has every part's name over its value. */
    @Test
    fun aNarrowShareHasItsNamesAndValues() {
        show(Card(budget, 88.dp, 376.dp))
        assertEquals(1, count(hasTestTag(SHARE_RING_TAG)))
        budget.items.forEach {
            assertEquals(it.label, 1, count(it.label))
            assertEquals(it.label, 1, count(it.text!!))
            assertTrue(it.label, bounds(hasText(it.text!!)).top >= bounds(hasText(it.label)).bottom - 1f)
        }
    }

    /** One cell wide and four rows tall: the moments are rows, one under the other, more of them than two. */
    @Test
    fun narrowColumnsAreRows() {
        show(Card(weather, 88.dp, 376.dp))
        weather.items.take(4).forEach {
            assertEquals(it.top, 1, count(it.top))
            assertEquals(it.top, 1, count(it.value!!))
        }
        assertTrue(bounds(hasText("11")).top > bounds(hasText("10")).bottom)
    }
}
