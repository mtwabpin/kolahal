// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * A plugin's setup ([SetupRun]) and the data database it makes ([PluginDataFiles], [RunDb]), run in this process: both languages fill
 * it, other runs only read it, and one that fails or is stopped leaves the old in use. The files come from [web] in place of the network.
 * What may not be written is tried without a phone (SqlCheckTest).
 */
@RunWith(AndroidJUnit4::class)
class PluginSetupRunTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(app)
    private val web = ConcurrentHashMap<String, ByteArray>()

    @After
    fun tearDown() {
        PluginDataFiles.reader = null
        scripts.all().filter { it.name.startsWith(PREFIX) }.forEach { scripts.delete(it.id) }
    }

    private val luaSetup = """
        -- @data words.json
        -- @setup
        if event and event.name == "setup" then
          db.exec("CREATE TABLE data.words (id INTEGER PRIMARY KEY, word TEXT, more TEXT, first)")
          setup.step("Reading words", 1, 2)
          local n = db.load("words.json", "INSERT INTO data.words VALUES (?, ?, ?, " .. (event.first and 1 or 0) .. ")", { "id", "word", "more" })
          db.exec("CREATE INDEX data.by_word ON words (word)")
          log("loaded " .. n)
        end
    """.trimIndent()

    private val jsSetup = """
        // @data words.json
        // @setup
        if (event?.name === "setup") {
          db.exec("CREATE TABLE data.words (id INTEGER PRIMARY KEY, word TEXT, more TEXT, first)");
          setup.step("Reading words", 1, 2);
          const n = db.load("words.json", "INSERT INTO data.words VALUES (?, ?, ?, " + (event.first ? 1 : 0) + ")", ["id", "word", "more"]);
          db.exec("CREATE INDEX data.by_word ON words (word)");
          log("loaded " + n);
        }
    """.trimIndent()

    private fun plugin(code: String = luaSetup, lang: ScriptLang = ScriptLang.LUA): Script {
        val name = PREFIX + lang.ext
        scripts.byName(name)?.let { scripts.delete(it.id) }
        return scripts.create(name, lang, code)
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The plugin's version has [text] as its data file from now on, on the web. */
    private fun publish(script: Script, text: String, hash: String = sha(text.toByteArray()), name: String = "words.json") {
        val url = "https://example.com/$hash"
        web[url] = text.toByteArray()
        PluginDataFiles.reader = { web.getValue(it).inputStream() }
        PluginDataFiles.want(app, script.id, listOf(DataFile(name, text.toByteArray().size.toLong(), hash, url)))
    }

    private suspend fun part(script: Script, part: String) = SetupRun.run(
        app, workDataOf(ScriptWorker.KEY_SCRIPT_ID to script.id, ScriptWorker.KEY_SETUP to part, ScriptWorker.KEY_INTERACTIVE to true), 0,
    )

    /** Both parts, as WorkManager runs them. */
    private fun setUp(script: Script): Boolean = runBlocking(Dispatchers.IO) { part(script, SetupRun.FILES) && part(script, SetupRun.CODE) }

    private fun state(script: Script) = PluginDataFiles.state(app, script.id)

    private fun run(script: Script, code: String): Result<String?> {
        val host = HostApi(app, script.name, script.id, notifyEnabled = false, interactive = true, dataNames = script.parsed.data)
        return try {
            runCatching { runBlocking { ScriptEngine.forLang(script.lang).run(code.trimIndent(), script.name, host, 20_000, false) } }
        } finally {
            host.finish()
        }
    }

    private fun assertGives(expected: String, result: Result<String?>) = assertEquals(expected, result.getOrElse { throw AssertionError("it failed", it) })

    private fun assertFails(expected: String, result: Result<String?>) {
        val message = result.exceptionOrNull()?.message
        assertTrue("expected \"$expected\", got ${result.getOrNull()} / $message", expected in message.orEmpty())
    }

    private val words = """[{"id":1,"word":"dusk","more":["a","b"]},{"id":2,"word":"ember"}]"""
    private val count = """return tostring(db.query("SELECT count(*) AS n FROM data.words")[1].n)"""

    @Test
    fun bothLanguagesFillTheData() {
        for ((code, lang) in listOf(luaSetup to ScriptLang.LUA, jsSetup to ScriptLang.JS)) {
            val s = plugin(code, lang)
            assertTrue(scripts.notSetUp(s))
            publish(s, words)
            assertTrue("$lang: ${state(s).failed}", setUp(s))
            assertFalse(scripts.notSetUp(s))
            assertFalse(PluginSetup.due(s.parsed, state(s)))
            assertNull("no step is left", PluginDataFiles.step(app, s.id))
            assertFalse(PluginDataFiles.building(app, s.id).exists())
            val read = if (lang == ScriptLang.LUA) {
                """local r = db.query("SELECT * FROM data.words ORDER BY id"); return r[1].word .. r[1].more .. r[1].first .. tostring(r[2].more)"""
            } else """const r = db.query("SELECT * FROM data.words ORDER BY id"); return r[0].word + r[0].more + r[0].first + (r[1].more ?? "nil")"""
            assertGives("""dusk["a","b"]1nil""", run(s, read))
            assertFalse("a plugin that wrote no table of its own has no database", PluginDb.file(app, s.id).exists())
        }
    }

    @Test
    fun anotherRunOnlyReads() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        assertFails("data can only be changed in a setup", run(s, """db.exec("INSERT INTO data.words (id) VALUES (3)")"""))
        assertFails("db.load only works in a setup", run(s, """db.load("words.json", "INSERT INTO data.words (id) VALUES (?)", { "id" })"""))
        assertFails("setup.step only works in a setup", run(s, """setup.step("Reading")"""))
        // A table of its own by the same name is another one.
        assertFails("no such table", run(s, """db.exec("DELETE FROM words")"""))
        assertGives(
            "1|2|1",
            run(
                s,
                """
                db.exec("CREATE TABLE words (id INTEGER PRIMARY KEY)")
                db.transaction(function() db.exec("INSERT INTO words SELECT id FROM data.words WHERE word = ?", { "dusk" }) end)
                local a = db.query("SELECT count(*) AS n FROM main.words")[1].n
                local b = db.query("SELECT count(*) AS n FROM data.words")[1].n
                local c = db.query("SELECT count(*) AS n FROM words w JOIN data.words d ON d.id = w.id")[1].n
                return string.format("%d|%d|%d", a, b, c)
                """,
            ),
        )
        assertGives(words, run(s, """return db.read("words.json")"""))
        assertFails("'other.json' isn't on the @data line", run(s, """return db.read("other.json")"""))
    }

    /** The old data stays when the next setup fails, and goes when one ends well. The plugin's own tables stay in any case. */
    @Test
    fun aFailedSetupLeavesTheOldData() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        assertGives("1", run(s, """db.exec("CREATE TABLE mine (a)") return "1""""))

        publish(s, """[{"id":1},{"id":2},{"id":3""")
        assertTrue(PluginSetup.due(s.parsed, state(s)))
        assertFalse(setUp(s))
        val why = state(s).failed?.text.orEmpty()
        assertTrue(why, "words.json can't be read\nLine 1: the file ends too early" in why)
        assertFalse("it goes on with what it has", scripts.notSetUp(s))
        assertGives("2", run(s, count))
        assertGives("true", run(s, """return tostring(db.read("words.json") == '$words')"""))
        assertFalse(PluginDataFiles.building(app, s.id).exists())

        publish(s, """[{"id":1},{"id":2},{"id":3}]""")
        assertTrue("${state(s).failed}", setUp(s))
        assertNull(state(s).failed)
        assertGives("3", run(s, count))
        assertGives("0", run(s, """return tostring(db.query("SELECT max(first) AS f FROM data.words")[1].f)"""))
        assertGives("0", run(s, """return tostring(db.query("SELECT count(*) AS n FROM mine")[1].n)"""))
        assertEquals("the old file went", 1, PluginDataFiles.file(app, s.id, state(s).current.single()).parentFile!!.list()!!.size)
    }

    @Test
    fun aStoppedSetupLeavesNothing() {
        val s = plugin(luaSetup.replace("log(\"loaded \" .. n)", "while true do sleep(0.1) end"))
        publish(s, words)
        runBlocking(Dispatchers.IO) {
            assertTrue(part(s, SetupRun.FILES))
            val job = launch { part(s, SetupRun.CODE) }
            repeat(100) { if (PluginDataFiles.step(app, s.id)?.text != "Reading words") delay(100) }
            assertEquals(SetupStep("Reading words", 1.0, 2.0), PluginDataFiles.step(app, s.id))
            job.cancelAndJoin()
        }
        assertFalse(PluginDataFiles.building(app, s.id).exists())
        assertNull("that is no failure", state(s).failed)
        assertTrue(scripts.notSetUp(s))
        assertEquals("the file stays, for the next try", emptyList<DataFile>(), PluginDataFiles.missing(app, s.id, state(s).wanted))
    }

    @Test
    fun aFileThatIsntTheListsIsRefused() {
        val s = plugin()
        publish(s, words, hash = "a".repeat(64))
        assertFalse(setUp(s))
        assertEquals("words.json doesn't match the plugin list", state(s).failed?.text)
        assertEquals("nothing of it stays", 0L, PluginDataFiles.bytes(app, s.id))
        assertTrue(scripts.notSetUp(s))
    }

    /** A run that is on reads the database it opened to its end, whatever takes its place. */
    @Test
    fun aRunGoesOnWithTheDataItOpened() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        fun open() = RunDb(app, s.id, { true }, { 20_000 }, RunData(PluginDataFiles.database(app, s.id), writes = false))
        fun RunDb.count() = query("SELECT count(*) AS n FROM data.words", emptyList(), pad = false).single()["n"]
        val before = open()
        try {
            assertEquals(2L, before.count())
            publish(s, """[{"id":7}]""")
            assertTrue(setUp(s))
            assertEquals(2L, before.count())
        } finally {
            before.close()
        }
        val after = open()
        try {
            assertEquals(1L, after.count())
        } finally {
            after.close()
        }
    }

    @Test
    fun clearDataMakesItDueAndUndoPutsItBack() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        assertTrue(PluginData.size(app, s).files > 0)
        val kept = PluginData.clear(app, s)
        assertEquals("its data files", kept.what)
        assertTrue(scripts.notSetUp(s))
        assertEquals("which files it has is still known", listOf("words.json"), state(s).wanted.map { it.name })
        assertFails("no such table", run(s, count))
        PluginData.restore(app, s, kept)
        assertFalse(scripts.notSetUp(s))
        assertGives("2", run(s, count))
        scripts.delete(s.id)
        assertEquals(0L, PluginDataFiles.bytes(app, s.id))
    }

    /** A setup that an earlier version of the plugin was cleared under counts for nothing. */
    @Test
    fun clearingWhileASetupGoesOnEndsIt() {
        val s = plugin(luaSetup.replace("log(\"loaded \" .. n)", "sleep(2)"))
        publish(s, words)
        runBlocking(Dispatchers.IO) {
            assertTrue(part(s, SetupRun.FILES))
            val job = launch { assertFalse(part(s, SetupRun.CODE)) }
            repeat(100) { if (PluginDataFiles.step(app, s.id)?.text != "Reading words") delay(50) }
            PluginDataFiles.clear(app, s.id, keepWanted = true)
            job.join()
        }
        assertTrue(scripts.notSetUp(s))
        assertFalse(PluginDataFiles.database(app, s.id).exists())
    }

    /** SQLite's own list of tables is SQLite's to keep, in a setup too. */
    @Test
    fun aSetupCantChangeTheListOfTables() {
        val s = plugin("-- @setup\ndb.exec(\"INSERT INTO data.sqlite_master VALUES ('table', 'x', 'x', 0, 'x')\")")
        assertFalse(setUp(s))
        assertTrue("${state(s).failed}", "may not be modified" in state(s).failed?.text.orEmpty())
        assertTrue(scripts.notSetUp(s))
    }

    /** Without an @setup line the files are downloaded, and nothing runs. */
    @Test
    fun dataFilesAlone() {
        val s = plugin("-- @data tips.json\nerror(\"it ran\")")
        publish(s, """["one"]""", name = "tips.json")
        assertTrue(scripts.notSetUp(s))
        assertTrue("${state(s).failed}", setUp(s))
        assertGives("one", run(s, """return json.decode(db.read("tips.json"))[1]"""))
    }

    /** A setup without data files makes its tables itself. */
    @Test
    fun aSetupAlone() {
        val s = plugin("-- @setup\nif event then db.exec(\"CREATE TABLE data.words AS SELECT 1 AS id\") end")
        assertTrue(scripts.notSetUp(s))
        assertTrue("${state(s).failed}", setUp(s))
        assertGives("1", run(s, count))
    }

    /** Many rows, more than one transaction has, in lines. */
    @Test
    fun aLargeFile() {
        val s = plugin(luaSetup.replace("words.json", "words.jsonl"))
        val text = buildString { repeat(60_000) { append("{\"id\":").append(it).append(",\"word\":\"word ").append(it).append("\",\"more\":{\"n\":[1,2,3]}}\n") } }
        publish(s, text, name = "words.jsonl")
        assertTrue("${state(s).failed}", setUp(s))
        assertGives("60000", run(s, count))
        assertGives("""{"n":[1,2,3]}""", run(s, """return db.query("SELECT more FROM data.words WHERE word = ?", { "word 59999" })[1].more"""))
    }

    private companion object {
        const val PREFIX = "setuprun-"
    }
}
