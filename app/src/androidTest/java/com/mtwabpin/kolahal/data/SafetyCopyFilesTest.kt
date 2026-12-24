// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.time.LocalDateTime

/**
 * Lab's safety copy on real files ([SafetyCopy]): a database that is copied, damaged on purpose, and filled again from the copy. It
 * is one of the test's own, so Kolahal's, and its copies, are left alone.
 */
@RunWith(AndroidJUnit4::class)
class SafetyCopyFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "safety-test.db"
    private val file = context.getDatabasePath(name)
    private val folder = File(context.noBackupFilesDir, "safety-$name")
    private val opened = ArrayList<Db>()
    private val catalog = ScriptCatalog(context)
    private val day = LocalDateTime.of(2026, 12, 6, 3, 15)
    private val now = System.currentTimeMillis()

    @get:Rule
    val logLines = LogLinesSince()

    @Before
    fun setUp() = clean()

    @After
    fun tearDown() {
        opened.forEach { runCatching { it.close() } }
        clean()
    }

    private fun clean() {
        context.deleteDatabase(name)
        DamagedDb.folder(context).listFiles().orEmpty().filter { it.name.startsWith(name) }.forEach { it.delete() }
        File(context.noBackupFilesDir, "$name.lock").delete()
        folder.deleteRecursively()
        listOf(WEATHER, HN).forEach(catalog::forget)
    }

    private fun open() = Db(context, name).also { opened += it }

    private fun SQLiteDatabase.kv(scope: String, k: String, v: String) =
        execSQL("INSERT INTO kv VALUES (?, ?, ?)", arrayOf<Any>(scope, k, v))

    private fun SQLiteDatabase.plugin(plugin: String, code: String): Long {
        execSQL("INSERT INTO scripts (name, lang, code, interval_min) VALUES (?, 'lua', ?, 30)", arrayOf<Any>(plugin, code))
        return number("SELECT id FROM scripts WHERE name = ?", plugin)
    }

    private fun SQLiteDatabase.run(script: Long, id: String, at: Long) =
        execSQL("INSERT INTO ${PlannedRuns.TABLE} (script, id, at) VALUES (?, ?, ?)", arrayOf<Any>(script, id, at))

    /** Every row that [sql] returns, a line for each. */
    private fun SQLiteDatabase.rows(sql: String): List<String> = rawQuery(sql, null).use { c ->
        buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { i -> c.getString(i).orEmpty() }) }
    }

    /** A database with something of each kind, and a log that is larger than the rest. */
    private fun SQLiteDatabase.fill() {
        beginTransaction()
        execSQL("INSERT INTO notes (text, created, pinned) VALUES ('milk', 1, 1), ('eggs', 2, 0)")
        // As large as a note can be, and more than Android can read at once.
        execSQL("INSERT INTO notes (text, created) VALUES (?, 3)", arrayOf<Any>("न".repeat(1024 * 1024)))
        execSQL("INSERT INTO todos (text, created, position, tags) VALUES ('call', 1, 0, 'home'), ('pay', 2, 1, NULL)")
        execSQL("INSERT INTO reminders (at, text, created) VALUES (${now + DAY}, 'dentist', 1)")
        val weather = plugin(WEATHER, "return 1")
        val hn = plugin(HN, "return 2")
        kv(Stores.SCRIPT_PREFIX + weather, "seen", "old")
        kv(Stores.SCRIPT_PREFIX + hn, "seen", "42")
        kv(Stores.SCRIPT_PREFIX + hn, "http.cache:https://example.com/", "a response")
        kv(Stores.OPTION_PREFIX + WEATHER, "city", "Pune")
        kv("${Stores.OPTION_PREFIX}$WEATHER#2", "city", "Leh")
        kv(Stores.OPTION_PREFIX + HN, "top", "5")
        kv(Stores.SECRET_PREFIX + HN, "KEY", "encrypted")
        kv(Stores.STATUS, HN, "12 new")
        kv(Stores.PLUGIN_FOLDERS, "$hn", "content://example/tree/one")
        kv(Stores.NOTIFICATIONS_MIRROR, "n", "a message")
        kv(Stores.ASSISTANT, "c", "a conversation")
        run(hn, "past", now - DAY)
        run(hn, "later", now + DAY)
        run(weather, "later", now + DAY)
        repeat(3000) { execSQL("INSERT INTO logs (ts, kind, text) VALUES (1, 'info', ?)", arrayOf<Any>("line $it ".repeat(300))) }
        setTransactionSuccessful()
        endTransaction()
    }

    /** What of the database a copy brings back whole. */
    private val kept = listOf(
        "SELECT * FROM todos ORDER BY id", "SELECT * FROM reminders ORDER BY id", "SELECT id, length(text), substr(text, 1, 9), created, pinned FROM notes ORDER BY id",
        "SELECT * FROM scripts WHERE name = '$HN'",
    )

    /** Overwrites the first page, which is found as the file opens. */
    private fun damage(db: Db) {
        db.close()
        RandomAccessFile(file, "rw").use { it.write(ByteArray(4096) { 0x5a }) }
    }

    private fun waitForTheLine() =
        waitUntil("the log says so") { LogRepository.get(context).recent(200, afterId = logLines.start).any { it.text == DamagedDb.line(name) } }

    /** The whole way: copied, damaged, used a little, and brought back beside what is newer. */
    @Test
    fun aDamagedDatabaseIsFilledFromTheCopy() {
        val before = open()
        before.writableDatabase.fill()
        catalog.record(HN, "its origin")
        val had = kept.associateWith { before.writableDatabase.rows(it) }
        val hn = before.writableDatabase.number("SELECT id FROM scripts WHERE name = ?", HN)
        val weather = before.writableDatabase.number("SELECT id FROM scripts WHERE name = ?", WEATHER)
        assertNotNull(SafetyCopy(context, name, before).make(day) { true })
        catalog.record(HN, "a later version")
        damage(before)

        val after = open()
        val db = after.writableDatabase
        assertTrue(DamagedDb.held(context, name))
        assertEquals(0L, db.number("SELECT COUNT(*) FROM notes"))
        waitForTheLine()
        db.execSQL("INSERT INTO notes (text, created) VALUES ('since', 9)")
        db.execSQL("INSERT INTO todos (text, created, position) VALUES ('since', 9, 0)")
        val again = db.plugin(WEATHER, "return 3")
        db.kv(Stores.SCRIPT_PREFIX + again, "seen", "new")
        db.kv(Stores.OPTION_PREFIX + WEATHER, "city", "Goa")

        val copies = SafetyCopy(context, name, after)
        assertNull("none of the empty one", copies.make(day.plusDays(8)) { true })
        val copy = copies.newest()!!
        assertEquals(SafetyCopy.Contents(notes = 3, todos = 2, reminders = 1, plugins = 1, clash = listOf(WEATHER)), copies.contents(copy))
        val back = copies.bringBack(copy, now)
        assertEquals(0L, back.left)
        assertEquals(emptyList<String>(), back.stale)
        assertFalse(DamagedDb.held(context, name))

        // What it had, row for row, and what was added since.
        for ((sql, was) in had) assertEquals(sql, was, db.rows(sql).filterNot { "since" in it })
        assertEquals(1L, db.number("SELECT COUNT(*) FROM notes WHERE text = 'since'"))
        assertEquals(listOf("call", "pay", "since"), db.rows("SELECT text FROM todos ORDER BY position"))
        // The plugin that is here again stays, with what is its own. Nothing of the old one is beside it.
        assertEquals(listOf("$again|return 3"), db.rows("SELECT id, code FROM scripts WHERE name = '$WEATHER'"))
        assertEquals(
            listOf(
                "${Stores.OPTION_PREFIX}$HN|top|5", "${Stores.OPTION_PREFIX}$WEATHER|city|Goa", "${Stores.PLUGIN_FOLDERS}|$hn|content://example/tree/one",
                "${Stores.SCRIPT_PREFIX}$again|seen|new", "${Stores.SCRIPT_PREFIX}$hn|seen|42", "${Stores.SECRET_PREFIX}$HN|KEY|encrypted", "${Stores.STATUS}|$HN|12 new",
            ).sorted(),
            db.rows("SELECT scope, k, v FROM kv").sorted(),
        )
        assertEquals(listOf("$hn|later"), db.rows("SELECT script, id FROM ${PlannedRuns.TABLE}"))
        assertTrue(again != weather)
        assertEquals("its origin", catalog.recorded(HN))
        // Still Kolahal's own way of writing, for both processes.
        assertEquals(listOf("wal"), db.rows("PRAGMA journal_mode"))
        assertEquals("ok", db.rows("PRAGMA integrity_check").single())
    }

    /** The log and what is only this phone's present aren't in the file, and nobody waits for the copy to write. */
    @Test
    fun theCopyHasNoLog() {
        val live = open()
        live.writableDatabase.fill()
        val copy = SafetyCopy(context, name, live).make(day) { true }!!
        assertTrue("${copy.file.length()} of ${file.length()}", copy.file.length() < file.length())
        DamagedDb.reader(copy.file).use { db ->
            val tables = db.rows("SELECT name FROM sqlite_master WHERE type = 'table'")
            assertFalse("logs" in tables)
            assertTrue(tables.containsAll(listOf("notes", "todos", "reminders", "scripts", "kv", PlannedRuns.TABLE)))
            assertEquals(0L, db.number("SELECT COUNT(*) FROM kv WHERE scope IN (?, ?) OR k LIKE 'http.cache:%'", Stores.NOTIFICATIONS_MIRROR, Stores.ASSISTANT))
        }
        assertEquals("nothing beside it", listOf(copy.file.name), folder.list()!!.toList())
    }

    /** One a week, the last two, and nothing with the feature off. */
    @Test
    fun theLastTwoAreKept() {
        val live = open()
        live.writableDatabase.fill()
        val copies = SafetyCopy(context, name, live)
        assertNull(copies.make(day) { false })
        assertFalse(folder.exists())
        assertNotNull(copies.make(day) { true })
        assertNull("not due", copies.make(day.plusDays(3)) { true })
        assertNotNull(copies.make(day.plusDays(7)) { true })
        assertNotNull(copies.make(day.plusDays(14)) { true })
        assertEquals(listOf(day.plusDays(14), day.plusDays(7)), copies.all().map { it.at })
        // Turned off while one was made.
        var asked = 0
        assertNull(copies.make(day.plusDays(21)) { asked++ == 0 })
        assertEquals(2, folder.list()!!.size)
        copies.clear()
        assertFalse(folder.exists())
    }

    /** The phone's storage may damage a copy as well: then the one before it is offered. */
    @Test
    fun aDamagedCopyIsntOffered() {
        val live = open()
        live.writableDatabase.fill()
        val copies = SafetyCopy(context, name, live)
        val first = copies.make(day) { true }!!
        val second = copies.make(day.plusDays(7)) { true }!!
        assertEquals(second.at, copies.newest()?.at)
        RandomAccessFile(second.file, "rw").use { it.setLength(it.length() / 2) }
        assertEquals(first.at, copies.newest()?.at)
        RandomAccessFile(first.file, "rw").use { it.write(ByteArray(4096) { 0x5a }) }
        assertNull(copies.newest())
    }

    /** A database with a damaged page gives no copy, and the good ones stay. */
    @Test
    fun aDamagedPageStopsTheCopy() {
        val live = open()
        live.writableDatabase.fill()
        assertNotNull(SafetyCopy(context, name, live).make(day) { true })
        live.close()
        RandomAccessFile(file, "rw").use { raw ->
            val pages = raw.length() / 4096
            for (n in pages / 3..pages / 3 * 2) {
                raw.seek(n * 4096)
                raw.write(ByteArray(4096) { 0x5a })
            }
        }
        val copies = SafetyCopy(context, name, open())
        assertThrows(IOException::class.java) { copies.make(day.plusDays(7)) { true } }
        assertEquals(listOf(day), copies.all().map { it.at })
        assertEquals("nothing half made", 1, folder.list()!!.size)
        assertFalse("nor is the database set aside for it", DamagedDb.held(context, name))
    }

    private companion object {
        const val WEATHER = "sc-weather"
        const val HN = "sc-hn"
        const val DAY = 86_400_000L
    }
}
