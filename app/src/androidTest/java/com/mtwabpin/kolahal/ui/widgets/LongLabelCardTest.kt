// LAST_UPDATED: [2026-12-21 Mon 23:21]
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A long label on a large stat ([FittedLines]): Element of the day's name and fact, up to 60
 * characters, whole on a 2x2 card in Plain and Tonal, where it was one line cut with "…": the card's
 * name over the value gives way to it ([NameOverLabel]). A short label is still one line at its full
 * size, under the name.
 */
@RunWith(AndroidJUnit4::class)
class LongLabelCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<Pair<WidgetSpec.Stat, WidgetLook>?>(null)

    private fun show(label: String, look: WidgetLook) {
        if (shown == null) compose.setContent {
            KolahalTheme {
                GuiTheme {
                    shown?.let { (spec, look) ->
                        CompositionLocalProvider(LocalWidgetLook provides look) {
                            // A 2x2 card on a phone 384 dp wide: the narrowest common one.
                            Box(Modifier.width(172.dp)) {
                                WidgetCard(title = "Element of the day", height = 184.dp, spec = spec, note = null, description = "")
                            }
                        }
                    }
                }
            }
        }
        shown = stat(label) to look
        compose.waitForIdle()
    }

    private fun stat(label: String) = WidgetSpec.Stat(
        WidgetBase(title = "Element of the day", icon = "science"),
        value = "La",
        label = label,
        more = listOf(WidgetSpec.Small("57", "Number")),
    )

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    /** The longest of the plugin's labels are whole: no line ends in "…", and nothing is past the room. */
    @Test
    fun aLongLabelIsWholeOnALargeCard() {
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL)) for (label in LONGEST) {
            show(label, look)
            val laid = layout(label)
            assertTrue("$look: \"$label\" wraps", laid.lineCount > 1)
            assertFalse("$look: \"$label\" is cut", laid.isLineEllipsized(laid.lineCount - 1))
            assertFalse("$look: \"$label\" overflows", laid.hasVisualOverflow)
        }
    }

    /** A short label keeps its one line, with the card's name over the value ([NameOverLabel]). */
    @Test
    fun aShortLabelIsOneLineAsBefore() {
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL)) {
            show("Steps today", look)
            val laid = layout("Steps today")
            assertEquals("$look", 1, laid.lineCount)
            assertFalse("$look", laid.hasVisualOverflow)
            assertEquals("$look: the name", 1, compose.onAllNodesWithText("Element of the day", useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    private companion object {
        /** Element of the day's three longest labels: 58, 58 and 56 characters. */
        val LONGEST = listOf(
            "Astatine · The rarest natural element in the Earth's crust",
            "Lanthanum · Used in camera lenses and hybrid car batteries",
            "Selenium · Needed in small amounts; found in Brazil nuts",
        )
    }
}
