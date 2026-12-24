// LAST_UPDATED: [2026-12-25 Fri 02:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/** A list under a big value: more than one row, "+3 more" at the end of the value's line, and room before the card's button. */
@RunWith(AndroidJUnit4::class)
class ListLeadCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<Triple<WidgetSpec.Rows, Int, Float>?>(null)

    private fun setUp() = compose.setContent {
        val (spec, width, font) = shown ?: return@setContent
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
            KolahalTheme {
                GuiTheme {
                    key(shown) {
                        Box(Modifier.width(width.dp)) {
                            WidgetCard(
                                title = "Packing",
                                height = 196.dp,
                                spec = spec,
                                note = null,
                                description = WidgetWords.description(spec.base.title, spec, 0L, ZoneId.systemDefault()),
                                onTap = {},
                            )
                        }
                    }
                }
            }
        }
    }

    private fun show(spec: WidgetSpec.Rows, width: Int, font: Float) {
        shown = Triple(spec, width, font)
        compose.waitForIdle()
    }

    private fun rows(vararg names: String, detail: String? = null) =
        names.map { WidgetSpec.Row(it, detail = detail, done = false, tap = WidgetTap(args = it)) }

    private fun drawn(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /**
     * Two rows show under a lead, but not at 1.5× where a wide card's rows have a second line: the lead leaves 98 dp there,
     * and two such rows take 112. One is whole then, with its second line.
     */
    @Test
    fun twoRowsShowUnderALead() {
        setUp()
        val packing = WidgetSpec.Rows(
            WidgetBase(title = "Packing"),
            rows("Sunscreen", "Towel", "Charger", "Passport", "Hat", "Book"),
            lead = WidgetSpec.Lead("6", label = "Left for Goa beach"),
        )
        val plants = packing.copy(items = rows("Fern", "Basil", "Cactus", "Ivy", detail = "Bathroom, every 5 days"))
        for ((spec, second) in listOf(packing to "Towel", plants to "Basil")) for (width in listOf(194, 380)) for (font in listOf(1f, 1.5f)) {
            show(spec, width, font)
            val at = "$second at $width dp, font $font"
            val detail = spec.items[0].detail
            val one = detail != null && width >= WIDE_LIST_DP && font > 1f
            assertEquals("$at: a second row", !one, drawn(second))
            val more = (1 until spec.items.size).map { "+$it more" }.single(::drawn)
            val value = compose.onNodeWithText("6", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val words = compose.onNodeWithText(more, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$at: $more is not on the value's line, $words, $value", words.top >= value.top - 1.dp && words.bottom <= value.bottom + 1.dp)
            val last = compose.onNodeWithText(if (one) detail!! else second, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$at: it is over the card's foot, $last", last.bottom <= 182.dp)
        }
    }

    /** A value too long to have the words beside it keeps its room: they are under the rows. */
    @Test
    fun aLongValueKeepsItsRoom() {
        setUp()
        show(WidgetSpec.Rows(WidgetBase(), rows("Sam", "Mia", "Ravi", "Ana", "Tom"), lead = WidgetSpec.Lead("₹12,450.75", label = "Owed to you")), 194, 1f)
        val more = (1..4).map { "+$it more" }.single(::drawn)
        val value = compose.onNodeWithText("₹12,450.75", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithText(more, useUnmergedTree = true).getUnclippedBoundsInRoot().top > value.bottom)
    }

    @Test
    fun moreDoesNotTouchTheButton() {
        setUp()
        val tools = WidgetSpec.Rows(
            WidgetBase(title = "28 words, 151 characters", button = WidgetButton("content_paste", WidgetTap(args = "paste", label = "Paste"))),
            rows("Upper case", "Lower case", "Title case", "Slug", "Count"),
        )
        for (width in listOf(194, 380)) for (font in listOf(1f, 1.5f)) {
            show(tools, width, font)
            val more = (1..4).map { "+$it more" }.single(::drawn)
            val words = compose.onNodeWithText(more, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val button = compose.onNodeWithTag(CARD_BUTTON_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("at $width dp, font $font: $words, $button", button.left - words.right >= 7.dp)
        }
    }

    /** Where the card's name would be cut beside "+4 more", that is "+4" alone: the name is whole on a small card with large text too. */
    @Test
    fun theNameComesBeforeMore() {
        setUp()
        val gym = WidgetSpec.Rows(
            WidgetBase(title = "Gym week", button = WidgetButton("add", WidgetTap(args = "add", label = "Add"))),
            rows("Squat", "Bench press", "Deadlift", "Pull-ups", "Plank", "Biceps curl"),
        )
        for ((width, font, whole) in listOf(Triple(380, 1.5f, true), Triple(194, 1.5f, false))) {
            show(gym, width, font)
            val more = (1..5).map { "+$it more" }.single(::drawn)
            val words = compose.onNodeWithText(more, useUnmergedTree = true).getUnclippedBoundsInRoot()
            // "+4 more" is more than 50 dp wide with this text, "+4" less.
            assertEquals("at $width dp: $words", whole, words.right - words.left > 50.dp)
            val name = ArrayList<TextLayoutResult>()
            compose.onNodeWithText("Packing", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(name) }
            assertFalse("at $width dp the name is cut", name.single().hasVisualOverflow)
        }
    }
}
