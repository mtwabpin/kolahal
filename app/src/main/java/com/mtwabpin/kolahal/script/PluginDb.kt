// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

/**
 * The database each plugin has (`db.query` and the other calls, [RunDb]): one file for each, `databases/plugins/<id>.db`.
 * The folder is its own, as Android's backup rules name files and folders: it stays out of the cloud and goes to a new
 * phone, as kolahal.db does (res/xml).
 *
 * Here is what is done to a file as a whole: copying it, putting one in its place, moving it aside, deleting it. SQLite's
 * files must not be moved or copied while a connection has them open, in this process or another. So each of these waits
 * until every run has closed its connection ([DbGate]), which a run does within moments of its last call, or of the end
 * of its transaction.
 */
object PluginDb {
    /** The most a plugin's database holds. */
    const val MAX_BYTES = 64L * 1024 * 1024

    /** The database of code typed at the prompt, which all of it shares, as it shares a store. No plugin has this id. */
    internal const val PROMPT = 0L

    /** How long [copy], [put] and [clear] wait for the runs that use the database. */
    private const val WAIT_MS = 5_000L

    /** How long [check] takes at most. A sound database of the largest size takes a second or so. */
    private const val CHECK_MS = 30_000L

    /** How long [restore] waits: Undo is asked for once, so it waits for a run's transaction. */
    private const val RESTORE_WAIT_MS = 30_000L

    /** How long [delete] waits before it leaves the rest to the background. */
    private const val DELETE_WAIT_MS = 2_000L

    /** How long the background waits then: longer than any run has. */
    private const val DELETE_LATER_MS = 15 * 60_000L

    /** How long a database that was cleared is kept for Undo, which is offered for a few seconds. */
    private const val ASIDE_MS = 10 * 60_000L

    private const val FOLDER = "plugins"
    private val FILE = Regex("""(\d{1,18})\.db""")

    /** Any file of a plugin's database: itself, what SQLite keeps beside it, one moved [ASIDE], one on its way in. */
    private val ANY = Regex("""(\d{1,18})\.db(?:[-.].*)?""")

    /** What SQLite keeps beside a database. */
    private val BESIDE = listOf("-wal", "-shm", "-journal")
    private const val ASIDE = ".aside-"
    private const val PART = ".part"

    /** Beside a database whose plugin was deleted while a run had it open. */
    private const val GONE = ".gone"

    /** What the first bytes of every SQLite database are. */
    private const val MAGIC = "SQLite format 3\u0000"

    internal const val DAMAGED = "The database is damaged\nClear its stored data, or restore a backup"

    /** The database is in use for longer than anyone waits. */
    internal class Busy : IOException("The plugin is using its database\nTry again when its run has ended")

    private fun folder(context: Context) = File(context.getDatabasePath("kolahal.db").parentFile, FOLDER)

    /** Where the database of the plugin [scriptId] is, there or not. */
    fun file(context: Context, scriptId: Long): File = File(folder(context), "$scriptId.db")

    /** The ids of the plugins that have a database. */
    fun ids(context: Context): List<Long> = folder(context).list().orEmpty()
        .mapNotNull { FILE.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull() }.filter { it != PROMPT && !gone(context, it) }.sorted()

    /** The highest id that has a file here, of a deleted plugin too, or 0. */
    internal fun highestId(context: Context): Long = idsWithFiles(context).maxOrNull() ?: 0L

    private fun idsWithFiles(context: Context): Set<Long> =
        folder(context).list().orEmpty().mapNotNull { name -> ANY.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull() }.toSet()

    /** What the database takes on the phone, in bytes: 0 without one. */
    fun bytes(context: Context, scriptId: Long): Long =
        file(context, scriptId).let { it.length() + File(it.path + "-wal").length() }

    /**
     * Writes the database of [scriptId] to [to] as one whole file, while runs of the plugin may write to it: this waits
     * for a transaction under way, and a run that wants to write waits for this. Throws when it can't be read, or a run
     * keeps it for too long.
     */
    fun copy(context: Context, scriptId: Long, to: File) {
        val from = file(context, scriptId)
        if (!from.exists()) throw IOException("This plugin has no database")
        alone(context, scriptId, WAIT_MS) {
            // What is still in the log beside it goes into the file. Nobody else has it open, so all of it does.
            try {
                open(from).use { db ->
                    val busy = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() && it.getInt(0) != 0 }
                    if (busy) throw Busy()
                }
            } catch (e: SQLiteException) {
                throw IOException(words(e, from), e)
            }
            try {
                from.inputStream().use { input -> to.outputStream().use { input.copyTo(it) } }
            } catch (e: IOException) {
                to.delete()
                throw RunFiles.plain(e)
            }
        }
    }

    /**
     * Whether [file], from a backup, is a sound database that a plugin could have made: null, or why not, in words for a
     * line. The file is opened and may be changed: it must be the caller's own copy.
     *
     * A file made elsewhere may hold more than rows. Its triggers, views, checks, defaults and indexes are SQL that
     * SQLite runs by itself when the plugin reads or writes a table, and a virtual table names the code that serves it.
     * Such SQL never passed a plugin's call. So all of it is held to the same rules here ([SqlCheck.schema]), before
     * anything runs: also before `quick_check`, which works out a table's checks. Those can take any time, so it is
     * stopped after a while, and such a file isn't taken.
     */
    fun check(file: File): String? = check(file, CHECK_MS)

    internal fun check(file: File, limitMs: Long): String? {
        if (file.length() > MAX_BYTES) return "over ${MAX_BYTES / (1024 * 1024)} MB"
        val head = ByteArray(MAGIC.length)
        val read = try {
            file.inputStream().use { it.read(head) }
        } catch (_: IOException) {
            return "can't be read"
        }
        if (read != head.size || String(head, Charsets.ISO_8859_1) != MAGIC) return "not a database"
        // Beside a file of the caller's, only a leftover could be. SQLite would take it for the end of this file.
        BESIDE.forEach { File(file.path + it).delete() }
        val signal = CancellationSignal()
        val timer = later.launch {
            delay(limitMs.milliseconds)
            signal.cancel()
        }
        return try {
            open(file, "DELETE").use { db ->
                val refused = db.rawQuery("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL", null, signal).use { c ->
                    var found = false
                    while (!found && c.moveToNext()) found = SqlCheck.schema(c.getString(0).orEmpty()) != null
                    found
                }
                when {
                    refused -> "has SQL that plugins can't use"
                    db.rawQuery("PRAGMA quick_check(1)", null, signal).use { it.moveToFirst() && it.getString(0) == "ok" } -> null
                    else -> "damaged"
                }
            }
        } catch (_: OperationCanceledException) {
            "takes too long to check"
        } catch (_: SQLiteException) {
            "damaged"
        } finally {
            timer.cancel()
            BESIDE.forEach { File(file.path + it).delete() }
        }
    }

    /** Moves [from], which passed [check], in as the database of [scriptId], in place of the one it has. */
    fun put(context: Context, scriptId: Long, from: File) {
        if (gone(context, scriptId)) throw Busy()
        alone(context, scriptId, WAIT_MS) {
            val to = file(context, scriptId).also { it.parentFile?.mkdirs() }
            // Whole and in the same folder first: then one rename puts it in place.
            val part = File(to.path + PART)
            try {
                if (!from.renameTo(part)) {
                    from.inputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                    from.delete()
                }
                // SQLite would read these as the end of the new file.
                BESIDE.forEach { File(to.path + it).delete() }
                if (!part.renameTo(to)) throw IOException("The database can't be put in place")
            } catch (e: IOException) {
                throw RunFiles.plain(e)
            } finally {
                part.delete()
            }
        }
    }

    /**
     * Deletes the database of [scriptId], and what was kept of it for an Undo, but for [except].
     *
     * A run may still have it open. Then the file is marked first, and goes once that run has ended, or at the next
     * start ([sweep]). The mark matters because the next plugin may get this id: it must never find these rows, so
     * nothing opens a marked database ([gone]).
     */
    fun delete(context: Context, scriptId: Long, except: Aside? = null) {
        val all = { files(context, scriptId).filter { except == null || !it.path.startsWith(except.file.path) } }
        if (all().isEmpty()) return
        val now = { all().sortedBy { it.name.endsWith(GONE) }.forEach { it.delete() } }
        try {
            alone(context, scriptId, DELETE_WAIT_MS, now)
        } catch (_: Busy) {
            runCatching { mark(context, scriptId).createNewFile() }
            later.launch { runCatching { alone(context, scriptId, DELETE_LATER_MS, now) } }
        }
    }

    private fun mark(context: Context, scriptId: Long) = File(file(context, scriptId).path + GONE)

    /** Whether the file there is of a deleted plugin that had this id, and is about to go. */
    internal fun gone(context: Context, scriptId: Long): Boolean = mark(context, scriptId).exists()

    // ---- clear and its Undo ----------------------------------------------------------------

    /** A database that [clear] moved aside, for [restore]. */
    class Aside internal constructor(internal val file: File, val bytes: Long)

    private val asides = AtomicInteger()

    /**
     * Takes the database of [scriptId] away, and gives what puts it back ([restore]), or null when it has none. The
     * plugin starts with an empty one. Works on a damaged database too, as nothing opens it. Throws [Busy].
     */
    internal fun clear(context: Context, scriptId: Long): Aside? {
        val file = file(context, scriptId)
        if (!file.exists()) return null
        return alone(context, scriptId, WAIT_MS) {
            val bytes = bytes(context, scriptId)
            val aside = File("${file.path}$ASIDE${System.currentTimeMillis()}-${asides.incrementAndGet()}")
            if (!file.renameTo(aside)) return@alone null
            // Beside it as before, so that SQLite finds what a killed run had not yet put in the file.
            BESIDE.forEach { File(file.path + it).renameTo(File(aside.path + it)) }
            forgetLater(aside)
            Aside(aside, bytes)
        }
    }

    /** Puts back what [clear] took, in place of what the plugin has written since. False when it is no longer kept. */
    internal fun restore(context: Context, scriptId: Long, aside: Aside): Boolean = alone(context, scriptId, RESTORE_WAIT_MS) {
        val file = file(context, scriptId)
        if (!aside.file.exists()) return@alone false
        (listOf("") + BESIDE).forEach { File(file.path + it).delete() }
        // What is beside it first: with the file there and these missing, a run could start without them.
        BESIDE.forEach { File(aside.file.path + it).renameTo(File(file.path + it)) }
        aside.file.renameTo(file)
    }

    private val later = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun forgetLater(aside: File) {
        later.launch {
            delay(ASIDE_MS.milliseconds)
            (listOf("") + BESIDE).forEach { File(aside.path + it).delete() }
        }
    }

    /**
     * Deletes what nobody uses any more: the databases of plugins that are gone, and those moved aside by an earlier
     * process. Home calls this when it starts, before anything can be cleared.
     *
     * With kolahal.db set aside as damaged ([DamagedDb.held]), the empty one in its place knows no plugin, and none of these
     * databases may go. That is asked after each plugin is looked up: `:script` may set it aside in the middle of this.
     */
    internal fun sweep(context: Context) {
        val scripts = ScriptRepository.get(context)
        for (id in idsWithFiles(context)) {
            val unused = gone(context, id) || id != PROMPT && scripts.accessOf(id) == null
            if (DamagedDb.held(context, DamagedDb.MAIN)) return
            if (unused) delete(context, id)
            else files(context, id).filter(::isLeft).forEach { it.delete() }
        }
    }

    /** When this process first used this object. A file moved aside before that is of an earlier process. */
    private val started = System.currentTimeMillis()

    private fun isLeft(file: File): Boolean = when {
        ASIDE in file.name -> (file.name.substringAfter(ASIDE).substringBefore('-').toLongOrNull() ?: 0) < started
        else -> file.name.endsWith(PART) && file.lastModified() < started
    }

    /** Every file there is of the database of [scriptId]. */
    private fun files(context: Context, scriptId: Long): List<File> = folder(context).listFiles().orEmpty()
        .filter { ANY.matchEntire(it.name)?.groupValues?.get(1)?.toLongOrNull() == scriptId }

    private fun <T> alone(context: Context, scriptId: Long, waitMs: Long, block: () -> T): T =
        (DbGate.alone(context, scriptId, waitMs, block) ?: throw Busy()).value

    // ---- opening ---------------------------------------------------------------------------

    /**
     * Opens [file], and makes it when it isn't there. The caller holds the gate, or has the file for itself.
     * - Android deletes a database it finds damaged, unless it is told not to: the error handler here does nothing.
     * - Without Android's own collations, which would add a table of Android's to every plugin's database.
     * - [readOnly]: SQLite itself refuses every change, and nothing is made. The file keeps the journal mode it has.
     */
    internal fun open(file: File, journal: String = "WAL", readOnly: Boolean = false): SQLiteDatabase {
        if (!readOnly) file.parentFile?.mkdirs()
        return SQLiteDatabase.openDatabase(file, params(journal.takeUnless { readOnly }, readOnly))
    }

    /** An empty database in memory: what a plugin that has none reads from. */
    internal fun openEmpty(): SQLiteDatabase = SQLiteDatabase.createInMemory(params(null))

    private fun params(journal: String?, readOnly: Boolean = false): SQLiteDatabase.OpenParams = SQLiteDatabase.OpenParams.Builder()
        .addOpenFlags((if (readOnly) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.CREATE_IF_NECESSARY) or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        .setErrorHandler(DatabaseErrorHandler { })
        .apply {
            if (journal != null) {
                setJournalMode(journal)
                setSynchronousMode("NORMAL")
            }
        }
        .build()

    /**
     * What went wrong, for a plugin's log line: SQLite's own words, without its codes, the statement Android repeats
     * after them, and the path of [file]. [data]: the statement wrote to the data database ([PluginDataFiles]), which holds more.
     */
    internal fun words(e: SQLiteException, file: File, data: Boolean = false): String = when (e) {
        is android.database.sqlite.SQLiteDatabaseCorruptException -> DAMAGED
        is android.database.sqlite.SQLiteFullException ->
            // SQLite says the same for its own limit and for a phone without room.
            if ((file.parentFile?.usableSpace ?: Long.MAX_VALUE) < ROOM) "The phone's storage is full"
            else if (data) "The data is full (${PluginDataFiles.MAX_DB / (1024 * 1024)} MB)\nLeave out what the plugin doesn't need"
            else "The database is full (${MAX_BYTES / (1024 * 1024)} MB)\nDelete what the plugin no longer needs"
        is android.database.sqlite.SQLiteDatabaseLockedException -> "The database is busy\nAnother run of this plugin is writing to it"
        is android.database.sqlite.SQLiteCantOpenDatabaseException -> "The database can't be opened"
        is android.database.sqlite.SQLiteDiskIOException -> "The database can't be read or written"
        is android.database.sqlite.SQLiteOutOfMemoryException -> "There isn't enough memory for this statement"
        else -> plain(e.message, file.path)
    }

    /** [message] of Android's, `no such table: x (code 1 SQLITE_ERROR): , while compiling: SELECT …`, as `no such table: x`. */
    internal fun plain(message: String?, path: String): String = message.orEmpty()
        .substringBefore(", while compiling: ").replace(CODE, "").replace(path, "the database")
        .trim().trimEnd(':', ',', ' ').ifEmpty { "The statement failed" }

    private val CODE = Regex("""\s*\(code -?\d+[^)]*\)(?:: ,)?""")

    /** With less than this left on the phone, a full database is a full phone. */
    private const val ROOM = 8L * 1024 * 1024
}
