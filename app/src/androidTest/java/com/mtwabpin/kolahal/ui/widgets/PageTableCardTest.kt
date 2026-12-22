// LAST_UPDATED: [2026-12-22 Tue 17:58]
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
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * A table on a plugin's page ([TableBody]) in its card, as the page draws it ([pageTableDp]), on a
 * phone 360 dp wide: as tall as its rows, a long cell cut before the table grows wider than the card,
 * a table still too wide scrolling sideways, and each row said with its columns' names.
 */
@RunWith(AndroidJUnit4::class)
class PageTableCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val habits = WidgetSpec.Table(
        WidgetBase(title = "The last 30 days"),
        rows = listOf(
            listOf("Habit", "Streak", "Longest"),
            listOf("Floss", "4 days", "12 days"),
            listOf("Read", "1 day", "9 days"),
            listOf("Stretch", "0 days", "5 days"),
        ),
        header = true,
        align = "lrr",
    )

    private var table by mutableStateOf(habits)

    @Before
    fun setUp() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    val spec = table
                    // A page's card on a phone 360 dp wide: 328 dp between the page's sides.
                    CompositionLocalProvider(LocalOnPage provides true) {
                        Box(Modifier.width(328.dp)) {
                            WidgetCard(
                                title = "The last 30 days",
                                height = pageTableDp(spec, widthDp = 328).dp,
                                spec = spec,
                                note = null,
                                description = WidgetWords.description("The last 30 days", spec, 0L, ZoneId.systemDefault()),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun show(spec: WidgetSpec.Table) {
        table = spec
        compose.waitForIdle()
    }

    /** How far the table's columns scroll sideways, in px: 0 for a table that fits its card. */
    private fun scrolls(): Float =
        compose.onNodeWithTag(PAGE_TABLE_TAG, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.HorizontalScrollAxisRange].maxValue()

    /** The card is as tall as its rows: the last one ends inside it, with no room left over at its foot. */
    @Test
    fun theCardIsAsTallAsItsRows() {
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val rows = compose.onNodeWithTag(PAGE_TABLE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the rows end inside the card: $rows in $card", rows.bottom <= card.bottom)
        val left = (card.bottom - rows.bottom) / compose.density.density
        assertTrue("little room under the rows: $left dp", left <= 24f)
        assertEquals(0f, scrolls())
    }

    /** A long cell is cut with "…" before the table grows wider than its card: the numbers stay, nothing scrolls. */
    @Test
    fun aLongCellIsCutBeforeTheTableGrows() {
        show(
            WidgetSpec.Table(
                WidgetBase(title = "Premier League"),
                rows = listOf(
                    listOf("Team", "P", "Pts"),
                    listOf("A football club with a name far longer than the card is wide", "15", "36"),
                ),
                header = true,
                align = "lrr",
            )
        )
        assertEquals(0f, scrolls())
    }

    /** A long cell in a cut column takes a second line before it ends in "…": its row is taller, and the card holds it. */
    @Test
    fun aLongCellTakesASecondLine() {
        show(
            WidgetSpec.Table(
                WidgetBase(title = "Scores"),
                rows = listOf(
                    listOf("Team", "Score"),
                    listOf("Perth Scorchers, the home side tonight", "186/6 (20/20 ov)"),
                ),
                header = true,
            )
        )
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val rows = compose.onNodeWithTag(PAGE_TABLE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val density = compose.density.density
        // The header (28 dp and its line) and a row of two lines: more than a row of one (32 dp).
        assertTrue("the row takes two lines: ${rows.height / density} dp", rows.height / density > 70f)
        assertTrue("the rows end inside the card: $rows in $card", rows.bottom <= card.bottom)
        assertTrue("little room under the rows", (card.bottom - rows.bottom) / density <= 24f)
    }

    /** A table too wide even with its columns cut scrolls sideways inside its card. */
    @Test
    fun aTableTooWideScrollsSideways() {
        val row = List(8) { "Wednesday $it" }
        show(WidgetSpec.Table(WidgetBase(title = "Week"), rows = listOf(row, row)))
        assertTrue("it scrolls", scrolls() > 0f)
    }

    /** The marked row is filled, the others are not, and the card still holds every row without scrolling. */
    @Test
    fun theMarkedRowIsFilled() {
        show(habits.copy(mark = 2, strong = 2))
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val node = compose.onNodeWithTag(PAGE_TABLE_TAG, useUnmergedTree = true)
        assertTrue("the rows end inside the card", node.fetchSemanticsNode().boundsInRoot.bottom <= card.bottom)
        assertEquals(0f, scrolls())
        val pixels = node.captureToImage().toPixelMap()
        // Beside the words, in the middle of a row 32 dp tall, counted from the table's foot.
        fun ground(fromFoot: Int) = with(compose.density) {
            pixels[3.dp.roundToPx(), pixels.height - (32 * fromFoot + 16).dp.roundToPx()]
        }
        assertEquals("Floss and Stretch have no fill", ground(2), ground(0))
        assertNotEquals("Read is filled", ground(0), ground(1))
    }

    /** A screen reader hears the card's name, then each row with its columns' names. */
    @Test
    fun aScreenReaderHearsEachRowWithItsHeaders() {
        compose.onNode(
            hasContentDescription("Habit Floss, Streak 4 days, Longest 12 days. Habit Read, Streak 1 day", substring = true)
        ).assertExists()
    }
}
