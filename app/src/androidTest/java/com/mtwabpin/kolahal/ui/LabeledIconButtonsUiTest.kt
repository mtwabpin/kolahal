// LAST_UPDATED: [2026-12-23 Wed 18:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.editor.EditorAction
import com.mtwabpin.kolahal.ui.editor.EditorFab
import com.mtwabpin.kolahal.ui.editor.EditorIconButton
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An icon button shows its label on a long-press, and a tap still does what it does. */
@RunWith(AndroidJUnit4::class)
class LabeledIconButtonsUiTest {
    @get:Rule
    val compose = createComposeRule()

    /**
     * The editor's floating Run keeps its own long-press (Run with…): no label covers it, and the
     * release at its end doesn't run. A tap runs. An icon button (Save) shows its label.
     */
    @Test
    fun aButtonWithALongPressOfItsOwnKeepsIt() {
        var runWith by mutableIntStateOf(0)
        var runs by mutableIntStateOf(0)
        compose.setContent {
            KolahalTheme {
                androidx.compose.foundation.layout.Row {
                    EditorFab(
                        EditorAction(
                            R.drawable.ic_play,
                            "Run",
                            onLongClick = { runWith++ },
                            longClickLabel = "Run with…",
                        ) { runs++ },
                        expanded = false,
                    )
                    EditorIconButton(R.drawable.ic_save, "Save") {}
                }
            }
        }
        compose.onNodeWithContentDescription("Run").performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(1 to 0, runWith to runs) }
        compose.onNodeWithText("Run").assertDoesNotExist()
        compose.onNodeWithContentDescription("Run").performClick()
        compose.runOnIdle { assertEquals(1 to 1, runWith to runs) }
        compose.onNodeWithContentDescription("Save").performTouchInput { longClick() }
        compose.waitUntil(3_000) { compose.onAllNodesWithTextCount("Save") > 0 }
    }

    /** Back's arrow points to where the page came from: left, and right in a right-to-left language. */
    @Test
    fun backsArrowTurnsRoundRightToLeft() {
        var side by mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides side) { GuiTheme { Surface { BackButton {} } } }
        }
        // The arrow's head is on the side with more of its ink.
        fun inkLeftAndRight(): Pair<Int, Int> {
            val picture = compose.onNodeWithContentDescription("Back").captureToImage().toPixelMap()
            val ground = picture[0, 0]
            val ink = (0 until picture.width).flatMap { x -> (0 until picture.height).filter { y -> picture[x, y] != ground }.map { x } }
            return ink.count { it < picture.width / 2 } to ink.count { it >= picture.width / 2 }
        }
        val (left, right) = inkLeftAndRight()
        assertTrue("left to right: $left left, $right right", left > right)
        side = LayoutDirection.Rtl
        compose.waitForIdle()
        val (leftNow, rightNow) = inkLeftAndRight()
        assertTrue("right to left: $leftNow left, $rightNow right", rightNow > leftNow)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
