// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** What Lab's Folder access says uses a folder or file ([FolderAccess.usedBy]). */
class FolderAccessTest {
    @Test
    fun aRowNamesEverythingThatUsesIt() {
        assertEquals(
            listOf("Backups", "Your plugins and shaders, exported and imported", "Files of the plugin wallhaven"),
            FolderAccess.usedBy(
                listOf(FolderAccess.Use.Backups, FolderAccess.Use.Plugins, FolderAccess.Use.Plugin(7, "wallhaven"))
            ),
        )
        assertEquals(listOf("Recent file"), FolderAccess.usedBy(listOf(FolderAccess.Use.Recent(unsaved = false))))
        assertEquals(
            listOf("Recent file, with unsaved changes"),
            FolderAccess.usedBy(listOf(FolderAccess.Use.Recent(unsaved = true))),
        )
    }

    @Test
    fun oneThatNothingUsesSaysSo() = assertEquals(listOf("Not used"), FolderAccess.usedBy(emptyList()))
}
