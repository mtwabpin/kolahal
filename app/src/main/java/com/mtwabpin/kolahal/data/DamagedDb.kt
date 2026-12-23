// LAST_UPDATED: [2026-12-23 Wed 19:36]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * What happens to a [KeptDb] in which SQLite finds a damaged page. Android would delete the file. Here it is moved to
 * `databases/damaged/`, with the time in its name and with its `-wal` and `-shm`, and an empty one takes its place.
 *
 * Android names the database by its path, and home and `:script` both have it open. A process that finds the damage may
 * have the moved file open, while the path has the new, sound one. So nobody moves what is at the path before it is
 * checked there ([isDamaged]), and the check, the move and every opening wait for each other ([alone]). The orders:
 * - One process finds it, moves it and opens a new one. The other finds it later, in the old file it still has open: the
 *   path has a sound file, which stays. It only closes the old one. A slow thread of the first process does the same.
 * - Both find it at once: the second waits. Then the path has a sound file, or none yet, and nothing is moved.
 * - One is making the new file while the other finds the damage: that one waits until the file is whole.
 * - The other never reads the damaged page: it would go on writing to the old file. [KeptDb] sees that the path has
 *   another file, and opens that.
 * - The one that closes the old file last must not delete the new one's `-wal`, as an older Android's SQLite may do, by path
 *   too: [keepOpen] sees to it that nobody is the last.
 * - A false alarm (a read that went wrong once, the wrong file): the check finds nothing, and nothing is moved. The same
 *   when the check can't be made, or the other process can't be waited for.
 *
 * While a damaged database waits for its owner ([held]), nothing that follows from the empty one may delete what is left
 * elsewhere: plugins' databases, older backups, a plugin folder's files. A full import ends that, or `backup start-over`
 * ([startOver]). The moved files stay after it too.
 */
object DamagedDb {
    const val MAIN = "kolahal.db"
    const val FEEDS = "feeds.db"

    /** Beside a moved database whose owner has imported a backup, or goes on without one. */
    private const val DONE = ".done"

    /** What SQLite keeps beside a database. */
    private val BESIDE = listOf("-wal", "-shm", "-journal")

    /** A moved database: `kolahal.db-20261223-201455-038`. */
    private val MOVED = Regex("""(.+)-\d{8}-\d{6}-\d{3}""")

    /** How long an opening, or one who found damage, waits for the other process. */
    private const val WAIT_MS = 5_000L
    private const val STEP_MS = 10L
    private const val TAG = "Kolahal"

    // ---- what is kept ----------------------------------------------------------------------

    /** Beside kolahal.db, so that a move is one rename, which needs no free space. It goes where kolahal.db goes (res/xml). */
    internal fun folder(context: Context): File = File(context.getDatabasePath(MAIN).parentFile, "damaged")

    /** The moved databases that were [name], oldest first. */
    internal fun moved(context: Context, name: String): List<File> =
        folder(context).listFiles().orEmpty().filter { movedFrom(it.name) == name }.sortedBy { it.name }

    /** The database that a file called [file] was, or null when it is none that was moved. */
    internal fun movedFrom(file: String): String? = MOVED.matchEntire(file)?.groupValues?.get(1)

    private fun done(moved: File) = File(moved.path + DONE)

    /** Whether one of [names] was damaged, and its owner has neither imported a backup nor said to go on without one. */
    fun held(context: Context, vararg names: String = arrayOf(MAIN, FEEDS)): Boolean =
        names.any { name -> moved(context, name).any { !done(it).exists() } }

    /** Ends [held]. Returns whether it held. The moved files stay. */
    fun startOver(context: Context, vararg names: String = arrayOf(MAIN, FEEDS)): Boolean {
        val waiting = names.flatMap { moved(context, it) }.filter { !done(it).exists() }
        waiting.forEach { done(it).createNewFile() }
        return waiting.isNotEmpty()
    }

    /** The log's line about the damaged database [name], while it is [held] ([LogRepository.tellDamaged]). */
    internal fun line(name: String): String =
        (if (name == FEEDS) "The feeds' database was damaged" else "Kolahal's database was damaged") +
            "\nIt was set aside, and an empty one is in use\nTap for Settings → Backup → Import a backup\nWithout a backup, run '$START_OVER'"

    internal const val START_OVER = "backup start-over"

    // ---- when damage is found --------------------------------------------------------------

    /** For the database [name]: Android calls it with the connection that met the damage, on any thread of either process. */
    internal fun handler(context: Context, name: String) = DatabaseErrorHandler { db ->
        Log.e(TAG, "$name: SQLite found damage")
        alone(context, name) { alone ->
            keepOpen(context, name)
            // One that isn't open was being opened. Android opens it again after this, and couldn't if it was closed here.
            if (db.isOpen) try {
                db.close()
            } catch (e: SQLiteException) {
                Log.w(TAG, "$name: closing it failed", e)
            }
            if (alone) setAside(context, name)
        }
    }

    /** Moves the database [name] to [folder] when it is there and damaged. Only under [alone]. */
    private fun setAside(context: Context, name: String) {
        val file = context.getDatabasePath(name)
        if (!file.exists() || !isDamaged(file)) return
        folder(context).mkdirs()
        val time = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
        val to = generateSequence(System.currentTimeMillis()) { it + 1 }
            .map { File(folder(context), "$name-${time.format(Date(it))}") }.first { !it.exists() }
        // The file itself last: a new one must never find the old `-wal`, whose pages SQLite could read into it.
        val moved = ArrayList<String>()
        for (end in BESIDE + "") {
            val from = File(file.path + end)
            if (!from.exists()) continue
            if (!from.renameTo(File(to.path + end))) {
                Log.e(TAG, "$name: it can't be moved")
                moved.forEach { File(to.path + it).renameTo(File(file.path + it)) }
                return
            }
            moved += end
        }
        Log.e(TAG, "$name: damaged, moved to ${to.name}")
        keepOpen(context, name)
    }

    /**
     * Whether the database [file] is damaged. False when that can't be told (it is locked, the phone can't read it now).
     * All of it is read, its indexes against their tables too, as SQLite reports an index that doesn't fit as damage. It
     * takes a second or so for a large one.
     */
    private fun isDamaged(file: File): Boolean = try {
        reader(file).use { db ->
            db.rawQuery("PRAGMA integrity_check(1)", null).use { it.moveToFirst() && tellsOfDamage(it.getString(0).orEmpty()) }
        }
    } catch (_: SQLiteDatabaseCorruptException) {
        true
    } catch (e: SQLiteException) {
        Log.w(TAG, "${file.name}: it can't be checked", e)
        false
    }

    /**
     * Whether [line], the first that SQLite's integrity_check gives, tells of damage. `ok` doesn't. Nor does a page that
     * couldn't be read (error 10) or had no room in memory (7): the next read may work. A file that ends before its page
     * (522, one of the kinds of 10) is damaged.
     */
    internal fun tellsOfDamage(line: String): Boolean {
        if (line == "ok") return false
        val code = ERROR.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return true
        return code == 522 || code and 0xff !in setOf(7, 10)
    }

    private val ERROR = Regex("""error code=(\d+)""")

    /** A connection that only reads, and leaves the file alone whatever it finds. */
    private fun reader(file: File): SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, DatabaseErrorHandler { })

    /** The moved databases this process has open for good, by file name. Null for one that can't be opened. */
    private val kept = HashMap<String, SQLiteDatabase?>()

    /**
     * Opens each moved database once more, until the process ends. Who closes a database last deletes its `-wal`. An
     * older Android's SQLite may do that at the path the database had, which is the new one's by then. With this connection
     * open, no other is the last. Before a connection to a moved file is closed, and before a new file is made.
     */
    internal fun keepOpen(context: Context, name: String) = synchronized(kept) {
        for (file in moved(context, name)) if (file.name !in kept) kept[file.name] = try {
            // The first read takes the lock that says it is open.
            reader(file).also { it.number("SELECT COUNT(*) FROM sqlite_master") }
        } catch (_: SQLiteException) {
            null
        }
    }

    // ---- one at a time ---------------------------------------------------------------------

    /** Held in this process by one thread at a time ([mine]), and against the other process ([theirs]). */
    private class Gate {
        val mine = ReentrantLock()
        var theirs: FileLock? = null
    }

    private val gates = ConcurrentHashMap<String, Gate>()

    /**
     * Runs [block] while nobody else opens, checks or moves the database [name], in this process or the other. It is told
     * whether that is so: false when the other process can't be waited for, or the lock file can't be opened. An opening
     * goes on then, as no lock may keep home from starting. A thread that is in here may come in again: Android finds
     * damage while it opens.
     */
    internal fun <T> alone(context: Context, name: String, block: (Boolean) -> T): T {
        val gate = gates.computeIfAbsent(name) { Gate() }
        return gate.mine.withLock {
            if (gate.mine.holdCount > 1) return@withLock block(gate.theirs != null)
            // In no backup, and never deleted.
            val channel = try {
                RandomAccessFile(File(context.noBackupFilesDir, "$name.lock"), "rw").channel
            } catch (_: IOException) {
                null
            }
            try {
                gate.theirs = channel?.let(::lock)
                block(gate.theirs != null)
            } finally {
                gate.theirs = null
                // Frees the lock too, as Android does when a process dies.
                channel?.close()
            }
        }
    }

    private fun lock(channel: FileChannel): FileLock? {
        val end = System.nanoTime() + WAIT_MS * 1_000_000
        while (true) {
            try {
                channel.tryLock()?.let { return it }
            } catch (_: IOException) {
                return null
            }
            if (System.nanoTime() >= end) return null
            Thread.sleep(STEP_MS)
        }
    }
}
