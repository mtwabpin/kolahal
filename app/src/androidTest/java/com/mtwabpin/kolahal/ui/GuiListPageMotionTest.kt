// LAST_UPDATED: [2026-12-11 Fri 19:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
 * A tab page that opens a page of its own (Settings' main page and a category): the tabs slide down out
 * of view and the top bar grows to the large bar's height over several frames, so the list under it moves
 * down rather than jumping. With Android's animations off, the bar takes its height at once.
 */
@RunWith(AndroidJUnit4::class)
class GuiListPageMotionTest {
    @get:Rule
    val compose = createComposeRule()

    private var tabbed by mutableStateOf(true)

    private fun show() {
        compose.setContent {
            KolahalTheme {
                GuiListPage(
                    title = { Text(if (tabbed) "Lltab" else "Llpage") },
                    subtitle = null,
                    onBack = {},
                    search = if (tabbed) PageSearch("", {}, "Search") else null,
                    tabs = if (tabbed) {
                        { Text("Lltabs", Modifier.fillMaxWidth().height(80.dp)) }
                    } else null,
                ) {
                    item(key = "first") { Text("Llfirst", Modifier.testTag("first")) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Lltabs").assertIsDisplayed()
    }

    private fun y(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
    private fun tabsY() = compose.onNodeWithText("Lltabs").fetchSemanticsNode().positionInRoot.y

    @Test
    fun theTabsSlideDownAndTheListMovesWithTheBar() = withAnimations {
        show()
        val firstAt = y("first")
        val tabsAt = tabsY()
        compose.mainClock.autoAdvance = false
        val firsts = mutableListOf<Float>()
        var tabsMoved = false
        try {
            compose.runOnUiThread { tabbed = false }
            repeat(40) {
                compose.mainClock.advanceTimeByFrame()
                firsts += y("first")
                val tabs = compose.onAllNodesWithText("Lltabs").fetchSemanticsNodes()
                if (tabs.isNotEmpty() && tabs[0].positionInRoot.y > tabsAt) tabsMoved = true
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        val firstEnd = y("first")
        assertTrue("the large bar is taller: the list ends lower ($firstAt → $firstEnd)", firstEnd > firstAt + 1)
        assertTrue("the tabs were seen on their way down", tabsMoved)
        assertTrue(
            "the list passes between where it was and where it ends: $firsts",
            firsts.any { it > firstAt + 1 && it < firstEnd - 1 },
        )
        compose.onNodeWithText("Lltabs").assertDoesNotExist()
    }

    @Test
    fun withAnimationsOffTheBarsChangeAtOnce() = withoutAnimations {
        show()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { tabbed = false }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            val firstAt = y("first")
            compose.mainClock.advanceTimeByFrame()
            assertEquals("the list is already in its place", firstAt, y("first"))
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
