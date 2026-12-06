// LAST_UPDATED: [2026-12-02 Wed 14:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the manifest must say for the script editor and the shader editor to be windows of their own
 * (ui/editor/ScriptEditorActivity.kt, ShaderEditorActivity.kt): a task for each script and each shader,
 * by its address, apart from home's (cleared on Home, kept out of Recents) and from each other's;
 * resizable, for split screen; and the same changes handled as home, where the editors were before.
 */
class EditorWindowsManifestTest {
    private val manifest = sourceFile("src/main/AndroidManifest.xml").readText()

    /** The attributes of the `<activity>` element named [name], up to its end. */
    private fun activity(name: String): String {
        val start = manifest.indexOf("android:name=\"$name\"")
            .also { assertTrue("no activity $name", it >= 0) }
        val end = listOf("/>", "</activity>").map { manifest.indexOf(it, start) }.filter { it >= 0 }.min()
        return manifest.substring(manifest.lastIndexOf("<activity", start), end)
    }

    private val home = activity(".MainActivity")
    private val editors = listOf(".ui.editor.ScriptEditorActivity", ".ui.editor.ShaderEditorActivity").map(::activity)

    /** One task per address, each with a card in Recents, in an affinity of their own. */
    @Test
    fun aTaskForEachScriptAndShader() {
        val affinities = editors.map {
            assertTrue(it, "android:documentLaunchMode=\"intoExisting\"" in it)
            assertFalse(it, "excludeFromRecents" in it || "clearTaskOnLaunch" in it || "noHistory" in it || "launchMode=" in it)
            Regex("""android:taskAffinity="([^"]+)"""").find(it)!!.groupValues[1]
        }
        val others = listOf(home, activity(".ui.TextEditorActivity")).map { Regex("""android:taskAffinity="([^"]+)"""").find(it)?.groupValues?.get(1) }
        assertEquals(affinities, affinities.distinct())
        assertTrue(affinities.none { it in others })
    }

    /** Only Kolahal opens them; nothing turns resizing off; the card has a name until the file's replaces it. */
    @Test
    fun notExportedResizableAndNamed() {
        for (it in editors) {
            assertTrue(it, "android:exported=\"false\"" in it)
            assertFalse(it, "resizeableActivity=\"false\"" in it || "screenOrientation" in it)
            assertTrue(it, "android:label=\"@string/" in it)
        }
    }

    /** A rotation, a resize or a dark mode change doesn't build the window again; the keyboard resizes it. */
    @Test
    fun eachHandlesTheSameChangesAsHome() {
        val changes = Regex("""android:configChanges="([^"]+)"""")
        val keyboard = Regex("""android:windowSoftInputMode="([^"]+)"""")
        for (it in editors) {
            assertEquals(changes.find(home)!!.groupValues[1], changes.find(it)!!.groupValues[1])
            assertEquals(keyboard.find(home)!!.groupValues[1], keyboard.find(it)!!.groupValues[1])
        }
    }
}
