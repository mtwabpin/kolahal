// LAST_UPDATED: [2026-12-12 Sat 08:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A 4x1 stat with a change, smaller values and a label, 328 dp wide (a page's card on a phone
 * 360 dp wide): on a plugin's page ([LocalOnPage]) as the page sizes it ([pageStatDp]), and on the
 * widgets page at its size's height.
 */
@RunWith(AndroidJUnit4::class)
class PageStatCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val subscribers = WidgetSpec.Stat(
        WidgetBase(),
        value = "18.9M",
        label = "Subscribers",
        delta = "+200K, 30 days",
        trend = "up",
        more = listOf(WidgetSpec.Small("+0", "since yesterday"), WidgetSpec.Small("+100K", "in 7 days")),
    )

    /** A stat whose smaller values fit beside it on a page: the card keeps its wide layout there. */
    private val today = WidgetSpec.Stat(
        WidgetBase(),
        value = "22m",
        label = "Today",
        more = listOf(WidgetSpec.Small("42m", "week average"), WidgetSpec.Small("1h 5m", "a day, by month")),
    )

    private var onPage by mutableStateOf(true)
    private var stat by mutableStateOf(subscribers)

    /** The value's font size as the theme gives it to a wide card: the size it has when nothing squeezes it. */
    private var fullSize = TextUnit.Unspecified

    @Before
    fun setUp() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    fullSize = MaterialTheme.typography.headlineSmall.fontSize
                    val page = onPage
                    val spec = stat
                    CompositionLocalProvider(LocalOnPage provides page) {
                        Box(Modifier.width(328.dp)) {
                            val sizeDp = WidgetSizes.pageHeightDp(WidgetSize.S4X1)
                            WidgetCard(
                                title = "YouTube subscribers",
                                height = (if (page) pageStatDp(spec, 328, sizeDp) else sizeDp).dp,
                                spec = spec,
                                note = null,
                                description = "",
                            )
                        }
                    }
                }
            }
        }
    }

    private fun layout(text: String): TextLayoutResult {
        val layouts = ArrayList<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    private fun bounds(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /**
     * The value whole, and at least at a wide card's full size, on a page and on the widgets page:
     * the smaller values give way. (A page may give it the large layout's bigger size.)
     */
    @Test
    fun theValueKeepsItsWidth() {
        for (page in listOf(true, false)) {
            onPage = page
            compose.waitForIdle()
            val value = layout("18.9M")
            assertFalse("the value ends in … (page $page)", value.isLineEllipsized(0))
            val size = value.layoutInput.style.fontSize
            assertTrue("the value is drawn smaller: $size (page $page)", size.value >= fullSize.value)
        }
    }

    /** On a page the label is under the value, at its start, as a large card has it. */
    @Test
    fun onAPageTheLabelIsUnderTheValue() {
        stat = today
        compose.waitForIdle()
        val value = bounds("22m")
        val label = bounds("Today")
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("the card keeps its wide layout", WidgetSizes.pageHeightDp(WidgetSize.S4X1).toFloat(), card.height / compose.density.density, 1f)
        assertTrue("the label starts under the value: $label, $value", label.top >= value.bottom - 1f)
        assertEquals("the label starts where the value does", value.left, label.left, 2f)
    }
}
