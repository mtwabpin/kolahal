// LAST_UPDATED: [2026-12-11 Fri 20:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.withAnimations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A window's bar at the bottom ([CommandScreen]) that comes slides up into place, and one that goes
 * slides back down, showing what it showed.
 */
@RunWith(AndroidJUnit4::class)
class CommandScreenMotionTest {
    @get:Rule
    val compose = createComposeRule()

    private var bar by mutableStateOf(false)

    private fun show() {
        compose.setContent {
            KolahalTheme {
                CommandScreen(
                    title = { Text("Llpage") },
                    onBack = {},
                    actions = if (!bar) null else {
                        { LabeledIconButton(com.mtwabpin.kolahal.R.drawable.ic_search, "Llsearch", onClick = {}) }
                    },
                ) {}
            }
        }
        compose.waitForIdle()
    }

    private fun barTop() = compose.onNodeWithTag("page-bar").fetchSemanticsNode().positionInRoot.y

    private fun bars() = compose.onAllNodesWithTag("page-bar").fetchSemanticsNodes().size

    @Test
    fun aBarSlidesUpAndBackDown() = withAnimations {
        show()
        // Where the bar sits once in place.
        bar = true
        compose.waitForIdle()
        val placed = barTop()
        bar = false
        compose.waitForIdle()
        assertEquals("gone once down", 0, bars())

        compose.mainClock.autoAdvance = false
        try {
            bar = true
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            assertTrue("on its way up", barTop() > placed)
            compose.mainClock.advanceTimeBy(1_000)
            assertEquals("in place", placed, barTop(), 0.5f)

            bar = false
            // A few frames in: the first ones only start the motion.
            compose.mainClock.advanceTimeBy(64)
            assertEquals("still there on its way down", 1, bars())
            assertTrue("on its way down", barTop() > placed)
            compose.mainClock.advanceTimeBy(1_000)
            assertEquals("gone once down", 0, bars())
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
