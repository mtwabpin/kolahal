// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

/** What a chart's 2×2 card, 196 by 196 dp, writes in a look. */
@RunWith(AndroidJUnit4::class)
class ChartCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(spec: WidgetSpec, look: WidgetLook) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetLook provides look) {
                    Box(Modifier.width(196.dp)) {
                        WidgetCard(title = spec.base.title.orEmpty(), height = 196.dp, spec = spec, note = null, description = "")
                    }
                }
            }
        }
    }

    /** A habit's week that ended before this one began: its own days are on the leaves, and none of it is "this week". */
    @Test
    fun aFlowerShowsTheWeekOfItsLastDay() {
        val today = LocalDate.now()
        val first = DotCalendar.firstDay(Locale.getDefault())
        val last = today.minusDays(DotCalendar.column(today.dayOfWeek, first) + 1L)
        show(
            WidgetSpec.Chart(WidgetBase(title = "Run"), listOf(1f, 0f, 1f, 1f, 0f, 1f, 1f), style = "dots", last = last.toString()),
            WidgetLook.SHAPE,
        )
        compose.onNodeWithText("5", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("of 7", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Whether the label [text] is written without its end cut off. */
    private fun whole(text: String): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return !layouts.single().hasVisualOverflow && !layouts.single().isLineEllipsized(0)
    }

    /** In Bold, a chart of a few narrow pills still writes both its labels whole. */
    @Test
    fun theLabelsOfAFewPillsAreWhole() {
        show(WidgetSpec.Chart(WidgetBase(title = "Walks"), listOf(3f, 5f), labels = listOf("15 Dec", "17 Dec")), WidgetLook.BOLD)
        assertTrue(whole("15 Dec"))
        assertTrue(whole("17 Dec"))
    }

    /** Two labels wider than the plot share it: neither takes the other's room. */
    @Test
    fun longLabelsShareTheRoom() {
        show(
            WidgetSpec.Chart(WidgetBase(title = "Walks"), listOf(3f, 5f, 4f), labels = listOf("Wednesday 21 Dec", "Wednesday 28 Dec")),
            WidgetLook.PLAIN,
        )
        val first = compose.onNodeWithText("Wednesday 21 Dec", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithText("Wednesday 28 Dec", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(first.width, last.width, 2f)
        assertTrue("$first ends before $last", first.right < last.left)
    }
}
