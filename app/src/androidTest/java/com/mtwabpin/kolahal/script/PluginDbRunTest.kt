// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * `db.*` from both languages against Android's SQLite: values in and out, the limits, transactions, several runs, and what
 * home does with the file meanwhile. And the calls that send files, to a server on this phone. What a plugin may not
 * write is tried without a phone (SqlCheckTest); here, that the engines reach that check.
 */
@RunWith(AndroidJUnit4::class)
class PluginDbRunTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(app)
    private val base = File(app.cacheDir, "pdb-test")
    private val runFiles = File(app.cacheDir, "plugin-files")

    @Before
    fun setUp() {
        base.deleteRecursively()
        base.mkdirs()
    }

    @After
    fun tearDown() {
        scripts.all().filter { it.name.startsWith(PREFIX) }.forEach { scripts.delete(it.id) }
        base.deleteRecursively()
    }

    private fun plugin(lang: ScriptLang = ScriptLang.LUA, name: String = PREFIX + lang.ext): Script {
        scripts.byName(name)?.let { scripts.delete(it.id) }
        val comment = if (lang == ScriptLang.LUA) "--" else "//"
        val script = scripts.create(name, lang, "$comment @uses backup, internet\nhttp.get")
        scripts.setAccess(script.id, "backup", true)
        return scripts.byId(script.id)!!
    }

    private fun run(script: Script, code: String, timeoutMs: Long = 20_000): Result<String?> {
        val host = HostApi(app, script.name, script.id, notifyEnabled = false, interactive = true, grants = script.grants)
        return try {
            runCatching { runBlocking { ScriptEngine.forLang(script.lang).run(code.trimIndent(), script.name, host, timeoutMs, false) } }
        } finally {
            host.finish()
        }
    }

    private fun both(lua: String, js: String, block: (Script, String) -> Unit) {
        block(plugin(ScriptLang.LUA), lua)
        block(plugin(ScriptLang.JS), js)
    }

    private fun assertGives(expected: String, result: Result<String?>) =
        assertEquals(expected, result.getOrElse { throw AssertionError("it failed", it) })

    private fun assertFails(expected: String, result: Result<String?>) {
        val message = result.exceptionOrNull()?.message
        assertTrue("expected \"$expected\", got ${result.getOrNull()} / $message", expected in message.orEmpty())
    }

    private fun file(script: Script) = PluginDb.file(app, script.id)

    // ---- values ----------------------------------------------------------------------------

    @Test
    fun valuesComeBackAsTheyWent() = both(
        """
        db.exec("CREATE TABLE t (id INTEGER PRIMARY KEY, a, b, c, d, e)")
        local r = db.exec("INSERT INTO t (a, b, c, d, e) VALUES (?, ?, ?, ?, ?)", { "é日🙂", nil, 71.5, true, nil })
        local row = db.query("SELECT * FROM t WHERE id = ?", { r.id })[1]
        return table.concat({ r.changes, r.id, row.a, tostring(row.b), row.c, row.d, tostring(row.e) }, "|")
        """,
        """
        db.exec("CREATE TABLE t (id INTEGER PRIMARY KEY, a, b, c, d, e)");
        const r = db.exec("INSERT INTO t (a, b, c, d, e) VALUES (?, ?, ?, ?, ?)", ["é日🙂", null, 71.5, true, undefined]);
        const row = db.query("SELECT * FROM t WHERE id = ?", [r.id])[0];
        return [r.changes, r.id, row.a, row.b === null ? "nil" : "?", row.c, row.d, row.e === null ? "nil" : "?"].join("|");
        """,
    ) { script, code -> assertGives("1|1|é日🙂|nil|71.5|1|nil", run(script, code)) }

    /** A whole number is stored as whole: 3, not 3.0. */
    @Test
    fun wholeNumbersStayWhole() = both(
        """return db.query("SELECT typeof(?) AS a, typeof(?) AS b, CAST(? AS TEXT) AS c", { 3, 3.5, 3.0 })[1].c""",
        """const r = db.query("SELECT typeof(?) AS a, typeof(?) AS b, CAST(? AS TEXT) AS c", [3, 3.5, 3.0])[0]; return r.c;""",
    ) { script, code -> assertGives("3", run(script, code)) }

    @Test
    fun aNumberOver2To53() {
        val lua = plugin()
        assertGives(
            "9223372036854775807",
            run(lua, """return string.format("%d", db.query("SELECT ? AS n", { math.maxinteger })[1].n)"""),
        )
        val js = plugin(ScriptLang.JS)
        assertFails("n has a number too large for JavaScript", run(js, "db.query('SELECT 9223372036854775807 AS n')"))
        assertGives("9223372036854775807", run(js, "return db.query('SELECT CAST(9223372036854775807 AS TEXT) AS n')[0].n"))
    }

    @Test
    fun wrongCallsSayWhatToDo() {
        val lua = plugin()
        assertFails("Mark each value with a plain ?", run(lua, "db.query('SELECT :a', { 1 })"))
        assertFails("The SQL has 1 ?, and got 2 values", run(lua, "db.query('SELECT ?', { 1, 2 })"))
        assertFails("a list, not a table with names", run(lua, "db.query('SELECT ?', { a = 1 })"))
        assertFails("Use db.query for this statement", run(lua, "db.exec('SELECT 1')"))
        assertFails("Use db.exec for this one", run(lua, "db.query('CREATE TABLE a (b)')"))
        assertFails("no such table: a", run(lua, "db.query('SELECT * FROM a')"))
        assertFalse("reading made no database", file(lua).exists())
        val js = plugin(ScriptLang.JS)
        assertFails("takes its values as a list", run(js, "db.query('SELECT ?', { a: 1 })"))
        assertFails("The SQL has 2 ? marks, and got 1 value", run(js, "db.query('SELECT ?, ?', [1])"))
    }

    // ---- what it can't reach ---------------------------------------------------------------

    @Test
    fun noOtherFileIsInReach() {
        val other = app.getDatabasePath("kolahal.db").path
        for (lang in ScriptLang.entries) {
            val script = plugin(lang)
            assertGives("1", run(script, "db.exec('CREATE TABLE t (a)'); return '1'"))
            for (sql in listOf(
                "ATTACH '$other' AS k", "SELECT 1; ATTACH '$other' AS k", "/**/ATTACH '$other' AS k", "VACUUM INTO '${base.path}/x.db'",
                "PRAGMA writable_schema = ON", "SELECT _DELETE_FILE('$other')", "SELECT load_extension('x')",
            )) for (call in listOf("query", "exec")) {
                assertFails(if (';' in sql) "One statement a call" else "can't be used here", run(script, "db.$call(\"$sql\")"))
            }
            PluginDb.open(file(script)).use { db ->
                val names = db.rawQuery("PRAGMA database_list", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(1)) } }
                assertEquals(emptyList<String>(), names - setOf("main", "temp"))
                // No table of Android's own.
                assertEquals(1L, db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst(); it.getLong(0) })
            }
        }
        assertEquals(emptyList<String>(), base.list().orEmpty().toList())
    }

    @Test
    fun eachPluginHasItsOwn() {
        val one = plugin(name = PREFIX + "one")
        val two = plugin(name = PREFIX + "two")
        assertGives("1", run(one, "db.exec('CREATE TABLE t (a)') return 1"))
        assertFails("no such table: t", run(two, "db.query('SELECT * FROM t')"))
    }

    // ---- limits ----------------------------------------------------------------------------

    private val numbers = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < %d) SELECT %s FROM n"

    @Test
    fun rowsHaveALimit() {
        val lua = plugin()
        assertGives("10000", run(lua, "return #db.query('${numbers.format(10_000, "i")}')"))
        assertFails("Over 10,000 rows\nAdd LIMIT", run(lua, "return #db.query('${numbers.format(10_001, "i")}')"))
        // About 5 MB, more than Android's own window, and about 20 MB.
        assertGives("50", run(lua, "return #db.query('${numbers.format(50, "hex(randomblob(50000)) AS h")}')"))
        assertFails("The rows are over 8 MB", run(lua, "return #db.query('${numbers.format(200, "hex(randomblob(50000)) AS h")}')"))
        assertFails("A row is over 8 MB", run(lua, "return #db.query('SELECT hex(randomblob(5000000)) AS h')"))
        assertFails("is a blob, not text", run(lua, "return #db.query(\"SELECT x'00ff' AS h\")"))
        assertFails("Two columns are named a", run(lua, "return #db.query('SELECT 1 AS a, 2 AS a')"))
    }

    @Test
    fun aFullDatabaseSaysSoAndStaysSound() {
        val lua = plugin()
        assertFails(
            "The database is full (64 MB)",
            run(lua, "db.exec('CREATE TABLE t (a)') for i = 1, 100 do db.exec('INSERT INTO t VALUES (randomblob(1000000))') end", 60_000),
        )
        // What was there before the last row is, and there is room again after a delete.
        assertGives("true", run(lua, "return tostring(db.query('SELECT count(*) AS n FROM t')[1].n > 40)", 60_000))
        assertGives("ok", run(lua, "db.exec('DELETE FROM t') db.exec('INSERT INTO t VALUES (1)') return 'ok'", 60_000))
    }

    /** A statement without an end is stopped with the run, and the process lives on. */
    @Test
    fun aStatementEndsWithTheRunsTime() {
        for (lang in ScriptLang.entries) {
            val script = plugin(lang)
            val sql = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n) SELECT count(*) AS c FROM n"
            val began = System.nanoTime()
            assertNotNull(run(script, "db.query('$sql')", 1_500).exceptionOrNull())
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 10_000)
            // Nothing holds the database.
            assertFalse(DbGate.wanted(app, script.id))
            assertNotNull(DbGate.alone(app, script.id, 3_000) { true })
        }
    }

    /** The same in the middle of a batch, where one row alone never ends. Nothing of it stays. */
    @Test
    fun aBatchEndsWithTheRunsTime() {
        val script = plugin()
        assertGives("ok", run(script, "db.exec('CREATE TABLE t (a)') db.exec('INSERT INTO t VALUES (1)') return 'ok'"))
        val sql = "UPDATE t SET a = ? + (WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n) SELECT count(*) FROM n)"
        assertNotNull(run(script, "db.batch('$sql', { { 1 } })", 1_500).exceptionOrNull())
        assertNotNull(DbGate.alone(app, script.id, 3_000) { true })
        assertGives("1", run(script, "return db.query('SELECT a FROM t')[1].a"))
    }

    /** A batch counts the rows that its own statement changed, not those of a trigger. Ten thousand don't take long. */
    @Test
    fun aBatchCountsItsRows() {
        val began = System.nanoTime()
        assertGives("10000 20000 1", run(plugin(), """
            db.exec("CREATE TABLE t (a)")
            db.exec("CREATE TABLE log (a)")
            db.exec("CREATE TRIGGER tr AFTER INSERT ON t BEGIN INSERT INTO log VALUES (new.a); INSERT INTO log VALUES (new.a); END")
            local rows = {}
            for i = 1, 10000 do rows[i] = { i } end
            local n = db.batch("INSERT INTO t VALUES (?)", rows)
            local logged = db.query("SELECT count(*) AS n FROM log")[1].n
            return n .. " " .. logged .. " " .. db.batch("DELETE FROM t WHERE a = ?", { { 5 }, { -1 } })
        """, 60_000))
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 15_000)
    }

    // ---- transactions ----------------------------------------------------------------------

    @Test
    fun aTransactionIsWholeOrNotThere() = both(
        """
        db.exec("CREATE TABLE t (a UNIQUE)")
        local got = db.transaction(function() db.exec("INSERT INTO t VALUES (1)") return "x" end)
        local ok, why = pcall(db.transaction, function() db.exec("INSERT INTO t VALUES (2)") error("no", 0) end)
        local nested = pcall(db.transaction, function() db.transaction(function() end) end)
        local batch = pcall(db.batch, "INSERT INTO t VALUES (?)", { { 3 }, { 4 }, { 1 } })
        local n = db.batch("INSERT INTO t VALUES (?)", { { 5 }, { 6 } })
        return got .. tostring(ok) .. why .. tostring(nested) .. tostring(batch) .. n .. " " .. db.query("SELECT count(*) AS n FROM t")[1].n
        """,
        """
        db.exec("CREATE TABLE t (a UNIQUE)");
        const fails = (f) => { try { f(); return "true"; } catch (e) { return "false"; } };
        let why = "";
        const got = db.transaction(() => { db.exec("INSERT INTO t VALUES (1)"); return "x"; });
        const ok = fails(() => { try { db.transaction(() => { db.exec("INSERT INTO t VALUES (2)"); throw new Error("no"); }); } catch (e) { why = e.message; throw e; } });
        const nested = fails(() => db.transaction(() => { db.transaction(() => {}); }));
        const batch = fails(() => db.batch("INSERT INTO t VALUES (?)", [[3], [4], [1]]));
        const n = db.batch("INSERT INTO t VALUES (?)", [[5], [6]]);
        return got + ok + why + nested + batch + n + " " + db.query("SELECT count(*) AS n FROM t")[0].n;
        """,
    ) { script, code -> assertGives("xfalsenofalsefalse2 3", run(script, code)) }

    @Test
    fun anAsyncFunctionIsNoTransaction() {
        val js = plugin(ScriptLang.JS)
        assertFails("not an async one", run(js, "db.exec('CREATE TABLE t (a)'); db.transaction(async () => { db.exec('INSERT INTO t VALUES (1)'); });"))
        assertGives("0", run(js, "return String(db.query('SELECT count(*) AS n FROM t')[0].n)"))
    }

    /** The run ends in the middle: nothing of the transaction stays, and the next run writes at once. */
    @Test
    fun aRunThatEndsInATransactionLeavesNothing() {
        val lua = plugin()
        assertGives("1", run(lua, "db.exec('CREATE TABLE t (a)') return 1"))
        assertNotNull(run(lua, "db.transaction(function() db.exec('INSERT INTO t VALUES (1)') while true do end end)", 1_500).exceptionOrNull())
        assertGives("1", run(lua, "db.exec('INSERT INTO t VALUES (2)') return db.query('SELECT count(*) AS n FROM t')[1].n"))
    }

    /** These wait for every transaction to end, this run's own included. */
    @Test
    fun callsThatNeedTheWholeFileAreRefusedInATransaction() {
        for (call in listOf("db.export(true)", "backup.zip()", "backup.files()", "backup.text()")) {
            val name = call.substringBefore('(')
            assertFails("$name can't be used inside db.transaction", run(plugin(), "db.transaction(function() $call end)"))
            assertFails("$name can't be used inside db.transaction", run(plugin(ScriptLang.JS), "db.transaction(() => { $call; });"))
        }
    }

    @Test
    fun aTableChangesWithItsVersion() {
        val lua = plugin()
        assertGives("0 1 3", run(lua, """
            local before = db.query("PRAGMA user_version")[1].user_version
            db.transaction(function()
              db.exec("CREATE TABLE t (a)")
              db.exec("INSERT INTO t VALUES (1)")
              db.exec("PRAGMA user_version = 3")
            end)
            local one = db.query("SELECT * FROM t")[1]
            db.exec("ALTER TABLE t ADD COLUMN b DEFAULT 7")
            local two = db.query("SELECT * FROM t")[1]
            assert(one.b == nil and two.b == 7)
            return before .. " " .. two.a .. " " .. db.query("PRAGMA user_version")[1].user_version
        """))
    }

    /** Android has several connections to a file. None may go on with the columns from before a change. */
    @Test
    fun everyReadSeesTheTablesAsTheyAre() {
        assertGives("1 2 1 3 2", run(plugin(), """
            local function columns() local n = 0 for _ in pairs(db.query("SELECT * FROM t")[1]) do n = n + 1 end return n end
            db.exec("CREATE TABLE IF NOT EXISTS t (a DEFAULT 1)")
            db.exec("INSERT INTO t (a) VALUES (1)")
            local out = { columns() }
            db.transaction(function() db.exec("ALTER TABLE t ADD COLUMN b DEFAULT 2") out[2] = columns() end)
            pcall(db.transaction, function() db.exec("DROP TABLE t") db.exec("CREATE TABLE t (z)") db.exec("INSERT INTO t VALUES (1)") out[3] = columns() error("undo") end)
            db.exec("ALTER TABLE t ADD COLUMN c DEFAULT 3")
            out[4] = columns()
            db.exec("CREATE TABLE u AS SELECT a, b FROM t")
            db.exec("DROP TABLE t")
            db.exec("ALTER TABLE u RENAME TO t")
            out[5] = columns()
            return table.concat(out, " ")
        """))
    }

    @Test
    fun foreignKeysAreHeldWhenAskedFor() {
        val lua = plugin()
        val tables = "db.exec('CREATE TABLE a (id INTEGER PRIMARY KEY)') db.exec('CREATE TABLE b (a REFERENCES a (id))') "
        assertFails("FOREIGN KEY constraint failed", run(lua, tables + "db.exec('PRAGMA foreign_keys = ON') db.exec('INSERT INTO b VALUES (1)')"))
        assertGives("ok", run(lua, "db.exec('INSERT INTO b VALUES (1)') return 'ok'"))
    }

    @Test
    fun textSearch() {
        assertGives("b", run(plugin(), """
            db.exec("CREATE VIRTUAL TABLE notes USING fts4(title, body)")
            db.batch("INSERT INTO notes VALUES (?, ?)", { { "a", "milk and bread" }, { "b", "water the plants" } })
            return db.query("SELECT title FROM notes WHERE notes MATCH ?", { "plants" })[1].title
        """))
    }

    // ---- several at once -------------------------------------------------------------------

    @Test
    fun twoRunsWriteAtOnce() {
        val lua = plugin()
        assertGives("1", run(lua, "db.exec('CREATE TABLE t (a)') return 1"))
        val results = LinkedBlockingQueue<Result<String?>>()
        val runs = List(2) {
            thread { results += run(lua, "for i = 1, 100 do db.transaction(function() db.exec('INSERT INTO t VALUES (?)', { i }) end) end return 'ok'") }
        }
        runs.forEach { it.join(30_000) }
        assertEquals(listOf("ok", "ok"), results.map { it.getOrThrow() })
        assertGives("200", run(lua, "return db.query('SELECT count(*) AS n FROM t')[1].n"))
    }

    /** Clear waits for the transaction under way, and Undo brings back all that was there, whatever the plugin wrote since. */
    @Test
    fun clearAndUndoWhileARunWrites() {
        val lua = plugin()
        assertGives("1", run(lua, "db.exec('CREATE TABLE t (a)') db.exec('INSERT INTO t VALUES (1)') return 1"))
        val result = AtomicReference<Result<String?>>()
        val writing = thread {
            result.set(run(lua, "db.transaction(function() db.exec('INSERT INTO t VALUES (2)') store.set('in', '1') sleep(1000) end) sleep(1500) return 'ok'"))
        }
        val store = KvStore(app, ScriptRepository.scopeOf(lua.id))
        val until = System.nanoTime() + 10_000_000_000
        while (store.get("in") == null && System.nanoTime() < until) Thread.sleep(20)
        val kept = PluginData.clear(app, lua)
        assertFalse(kept.isEmpty)
        assertFalse(file(lua).exists())
        writing.join(20_000)
        assertGives("ok", result.get())

        assertGives("1", run(lua, "db.exec('CREATE TABLE t (a)') db.exec('INSERT INTO t VALUES (9)') return db.query('SELECT count(*) AS n FROM t')[1].n"))
        PluginData.restore(app, lua, kept)
        assertGives("2 3", run(lua, "local r = db.query('SELECT count(*) AS n, sum(a) AS s FROM t')[1] return r.n .. ' ' .. r.s"))
    }

    @Test
    fun aDeletedPluginLeavesNothing() {
        val lua = plugin()
        assertGives("1", run(lua, "db.exec('CREATE TABLE t (a)') return 1"))
        val folder = file(lua).parentFile!!
        assertTrue(folder.list().orEmpty().any { it.startsWith("${lua.id}.db") })
        scripts.delete(lua.id)
        assertEquals(emptyList<String>(), folder.list().orEmpty().filter { it.startsWith("${lua.id}.db") })
        // A run that is still going makes no new one.
        assertFails("This plugin was deleted", run(lua, "db.exec('CREATE TABLE t (a)')"))
        assertFalse(file(lua).exists())
    }

    // ---- as a file -------------------------------------------------------------------------

    /** A web server on this phone that takes one request a connection and says yes. */
    private class Server : AutoCloseable {
        private val socket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/"
        val bodies = LinkedBlockingQueue<ByteArray>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { c ->
                            val input = BufferedInputStream(c.getInputStream())
                            val head = StringBuilder()
                            while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { check(it >= 0) }.toChar())
                            val length = Regex("(?i)content-length: *(\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                            val body = ByteArray(length)
                            var at = 0
                            while (at < length) at += input.read(body, at, length - at).also { check(it > 0) }
                            bodies += body
                            c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                    }
                }
            }
        }

        fun next(): ByteArray = bodies.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("nothing arrived")
        override fun close() = socket.close()
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = ZipInputStream(bytes.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
    }

    /** Whether [bytes] are a sound database with the 1,000 rows of [FILL]. */
    private fun assertSound(bytes: ByteArray) {
        val file = File(base, "got.db").apply { writeBytes(bytes) }
        assertNull(PluginDb.check(file))
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            assertEquals(1_000L, db.rawQuery("SELECT count(*) FROM t", null).use { it.moveToFirst(); it.getLong(0) })
        }
    }

    @Test
    fun theDatabaseIsSentAsAFileAZipAndBase64() = Server().use { server ->
        both(
            """
            $FILL
            local f = db.export(true)
            assert(http.request{ url = "${server.url}", method = "PUT", file = f }.ok)
            local z = files.zip(true, { f, { name = "a/note.txt", text = "é" } })
            assert(http.request{ url = "${server.url}", method = "PUT", file = z }.ok)
            assert(http.request{ url = "${server.url}", method = "POST", body = { gone = { sha = 0/0 }, content = http.base64(f) } }.ok)
            """,
            """
            $FILL_JS
            const f = db.export(true);
            const sent = async (o) => { if (!(await http.request({ url: "${server.url}", ...o })).ok) throw new Error("not sent"); };
            await sent({ method: "PUT", file: f });
            await sent({ method: "PUT", file: files.zip(true, [f, { name: "a/note.txt", text: "é" }]) });
            await sent({ method: "POST", body: { gone: { sha: 0 / 0 }, content: http.base64(f) } });
            """,
        ) { script, code ->
            run(script, code).getOrThrow()
            val exported = server.next()
            assertSound(exported)
            val zip = unzip(server.next())
            assertEquals(setOf("${script.name}.db", "a/note.txt"), zip.keys)
            assertArrayEquals(exported, zip["${script.name}.db"])
            assertEquals("é", zip.getValue("a/note.txt").toString(Charsets.UTF_8))
            val json = server.next().toString(Charsets.UTF_8)
            assertTrue(json, "\"sha\":null" in json)
            assertArrayEquals(exported, Base64.getDecoder().decode((Json.parse(json) as Map<*, *>)["content"] as String))
            assertEquals("the run's own files are gone", emptyList<String>(), runFiles.list().orEmpty().toList())
        }
    }

    @Test
    fun theBackupHasTheDatabase() = Server().use { server ->
        both(
            """
            $FILL
            local b = backup.zip()
            assert(b.size > 0 and type(b.left) == "table")
            assert(http.request{ url = "${server.url}", method = "PUT", file = b.file }.ok)
            assert(not pcall(backup.files))
            """,
            """
            $FILL_JS
            const b = backup.zip();
            if (!(b.size > 0) || !Array.isArray(b.left)) throw new Error("no size or left");
            if (!(await http.request({ url: "${server.url}", method: "PUT", file: b.file })).ok) throw new Error("not sent");
            """,
        ) { script, code ->
            run(script, code).getOrThrow()
            val zip = unzip(server.next())
            assertTrue("kolahal.json" in zip.keys)
            assertSound(zip.getValue("databases/${script.name}.db"))
        }
        val lua = plugin()
        assertGives(
            "kolahal.json true 0",
            run(lua, """
                $FILL
                local b = backup.files()
                local found = false
                for _, f in ipairs(b.files) do found = found or f.name == "databases/${lua.name}.db" and f.size > 0 end
                local left = 0
                for _, name in ipairs(b.left) do if name == "${lua.name}" then left = left + 1 end end
                return b.files[1].name .. " " .. tostring(found) .. " " .. left
            """),
        )
    }

    // ---- a file from elsewhere -------------------------------------------------------------

    /** A database from a backup is SQL too: what SQLite would run by itself is held to the plugins' rules. */
    @Test
    fun aDatabaseWithForeignSqlIsRefused() {
        fun made(name: String, vararg sql: String) = File(base, "$name.db").also { file ->
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db -> sql.forEach(db::execSQL) }
        }
        val table = "CREATE TABLE t (a)"
        assertNull(PluginDb.check(made("fine", table, "CREATE TRIGGER g AFTER INSERT ON t BEGIN DELETE FROM t WHERE a = 1; END")))
        val bad = "has SQL that plugins can't use"
        assertEquals(bad, PluginDb.check(made("trigger", table, "CREATE TRIGGER g AFTER INSERT ON t BEGIN SELECT zeroblob(1); END")))
        assertEquals(bad, PluginDb.check(made("view", "CREATE VIEW v AS SELECT * FROM pragma_database_list")))
        assertEquals(bad, PluginDb.check(made("check", "CREATE TABLE t (a CHECK (zeroblob(1) <> a))")))
        assertEquals("not a database", PluginDb.check(File(base, "text.db").apply { writeText("hello, this is no database at all") }))
        val cut = made("cut", table, "INSERT INTO t VALUES (randomblob(200000))")
        cut.writeBytes(cut.readBytes().copyOf(20_000))
        assertEquals("damaged", PluginDb.check(cut))
    }

    private companion object {
        const val PREFIX = "pdb-"

        const val FILL = """db.exec("CREATE TABLE IF NOT EXISTS t (a, b)")
            local rows = {}
            for i = 1, 1000 do rows[i] = { i, "row " .. i } end
            db.batch("INSERT INTO t VALUES (?, ?)", rows)"""

        const val FILL_JS = """db.exec("CREATE TABLE IF NOT EXISTS t (a, b)");
            const rows = Array.from({ length: 1000 }, (_, i) => [i + 1, "row " + (i + 1)]);
            db.batch("INSERT INTO t VALUES (?, ?)", rows);"""
    }
}
