// LAST_UPDATED: [2026-12-11 Fri 16:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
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
 * A GUI sheet closed by one of its own buttons ([SheetCloser.close]) slides down as with Back, and the
 * button's action runs once the sheet is out of sight. With Android's animations off, it runs at once.
 */
@RunWith(AndroidJUnit4::class)
class GuiSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private var dismissed = 0
    private var ran = ""

    /** A sheet with a closing button in its content and one in its foot. Its owner keeps it, closed or not. */
    private fun show() {
        compose.setContent {
            KolahalTheme {
                GuiSheet(onDismiss = { dismissed++ }, foot = { sheet ->
                    Button(shapes = ButtonDefaults.shapes(), onClick = { sheet.close { ran += "foot, closed $dismissed; " } }) {
                        Text("Llfoot")
                    }
                }) { sheet ->
                    Text("Llsheet")
                    Button(shapes = ButtonDefaults.shapes(), onClick = { sheet.close { ran += "content, closed $dismissed; " } }) {
                        Text("Llcontent")
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Llsheet").assertIsDisplayed()
    }

    /**
     * A tap slides the sheet down; the action waits until the sheet is out of sight, then runs after the
     * dismiss. The first tap wins: another one while it slides down does nothing.
     */
    @Test
    fun aButtonRunsItsActionOnceTheSheetHasSlidDown() = withAnimations {
        show()
        fun top() = compose.onNodeWithText("Llsheet").fetchSemanticsNode().positionInRoot.y
        fun ran(): String {
            var r = ""
            compose.runOnUiThread { r = ran }
            return r
        }
        val start = top()
        compose.mainClock.autoAdvance = false
        try {
            // By its action, not a touch: the sheet may be moving.
            compose.onNodeWithText("Llcontent").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("Llfoot").performSemanticsAction(SemanticsActions.OnClick)
            assertEquals("nothing runs as the sheet starts down", "", ran())
            compose.onNodeWithText("Llsheet").assertIsDisplayed()
            // Frame by frame: while the action hasn't run, the sheet is still on its way down.
            var frames = 0
            while (ran().isEmpty() && frames < 120) {
                compose.mainClock.advanceTimeByFrame()
                frames++
                if (ran().isEmpty()) assertTrue("the sheet moves down", top() > start)
            }
            assertEquals("content, closed 1; ", ran())
            // The action runs once the sheet is out of sight, not while it still shows.
            compose.onNodeWithText("Llsheet").assertIsNotDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        assertEquals("content, closed 1; ", ran)
        assertEquals(1, dismissed)
        // Slid down, not taken away: it is still there, out of sight, until its owner drops it.
        compose.onNodeWithText("Llsheet").assertIsNotDisplayed()
    }

    /** With Android's animations off, the dismiss and the action run in the tap itself. */
    @Test
    fun withAnimationsOffAButtonActsAtOnce() = withoutAnimations {
        show()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("Llfoot").performSemanticsAction(SemanticsActions.OnClick)
            compose.runOnUiThread {
                assertEquals("foot, closed 1; ", ran)
                assertEquals(1, dismissed)
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
