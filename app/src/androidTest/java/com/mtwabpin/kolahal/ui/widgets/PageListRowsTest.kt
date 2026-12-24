// LAST_UPDATED: [2026-12-24 Thu 16:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The rows of a list on a plugin's page ([pageList]), as drawn on a page 379 dp wide (a 411 dp phone's). All names and
 * results are made up.
 */
@RunWith(AndroidJUnit4::class)
class PageListRowsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<WidgetSpec.Rows?>(null)
    private var fontScale by mutableStateOf(1f)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var composed = false
    private val taps = mutableListOf<WidgetTap>()
    private val opened = mutableListOf<CardMenu>()

    /** [spec] on a page, as its first card; a later call draws another in its place. */
    private fun show(spec: WidgetSpec.Rows) {
        if (composed) {
            compose.runOnIdle { shown = spec }
            compose.waitForIdle()
            return
        }
        shown = spec
        composed = true
        val onTap: (WidgetTap) -> Unit = { taps += it }
        val menus = CardMenus(open = { opened += it }, arrange = null, run = onTap)
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                KolahalTheme {
                    GuiTheme {
                        CompositionLocalProvider(LocalOnPage provides true) {
                            shown?.let { card ->
                                Box(Modifier.width(WIDTH_DP.dp)) {
                                    val plan = rememberPageList(card, WIDTH_DP)
                                    LazyColumn { pageList(0, card, plan, card.base.title ?: "Page", menus, onTap) }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun row(i: Int) = compose.onNodeWithTag(if (i == 0 && shown?.base?.title == null) pageCardTag(0) else pageRowTag(0, i))
    private fun bounds(text: String): DpRect = compose.onNode(hasText(text), useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun assertWhole(text: String) {
        val layouts = ArrayList<TextLayoutResult>()
        compose.onNode(hasText(text), useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse("“$text” is cut", layout.hasVisualOverflow || layout.isLineEllipsized(layout.lineCount - 1))
    }

    /** One-line rows are one height, whether they have a tap and a value or neither, and tall enough to press. */
    @Test
    fun oneLineRowsAreOneHeightTapOrNone() {
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Boards"),
                items = listOf(
                    WidgetSpec.Row("Giri – Keymer", trailing = "½–½", tap = WidgetTap(args = "game 2")),
                    WidgetSpec.Row("Le – Niemann"),
                ),
            )
        )
        val heights = (0..1).map { row(it).getUnclippedBoundsInRoot().height }
        assertEquals(heights[0].value, heights[1].value, 0.5f)
        assertTrue("a row is ${heights[0]} tall", heights[0] >= 48.dp)
    }

    /** Only a row whose tap opens a page ends with an arrow; the others have the same words at the same place. */
    @Test
    fun onlyARowThatOpensAPageHasAnArrow() {
        show(
            WidgetSpec.Rows(
                WidgetBase(),
                items = listOf(
                    WidgetSpec.Row("Opens", icon = "book", tap = WidgetTap(args = "a", toPage = true)),
                    WidgetSpec.Row("Runs", tap = WidgetTap(args = "b")),
                    WidgetSpec.Row("Links", tap = WidgetTap(url = "https://example.org")),
                    WidgetSpec.Row("Rests"),
                ),
            )
        )
        compose.onAllNodesWithTag(ROW_ARROW_TAG, useUnmergedTree = true).assertCountEquals(1)
        val arrow = compose.onNodeWithTag(ROW_ARROW_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(arrow.top >= row(0).getUnclippedBoundsInRoot().top && arrow.bottom <= row(0).getUnclippedBoundsInRoot().bottom)
        val starts = listOf("Opens", "Runs", "Links", "Rests").map { bounds(it).left.value }
        starts.forEach { assertEquals("the titles line up: $starts", starts[0], it, 0.5f) }

        row(1).performClick()
        assertEquals(listOf("b"), taps.map { it.args })
        assertFalse("a row without a tap takes none", SemanticsActions.OnClick in row(3).fetchSemanticsNode().config)
    }

    /** At 200% the value goes under the words and every word shows; right to left, the arrow is at the left. */
    @Test
    fun largeTextAndRightToLeftKeepEveryWord() {
        val title = "The area of a circle from its radius, and the other way around"
        fontScale = 2f
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Formulas", badge = "12"),
                items = listOf(WidgetSpec.Row(title, detail = "Geometry, with a picture", trailing = "Lesson 3", icon = "book", tap = WidgetTap(args = "a", toPage = true))),
            )
        )
        for (text in listOf(title, "Geometry, with a picture", "Lesson 3")) assertWhole(text)
        assertTrue("the value is under the words", bounds("Lesson 3").top >= bounds("Geometry, with a picture").bottom - 1.dp)

        compose.runOnIdle {
            fontScale = 1f
            direction = LayoutDirection.Rtl
        }
        compose.waitForIdle()
        assertWhole(title)
        val arrow = compose.onNodeWithTag(ROW_ARROW_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("the arrow is at the row's end, the left", arrow.right <= bounds(title).left)
    }

    /** A row with `done` is a checkbox for a screen reader, with its state, and its tap runs the plugin. */
    @Test
    fun aRowWithDoneIsACheckbox() {
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Groceries"),
                items = listOf(
                    WidgetSpec.Row("Milk", done = false, tap = WidgetTap(args = "milk")),
                    WidgetSpec.Row("Bread", done = true, tap = WidgetTap(args = "bread")),
                ),
            )
        )
        compose.onNodeWithText("Milk").assertIsOff().performClick()
        compose.onNodeWithText("Bread").assertIsOn()
        assertEquals(listOf("milk"), taps.map { it.args })
    }

    /** A row's own menu opens on a long-press, and on a tap where it has no other; a row without one opens the card's. */
    @Test
    fun aLongPressOpensTheRowsMenuOrTheCards() {
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Visits", menu = listOf(WidgetTap(args = "sort", label = "Sort"))),
                items = listOf(
                    WidgetSpec.Row("Haircut", menu = listOf(WidgetTap(args = "remove", label = "Remove"))),
                    WidgetSpec.Row("Dentist", tap = WidgetTap(args = "dentist")),
                    WidgetSpec.Row("Garage"),
                ),
            )
        )
        compose.onNodeWithText("Haircut").performTouchInput { longClick() }
        compose.onNodeWithText("Haircut").performClick()
        compose.onNodeWithText("Dentist").performTouchInput { longClick() }
        compose.onNodeWithText("Garage").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(listOf("Haircut", "Haircut", "Visits", "Visits"), opened.map { it.title })
        assertTrue("a long-press is no tap", taps.isEmpty())
    }

    /** The heading says the title, the badge and how many rows; the lead, the note and the footer are items of their own. */
    @Test
    fun theHeadingIsOverTheRowsAndTheFootUnderThem() {
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Reminders", badge = "3", note = "Done today", footer = "Checked at noon"),
                items = listOf(WidgetSpec.Row("Call the bank"), WidgetSpec.Row("Water the plants")),
                lead = WidgetSpec.Lead(value = "3", unit = "due", label = "Next at 9:00"),
            )
        )
        compose.onNode(isHeading() and hasContentDescription("Reminders, 3: 2 items")).assertExists()
        val tops = listOf("Reminders", "Next at 9:00", "Call the bank", "Water the plants", "Done today", "Checked at noon").map { bounds(it).top.value }
        assertEquals(tops.sorted(), tops)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription) and hasText("Call the bank")).assertDoesNotExist()
    }

    /** A row that comes has its place among the others, and one whose value changes stays where it is. */
    @Test
    fun rowsChangeInPlace() {
        fun list(vararg names: String, value: String) =
            WidgetSpec.Rows(WidgetBase(title = "Scores"), items = names.map { WidgetSpec.Row(it, trailing = "$value $it") })
        show(list("One", "Two", value = "1"))
        val one = bounds("One").top
        show(list("One", "Half", "Two", value = "2"))
        assertEquals(one.value, bounds("One").top.value, 0.5f)
        compose.onNodeWithText("2 One", useUnmergedTree = true).assertExists()
        assertTrue(bounds("Half").top > bounds("One").top && bounds("Half").top < bounds("Two").top)
    }

    private companion object {
        const val WIDTH_DP = 379
    }
}
