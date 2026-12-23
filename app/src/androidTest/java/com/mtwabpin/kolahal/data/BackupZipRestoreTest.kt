// LAST_UPDATED: [2026-12-23 Wed 19:48]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.script.DbGate
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/**
 * The backup's zip with real databases: what a plugin stored comes back whole, only to the plugin it belongs to, and
 * nothing on the phone changes for a file that isn't sound. The zip's own format is tested in BackupZipTest.
 */
@RunWith(AndroidJUnit4::class)
class BackupZipRestoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val config = Config.get(context)

    @get:Rule
    val configReset = ConfigReset()

    // A whole backup replaces the log.
    @get:Rule
    val logKept = LogKept()

    private val folder = File(context.cacheDir, "backup-zip-test")
    private val zip = File(folder, "backup.zip")

    @Before
    fun setUp() {
        removePlugins()
        folder.deleteRecursively()
        folder.mkdirs()
    }

    @After
    fun tearDown() {
        removePlugins()
        folder.deleteRecursively()
        // Nothing of a backup or an import stays, whatever became of it.
        assertEquals(emptyList<String>(), File(context.noBackupFilesDir, "backup-work").list().orEmpty().toList())
        assertEquals(emptyList<String>(), File(context.cacheDir, "plugin-backup").list().orEmpty().toList())
    }

    private fun removePlugins() = scripts.all().filter { it.name.startsWith("bz-") }.forEach {
        PluginDb.delete(context, it.id)
        scripts.delete(it.id)
    }

    /** A plugin with a database of [rows] pairs of rows. */
    private fun plugin(name: String, rows: Int, lang: ScriptLang = ScriptLang.LUA): Script {
        val script = scripts.create(name, lang, "return 1")
        open(script).use { db ->
            db.execSQL("CREATE TABLE pairs (n INTEGER, side TEXT)")
            repeat(rows) { addPair(db, it) }
        }
        return script
    }

    private fun open(script: Script): SQLiteDatabase =
        SQLiteDatabase.openOrCreateDatabase(PluginDb.file(context, script.id).apply { parentFile!!.mkdirs() }, null).apply { enableWriteAheadLogging() }

    /** Two rows that belong together: a copy made half way through would have one of them. */
    private fun addPair(db: SQLiteDatabase, n: Int) {
        db.beginTransactionNonExclusive()
        try {
            db.execSQL("INSERT INTO pairs VALUES (?, 'left')", arrayOf<Any>(n))
            db.execSQL("INSERT INTO pairs VALUES (?, 'right')", arrayOf<Any>(n))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** How many rows the database of the plugin [name] has, or null when it has none. */
    private fun rows(name: String): Long? {
        val file = PluginDb.file(context, scripts.byName(name)!!.id)
        return if (file.exists()) count(file) else null
    }

    private fun count(file: File, where: String = "1"): Long =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("SELECT count(*) FROM pairs WHERE $where", null).use { it.moveToFirst(); it.getLong(0) }
        }

    /** The bytes of a sound database with [rows] pairs, as a plugin's is. */
    private fun database(rows: Int): ByteArray {
        val file = File(folder, "made.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE pairs (n INTEGER, side TEXT)")
            repeat(rows) { addPair(db, it) }
        }
        return file.readBytes().also { SQLiteDatabase.deleteDatabase(file) }
    }

    private fun zipOf(vararg files: Pair<String, ByteArray>) = ZipOutputStream(zip.outputStream()).use { out ->
        for ((name, bytes) in files) {
            out.putNextEntry(ZipEntry(name))
            out.write(bytes)
            out.closeEntry()
        }
    }

    /** A backup of settings alone: an import of it replaces no list, so the test leaves the phone's as they are. */
    private fun json(vararg plugins: String) = Json.stringify(
        mapOf(
            "kolahal" to 3, "config" to mapOf(Keys.THEME.key to "amber"),
            "scripts" to plugins.map { mapOf("name" to it, "lang" to "lua", "code" to "return 1") },
        )
    ).toByteArray()

    private fun importZip() = Backup(context).import(Uri.fromFile(zip))

    /** Everything out, both plugins gone, everything in: each has its own rows again, under its new id. */
    @Test
    fun aRoundTripWithTwoDatabases() {
        val two = plugin("bz-two", 500)
        val one = plugin("bz-one", 3)
        scripts.create("bz-none", ScriptLang.LUA, "return 1")
        val saved = Backup(context).export(Uri.fromFile(zip))
        assertTrue("${saved.leftOut}", saved.leftOut.none { it.startsWith("bz-") })
        ZipFile(zip).use { z ->
            val names = z.entries().asSequence().map { it.name }.toList()
            assertEquals("kolahal.json", names.first())
            assertTrue("$names", "databases/bz-one.db" in names && "databases/bz-two.db" in names && "databases/bz-none.db" !in names)
            assertEquals("by name, not by when they were made", names.drop(1).sorted(), names.drop(1))
            assertEquals(saved.databases, names.size - 1)
        }
        removePlugins()
        assertFalse(PluginDb.file(context, one.id).exists() || PluginDb.file(context, two.id).exists())

        val result = importZip()
        assertTrue(result.full)
        assertEquals(saved.databases, result.databases)
        assertEquals(6L, rows("bz-one"))
        assertEquals(1000L, rows("bz-two"))
        assertNull(rows("bz-none"))
        assertTrue("${result.skipped}", result.skipped.none { "bz-" in it })
    }

    /**
     * A backup made while a damaged database is set aside is almost empty, and the newest in the folder. Importing it ended
     * the wait, and the next start deleted the plugins' databases, the next backups the good ones.
     */
    @Test
    fun aBackupMadeWhileOneIsDamagedDoesntEndTheWait() {
        val aside = File(DamagedDb.folder(context), "kolahal.db-20010203-040506-008").apply { parentFile!!.mkdirs(); writeText("") }
        try {
            assertTrue(Backup(context).export(Uri.fromFile(zip)).damaged)
            ZipFile(zip).use { z ->
                val text = z.getInputStream(z.getEntry("kolahal.json")).bufferedReader().use { it.readText() }
                assertEquals(true, (Json.parse(text) as Map<*, *>)["damaged"])
            }
            fun full(vararg more: Pair<String, Any>) = Json.stringify(mapOf("kolahal" to 3, "data" to emptyMap<String, Any>()) + more).toByteArray()

            zipOf("kolahal.json" to full("damaged" to true))
            val since = importZip()
            assertTrue(since.full && since.damaged)
            assertTrue("it still waits", DamagedDb.held(context))

            zipOf("kolahal.json" to full())
            val before = importZip()
            assertTrue(before.full && !before.damaged)
            assertFalse(DamagedDb.held(context))
            assertFalse(Backup(context).export(Uri.fromFile(zip)).damaged)
        } finally {
            aside.delete()
            File(aside.path + ".done").delete()
        }
    }

    /** A backup made while a run writes has the database as it was at one moment: whole pairs, and sound. */
    @Test
    fun aDatabaseInUseIsCopiedWhole() {
        val script = plugin("bz-busy", 10)
        val stop = AtomicBoolean(false)
        val written = AtomicInteger(10)
        val failure = AtomicReference<Throwable?>()
        val writer = thread {
            try {
                // As a run has it ([DbGate]): open between its calls, and closed when home asks for it.
                while (!stop.get()) {
                    check(DbGate.enter(context, script.id, 10_000)) { "the backup kept the database" }
                    try {
                        PluginDb.open(PluginDb.file(context, script.id)).use { db ->
                            while (!stop.get() && !DbGate.wanted(context, script.id)) {
                                addPair(db, written.get())
                                written.incrementAndGet()
                            }
                        }
                    } finally {
                        DbGate.leave(script.id)
                    }
                }
            } catch (e: Throwable) {
                failure.set(e)
            }
        }
        try {
            repeat(3) {
                val before = written.get().toLong()
                val saved = Backup(context).export(Uri.fromFile(zip))
                assertFalse("${saved.leftOut}", "bz-busy" in saved.leftOut)
                val copy = File(folder, "copy.db")
                ZipFile(zip).use { z -> z.getInputStream(z.getEntry("databases/bz-busy.db")).use { i -> copy.outputStream().use { o -> i.copyTo(o) } } }
                assertNull(PluginDb.check(copy))
                val left = count(copy, "side = 'left'")
                assertEquals(left, count(copy, "side = 'right'"))
                assertTrue("$left of at least $before", left >= before)
                SQLiteDatabase.deleteDatabase(copy)
            }
        } finally {
            stop.set(true)
            writer.join()
        }
        assertNull("${failure.get()}", failure.get())
    }

    /**
     * A database that can't be read is left out of the backup and its plugin named, also to a run: a plugin that keeps
     * the parts would take it for one that was deleted, and remove its last good copy. The others are in the backup.
     */
    @Test
    fun aBrokenDatabaseIsNamedInTheBackup() {
        plugin("bz-one", 3)
        val cut = PluginDb.file(context, plugin("bz-cut", 500).id)
        val broken = PluginDb.file(context, plugin("bz-broken", 3).id)
        for (file in listOf(cut, broken)) listOf("-wal", "-shm").forEach { File(file.path + it).delete() }
        // One is no database at all, the other lost its second half.
        broken.writeBytes(ByteArray(8192) { 7 })
        cut.writeBytes(cut.readBytes().let { it.copyOf(it.size / 2) })

        fun ours(leftOut: List<String>) = leftOut.filter { it.startsWith("bz-") }
        val expected = listOf("bz-broken", "bz-cut")
        assertEquals(expected, ours(Backup(context).export(Uri.fromFile(zip)).leftOut))
        ZipFile(zip).use { z ->
            val names = z.entries().asSequence().map { it.name }.toList()
            assertEquals(listOf("databases/bz-one.db"), names.filter { "bz-" in it })
        }
        assertEquals(expected, ours(PluginBackup.zip(context, zip)))
        assertEquals(expected, ours(PluginBackup.zipFromHome(context, zip)))
        var n = 0
        val create = { File(folder, "left${n++}") }
        for (made in listOf(PluginBackup.files(context, create), PluginBackup.filesFromHome(context, create))) {
            assertEquals(expected, ours(made.leftOut))
            assertEquals(listOf("databases/bz-one.db"), made.parts.map { it.name }.filter { "bz-" in it })
        }
    }

    /** What Kolahal 1.12 wrote still imports, and a plugin's database here stays as it is. */
    @Test
    fun anOlderJsonLeavesDatabasesAlone() {
        plugin("bz-one", 4)
        zip.writeBytes(json("bz-one"))
        val result = importZip()
        assertEquals("amber", config[Keys.THEME])
        assertEquals(0, result.databases)
        assertEquals(8L, rows("bz-one"))
    }

    /** GitHub's Download ZIP, as it is: the backup is in a folder, beside other files. */
    @Test
    fun gitHubsZipImports() {
        zipOf(
            "phone-main/" to ByteArray(0), "phone-main/README.md" to "Hello".toByteArray(),
            "phone-main/kolahal.json" to json("bz-one"), "phone-main/databases/bz-one.db" to database(2),
        )
        assertEquals(1, importZip().databases)
        assertEquals(4L, rows("bz-one"))
    }

    /** The database here is replaced by the file's; a plugin that has none in the file keeps its own. */
    @Test
    fun onlyTheFilesDatabasesAreReplaced() {
        plugin("bz-one", 1)
        plugin("bz-two", 1)
        zipOf("kolahal.json" to json("bz-one", "bz-two"), "databases/bz-one.db" to database(7))
        assertEquals(1, importZip().databases)
        assertEquals(14L, rows("bz-one"))
        assertEquals(2L, rows("bz-two"))
    }

    /** One damaged, one of a plugin that isn't there: both are named with why, and the rest is restored. */
    @Test
    fun whatCantBeRestoredIsNamed() {
        plugin("bz-broken", 1)
        zipOf(
            "kolahal.json" to json("bz-one"), "databases/bz-broken.db" to ByteArray(8192) { 7 },
            "databases/bz-gone.db" to database(1), "databases/bz-one.db" to database(2),
        )
        val result = importZip()
        assertEquals(1, result.databases)
        assertEquals(4L, rows("bz-one"))
        assertEquals("the damaged one replaces nothing", 2L, rows("bz-broken"))
        assertTrue("${result.skipped}", "database of bz-gone (no plugin of that name)" in result.skipped)
        assertTrue("${result.skipped}", result.skipped.any { it.startsWith("database of bz-broken (") })
        assertNull(scripts.byName("bz-gone"))
    }

    /** A plugin here with the name of one that was skipped, as it is in another language, isn't the file's: it keeps its data. */
    @Test
    fun aPluginThatWasSkippedKeepsItsDatabase() {
        plugin("bz-one", 1, ScriptLang.JS)
        zipOf("kolahal.json" to json("bz-one"), "databases/bz-one.db" to database(9))
        val result = importZip()
        assertEquals(0, result.databases)
        assertEquals(2L, rows("bz-one"))
        assertTrue("${result.skipped}", "database of bz-one (its plugin wasn't imported)" in result.skipped)
    }

    /** The same for one whose entry can't be read, and one that the file doesn't have at all. */
    @Test
    fun onlyAPluginOfTheFileGetsADatabase() {
        plugin("bz-one", 1)
        plugin("bz-two", 1)
        val text = String(json("bz-one")).replace("\"lang\":\"lua\"", "\"lang\":\"cobol\"")
        assertTrue(text, "cobol" in text)
        zipOf("kolahal.json" to text.toByteArray(), "databases/bz-one.db" to database(9), "databases/bz-two.db" to database(9))
        val result = importZip()
        assertEquals("${result.skipped}", 0, result.databases)
        assertEquals(2L, rows("bz-one"))
        assertEquals(2L, rows("bz-two"))
    }

    /** SQLite works out a table's checks to check a file, and those can take forever: the file is refused then. */
    @Test
    fun aFileThatTakesTooLongIsRefused() {
        val file = File(folder, "slow.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE t (a CHECK (length(printf('%.2000000c', 'x')) > 0))")
            db.rawQuery("PRAGMA ignore_check_constraints = ON", null).use { it.moveToFirst() }
            db.execSQL("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 100000) INSERT INTO t SELECT i FROM n")
        }
        val began = System.nanoTime()
        assertEquals("takes too long to check", PluginDb.check(file, 1_000))
        assertTrue(System.nanoTime() - began < 10_000_000_000)
        assertNull(PluginDb.check(File(folder, "sound.db").apply { writeBytes(database(3)) }))
    }

    /** No backup is made while an import replaces what it would take. */
    @Test
    fun aBackupWaitsForAnImport() {
        plugin("bz-one", 1)
        zipOf("kolahal.json" to json("bz-one"), "databases/bz-one.db" to database(50))
        val importing = thread { importZip() }
        val seen = ArrayList<Long>()
        while (importing.isAlive) seen += BackupZip.work(context) { folder ->
            count(BackupZip.parts(context, folder).parts.first { it.name == "databases/bz-one.db" }.file)
        }
        importing.join()
        assertEquals(100L, rows("bz-one"))
        assertTrue("$seen", seen.all { it == 2L || it == 100L })
    }

    /** A zip that is cut short, leads out of its folder or isn't a backup changes nothing: no setting, plugin or database. */
    @Test
    fun aBadZipChangesNothing() {
        plugin("bz-one", 1)
        val sound = arrayOf("kolahal.json" to json("bz-one", "bz-new"), "databases/bz-one.db" to database(9))
        zipOf(*sound)
        val whole = zip.readBytes()
        val bad = listOf<Pair<String, () -> Unit>>(
            "cut short" to { zip.writeBytes(whole.copyOf(whole.size - 30)) },
            "leads out" to { zipOf(*sound, "../databases/kolahal.db" to database(1)) },
            "no backup" to { zipOf("databases/bz-one.db" to database(9)) },
            "no JSON" to { zipOf("kolahal.json" to "hello".toByteArray(), sound[1]) },
            "another JSON" to { zipOf("kolahal.json" to "{}".toByteArray(), sound[1]) },
        )
        for ((what, write) in bad) {
            write()
            assertTrue(what, runCatching { importZip() }.isFailure)
            assertTrue(what, config.isDefault(Keys.THEME))
            assertNull(what, scripts.byName("bz-new"))
            assertEquals(what, 2L, rows("bz-one"))
        }
    }

    /** What a run in `:script` gets by way of home: the same zip, and the same parts one by one, each in a file of the run. */
    @Test
    fun thePluginsWaysGiveTheSame() {
        plugin("bz-one", 3)
        val to = File(folder, "run.zip").apply { createNewFile() }
        val names = { ZipFile(to).use { z -> z.entries().asSequence().map { it.name }.toList() } }
        PluginBackup.zipFromHome(context, to)
        val inZip = names()
        assertTrue("$inZip", "kolahal.json" == inZip.first() && "databases/bz-one.db" in inZip)
        PluginBackup.zip(context, to)
        assertEquals(inZip, names())

        var n = 0
        val create = { File(folder, "part${n++}").apply { createNewFile() } }
        for (made in listOf(PluginBackup.filesFromHome(context, create), PluginBackup.files(context, create))) {
            assertEquals(inZip, made.parts.map { it.name })
            assertTrue(made.parts.all { it.file.parentFile == folder && it.file.length() > 0 })
            assertTrue(Json.parse(made.parts.first().file.readText()) is Map<*, *>)
            assertEquals(6L, count(made.parts.first { it.name == "databases/bz-one.db" }.file))
        }
    }
}
