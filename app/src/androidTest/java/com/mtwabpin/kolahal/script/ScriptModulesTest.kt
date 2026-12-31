// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.database.sqlite.SQLiteDiskIOException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.ModuleEdit
import com.mtwabpin.kolahal.terminal.ModuleUndo
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.ScriptEdits
import com.mtwabpin.kolahal.terminal.save
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A plugin with several code files, in both engines and in the editor's functions ([PluginModules]). */
@RunWith(AndroidJUnit4::class)
class ScriptModulesTest {
    @get:Rule
    val logLines = LogLinesSince()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val edits = ScriptEdits(context)

    @After
    fun tearDown() {
        for (name in listOf("smtest", "smother")) repo.byName(name)?.let {
            ScriptScheduler.cancel(context, it.id)
            repo.delete(it.id)
        }
    }

    private fun run(lang: ScriptLang, code: String, modules: Map<String, String?>, timeout: Long = 5_000) = runBlocking {
        val host = HostApi(context, "smtest", scriptId = null, notifyEnabled = false)
        ScriptEngine.forLang(lang).run(code, "smtest", host, timeout, repl = true, modules = modules)
    }

    private fun lua(code: String, vararg modules: Pair<String, String?>) = run(ScriptLang.LUA, code, mapOf(*modules))
    private fun js(code: String, vararg modules: Pair<String, String?>) = run(ScriptLang.JS, code, mapOf(*modules))

    /** The error that [block] ends in. */
    private fun failure(block: () -> Unit): Throwable {
        try {
            block()
        } catch (e: Throwable) {
            return e
        }
        fail("expected an error")
        throw IllegalStateException()
    }

    private fun said(block: () -> Unit) = failure(block).message.orEmpty()

    /** The place the log names for the error of [block]. */
    private fun place(lang: ScriptLang, modules: Set<String>, block: () -> Unit): String {
        val e = failure(block)
        return errorPlace(e.message.orEmpty(), (e as? com.dokar.quickjs.QuickJsException)?.stack, lang, "smtest", modules).toString()
    }

    @Test
    fun withoutModulesThereIsNoRequire() {
        assertEquals("nil", lua("type(require)"))
        assertEquals("undefined", js("typeof require"))
    }

    @Test
    fun aModuleRunsOnceAndGivesItsValue() {
        val lua = "seen = (seen or 0) + 1\nreturn { day = function() return 'sunny' end }"
        assertEquals("sunny true 1", lua("local a, b = require('forecast'), require('forecast'); return a.day() .. ' ' .. tostring(a == b) .. ' ' .. seen", "forecast" to lua))
        val js = "globalThis.seen = (globalThis.seen || 0) + 1;\nmodule.exports = { day: () => 'sunny' };"
        assertEquals("sunny true 1", js("const a = require('forecast'), b = require('forecast'); `\${a.day()} \${a === b} \${seen}`", "forecast" to js))
        assertEquals("7", js("String(require('forecast').n)", "forecast" to "exports.n = 7;"))
    }

    /** A module without a `return` runs once too. */
    @Test
    fun aModuleWithoutAValueRunsOnce() {
        assertEquals("nil 1", lua("require('a'); local v = require('a'); return tostring(v) .. ' ' .. n", "a" to "n = (n or 0) + 1"))
        assertEquals("undefined 1", js("require('a'); const v = require('a'); `\${v} \${n}`", "a" to "globalThis.n = (globalThis.n || 0) + 1; module.exports = undefined;"))
    }

    @Test
    fun aModuleRequiresAnother() {
        assertEquals("42", lua("tostring(require('a'))", "a" to "return require('b') * 2", "b" to "return 21"))
        assertEquals("42", js("String(require('a'))", "a" to "module.exports = require('b') * 2;", "b" to "module.exports = 21;"))
    }

    @Test
    fun whatCantBeRequiredSaysWhy() {
        val circle = "modules require each other in a circle: a, b, a"
        assertTrue(circle in said { lua("require('a')", "a" to "return require('b')", "b" to "return require('a')") })
        assertTrue(circle in said { js("require('a')", "a" to "require('b');", "b" to "require('a');") })
        for (name in listOf("other", "../a", "modules/a", "a.lua", "https://example.com/a", "constructor", "__proto__", "string", "os")) {
            assertTrue(name, "no module named '$name'" in said { lua("require('$name')", "a" to "return 1") })
            assertTrue(name, "no module named '$name'" in said { js("require('$name')", "a" to "module.exports = 1;") })
        }
        assertTrue("the module 'a' is missing" in said { lua("require('a')", "a" to null) })
        assertTrue("the module 'a' is missing" in said { js("require('a')", "a" to null) })
        assertTrue("require expects the name" in said { lua("require({})", "a" to "return 1") })
        assertTrue("require expects the name" in said { js("require({})", "a" to "module.exports = 1;") })
    }

    @Test
    fun anErrorSaysItsFileAndLine() {
        val names = setOf("a")
        assertEquals("a:2", place(ScriptLang.LUA, names) { lua("require('a')", "a" to "local x = 1\nerror('no')") })
        assertEquals("a:3", place(ScriptLang.LUA, names) { lua("require('a').f()", "a" to "return { f = function()\n  local x\n  x.y = 1\nend }") })
        assertEquals("a:2", place(ScriptLang.LUA, names) { lua("require('a')", "a" to "local x = 1\nlocal = 2") })
        assertEquals("a:2", place(ScriptLang.JS, names) { js("require('a')", "a" to "const x = 1;\nthrow new Error('no');") })
        assertEquals("a:3", place(ScriptLang.JS, names) { js("require('a').f()", "a" to "exports.f = () => {\n  let x;\n  x.y = 1;\n};") })
        assertEquals("a:2", place(ScriptLang.JS, names) { js("require('a')", "a" to "const x = 1;\nconst = 2;") })
    }

    /** A module that yields before its return is no circle, neither for itself nor for the modules around it. */
    @Test
    fun aModuleThatYieldsIsNoCircle() {
        val open = "local co = coroutine.wrap(function() return require('a') end); co(); "
        val a = "a" to "coroutine.yield(); return 5"
        assertTrue("the module 'a' isn't finished" in said { lua(open + "require('a')", a) })
        assertEquals("5 5", lua(open + "return co() .. ' ' .. require('a')", a))
        val circle = "modules require each other in a circle: b, c, b"
        assertTrue(circle in said { lua(open + "require('b')", a, "b" to "return require('c')", "c" to "return require('b')") })
    }

    /** Kolahal's own code is never named as the place: not for a module that is called as one of its files, and not after `return require(…)`. */
    @Test
    fun anErrorNamesNoFileOfKolahals() {
        for (name in listOf("require", "guard", "screen", "transaction", "args"))
            assertEquals("$name:2", place(ScriptLang.JS, setOf(name)) { js("require('$name')", name to "const x = 1;\nrequire(5);") })
        val place = Regex("""\S+:\d+:""")
        val inTail = said { lua("require('a')", "a" to "return require('x')") }
        assertTrue(inTail, "no module named 'x'" in inTail && place !in inTail)
        val inMain = said { lua("return require('x')", "a" to "return 1") }
        assertTrue(inMain, "no module named 'x'" in inMain && place !in inMain)
        assertEquals("a:2", place(ScriptLang.LUA, setOf("a")) { lua("require('a')", "a" to "local n\nlocal x = require('x')") })
    }

    /** A module that is broken, and isn't required, stops nothing. */
    @Test
    fun aBrokenModuleFailsAtItsRequire() {
        assertEquals("1", lua("tostring(1)", "a" to "local = 2"))
        assertEquals("1", js("String(1)", "a" to "const = 2;"))
    }

    /** A module has the sandbox of its plugin: nothing that is closed there is open here. */
    @Test
    fun aModuleHasNothingMore() {
        assertEquals("nil nil nil nil nil nil", lua("require('a')", "a" to
                "return table.concat({ type(java), type(io), type(debug), type(package), type(os.execute), type(__kolahal_modules) }, ' ')"))
        assertEquals("undefined undefined", js("require('a')", "a" to
                "module.exports = typeof __kolahal_module + ' ' + (typeof java);"))
    }

    /** What a module changes in the language's own objects doesn't get at the other modules' texts, or make up a module. */
    @Test
    fun tamperingMakesNoModule() {
        val js = "Object.prototype.evil = { there: true, run() { globalThis.ran = 1; } }; Error = null; Reflect.apply = null; module.exports = 1;"
        assertTrue("no module named 'evil'" in said { js("require('a'); require('evil')", "a" to js) })
        assertTrue("no module named 'evil'" in said {
            lua("require('a'); require('evil')", "a" to "setmetatable(_G, { __index = function() return 'return 1' end }); return 1")
        })
    }

    /** The limit is the run's: a module that never ends is stopped, also when the code catches errors. */
    @Test
    fun theTimeLimitCoversModules() {
        val started = System.currentTimeMillis()
        assertTrue("timed out" in said { run(ScriptLang.LUA, "pcall(require, 'a')", mapOf("a" to "while true do end"), timeout = 1_000) })
        failure { run(ScriptLang.JS, "try { require('a') } catch (e) {}", mapOf("a" to "while (true) {}"), timeout = 1_000) }
        assertTrue(System.currentTimeMillis() - started < 20_000)
    }

    private fun plugin(code: String, vararg modules: Pair<String, String>, lang: ScriptLang = ScriptLang.LUA, name: String = "smtest"): Script =
        repo.create(name, lang, code, files = PluginModules.files(mapOf(*modules), lang))

    private fun start(s: Script) = runBlocking {
        ScriptRun.run(context, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true))
    }

    /** From its row to the log: a whole run with a module, and one whose module fails. */
    @Test
    fun aWholeRunTakesItsModules() {
        val logs = LogRepository.get(context)
        val s = plugin("-- @modules a\nlog('smtest says ' .. require('a'))", "a" to "return 'hello'")
        start(s)
        assertTrue(logs.recent(20).any { it.text == "smtest says hello" })
        assertEquals(CodeSave.Done(), edits.saveModule(s.id, "a", SaveRequest("local x\nerror('smtest no')", base = "return 'hello'")))
        start(s)
        val line = logs.recent(20).first { "smtest no" in it.text }
        assertEquals("smtest: smtest no\nTap to edit a.lua, line 2", line.text)
        assertEquals("a:2", line.ctx.values[LogContext.MODULE])
    }

    /** A call of Kolahal's that fails in a module has the module's line. */
    @Test
    fun aCallThatFailsInAModuleSaysItsLine() {
        val s = plugin("-- @modules a\nlocal x\nrequire('a')", "a" to "local x\nlocal t = json.decode(nil)\nreturn t")
        start(s)
        val line = LogRepository.get(context).recent(20, afterId = logLines.start).first { it.text.startsWith("smtest: ") }
        assertEquals("smtest: json.decode: argument #1 must be a string\nTap to edit a.lua, line 2", line.text)
        assertEquals("a:2", line.ctx.values[LogContext.MODULE])
    }

    /** What a module says in a header gives nothing: neither access, nor a timer, nor a module more. */
    @Test
    fun aModulesHeaderGivesNothing() {
        val s = plugin("-- @modules a\nreturn require('a')", "a" to "-- @uses notes\n-- @every 1h\n-- @modules b\nreturn 1")
        assertEquals(emptySet<String>(), s.grants.declared)
        assertEquals(setOf("a"), s.required.keys)
        assertFalse(s.grants.allows("notes"))
    }

    /** A plugin's modules are its own: another one that names the same module has none. */
    @Test
    fun anotherPluginsModuleIsntThere() {
        plugin("-- @modules a\nreturn 1", "a" to "return 1")
        val other = repo.create("smother", ScriptLang.LUA, "-- @modules a\nreturn require('a')")
        assertEquals(mapOf("a" to null), repo.byId(other.id)!!.required)
    }

    /** A file kept when its name was taken out of the line by hand isn't written over: add brings it back, rename says no. */
    @Test
    fun aKeptFileIsNotWrittenOver() {
        val s = plugin("-- @modules forecast, icons", "forecast" to "return 1", "icons" to "return 2")
        assertTrue(edits.save(s.id, SaveRequest("-- @modules icons", s.code)) is CodeSave.Done)
        assertTrue(edits.addModule(s.id, "forecast", "return 3") is ModuleEdit.Failed)
        assertTrue(edits.renameModule(s.id, "icons", "forecast") is ModuleEdit.Failed)
        assertEquals("return 1", PluginPack.modulesOf(context, s.name)["modules/forecast.lua"])
        assertTrue(edits.addModule(s.id, "forecast") is ModuleEdit.Done)
        assertEquals(mapOf("icons" to "return 2", "forecast" to "return 1"), repo.byId(s.id)!!.modules)
    }

    /** With no room for one more, a file that was kept isn't dropped for it: the words name it, and nothing changes. */
    @Test
    fun aKeptFileIsNotDroppedForRoom() {
        val names = (1..8).map { "m$it" }
        val s = plugin("-- @modules ${names.joinToString()}", *names.map { it to "return '$it'" }.toTypedArray())
        val line = "-- @modules ${names.drop(1).joinToString()}"
        assertTrue(edits.save(s.id, SaveRequest(line, s.code)) is CodeSave.Done)
        val refused = edits.addModule(s.id, "more") as ModuleEdit.Failed
        assertEquals("smtest still has m1.lua, which takes up the room. To delete it, add m1 to its @modules line", refused.why)
        assertEquals(line, repo.byId(s.id)!!.code)
        assertEquals("return 'm1'", PluginPack.modulesOf(context, s.name)["modules/m1.lua"])
        // As it says: with its name back it can be deleted, and there is room.
        assertTrue(edits.addModule(s.id, "m1") is ModuleEdit.Done)
        assertTrue(edits.deleteModule(s.id, "m1") is ModuleEdit.Done)
        assertTrue(edits.addModule(s.id, "more") is ModuleEdit.Done)
    }

    /** The same for the bytes of all together, in the editor's save: the text there is no room for is held back, with the same words, and kept. */
    @Test
    fun aKeptFileIsNotDroppedForASave() {
        val large = "x".repeat(60 * 1024)
        val names = listOf("a", "b", "c", "d")
        val s = plugin("-- @modules a, b, c, d, e", *names.map { it to large }.toTypedArray(), "e" to "")
        val line = "-- @modules b, c, d, e"
        assertTrue(edits.save(s.id, SaveRequest(line, s.code)) is CodeSave.Done)
        val saved = edits.saveFiles(s.id, FilesToSave(null, mapOf("e" to SaveRequest(large, ""))))
        assertEquals(CodeSave.Done() to null, saved.result to saved.main)
        assertEquals(setOf("e"), saved.held.keys)
        assertTrue("${saved.held}", "still has a.lua" in saved.held.getValue("e"))
        assertEquals("", repo.byId(s.id)!!.modules["e"])
        assertEquals(large, edits.unsaved(s.id)!!.others.getValue("e").text)
        assertEquals(large, PluginPack.modulesOf(context, s.name)["modules/a.lua"])
    }

    /** What the editor calls: add, save, rename and delete, each with its Undo. */
    @Test
    fun theEditorsFunctions() {
        val first = "-- @desc Weather\nlog(1)"
        val s = repo.create("smtest", ScriptLang.LUA, first)
        fun now() = repo.byId(s.id)!!
        fun done(edit: ModuleEdit) = (edit as ModuleEdit.Done).undo

        val added = done(edits.addModule(s.id, "forecast", "return 1"))
        assertEquals(mapOf("forecast" to "return 1"), now().modules)
        assertTrue(now().code, "@modules forecast" in now().code)
        assertTrue(edits.addModule(s.id, "forecast") is ModuleEdit.Failed)
        for (bad in listOf("", "../x", "a/b", "A", "x.lua")) assertTrue(bad, edits.addModule(s.id, bad) is ModuleEdit.Failed)

        assertEquals(CodeSave.Changed("return 1"), edits.saveModule(s.id, "forecast", SaveRequest("return 2", base = "return 0")))
        assertEquals(CodeSave.Done(), edits.saveModule(s.id, "forecast", SaveRequest("return 2", base = "return 1")))
        assertEquals("return 2", now().modules["forecast"])
        assertEquals(CodeSave.Gone, edits.saveModule(s.id, "none", SaveRequest("x", base = "")))
        assertTrue(edits.saveModule(s.id, "forecast", SaveRequest("x".repeat(64 * 1024 + 1), base = "return 2")) is CodeSave.Failed)
        // It was changed since it was added, so that can't be taken back.
        assertTrue(edits.undo(added) is ModuleEdit.Failed)

        val renamed = done(edits.renameModule(s.id, "forecast", "days"))
        assertEquals(mapOf("days" to "return 2"), now().modules)
        done(edits.undo(renamed))
        assertEquals(mapOf("forecast" to "return 2"), now().modules)

        val deleted = done(edits.deleteModule(s.id, "forecast"))
        assertEquals(emptyMap<String, String>(), now().modules)
        assertFalse("@modules" in now().code)
        done(edits.undo(deleted))
        assertEquals(mapOf("forecast" to "return 2"), now().modules)

        repo.delete(s.id)
        assertEquals(ModuleEdit.Gone, edits.addModule(s.id, "days"))
    }

    /** A file there is no room for holds up no other one. Its text is kept for the next editor, until it is saved. */
    @Test
    fun aFileThatIsTooLargeHoldsUpNoOther() {
        val s = plugin("-- @modules a, b\nreturn 1", "a" to "return 1", "b" to "return 2")
        fun now() = repo.byId(s.id)!!
        val large = "x".repeat(64 * 1024 + 1)
        val main = SaveRequest(s.code + "\n-- 2", s.code)
        val one = edits.saveFiles(s.id, FilesToSave(main, mapOf("a" to SaveRequest(large, "return 1"), "b" to SaveRequest("return 3", "return 2"))))
        assertEquals(CodeSave.Done(), one.result)
        assertEquals(mapOf("a" to "it is over 64 KB"), one.held)
        assertEquals(main.text, one.main)
        assertEquals(main.text to mapOf("a" to "return 1", "b" to "return 3"), now().code to now().modules)
        assertEquals(mapOf("a" to SaveRequest(large, "return 1")), edits.unsaved(s.id)!!.others)
        assertNull(edits.unsaved(s.id)!!.main)

        // Alone: nothing is written, and a run doesn't start.
        val since = System.currentTimeMillis()
        val alone = edits.runFiles(s.id, FilesToSave(null, mapOf("a" to SaveRequest(large, "return 1"))), emptyList(), null)
        assertEquals(CodeSave.Done() to null, alone.result to alone.main)
        assertEquals(setOf("a"), alone.held.keys)
        assertTrue(LogRepository.get(context).recent(limit = 20).none { it.ts >= since && "Running smtest" in it.text })

        // Too much together: the ones that grow least go first.
        val most = "y".repeat(63 * 1024)
        assertTrue(edits.addModule(s.id, "c", most) is ModuleEdit.Done)
        assertTrue(edits.addModule(s.id, "d", most) is ModuleEdit.Done)
        assertTrue(edits.addModule(s.id, "e", most) is ModuleEdit.Done)
        val both = edits.saveFiles(s.id, FilesToSave(null, mapOf("a" to SaveRequest(most + "z", "return 1"), "b" to SaveRequest(most, "return 3"))))
        assertEquals(mapOf("a" to "the modules are over 256 KB together"), both.held)
        assertEquals(most, now().modules["b"])

        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, FilesToSave(null, mapOf("a" to SaveRequest("return 4", "return 1")))).result)
        assertNull("saved, so nothing is kept", edits.unsaved(s.id))
        // Changed elsewhere: all of it is kept.
        edits.saveFiles(s.id, FilesToSave(SaveRequest("mine", "older"), mapOf("a" to SaveRequest("mine", "return 4"))))
        assertEquals("mine", edits.unsaved(s.id)!!.main!!.text)
        assertEquals(setOf("a"), edits.unsaved(s.id)!!.others.keys)
        // A main file that no longer names it: the text isn't dropped with the name.
        val unnamed = edits.saveFiles(s.id, FilesToSave(SaveRequest("log(1)", now().code), mapOf("a" to SaveRequest(large, "return 4"))))
        assertEquals("log(1)" to setOf("a"), now().code to unnamed.held.keys)
        assertEquals(large, edits.unsaved(s.id)!!.others.getValue("a").text)
        // And gone with what the user discards.
        edits.saveFiles(s.id, FilesToSave(null))
        assertNull(edits.unsaved(s.id))
    }

    /** The editor's save: every file with unsaved text in one step, or none when one of them changed elsewhere. */
    @Test
    fun allFilesAreSavedInOneStep() {
        val s = plugin("-- @modules a, b\nlog('smtest says ' .. require('a') .. require('b'))", "a" to "return 1", "b" to "return 2")
        fun now() = repo.byId(s.id)!!
        fun request(text: String, base: String, overwrite: Boolean = false) = SaveRequest(text, base, overwrite)
        val main = request(s.code + "\n-- 2", s.code)
        val one = edits.saveFiles(s.id, FilesToSave(main, mapOf("a" to request("return 3", "return 0"), "b" to request("return 4", "return 2"))))
        assertTrue(one.result is CodeSave.Changed)
        assertEquals(listOf("a"), one.changed)
        assertEquals("nothing is written", s.code to s.modules, now().code to now().modules)

        val two = edits.saveFiles(s.id, FilesToSave(main, mapOf("a" to request("return 3", "return 0", true), "b" to request("return 4", "return 2"))))
        assertEquals(CodeSave.Done(), two.result)
        assertEquals(listOf("a", "b"), two.names)
        assertEquals(main.text to mapOf("a" to "return 3", "b" to "return 4"), now().code to now().modules)

        // One that was deleted meanwhile is a change, and overwriting brings it back, with its name.
        assertTrue(edits.deleteModule(s.id, "b") is ModuleEdit.Done)
        val gone = FilesToSave(null, mapOf("b" to request("return 5", "return 4")))
        assertEquals(listOf("b"), edits.saveFiles(s.id, gone).changed)
        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, FilesToSave(null, mapOf("b" to request("return 5", "return 4", true)))).result)
        assertEquals(mapOf("a" to "return 3", "b" to "return 5"), now().modules)
    }

    private fun withWeb(code: String = "-- @modules a\n-- @web lesson.html, quiz.js\nreturn 1"): Script = repo.create(
        "smtest", ScriptLang.LUA, code,
        files = mapOf("modules/a.lua" to "return 1", "lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1", "shells" to "half4 main(float2 p) { return half4(0); }"),
    ).let { repo.withWeb(it) }

    /** [s] as it is stored now, with the texts of its web files, as the editor reads it. */
    private fun read(s: Script) = edits.read(s.id)!!

    /** A web file is saved as a module is, together with the others, and a change made elsewhere is asked about. */
    @Test
    fun webFilesAreSavedToo() {
        val s = withWeb()
        fun now() = read(s)
        assertEquals(mapOf("a" to "return 1", "lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1"), s.others)
        val shown = PluginPack.versions.value[s.name] ?: 0
        val one = edits.saveFiles(s.id, FilesToSave(null, mapOf("lesson.html" to SaveRequest("<p>2</p>", "<p>1</p>"), "a" to SaveRequest("return 2", "return 1"))))
        assertEquals(CodeSave.Done(), one.result)
        assertEquals(listOf("a", "lesson.html", "quiz.js"), one.names)
        assertEquals(mapOf("a" to "return 2", "lesson.html" to "<p>2</p>", "quiz.js" to "let n = 1"), now().others)
        assertEquals("what a page loads", "<p>2</p>", PluginPack.web(context, s.name, "lesson.html"))
        assertTrue("an open page loads it again", (PluginPack.versions.value[s.name] ?: 0) > shown)
        assertTrue("the shader stays", "shells" in PluginPack.all(context, s.name))

        val asked = edits.saveFiles(s.id, FilesToSave(null, mapOf("lesson.html" to SaveRequest("<p>mine</p>", "<p>1</p>"))))
        assertEquals(CodeSave.Changed(s.code) to listOf("lesson.html"), asked.result to asked.changed)
        assertEquals("<p>2</p>", now().web["lesson.html"])
        val emptied = edits.saveFiles(s.id, FilesToSave(null, mapOf("lesson.html" to SaveRequest("", "<p>2</p>"))))
        assertEquals(CodeSave.Done() to "", emptied.result to now().web["lesson.html"])
    }

    /** One that is too large is held back with the reason, and its text is kept. */
    @Test
    fun aWebFileThatIsTooLargeIsHeldBack() {
        val s = withWeb()
        val large = "x".repeat(1024 * 1024 + 1)
        val saved = edits.saveFiles(s.id, FilesToSave(null, mapOf("lesson.html" to SaveRequest(large, "<p>1</p>"), "quiz.js" to SaveRequest("let n = 2", "let n = 1"))))
        assertEquals(mapOf("lesson.html" to "it is over 1 MB"), saved.held)
        assertEquals(mapOf("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 2"), read(s).web)
        assertEquals(large, edits.unsaved(s.id)!!.others.getValue("lesson.html").text)
        edits.saveFiles(s.id, FilesToSave(null))
    }

    /** A plugin's row has only the checksums of its web files. The editor's read has their texts, and takes those it had when none changed. */
    @Test
    fun onlyTheEditorReadsTheTextsOfWebFiles() {
        val web = (1..300).associate { "lesson-$it.html" to "<p>$it</p>".repeat(300) }
        val s = repo.create("smtest", ScriptLang.LUA, ScriptMeta.withWeb("return 1", ScriptLang.LUA, web.keys.toList()), files = web)
        assertEquals(emptyMap<String, String>(), repo.byId(s.id)!!.web)
        assertEquals(PluginPack.sumsOf(web), repo.byId(s.id)!!.webSums)
        val first = read(s)
        assertEquals(web, first.web)
        assertSame(first.web, edits.read(s.id, had = first)!!.web)
        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, FilesToSave(null, mapOf("lesson-7.html" to SaveRequest("<p>mine</p>", web.getValue("lesson-7.html"))))).result)
        assertEquals(web + ("lesson-7.html" to "<p>mine</p>"), edits.read(s.id, had = first)!!.web)
    }

    /** The @web line changed by hand: a file it no longer names keeps its text, saved in the same step too, and is there again with its name. */
    @Test
    fun aWebFileTheLineDoesntNameIsKept() {
        val s = withWeb()
        fun now() = read(s)
        val line = "-- @modules a\n-- @web quiz.js, new.css\nreturn 1"
        val saved = edits.saveFiles(s.id, FilesToSave(SaveRequest(line, s.code), mapOf("lesson.html" to SaveRequest("<p>2</p>", "<p>1</p>"))))
        assertEquals(CodeSave.Done(), saved.result)
        assertEquals(line, now().code)
        assertEquals("one without a file isn't there", mapOf("quiz.js" to "let n = 1"), now().web)
        assertEquals("<p>2</p>", PluginPack.all(context, s.name)["lesson.html"])
        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, FilesToSave(SaveRequest(s.code, line))).result)
        assertEquals("<p>2</p>", now().web["lesson.html"])
    }

    /** Files taken away meanwhile, as by an update: saving over that brings the web file back, and its name. */
    @Test
    fun aWebFileDeletedMeanwhileComesBack() {
        val s = withWeb()
        repo.saveCode(s.id, "-- @modules a\nreturn 1", byUser = true, files = mapOf("modules/a.lua" to "return 1"))
        val files = FilesToSave(null, mapOf("lesson.html" to SaveRequest("<p>2</p>", "<p>1</p>", overwrite = true)))
        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, files).result)
        val now = read(s)
        assertEquals(mapOf("lesson.html" to "<p>2</p>"), now.web)
        assertEquals(mapOf("a" to "return 1"), now.modules)
    }

    /** Adding, renaming and deleting a module leaves the web files and shaders, and so does each Undo. */
    @Test
    fun aChangeToTheModulesKeepsTheWebFiles() {
        val s = withWeb()
        val web = s.web
        fun check(edit: ModuleEdit, modules: Set<String>): ModuleUndo {
            val undo = (edit as ModuleEdit.Done).undo
            val now = read(s)
            assertEquals(web to modules, now.web to now.modules.keys)
            assertEquals("what the editor shows then", now.others, undo.others(s.lang))
            assertTrue("shells" in PluginPack.all(context, s.name))
            return undo
        }
        check(edits.addModule(s.id, "b", "return 2"), setOf("a", "b"))
        check(edits.renameModule(s.id, "b", "c"), setOf("a", "c"))
        val deleted = check(edits.deleteModule(s.id, "c"), setOf("a"))
        assertEquals(CodeSave.Done(), edits.saveModule(s.id, "a", SaveRequest("return 3", "return 1")))
        assertEquals(web, read(s).web)
        assertTrue(edits.undo(deleted) is ModuleEdit.Done)
        assertEquals(web to setOf("a", "c"), read(s).run { this.web to modules.keys })
    }

    /** Nothing is written over code that changed after it was read, not even between the comparison and the write. */
    @Test
    fun aSaveComparesAndWritesInOneStep() {
        val s = plugin("-- @modules a\nreturn 1", "a" to "return 1")
        fun now() = repo.byId(s.id)!!
        val files = PluginModules.files(mapOf("a" to "return 2"), ScriptLang.LUA)
        for (with in listOf(null, files)) {
            val failed = runCatching { repo.saveCode(s.id, "return 2", byUser = true, files = with, base = "return 0") }.exceptionOrNull()
            assertTrue("$failed", failed is ScriptRepository.CodeChanged)
            assertEquals(s.code to s.modules, now().code to now().modules)
        }
        // Several at once: each reads what the one before it wrote.
        val names = listOf("b", "c", "d", "e", "f")
        val made = java.util.concurrent.ConcurrentHashMap<String, ModuleEdit>()
        names.map { name -> kotlin.concurrent.thread { made[name] = ScriptEdits(context).addModule(s.id, name, "return '$name'") } }.forEach { it.join() }
        assertTrue("$made", names.all { made[it] is ModuleEdit.Done })
        assertEquals((names + "a").toSet(), now().modules.keys)
    }

    /** What was saved after a delete stays when the delete is undone. */
    @Test
    fun anUndoKeepsWhatWasSavedSince() {
        val s = plugin("-- @modules a, b\nreturn 1", "a" to "return 1", "b" to "return 2")
        val deleted = (edits.deleteModule(s.id, "a") as ModuleEdit.Done).undo
        val code = repo.byId(s.id)!!.code
        assertEquals(CodeSave.Done(), edits.saveFiles(s.id, FilesToSave(SaveRequest("$code\n-- 2", code), mapOf("b" to SaveRequest("return 3", "return 2")))).result)
        assertTrue(edits.undo(deleted) is ModuleEdit.Done)
        val now = repo.byId(s.id)!!
        assertEquals("-- @modules a, b\nreturn 1\n-- 2", now.code)
        assertEquals(mapOf("a" to "return 1", "b" to "return 3"), now.modules)
        // Other files came and went since: only this one's name goes back.
        val again = (edits.deleteModule(s.id, "a") as ModuleEdit.Done).undo
        val other = (edits.deleteModule(s.id, "b") as ModuleEdit.Done).undo
        assertTrue(edits.addModule(s.id, "c") is ModuleEdit.Done)
        assertTrue(edits.undo(again) is ModuleEdit.Done)
        assertTrue(edits.undo(other) is ModuleEdit.Done)
        assertEquals(mapOf("a" to "return 1", "b" to "return 3", "c" to ""), repo.byId(s.id)!!.modules)
        assertTrue(repo.byId(s.id)!!.code, repo.byId(s.id)!!.code.startsWith("-- @modules c, a, b\n"))
        // Another file has the name.
        val last = (edits.deleteModule(s.id, "a") as ModuleEdit.Done).undo
        assertTrue(edits.addModule(s.id, "a", "return 9") is ModuleEdit.Done)
        assertEquals(ModuleEdit.Failed("smtest already has a.lua"), edits.undo(last))
        assertEquals("return 9", repo.byId(s.id)!!.modules["a"])
    }

    /** They move with a rename, go with a delete, and come back with its Undo. */
    @Test
    fun theyFollowThePlugin() {
        val s = plugin("-- @modules a\nreturn 1", "a" to "return 1")
        repo.rename(s.id, "smother")
        assertEquals(mapOf("a" to "return 1"), repo.byName("smother")!!.modules)
        val gone = repo.deleteForUndo(s.id)!!
        assertFalse(PluginPack.dir(context, "smother").exists())
        assertNull(repo.byName("smother"))
        assertTrue(repo.undelete(gone))
        assertEquals(mapOf("a" to "return 1"), repo.byName("smother")!!.modules)
    }

    /** Text the editor couldn't save stays with a rename and with new code, goes with a delete, and comes back with its Undo. */
    @Test
    fun unsavedTextFollowsThePlugin() {
        val s = plugin("return 1")
        val file = EditorTexts.unsaved(context, s.id)
        val typed = FilesToSave(SaveRequest("return 'mine'", base = "return 0"))
        assertEquals(CodeSave.Changed("return 1"), edits.saveFiles(s.id, typed).result)
        repo.rename(s.id, "smother")
        repo.replaceCode(s.id, "return 2")
        assertEquals("return 'mine'", edits.unsaved(s.id)!!.main!!.text)
        val gone = repo.deleteForUndo(s.id)!!
        assertFalse(file.exists())
        // Its window is still open, and saves as it goes to the background.
        assertEquals(CodeSave.Gone, edits.saveFiles(s.id, typed).result)
        assertFalse(file.exists())
        assertTrue(repo.undelete(gone))
        assertEquals("return 'mine'", edits.unsaved(s.id)!!.main!!.text)
        repo.delete(s.id)
        assertFalse(file.exists())
    }

    /** When the phone can't read what is stored, a save says so, and every text is there the next time the editor opens. */
    @Test
    fun textIsKeptWhenThePluginCantBeRead() {
        val s = plugin("-- @modules a\nreturn 1", "a" to "return 1")
        val broken = ScriptEdits(context) { throw SQLiteDiskIOException("disk I/O error") }
        val typed = FilesToSave(SaveRequest("${s.code}\n-- mine", base = s.code), mapOf("a" to SaveRequest("return 2", "return 1")))
        val saved = broken.saveFiles(s.id, typed)
        assertEquals(CodeSave.Failed("disk I/O error") to true, saved.result to saved.kept)
        assertEquals("${s.code}\n-- mine", edits.unsaved(s.id)!!.main!!.text)
        assertEquals("return 2", edits.unsaved(s.id)!!.others.getValue("a").text)
        assertEquals(ModuleEdit.Failed("disk I/O error"), broken.addModule(s.id, "b"))
        assertEquals("nothing was written", s.allCode, repo.byId(s.id)!!.allCode)
    }

    /** What an earlier version left of a deleted plugin goes at a start; that of a plugin that is there stays. */
    @Test
    fun aStartClearsTheUnsavedTextOfDeletedPlugins() {
        val s = plugin("return 1")
        edits.saveFiles(s.id, FilesToSave(SaveRequest("return 'mine'", base = "return 0")))
        val lost = EditorTexts.unsaved(context, 987_654_321_012L).apply { writeText("{}") }
        val draft = EditorTexts.drafts(context, 987_654_321_012L).apply { mkdirs(); resolve("a").writeText("a") }
        EditorTexts.sweep(context)
        assertFalse(lost.exists() || draft.exists())
        assertEquals("return 'mine'", edits.unsaved(s.id)!!.main!!.text)
    }
}
