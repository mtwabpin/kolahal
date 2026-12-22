// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.script.ScriptAccess
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the switch of a plugin's folder shows on ([accessOn]). */
class PluginFolderTest {
    private val code = "-- @uses files, clipboard\nreturn 1"
    private val allowed = ScriptAccess.grants(code, mapOf("files" to true, "clipboard" to true))

    /** Allowed and with a folder, also one that can't be opened any more: its row says that. */
    @Test
    fun onWithAFolder() {
        assertTrue(accessOn("files", allowed, 1, mapOf(1L to PluginFolder("Pictures"))))
        assertTrue(accessOn("files", allowed, 1, mapOf(1L to PluginFolder(null))))
        // Not read yet: as allowed, so the switch doesn't move when the folders arrive.
        assertTrue(accessOn("files", allowed, 1, null))
    }

    /** Allowed without a folder of its own, or not allowed with one: off. */
    @Test
    fun offWithoutAFolderOrThePermission() {
        assertFalse(accessOn("files", allowed, 1, mapOf(2L to PluginFolder("Pictures"))))
        assertFalse(accessOn("files", ScriptAccess.grants(code, mapOf("files" to false)), 1, mapOf(1L to PluginFolder("Pictures"))))
    }

    /** Every other access needs no folder. */
    @Test
    fun theOthersNeedNone() = assertTrue(accessOn("clipboard", allowed, 1, emptyMap()))
}
