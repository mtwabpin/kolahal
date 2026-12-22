// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock

/**
 * Who may have a plugin's database open. Any number of runs at once ([enter], [leave]), or one that handles the file as a
 * whole, with every connection closed ([alone]): runs are in the `:script` process, and home copies, moves and deletes.
 *
 * Between the two processes, the ranges of one lock file say it, two bytes for each plugin: the first is locked by those
 * who have the database open (shared) or alone, the second by who waits to be alone, so that runs that follow one
 * another can't keep it waiting ([wanted]). Android frees the locks of a process that dies. SQLite's own locks can't
 * serve here: they don't tell that a connection is open, and closing any other stream of the file drops them.
 *
 * Within a process a lock is held once, whoever asks, so [Slot] counts.
 */
internal object DbGate {
    private class Slot {
        /** The runs of this process that have the database open. */
        var open = 0
        var alone = false

        /** Those of this process that wait to be alone, or are. */
        var waiting = 0
        var lock: FileLock? = null
        var want: FileLock? = null
    }

    private const val STEP_MS = 10L
    private const val FILE = "plugin-databases.lock"

    private val slots = HashMap<Long, Slot>()
    private var channel: FileChannel? = null

    /** The lock file, open for as long as the process: closing it would drop every lock. In no backup, and never deleted. */
    private fun channel(context: Context): FileChannel =
        channel ?: RandomAccessFile(File(context.noBackupFilesDir, FILE), "rw").channel.also { channel = it }

    /** Waits up to [waitMs] until the plugin's database may be opened. Whether it may: then [leave] once it is closed. */
    fun enter(context: Context, id: Long, waitMs: Long): Boolean = until(waitMs) {
        synchronized(this) {
            val slot = slots.getOrPut(id) { Slot() }
            if (slot.alone || slot.waiting > 0 || wantedElsewhere(context, id)) return@synchronized false
            if (slot.open == 0) slot.lock = channel(context).tryLock(id * 2, 1, true) ?: return@synchronized false
            slot.open++
            true
        }
    }

    /** The database that [enter] let open is closed. */
    fun leave(id: Long) = synchronized(this) {
        val slot = slots.getValue(id)
        slot.open--
        if (slot.open == 0) free(slot)
    }

    /** Whether somebody waits to be alone. A run that has the database open asks this between its calls, and closes it. */
    fun wanted(context: Context, id: Long): Boolean = synchronized(this) {
        (slots[id]?.waiting ?: 0) > 0 || wantedElsewhere(context, id)
    }

    /** Only when nobody in this process waits: it would hold the lock itself. */
    private fun wantedElsewhere(context: Context, id: Long): Boolean {
        val lock = channel(context).tryLock(id * 2 + 1, 1, true) ?: return true
        lock.release()
        return false
    }

    /** Runs [block] while nobody has the database open, after waiting up to [waitMs]. Null, with nothing run, when somebody still has. */
    fun <T> alone(context: Context, id: Long, waitMs: Long, block: () -> T): Got<T>? {
        val slot = synchronized(this) { slots.getOrPut(id) { Slot() }.also { it.waiting++ } }
        var got = false
        try {
            got = until(waitMs) {
                synchronized(this) {
                    // Held by one of this process at a time. The other process may hold it: the next step asks again.
                    if (slot.want == null) slot.want = channel(context).tryLock(id * 2 + 1, 1, false)
                    if (slot.alone || slot.open > 0) return@synchronized false
                    slot.lock = channel(context).tryLock(id * 2, 1, false) ?: return@synchronized false
                    slot.alone = true
                    true
                }
            }
            return if (got) Got(block()) else null
        } finally {
            synchronized(this) {
                if (got) {
                    slot.alone = false
                    free(slot)
                }
                slot.waiting--
                if (slot.waiting == 0) {
                    slot.want?.release()
                    slot.want = null
                }
            }
        }
    }

    /** What [alone] ran gave back, which may be null. */
    class Got<T>(val value: T)

    private fun free(slot: Slot) {
        slot.lock?.release()
        slot.lock = null
    }

    /** Asks [step] every few milliseconds until it says yes, for [waitMs] at most. It is asked once at least. */
    private inline fun until(waitMs: Long, step: () -> Boolean): Boolean {
        val end = System.nanoTime() + waitMs * 1_000_000
        while (true) {
            if (step()) return true
            if (System.nanoTime() >= end) return false
            Thread.sleep(STEP_MS)
        }
    }
}
