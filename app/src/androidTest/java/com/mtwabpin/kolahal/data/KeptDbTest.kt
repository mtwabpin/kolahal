// LAST_UPDATED: [2026-12-23 Wed 19:36]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.feeds.FeedDb
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * test has a real file whose pages were overwritten. The two processes are two [Db] objects here: what matters between
 * them is which file each has open, and that is the same.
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

    /** Makes the database with a note and [LINES] log lines. [sound] false: with pages in its middle overwritten. */
    private fun make(sound: Boolean = false) {
        val db = Db(context, name)
        db.writableDatabase.apply {
            beginTransaction()
            execSQL("INSERT INTO notes (text, created) VALUES ('milk', 1)")
            repeat(LINES) { add(this, "line $it ".repeat(40)) }
            setTransactionSuccessful()
            endTransaction()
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

    /** The empty database knows no plugin, and home's start deletes the databases of plugins it doesn't know. */
    @Test
    fun aStartDeletesNoPluginsDatabase() {
        val plugins = PluginDb.file(context, LOST).apply { parentFile!!.mkdirs(); writeText("sound") }
        try {
            setAside()
            PluginDb.sweep(context)
            assertTrue(plugins.exists())
            DamagedDb.startOver(context)
            PluginDb.sweep(context)
            assertFalse(plugins.exists())
        } finally {
            plugins.delete()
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
