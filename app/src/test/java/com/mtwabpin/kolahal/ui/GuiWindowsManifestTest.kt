// LAST_UPDATED: [2026-12-11 Fri 23:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.manifestActivity
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.terminal.GuiWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the manifest must say for Notes, Todo, Usage and Feeds to be windows of their own ([GuiWindows]): a
 * task each, with a card in Recents named after it, one window each, and resizable. Home's task is
 * cleared on Home and kept out of Recents, so they must not be part of it.
 */
class GuiWindowsManifestTest {
    private val manifest = sourceFile("src/main/AndroidManifest.xml").readText()

    private val home = manifestActivity(".MainActivity")

    /** Each window's activity, as the manifest names it, from the class [GuiWindows] opens. */
    private val windows = GuiWindow.entries.associateWith {
        manifestActivity(GuiWindows.activity(it).name.removePrefix("com.mtwabpin.kolahal"))
    }

    @Test
    fun eachWindowHasATaskOfItsOwnInRecents() {
        // Home's task is the one that loses its pages: the test would mean nothing if that changed.
        assertTrue(home, "android:clearTaskOnLaunch=\"true\"" in home && "android:excludeFromRecents=\"true\"" in home)
        val affinities = windows.map { (window, it) ->
            assertFalse(it, "excludeFromRecents" in it || "clearTaskOnLaunch" in it || "noHistory" in it)
            assertTrue(it, "android:taskAffinity=\"\${applicationId}.${window.name.lowercase()}\"" in it)
            Regex("""android:taskAffinity="([^"]+)"""").find(it)!!.groupValues[1]
        }
        assertEquals(affinities, affinities.distinct())
    }

    /** Opening a window again brings it back: one task each, and no documents. */
    @Test
    fun oneWindowEach() {
        for (it in windows.values) {
            assertTrue(it, "android:launchMode=\"singleTask\"" in it)
            assertFalse(it, "documentLaunchMode" in it)
        }
    }

    /** Its card in Recents says which window it is. */
    @Test
    fun eachIsNamedAfterItsScreen() {
        for ((window, it) in windows) {
            assertTrue(it, "android:label=\"@string/${window.name.lowercase()}_window\"" in it)
        }
    }

    /** Split screen and freeform windows: nothing turns resizing off. Only Kolahal opens them. */
    @Test
    fun resizableAndNotExported() {
        for (it in windows.values) {
            assertFalse(it, "resizeableActivity=\"false\"" in it || "screenOrientation" in it)
            assertTrue(it, "android:exported=\"false\"" in it)
        }
        assertFalse("resizeableActivity=false in the manifest", "resizeableActivity=\"false\"" in manifest)
    }

    /** A rotation, a resize or a dark mode change doesn't build the window again, as for home. */
    @Test
    fun eachHandlesTheSameChangesAsHome() {
        val changes = Regex("""android:configChanges="([^"]+)"""")
        for (it in windows.values) assertEquals(changes.find(home)!!.groupValues[1], changes.find(it)!!.groupValues[1])
    }
}
