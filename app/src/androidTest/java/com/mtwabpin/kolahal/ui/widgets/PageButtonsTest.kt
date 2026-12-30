// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    /** One long label doesn't make the row taller: the three are 64 dp, each label on one line and all in one size. */
    @Test
    fun aLongLabelKeepsTheRowsHeight() {
        val names = listOf("Open on Wikipedia", "Search", "Random")
        var icons by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                GuiTheme {
                    Box(Modifier.requiredWidth(widthDp.dp)) {
                        PageButtons(names.map { WidgetSpec.Button(it, WidgetTap(args = it, label = it), icon = "search".takeIf { icons }) }) {}
                    }
                }
            }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (width in listOf(411, 360)) for (font in listOf(1f, 1.3f, 2f)) {
            widthDp = width
            fontScale = font
            compose.waitForIdle()
            val at = "$width dp, font $font"
            for (i in 0..2) assertEquals(at, 64f, bounds(i).height.value, 1f)
            val layouts = names.map { name ->
                val found = mutableListOf<TextLayoutResult>()
                compose.onNode(words and hasText(name), useUnmergedTree = true).fetchSemanticsNode()
                    .config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
                found.single()
            }
            assertEquals(at, listOf(1, 1, 1), layouts.map { it.lineCount })
            assertEquals("$at: ${layouts.map { it.layoutInput.style.fontSize }}", 1, layouts.map { it.layoutInput.style.fontSize }.toSet().size)
            if (width == 411) assertFalse("$at: it ends in an ellipsis", layouts.any { it.isLineEllipsized(0) })
        }
        widthDp = 411
        fontScale = 1f
        icons = false
        compose.waitForIdle()
        for (i in 0..2) assertEquals("without icons", 56f, bounds(i).height.value, 1f)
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
            // Not hasVisualOverflow: the layout a test gets has the button's whole room as its width, so it says true for any shorter label.
            assertTrue("${b.label} ($size) is wider", layout.getLineRight(last) - layout.getLineLeft(last) <= layout.size.width + 1)
            assertTrue("${b.label} ($size) is taller", layout.getLineBottom(last) <= layout.size.height + 1)
        }
        val heights = buttons.indices.map { compose.onNodeWithTag(pageButtonTag(it)).fetchSemanticsNode().size.height }
        assertEquals("the buttons are one height: $heights", 1, heights.toSet().size)
    }

    private val chlorine = PageTurn("Chlorine", "17")
    private val potassium = PageTurn("Potassium", "19")
    private fun action(label: String = "Set as wallpaper") = WidgetSpec.Button(label, WidgetTap(args = "wallpaper", label = label), icon = "wallpaper")

    private var previous by mutableStateOf<PageTurn?>(chlorine)
    private var label by mutableStateOf("Set as wallpaper")
    private var widthDp by mutableStateOf(360)
    private var fontScale by mutableStateOf(1f)

    private var turnedPager by mutableStateOf<PluginPage.Pager?>(null)

    private fun element(pager: PluginPage.Pager, onTap: (WidgetTap) -> Unit = {}) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            GuiTheme {
                Box(Modifier.requiredWidth(widthDp.dp)) { PageButtons(listOf(action(label)), previous, potassium, turnedPager ?: pager, onTap = onTap) }
            }
        }
    }

    private fun bounds(i: Int) = compose.onNodeWithTag(pageButtonTag(i)).getUnclippedBoundsInRoot()

    /** One line of 56 dp, the arrows at its ends: at the first page nothing moves, and previous is off. */
    @Test
    fun theArrowsKeepTheirPlaces() {
        element(PluginPage.Pager.ARROWS)
        compose.waitForIdle()
        val before = (0..2).map { bounds(it) }
        for (b in before) assertEquals(56f, b.height.value, 1f)
        assertEquals(56f, before[0].width.value, 1f)
        assertEquals(200f, before[1].width.value, 1f)
        compose.onNodeWithTag(pageButtonTag(0)).assertContentDescriptionEquals("Previous, Chlorine").assertIsEnabled()
        compose.onNodeWithTag(pageButtonTag(2)).assertContentDescriptionEquals("Next, Potassium")

        previous = null
        compose.waitForIdle()
        compose.onNodeWithTag(pageButtonTag(0)).assertContentDescriptionEquals("Previous").assertIsNotEnabled()
        assertEquals(before, (0..2).map { bounds(it) })
    }

    /** One line of 56 dp: the main button wide with its label, the others round, each saying its label and running its own tap. */
    @Test
    fun theMainButtonIsWideBesideTheOthersIcons() {
        val taps = mutableListOf<WidgetTap>()
        val open = WidgetSpec.Button("Open on Wikipedia", WidgetTap(url = "https://example.org", label = "Open on Wikipedia"))
        val search = WidgetSpec.Button("Search", WidgetTap(args = "find", label = "Search"), icon = "search")
        val random = WidgetSpec.Button("Random", WidgetTap(args = "random", label = "Random"), icon = "shuffle")
        var row by mutableStateOf(listOf(open, search, random))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                GuiTheme { Box(Modifier.requiredWidth(360.dp)) { PageButtons(row, main = row.indexOf(search)) { taps += it } } }
            }
        }
        compose.waitForIdle()
        for (i in 0..2) assertEquals(56f, bounds(i).height.value, 1f)
        assertEquals(listOf(56f, 200f, 56f), (0..2).map { Math.round(bounds(it).width.value).toFloat() })
        compose.onNodeWithTag(pageButtonTag(0)).assertContentDescriptionEquals("Open on Wikipedia").performClick()
        compose.onNodeWithTag(pageButtonTag(1)).assert(hasText("Search")).performClick()
        compose.onNodeWithTag(pageButtonTag(2)).assertContentDescriptionEquals("Random").performClick()
        compose.waitForIdle()
        assertEquals(listOf(open.tap, search.tap, random.tap), taps)

        fontScale = 1.5f
        compose.waitForIdle()
        assertEquals("a large font", listOf(48f, 216f, 48f), (0..2).map { Math.round(bounds(it).width.value).toFloat() })

        fontScale = 1f
        row = listOf(search, random)
        compose.waitFor("two buttons") { compose.onAllNodesWithTag(pageButtonTag(2)).fetchSemanticsNodes().isEmpty() }
        assertEquals("with one icon", listOf(264f, 56f), (0..1).map { Math.round(bounds(it).width.value).toFloat() })
    }

    /** The names are 48 dp tall over the button, which has the whole width; at the first page nothing moves. */
    @Test
    fun theNamesAreOverTheButton() {
        val taps = mutableListOf<String?>()
        element(PluginPage.Pager.NAMES) { taps += it.args }
        compose.waitForIdle()
        val name = bounds(2)
        val own = bounds(1)
        assertEquals(48f, name.height.value, 1f)
        assertEquals(56f, own.height.value, 1f)
        assertEquals(328f, own.width.value, 1f)
        assertTrue("the names are over the button", name.bottom <= own.top + 1.dp)
        compose.onNodeWithTag(pageButtonTag(0)).assert(hasText("Chlorine")).performClick()
        compose.onNodeWithTag(pageButtonTag(2)).assert(hasText("Potassium")).performClick()
        compose.runOnIdle { assertEquals(listOf<String?>("17", "19"), taps) }

        previous = null
        compose.waitForIdle()
        compose.onNodeWithTag(pageButtonTag(0)).assertDoesNotExist()
        assertEquals(own, bounds(1))
        assertEquals(name, bounds(2))
    }

    /** A long label shows whole in 56 dp, on two lines at most, also on a narrow phone and at a large font. */
    @Test
    fun aLongLabelFitsTheButton() {
        element(PluginPage.Pager.ARROWS)
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (text in listOf("Set as wallpaper", "Als Hintergrundbild fest")) for (width in listOf(360, 320)) for (font in listOf(1f, 1.3f, 2f)) {
            label = text
            widthDp = width
            fontScale = font
            compose.waitForIdle()
            val at = "$text at $width dp, font $font"
            assertEquals(at, 56f, bounds(1).height.value, 1f)
            for (i in listOf(0, 2)) assertTrue(at, bounds(i).width >= 47.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(words and hasText(text), useUnmergedTree = true).fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            assertTrue(at, layout.lineCount <= 2)
            // Not hasVisualOverflow: the layout a test gets has the button's whole room as its width, so it says true for any shorter label.
            val lines = 0 until layout.lineCount
            val seen = "$at: ${layout.lineCount} lines of ${layout.layoutInput.style.fontSize} in ${layout.size}"
            assertEquals("$seen: the end is missing", text.length, layout.getLineEnd(lines.last, visibleEnd = true))
            assertFalse("$seen: it ends in an ellipsis", lines.any { layout.isLineEllipsized(it) })
            assertTrue("$seen: a line is wider", lines.all { layout.getLineRight(it) - layout.getLineLeft(it) <= layout.size.width + 1 })
            assertTrue("$seen: the lines are taller", layout.getLineBottom(lines.last) <= layout.size.height + 1)
            val place = compose.onNode(words and hasText(text), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val button = bounds(1)
            assertTrue(
                "$seen: at $place, out of $button",
                place.left >= button.left + 15.dp && place.right <= button.right - 15.dp && place.top >= button.top && place.bottom <= button.bottom,
            )
            for (line in 0 until layout.lineCount - 1) {
                assertTrue("$at: a word is broken", text[layout.getLineEnd(line) - 1] == ' ')
            }
        }
    }

    /** Previous and next alone: a label is on one line with its arrow beside it, in 56 dp, also at a large font. */
    @Test
    fun theLabelsOfPreviousAndNextStayOnOneLine() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                GuiTheme {
                    Box(Modifier.requiredWidth(widthDp.dp)) { PageButtons(emptyList(), previous, PageTurn("1969 to 1942", "2")) {} }
                }
            }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (before in listOf(null, PageTurn("2002 to 1970", "0"))) for (width in listOf(411, 360)) for (font in listOf(1f, 1.5f, 2f)) {
            previous = before
            widthDp = width
            fontScale = font
            compose.waitForIdle()
            val at = "after ${before?.label} at $width dp, font $font"
            for (i in 0..1) assertEquals(at, 56f, bounds(i).height.value, 1f)
            for (label in listOfNotNull(before?.label, "1969 to 1942")) {
                val layouts = mutableListOf<TextLayoutResult>()
                val node = compose.onNode(words and hasText(label), useUnmergedTree = true)
                node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                val layout = layouts.single()
                assertEquals("$label $at", 1, layout.lineCount)
                assertFalse("$label $at is cut", layout.isLineEllipsized(0))
                assertTrue("$label $at: ${layout.layoutInput.style.fontSize}", layout.layoutInput.style.fontSize.value * font >= 13f)
            }
        }
    }

    /** A turn to a page with the other layout: the row that goes stays as it was under the one that fades in. */
    @Test
    fun theRowThatGoesKeepsItsLayout() {
        element(PluginPage.Pager.ARROWS)
        compose.waitForIdle()
        fun widths() = compose.onAllNodesWithTag(pageButtonTag(1)).fetchSemanticsNodes().map { it.size.width / compose.density.density }
        assertEquals(200f, widths().single(), 1f)
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { turnedPager = PluginPage.Pager.NAMES }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        val both = widths().sorted()
        assertEquals("$both", 2, both.size)
        assertEquals(200f, both[0], 1f)
        assertEquals(328f, both[1], 1f)
    }
}
