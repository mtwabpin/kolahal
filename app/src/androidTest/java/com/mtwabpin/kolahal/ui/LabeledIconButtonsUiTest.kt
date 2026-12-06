// LAST_UPDATED: [2026-12-04 Fri 10:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.editor.EditorAction
import com.mtwabpin.kolahal.ui.editor.EditorFab
import com.mtwabpin.kolahal.ui.editor.EditorIconButton
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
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

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
