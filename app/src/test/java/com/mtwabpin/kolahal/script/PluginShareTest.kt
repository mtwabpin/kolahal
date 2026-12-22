// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

/** `@share`: what a plugin takes, what a share is made of, which entries the share menu gets, and the hand-over's files. */
class PluginShareTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun item(text: String? = null, title: String? = null, picture: Boolean = false) = PluginShare.item(text, title, picture)

    @Test
    fun theKindsAreReadFromTheLine() {
        assertEquals(setOf("text", "link", "image"), ScriptMeta.shares("-- @share image, Text link"))
        assertEquals(setOf("link", "image"), ScriptMeta.shares("// @share link\n// @share image, video"))
        assertEquals(emptySet<String>(), ScriptMeta.shares("log('@share link')"))
        // Only its name starts a plugin with a full screen.
        assertEquals(emptySet<String>(), ScriptMeta.shares("-- @uses tty\n-- @share link"))
    }

    /** The word `image` on the line is no picture that the plugin fetches. */
    @Test
    fun theLineAloneIsNoInternetUse() {
        assertFalse(ScriptMeta.usesInternet("-- @share image\nlog('x')"))
        // Reading the link you shared isn't the internet; a link of its own on a line is.
        assertFalse(ScriptMeta.usesInternet("-- @share link\nstore.set('last', event.url)"))
        assertFalse(ScriptMeta.usesInternet("// @share link\nstore.set('last', event?.url)"))
        assertTrue(ScriptMeta.usesInternet("-- @share link\nlog('Saved', { url = event.url })"))
        assertFalse(ScriptMeta.makesRequests("-- @share image\nlog('x')"))
        assertTrue(ScriptMeta.usesInternet("-- @share image\nhttp.get('https://example.com')"))
    }

    @Test
    fun theEditorNamesAWrongKind() {
        fun issues(line: String) = ScriptCheck.check(line, com.mtwabpin.kolahal.data.ScriptLang.LUA).map { it.text }
        assertEquals(emptyList<String>(), issues("-- @share text, link, image"))
        assertEquals(listOf("@share video isn't valid: text, link, image"), issues("-- @share link, video"))
        assertEquals(listOf("@share needs what it takes: text, link, image"), issues("-- @share"))
        assertEquals(1, issues("-- @uses tty\n-- @share link").count { it.startsWith("@share doesn't work with @uses tty") })
    }

    @Test
    fun textWithAnAddressIsALink() {
        val page = item("Read this: https://example.com/a.", "A page")!!
        assertEquals("https://example.com/a", page.url)
        assertEquals("link", page.kindFor(setOf("text", "link")))
        assertEquals("text", page.kindFor(setOf("text")))
        assertNull(page.kindFor(setOf("image")))
        assertEquals(
            mapOf("name" to "share", "kind" to "link", "text" to "Read this: https://example.com/a.", "url" to "https://example.com/a", "title" to "A page"),
            page.event("link"),
        )
        assertFalse("url" in page.event("text"))
    }

    @Test
    fun textWithoutAnAddressIsNoLink() {
        val words = item("intent:#Intent;end and file:///data/x")!!
        assertNull(words.url)
        assertNull(words.kindFor(setOf("link", "image")))
        assertEquals("text", words.kindFor(setOf("text")))
    }

    @Test
    fun aPictureGoesOnlyToThoseThatTakeOne() {
        val picture = item("https://example.com", picture = true)!!
        assertEquals("image", picture.kindFor(setOf("text", "link", "image")))
        assertNull(picture.kindFor(setOf("text", "link")))
        assertEquals("image", item(picture = true)!!.kindFor(setOf("image")))
    }

    @Test
    fun whatHasNoWordsIsNothing() {
        assertNull(item())
        assertNull(item(" \r\n ", " "))
        // A subject alone is the text.
        assertEquals(PluginShare.Item("A title", null, null, false), item(null, "A title"))
    }

    @Test
    fun aLongTextIsCutBetweenCharacters() {
        val text = item("a".repeat(PluginShare.MAX_TEXT - 1) + "\uD83D\uDE00")!!.text!!
        assertEquals(PluginShare.MAX_TEXT - 1, text.length)
    }

    @Test
    fun theLastUsedComeFirst() {
        assertEquals(listOf(5L, 2L, 1L, 3L), PluginShare.ordered(listOf(1L, 2L, 3L, 5L), listOf(5L, 9L, 2L)) { it })
    }

    @Test
    fun theMenuHasOnlyWhatSomePluginTakes() {
        assertEquals(mapOf(ShareTargets.TEXT to false, ShareTargets.IMAGE to false), ShareTargets.wanted(emptySet()))
        assertEquals(mapOf(ShareTargets.TEXT to true, ShareTargets.IMAGE to false), ShareTargets.wanted(setOf("link")))
        assertEquals(mapOf(ShareTargets.TEXT to false, ShareTargets.IMAGE to true), ShareTargets.wanted(setOf("image")))
    }

    @Test
    fun aPictureOverTheLimitOrStoppedThrows() {
        val to = folder.newFile()
        PluginShare.copy(ByteArrayInputStream(ByteArray(10)), to, max = 10)
        assertEquals(10L, to.length())
        assertTrue(runCatching { PluginShare.copy(ByteArrayInputStream(ByteArray(11)), to, max = 10) }.exceptionOrNull() is PluginShare.Problem)
        assertTrue(runCatching { PluginShare.copy(ByteArrayInputStream(ByteArray(1)), to) { false } }.isFailure)
    }

    @Test
    fun whatNoRunCameForGoesAfterADay() {
        val now = 1_800_000_000_000L
        val old = folder.newFolder("old").apply { setLastModified(now - 25 * 3_600_000L) }
        val new = folder.newFolder("new").apply { setLastModified(now - 60_000L) }
        PluginShare.clean(folder.root, now)
        assertFalse(old.exists())
        assertTrue(new.exists())
        PluginShare.clean(File(folder.root, "none"), now)
    }

    /** The window itself isn't exported; its two entries are, off until a plugin takes their kind, each for one type. */
    @Test
    fun theManifestHasTheEntriesOff() {
        val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
        fun element(tag: String, name: String) = Regex("(?s)<$tag\\s.*?>").findAll(manifest).map { it.value }.single { "\"$name\"" in it }
        assertTrue("android:exported=\"false\"" in element("activity", ".ui.scripts.ShareToPluginActivity"))
        assertTrue("android:exported=\"false\"" in element("receiver", ".notify.NotificationActionReceiver"))
        for ((name, type) in mapOf(ShareTargets.TEXT to "text/plain", ShareTargets.IMAGE to "image/*")) {
            val short = name.removePrefix("com.mtwabpin.kolahal")
            val entry = element("activity-alias", short)
            assertTrue(short, "android:enabled=\"false\"" in entry && "android:exported=\"true\"" in entry)
            val filters = manifest.substringAfter("\"$short\"").substringBefore("</activity-alias>")
            assertEquals(listOf(type), Regex("mimeType=\"([^\"]*)\"").findAll(filters).map { it.groupValues[1] }.toList())
            assertEquals(1, Regex("<action ").findAll(filters).count())
            assertTrue("android.intent.action.SEND\"" in filters)
        }
    }
}
