// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the manifest must say for Add to Notes ([com.mtwabpin.kolahal.ui.notes.ShareToNotesActivity]):
 * in other apps' share menu and the menu over selected text, opened over that app without bringing
 * home forward, and leaving no card in Recents.
 */
class ShareToNotesManifestTest {
    private val manifest = sourceFile("src/main/AndroidManifest.xml").readText()

    /** The `<activity>` element named [name], up to its end tag. */
    private fun activity(name: String): String {
        val start = manifest.indexOf("android:name=\"$name\"")
            .also { assertTrue("no activity $name", it >= 0) }
        return manifest.substring(manifest.lastIndexOf("<activity", start), manifest.indexOf("</activity>", start))
    }

    private val share = activity(".ui.notes.ShareToNotesActivity")
    private val home = activity(".MainActivity")

    /** Its `<intent-filter>`s, each as its actions, categories and types. */
    private val filters = Regex("""<intent-filter>(.*?)</intent-filter>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(share).map { f ->
            Regex("""android:(?:name|mimeType)="([^"]+)"""").findAll(f.groupValues[1]).map { it.groupValues[1] }.toList()
        }.toList()

    @Test
    fun itIsInTheShareMenuAndTheSelectionMenuForText() {
        assertTrue(share, "android:exported=\"true\"" in share)
        assertEquals(
            listOf(
                listOf("android.intent.action.SEND", "android.intent.category.DEFAULT", "text/plain", "text/markdown"),
                listOf("android.intent.action.PROCESS_TEXT", "android.intent.category.DEFAULT", "text/plain"),
            ),
            filters,
        )
        assertTrue(share, "android:label=\"@string/add_to_notes\"" in share)
        val strings = sourceFile("src/main/res/values/strings.xml").readText()
        assertTrue("<string name=\"add_to_notes\">Add to Notes</string>" in strings)
    }

    /** Over the other app, in no task of Kolahal's: home stays where it was, and Recents has no card for it. */
    @Test
    fun itOpensOverTheOtherAppWithNoCardInRecents() {
        assertTrue(share, "android:taskAffinity=\"\"" in share)
        assertTrue(share, "android:excludeFromRecents=\"true\"" in share)
        assertTrue(share, "android:noHistory=\"true\"" in share)
        assertFalse(share, "launchMode" in share || "documentLaunchMode" in share)
        assertTrue(share, "android:theme=\"@style/Theme.Kolahal.Share\"" in share)
        val themes = sourceFile("src/main/res/values/themes.xml").readText()
        val style = themes.substring(themes.indexOf("name=\"Theme.Kolahal.Share\""))
        for (item in listOf("windowIsTranslucent", "windowIsFloating")) {
            assertTrue(item, "<item name=\"android:$item\">true</item>" in style.substringBefore("</style>"))
        }
    }

    /** A rotation doesn't build it again, so the text is never saved twice. */
    @Test
    fun itHandlesTheSameChangesAsHome() {
        val changes = Regex("""android:configChanges="([^"]+)"""")
        assertEquals(changes.find(home)!!.groupValues[1], changes.find(share)!!.groupValues[1])
    }

    /** The Play build keeps it: its manifest removes nothing of it. */
    @Test
    fun thePlayBuildKeepsIt() {
        val play = sourceFile("src/play/AndroidManifest.xml").readText()
        assertFalse(play, "ShareToNotesActivity" in play)
    }
}
