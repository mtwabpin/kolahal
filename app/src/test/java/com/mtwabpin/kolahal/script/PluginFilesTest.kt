// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of a plugin's files that need no phone: names, text, which folders overlap, `@uses files`, and what a stopped run says. */
class PluginFilesTest {
    private val storage = "com.android.externalstorage.documents"
    private val downloads = "com.android.providers.downloads.documents"

    @Test
    fun aNameIsOnePlainFileName() {
        for (name in listOf("a", "photo.jpg", "My list (2).txt", "日本.txt", "a..b", "x".repeat(PluginFiles.MAX_NAME))) {
            assertNull(name, PluginFiles.nameProblem(name))
        }
        val bad = listOf(
            "", " ", ".", "..", ".hidden", "../photo.jpg", "a/b", "/etc/hosts", "a\\b", "a\nb", "a\u0000b", "a\u007fb",
            "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b", "x".repeat(PluginFiles.MAX_NAME + 1),
            // Under 121 characters, but over what Android's storage takes in bytes.
            "日".repeat(100),
        )
        for (name in bad) assertNotNull("'$name'", PluginFiles.nameProblem(name))
        // What this class writes beside a file, and what a saved answer is called, are no names a plugin can use.
        assertNotNull(PluginFiles.nameProblem(PluginFiles.PART + "1"))
        assertNotNull(PluginFiles.nameProblem("saved/1"))
    }

    @Test
    fun onlyTextInUtf8IsRead() {
        assertEquals("aé日🙂\n", PluginFiles.textOf("aé日🙂\n".toByteArray()))
        assertEquals("", PluginFiles.textOf(ByteArray(0)))
        assertNull(PluginFiles.textOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertNull(PluginFiles.textOf(byteArrayOf('a'.code.toByte(), 0)))
        // Cut in the middle of a character.
        assertNull(PluginFiles.textOf("日".toByteArray().copyOf(2)))
    }

    @Test
    fun aFoldersPlaceIsReadFromItsId() {
        assertEquals(FolderPlace("primary", "Pictures/Wallhaven"), FolderPlace.of(storage, "primary:Pictures/Wallhaven"))
        assertEquals(FolderPlace("primary", ""), FolderPlace.of(storage, "primary:"))
        assertEquals(FolderPlace("1A2B-3C4D", "Music"), FolderPlace.of(storage, "1A2B-3C4D:Music"))
        assertEquals(FolderPlace("primary", "Documents/Kolahal"), FolderPlace.of(storage, "home:Kolahal"))
        assertEquals(FolderPlace("primary", "Download"), FolderPlace.of(downloads, "downloads"))
        assertEquals(FolderPlace("primary", "Download/Kolahal"), FolderPlace.of(downloads, "raw:/storage/emulated/0/Download/Kolahal"))
        assertEquals(FolderPlace("1A2B-3C4D", "Music"), FolderPlace.of(downloads, "raw:/storage/1A2B-3C4D/Music"))
        // Ids that say nothing of a place.
        assertNull(FolderPlace.of(downloads, "msd:42"))
        assertNull(FolderPlace.of("com.example.cloud", "primary:Pictures"))
        assertNull(FolderPlace.of(null, "primary:Pictures"))
    }

    @Test
    fun aFolderOverlapsItselfAndWhatItHoldsOrIsIn() {
        fun at(path: String, volume: String = "primary") = FolderPlace(volume, path)
        fun both(a: FolderPlace, b: FolderPlace) = a.overlaps(b).also { assertEquals("$a and $b", it, b.overlaps(a)) }
        assertTrue(both(at("Kolahal"), at("Kolahal")))
        assertTrue(both(at("Kolahal"), at("kolahal")))
        assertTrue(both(at("Kolahal"), at("Kolahal/Files")))
        assertTrue(both(at(""), at("Kolahal")))
        assertFalse(both(at("Kolahal"), at("Kolahal2")))
        assertFalse(both(at("Kolahal/A"), at("Kolahal/B")))
        assertFalse(both(at("Kolahal"), at("Kolahal", "1A2B-3C4D")))
    }

    /** Switching a plugin on never allows its files: that takes a folder. The wallpaper is allowed as every other item. */
    @Test
    fun filesAreNeverAllowedByThemselves() {
        val code = "-- @uses files, wallpaper, notes\nlog(1)"
        assertEquals(mapOf("wallpaper" to true, "notes" to true), ScriptAccess.allowUndecided(code, emptyMap()))
        // What you decided stays.
        assertEquals(
            mapOf("files" to true, "wallpaper" to false, "notes" to true),
            ScriptAccess.allowUndecided(code, mapOf("files" to true, "wallpaper" to false)),
        )
        assertEquals(listOf("files"), ScriptAccess.grants(code, ScriptAccess.allowUndecided(code, emptyMap())).undecided)
    }

    @Test
    fun theirWords() {
        assertEquals("A folder for its files", ScriptAccess.label("files"))
        assertEquals("Change your wallpaper", ScriptAccess.label("wallpaper"))
        assertEquals("can read your files in its folder and use the internet", ScriptAccess.canRead(listOf("files")))
    }

    /** What the editor says of [code], but for the internet, which each request needs too. */
    private fun issues(code: String, lang: ScriptLang = ScriptLang.LUA) =
        ScriptCheck.check(code, lang).map { it.line to it.text }.filterNot { "@uses internet" in it.second }

    @Test
    fun theEditorSaysWhichCallNeedsTheLine() {
        assertEquals(
            listOf(1 to "files.write needs a `-- @uses files` line"),
            issues("files.write('a.txt', 'x')"),
        )
        assertEquals(
            listOf(2 to "http.request's save with a name needs a `-- @uses files` line"),
            issues("local u = 'https://a.com'\nlocal r = http.request{ url = u, save = \"a.jpg\" }"),
        )
        assertEquals(
            listOf(1 to "http.request's file with a name needs a `// @uses files` line"),
            issues("await http.request({ url, method: 'PUT', 'file': 'a.jpg' });", ScriptLang.JS),
        )
        assertEquals(
            listOf(2 to "wallpaper.set with a name needs a `-- @uses files` line"),
            issues("-- @uses wallpaper\nwallpaper.set('a.jpg')"),
        )
        assertEquals(
            listOf(1 to "wallpaper.set needs a `-- @uses wallpaper` line"),
            issues("wallpaper.set(r.file)"),
        )
    }

    /** The calls that make and send files take a name too. The plugins repository's checker says the same words. */
    @Test
    fun theCallsThatMakeFilesNeedTheLineForAName() {
        fun lua(what: String) = listOf(1 to "$what needs a `-- @uses files` line")
        fun js(what: String) = listOf(1 to "$what needs a `// @uses files` line")
        assertEquals(lua("files.zip with a name"), issues("files.zip('a.zip', { { name = 'b', text = 'c' } })"))
        assertEquals(lua("files.zip with a file's name"), issues("local z = files.zip(true, { 'a.txt' })"))
        assertEquals(lua("files.zip with a file's name"), issues("local z = files.zip(true, { { name = 'b', file = 'a.txt' } })"))
        assertEquals(js("files.zip with a file's name"), issues("const z = files.zip(true, [\"a.txt\"]);", ScriptLang.JS))
        assertEquals(lua("db.export with a name"), issues("db.export('a.db')"))
        assertEquals(js("http.base64 with a name"), issues("const b = http.base64(\"a.png\");", ScriptLang.JS))
        for (code in listOf(
            "local z = files.zip(true, { { name = 'a.txt', text = 'b.txt' }, { name = 'c', file = r.file }, r.file })",
            "local f = db.export(true)",
            "local b = http.base64(r.file)",
            "-- @uses files\nfiles.zip('a.zip', { 'a.txt' })",
        )) assertEquals(code, emptyList<Pair<Int, String>>(), issues(code))
    }

    @Test
    fun theBackupsZipNeedsTheBackupLine() {
        assertEquals(listOf(1 to "backup.zip needs a `-- @uses backup` line"), issues("local b = backup.zip()"))
        assertEquals(listOf(1 to "backup.files needs a `// @uses backup` line"), issues("const b = backup.files();", ScriptLang.JS))
    }

    @Test
    fun aFileOfTheRunNeedsNoLine() {
        val fine = listOf(
            "local r = http.request{ url = u, save = true }",
            "local r = http.request{ url = u, method = 'PUT', file = r.file }",
            // Fields of another table, a text that reads like one, a comment, and a comparison.
            "local r = http.request{ url = u, body = { save = 'a.jpg', file = 'b' } }",
            "local r = http.request{ url = u, body = \"save = 'a.jpg'\" }",
            "local r = http.request{ url = u, -- save = 'a.jpg'\n  save = true }",
            "local save = 'a.jpg'\nlocal r = http.request{ url = u }",
            "-- @uses wallpaper\nwallpaper.set(r.file, { where = 'home' })",
            "-- @uses files\nlocal r = http.request{ url = u, save = 'a.jpg' }",
        )
        for (code in fine) assertEquals(code, emptyList<Pair<Int, String>>(), issues(code))
    }

    @Test
    fun saveIsTrueOrAName() {
        assertNull(HostApi.saveOf(null))
        assertNull(HostApi.saveOf(false))
        assertEquals(HostApi.Save.ForTheRun, HostApi.saveOf(true))
        assertEquals(HostApi.Save.Named("a.jpg"), HostApi.saveOf("a.jpg"))
        for (bad in listOf(1.0, emptyMap<String, Any>(), listOf("a"))) {
            assertTrue("$bad", runCatching { HostApi.saveOf(bad) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    /** A run that its folder stopped says why, with a tap that allows its files or opens its page. */
    @Test
    fun whatAStoppedRunSays() {
        fun outcome(message: String) = runOutcome(
            "walls", java.io.IOException("walls:3: $message"), RunStop.Denied("files", message), repl = false, redact = { it }, errorLine = { 3 },
        )
        val off = outcome(PluginFolders.OFF + "\nAllow them to run it")
        assertEquals("walls: files are off for this plugin\nTap to allow them", off.line)
        assertEquals("stopped: files off", off.status)
        assertEquals(mapOf("run" to "plugin allow walls files"), off.extra)
        assertTrue(off.switchOff)

        val none = outcome(PluginFolders.NONE + "\nPick one on its page")
        assertEquals("walls: this plugin has no folder yet\nTap to pick one", none.line)
        assertEquals(mapOf("run" to "gui plugins walls"), none.extra)

        assertEquals("walls: its folder can't be opened\nTap to pick a folder again", outcome(PluginFolders.LOST).line)

        // Caught, then another error: that one is the run's.
        val other = runOutcome(
            "walls", IllegalStateException("bad value"), RunStop.Denied("files", PluginFolders.NONE), repl = false, redact = { it }, errorLine = { null },
        )
        assertEquals("walls: bad value", other.line)
    }
}
