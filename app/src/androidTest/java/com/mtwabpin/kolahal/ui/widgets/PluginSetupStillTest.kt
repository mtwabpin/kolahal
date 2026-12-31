// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.SetupShown
import com.mtwabpin.kolahal.terminal.SetupShown.Stage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a plugin's page draws while the plugin is set up, a stage after the other. */
@RunWith(AndroidJUnit4::class)
class PluginSetupStillTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun eachStageHasItsWordsAndItsButton() {
        val setup = mutableStateOf(SetupShown(Stage.ASK, 12_000_000))
        compose.setContent { PluginPageStill(PluginPageState("learn", "", page = null, setup = setup.value), "Learn") }
        compose.onNodeWithText("Set up Learn").assertIsDisplayed()
        compose.onNodeWithText("Downloads 12 MB").assertIsDisplayed()
        compose.onNodeWithTag(pageButtonTag(0)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        setup.value = SetupShown(Stage.WORKING, step = "Reading words", share = 0.5f)
        compose.onNodeWithText("Setting up Learn").assertIsDisplayed()
        compose.onNodeWithText("Reading words").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertIsDisplayed()

        setup.value = SetupShown(Stage.FAILED, why = "The data can't be downloaded\nCheck your internet connection")
        compose.onNodeWithText("Learn couldn't be set up").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()

        setup.value = SetupShown(Stage.DONE)
        compose.onNodeWithText("Learn is set up").assertIsDisplayed()
        compose.onAllNodesWithTag(pageButtonTag(0)).assertCountEquals(0)
    }
}
