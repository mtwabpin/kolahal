// LAST_UPDATED: [2026-12-23 Wed 21:18]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mtwabpin.kolahal.data.Quietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Runs of one plugin that you start go in the order you asked for them: two quick taps on a list store what the
 * second one says last. WorkManager starts them in that order, but hands them to the `:script` process on
 * several threads, so a later one may arrive first. It then waits here for the one before it.
 *
 * | The run before                                        | This run                                      |
 * |-------------------------------------------------------|-----------------------------------------------|
 * | is here, going or waiting for its own turn            | waits until it has ended                      |
 * | has ended here, whichever way                         | goes                                          |
 * | isn't here, and WorkManager has it as ended or gone   | goes: its process died, say                   |
 * | isn't here, and WorkManager is about to start it      | waits until it comes                          |
 * | isn't here, and WorkManager starts it much later      | goes                                          |
 * | doesn't come in [LATE_MS]                             | goes: no run waits for one that never comes   |
 *
 * Each run carries the id of the one before it in its work, which WorkManager keeps when a process dies. The first
 * one after home's process started doesn't know it, and asks WorkManager for those that were asked for earlier
 * ([Place.ticket]). A run waits only for an earlier one, so two never wait for each other.
 *
 * Runs on a timer, an event or for a widget have queues of their own, and may wait for a network. They aren't in
 * this order.
 */
internal class RunOrder(private val ahead: Ahead, private val now: () -> Long = RunClock::now) {
    /** What WorkManager knows of the runs that aren't here. */
    interface Ahead {
        /** Whether the work [id] hasn't ended, and is about to run. */
        suspend fun coming(id: String): Boolean

        /** The works of [scriptId]'s runs that were asked for before [ticket] and haven't ended. */
        suspend fun earlier(scriptId: Long, ticket: Long): List<String>
    }

    /** Where a run of [scriptId] stands: its [ticket], higher for each run asked for, and the work [before] it, null when that isn't known. */
    class Place(val scriptId: Long, val ticket: Long, val before: String?)

    /** The runs in this process, by their work's id. */
    private val here = HashMap<String, CompletableJob>()

    /** Those that ended in this process, the oldest first. */
    private val ended = LinkedHashSet<String>()

    /** The run of the work [id] came to this process. The caller calls what this returns when it has ended, whichever way. */
    fun arrived(id: String): () -> Unit {
        val end = Job()
        synchronized(this) {
            ended -= id
            here[id] = end
        }
        return {
            synchronized(this) {
                // The same work may have come again meanwhile: then that one is here.
                if (here[id] === end) {
                    here -= id
                    ended += id
                    if (ended.size > KEPT) ended -= ended.first()
                }
            }
            end.complete()
        }
    }

    /** Returns when it is the turn of the run at [place]. */
    suspend fun turn(place: Place) {
        val until = now() + LATE_MS
        val before = place.before?.let { listOf(it) } ?: ahead.earlier(place.scriptId, place.ticket)
        for (id in before) passed(id, until)
    }

    private suspend fun passed(id: String, until: Long) {
        while (true) {
            val (over, run) = synchronized(this) { (id in ended) to here[id] }
            if (over) return
            if (run != null) return run.join()
            if (now() >= until || !ahead.coming(id)) return
            delay(LOOK_MS)
        }
    }

    companion object {
        /** How long a run waits for one that WorkManager is about to start. Usually it comes within milliseconds. */
        const val LATE_MS = 10_000L
        private const val LOOK_MS = 25L

        /** How many ended runs are remembered. Past that, WorkManager is asked. */
        private const val KEPT = 500
    }
}

/** What WorkManager's own database says of the runs, which every process may read. */
internal class WorkAhead(private val context: Context) : RunOrder.Ahead {
    override suspend fun coming(id: String): Boolean = ask(false) { wm ->
        wm.getWorkInfoById(UUID.fromString(id)).get(READ_S, TimeUnit.SECONDS)?.let(::isComing) ?: false
    }

    override suspend fun earlier(scriptId: Long, ticket: Long): List<String> = ask(emptyList()) { wm ->
        wm.getWorkInfosByTag(tag(scriptId)).get(READ_S, TimeUnit.SECONDS)
            .filter { isComing(it) && (ticketOf(it.tags) ?: Long.MAX_VALUE) < ticket }
            .map { it.id.toString() }
    }

    /** A work that Android stopped waits a while before it runs again. That one isn't about to. */
    private fun isComing(work: WorkInfo): Boolean = when (work.state) {
        WorkInfo.State.RUNNING -> true
        WorkInfo.State.ENQUEUED -> work.nextScheduleTimeMillis <= System.currentTimeMillis() + RunOrder.LATE_MS
        else -> false
    }

    /** The answer of [read], or [otherwise] when WorkManager can't be read: the order is lost then, not the run. */
    private suspend fun <T> ask(otherwise: T, read: (WorkManager) -> T): T = withContext(Dispatchers.IO) {
        try {
            read(WorkManager.getInstance(context))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Quietly.report(context, "Reading the order of plugin runs", e)
            otherwise
        }
    }

    companion object {
        private const val READ_S = 5L
        private const val TICKET = "ticket-"

        /** The tag of the runs of [scriptId] that go in order, and the tag that holds a run's ticket. */
        fun tag(scriptId: Long) = "asked-$scriptId"
        fun ticketTag(ticket: Long) = "$TICKET$ticket"
        fun ticketOf(tags: Set<String>): Long? = tags.firstNotNullOfOrNull { it.removePrefix(TICKET).takeIf { t -> t != it }?.toLongOrNull() }
    }
}
