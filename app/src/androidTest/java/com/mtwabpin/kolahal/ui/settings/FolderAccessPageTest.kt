// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.AutoBackup
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.ui.settings.FolderAccess.Grant
import com.mtwabpin.kolahal.ui.settings.FolderAccess.Use
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Folder access: what its rows and its question say, and that removing one clears what used it. */
@RunWith(AndroidJUnit4::class)
class FolderAccessPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val backup = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
    private val plugins = context.getSharedPreferences("script_folder", Context.MODE_PRIVATE)
    private val backupWas = backup.getString("folder", null)
    private val pluginsWas = plugins.getString("uri", null)

    @After
    fun tearDown() {
        backup.edit(commit = true) { putString("folder", backupWas) }
        plugins.edit(commit = true) { putString("uri", pluginsWas) }
    }

    private fun tree(name: String) = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A$name")

    private fun grant(name: String, vararg uses: Use, folder: Boolean = true, readOnly: Boolean = false, opens: Boolean = true) =
        Grant(tree(name), name, folder, readOnly, opens, uses.toList())

    private fun show(grants: List<Grant>, onRemoved: (Grant) -> Unit = {}) = compose.setContent {
        GuiTheme {
            var asking by remember { mutableStateOf<Grant?>(null) }
            LazyColumn { folderAccessPage(grants) { asking = it } }
            asking?.let { RemoveAccessDialog(it, { asking = null }) { asking = null; onRemoved(it) } }
        }
    }

    @Test
    fun rowsSayWhatUsesThemAndRemovingAsksFirst() {
        var removed: Grant? = null
        show(
            listOf(
                grant("Backups", Use.Backups),
                grant("Old", opens = false),
                grant("notes.txt", Use.Recent(unsaved = true), folder = false, readOnly = true),
            )
        ) { removed = it }
        for (text in listOf("Folders", "Files", "Not used", "Can't be opened", "Read only", "Recent file, with unsaved changes"))
            compose.onNodeWithText(text).assertIsDisplayed()

        compose.onNodeWithContentDescription("Remove access to Backups").performClick()
        compose.onNodeWithText("Remove access to Backups?").assertIsDisplayed()
        compose.onNodeWithText("Automatic backups are turned off", substring = true).assertIsDisplayed()
        compose.onNodeWithText("The files in it aren't deleted.", substring = true).assertIsDisplayed()
        assertNull(removed)
        compose.onNodeWithText("Cancel").performClick()
        assertNull(removed)

        compose.onNodeWithContentDescription("Remove access to Backups").performClick()
        compose.onNodeWithText("Remove access").performClick()
        assertEquals("Backups", removed?.name)
    }

    @Test
    fun withNoneItSaysSo() {
        show(emptyList())
        compose.onNodeWithText("Kolahal has access to no folders or files").assertIsDisplayed()
    }

    @Test
    fun removingClearsEverythingThatUsedTheFolder() {
        val shared = tree("Kolahal")
        backup.edit(commit = true) { putString("folder", shared.toString()) }
        plugins.edit(commit = true) { putString("uri", shared.toString()) }
        Config.get(context).set(Keys.BACKUP_AUTO, "daily")
        assertEquals(listOf(Use.Backups, Use.Plugins), FolderAccess.uses(context, shared))

        FolderAccess.remove(context, shared)
        assertNull(AutoBackup.folder(context))
        assertNull(ScriptFolder(context).uri)
        assertEquals("off", Config.get(context)[Keys.BACKUP_AUTO])
        assertTrue(FolderAccess.uses(context, shared).isEmpty())
    }
}
