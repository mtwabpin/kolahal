// LAST_UPDATED: [2026-12-23 Wed 16:35]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import kotlinx.coroutines.delay
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * What one command of a `&&` line ([com.mtwabpin.kolahal.commands.Chains]) did: whether it logged an
 * error, and the work it left running. That work is a block on another thread (a download, a
 * calculation) or a WorkManager run (a script, a feed fetch).
 *
 * The command runs [during] a watch. [LogRepository] notes each error line added on that thread
 * ([noteError]). Whoever hands work on notes it: [jobStarted] and [jobEnded] around a block that runs
 * [during] the same watch, [workQueued] for a WorkManager run.
 */
class WorkWatch {
    private val errors = AtomicInteger()
    private val jobs = AtomicInteger()
    private val works = ConcurrentLinkedQueue<UUID>()

    fun noteError() {
        errors.incrementAndGet()
    }

    /** The command was stopped on request: the commands after it don't run, as after an error, and no line says so. */
    fun noteStopped() = noteError()

    fun jobStarted() {
        jobs.incrementAndGet()
    }

    fun jobEnded() {
        jobs.decrementAndGet()
    }

    fun workQueued(id: UUID) {
        works += id
    }

    /** Whether an error line was added, a WorkManager run failed, or it was stopped ([noteStopped]). */
    val erred: Boolean get() = errors.get() > 0

    /** Whether work it started may still be running. */
    val busy: Boolean get() = jobs.get() > 0 || works.isNotEmpty()

    /**
     * Waits until the work has ended, at most until [untilMs] (the clock's time). Returns false when
     * it is still running then. [ended] says how a WorkManager run is: null while it waits or runs,
     * true when it succeeded, false when it failed or was cancelled ([erred] then).
     */
    suspend fun await(
        untilMs: Long,
        ended: (UUID) -> Boolean?,
        now: () -> Long = System::currentTimeMillis,
    ): Boolean {
        while (true) {
            for (id in works) {
                val ok = ended(id) ?: continue
                if (!ok) noteError()
                works.remove(id)
            }
            if (!busy) return true
            if (now() >= untilMs) return false
            delay(POLL_MS)
        }
    }

    companion object {
        private const val POLL_MS = 150L
        private val current = ThreadLocal<WorkWatch?>()

        /** The watch of the command running on this thread, if it is part of a `&&` line. */
        val now: WorkWatch? get() = current.get()

        /** Runs [block] with [watch] as this thread's ([now]). */
        fun <T> during(watch: WorkWatch?, block: () -> T): T {
            val previous = current.get()
            current.set(watch)
            try {
                return block()
            } finally {
                current.set(previous)
            }
        }
    }
}
