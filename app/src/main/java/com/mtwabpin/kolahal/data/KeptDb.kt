// LAST_UPDATED: [2026-12-23 Wed 20:01]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants

/**
 * A database of Kolahal's own: kolahal.db ([Db]) and feeds.db ([com.mtwabpin.kolahal.feeds.FeedDb]). Home and the
 * `:script` process both open it, in WAL mode. When it is damaged, it is set aside, not deleted ([DamagedDb]).
 */
abstract class KeptDb(context: Context, protected val name: String, version: Int) :
    SQLiteOpenHelper(context.applicationContext, name, null, version, DamagedDb.handler(context.applicationContext, name)) {
    protected val app: Context = context.applicationContext

    // WAL from the moment it opens. Turned on only after opening (onConfigure), Android first tried
    // to set its default mode, and logged "database is locked" when the other process had it open.
    init {
        setWriteAheadLoggingEnabled(true)
    }

    /** The open database, and which file that is ([inode]): the path may come to have another. */
    private class Opened(val db: SQLiteDatabase, val inode: Long?, @Volatile var timesMet: Int) {
        @Volatile
        var lookedAt = SystemClock.elapsedRealtime()

        /** Once the path has another file, or none. */
        @Volatile
        var isReplaced = false
    }

    @Volatile
    private var opened: Opened? = null

    override fun getWritableDatabase(): SQLiteDatabase = get(writable = true)
    override fun getReadableDatabase(): SQLiteDatabase = get(writable = false)

    private fun get(writable: Boolean): SQLiteDatabase =
        current(writable) ?: DamagedDb.alone(app, name, already = { current(writable) }) {
            opened?.takeIf { it.db.isOpen && it.isReplaced }?.let {
                DamagedDb.letGo(it.db)
                close()
                opened = null
            }
            val db = openAnyway(writable)
            if (opened?.db !== db) {
                // Made while there is room for a folder: the move itself needs none.
                DamagedDb.folder(app).mkdirs()
                opened = Opened(db, inode(), DamagedDb.timesMet(name))
                if (DamagedDb.held(app, name)) tell()
            }
            db
        }

    /** The database when it is open, for writing if asked, and still the one at the path. */
    private fun current(writable: Boolean): SQLiteDatabase? =
        opened?.takeIf { it.db.isOpen && (!writable || !it.db.isReadOnly) && !isReplaced(it) }?.db

    /**
     * Opens the file at the path. When that fails, it tries again, once for each of these:
     * - Damage was met after the file opened, as its version was read or its tables were upgraded. It is set aside by then,
     *   and the next try makes a new one.
     * - There is no room. SQLite needs some to open any database, and the new one after damage needs its own. The [Reserve]
     *   is given up, and then the cache.
     */
    private fun openAnyway(writable: Boolean): SQLiteDatabase {
        val before = DamagedDb.moved(app, name).size
        var newFile = false
        var reserve = true
        var cache = true
        while (true) try {
            // Also when it is only to be read, as Android does: if it fails, Android's own second try would hide why.
            return super.getWritableDatabase()
        } catch (e: SQLiteException) {
            // Android tells its handler of most damage, but not of what it meets as it prepares a statement.
            if (e is SQLiteDatabaseCorruptException && !newFile && DamagedDb.moved(app, name).size == before) DamagedDb.met(app, name)
            when {
                !newFile && (e is SQLiteDatabaseCorruptException || DamagedDb.moved(app, name).size > before) -> newFile = true
                reserve && Quietly.mayLackRoom(e) -> {
                    reserve = false
                    Reserve.giveUp(app)
                }

                cache && Quietly.mayLackRoom(e) -> {
                    cache = false
                    DamagedDb.makeRoom(app)
                }

                writable -> throw e
                // One that can't be written may still be read.
                else -> return try {
                    super.getReadableDatabase()
                } catch (_: SQLiteException) {
                    throw e
                }
            }
        }
    }

    /**
     * Whether the file that [now] has open was set aside, by this process or the other. It looks once a second at most, and
     * at once after this process met damage. Not in the middle of this thread's transaction, which ends in the file it
     * began in.
     */
    private fun isReplaced(now: Opened): Boolean {
        if (!now.isReplaced) {
            val time = SystemClock.elapsedRealtime()
            val timesMet = DamagedDb.timesMet(name)
            if (timesMet == now.timesMet && time - now.lookedAt < LOOK_MS) return false
            now.timesMet = timesMet
            now.lookedAt = time
            val there = inode()
            now.isReplaced = now.inode != null && there != null && there != now.inode
        }
        return now.isReplaced && !now.db.inTransaction()
    }

    /** Which file is at the path: [NONE] when there is none, null when that can't be told. */
    private fun inode(): Long? = try {
        Os.stat(app.getDatabasePath(name).path).st_ino
    } catch (e: ErrnoException) {
        if (e.errno == OsConstants.ENOENT) NONE else null
    }

    /** On a thread of its own: the log is in a [KeptDb] too, which may be the one being opened. */
    private fun tell() = Thread({ runCatching { LogRepository.get(app).tellDamaged(name) } }, "damaged-db").start()

    /**
     * In [onCreate]: makes ids go on above those of a database that was set aside, so that none comes back. An alarm, a
     * plugin's own database (`databases/plugins/<id>.db`) or a mark in home's memory may still name an old one. Nobody can
     * ask the damaged file for its ids, so they go on from the time: from the seconds since 1970 for the [fast] table, from
     * the minutes for [slow] ones, to which nobody adds a row a minute for years. [above]: a table's ids known to be in use.
     */
    protected fun startIdsAboveDamaged(db: SQLiteDatabase, fast: String, slow: List<String>, above: Map<String, Long>) {
        if (DamagedDb.moved(app, name).isEmpty()) return
        val seconds = System.currentTimeMillis() / 1_000
        for (table in slow + fast) {
            val from = maxOf(if (table == fast) seconds else seconds / 60, above[table] ?: 0)
            db.execSQL("INSERT INTO sqlite_sequence (name, seq) VALUES (?, ?)", arrayOf<Any>(table, from))
        }
    }

    private companion object {
        const val LOOK_MS = 1_000L

        /** No file has this number. */
        const val NONE = 0L
    }
}
