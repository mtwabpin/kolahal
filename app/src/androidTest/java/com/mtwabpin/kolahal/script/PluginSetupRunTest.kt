// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.waitUntil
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
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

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
        PluginDataFiles.reader = { from, _ -> PluginDataFiles.Reply(web.getValue(from).inputStream(), 0) }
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
        assertEquals("words.json doesn't match the plugin list\nUpdate the plugin, or check your internet connection", state(s).failed?.text)
        assertEquals("nothing of it stays", 0L, PluginDataFiles.bytes(app, s.id).all)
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
        assertEquals(0L, PluginDataFiles.bytes(app, s.id).all)
    }

    /** Download again: each file comes once more and the data is made anew, while what the plugin saved itself stays. */
    @Test
    fun downloadAgainGetsEveryFileAnewAndKeepsWhatItSaved() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        run(s, """db.exec("CREATE TABLE mine (a)") db.exec("INSERT INTO mine VALUES (5)")""").getOrThrow()
        val file = PluginDataFiles.file(app, s.id, state(s).current.single())
        file.setLastModified(1_000_000)
        var asked = 0
        PluginDataFiles.reader.let { web -> PluginDataFiles.reader = { from, at -> asked++; web!!(from, at) } }
        assertTrue("nothing is due", setUp(s))
        assertEquals(0, asked)
        PluginDataFiles.again(app, s.id, on = true)
        assertFalse("its runs go on", scripts.notSetUp(s))
        assertGives("2", run(s, count))
        assertTrue("${state(s).failed}", setUp(s))
        assertEquals(1, asked)
        assertTrue(file.lastModified() > 1_000_000)
        assertNull("that was it", state(s).again)
        assertFalse(PluginSetup.due(s.parsed, state(s)))
        assertGives("2", run(s, count))
        assertGives("5", run(s, """return tostring(db.query("SELECT a FROM mine")[1].a)"""))
    }

    /**
     * In 1.28.0 and 1.29.0 the data of an update waited for a network that isn't metered, and that wait outlives an update of Kolahal.
     * The next start of Kolahal starts it on any network. Nobody answers at its address.
     */
    @Test
    fun oneThatWaitsForAFreeNetworkIsStartedAnew() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        PluginDataFiles.want(app, s.id, listOf(DataFile("words.json", 12_000_000, "a".repeat(64), "https://127.0.0.1:1/words.json")))
        val wm = WorkManager.getInstance(app)
        val queue = "script-${s.id}-setup"
        fun networks() = wm.getWorkInfosForUniqueWork(queue).get().map { it.constraints.requiredNetworkType }
        val free = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val old = OneTimeWorkRequestBuilder<ScriptWorker>().setConstraints(free).setInitialDelay(1, TimeUnit.DAYS).build()
        wm.enqueueUniqueWork(queue, ExistingWorkPolicy.REPLACE, old).result.get()
        assertEquals(listOf(NetworkType.UNMETERED), networks())
        try {
            ScriptScheduler.sync(app, s)
            waitUntil("it waits on", 20_000) { NetworkType.UNMETERED !in networks() }
            assertTrue("${networks()}", NetworkType.CONNECTED in networks())
        } finally {
            PluginSetups.cancel(app, s.id).result.get()
        }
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

    /** The plugin's own database and `data` apart: a run in the middle of a transaction and a setup don't wait for each other. */
    @Test
    fun aRunThatWritesDoesntHoldUpASetup() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        val normal = db(s)
        val setup = setupDb(s)
        try {
            normal.exec("CREATE TABLE mine (a)", emptyList(), pad = false)
            normal.begin()
            normal.exec("INSERT INTO mine VALUES (1)", emptyList(), pad = false)
            val began = System.nanoTime()
            setup.exec("CREATE TABLE data.words (id INTEGER PRIMARY KEY, word)", emptyList(), pad = false)
            assertEquals(2L, setup.load("INSERT INTO data.words VALUES (?, ?)", 2) { take ->
                take(listOf(1L, "a"))
                take(listOf(2L, "b"))
                2
            })
            setup.exec("CREATE INDEX data.by_word ON words (word)", emptyList(), pad = false)
            assertTrue("it waited", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 2_000)
            normal.commit()
            // One that reads the plugin's own tables finds them, though the connection before had none.
            setup.exec("INSERT INTO data.words SELECT a + 10, 'mine' FROM mine", emptyList(), pad = false)
            setup.exec("DELETE FROM data.words WHERE id IN mine", emptyList(), pad = false)
            assertEquals("2 11", setup.query("SELECT group_concat(id, ' ') AS ids FROM (SELECT id FROM data.words ORDER BY id)", emptyList(), pad = false).single()["ids"])
            setup.exec("INSERT INTO mine VALUES (2)", emptyList(), pad = false)
        } finally {
            setup.close()
            normal.close()
            PluginDataFiles.dropBuilding(app, s.id)
        }
        assertGives("2", run(s, """return tostring(db.query("SELECT count(*) AS n FROM mine")[1].n)"""))
        assertGives("2", run(s, count))
    }

    /** Somebody reads the plugin's database for longer than Android waits by itself: the commit waits, and nothing fails. */
    @Test
    fun aSlowReaderOnlyDelaysAWrite() {
        val s = plugin()
        val writes = db(s)
        try {
            writes.exec("CREATE TABLE mine (a)", emptyList(), pad = false)
            val reads = PluginDb.open(PluginDb.file(app, s.id), readOnly = true)
            // Android begins no transaction that only reads on every version. SQLite does so for a savepoint.
            reads.execSQL("SAVEPOINT slow")
            reads.rawQuery("SELECT count(*) FROM mine", null).use { it.moveToFirst() }
            val end = thread {
                Thread.sleep(4_000)
                reads.execSQL("RELEASE slow")
                reads.close()
            }
            val began = System.nanoTime()
            writes.exec("INSERT INTO mine VALUES (1)", emptyList(), pad = false)
            assertTrue("it didn't wait", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) > 2_500)
            end.join()
            assertEquals(1L, writes.query("SELECT count(*) AS n FROM mine", emptyList(), pad = false).single()["n"])
        } finally {
            writes.close()
        }
    }

    private fun db(s: Script) = RunDb(app, s.id, { true }, { 20_000 }, RunData(PluginDataFiles.database(app, s.id), writes = false))
    private fun setupDb(s: Script) = RunDb(app, s.id, { true }, { 20_000 }, RunData(PluginDataFiles.building(app, s.id), writes = true))

    /** A run's process ended while it changed the database: a page can read it all the same, as it was before that change. */
    @Test
    fun aJournalLeftBehindKeepsNobodyFromReading() {
        val s = plugin()
        db(s).run {
            exec("CREATE TABLE mine (a, b)", emptyList(), pad = false)
            batch("INSERT INTO mine VALUES (?, ?)", List(2_000) { listOf(1L, "x".repeat(500)) }, pad = false)
            close()
        }
        val file = PluginDb.file(app, s.id)
        val journal = File(file.path + "-journal")
        val left = PluginDb.open(file, "TRUNCATE").use { db ->
            // With so little memory, a part of the change is in the file before its end.
            db.rawQuery("PRAGMA cache_size = 5", null).use { it.moveToFirst() }
            db.beginTransactionNonExclusive()
            db.execSQL("UPDATE mine SET a = 2, b = b || 'y'")
            val copies = file.readBytes() to journal.readBytes()
            db.endTransaction()
            copies
        }
        file.writeBytes(left.first)
        journal.writeBytes(left.second)
        val plain = runCatching { PluginDb.open(file, readOnly = true).use { db -> db.rawQuery("SELECT sum(a) FROM mine", null).use { it.moveToFirst() } } }
        assertTrue("the test left no journal: $plain", plain.isFailure)
        for (data in listOf(RunData(PluginDataFiles.database(app, s.id), writes = false), null)) {
            file.writeBytes(left.first)
            journal.writeBytes(left.second)
            val page = RunDb(app, s.id, { true }, { 20_000 }, data, readOnly = true)
            try {
                assertEquals(2_000L, page.query("SELECT sum(a) AS n FROM mine", emptyList(), pad = false).single()["n"])
                assertFalse("a page leaves the journal as it is", RunDb.isWal(file))
            } finally {
                page.close()
            }
        }
    }

    /** A statement that would go on for ever ends with the setup that is canceled. */
    @Test
    fun cancelStopsALongStatement() {
        val s = plugin(luaSetup.replace("log(\"loaded \" .. n)", "setup.step(\"Counting\")\ndb.exec([[$ENDLESS]])"))
        publish(s, words)
        runBlocking(Dispatchers.IO) {
            assertTrue(part(s, SetupRun.FILES))
            val job = launch { part(s, SetupRun.CODE) }
            repeat(100) { if (PluginDataFiles.step(app, s.id)?.text != "Counting") delay(100) }
            delay(500)
            assertEquals("Counting", PluginDataFiles.step(app, s.id)?.text)
            val began = System.nanoTime()
            job.cancelAndJoin()
            assertTrue("it went on", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 5_000)
        }
        assertNull("that is no failure", state(s).failed)
        assertFalse(PluginDataFiles.building(app, s.id).exists())
    }

    /** While a statement of a setup sorts a table, it may use more memory than the plugin's code may. */
    @Test
    fun aSetupsStatementMayUseMoreMemory() {
        val s = plugin()
        val host = HostApi(app, s.name, s.id, notifyEnabled = false, dataNames = s.parsed.data, setup = SetupSteps {})
        PluginDataFiles.begin(app, s.id)
        val used = AtomicLong()
        val before = LogRepository.get(app).maxId()
        fun said() = LogRepository.get(app).recent(50).filter { it.id > before && it.source == s.name }.map { it.text }
        try {
            RunWatchdog(host, 60_000, 128, heap = used::get).use {
                val statement = thread { runCatching { host.dbExec(ENDLESS, null, pad = false) } }
                waitUntil("the statement goes on") { host.fillsData }
                used.set(300L * 1024 * 1024)
                Thread.sleep(500)
                assertEquals(emptyList<String>(), said())
                host.stopStatement()
                statement.join()
                waitUntil("nothing said once it has ended") { said().isNotEmpty() }
            }
            assertEquals(listOf("${s.name}: used over 128 MB, killed plugin process"), said())
        } finally {
            host.finish()
            LogRepository.get(app).recent(50).filter { it.id > before && it.source == s.name }.forEach { LogRepository.get(app).delete(it.id) }
        }
    }

    /** Android's own SQLite sorts outside of what QuickJS limits, so a setup in JavaScript is watched while a statement goes on. */
    @Test
    fun aSetupWithoutALimitOfItsOwnIsWatchedDuringAStatement() {
        val s = plugin(jsSetup, ScriptLang.JS)
        val host = HostApi(app, s.name, s.id, notifyEnabled = false, dataNames = s.parsed.data, setup = SetupSteps {})
        PluginDataFiles.begin(app, s.id)
        val used = AtomicLong()
        val before = LogRepository.get(app).maxId()
        fun said() = LogRepository.get(app).recent(50).filter { it.id > before && it.source == s.name }.map { it.text }
        try {
            RunWatchdog(host, 60_000, null, heap = used::get).use {
                used.set(600L * 1024 * 1024)
                Thread.sleep(500)
                assertEquals("its own code has another limit", emptyList<String>(), said())
                val statement = thread { runCatching { host.dbExec(ENDLESS, null, pad = false) } }
                waitUntil("nothing said") { said().isNotEmpty() }
                host.stopStatement()
                statement.join()
            }
            assertEquals(listOf("${s.name}: used over 512 MB, killed plugin process"), said())
        } finally {
            host.finish()
            LogRepository.get(app).recent(50).filter { it.id > before && it.source == s.name }.forEach { LogRepository.get(app).delete(it.id) }
        }
    }

    /** Undo of an update whose setup has ended: the data from before is back, and nothing is due. */
    @Test
    fun undoOfAnUpdateBringsTheOldDataBack() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        val was = state(s)
        val old = PluginDataFiles.keepOld(app, s.id)!!
        publish(s, """[{"id":7}]""")
        assertTrue(setUp(s))
        assertGives("1", run(s, count))
        val database = PluginDataFiles.database(app, s.id)
        assertEquals("the phone counts only what is in use", database.length() + 10, PluginDataFiles.bytes(app, s.id).all)

        assertTrue(PluginDataFiles.putOld(app, s.id, old))
        assertEquals(was, state(s))
        assertFalse(PluginSetup.due(s.parsed, state(s)))
        assertGives("2", run(s, count))
        assertGives(words, run(s, """return db.read("words.json")"""))
        assertFalse("only once", PluginDataFiles.putOld(app, s.id, old))
        assertGives("2", run(s, count))
    }

    /** Undo while the newer version's setup waits or goes on: the data is still in use, and that setup counts for nothing. */
    @Test
    fun undoBeforeTheSetupEndedLeavesTheDataInUse() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        val was = state(s)
        val old = PluginDataFiles.keepOld(app, s.id)!!
        publish(s, """[{"id":7}]""")
        val newer = state(s)
        val stamp = PluginSetup.stamp(s.parsed, newer)
        val setup = PluginDataFiles.begin(app, s.id)
        assertTrue(PluginDataFiles.putOld(app, s.id, old))
        assertTrue("it ended all the same", runCatching { PluginDataFiles.finish(app, s.id, setup, stamp, newer.wanted) }.isFailure)
        assertFalse(PluginDataFiles.failed(app, s.id, setup, stamp, "no"))
        assertEquals(was, state(s))
        assertGives("2", run(s, count))
    }

    /** Two updates in a row: Undo is of the second, also when the first one's setup never ended. */
    @Test
    fun undoIsOfTheLastUpdate() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        val first = PluginDataFiles.keepOld(app, s.id)!!
        publish(s, """[{"id":7}]""")
        val between = state(s)
        val second = PluginDataFiles.keepOld(app, s.id)!!
        publish(s, """[{"id":7},{"id":8},{"id":9}]""")
        assertTrue(setUp(s))
        assertGives("3", run(s, count))
        assertFalse(PluginDataFiles.putOld(app, s.id, first))
        assertTrue(PluginDataFiles.putOld(app, s.id, second))
        assertEquals(between, state(s))
        assertTrue("the first update's is due", PluginSetup.due(s.parsed, state(s)))
        assertGives("2", run(s, count))
        assertTrue(setUp(s))
        assertGives("1", run(s, count))
    }

    /** What you cleared doesn't come back half: then the older version is set up again. */
    @Test
    fun undoAfterClearDataSetsUpAgain() {
        val s = plugin()
        assertNull("it was never set up", PluginDataFiles.keepOld(app, s.id))
        publish(s, words)
        assertTrue(setUp(s))
        val old = PluginDataFiles.keepOld(app, s.id)!!
        PluginDataFiles.clear(app, s.id, keepWanted = true)
        assertFalse(PluginDataFiles.putOld(app, s.id, old))
        assertTrue(scripts.notSetUp(s))
    }

    /** A setup that was cleared under says nothing of the one after it. */
    @Test
    fun onlyTheSetupThatGoesOnCanFail() {
        val s = plugin()
        publish(s, words)
        val stamp = PluginSetup.stamp(s.parsed, state(s))
        val first = PluginDataFiles.begin(app, s.id)
        val second = PluginDataFiles.begin(app, s.id)
        PluginDataFiles.building(app, s.id).writeText("x")
        assertFalse(PluginDataFiles.failed(app, s.id, first, stamp, "no"))
        assertNull(state(s).failed)
        assertTrue("what the other builds stays", PluginDataFiles.building(app, s.id).exists())
        assertTrue(PluginDataFiles.failed(app, s.id, second, stamp, "no"))
        assertEquals("no", state(s).failed?.text)
        assertFalse(PluginDataFiles.building(app, s.id).exists())
    }

    /** A process that ends during a download says nothing of the plugin's code. */
    @Test
    fun aDownloadIsNoSetupThatDies() {
        val s = plugin()
        publish(s, words)
        val read = PluginDataFiles.reader!!
        var during: SetupState? = null
        PluginDataFiles.reader = { url, from -> during = state(s); read(url, from) }
        assertTrue(setUp(s))
        assertNull(during!!.failed)
    }

    /** The list hasn't the version any more whose file was wrong: it isn't downloaded again and again. */
    @Test
    fun aWrongFileThatLeftTheListIsntDownloadedAgain() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        assertTrue("nothing is wrong", PluginSetups.renewed(app, s))
        publish(s, words, hash = "a".repeat(64))
        assertFalse(setUp(s))
        val at = state(s).failed!!.at
        Thread.sleep(20)
        assertFalse(PluginSetups.renewed(app, s))
        assertTrue("it waits again", state(s).failed!!.at > at)
        assertTrue(PluginSetup.mismatched(s.parsed, state(s)))
    }

    /** A setup whose process ended in the middle: what it left counts as a failure, and after three the next is a day later. */
    @Test
    fun aSetupThatDiedHasFailed() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        publish(s, """[{"id":1}]""")
        val stamp = PluginSetup.stamp(s.parsed, state(s))
        val later = System.currentTimeMillis() + 24 * 60 * 60_000L
        repeat(PluginSetup.DEATHS) { n ->
            assertTrue("after $n", PluginSetup.byItself(s.parsed, state(s), later))
            // As SetupRun begins, and nothing after it.
            PluginDataFiles.begin(app, s.id)
            PluginDataFiles.began(app, s.id, stamp)
            assertEquals(PluginSetup.DIED, state(s).failed?.text)
            assertFalse("not again at once", PluginSetup.byItself(s.parsed, state(s), System.currentTimeMillis()))
        }
        // It was a little less than a day for the last one.
        assertFalse(PluginSetup.byItself(s.parsed, state(s), later))
        assertTrue(PluginSetup.byItself(s.parsed, state(s), later + 60 * 60_000L))
        assertTrue(PluginSetup.toSay(s.parsed, state(s)))
        assertTrue(PluginDataFiles.say(app, s.id, stamp))
        assertFalse("once", PluginDataFiles.say(app, s.id, stamp))
        PluginDataFiles.began(app, s.id, stamp)
        assertFalse("nor after the next", PluginSetup.toSay(s.parsed, state(s)))
        assertGives("2", run(s, count))
        // You start one, and Android stops it: what was before doesn't count any more.
        runBlocking(Dispatchers.IO) {
            assertTrue(part(s, SetupRun.FILES))
            assertEquals(0, state(s).failed?.deaths)
        }
        // One that you start begins anew.
        assertTrue("${state(s).failed}", setUp(s))
        assertNull(state(s).failed)
        assertGives("1", run(s, count))
    }

    @Test
    fun aLostFileIsDownloadedAgain() {
        val s = plugin()
        publish(s, words)
        assertTrue(setUp(s))
        PluginDataFiles.file(app, s.id, state(s).current.single()).delete()
        assertTrue(PluginSetup.due(s.parsed, state(s)))
        assertGives("2", run(s, count))
        assertTrue("${state(s).failed}", setUp(s))
        assertFalse(PluginSetup.due(s.parsed, state(s)))
        assertGives(words, run(s, """return db.read("words.json")"""))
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

        /** Counts for ever, which SQLite can stop, and writes nothing meanwhile. */
        const val ENDLESS = "CREATE TABLE data.n AS WITH RECURSIVE c(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM c) SELECT count(*) AS n FROM c"
    }
}
