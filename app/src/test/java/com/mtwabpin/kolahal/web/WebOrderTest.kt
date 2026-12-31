// REVIEWED: no
package com.mtwabpin.kolahal.web

import org.junit.Assert.assertEquals
import org.junit.Test

/** The order of what web cards' pages save and of the runs that need it. */
class WebOrderTest {
    private val thread = ArrayDeque<() -> Unit>()
    private val main = ArrayDeque<() -> Unit>()
    private val timers = ArrayList<Pair<Long, () -> Unit>>()
    private val order = WebOrder({ thread += it }, { main += it }, { ms, block -> timers += ms to block })
    private val did = ArrayList<String>()

    private fun save(what: String, plugin: String = "a") = order.work(plugin, { did += "save $what" }) { did += "saved $what" }

    /** Does all that is on the thread, and then all that came to the main thread from it. */
    private fun finish() {
        while (thread.isNotEmpty()) thread.removeFirst()()
        while (main.isNotEmpty()) main.removeFirst()()
    }

    @Test
    fun aRunComesAfterWhatWasSavedBeforeIt() {
        save("1")
        save("2")
        order.after("a") { did += "run" }
        save("3")
        assertEquals(emptyList<String>(), did)
        finish()
        assertEquals(listOf("save 1", "save 2", "save 3", "saved 1", "saved 2", "run", "saved 3"), did)
    }

    @Test
    fun withNothingToWaitForItRunsAtOnce() {
        order.after("a") { did += "run" }
        save("1")
        finish()
        order.after("a", most = 1_000) { did += "again" }
        // Another plugin's page saves.
        save("2", plugin = "b")
        order.after("a") { did += "third" }
        assertEquals(listOf("run", "save 1", "saved 1", "again", "third"), did)
        assertEquals(emptyList<Long>(), timers.map { it.first })
    }

    /** What was saved may still be on its way to the main thread: the run waits for that too, or it would come before it. */
    @Test
    fun aSaveCountsUntilTheMainThreadHasHeardOfIt() {
        save("1")
        thread.removeFirst()()
        order.after("a") { did += "run" }
        assertEquals(listOf("save 1"), did)
        finish()
        assertEquals(listOf("save 1", "saved 1", "run"), did)
    }

    /** Back waits so long and no longer, and its run comes once. */
    @Test
    fun aLimitEndsTheWait() {
        save("1")
        order.after("a", most = 1_000) { did += "run" }
        val (ms, over) = timers.single()
        assertEquals(1_000L, ms)
        over()
        assertEquals(listOf("run"), did)
        finish()
        assertEquals(listOf("run", "save 1", "saved 1"), did)

        did.clear()
        save("2")
        order.after("a", most = 1_000) { did += "run" }
        finish()
        timers.last().second()
        assertEquals(listOf("save 2", "saved 2", "run"), did)
    }
}
