// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The switch of a plugin's folder and the button under it ([PluginFolderRow]), without a folder, with one, and with one that is lost. */
@RunWith(AndroidJUnit4::class)
class PluginFolderRowTest {
    @get:Rule
    val compose = createComposeRule()
    private var folder by mutableStateOf<PluginFolder?>(null)
    private val switched = ArrayList<Boolean>()
    private var picks = 0

    @Test
    fun whatItShowsInEachState() {
        compose.setContent {
            KolahalTheme {
                GuiTheme { Column { PluginFolderRow(folder != null, folder, { switched += it }, { picks++ }) } }
            }
        }
        val row = compose.onNode(isToggleable())
        val button = compose.onNodeWithTag(FOLDER_BUTTON_TAG)
        row.assert(isOff()).assert(hasText(ScriptAccess.help(PluginFolders.USES)))
        button.assertDoesNotExist()
        row.performClick()

        folder = PluginFolder("Pictures/Wallhaven")
        row.assert(isOn()).assert(hasText("Pictures/Wallhaven")).assert(hasText(FILES_STAY))
        button.assert(hasText(CHANGE_FOLDER)).assertHeightIsAtLeast(48.dp).performClick()

        folder = PluginFolder(null)
        row.assert(isOn()).assert(hasText(FOLDER_LOST))
        button.assert(hasText(PICK_FOLDER)).performClick()
        row.performClick()

        compose.runOnIdle {
            assertEquals(listOf(true, false), switched)
            assertEquals(2, picks)
        }
    }
}
