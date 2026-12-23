// LAST_UPDATED: [2026-12-23 Wed 21:39]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** The runs of one plugin go in the order they were asked for ([RunOrder]), in whatever order they come to the process. */
class RunOrderTest {
    /** The works that WorkManager is about to start, with their tickets. */
    private val coming = ConcurrentHashMap<String, Long>()

    @Volatile
    private var now = 0L

    /** How often a run has looked for one that isn't here. */
    private val looks = AtomicInteger()

    private val order = RunOrder(object : RunOrder.Ahead {
        override suspend fun coming(id: String): Boolean {
            looks.incrementAndGet()
            return coming.containsKey(id)
        }

        override suspend fun earlier(scriptId: Long, ticket: Long) = coming.filterValues { it < ticket }.keys.toList()
    }) { now }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ran = CopyOnWriteArrayList<String>()

    @After
    fun tearDown() = scope.cancel()

    /** The run [id] comes to the process, waits for its turn after [before], and takes [ms]. */
    private fun comes(id: String, before: String?, ticket: Long = 0, ms: Long = 30): Job {
        val ended = order.arrived(id)
        coming -= id
        val run = scope.launch {
            order.turn(RunOrder.Place(1, ticket, before))
            ran += "$id on"
            delay(ms)
            ran += "$id off"
        }
        run.invokeOnCompletion { ended() }
        return run
    }

    private fun all(vararg runs: Job) = runBlocking { withTimeout(5_000) { runs.forEach { it.join() } } }

    @Test
    fun eachOrderOfArrivalGivesTheOrderAsked() {
        val before = mapOf("a" to "gone", "b" to "a", "c" to "b")
        for (arrival in listOf("abc", "acb", "bac", "bca", "cab", "cba")) {
            ran.clear()
            for (id in before.keys) coming[id + arrival] = 0
            val runs = arrival.map { c ->
                comes("$c$arrival", before["$c"] + arrival).also { Thread.sleep(40) }
            }
            all(*runs.toTypedArray())
            assertEquals(arrival, listOf("a", "b", "c").flatMap { listOf("$it$arrival on", "$it$arrival off") }, ran.toList())
        }
    }

    /** The one before died with its process, or ended there: WorkManager has it no more, and nothing waits. */
    @Test
    fun aRunBeforeThatIsGoneIsNotWaitedFor() {
        all(comes("b", before = "a"))
        assertEquals(listOf("b on", "b off"), ran.toList())
    }

    /** It dies while this one waits for it to come. */
    @Test
    fun oneThatDiesOnItsWayIsLetGo() {
        coming["a"] = 0
        val b = comes("b", before = "a")
        Thread.sleep(150)
        assertEquals(emptyList<String>(), ran.toList())
        coming -= "a"
        all(b)
        assertEquals(listOf("b on", "b off"), ran.toList())
    }

    /** WorkManager says that it is about to start, and it never does. */
    @Test
    fun oneThatNeverComesIsWaitedForNoLongerThanTheLimit() {
        coming["a"] = 0
        val b = comes("b", before = "a")
        // Its wait began at 0.
        while (looks.get() == 0) Thread.sleep(1)
        now = RunOrder.LATE_MS - 1
        Thread.sleep(150)
        assertEquals(emptyList<String>(), ran.toList())
        now = RunOrder.LATE_MS
        all(b)
        assertEquals(listOf("b on", "b off"), ran.toList())
    }

    /** Once it is here, it is waited for as long as it takes: a run may take two minutes. */
    @Test
    fun oneThatIsHereHasAllItsTime() {
        val a = comes("a", before = null, ms = 300)
        val b = comes("b", before = "a")
        now = 10 * RunOrder.LATE_MS
        all(a, b)
        assertEquals(listOf("a on", "a off", "b on", "b off"), ran.toList())
    }

    /** Android stops the one before, while it runs or before its turn: the next goes on. */
    @Test
    fun aStoppedRunLetsTheNextGo() {
        val a = comes("a", before = null, ms = 60_000)
        val b = comes("b", before = "a")
        Thread.sleep(100)
        runBlocking { a.cancelAndJoin() }
        all(b)
        assertEquals(listOf("a on", "b on", "b off"), ran.toList())
    }

    /**
     * Home's process started again, so the first run asked for doesn't know the one before. WorkManager still has one from
     * before, which goes first. One that was asked for later isn't waited for: it waits for this one.
     */
    @Test
    fun theFirstAfterARestartAsksForTheEarlierOnes() {
        coming["old"] = 5
        coming["later"] = 7
        val b = comes("b", before = null, ticket = 6)
        Thread.sleep(150)
        assertFalse("b on" in ran)
        val old = comes("old", before = "gone", ticket = 5)
        all(old, b)
        assertEquals(listOf("old on", "old off", "b on", "b off"), ran.toList())
    }

    @Test
    fun aTicketIsReadFromItsTag() {
        assertEquals(1_790_000_000_123, WorkAhead.ticketOf(setOf("com.x.ScriptWorker", WorkAhead.tag(7), WorkAhead.ticketTag(1_790_000_000_123))))
        assertNull(WorkAhead.ticketOf(setOf("com.x.ScriptWorker", WorkAhead.tag(7))))
    }
}
