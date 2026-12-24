// LAST_UPDATED: [2026-12-24 Thu 21:08]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.app.ActivityManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.os.Process
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.feeds.FeedDb
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile

/**
 * A damaged database is set aside whole, and a sound one is never touched, whoever says it is damaged ([DamagedDb]). Each
 * test has a real file whose pages were overwritten. The two processes are two [Db] objects here, as what matters between
 * them is mostly which file each has open. Only [theOtherProcessWaitsWhileHomeHasTheLock] has `:script` itself.
 */
@RunWith(AndroidJUnit4::class)
class KeptDbTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "kept-test.db"
    private val feedsName = "kept-feeds-test.db"
    private val file = context.getDatabasePath(name)
    private val opened = ArrayList<KeptDb>()

    /** Stands for a kolahal.db that was set aside, for what looks only at the name. */
    private val mark = File(DamagedDb.folder(context), "kolahal.db-20010203-040506-007")

    @get:Rule
    val logLines = LogLinesSince()

    @Before
    fun setUp() = clean()

    @After
    fun tearDown() {
        opened.forEach { runCatching { it.close() } }
        clean()
        // Some tests here give it up.
        Reserve.keep(context)
    }

    private fun clean() {
        for (each in listOf(name, feedsName)) {
            context.deleteDatabase(each)
            DamagedDb.folder(context).listFiles().orEmpty().filter { it.name.startsWith(each) }.forEach { it.delete() }
            File(context.noBackupFilesDir, "$each.lock").delete()
        }
        DamagedDb.folder(context).listFiles().orEmpty().filter { it.name.startsWith(mark.name) }.forEach { it.delete() }
    }

    private fun open() = Db(context, name).also { opened += it }

    private fun lines(db: SQLiteDatabase): Int = db.rawQuery("SELECT text FROM logs", null).use { c ->
        var length = 0
        while (c.moveToNext()) length += c.getString(0).length
        if (length > 0) c.count else 0
    }

    private fun add(db: SQLiteDatabase, text: String) =
        db.execSQL("INSERT INTO logs (ts, kind, text) VALUES (1, 'info', ?)", arrayOf(text))

    private fun note(db: SQLiteDatabase): String? =
        db.rawQuery("SELECT text FROM notes", null).use { if (it.moveToFirst()) it.getString(0) else null }

    /**
     * Makes the database with a note and [LINES] log lines, or with as many plugins and the number of an [older] version.
     * [sound] false: with pages in its middle overwritten.
     */
    private fun make(sound: Boolean = false, older: Int? = null) {
        val db = Db(context, name)
        db.writableDatabase.apply {
            beginTransaction()
            execSQL("INSERT INTO notes (text, created) VALUES ('milk', 1)")
            repeat(LINES) {
                val text = "line $it ".repeat(40)
                if (older == null) add(this, text)
                else execSQL("INSERT INTO scripts (name, lang, code) VALUES (?, 'lua', ?)", arrayOf("p$it", text))
            }
            setTransactionSuccessful()
            endTransaction()
            if (older != null) version = older
        }
        // The last connection puts the log beside the file into it.
        db.close()
        if (sound) return
        RandomAccessFile(file, "rw").use { raw ->
            val page = 4096L
            val pages = raw.length() / page
            for (n in pages / 3..pages / 3 * 2) {
                raw.seek(n * page)
                raw.write(ByteArray(page.toInt()) { 0x5a })
            }
        }
    }

    /** Reads all of [db]'s log, which meets the damage. */
    private fun meetDamage(db: SQLiteDatabase) {
        try {
            lines(db)
            fail("the damaged pages were read")
        } catch (_: SQLiteException) {
        }
    }

    private fun moved() = DamagedDb.moved(context, name)

    private fun waitForTheLine() =
        waitUntil("the log says so") { LogRepository.get(context).recent(200, afterId = logLines.start).any { it.text == DamagedDb.line(name) } }

    /** Android's own way deletes the file here. */
    @Test
    fun aDamagedDatabaseIsSetAsideAndANewOneOpens() {
        make()
        val size = file.length()
        val db = open()
        meetDamage(db.writableDatabase)

        val aside = moved().single()
        assertEquals("all of it", size, aside.length())
        val new = db.writableDatabase
        assertEquals(0, lines(new))
        add(new, "after")
        assertEquals(1, lines(new))
        // What can be read of it still can: a later version may.
        SQLiteDatabase.openDatabase(aside.path, null, SQLiteDatabase.OPEN_READONLY) { }.use { assertEquals("milk", note(it)) }
        assertTrue(DamagedDb.held(context, name))
        waitForTheLine()
    }

    /** The head of the file is gone, so it is found while the database opens. */
    @Test
    fun oneThatDoesntOpenIsSetAsideToo() {
        make(sound = true)
        RandomAccessFile(file, "rw").use { it.write(ByteArray(4096)  { 0x5a }) }
        assertEquals(0, lines(open().writableDatabase))
        assertEquals(1, moved().size)
        waitForTheLine()
    }

    /**
     * The other process has the damaged file open, and meets the damage after the first one has moved it. Its handler
     * gets the path, where the new, sound database is: moving by the path alone takes that one away.
     */
    @Test
    fun theOneWhoFindsItLateLeavesTheNewDatabaseAlone() {
        make()
        val first = open()
        val second = open()
        val old = second.writableDatabase
        assertEquals("milk", note(old))
        meetDamage(first.writableDatabase)
        add(first.writableDatabase, "after")
        val new = first.writableDatabase

        meetDamage(old)
        assertEquals("one was moved, not two", 1, moved().size)
        assertTrue(file.exists())
        assertTrue("its connection stays open", new.isOpen)
        add(new, "later")
        assertEquals(2, lines(new))
        // The second opens the new one, and both see each other's lines.
        add(second.writableDatabase, "from the second")
        assertEquals(3, lines(new))
        waitForTheLine()
    }

    /** What each finds at the same moment: one moves the file, and neither moves the new one. */
    @Test
    fun twoWhoFindItAtOnceMoveItOnce() {
        make()
        val both = List(2) { open() }.map { it to it.writableDatabase }
        both.map { (db, old) ->
            Thread {
                runCatching { lines(old) }
                runCatching { add(db.writableDatabase, "after") }
            }.apply { start() }
        }.forEach { it.join(30_000) }
        assertEquals(1, moved().size)
        assertEquals(2, lines(both[0].first.writableDatabase))
        waitForTheLine()
    }

    /** The one that never reads a damaged page must not write into the file set aside for as long as it runs. */
    @Test
    fun theOneWhoNeverMeetsItOpensTheNewOneToo() {
        make()
        val first = open()
        val second = open()
        assertEquals("milk", note(second.writableDatabase))
        meetDamage(first.writableDatabase)
        add(first.writableDatabase, "after")
        // It looks once a second.
        Thread.sleep(1_200)
        assertEquals(1, lines(second.writableDatabase))
        waitForTheLine()
    }

    /** Home stopped when one of its threads closed the old database while another was in the middle of using it. */
    @Test
    fun aThreadThatUsesTheOldOneGoesOn() {
        make()
        val first = open()
        val second = open()
        val inUse = second.writableDatabase
        inUse.beginTransaction()
        meetDamage(first.writableDatabase)
        add(first.writableDatabase, "after")
        Thread.sleep(1_200)
        // Another thread, as this one is in a transaction, which ends where it began.
        var other: SQLiteDatabase? = null
        Thread { other = second.writableDatabase }.apply { start() }.join(10_000)
        assertEquals(1, lines(other!!))
        assertEquals("milk", note(inUse))
        inUse.setTransactionSuccessful()
        inUse.endTransaction()
        assertEquals("milk", note(inUse))
        assertEquals("out of its transaction, this one has the new file too", 1, lines(second.writableDatabase))
        waitForTheLine()
    }

    /** An update from version 16 reads every plugin, and meets the damage in its transaction. */
    @Test
    fun damageMetInAnUpgradeIsSetAsideToo() {
        make(older = 16)
        val db = open().writableDatabase
        assertEquals(1, moved().size)
        assertEquals(0L, db.number("SELECT COUNT(*) FROM scripts"))
        waitForTheLine()
    }

    /** A database that finds no room for its tables while the phone [isFull]. */
    private class Cramped(context: Context, name: String, private val isFull: () -> Boolean) : KeptDb(context, name, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            if (isFull()) throw SQLiteFullException("database or disk is full")
            db.execSQL("CREATE TABLE logs (text TEXT)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private fun cramped(isFull: () -> Boolean) = Cramped(context, name, isFull).also { opened += it }

    /** What a cache holds, for as long as nobody empties it. */
    private fun cached() = File(context.cacheDir, "kept-test/taken").apply { parentFile!!.mkdirs(); writeText("room") }

    /** With no room at all SQLite can't open an undamaged database either, and home stopped at each start. */
    @Test
    fun onAFullPhoneTheReserveIsGivenUpAndMadeAgain() {
        val cached = cached()
        val reserve = Reserve.file(context)
        Reserve.keep(context)
        assertEquals(Reserve.SIZE.toLong(), reserve.length())
        assertEquals(0, lines(cramped { reserve.exists() }.writableDatabase))
        assertFalse(reserve.exists())
        assertTrue("that was enough, so the cache stays", cached.exists())

        Reserve.keep(context)
        assertEquals(Reserve.SIZE.toLong(), reserve.length())
        assertTrue(reserve.setLastModified(1_000_000))
        Reserve.keep(context)
        assertEquals("one that is there stays", 1_000_000, reserve.lastModified())
    }

    /** Android's way frees a damaged file's room for the new one. Here that file stays. */
    @Test
    fun thenTheCacheMakesRoom() {
        val cached = cached()
        val aside = File(DamagedDb.folder(context), "$name-20010203-040506-007").apply { parentFile!!.mkdirs(); writeText("") }
        assertEquals(0, lines(cramped { cached.exists() }.writableDatabase))
        assertTrue("the damaged one stays", aside.exists())
        waitForTheLine()
    }

    /** Both are gone, and it is still full: it fails with the first reason, and opens once there is room. */
    @Test
    fun oneThatStaysFullSaysSoAndOpensLater() {
        var isFull = true
        var tries = 0
        val db = cramped { tries++; isFull }
        assertThrows(SQLiteFullException::class.java) { db.writableDatabase }
        assertEquals("as it is, without the reserve, without the cache", 3, tries)
        assertThrows(SQLiteFullException::class.java) { db.readableDatabase }
        isFull = false
        assertEquals(0, lines(db.readableDatabase))
    }

    /** A fault in our SQL is no lack of room: nothing is given up for it. */
    @Test
    fun aFaultGivesNothingUp() {
        val cached = cached()
        Reserve.keep(context)
        assertThrows(SQLiteException::class.java) { cramped { throw SQLiteException("no such table: x") }.writableDatabase }
        assertTrue(cached.exists())
        assertTrue(Reserve.file(context).exists())
        cached.delete()
    }

    /** A thread that waited for another of its process has what that one opened. It doesn't go on to wait for the other process. */
    @Test
    fun aThreadThatWaitedLooksAgain() {
        var ran = false
        assertEquals("open", DamagedDb.alone(context, name, already = { "open" }) { ran = true; "opened again" })
        assertFalse(ran)
    }

    /**
     * `:script` is another process: it opens its database at a run's start, and waits while home has the lock, as home
     * would be checking or moving the file then.
     */
    @Test
    fun theOtherProcessWaitsWhileHomeHasTheLock() {
        val manager = context.getSystemService(ActivityManager::class.java)
        fun other() = manager.runningAppProcesses.orEmpty().firstOrNull { it.processName.endsWith(":script") }?.pid
        val scripts = ScriptRepository.get(context)
        val logs = LogRepository.get(context)
        val script = scripts.create("kept-lock-test", ScriptLang.LUA, "log('ran')")
        fun ran() = logs.recent(200, afterId = logLines.start).any { it.source == script.name }
        try {
            other()?.let { pid ->
                Process.killProcess(pid)
                waitUntil(":script doesn't end") { other() != pid }
            }
            DamagedDb.alone(context, DamagedDb.MAIN) { locked ->
                assertTrue("the lock is free", locked)
                ScriptScheduler.runNow(context, script)
                waitUntil(":script doesn't start", 30_000) { other() != null }
                // Less than it waits at most.
                Thread.sleep(1_500)
                assertFalse("it didn't wait", ran())
            }
            waitUntil("it doesn't go on", 30_000) { ran() }
        } finally {
            ScriptScheduler.cancel(context, script.id)
            scripts.delete(script.id)
        }
    }

    /** Someone says it is damaged, and it isn't: it stays, with all that is in it. */
    @Test
    fun aFalseAlarmMovesNothing() {
        make(sound = true)
        val db = open()
        DamagedDb.handler(context, name).onCorruption(db.writableDatabase)
        assertEquals(emptyList<File>(), moved())
        assertEquals(LINES, lines(db.writableDatabase))
        assertEquals("milk", note(db.writableDatabase))
        assertFalse(DamagedDb.held(context, name))
    }

    /** An old alarm, or a plugin's own database, may still name an id of the old database. */
    @Test
    fun noIdComesBackInTheNewOne() {
        make()
        val db = open()
        meetDamage(db.writableDatabase)
        val new = db.writableDatabase
        add(new, "after")
        new.execSQL("INSERT INTO notes (text, created) VALUES ('new', 1)")
        new.execSQL("INSERT INTO scripts (name, lang, code) VALUES ('new', 'lua', '')")
        assertTrue(new.number("SELECT id FROM logs") > LINES)
        assertTrue(new.number("SELECT id FROM notes") > 1)
        assertTrue(new.number("SELECT id FROM scripts") > PluginDb.highestId(context))
        waitForTheLine()
    }

    @Test
    fun aDamagedFeedsDatabaseIsKeptToo() {
        val feeds = FeedDb(context, feedsName).also { opened += it }
        feeds.writableDatabase.execSQL("INSERT INTO feeds (url, added_at) VALUES ('https://example.com/a', 1)")
        feeds.close()
        RandomAccessFile(context.getDatabasePath(feedsName), "rw").use { it.write(ByteArray(4096) { 0x5a }) }
        assertEquals(0L, feeds.writableDatabase.number("SELECT COUNT(*) FROM feeds"))
        assertEquals(1, DamagedDb.moved(context, feedsName).size)
        waitForTheLine()
    }

    // ---- while a damaged database waits for its owner --------------------------------------

    private fun setAside() {
        mark.parentFile!!.mkdirs()
        mark.writeText("")
    }

    @Test
    fun itWaitsUntilItsOwnerGoesOnWithoutIt() {
        setAside()
        assertTrue(DamagedDb.held(context))
        assertTrue(DamagedDb.startOver(context))
        assertFalse(DamagedDb.held(context))
        assertFalse(DamagedDb.startOver(context))
        assertTrue("the file stays", mark.exists())
    }

    /** The empty database knows no plugin, and home's start deletes the databases and the unsaved text of plugins it doesn't know. */
    @Test
    fun aStartDeletesNoPluginsDatabase() {
        val plugins = PluginDb.file(context, LOST).apply { parentFile!!.mkdirs(); writeText("sound") }
        val typed = EditorTexts.unsaved(context, LOST).apply { parentFile!!.mkdirs(); writeText("{}") }
        fun sweep() {
            PluginDb.sweep(context)
            EditorTexts.sweep(context)
        }
        try {
            setAside()
            sweep()
            assertTrue(plugins.exists() && typed.exists())
            DamagedDb.startOver(context)
            sweep()
            assertFalse(plugins.exists() || typed.exists())
        } finally {
            plugins.delete()
            typed.delete()
        }
    }

    /** `plugin export` deletes the files of plugins that are gone since the last one. These may be the last copies. */
    @Test
    fun anExportDeletesNoPluginsFile() {
        val prefs = Stores.SCRIPT_FOLDER.open(context)
        val was = prefs.getStringSet("exported", null)
        val dir = File(context.cacheDir, "kept-export-test").apply { deleteRecursively(); mkdirs() }
        try {
            val lost = File(dir, "lost-plugin.lua").apply { writeText("return 1") }
            prefs.edit().putStringSet("exported", setOf(lost.name)).commit()
            setAside()
            ScriptFolder(context).export(DocumentFile.fromFile(dir))
            assertTrue(lost.exists())
        } finally {
            prefs.edit().putStringSet("exported", was).commit()
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val LINES = 2_000

        /** An id no plugin has. */
        const val LOST = 987_654_321_012L
    }
}
