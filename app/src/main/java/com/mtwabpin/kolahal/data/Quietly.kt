// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteReadOnlyDatabaseException

/**
 * Work whose failure must not stop what comes after it (setting reminders again at start, scheduling
 * scripts and feeds), but must not go unseen either: a reminder not set again after a reboot doesn't
 * fire.
 *
 * [run] does the work. On failure, it logs one error line naming `what` failed and why, at most once
 * a day for each `what`, so a step that fails at every start doesn't fill the log. [storing] is for the database, where
 * only the phone may fail ([isPhones]).
 */
object Quietly {

    fun run(context: Context, what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            report(context, what, e)
        }
    }

    /**
     * Runs [block], which reads or writes the database on a thread where nothing catches what it throws. When the phone is at
     * fault ([isPhones]), that is logged as [run] does, and Kolahal goes on without that read or write. Every other failure
     * still stops Kolahal, a fault in our own SQL too.
     */
    inline fun storing(context: Context, what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: SQLiteException) {
            if (!isPhones(e)) throw e
            report(context, what, e)
        }
    }

    /**
     * Whether [e] is the phone's, not a fault in our code: its storage is full or can't be read or written, it has no memory
     * left, or the database is locked or damaged.
     *
     * After most of these SQLite ends the transaction itself. Android then ends it once more, and throws what SQLite says to
     * that in place of the first error ([ENDED]).
     */
    fun isPhones(e: Throwable): Boolean = when (e) {
        is SQLiteFullException, is SQLiteDiskIOException, is SQLiteCantOpenDatabaseException, is SQLiteReadOnlyDatabaseException,
        is SQLiteOutOfMemoryException, is SQLiteDatabaseLockedException, is SQLiteDatabaseCorruptException -> true
        else -> e is SQLiteException && ENDED in e.message.orEmpty()
    }

    /** Whether [e] may be there because the phone has no room left: SQLite has several errors for that. */
    internal fun mayLackRoom(e: Throwable): Boolean =
        isPhones(e) && e !is SQLiteDatabaseCorruptException && e !is SQLiteDatabaseLockedException && e !is SQLiteOutOfMemoryException

    private const val ENDED = "cannot rollback - no transaction is active"

    /** Logs that [what] failed with [e], once a day for each [what]. Reporting never throws. */
    fun report(context: Context, what: String, e: Throwable) {
        runCatching {
            val store = KvStore(context, Stores.WORKER)
            val key = "failed:$what"
            val today = java.time.LocalDate.now().toString()
            if (store.get(key) == today) return
            store.set(key, today)
            val reason = e.message?.lines()?.firstOrNull { it.isNotBlank() }?.takeWhole(160)
                ?: e.javaClass.simpleName
            LogRepository.get(context).add(LogKind.ERROR, "$what failed: $reason")
        }
    }
}
