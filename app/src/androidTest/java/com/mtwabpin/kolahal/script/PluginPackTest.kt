// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.net.Uri
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.keepOwn
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.ScriptEdits
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** A shared plugin that brings shaders and a web file: they come, change and go with it ([PluginPack]). */
@RunWith(AndroidJUnit4::class)
class PluginPackTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val catalog = ScriptCatalog(context)
    private val cache = File(context.filesDir, "script-catalog.json")
    private val prefs = Stores.SCRIPT_CATALOG.open(context)
    private val hadCache = cache.takeIf { it.exists() }?.readBytes()
    private val hadFetched = prefs.getLong("fetched", -1)
    private val served = HashMap<String, String>()

    private val code = "-- @shaders pk-shells, pk-lattice\n-- @web lesson.html\nlog('v1')"

    @Before
    fun setUp() {
        ScriptCatalog.reader = { url -> (served[url] ?: throw ScriptSources.Missing("HTTP 404")).toByteArray() }
    }

    @After
    fun tearDown() {
        ScriptCatalog.reader = null
        for (name in listOf("pk-atoms", "pk-moved")) repo.byName(name)?.let { repo.delete(it.id) }
        hadCache?.let { cache.writeBytes(it) } ?: cache.delete()
        prefs.edit(commit = true) { if (hadFetched >= 0) putLong("fetched", hadFetched) else remove("fetched") }
    }

    /** kolahal-scripts' list has pk-atoms with [shaders], and answers with its files. Its entry there. */
    private fun listed(code: String = this.code, vararg shaders: Pair<String, String>): ScriptCatalog.Entry {
        val base = ScriptSources.DEFAULT.folderBase(null)
        fun file(path: String, text: String) = JSONObject().put("path", path).put("size", text.toByteArray().size)
            .put("sha256", sha256Hex(text.toByteArray())).also { served[base + path] = text }
        val item = file("scripts/pk-atoms/pk-atoms.lua", code).put("name", "pk-atoms").put("lang", "lua").put("version", "1.0")
            .put("shaders", JSONArray(shaders.map { (n, text) -> file("scripts/pk-atoms/shaders/$n.agsl", text).put("name", n) }))
            .put("web", JSONArray(listOf(file("scripts/pk-atoms/web/lesson.html", LESSON).put("name", "lesson.html"))))
        catalog.keepOwn(JSONObject().put("format", 1).put("scripts", JSONArray(listOf(item))).toString())
        return catalog.cached(ScriptSources.DEFAULT)!!.single()
    }

    private fun install(e: ScriptCatalog.Entry) =
        catalog.download(e).let { catalog.install(e, it, files = catalog.downloadFiles(e, it)) }

    private fun own(plugin: String = "pk-atoms") = PluginPack.all(context, plugin)

    @Test
    fun theyComeChangeAndGoWithIt() {
        val first = listed(code, "pk-shells" to "one", "pk-lattice" to "two")
        val s = install(first)
        assertEquals(mapOf("lesson.html" to LESSON, "pk-lattice" to "two", "pk-shells" to "one"), own())
        assertEquals("one", PluginPack.shader(context, "pk-atoms", "pk-shells"))
        assertNull(PluginPack.shader(context, "pk-other", "pk-shells"))
        assertEquals(LESSON, PluginPack.web(context, "pk-atoms", "lesson.html"))
        assertNull(PluginPack.web(context, "pk-other", "lesson.html"))
        assertFalse("the Shaders tab doesn't list it", Shaders.exists("pk-shells"))
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(first, repo.all()))

        // Only a shader changed: an update all the same.
        val second = listed(code, "pk-shells" to "three", "pk-lattice" to "two")
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, catalog.state(second, repo.all()))
        assertTrue(catalog.copy(s, second)!!.newer)
        // What didn't change is taken from the phone.
        served.keys.removeAll { it.endsWith("pk-lattice.agsl") || it.endsWith("lesson.html") }
        install(second)
        assertEquals(LESSON, own()["lesson.html"])
        assertEquals("three", own()["pk-shells"])
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(second, repo.all()))

        repo.rename(s.id, "pk-moved")
        assertEquals(emptyMap<String, String>(), own())
        assertEquals("three", own("pk-moved")["pk-shells"])
        repo.delete(s.id)
        assertFalse(PluginPack.dir(context, "pk-moved").exists())
    }

    /** A file that isn't the list's, or a shader that is missing, changes nothing. */
    @Test
    fun aBrokenDownloadChangesNothing() {
        val first = listed(code, "pk-shells" to "one", "pk-lattice" to "two")
        install(first)
        val second = listed("$code\nlog('v2')", "pk-shells" to "three", "pk-lattice" to "four")
        served.keys.filter { it.endsWith("pk-lattice.agsl") }.forEach { served[it] = "fiv5" }
        assertThrows(IOException::class.java) { install(second) }
        assertThrows(IllegalStateException::class.java) {
            catalog.install(second, catalog.download(second), files = mapOf("pk-shells" to "three"))
        }
        assertEquals(code, repo.byName("pk-atoms")!!.code)
        assertEquals(mapOf("lesson.html" to LESSON, "pk-lattice" to "two", "pk-shells" to "one"), own())
    }

    /** A list with files that the main file doesn't name: it is refused before any of them is downloaded. */
    @Test
    fun aListWithOtherFilesDownloadsNone() {
        val asked = ArrayList<String>()
        val answers = ScriptCatalog.reader!!
        ScriptCatalog.reader = { url -> answers(url).also { asked += url } }
        val e = listed(code, "pk-shells" to "one", "pk-lattice" to "two", "pk-other" to "three")
        assertThrows(IllegalStateException::class.java) { install(e) }
        assertEquals("only the main file", listOf("pk-atoms.lua"), asked.map { it.substringAfterLast('/') })
        assertNull(repo.byName("pk-atoms"))
    }

    @Test
    fun aBackupHasThem() {
        val s = install(listed(code, "pk-shells" to "one", "pk-lattice" to "two"))
        val file = File(context.cacheDir, "kolahal-backup-pack.zip")
        try {
            Backup(context).export(Uri.fromFile(file))
            repo.delete(s.id)
            assertEquals(emptyMap<String, String>(), own())
            val result = Backup(context).import(Uri.fromFile(file))
            assertEquals(emptyList<String>(), result.skipped.filter { "pk-atoms" in it })
            assertEquals(code, repo.byName("pk-atoms")!!.code)
            assertEquals(mapOf("lesson.html" to LESSON, "pk-lattice" to "two", "pk-shells" to "one"), own())
        } finally {
            file.delete()
        }
    }

    /** The same code with other files is reviewed as other code is: off, and no longer the shared copy. The same files change nothing. */
    @Test
    fun aBackupWithOtherFilesSwitchesItOff() {
        val s = install(listed(code, "pk-shells" to "one", "pk-lattice" to "two"))
        repo.setEnabled(s.id, true)
        val file = File(context.cacheDir, "kolahal-backup-pack.zip")
        try {
            Backup(context).export(Uri.fromFile(file))
            Backup(context).import(Uri.fromFile(file))
            assertTrue("the same files", repo.byName("pk-atoms")!!.enabled)
            assertNotNull(catalog.installedFrom("pk-atoms"))

            PluginPack.put(context, "pk-atoms", own() + ("lesson.html" to "<p>Mine</p>")) {}
            val result = Backup(context).import(Uri.fromFile(file))
            assertFalse("other files", repo.byName("pk-atoms")!!.enabled)
            assertTrue("${result.disabled}", result.disabled >= 1)
            assertNull(catalog.installedFrom("pk-atoms"))
            assertEquals(LESSON, own()["lesson.html"])
        } finally {
            file.delete()
        }
    }

    private fun mine() = repo.withWeb(repo.byName("pk-atoms")!!)

    /** The files that Compare shows as changed, and the lines only the shared version has. */
    private fun compared(e: ScriptCatalog.Entry): Map<String, List<String>> = runBlocking { catalog.compare(mine(), e) }!!
        .associate { it.file to it.hunks.flatMap { hunk -> hunk.lines }.filter { line -> line.kind == LineDiff.Kind.REMOVED }.map { line -> line.text } }
    private fun edit(text: String, base: String) = ScriptEdits(context).saveFiles(
        mine().id, FilesToSave(null, mapOf("lesson.html" to SaveRequest(text, base))),
    ).result

    /** A web file changed in the editor is your edit, and no update writes over it by itself. Without one, updates come as ever. */
    @Test
    fun anEditedWebFileIsKeptFromUpdates() {
        val shaders = arrayOf("pk-shells" to "one", "pk-lattice" to "two")
        val first = listed(code, *shaders)
        install(first)
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(first, repo.all()))
        assertFalse(catalog.copy(mine(), first)!!.edited)

        assertEquals(CodeSave.Done(), edit("<p>Mine</p>", LESSON))
        assertEquals(ScriptCatalog.State.MODIFIED, catalog.state(first, repo.all()))
        served.clear()
        assertEquals("nothing is downloaded for it", mapOf("web/lesson.html" to listOf(LESSON)), compared(first))
        val second = listed("$code\nlog('v2')", *shaders)
        assertThrows(IllegalStateException::class.java) { install(second) }
        assertEquals("<p>Mine</p>", mine().web["lesson.html"])
        catalog.download(second).let { catalog.install(second, it, files = catalog.downloadFiles(second, it), replace = true) }
        assertEquals(LESSON, mine().web["lesson.html"])
        assertFalse(catalog.copy(mine(), second)!!.edited)
    }

    /** A copy installed by an older Kolahal: its record has no web files. It is unedited until the first change in the editor, and edited from then on. */
    @Test
    fun anOlderRecordLearnsOfTheWebFiles() {
        val first = listed(code, "pk-shells" to "one", "pk-lattice" to "two")
        install(first)
        val old = JSONObject(catalog.recorded("pk-atoms")!!).apply { remove("webSums") }.toString()
        catalog.record("pk-atoms", old)
        assertFalse(catalog.copy(mine(), first)!!.edited)
        assertEquals("compared with those here", emptyMap<String, List<String>>(), compared(first))
        assertEquals("reading it changes nothing", old, catalog.recorded("pk-atoms"))

        edit("<p>Mine</p>", LESSON)
        assertTrue(catalog.copy(mine(), first)!!.edited)
        assertEquals(mapOf("web/lesson.html" to listOf(LESSON)), compared(first))
        // As it came again: no edit any more.
        edit(LESSON, "<p>Mine</p>")
        assertFalse(catalog.copy(mine(), first)!!.edited)
    }

    /** A backup has the changed file, and the plugin still counts as edited on the phone it comes to. */
    @Test
    fun aBackupKeepsAnEditedWebFile() {
        val first = listed(code, "pk-shells" to "one", "pk-lattice" to "two")
        install(first)
        edit("<p>Mine</p>", LESSON)
        val file = File(context.cacheDir, "kolahal-backup-pack.zip")
        try {
            Backup(context).export(Uri.fromFile(file))
            repo.delete(mine().id)
            Backup(context).import(Uri.fromFile(file))
            assertEquals("<p>Mine</p>", mine().web["lesson.html"])
            assertTrue(catalog.copy(mine(), first)!!.edited)
        } finally {
            file.delete()
        }
    }

    private companion object {
        const val LESSON = "<p>Atoms</p>"
    }
}
