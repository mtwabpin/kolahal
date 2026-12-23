// LAST_UPDATED: [2026-12-23 Wed 19:48]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteException
import com.mtwabpin.kolahal.BuildConfig

/**
 * Work whose failure must not stop what comes after it (setting reminders again at start, scheduling
 * scripts and feeds), but must not go unseen either: a reminder not set again after a reboot doesn't
 * fire.
 *
 * [run] does the work. On failure, it logs one error line naming `what` failed and why, at most once
 * a day for each `what`, so a step that fails at every start doesn't fill the log. [storing] is for a write that nobody
 * asked for, where only the phone's storage may fail.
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
     * Runs [block], which reads or writes the database on a thread where nothing catches what it throws. A full phone, a
     * locked database or a file that can't be read is logged as [run] does, and Kolahal goes on without that write. So is
     * any other error of SQLite's, a fault in our own SQL too. Every other failure still stops Kolahal. With [strict], these
     * do too: a build for developers hides none.
     */
    inline fun storing(context: Context, what: String, strict: Boolean = BuildConfig.DEV_BUILD, block: () -> Unit) {
        try {
            block()
        } catch (e: SQLiteException) {
            if (strict) throw e
            report(context, what, e)
        }
    }

    /** Logs that [what] failed with [e], once a day for each [what]. Reporting never throws. */
    fun report(context: Context, what: String, e: Throwable) {
        runCatching {
            val store = KvStore(context, Stores.WORKER)
            val key = "failed:$what"
            val today = java.time.LocalDate.now().toString()
            if (store.get(key) == today) return
            store.set(key, today)
            val reason = e.message?.lines()?.firstOrNull { it.isNotBlank() }?.take(160)
                ?: e.javaClass.simpleName
            LogRepository.get(context).add(LogKind.ERROR, "$what failed: $reason")
        }
    }
}
