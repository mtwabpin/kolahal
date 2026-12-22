// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A `terminal` card ([TerminalBody]): the newest lines at every size, and a cursor only while the program runs. */
@RunWith(AndroidJUnit4::class)
class TerminalCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<Pair<WidgetSpec.Terminal, DpSize>?>(null)

    private fun show(spec: WidgetSpec.Terminal, size: DpSize) {
        if (shown == null) compose.setContent {
            KolahalTheme {
                GuiTheme {
                    shown?.let { (spec, size) ->
                        Box(Modifier.width(size.width)) {
                            WidgetCard(title = "Build", height = size.height, spec = spec, note = null, description = "")
                        }
                    }
                }
            }
        }
        shown = spec to size
        compose.waitForIdle()
    }

    private fun terminal(lines: List<String>, running: Boolean = false) =
        WidgetSpec.Terminal(WidgetBase(title = "Build", icon = "terminal"), lines, running)

    private fun cursors() = compose.onAllNodesWithTag(TERMINAL_CURSOR_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

    /** The last line is whole inside the card with the one before it over it, and the oldest give way. */
    @Test
    fun theNewestLinesShowAtEachSize() {
        val lines = (1..60).map { "step $it" }
        for ((name, size) in SIZES) {
            show(terminal(lines), size)
            val last = compose.onNodeWithText("step 60", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
            val before = compose.onNodeWithText("step 59", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
            val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$name: the last line is cut", last.bottom <= card.bottom)
            assertTrue("$name: the lines are out of order", before.top < last.top)
            compose.onNodeWithText("step 1", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    /** One cursor, on the last line, while the program runs. None when it is done. */
    @Test
    fun theCursorShowsOnlyWhileItRuns() {
        for ((name, size) in SIZES) {
            show(terminal(listOf("one", "two")), size)
            assertEquals("$name: done", 0, cursors())
            show(terminal(listOf("one", "two"), running = true), size)
            assertEquals("$name: running", 1, cursors())
            val cursor = compose.onNodeWithTag(TERMINAL_CURSOR_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val two = compose.onNodeWithText("two", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$name: the cursor is not after the last line", cursor.left >= two.right && cursor.top < two.bottom && cursor.bottom > two.top)
        }
    }

    /** With no lines yet: a cursor alone while it runs, and words when it doesn't. */
    @Test
    fun withoutLines() {
        show(terminal(emptyList(), running = true), DpSize(172.dp, 184.dp))
        assertEquals(1, cursors())
        compose.onNodeWithText("No output yet", useUnmergedTree = true).assertDoesNotExist()
        show(terminal(emptyList()), DpSize(172.dp, 184.dp))
        assertEquals(0, cursors())
        compose.onNodeWithText("No output yet", useUnmergedTree = true).assertIsDisplayed()
    }

    private companion object {
        /** On a phone 384 dp wide, the narrowest common one. */
        val SIZES = mapOf(
            "1x1" to DpSize(80.dp, 80.dp),
            "2x2" to DpSize(172.dp, 184.dp),
            "4x1" to DpSize(352.dp, 84.dp),
            "4x2" to DpSize(352.dp, 184.dp),
            "4x4" to DpSize(352.dp, 376.dp),
        )
    }
}
