// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.script.PluginDownloads
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.terminal.commands.UpdateCommands
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The bar `update install` puts above the prompt while it downloads. */
@RunWith(AndroidJUnit4::class)
class UpdateProgressLineTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun itSaysHowMuchHasCome() {
        compose.setContent {
            KolahalTheme {
                UpdateProgressLine(
                    UpdateCommands.Progress(
                        4L * 1024 * 1024,
                        10L * 1024 * 1024
                    )
                )
            }
        }
        compose.onNodeWithText("Downloading update").assertIsDisplayed()
        compose.onNodeWithText("4 MB / 10 MB  40%").assertIsDisplayed()
    }

    /** Nothing downloading: the log keeps the row. */
    @Test
    fun itsGoneWithoutADownload() {
        compose.setContent { KolahalTheme { UpdateProgressLine() } }
        compose.onNodeWithTag("update-progress").assertDoesNotExist()
    }

    /** The same line for a plugin: its name, and its data counted with it. */
    @Test
    fun aPluginsDownloadShowsTheSameWay() {
        compose.setContent { KolahalTheme { PluginDownloadLine(PluginDownloads.Progress("Learn", 12_000_000, 28_000_000)) } }
        compose.onNodeWithText("Downloading Learn").assertIsDisplayed()
        compose.onNodeWithText("12 MB / 28 MB  42%").assertIsDisplayed()
    }

    /** One that is over in a moment never shows. */
    @Test
    fun itComesOnceTheDownloadHasLasted() {
        compose.setContent { KolahalTheme { PluginDownloadLine() } }
        compose.onNodeWithTag(PLUGIN_PROGRESS_TAG).assertDoesNotExist()
        val listed = object : ScriptSources.Listed {
            override val name = "learn"
            override val source = "own/list"
            override val title = "Learn"
            override val desc = ""
            override val author = ""
            override val version = "1"
            override val tags = emptyList<String>()
            override val requires: String? = null
            override val folder: String? = null
        }
        runBlocking {
            PluginDownloads.following(listed) { track ->
                track.expect(28_000_000)
                compose.waitUntil(5_000) { compose.onAllNodesWithTag(PLUGIN_PROGRESS_TAG).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("0 B / 28 MB  0%").assertIsDisplayed()
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(PLUGIN_PROGRESS_TAG).fetchSemanticsNodes().isEmpty() }
    }
}
