// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.manifestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the manifest must say for each plugin's page to have a window of its own ([PluginPageActivity]): a
 * task for each address, apart from home's and the pages', with a card in Recents that Back on its first page takes away.
 */
class PluginPageManifestTest {
    private val home = manifestActivity(".MainActivity")
    private val pages = manifestActivity(".ui.PagesActivity")
    private val page = manifestActivity(".ui.PluginPageActivity")

    private fun value(activity: String, name: String) = Regex("""android:$name="([^"]+)"""").find(activity)?.groupValues?.get(1)

    @Test
    fun aTaskForEachPluginInRecents() {
        assertEquals("intoExisting", value(page, "documentLaunchMode"))
        assertEquals("\${applicationId}.pluginpage", value(page, "taskAffinity"))
        assertTrue(value(page, "taskAffinity") !in listOf(value(home, "taskAffinity"), value(pages, "taskAffinity")))
        assertEquals("true", value(page, "autoRemoveFromRecents"))
        // Android ignores documentLaunchMode for an activity with a launch mode of its own.
        assertFalse(page, "launchMode=" in page)
        assertFalse(page, "excludeFromRecents" in page || "clearTaskOnLaunch" in page || "noHistory" in page)
    }

    @Test
    fun resizableNotExportedAndAsHomeForChanges() {
        assertFalse(page, "resizeableActivity=\"false\"" in page || "screenOrientation" in page)
        assertEquals("false", value(page, "exported"))
        for (same in listOf("configChanges", "windowSoftInputMode")) assertEquals(value(home, same), value(page, same))
    }
}
