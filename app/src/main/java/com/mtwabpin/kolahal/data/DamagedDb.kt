// LAST_UPDATED: [2026-12-25 Fri 00:54]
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
 *   path has a sound file, which stays, and it opens that. A slow thread of the first process does the same.
 * - Both find it at once: the second waits. Then the path has a sound file, or none yet, and nothing is moved.
 * - One is making the new file while the other finds the damage: that one waits until the file is whole.
 * - The other never reads the damaged page: it would go on writing to the old file. [KeptDb] sees that the path has
 *   another file, and opens that.
 * - Nobody closes the old file, in either process ([letGo]). A thread may be in the middle of using it. And who closes a
 *   file last deletes its `-wal`, which an older Android's SQLite may do by path too: that is the new one's by then.
 * - It is met in the middle of an upgrade: the upgrade fails, the file is moved, and the opening starts again.
 * - A false alarm (a read that went wrong once, the wrong file): the check finds nothing, and nothing is moved. The same
 *   when the check can't be made, or the other process can't be waited for.
 *
 * While a damaged database waits for its owner ([held]), nothing that follows from the empty one may delete what is left
 * elsewhere: plugins' databases, older backups, a plugin folder's files. A full import ends that, unless the backup was made
 * meanwhile and so lacks the same ([Backup.DAMAGED]). So do `backup start-over` ([startOver]) and bringing back the safety
 * copy ([SafetyCopy.bringBack]). The moved files stay after it too.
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

    /**
     * How long an opening, or one who found damage, waits for the other process: as long as SQLite waits for a lock.
     * After it waited for nothing, nobody waits again for [NO_WAIT_MS].
     */
    private const val WAIT_MS = 2_500L
    private const val NO_WAIT_MS = 30_000L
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

    /**
     * The log's line about the damaged database [name], while it is [held] ([LogRepository.tellDamaged]). [copyOf]: the day of
     * the newest safety copy ([SafetyCopy]), when there is one. A tap shows what it has then.
     */
    internal fun line(name: String, copyOf: String? = null): String =
        (if (name == FEEDS) "The feeds' database was damaged\nFeeds, their items and what you saved start empty"
        else "Kolahal's database was damaged\nNotes, todos, reminders, plugins and the log start empty") +
            "\nThe damaged file is kept\n" +
            (if (copyOf == null) "Tap for Settings → Backup → Import a backup\nWithout a backup, run '$START_OVER'"
            else "Tap to see what the safety copy of $copyOf has\nOr use Settings → Backup → Import a backup\nWithout either, run '$START_OVER'")

    /** What a backup made while a database is [held] says of itself, wherever it is made. */
    internal const val WITHOUT = "Without what was in the damaged database"

    internal const val START_OVER = "backup start-over"

    /** Shows what the newest safety copy has, and then asks ([SafetyCopy]). */
    internal const val SAFETY_COPY = "backup safety-copy"

    // ---- when damage is found --------------------------------------------------------------

    /**
     * For the database [name]: Android calls it with the connection that met the damage, on any thread of either process.
     * It leaves that connection open. [KeptDb] opens the new file at the next use, once the old one was moved.
     */
    internal fun handler(context: Context, name: String) = DatabaseErrorHandler { met(context, name) }

    /** Someone met damage in the database [name]: moves it when that is so. */
    internal fun met(context: Context, name: String) {
        Log.e(TAG, "$name: SQLite found damage")
        // Without its file there is no lock, and without the lock nothing is moved.
        val lock = lockFile(context, name)
        if (!make(lock)) {
            Reserve.giveUp(context)
            if (!make(lock)) {
                makeRoom(context)
                make(lock)
            }
        }
        alone(context, name) { alone ->
            if (alone) setAside(context, name)
            gates.getValue(name).met++
        }
    }

    /** How often damage was met in the database [name], by this process. */
    internal fun timesMet(name: String): Int = gates[name]?.met ?: 0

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
     * couldn't be read (10) or had no room in memory (7): the next read may work. A file that ends before its page (522, one
     * of the kinds of 10) is damaged. SQLite writes both `error code=10` and `error code 10`.
     */
    internal fun tellsOfDamage(line: String): Boolean {
        if (line == "ok") return false
        val code = ERROR.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return true
        return code == 522 || code and 0xff !in setOf(7, 10)
    }

    private val ERROR = Regex("""error code[= ](\d+)""")

    /** Whether the whole of [file], a database that nobody writes, can be read and makes sense. False too when that can't be told. */
    internal fun isSound(file: File): Boolean = try {
        reader(file).use { db -> db.rawQuery("PRAGMA quick_check(1)", null).use { it.moveToFirst() && it.getString(0) == "ok" } }
    } catch (_: SQLiteException) {
        false
    }

    /** A connection that only reads, and leaves the file alone whatever it finds. */
    internal fun reader(file: File): SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, DatabaseErrorHandler { })

    /** The connections to moved files that this process still had. Never closed, and held here, as Android closes a lost one. */
    private val left = ArrayList<SQLiteDatabase>()

    /** [db]'s file was moved. Its [KeptDb] closes it after this, and it stays open all the same, for the threads that use it. */
    internal fun letGo(db: SQLiteDatabase) = synchronized(left) {
        db.acquireReference()
        left += db
    }

    /**
     * Frees what the phone can do without: the cache, whose pictures and files are fetched or made again. Opening a database
     * needs a little room. A move needs none, but the new database after it does, and Android's way would have given it the
     * damaged one's.
     */
    internal fun makeRoom(context: Context) {
        Log.w(TAG, "no room to open a database: the cache is emptied")
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    // ---- one at a time ---------------------------------------------------------------------

    /** Held in this process by one thread at a time ([mine]), and against the other process ([theirs]). */
    private class Gate {
        val mine = ReentrantLock()

        // The rest is written only by who has [mine].
        var theirs: FileLock? = null

        /** When someone waited for the other process for nothing ([System.nanoTime]). */
        var waitedAt: Long? = null

        @Volatile
        var met = 0
    }

    private val gates = ConcurrentHashMap<String, Gate>()

    /** In no backup, and never deleted. */
    private fun lockFile(context: Context, name: String) = File(context.noBackupFilesDir, "$name.lock")

    /** Makes the empty [file] if it isn't there. Returns whether it is there. */
    private fun make(file: File): Boolean = file.exists() || try {
        file.createNewFile()
        true
    } catch (_: IOException) {
        false
    }

    /**
     * Runs [block] while nobody else opens, checks or moves the database [name], in this process or the other. It is told
     * whether that is so: false when the other process can't be waited for, or the lock file can't be opened. An opening
     * goes on then, as no lock may keep home from starting. A thread that is in here may come in again: Android finds
     * damage while it opens.
     *
     * [already] is asked once this process's other threads are done, before the other process is waited for: what one of
     * them did may be all that [block] was for. Then that is returned, and [block] doesn't run.
     */
    internal fun <T : Any> alone(context: Context, name: String, already: () -> T? = { null }, block: (Boolean) -> T): T {
        val gate = gates.computeIfAbsent(name) { Gate() }
        return gate.mine.withLock {
            if (gate.mine.holdCount > 1) return@withLock block(gate.theirs != null)
            already()?.let { return@withLock it }
            val channel = try {
                RandomAccessFile(lockFile(context, name), "rw").channel
            } catch (_: IOException) {
                null
            }
            try {
                gate.theirs = channel?.let { lock(it, gate) }
                block(gate.theirs != null)
            } finally {
                gate.theirs = null
                // Frees the lock too, as Android does when a process dies.
                channel?.close()
            }
        }
    }

    private fun lock(channel: FileChannel, gate: Gate): FileLock? {
        val start = System.nanoTime()
        val waits = gate.waitedAt?.let { start - it > NO_WAIT_MS * 1_000_000 } ?: true
        val end = if (waits) start + WAIT_MS * 1_000_000 else start
        while (true) {
            try {
                channel.tryLock()?.let {
                    gate.waitedAt = null
                    return it
                }
            } catch (_: IOException) {
                return null
            }
            if (System.nanoTime() >= end) {
                if (waits) gate.waitedAt = System.nanoTime()
                return null
            }
            Thread.sleep(STEP_MS)
        }
    }
}
