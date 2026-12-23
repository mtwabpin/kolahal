// LAST_UPDATED: [2026-12-23 Wed 19:48]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.BuildConfig

/**
 * The log's marks: where its view starts and what you've seen, as line ids, and two facts about it.
 * - [CLEARED_UP_TO]: `clear` hid the lines up to here. [PURGE_UP_TO]: those lines go for good once
 *   the clear's undo expires.
 * - [HIDDEN_UP_TO]: lines up to here are out of view (`fresh`, `log.fresh`) until shown again.
 * - [SEEN_UP_TO]: the newest line seen when home was left, for unread markers.
 * - [HISTORY_FROM]: ↑ recall starts after here (`clear history`).
 * - [TRIMMED_AT]: when the log was last trimmed (ms). [FILTER]: `log only …`, kept for the next start.
 *
 * They live in kolahal.db beside the lines they point at (kv scope [Stores.LOG_MARKS]). A backup and a
 * move to a new phone carry both together, and both processes read the same values.
 *
 * Home reads them for each page of the log and changes them on leaving home and from the filter bar,
 * on the main thread. So with [inMemory] (the main process) they work as preferences do:
 * - they are kept in memory, read ahead on a thread of their own;
 * - a change goes to memory at once, then to the database on that thread, in order ([set]).
 * Only the main process changes them. The :script process reads the database each time, so it sees a
 * change a moment later.
 *
 * With a database that can't be read or written (a full phone), home goes on, except in a build for developers ([strict]):
 * - without the stored marks, it shows the log with the changes made since, and reads the stored ones again next time;
 * - a change that wasn't stored goes with the next one.
 *
 * Never call [restored] or [replaceAll] from inside a database transaction: they take this object's
 * lock, then a transaction of their own. A thread holding a transaction while it waits for the lock
 * could deadlock with one that holds the lock and waits for the database.
 */
class LogMarks internal constructor(
    context: Context,
    private val inMemory: Boolean,
    private val strict: Boolean = BuildConfig.DEV_BUILD,
    private val kv: KvStore = KvStore(context.applicationContext, Stores.LOG_MARKS),
    private val read: () -> Map<String, String> = kv::all,
    private val write: (Map<String, String?>) -> Unit = kv::setAll,
) {
    private val app = context.applicationContext
    private val lock = Any()
    private var memory: MutableMap<String, String>? = null

    /** Under [lock]: the changes made while the stored marks couldn't be read. */
    private val pending = HashMap<String, String?>()

    /** Under [lock]: whether that was reported. */
    private var told = false

    /** On the thread of [writes]: the changes that couldn't be stored yet. */
    private val unsaved = HashMap<String, String?>()

    /** The main process's database work for the marks: one task at a time, in order. */
    private val writes = if (inMemory) java.util.concurrent.Executors.newSingleThreadExecutor {
        Thread(
            it,
            "log-marks"
        )
    } else null

    init {
        // Read ahead, so the first read on the main thread doesn't open the database there.
        writes?.execute { synchronized(lock) { loaded() } }
    }

    /** Under [lock]: the marks in memory, read the first time. Not kept when they can't be read. */
    private fun loaded(): MutableMap<String, String> {
        memory?.let { return it }
        val stored = try {
            read()
        } catch (e: SQLiteException) {
            if (strict) throw e
            // Off this thread, as home's main thread may be here.
            if (!told) writes?.execute { Quietly.report(app, "Reading where the log starts", e) }
            told = true
            return HashMap<String, String>().also { change(it, pending) }
        }
        return HashMap(stored).also {
            change(it, pending)
            pending.clear()
            memory = it
        }
    }

    private fun change(marks: MutableMap<String, String>, changes: Map<String, String?>) =
        changes.forEach { (k, v) -> if (v == null) marks.remove(k) else marks[k] = v }

    fun string(key: String): String? =
        if (inMemory) synchronized(lock) { loaded()[key] } else kv.get(key)

    fun long(key: String, default: Long = 0L): Long = string(key)?.toLongOrNull() ?: default

    /**
     * Sets [values] together, in one transaction. A null value removes its mark. In the main process,
     * memory changes at once and the database a moment later, off the calling thread: home calls this
     * on the main thread.
     */
    fun set(vararg values: Pair<String, Any?>) {
        val strings = values.associate { (k, v) -> k to v?.toString() }
        val writes = writes ?: return write(strings)
        synchronized(lock) {
            change(loaded(), strings)
            if (memory == null) pending += strings
            // Queued under the lock, so the database gets the changes in the order memory did.
            writes.execute {
                unsaved += strings
                Quietly.storing(app, "Saving where the log starts", strict) {
                    write(unsaved)
                    unsaved.clear()
                }
            }
        }
    }

    /** Waits until every change made so far was written, or couldn't be: such a one goes with the next change. Not on the main thread. */
    fun flush() {
        writes?.submit {}?.get()
    }

    /** Under [lock], once [flush] is done: a restore's marks take the place of every change made before it. */
    private fun forget() {
        memory = null
        pending.clear()
        writes?.execute { unsaved.clear() }
    }

    /**
     * After a restore: the marks the backup brought, now with no id past [newest], the newest line in the
     * log. The lines past a mark stayed behind or are gone; left as it is, the mark would hide the next
     * lines logged.
     */
    fun restored(newest: Long) {
        flush()
        synchronized(lock) {
            kv.setAll(clamped(kv.all(), newest))
            forget()
        }
    }

    /** Every mark, for a test to put back after it ([replaceAll]). */
    @VisibleForTesting
    internal fun all(): Map<String, String> =
        synchronized(lock) { if (inMemory) HashMap(loaded()) else kv.all() }

    /** Puts back what [all] gave: a mark not in [values] goes. */
    @VisibleForTesting
    internal fun replaceAll(values: Map<String, String>) {
        flush()
        synchronized(lock) {
            kv.setAll(kv.all().keys.associateWith { null } + values)
            forget()
        }
    }

    companion object {
        const val CLEARED_UP_TO = "cleared_up_to"
        const val HIDDEN_UP_TO = "hidden_up_to"
        const val PURGE_UP_TO = "purge_up_to"
        const val SEEN_UP_TO = "seen_up_to"
        const val HISTORY_FROM = "history_from"
        const val TRIMMED_AT = "trimmed_at"
        const val FILTER = "filter"

        /** The marks that are line ids. */
        val ID_KEYS = setOf(CLEARED_UP_TO, HIDDEN_UP_TO, PURGE_UP_TO, SEEN_UP_TO, HISTORY_FROM)

        /**
         * What to change in [marks] so that no id is past [newest]: an id past it comes down to it, and
         * one that isn't a number goes (null). A time and the filter aren't ids, and stay.
         */
        internal fun clamped(marks: Map<String, String>, newest: Long): Map<String, String?> =
            marks.mapNotNull { (key, value) ->
                if (key !in ID_KEYS) return@mapNotNull null
                val id = value.toLongOrNull() ?: return@mapNotNull key to null
                if (id > newest) key to newest.toString() else null
            }.toMap()
    }
}
