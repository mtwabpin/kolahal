// LAST_UPDATED: [2026-12-24 Thu 16:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.settings.CrashRow
import com.mtwabpin.kolahal.ui.settings.crashReportsPage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A page with nothing to list ([EmptyPage]), in the test's own window, which is as tall as a phone. */
@RunWith(AndroidJUnit4::class)
class EmptyPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val config = Config.get(InstrumentationRegistry.getInstrumentation().targetContext)

    /** Every picture draws. Each title is a heading, and a screen reader has nothing to say about a picture. */
    @Test
    fun everyPictureDrawsAndIsPassedOver() {
        config.set(Keys.HOME_STYLE, "gui")
        compose.setContent {
            GuiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (picture in EmptyPicture.entries) EmptyPage(picture, "None of ${picture.name}", "One line")
                }
            }
        }
        compose.onAllNodesWithTag(EMPTY_PICTURE_TAG).assertCountEquals(EmptyPicture.entries.size)
        for (picture in EmptyPicture.entries) compose.onNode(hasText("None of ${picture.name}") and isHeading()).assertExists()
        val art = compose.onAllNodesWithTag(EMPTY_PICTURE_TAG).fetchSemanticsNodes()
        for (node in art) assertFalse(SemanticsProperties.ContentDescription in node.config)
    }

    /** The TTY style is text alone. */
    @Test
    fun theTtyStyleHasNoPicture() {
        config.set(Keys.HOME_STYLE, HomeStyles.TTY)
        compose.setContent { GuiTheme { EmptyPage(EmptyPicture.TODO, "No todos yet", "Add one below") } }
        compose.onNodeWithText("No todos yet").assertExists()
        compose.onNodeWithText("Add one below").assertExists()
        compose.onNodeWithTag(EMPTY_PICTURE_TAG).assertDoesNotExist()
    }

    /** Crash reports explains its rows only when there are some: nothing while they are read, and nothing over the empty page. */
    @Test
    fun crashReportsWithNoneHasNoHint() {
        var crashes by mutableStateOf<List<CrashRow>?>(null)
        compose.setContent { GuiTheme { LazyColumn { crashReportsPage(crashes, onOpen = {}, onDeleteAll = {}) } } }
        val hint = hasText("keeps its last 10 crash reports", substring = true)
        compose.onNode(hint).assertDoesNotExist()
        compose.runOnIdle { crashes = emptyList() }
        compose.onNodeWithText("No crash reports").assertExists()
        compose.onNode(hint).assertDoesNotExist()
        compose.onNodeWithText("Delete all").assertDoesNotExist()
    }
}
