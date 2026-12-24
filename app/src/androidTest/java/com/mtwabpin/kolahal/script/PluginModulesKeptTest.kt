// LAST_UPDATED: [2026-12-24 Thu 14:15]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.net.Uri
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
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

/** A plugin's modules come and go with it: from Get plugins, a backup, the plugin folder and a file ([PluginModules]). */
@RunWith(AndroidJUnit4::class)
class PluginModulesKeptTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val catalog = ScriptCatalog(context)
    private val cache = File(context.filesDir, "script-catalog.json")
    private val prefs = Stores.SCRIPT_CATALOG.open(context)
    private val hadCache = cache.takeIf { it.exists() }?.readBytes()
    private val hadFetched = prefs.getLong("fetched", -1)
    private val folderPrefs = Stores.SCRIPT_FOLDER.open(context)
    private val hadExported = folderPrefs.getStringSet("exported", null)
    private val served = HashMap<String, String>()
    private val dir = File(context.cacheDir, "modules-kept-test")

    private val code = "-- @modules days\nlog(require('days'))"

    @Before
    fun setUp() {
        ScriptCatalog.reader = { url -> (served[url] ?: throw ScriptSources.Missing("HTTP 404")).toByteArray() }
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun tearDown() {
        ScriptCatalog.reader = null
        for (name in listOf("mk-weather", "mk-plain")) repo.byName(name)?.let {
            ScriptScheduler.cancel(context, it.id)
            repo.delete(it.id)
        }
        hadCache?.let { cache.writeBytes(it) } ?: cache.delete()
        prefs.edit(commit = true) { if (hadFetched >= 0) putLong("fetched", hadFetched) else remove("fetched") }
        folderPrefs.edit(commit = true) { putStringSet("exported", hadExported) }
        dir.deleteRecursively()
    }

    private fun mine() = repo.byName("mk-weather")!!

    /** The plugin mk-weather as you made it, with the module days. */
    private fun made(text: String = "return 'sunny'") = repo.create("mk-weather", ScriptLang.LUA, code, files = mapOf("modules/days.lua" to text))

    /** Something after the code is stored fails: the timers can't be read back, say. */
    @Test
    fun aFailureAfterTheCodeIsStoredKeepsItsModules() {
        install(listed(code, "days.lua" to "return 1"))
        val second = listed("$code\nlog(2)", "days.lua" to "return 2")
        // The kv table refuses what follows from an update: its status line and the like. The code is in another table.
        val db = com.mtwabpin.kolahal.data.Db.get(context).writableDatabase
        db.execSQL("CREATE TRIGGER mk_fail BEFORE DELETE ON kv BEGIN SELECT RAISE(ABORT, 'no'); END")
        try {
            db.execSQL("INSERT OR REPLACE INTO kv (scope, k, v) VALUES ('status', 'mk-weather', 'x')")
            runCatching { install(second) }
        } finally {
            db.execSQL("DROP TRIGGER mk_fail")
        }
        assertEquals(second.sha256, sha256Hex(mine().code.toByteArray()))
        assertEquals("the new code has the new module", mapOf("days" to "return 2"), mine().modules)
    }

    /** kolahal-scripts' list has mk-weather with [modules], by their files' names, and answers with its files. Its entry there. */
    private fun listed(code: String, vararg modules: Pair<String, String>): ScriptCatalog.Entry {
        val base = ScriptSources.DEFAULT.folderBase(null)
        fun file(path: String, text: String) = JSONObject().put("path", path).put("size", text.toByteArray().size)
            .put("sha256", sha256Hex(text.toByteArray())).also { served[base + path] = text }
        val item = file("scripts/mk-weather/mk-weather.lua", code).put("name", "mk-weather").put("lang", "lua").put("version", "1.0")
            .put("modules", JSONArray(modules.map { (n, text) -> file("scripts/mk-weather/modules/$n", text).put("name", n) }))
        catalog.keep(ScriptSources.DEFAULT, JSONObject().put("format", 1).put("scripts", JSONArray(listOf(item))).toString())
        return catalog.cached(ScriptSources.DEFAULT)!!.single()
    }

    private fun install(e: ScriptCatalog.Entry, replace: Boolean = false) =
        catalog.install(e, catalog.download(e), files = catalog.downloadFiles(e), replace = replace)

    @Test
    fun installUpdateAndYourEdits() {
        val first = listed(code, "days.lua" to "return 1")
        install(first)
        assertEquals(mapOf("days" to "return 1"), mine().modules)
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(first, repo.all()))

        // Only a module changed: an update all the same.
        val second = listed(code, "days.lua" to "return 2")
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, catalog.state(second, repo.all()))
        install(second)
        assertEquals(mapOf("days" to "return 2"), mine().modules)
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(second, repo.all()))

        // A module you changed is your edit, and an update doesn't write over it by itself.
        PluginPack.put(context, "mk-weather", mapOf("modules/days.lua" to "return 'mine'")) {}
        assertEquals(ScriptCatalog.State.MODIFIED, catalog.state(second, repo.all()))
        assertTrue(catalog.copy(mine(), second)!!.edited)
        val third = listed(code, "days.lua" to "return 3")
        assertThrows(IllegalStateException::class.java) { install(third) }
        assertEquals(mapOf("days" to "return 'mine'"), mine().modules)
        // Reset and Update from Compare.
        install(third, replace = true)
        assertEquals(mapOf("days" to "return 3"), mine().modules)
        assertFalse(catalog.copy(mine(), third)!!.edited)
    }

    /** Kolahal ends inside an update that changes a module alone: the old one runs until the start, and after it. */
    @Test
    fun anUpdateCutShortRunsTheOldModule() {
        val s = made()
        val root = PluginPack.dir(context, "mk-weather").parentFile!!
        val at = File(dir, "at")
        var inBetween: Map<String, String>? = null
        runCatching {
            PluginPack.replace(context, "mk-weather", mapOf("modules/days.lua" to "return 'new'")) {
                inBetween = mine().modules
                for (name in listOf("mk-weather", "mk-weather.old")) File(root, name).copyRecursively(File(at, name))
                error("ended")
            }
        }
        assertEquals("the code isn't stored yet", mapOf("days" to "return 'sunny'"), inBetween)
        PluginPack.dir(context, "mk-weather").deleteRecursively()
        at.copyRecursively(root)
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        repo.settleModules()
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertFalse(File(root, "mk-weather.old").exists())
        assertEquals(s.code, mine().code)
    }

    /** A module that isn't the list's stops the whole update: the main file stays too. */
    @Test
    fun anUpdateIsWholeOrNothing() {
        install(listed(code, "days.lua" to "return 1"))
        val next = "-- @modules days, icons\nlog(2)"
        val second = listed(next, "days.lua" to "return 2", "icons.lua" to "return 3")
        served.keys.filter { it.endsWith("icons.lua") }.forEach { served[it] = "return 4" }
        assertThrows(IOException::class.java) { install(second) }
        // Nor does one that is left out, or one that the list doesn't have.
        for (files in listOf(mapOf("modules/days.lua" to "return 2"), mapOf("modules/days.lua" to "return 2", "modules/icons.lua" to "return 3", "modules/more.lua" to "x")))
            assertThrows(IllegalStateException::class.java) { catalog.install(second, catalog.download(second), files = files) }
        assertEquals(code, mine().code)
        assertEquals(mapOf("days" to "return 1"), mine().modules)
    }

    /** A list can't name a file outside the plugin's folder: the plugin isn't listed then. */
    @Test
    fun aListsNameIsNoPath() {
        for (bad in listOf("../../databases/x.lua", "/x.lua", "a/b.lua", "days.js", "days.lua.lua", "..lua", "Days.lua")) {
            val base = JSONObject().put("name", "mk-weather").put("lang", "lua").put("path", "scripts/mk-weather/mk-weather.lua")
                .put("size", 1).put("sha256", "0".repeat(64)).put("version", "1.0")
            base.put("modules", JSONArray(listOf(JSONObject().put("name", bad).put("path", "scripts/mk-weather/modules/$bad").put("size", 1).put("sha256", "0".repeat(64)))))
            catalog.keep(ScriptSources.DEFAULT, JSONObject().put("format", 1).put("scripts", JSONArray(listOf(base))).toString())
            assertEquals(bad, emptyList<String>(), catalog.cached(ScriptSources.DEFAULT).orEmpty().map { it.name })
        }
    }

    @Test
    fun aBackupHasThem() {
        val s = made()
        val file = File(dir, "backup.zip")
        Backup(context).export(Uri.fromFile(file))
        repo.delete(s.id)
        val result = Backup(context).import(Uri.fromFile(file))
        assertEquals(emptyList<String>(), result.skipped.filter { "mk-weather" in it })
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertFalse("to be reviewed", mine().enabled)

        // The same again changes nothing; another module is other code, so it is off until you look at it.
        repo.setEnabled(mine().id, true)
        Backup(context).export(Uri.fromFile(file))
        Backup(context).import(Uri.fromFile(file))
        assertTrue(mine().enabled)
        PluginPack.put(context, "mk-weather", mapOf("modules/days.lua" to "return 'rain'")) {}
        Backup(context).import(Uri.fromFile(file))
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertFalse(mine().enabled)
    }

    /** The backup of [made] and mk-plain as text, with each plugin's entry changed by [change]. */
    private fun backup(change: (MutableMap<Any?, Any?>) -> Unit): Uri {
        val root = (Json.parse(Backup(context).text()) as Map<*, *>).toMutableMap()
        root["scripts"] = (root["scripts"] as List<*>).map { (it as Map<*, *>).toMutableMap().also(change) }
        return Uri.fromFile(File(dir, "backup.json").apply { writeText(Json.stringify(root)) })
    }

    /** A backup from before there were modules: a plugin without them comes back as ever, and those here stay with the same code. */
    @Test
    fun anOlderBackupStillWorks() {
        made()
        val plain = repo.create("mk-plain", ScriptLang.LUA, "log(1)")
        val older = backup { it.remove("modules") }
        repo.delete(plain.id)
        val result = Backup(context).import(older)
        assertEquals(emptyList<String>(), result.skipped.filter { "mk-" in it })
        assertEquals("log(1)", repo.byName("mk-plain")!!.code)
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
    }

    /** A backup that lacks one of its modules: here it stays, and where there is none it is named, also with nothing said of modules. */
    @Test
    fun aModuleTheBackupLacksIsKeptOrNamed() {
        val two = "-- @modules days, icons\nlog(1)"
        val s = repo.create("mk-weather", ScriptLang.LUA, two, files = mapOf("modules/days.lua" to "return 1", "modules/icons.lua" to "return 2"))
        val lacks = backup { if (it["name"] == "mk-weather") it["modules"] = mapOf("days.lua" to "return 1") }
        assertEquals(emptyList<String>(), Backup(context).import(lacks).skipped.filter { "mk-weather" in it })
        assertEquals(mapOf("days" to "return 1", "icons" to "return 2"), mine().modules)
        repo.delete(s.id)
        assertEquals(listOf("modules of plugin mk-weather (icons.lua)"), Backup(context).import(lacks).skipped.filter { "mk-weather" in it })
        // The same again: nothing changes, and it is still said.
        assertEquals(listOf("modules of plugin mk-weather (icons.lua)"), Backup(context).import(lacks).skipped.filter { "mk-weather" in it })
        val silent = backup { if (it["name"] == "mk-weather") it.remove("modules") }
        repo.delete(mine().id)
        assertEquals(listOf("modules of plugin mk-weather (days.lua, icons.lua)"), Backup(context).import(silent).skipped.filter { "mk-weather" in it })
    }

    /** A name in a backup never becomes a path. */
    @Test
    fun aBackupsNameIsNoPath() {
        val s = made()
        val bad = backup { if (it["name"] == "mk-weather") it["modules"] = mapOf("../../mk-out.lua" to "return 1") }
        repo.delete(s.id)
        val result = Backup(context).import(bad)
        assertEquals(listOf("modules of plugin mk-weather (days.lua)"), result.skipped.filter { "mk-weather" in it })
        assertEquals(emptyMap<String, String>(), mine().modules)
        assertFalse(File(context.filesDir, "mk-out.lua").exists())
        assertFalse(File(context.filesDir, "plugin-shaders/mk-out.lua").exists())
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun theFolderHasThem() {
        val s = made()
        val picked = TestFolder(context, dir)
        val folder = ScriptFolder(picked.context)
        val tree = DocumentFile.fromTreeUri(picked.context, picked.tree)!!
        folder.export(tree)
        val file = File(dir, "modules/mk-weather/days.lua")
        assertEquals("return 'sunny'", file.readText())

        repo.delete(s.id)
        folder.import(tree)
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertNull("no plugin of its own", repo.byName("days"))

        // Edited on a computer: changed code, to be reviewed.
        repo.setEnabled(mine().id, true)
        file.writeText("return 'rain'")
        folder.import(tree)
        assertEquals(mapOf("days" to "return 'rain'"), mine().modules)
        assertFalse(mine().enabled)

        // One that went here goes there too, by the next export.
        repo.saveCode(mine().id, "log(1)", byUser = true)
        folder.export(tree)
        assertFalse(file.exists())
    }

    /** A plugin whose module is missing here: the folder's copy, under the plugin's old name, isn't deleted by an export. */
    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun theFolderKeepsAModuleThatIsMissingHere() {
        val s = made()
        val picked = TestFolder(context, dir)
        val tree = DocumentFile.fromTreeUri(picked.context, picked.tree)!!
        ScriptFolder(picked.context).export(tree)
        repo.rename(s.id, "mk-plain")
        assertEquals(mapOf("days" to "return 'sunny'"), repo.byName("mk-plain")!!.modules)
        PluginPack.put(context, "mk-plain", emptyMap()) {}
        ScriptFolder(picked.context).export(tree)
        val copy = File(dir, "modules/mk-weather/days.lua")
        assertEquals("return 'sunny'", copy.readText())
        // Once it is here again, the next export tidies up.
        PluginPack.put(context, "mk-plain", mapOf("modules/days.lua" to "return 'sunny'")) {}
        ScriptFolder(picked.context).export(tree)
        assertFalse(copy.exists())
        assertTrue(File(dir, "modules/mk-plain/days.lua").exists())
    }

    @Test
    fun asOneFileItIsAZip() {
        val s = made()
        assertEquals("mk-weather.zip", PluginFile.nameFor(mine()))
        val zip = File(dir, "mk-weather.zip")
        val files = ScriptFiles(context)
        files.export(mine(), Uri.fromFile(zip))
        repo.delete(s.id)
        val result = files.import(listOf(Uri.fromFile(zip)))
        assertEquals(listOf("mk-weather.lua"), result.created)
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertFalse(mine().enabled)

        // One without modules is its code, as before.
        val plain = repo.create("mk-plain", ScriptLang.LUA, "log(1)")
        assertEquals("mk-plain.lua", PluginFile.nameFor(plain))
        val lua = File(dir, "mk-plain.lua")
        files.export(plain, Uri.fromFile(lua))
        assertEquals("log(1)", lua.readText())
    }

    /** The main file picked alone says what is missing; picked with its module, the two are one plugin. */
    @Test
    fun aMainFileAloneSaysWhatIsMissing() {
        val main = File(dir, "mk-weather.lua").apply { writeText(code) }
        val days = File(dir, "days.lua").apply { writeText("return 'sunny'") }
        val files = ScriptFiles(context)
        assertEquals(listOf("mk-weather.lua (its file days.lua is missing)"), files.import(listOf(Uri.fromFile(main))).skipped)
        assertNull(repo.byName("mk-weather"))
        assertEquals(listOf("mk-weather.lua"), files.import(listOf(days, main).map(Uri::fromFile)).created)
        assertEquals(mapOf("days" to "return 'sunny'"), mine().modules)
        assertNull(repo.byName("days"))
        assertNotNull(repo.byName("mk-weather"))
    }
}
