// LAST_UPDATED: [2026-12-11 Fri 23:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.manifestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the manifest must say for the pages to have a window of their own ([PagesActivity]): one task,
 * apart from home's, with one card in Recents named Kolahal, that Back on its first page closes, card
 * and all.
 */
class PagesManifestTest {
    private val home = manifestActivity(".MainActivity")
    private val pages = manifestActivity(".ui.PagesActivity")

    @Test
    fun aTaskOfItsOwnInRecents() {
        assertTrue(home, "android:excludeFromRecents=\"true\"" in home)
        assertFalse(pages, "excludeFromRecents" in pages || "clearTaskOnLaunch" in pages || "noHistory" in pages)
        assertTrue(pages, "android:taskAffinity=\"\${applicationId}.pages\"" in pages)
        assertTrue(pages, "android:launchMode=\"singleTask\"" in pages)
        assertFalse(pages, "documentLaunchMode" in pages)
    }

    /** The card is Kolahal's, whatever page is open. */
    @Test
    fun itsCardIsNamedKolahal() {
        assertTrue(pages, "android:label=\"@string/app_name\"" in pages)
    }

    /** Back on the first page finishes the window: its card goes with it. */
    @Test
    fun closingItRemovesItsCard() {
        assertTrue(pages, "android:autoRemoveFromRecents=\"true\"" in pages)
    }

    @Test
    fun resizableNotExportedAndAsHomeForChanges() {
        assertFalse(pages, "resizeableActivity=\"false\"" in pages || "screenOrientation" in pages)
        assertTrue(pages, "android:exported=\"false\"" in pages)
        val changes = Regex("""android:configChanges="([^"]+)"""")
        assertEquals(changes.find(home)!!.groupValues[1], changes.find(pages)!!.groupValues[1])
        val keyboard = Regex("""android:windowSoftInputMode="([^"]+)"""")
        assertEquals(keyboard.find(home)!!.groupValues[1], keyboard.find(pages)!!.groupValues[1])
    }
}
