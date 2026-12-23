// LAST_UPDATED: [2026-12-23 Wed 12:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A plugin page's row of buttons ([PageButtons]) on a phone 360 dp wide: three buttons, each with
 * an icon and a label of twelve letters, show their whole labels, and are one height.
 */
@RunWith(AndroidJUnit4::class)
class PageButtonsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val buttons = listOf(
        "Previous week" to "chevron_left",
        "Selected date" to "calendar",
        "Upcoming week" to "chevron_right",
    ).map { (label, icon) -> WidgetSpec.Button(label, WidgetTap(args = label, label = label), icon = icon) }

    /** Names too long for their line get smaller: no word is broken, and none is cut. */
    @Test
    fun aLongNameIsOnOneLine() {
        val names = listOf("Praseodymium", "Set as wallpaper", "Rutherfordium")
        compose.setContent {
            GuiTheme {
                Box(Modifier.width(360.dp)) { PageButtons(names.map { WidgetSpec.Button(it, WidgetTap(args = it, label = it), icon = "wallpaper") }) {} }
            }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (name in names.filter { ' ' !in it }) {
            compose.waitFor("$name shows") {
                compose.onAllNodes(words and hasText(name), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(words and hasText(name), useUnmergedTree = true).fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertEquals(name, 1, layouts.single().lineCount)
            assertFalse("$name ends in …", layouts.single().isLineEllipsized(0))
        }
    }

    @Test
    fun threeButtonsWithIconsShowTheirWholeLabelsAt360Dp() {
        compose.setContent {
            GuiTheme { Box(Modifier.width(360.dp)) { PageButtons(buttons) {} } }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (b in buttons) {
            assertEquals(b.label, 12, b.label.count { it.isLetter() })
            compose.waitFor("${b.label} shows") {
                compose.onAllNodes(words and hasText(b.label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val node = compose.onNode(words and hasText(b.label), useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            val last = layout.lineCount - 1
            val size = "${layout.lineCount} lines, ${layout.size.width} of ${layout.layoutInput.constraints.maxWidth} px"
            assertFalse("${b.label} ends in … ($size)", layout.isLineEllipsized(last))
            assertEquals("${b.label} ($size)", b.label.length, layout.getLineEnd(last, visibleEnd = true))
            assertFalse("${b.label} ($size)", layout.hasVisualOverflow)
        }
        val heights = buttons.indices.map { compose.onNodeWithTag(pageButtonTag(it)).fetchSemanticsNode().size.height }
        assertEquals("the buttons are one height: $heights", 1, heights.toSet().size)
    }
}
