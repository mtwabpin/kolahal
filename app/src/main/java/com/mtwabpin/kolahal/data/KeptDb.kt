// LAST_UPDATED: [2026-12-23 Wed 19:36]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteOpenHelper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os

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
    private class Opened(val db: SQLiteDatabase, val inode: Long?) {
        @Volatile
        var lookedAt = SystemClock.elapsedRealtime()
    }

    @Volatile
    private var opened: Opened? = null

    override fun getWritableDatabase(): SQLiteDatabase = get(writable = true)
    override fun getReadableDatabase(): SQLiteDatabase = get(writable = false)

    private fun get(writable: Boolean): SQLiteDatabase {
        val now = opened?.takeIf { it.db.isOpen && (!writable || !it.db.isReadOnly) }
        if (now != null && !isReplaced(now)) return now.db
        return DamagedDb.alone(app, name) {
            if (now != null && opened === now) {
                DamagedDb.keepOpen(app, name)
                close()
            }
            val db = try {
                open(writable)
            } catch (_: SQLiteDatabaseCorruptException) {
                // Met just after opening, as the version was read or the tables were upgraded. The file is set aside by now.
                open(writable)
            }
            if (opened?.db !== db) {
                // Made while there is room for a folder: the move itself needs none.
                DamagedDb.folder(app).mkdirs()
                opened = Opened(db, inode())
                if (DamagedDb.held(app, name)) tell()
            }
            db
        }
    }

    private fun open(writable: Boolean): SQLiteDatabase =
        if (writable) super.getWritableDatabase() else super.getReadableDatabase()

    /**
     * Whether the other process set the file aside that [now] has open, and made a new one. It looks once a second at
     * most. Not in the middle of this thread's transaction, which ends in the file it began in.
     */
    private fun isReplaced(now: Opened): Boolean {
        val time = SystemClock.elapsedRealtime()
        if (time - now.lookedAt < LOOK_MS) return false
        now.lookedAt = time
        val there = inode() ?: return false
        return now.inode != null && there != now.inode && !now.db.inTransaction()
    }

    /** Which file is at the path, or null when there is none. */
    private fun inode(): Long? = try {
        Os.stat(app.getDatabasePath(name).path).st_ino
    } catch (_: ErrnoException) {
        null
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
    }
}
