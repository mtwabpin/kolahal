// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.PageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A plugin page's views under its title ([PageViews]): no word is broken, on a narrow phone and with large text too. */
@RunWith(AndroidJUnit4::class)
class PageViewsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var labels by mutableStateOf(emptyList<String>())
    private var widthDp by mutableStateOf(411)
    private var fontScale by mutableStateOf(1f)

    private fun layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasText(label), useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    @Test
    fun noWordIsBroken() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                GuiTheme {
                    Box(Modifier.requiredWidth(widthDp.dp)) { PageViews(labels.mapIndexed { i, l -> PageView(l, "$i", on = i == 0) }) {} }
                }
            }
        }
        for (words in listOf(listOf("Highlights", "Events", "Births", "Deaths"), listOf("Most used", "By weekday", "Notes"), listOf("All", "Left"))) {
            for (width in listOf(411, 320)) for (font in listOf(1f, 1.5f, 2f)) {
                compose.runOnIdle {
                    labels = words
                    widthDp = width
                    fontScale = font
                }
                compose.waitForIdle()
                val layouts = words.map(::layoutOf)
                for ((label, layout) in words zip layouts) {
                    val at = "$label at $width dp, font $font, ${layout.lineCount} lines of ${layout.layoutInput.style.fontSize}"
                    val lines = 0 until layout.lineCount
                    assertTrue(at, layout.lineCount <= 2)
                    for (line in 0 until layout.lineCount - 1) assertEquals("$at: a word is broken", ' ', label[layout.getLineEnd(line) - 1])
                    assertFalse("$at: it is cut", lines.any(layout::isLineEllipsized))
                }
                assertEquals("$words at $width dp, font $font: one size", 1, layouts.map { it.layoutInput.style.fontSize }.toSet().size)
                val heights = words.indices.map { compose.onNodeWithTag(PAGE_VIEW_TAG + it).getUnclippedBoundsInRoot().let { b -> b.bottom - b.top } }
                assertEquals("$words at $width dp, font $font: one height, $heights", 1, heights.toSet().size)
            }
        }
    }
}
