// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A plugin's modules (`@modules`, [PluginModules]): first that a plugin without them is what it was, then what they are, how
 * they are kept with the main file, and what a name or a file from outside can't do. What the engines do with `require` is
 * ScriptModulesTest's, on a device.
 */
class PluginModulesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val plain = "-- @title Clock\n-- @uses internet\nlog(http.get(\"https://example.com\").status)\n"
    private val main = "-- @title Weather\n-- @modules forecast, icons\nlog(require(\"forecast\").today)\n"
    private val both = mapOf("modules/forecast.lua" to "return { today = 1 }", "modules/icons.lua" to "return {}")

    private fun script(code: String, modules: Map<String, String> = emptyMap(), name: String = "weather", lang: ScriptLang = ScriptLang.LUA) =
        Script(1, name, lang, code, 0, true, false, null, null, modules = modules)

    /** The version of the files that the database has, stored together with the code. */
    @Volatile
    private var stored: String? = null

    /** Puts [files] in place. [before] runs with the new ones in place and the code not yet stored, [after] once it is. */
    private fun put(files: Map<String, String>, before: () -> Unit = {}, after: () -> Unit = {}) =
        PluginPack.replace(folder.root, "weather", files, { stored }) { version ->
            before()
            if (version.isNotEmpty()) stored = version
            after()
        }

    private fun modules(code: String = main) = PluginPack.modules(folder.root, "weather", code, ScriptLang.LUA) { stored }

    // ---- a plugin without modules ----

    @Test
    fun aPluginWithoutThemReadsAsBefore() {
        val s = script(plain)
        assertEquals(emptyList<String>(), s.parsed.modules)
        assertSame("one read of its code, as before", ScriptMeta.parse(plain), s.parsed)
        assertEquals(plain, s.allCode)
        assertEquals(emptyMap<String, String?>(), s.required)
        assertEquals(ScriptAccess.items(plain), ScriptAccess.items(plain, modules = s.modules))
        assertEquals(ScriptCheck.check(plain, ScriptLang.LUA), ScriptCheck.check(plain, ScriptLang.LUA, emptyMap()))
        // The word in a comment, or a header of another name, is no line.
        for (code in listOf("log(1) -- @modules a", "-- modules a, b", "-- @module a", "-- the @modules line")) assertEquals(code, emptyList<String>(), ScriptMeta.modules(code))
    }

    @Test
    fun aPluginWithoutThemIsKeptAsBefore() {
        assertEquals(emptyMap<String, String>(), PluginPack.modules(folder.root, "clock", plain, ScriptLang.LUA))
        var changed = false
        PluginPack.put(folder.root, "clock", emptyMap()) { changed = true }
        assertTrue(changed)
        assertEquals("no folder is made for it", emptyList<String>(), folder.root.list()?.toList())
        PluginPack.put(folder.root, "clock", mapOf("rings" to "a", "page.html" to "b")) {}
        assertEquals(setOf("rings.agsl", "page.html", ".web"), folder.root.resolve("clock").list()?.toSet())
        assertEquals(mapOf("page.html" to "b", "rings" to "a"), PluginPack.all(folder.root, "clock"))
    }

    /** What is recorded at an install has the fields it had, so an older record and a new one read alike. */
    @Test
    fun aPluginWithoutThemIsRecordedAsBefore() {
        val origin = ScriptCatalog.Origin("a".repeat(64), plain, ScriptCatalog.SOURCE)
        assertFalse(origin.text(), "modules" in origin.text())
        assertFalse(origin.edited(script(plain)))
        assertTrue(origin.edited(script("$plain-- mine")))
    }

    @Test
    fun aPluginWithoutThemIsOneFileAsBefore() {
        val s = script(plain, name = "clock")
        assertFalse(PluginFile.isZip(s))
        assertEquals("clock.lua", PluginFile.nameFor(s))
        assertEquals("clock.js", PluginFile.nameFor(s.copy(lang = ScriptLang.JS, code = "log(1)")))
    }

    @Test
    fun anErrorWithoutThemReadsAsBefore() {
        val o = runOutcome("hn", RuntimeException("hn:12: bad value"), null, repl = false, redact = { it }, errorLine = { 12 })
        assertEquals("hn: bad value\nTap to edit line 12", o.line)
        assertEquals("error: bad value (line 12)", o.status)
        assertEquals("12", o.extra[LogContext.LINE])
        assertFalse(LogContext.MODULE in o.extra)
    }

    // ---- the header line ----

    @Test
    fun theHeaderNamesThem() {
        assertEquals(listOf("forecast", "icons", "a-2"), ScriptMeta.modules("-- @modules forecast, icons\n-- @modules a-2 icons\n"))
        for (bad in listOf("../up", "a/b", "/etc/passwd", "a.lua", ".main", ".", "..", "-a", "a_b", "a\\b", "https://example.com/a", "a".repeat(41), "é")) {
            assertEquals(bad, emptyList<String>(), ScriptMeta.modules("-- @modules $bad"))
            assertFalse(bad, PluginPack.isModuleName(bad))
            assertFalse(bad, PluginPack.isModule("modules/$bad.lua"))
        }
        for (bad in listOf("modules/../a.lua", "modules/a.lua/b.lua", "modules/a.txt", "modules/a", "a.lua", "modules/a.LUA", "modules/a.lua\n", "/modules/a.lua")) assertFalse(bad, PluginPack.isModule(bad))
        assertEquals("nine names: the first eight", ('a'..'h').map { "$it" }, ScriptMeta.modules("-- @modules " + ('a'..'i').joinToString()))
    }

    /** The editor's Add, Rename and Delete write the line and leave everything else. */
    @Test
    fun theLineIsWrittenAnew() {
        val lua = ScriptLang.LUA
        assertEquals("-- @title T\n-- @modules a, b\nlog(1)\n", ScriptMeta.withModules("-- @title T\nlog(1)\n", lua, listOf("a", "b")))
        assertEquals("-- @modules a\nlog(1)", ScriptMeta.withModules("log(1)", lua, listOf("a")))
        assertEquals("// @modules a\n", ScriptMeta.withModules("", ScriptLang.JS, listOf("a")))
        assertEquals("-- @modules b\n-- @title T\nlog(1)", ScriptMeta.withModules("-- @modules a\n-- @title T\n-- @modules c\nlog(1)", lua, listOf("b")))
        assertEquals("-- @title T\nlog(1)", ScriptMeta.withModules("-- @title T\n-- @modules a\nlog(1)", lua, emptyList()))
        assertEquals("log(1)", ScriptMeta.withModules("log(1)", lua, emptyList()))
        assertEquals("-- @title T\r\n-- @modules a\r\nlog(1)\r\n", ScriptMeta.withModules("-- @title T\r\nlog(1)\r\n", lua, listOf("a")))
        val names = listOf("a", "b-2")
        assertEquals(names, ScriptMeta.modules(ScriptMeta.withModules(main, lua, names)))
    }

    /** The line counts above the code only: the same words in a long string are its text, and stay. */
    @Test
    fun aLineInAStringIsText() {
        val lua = ScriptLang.LUA
        val help = "local help = [[\n-- @modules b\n]]\nlog(help)"
        assertEquals(emptyList<String>(), ScriptMeta.modules(help))
        assertEquals(listOf("a"), ScriptMeta.modules("-- @title T\n\n// x\n-- @modules a\n$help"))
        assertEquals("-- @modules c\n$help", ScriptMeta.withModules("-- @modules a\n$help", lua, listOf("c")))
        assertEquals(help, ScriptMeta.withModules("-- @modules a\n$help", lua, emptyList()))
        assertEquals("-- @modules a\n$help", ScriptMeta.withModules(help, lua, listOf("a")))
    }

    /** A deleted file's name goes back to its place among those that are there now. */
    @Test
    fun aNameGoesBackToItsPlace() {
        val had = listOf("a", "b", "c")
        assertEquals(had, PluginModules.putBack(listOf("a", "c"), "b", had))
        assertEquals(had, PluginModules.putBack(listOf("b", "c"), "a", had))
        assertEquals(listOf("a", "c", "new"), PluginModules.putBack(listOf("a", "new"), "c", had))
        assertEquals("none it was with", listOf("x", "a"), PluginModules.putBack(listOf("x"), "a", had))
        assertEquals(listOf("b"), PluginModules.putBack(emptyList(), "b", had))
        assertEquals("already there", listOf("a", "b"), PluginModules.putBack(listOf("a", "b"), "b", had))
    }

    /** What the line has beside the names that count isn't the editor's to remove: a ninth name, a word that is no name. */
    @Test
    fun otherWordsOnTheLineStay() {
        val nine = "a, b, c, d, e, f, g, h, i"
        val code = "-- @modules $nine, x.lua\nlog(1)"
        val names = ScriptMeta.modules(code)
        assertEquals(8, names.size)
        assertEquals("-- @modules b, c, d, e, f, g, h, i, x.lua\nlog(1)", ScriptMeta.withModules(code, ScriptLang.LUA, names - "a"))
    }

    /** What a plugin may do comes from its main file. What its modules do is read, for the switches it shows. */
    @Test
    fun aModulesHeaderCountsForNothing() {
        val s = script(main, mapOf("forecast" to "-- @uses internet, notes\n-- @command\n-- @every 1h\n-- @modules icons\nstatus(\"3 left\")\nnotify(\"Rain\")"))
        assertEquals(emptyList<String>(), s.parsed.uses.toList())
        assertFalse(ScriptAccess.INTERNET in s.grants.declared)
        assertNull(s.parsed.widget)
        assertTrue(s.parsed.setsStatus)
        assertTrue(s.parsed.postsNotifications)
        assertEquals(listOf(ScriptAccess.HEADER), ScriptAccess.switchable(s))
        assertFalse("its main file alone does neither", ScriptMeta.parse(main).setsStatus)
    }

    // ---- how they are kept ----

    @Test
    fun theyAreKeptWithTheMainFile() {
        put(both + mapOf("rings" to "a", "page.html" to "b"))
        assertEquals(mapOf("forecast" to "return { today = 1 }", "icons" to "return {}"), modules())
        assertEquals(both + mapOf("rings" to "a", "page.html" to "b"), PluginPack.all(folder.root, "weather"))
        // Only those the line names, and only in the plugin's language.
        assertEquals(setOf("icons"), modules("-- @modules icons").keys)
        assertEquals(emptyMap<String, String>(), modules("log(1)"))
        assertEquals(emptyMap<String, String>(), PluginPack.modules(folder.root, "weather", main.replace("--", "//"), ScriptLang.JS))
        assertEquals("one that isn't there", setOf("forecast"), modules("-- @modules forecast, gone").keys)
    }

    /** No name in the code, and no plugin's name, reads a file outside the plugin's modules. */
    @Test
    fun aNameReadsNothingElse() {
        folder.root.resolve("secret.lua").writeText("outside")
        PluginPack.put(folder.root, "other", mapOf("modules/key.lua" to "another plugin's")) {}
        put(both)
        folder.root.resolve("weather/page.lua").writeText("beside them")
        for (name in listOf("../secret", "../../secret", "../../other/modules/key", "../page", ".main", "key", "secret")) {
            assertEquals(name, emptyMap<String, String>(), modules("-- @modules $name"))
        }
        for (plugin in listOf("../weather", ".", "", "weather/modules/..", "/")) {
            assertEquals(plugin, emptyMap<String, String>(), PluginPack.modules(folder.root, plugin, main, ScriptLang.LUA))
        }
        for (bad in listOf("modules/../x.lua", "modules/.main", "modules/a.lua/../../b.lua", "modules/a.sh")) {
            assertThrows(bad, IllegalArgumentException::class.java) { put(mapOf(bad to "x")) }
        }
        assertEquals("nothing was written", both, PluginPack.all(folder.root, "weather"))
    }

    /** While an update is at work a run gets the modules of the code that is stored, the old ones or the new ones. The main file may be the same. */
    @Test
    fun aRunNeverGetsTheModulesOfAnotherVersion() {
        put(both)
        val changed = mapOf("modules/forecast.lua" to "return { today = 2 }", "modules/icons.lua" to "return {}")
        put(
            changed,
            before = { assertEquals("nobody agreed to the new one yet", "return { today = 1 }", modules()["forecast"]) },
            after = { assertEquals("return { today = 2 }", modules()["forecast"]) },
        )
        assertEquals("return { today = 2 }", modules()["forecast"])
        // To a version without files: a run of the old code still has its own.
        put(emptyMap(), before = { assertEquals("return { today = 2 }", modules()["forecast"]) })
        assertEquals(emptyList<String>(), folder.root.list()?.toList())
    }

    /** One update after the other while a run reads: what it gets is always one version, and whole. */
    @Test
    fun aReadIsOfOneVersion() {
        val names = (1..8).map { "m$it" }
        val code = "-- @modules ${names.joinToString()}"
        fun version(n: Int) = names.associate { "modules/$it.lua" to "return $n -- $it" }
        put(version(0))
        var writing = true
        val writer = kotlin.concurrent.thread {
            for (n in 1..150) put(version(n))
            writing = false
        }
        var reads = 0
        while (writing || reads == 0) {
            val read = modules(code)
            assertEquals("whole", names.toSet(), read.keys)
            assertEquals("of one version: $read", 1, read.values.map { it.substringBefore(" --") }.toSet().size)
            reads++
        }
        writer.join()
    }

    /** A file that isn't what was put there, half written when the phone lost its power, isn't run. */
    @Test
    fun aDamagedFileCountsAsMissing() {
        put(both)
        folder.root.resolve("weather/modules/forecast.lua").writeText("return { tod")
        assertEquals(setOf("icons"), modules().keys)
    }

    @Test
    fun anUpdateThatFailsLeavesBothAsTheyWere() {
        put(both)
        assertThrows(IllegalStateException::class.java) {
            put(mapOf("modules/forecast.lua" to "new"), before = { throw IllegalStateException("the code can't be stored") })
        }
        assertEquals(both, PluginPack.all(folder.root, "weather"))
        // Once the code is stored, an error doesn't take its modules away.
        assertThrows(IllegalStateException::class.java) {
            put(mapOf("modules/forecast.lua" to "new"), after = { throw IllegalStateException("something else") })
        }
        assertEquals(mapOf("modules/forecast.lua" to "new"), PluginPack.all(folder.root, "weather"))
        assertEquals(listOf("weather"), folder.root.list()?.toList())
    }

    private class Killed : Error()

    /**
     * Kolahal was stopped inside an update that changes a module and not the main file. At the next start the modules are
     * those of the code that is stored: the old ones, until the new ones are stored with it.
     */
    @Test
    fun anUpdateCutShortIsSettled() {
        val changed = mapOf("modules/forecast.lua" to "new", "modules/icons.lua" to "new")
        for (isStored in listOf(false, true)) {
            put(both)
            // The folders as they are at that moment, kept aside from what the end of the call does to them.
            val at = folder.root.resolveSibling("${folder.root.name}-$isStored")
            var then: String? = null
            fun stop() {
                then = stored
                assertTrue(folder.root.copyRecursively(at, overwrite = true))
                throw Killed()
            }
            assertThrows(Killed::class.java) { put(changed, before = { if (!isStored) stop() }, after = { stop() }) }
            assertEquals(setOf("weather", "weather.old"), at.list()?.toSet())
            val want = if (isStored) changed else both
            fun read() = PluginPack.modules(at, "weather", main, ScriptLang.LUA) { then }
            assertEquals("a run before the next start", want.getValue("modules/forecast.lua"), read()["forecast"])
            PluginPack.settle(at, "weather") { then }
            assertEquals(listOf("weather"), at.list()?.toList())
            assertEquals(want, PluginPack.all(at, "weather"))
            assertEquals(want.getValue("modules/forecast.lua"), read()["forecast"])
            at.deleteRecursively()
        }
    }

    /**
     * Kolahal was stopped after a rename was stored and before the folder had its new name: the plugin has its modules all the
     * same, and the next start finishes it. One that wasn't stored leaves them where they are.
     */
    @Test
    fun aRenameCutShortLosesNothing() {
        fun read(root: java.io.File, name: String) = PluginPack.modules(root, name, main, ScriptLang.LUA) { stored }
        for (isStored in listOf(true, false)) {
            put(both)
            val at = folder.root.resolveSibling("${folder.root.name}-renamed")
            assertThrows(Killed::class.java) {
                PluginPack.rename(folder.root, "weather", "sky", { stored }) {
                    assertTrue(folder.root.copyRecursively(at, overwrite = true))
                    throw Killed()
                }
            }
            assertEquals("not stored: as it was", both, PluginPack.all(folder.root, "weather"))
            assertEquals(listOf("weather"), folder.root.list()?.toList())
            val name = if (isStored) "sky" else "weather"
            assertEquals(setOf("forecast", "icons"), read(at, name).keys)
            assertEquals(both, PluginPack.all(at, name))
            PluginPack.settle(at, setOf(name)) { stored }
            assertEquals(listOf(name), at.list()?.toList())
            assertEquals(setOf("forecast", "icons"), read(at, name).keys)
            at.deleteRecursively()
        }
    }

    /** A name that is free again: a new plugin by it has no files of the one that had it, whose files stay its own. */
    @Test
    fun aNameTakenAgainBringsNoFiles() {
        put(both)
        PluginPack.rename(folder.root, "weather", "sky", { stored }) {}
        assertEquals(both, PluginPack.all(folder.root, "sky"))
        // As if the folder couldn't be renamed then.
        assertTrue(folder.root.resolve("sky").renameTo(folder.root.resolve("weather")))
        folder.root.resolve("sky.from").writeText("weather")
        assertEquals(both, PluginPack.all(folder.root, "sky"))
        PluginPack.free(folder.root, "weather")
        assertEquals(emptyMap<String, String>(), PluginPack.all(folder.root, "weather"))
        assertEquals(both, PluginPack.all(folder.root, "sky"))
        // Named back and forth, and a note that isn't a plugin's name.
        PluginPack.rename(folder.root, "sky", "weather", { stored }) {}
        assertEquals(listOf("weather"), folder.root.list()?.toList())
        folder.root.resolve("other.from").writeText("../weather")
        assertEquals(emptyMap<String, String>(), PluginPack.all(folder.root, "other"))
    }

    @Test
    fun whatFitsAPlugin() {
        fun sizes(n: Int, size: Long) = (1..n).associate { "modules/m$it.lua" to size }
        assertTrue(PluginPack.fits(sizes(8, 32 * 1024)))
        assertFalse(PluginPack.fits(sizes(9, 1)))
        assertTrue(PluginPack.fits(sizes(4, 64 * 1024)))
        assertFalse(PluginPack.fits(sizes(5, 64 * 1024)))
        assertFalse(PluginPack.fits(sizes(1, 64 * 1024 + 1)))
        assertTrue("one just added is empty", PluginPack.fits(sizes(1, 0)))
        // Its shaders and web files have limits of their own.
        assertTrue(PluginPack.fits(sizes(4, 64 * 1024) + (1..4).associate { "w$it.html" to 64 * 1024L }))
    }

    @Test
    fun aBackupsModulesAreCheckedToo() {
        assertEquals(mapOf("modules/a.lua" to "x"), PluginPack.readModules(mapOf("a.lua" to "x")))
        for (bad in listOf("../a.lua", "a", "a.sh", "/a.lua", "modules/a.lua", ".main", "")) assertNull(bad, PluginPack.readModules(mapOf(bad to "x")))
        assertNull(PluginPack.readModules(mapOf("a.lua" to 7)))
        assertNull(PluginPack.readModules((1..9).associate { "m$it.lua" to "" }))
        // A shader in the list of the shaders can't be called a module.
        assertNull(PluginPack.read(listOf(mapOf("modules/a.lua" to "x"))))
    }

    // ---- a list, its updates and an import ----

    private val sha = "a".repeat(64)
    private fun listed(name: String, path: String = "scripts/weather/modules/$name", size: Int = 9) =
        ScriptCatalog.packFiles("weather", "modules", listOf(mapOf("name" to name, "path" to path, "size" to size, "sha256" to sha)))

    @Test
    fun aListNamesThem() {
        assertEquals(listOf(ScriptCatalog.PackFile("modules/forecast.lua", "scripts/weather/modules/forecast.lua", 9, sha)), listed("forecast.lua"))
        for (bad in listOf("../forecast.lua", "modules/forecast.lua", "forecast", "forecast.sh", "Forecast.lua", ".main", "a/b.lua")) assertNull(bad, listed(bad))
        assertNull(listed("forecast.lua", path = "scripts/other/modules/forecast.lua"))
        assertNull(listed("forecast.lua", path = "scripts/weather/modules/../../other/other.lua"))
        assertNull(listed("forecast.lua", size = 64 * 1024 + 1))
    }

    /** An edited module is an edited plugin: it isn't updated by itself, and it can be compared. */
    @Test
    fun anEditedModuleIsAnEdit() {
        val modules = mapOf("forecast" to "return 1", "icons" to "return {}")
        val origin = ScriptCatalog.Origin(sha, main, ScriptCatalog.SOURCE, modules)
        assertFalse(origin.edited(script(main, modules)))
        assertTrue(origin.edited(script(main, modules + ("forecast" to "return 2"))))
        assertTrue(origin.edited(script(main, modules - "icons")))
        assertTrue("\"modules\"" in origin.text())
        val yours = script(main, modules + ("forecast" to "return 2"))
        val diff = PluginModules.compare(yours, main, modules)
        assertEquals(listOf("modules/forecast.lua"), diff.map { it.file })
        assertEquals(emptyList<String>(), PluginModules.compare(script(main, modules), main, modules).map { it.file })
        assertEquals(listOf("weather.lua", "modules/icons.lua"), PluginModules.compare(script("$main-- x", modules - "icons"), main, modules).map { it.file })
    }

    /** A web file you changed counts as a module does, and Compare shows it. An install, and a record without web files, make no edit. */
    @Test
    fun anEditedWebFileIsAnEdit() {
        val code = "$main-- @web lesson.html, quiz.js"
        val modules = mapOf("forecast" to "return 1", "icons" to "return {}")
        val web = mapOf("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1")
        fun with(web: Map<String, String>) = script(code, modules).copy(webSums = PluginPack.sumsOf(web), web = web)
        val here = with(web)
        val yours = with(web + ("lesson.html" to "<p>2</p>"))
        val origin = ScriptCatalog.Origin(sha, code, ScriptCatalog.SOURCE, modules, PluginPack.sumsOf(web))
        assertFalse(origin.edited(here))
        assertTrue(origin.edited(yours))
        assertTrue("one is gone", origin.edited(with(web - "quiz.js")))
        assertEquals(origin, ScriptCatalog.originIn(origin.text()))
        assertFalse("the texts aren't recorded", "<p>1</p>" in origin.text())
        val kept = origin.copy(web = mapOf("lesson.html" to "<p>1</p>"))
        assertEquals("but for one that you changed", kept, ScriptCatalog.originIn(kept.text()))
        assertTrue(here.allCode != yours.allCode)

        // As Kolahal 1.27.0 recorded it, with the text of each.
        val texts = ScriptCatalog.originIn(origin.copy(webSums = emptyMap(), web = web).text())!!
        assertEquals(origin.webSums to web, texts.webSums to texts.web)
        assertFalse(texts.edited(here))
        assertTrue(texts.edited(yours))

        // As Kolahal recorded it before the editor opened web files.
        val old = ScriptCatalog.originIn(origin.copy(webSums = emptyMap()).text())!!
        assertFalse(old.text(), "\"web" in old.text())
        assertFalse(old.edited(here))
        assertTrue("the code counts as ever", old.edited(here.copy(code = "$code-- mine")))

        assertEquals(listOf("web/lesson.html"), PluginModules.compare(yours, code, modules + web).map { it.file })
        assertEquals(emptyList<String>(), PluginModules.compare(here, code, modules + web).map { it.file })
    }

    /** A web file's name always has a dot and a module's never has, so the editor keeps both by name. */
    @Test
    fun aWebFileIsNeverTakenForAModule() {
        for (name in listOf("lesson.html", "a.css", "quiz.js", "9.svg")) {
            assertTrue(name, PluginPack.isWeb(name) && !PluginPack.isModuleName(name))
            assertEquals(name, PluginPack.editorFile(name, ScriptLang.JS))
        }
        for (name in listOf("quiz", "js", "html")) {
            assertTrue(name, PluginPack.isModuleName(name) && !PluginPack.isWeb(name))
            assertEquals("modules/$name.js", PluginPack.editorFile(name, ScriptLang.JS))
        }
    }

    /** The @web line is written as the @modules line is: other words on it stay. */
    @Test
    fun theWebLineIsWrittenAnew() {
        val lua = ScriptLang.LUA
        assertEquals("-- @web a.html, b.js\nlog(1)", ScriptMeta.withWeb("-- @web a.html\nlog(1)", lua, listOf("a.html", "b.js")))
        assertEquals("// @web a.html\nlog(1)", ScriptMeta.withWeb("log(1)", ScriptLang.JS, listOf("a.html")))
        assertEquals("-- @web b.js, x.png\nlog(1)", ScriptMeta.withWeb("-- @web a.html, x.png\nlog(1)", lua, listOf("b.js")))
    }

    /** More names than fit in a line of 300 characters, the most that kolahal-scripts takes, go on several. All of them are read. */
    @Test
    fun manyNamesTakeSeveralLines() {
        val names = (1..300).map { "lesson-$it.html" }
        val written = ScriptMeta.withWeb("-- @title T\n-- @web old.html\nlog(1)", ScriptLang.LUA, names)
        assertEquals(names, ScriptMeta.web(written))
        assertTrue(written.lines().all { it.length <= 300 })
        assertEquals(listOf("-- @title T", "log(1)"), written.lines().filterNot { "@web" in it })
        assertTrue(written.lines().count { "@web" in it } > 1)
        // Written again, the lines are the same, and with fewer names there are fewer.
        assertEquals(written, ScriptMeta.withWeb(written, ScriptLang.LUA, names))
        assertEquals("-- @title T\n-- @web a.html\nlog(1)", ScriptMeta.withWeb(ScriptMeta.withWeb(written, ScriptLang.LUA, names), ScriptLang.LUA, listOf("a.html")))
        val windows = ScriptMeta.withWeb("-- @web old.html\r\nlog(1)\r\n", ScriptLang.LUA, names)
        assertTrue(windows.split("\n").dropLast(1).all { it.endsWith("\r") })
        assertEquals(names, ScriptMeta.web(windows))
    }

    /** The same main file with other modules is other code: it arrives switched off, as replaced code does. */
    @Test
    fun otherModulesAreChangedCode() {
        val s = script(main, mapOf("forecast" to "return 1"))
        assertEquals(ImportPlan.Place(ImportPlan.Step.KEEP, off = false), ImportPlan.plan(s, s.lang, s.code, "9.0.0", changedEarlier = false))
        assertEquals(ImportPlan.Place(ImportPlan.Step.REPLACE, off = true), ImportPlan.plan(s, s.lang, s.code, "9.0.0", changedEarlier = false, otherModules = true))
        assertTrue(ImportPlan.changed(s, s.copy(modules = mapOf("forecast" to "return 2"))))
        assertEquals("its file forecast.lua is missing", ScriptImport.Why.MissingModules(listOf("forecast.lua")).text)
        assertEquals("its files a.js, b.js are missing", ScriptImport.Why.MissingModules(listOf("a.js", "b.js")).text)
    }

    /** A backup or a folder that lacks a module of the same plugin doesn't delete the one that is here. */
    @Test
    fun aCopyWithoutAModuleKeepsIt() {
        val here = mapOf("forecast" to "return 1", "icons" to "return 2")
        val s = script(main, here)
        assertEquals("from before there were any", here, ImportPlan.modules(s, main, null))
        assertEquals("one is missing there", mapOf("forecast" to "new", "icons" to "return 2"), ImportPlan.modules(s, main, mapOf("forecast" to "new")))
        // Another main file is another version: a module of this one may not fit it.
        assertEquals(mapOf("forecast" to "new"), ImportPlan.modules(s, "$main-- 2", mapOf("forecast" to "new")))
        assertEquals(listOf("icons"), PluginModules.missing(main, ImportPlan.modules(null, main, mapOf("forecast" to "new"))))
        assertEquals(emptyMap<String, String>(), ImportPlan.modules(s, plain, mapOf("forecast" to "new")))
    }

    /** A Kolahal before the line doesn't take a plugin that says what it needs. */
    @Test
    fun anOlderKolahalLeavesItOut() {
        val code = "-- @modules forecast\n-- @requires ${ScriptMeta.MODULES_SINCE}"
        assertEquals(ImportPlan.Skip(ScriptImport.Why.NeedsNewer("1.17.0")), ImportPlan.plan(null, ScriptLang.LUA, code, "1.16.0", changedEarlier = false))
    }

    // ---- several files picked together ----

    @Test
    fun pickedTogetherAModuleIsNoPlugin() {
        val p = PickedCode(mapOf("weather.lua" to main, "forecast.lua" to "-- the days\nreturn {}", "icons.js" to "x", "clock.lua" to plain))
        assertEquals(setOf("forecast.lua"), p.modules)
        assertEquals(mapOf("modules/forecast.lua" to "-- the days\nreturn {}"), p.of("weather.lua"))
        assertEquals(emptyMap<String, String>(), p.problems)
    }

    /** Two that name each other, and a plugin that is called what another one calls its module: each is said, none is lost. */
    @Test
    fun aPluginAnotherOneNamesIsReported() {
        val circle = PickedCode(mapOf("a.lua" to "-- @modules b", "b.lua" to "-- @modules a", "clock.lua" to plain))
        assertEquals(setOf("a.lua", "b.lua"), circle.problems.keys)
        assertEquals(emptySet<String>(), circle.modules)
        val own = PickedCode(mapOf("weather.lua" to main, "forecast.lua" to "-- @desc The week\n-- @uses http", "icons.lua" to "return {}"))
        assertEquals("it names forecast.lua as its module, which has a plugin's header", own.problems["weather.lua"])
        assertEquals("it has a plugin's header, and weather.lua names it as its module", own.problems["forecast.lua"])
        assertEquals("it is a module of weather.lua, which isn't taken", own.problems["icons.lua"])
        assertEquals(emptySet<String>(), own.modules)
        assertEquals("a file that names itself", emptyMap<String, String>(), PickedCode(mapOf("a.lua" to "-- @modules a")).problems)
    }

    // ---- one file ----

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun read(vararg files: Pair<String, String>) = PluginFile.read(ByteArrayInputStream(zip(*files)))
    private fun refused(vararg files: Pair<String, String>): String =
        assertThrows(IllegalArgumentException::class.java) { read(*files) }.message.orEmpty()

    @Test
    fun aPluginWithThemIsOneZip() {
        val code = "-- @shaders rings\n-- @web page.html\n$main"
        val s = script(code, mapOf("forecast" to "return { today = 1 }", "icons" to "return {}"))
        val files = both + mapOf("rings" to "a", "page.html" to "b")
        assertEquals("weather.zip", PluginFile.nameFor(s))
        val out = ByteArrayOutputStream()
        // One that the line no longer names doesn't go along.
        PluginFile.write(s, files + ("modules/old.lua" to "x"), out)
        val back = PluginFile.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf("weather", ScriptLang.LUA, code, files), listOf(back.name, back.lang, back.code, back.files))
    }

    /** Hundreds of web files go into a zip and come back. */
    @Test
    fun aZipTakesManyWebFiles() {
        val web = (1..300).associate { "lesson-$it.html" to "<p>$it</p>".repeat(500) }
        val code = ScriptMeta.withWeb(main, ScriptLang.LUA, web.keys.toList())
        val out = ByteArrayOutputStream()
        PluginFile.write(script(code), both + web, out)
        val back = PluginFile.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(both + web, back.files)
        assertEquals(code, back.code)
        val large = "x".repeat(1024 * 1024)
        assertEquals(mapOf("a.html" to large), read("weather.lua" to "-- @web a.html", "web/a.html" to large).files)
        assertEquals("its files are too large", refused("weather.lua" to "-- @web a.html", "web/a.html" to large + "x"))
        val names = (1..17).map { "f$it.html" }
        assertEquals("its files are too large", refused("weather.lua" to "-- @web ${names.joinToString(", ")}", *names.map { "web/$it" to large }.toTypedArray()))
    }

    @Test
    fun aFolderZippedByHandIsRead() {
        val back = read("w/weather.lua" to main, "w/modules/forecast.lua" to "f", "w/modules/icons.lua" to "i", "w/README.md" to "r", "w/.DS_Store" to "", "__MACOSX/w/._weather.lua" to "x")
        assertEquals(mapOf("modules/forecast.lua" to "f", "modules/icons.lua" to "i"), back.files)
        assertEquals("weather", back.name)
    }

    @Test
    fun aZipCantReachOutOrBringMore() {
        for (bad in listOf("../weather.lua", "/weather.lua", "modules/../../x.lua", "a\\b.lua")) refused("weather.lua" to main, bad to "x")
        assertEquals("it has no plugin", refused("modules/forecast.lua" to "f", "README.md" to ""))
        assertEquals("it has several plugins, and a zip can bring one", refused("weather.lua" to main, "clock.lua" to plain))
        refused("weather.lua" to main, "Weather.lua" to main)
        assertEquals("it has too many files", refused("weather.lua" to main, *(1..20_000).map { "f$it.txt" to "" }.toTypedArray()))
        // Packed small, and large once read: what is read counts, also for a file that isn't taken.
        assertEquals("it is too large", refused("weather.lua" to main, "notes.txt" to "x".repeat(19 * 1024 * 1024)))
        assertEquals("a folder's entry", "it is too large", refused("weather.lua" to main, "notes/" to "x".repeat(19 * 1024 * 1024)))
        assertEquals("weather", read("notes/" to "", "weather.lua" to plain).name)
        assertEquals("its files are too large", refused("weather.lua" to main, "modules/forecast.lua" to "x".repeat(65 * 1024)))
        // What the main file doesn't name isn't taken.
        assertEquals(setOf("modules/icons.lua"), read("weather.lua" to main, "modules/icons.lua" to "i", "modules/extra.lua" to "e", "shaders/s.agsl" to "s").files.keys)
        assertThrows(IllegalArgumentException::class.java) { PluginFile.read(ByteArrayInputStream("not a zip".toByteArray())) }
    }

    // ---- errors ----

    private val names = listOf("forecast", "icons")
    private fun lua(message: String) = errorPlace(message, null, ScriptLang.LUA, "weather", names)
    private fun js(message: String, stack: String? = null) = errorPlace(message, stack, ScriptLang.JS, "weather", names)

    @Test
    fun anErrorNamesItsFileAndLine() {
        assertEquals(ErrorPlace("forecast", 12), lua("forecast:12: bad value"))
        assertEquals(ErrorPlace(null, 3), lua("weather:3: bad value"))
        assertEquals("one thrown again: where it began", ErrorPlace("icons", 7), lua("weather:3: forecast:12: icons:7: bad value"))
        assertNull(lua("bad value"))
        assertNull("no file of the plugin's", lua("other:12: bad value"))
        assertEquals(ErrorPlace("forecast", 12), js("bad value", "    at today (forecast.js:13:5)\n    at <eval> (weather.js:4:1)\n"))
        assertEquals(ErrorPlace(null, 3), js("bad value", "    at guard (kolahal/guard.js:9:1)\n    at <eval> (weather.js:4:1)\n"))
        assertEquals(
            "Kolahal's own file isn't the module of that name", ErrorPlace("guard", 3),
            errorPlace("bad value", "    at guard (kolahal/guard.js:9:1)\n    at f (guard.js:4:1)\n", ScriptLang.JS, "weather", listOf("guard")),
        )
        assertEquals(ErrorPlace("forecast", 2), js("SyntaxError: forecast:2: unexpected token"))
    }

    @Test
    fun theLogSaysWhere() {
        val o = runOutcome(
            "weather", RuntimeException("forecast:12: bad value"), null, repl = false, redact = { it }, errorLine = { 12 },
            modules = names, place = { lua(it.message.orEmpty()) },
        )
        assertEquals("weather: bad value\nTap to edit forecast.lua, line 12", o.line)
        assertEquals("error: bad value (forecast:12)", o.status)
        assertFalse("a tap doesn't open the main file at another file's line", LogContext.LINE in o.extra)
        assertEquals("forecast:12", o.extra[LogContext.MODULE])
        assertEquals(ErrorPlace("forecast", 12), ErrorPlace.inModule("forecast:12"))
        assertEquals(ErrorPlace("weather", 2), ErrorPlace.inModule("modules/weather:2"))
        for (bad in listOf("", "12", "forecast", "forecast:0", "../x:3")) assertNull(bad, ErrorPlace.inModule(bad))
        val js = runOutcome(
            "weather", RuntimeException("forecast:12: bad value"), null, repl = false, redact = { it }, errorLine = { 12 },
            modules = names, place = { lua(it.message.orEmpty()) }, ext = "js",
        )
        assertEquals("weather: bad value\nTap to edit forecast.js, line 12", js.line)
        assertEquals(o.status to o.extra, js.status to js.extra)
        val own = runOutcome(
            "weather", RuntimeException("weather:3: bad value"), null, repl = false, redact = { it }, errorLine = { null },
            modules = names, place = { lua(it.message.orEmpty()) },
        )
        assertEquals("weather: bad value\nTap to edit line 3", own.line)
        val syntax = runOutcome(
            "weather", RuntimeException("SyntaxError: forecast:2: unexpected token"), null, repl = false, redact = { it }, errorLine = { null },
            modules = names, place = { js(it.message.orEmpty()) },
        )
        assertEquals("weather: SyntaxError: unexpected token\nTap to edit forecast.lua, line 2", syntax.line)
    }

    /** A module may have the plugin's own name: its lines aren't the main file's. */
    @Test
    fun aModuleCalledAsThePluginIsToldApart() {
        assertEquals("modules/weather", ScriptEngine.moduleLabel("weather", "weather"))
        assertEquals("forecast", ScriptEngine.moduleLabel("forecast", "weather"))
        assertEquals(ErrorPlace("modules/weather", 2), errorPlace("modules/weather:2: bad", null, ScriptLang.LUA, "weather", listOf("weather")))
        assertEquals(ErrorPlace(null, 2), errorPlace("weather:2: bad", null, ScriptLang.LUA, "weather", listOf("weather")))
    }

    /** The editor's hints name the file ([ScriptCheck.Issue.place]). The rest is in site/scripts/plugin-cases.json, which the site's check reads too. */
    @Test
    fun theEditorsHintsNameTheFile() {
        val issues = ScriptCheck.check(main, ScriptLang.LUA, mapOf("forecast" to "\nhttp.get(u)\nrequire(\"icons\")", "icons" to null))
        assertEquals(
            listOf("line 2" to "@modules icons: its file icons.lua is missing", "forecast:2" to "http.get needs a `-- @uses internet` line"),
            issues.map { it.place to it.text },
        )
    }
}
