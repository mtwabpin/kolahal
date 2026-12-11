// LAST_UPDATED: [2026-12-11 Fri 22:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.withoutAnimations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A tab page that opens a page of its own (Settings' main page and a category), in a [PageStack]:
 * each page is drawn whole, its own bars and all, and moves as one. Forward, the page comes in from the
 * end side while the tab page, its tabs with it, goes toward the start side; Back is the reverse. The tabs
 * never slide down on their own. With Android's animations off, the page changes at once.
 */
@RunWith(AndroidJUnit4::class)
class GuiListPageMotionTest {
    @get:Rule
    val compose = createComposeRule()

    private var tabbed by mutableStateOf(true)

    private fun show() {
        compose.setContent {
            KolahalTheme {
                PageStack(key = if (tabbed) "main" else "page", depth = if (tabbed) 0 else 1, under = {}) { page ->
                    val main = page == "main"
                    GuiListPage(
                        title = { Text(if (main) "Lltab" else "Llpage") },
                        subtitle = null,
                        onBack = {},
                        search = if (main) PageSearch("", {}, "Search") else null,
                        tabs = if (main) {
                            { Text("Lltabs", Modifier.fillMaxWidth().height(80.dp)) }
                        } else null,
                    ) {
                        item(key = "first") { Text(if (main) "Llmainrow" else "Llpagerow") }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Lltabs").assertIsDisplayed()
    }

    /** Where the one node with [text] is, or null while it isn't drawn. */
    private fun at(text: String): Offset? =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().singleOrNull()?.positionInRoot

    /** The frames of a change made by [change]: where the two titles, the tabs and the two first rows are in each. */
    private fun frames(change: () -> Unit): List<Map<String, Offset?>> {
        compose.mainClock.autoAdvance = false
        val seen = mutableListOf<Map<String, Offset?>>()
        try {
            compose.runOnUiThread(change)
            repeat(40) {
                compose.mainClock.advanceTimeByFrame()
                seen += listOf("Lltab", "Llpage", "Lltabs", "Llmainrow", "Llpagerow").associateWith { at(it) }
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        return seen
    }

    @Test
    fun theWholePageMovesInAndBackMovesItOut() = withAnimations {
        show()
        val tabTitle = at("Lltab")!!
        val tabs = at("Lltabs")!!
        val mainRow = at("Llmainrow")!!

        val forward = frames { tabbed = false }
        val pageTitle = at("Llpage")!!
        compose.onNodeWithText("Lltab").assertDoesNotExist()
        compose.onNodeWithText("Lltabs").assertDoesNotExist()
        // Both pages drawn, each moved sideways from its place, all of a page's parts by the same amount.
        val both = forward.filter { it["Lltab"] != null && it["Llpage"] != null }
        assertTrue("both pages are drawn while the page comes in: $forward", both.isNotEmpty())
        assertTrue(
            "the page comes in from the end side and the tab page goes toward the start side: $both",
            both.any { it.getValue("Llpage")!!.x > pageTitle.x + 1 && it.getValue("Lltab")!!.x < tabTitle.x - 1 },
        )
        for (frame in both) {
            val shift = frame.getValue("Lltab")!!.x - tabTitle.x
            assertEquals("the tabs move with their page: $frame", shift, frame.getValue("Lltabs")!!.x - tabs.x, 1f)
            assertEquals("the list moves with its page: $frame", shift, frame.getValue("Llmainrow")!!.x - mainRow.x, 1f)
            assertEquals("the tabs don't slide down: $frame", tabs.y, frame.getValue("Lltabs")!!.y, 1f)
            assertEquals("the tab page's bar keeps its height: $frame", mainRow.y, frame.getValue("Llmainrow")!!.y, 1f)
        }

        val back = frames { tabbed = true }
        compose.onNodeWithText("Llpage").assertDoesNotExist()
        val backBoth = back.filter { it["Lltab"] != null && it["Llpage"] != null }
        assertTrue("both pages are drawn while Back takes the page out: $back", backBoth.isNotEmpty())
        assertTrue(
            "the tab page comes back from the start side and the page goes toward the end side: $backBoth",
            backBoth.any { it.getValue("Lltab")!!.x < tabTitle.x - 1 && it.getValue("Llpage")!!.x > pageTitle.x + 1 },
        )
        assertEquals("the tab page is back in its place", tabTitle, at("Lltab"))
        assertEquals("its tabs too", tabs, at("Lltabs"))
    }

    @Test
    fun withAnimationsOffThePageChangesAtOnce() = withoutAnimations {
        show()
        val forward = frames { tabbed = false }
        val pageTitle = at("Llpage")!!
        assertTrue("never two pages at once: $forward", forward.none { it["Lltab"] != null && it["Llpage"] != null })
        assertTrue(
            "the page is in its place from its first frame: $forward",
            forward.filter { it["Llpage"] != null }.all { it.getValue("Llpage") == pageTitle },
        )
        compose.onNodeWithText("Lltabs").assertDoesNotExist()
    }
}
