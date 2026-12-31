// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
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

/** A contents card's sections on a plugin's page ([pageContents]), as drawn on a page 379 dp wide (a 411 dp phone's). */
@RunWith(AndroidJUnit4::class)
class ContentsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<WidgetSpec.Contents?>(null)
    private var fontScale by mutableStateOf(1f)
    private var composed = false
    private val taps = mutableListOf<WidgetTap>()

    /** [spec] on a page, as its first card; a later call gives it again, as a run does. */
    private fun show(spec: WidgetSpec.Contents) {
        if (composed) {
            compose.runOnIdle { shown = spec }
            compose.waitForIdle()
            return
        }
        shown = spec
        composed = true
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                KolahalTheme {
                    GuiTheme {
                        CompositionLocalProvider(LocalOnPage provides true) {
                            shown?.let { card ->
                                Box(Modifier.width(WIDTH_DP.dp).fillMaxHeight()) {
                                    val contents = rememberPageContents(card)
                                    LazyColumn(Modifier.testTag(LIST)) { pageContents(0, card, contents) { taps += it } }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun item(title: String, done: Float? = null, now: Boolean = false, tap: WidgetTap? = null, detail: String? = null) =
        WidgetSpec.SectionItem(title, detail, done, now, tap)

    private fun course(shells: Float = 0.4f) = WidgetSpec.Contents(
        WidgetBase(),
        listOf(
            WidgetSpec.Section(
                "Molecules", "3 lessons",
                items = listOf(
                    item("Atoms", 1f, tap = WidgetTap(args = "atoms", toPage = true), detail = "Build one from its parts"),
                    item("Shells", shells, now = true, tap = WidgetTap(url = "https://example.org")),
                    item("Ions"),
                ),
            ),
            WidgetSpec.Section("Reactions", items = listOf(item("Rust", tap = WidgetTap(args = "rust")))),
        ),
    )

    private fun section(s: Int) = compose.onNodeWithTag(pageSectionTag(0, s))
    private fun row(s: Int, i: Int) = compose.onNodeWithTag(pageSectionRowTag(0, s, i))
    private fun noState() = SemanticsMatcher("has no state") { it.config.getOrNull(SemanticsProperties.StateDescription) == null }

    @Test
    fun aTapOnASectionFoldsAndUnfoldsIt() {
        show(course())
        section(0).assert(hasStateDescription("Expanded"))
        section(1).assert(hasStateDescription("Collapsed"))
        row(0, 0).assertIsDisplayed()
        row(1, 0).assertDoesNotExist()

        section(1).performClick()
        section(1).assert(hasStateDescription("Expanded"))
        row(1, 0).assertIsDisplayed()

        section(0).performClick()
        section(0).assert(hasStateDescription("Collapsed"))
        row(0, 0).assertDoesNotExist()
        // A run that gives the page again changes neither.
        show(course(shells = 0.6f))
        row(0, 0).assertDoesNotExist()
        row(1, 0).assertIsDisplayed()
        assertEquals("folding runs nothing", emptyList<WidgetTap>(), taps)
    }

    @Test
    fun aTapOnAnItemIsItsOwn() {
        show(course())
        row(0, 0).assertHasClickAction().performClick()
        row(0, 1).performClick()
        assertEquals(listOf(WidgetTap(args = "atoms", toPage = true), WidgetTap(url = "https://example.org")), taps)
        row(0, 2).assertHasNoClickAction()
        // Only the one that opens a page has an arrow, as in a list.
        compose.onAllNodesWithTag(ROW_ARROW_TAG, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun aScreenReaderHearsHowMuchIsDone() {
        show(course())
        section(0).assert(isHeading()).assert(hasText("Molecules")).assert(hasText("3 lessons")).assert(hasText("1 of 3 done"))
        section(1).assert(hasText("0 of 1 done"))
        row(0, 0).assert(hasStateDescription("Done")).assert(hasText("Build one from its parts"))
        row(0, 1).assert(hasStateDescription("Current, 40% done"))
        row(0, 2).assert(hasStateDescription("Not done"))
    }

    /** A new `done` moves the ring: the state is the new one at once, and the ring is drawn anew. */
    @Test
    fun aChangedDoneMovesTheRing() {
        show(course(shells = 0.1f))
        val before = row(0, 1).captureToImage().asAndroidBitmap()
        show(course(shells = 0.9f))
        row(0, 1).assert(hasStateDescription("Current, 90% done"))
        val after = row(0, 1).captureToImage().asAndroidBitmap()
        assertFalse("the ring is drawn as before", before.sameAs(after))
        show(course(shells = 1f))
        row(0, 1).assert(hasStateDescription("Current, done"))
        section(0).assert(hasText("2 of 3 done"))
    }

    /** A recipe book says nothing of how much is done: no ring, no count and no state. */
    @Test
    fun withoutDoneThereAreNoRings() {
        val soups = WidgetSpec.Section("Soups", items = listOf(item("Leek"), item("Onion")))
        show(WidgetSpec.Contents(WidgetBase(), listOf(soups)))
        compose.onNodeWithText("0 of 2 done", useUnmergedTree = true).assertDoesNotExist()
        row(0, 0).assert(noState())
    }

    @Test
    fun everyRowIsTallEnoughToPress() {
        show(course())
        val rows = listOf(section(0), section(1), row(0, 0), row(0, 1), row(0, 2)).map { it.getUnclippedBoundsInRoot().height }
        assertTrue("$rows", rows.all { it >= 48.dp })
        // One-line rows are one height, with a tap or without.
        assertEquals(rows[3].value, rows[4].value, 0.5f)
    }

    /** With large text the count goes under the words, where it has room. */
    @Test
    fun withLargeTextTheCountIsUnderTheWords() {
        fontScale = 2f
        show(course())
        val title = compose.onNodeWithText("Molecules", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val count = compose.onNodeWithText("1 of 3 done", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("the title ends at ${title.bottom}, the count starts at ${count.top}", count.top >= title.bottom)
    }

    /** 600 items: only those in view are made, and the last can be scrolled to and tapped. */
    @Test
    fun sixHundredItemsScroll() {
        val sections = List(10) { s ->
            WidgetSpec.Section("Part ${s + 1}", open = true, items = List(60) { item("Part ${s + 1}, item ${it + 1}", it / 60f, tap = WidgetTap(args = "$s $it")) })
        }
        show(WidgetSpec.Contents(WidgetBase(), sections))
        row(0, 0).assertIsDisplayed()
        row(5, 0).assertDoesNotExist()
        compose.onNodeWithTag(LIST).performScrollToNode(hasText("Part 10, item 60"))
        row(9, 59).assertIsDisplayed().performClick()
        assertEquals(listOf(WidgetTap(args = "9 59")), taps)
        row(0, 0).assertDoesNotExist()
    }

    private companion object {
        const val WIDTH_DP = 379
        const val LIST = "contents-list"
    }
}
