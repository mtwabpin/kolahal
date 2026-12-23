// LAST_UPDATED: [2026-12-23 Wed 16:35]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** How a command of a `&&` line knows it failed, and waits for the work it left running. */
class WorkWatchTest {
    @Test
    fun aWatchHoldsForItsBlockOnly() {
        val watch = WorkWatch()
        assertNull(WorkWatch.now)
        WorkWatch.during(watch) {
            assertSame(watch, WorkWatch.now)
            WorkWatch.during(null) { assertNull(WorkWatch.now) }
            assertSame(watch, WorkWatch.now)
        }
        assertNull(WorkWatch.now)
    }

    @Test
    fun anErrorMarksIt() {
        val watch = WorkWatch()
        assertFalse(watch.erred)
        watch.noteError()
        assertTrue(watch.erred)
    }

    /** One that was stopped ends its line as an error does. */
    @Test
    fun aStoppedOneEndsTheLine() {
        val watch = WorkWatch()
        watch.noteStopped()
        assertTrue(watch.erred)
    }

    /** A block on another thread: the watch is busy until it ends. */
    @Test
    fun waitsForAJobOnAnotherThread() = runBlocking {
        val watch = WorkWatch()
        watch.jobStarted()
        assertTrue(watch.busy)
        Thread {
            Thread.sleep(300)
            WorkWatch.during(watch) { WorkWatch.now?.noteError() }
            watch.jobEnded()
        }.start()
        assertTrue(watch.await(System.currentTimeMillis() + 5_000, { true }))
        assertFalse(watch.busy)
        // Its error counts, though another thread added it.
        assertTrue(watch.erred)
    }

    /** A WorkManager run: waited for while it runs; one that fails marks the watch. */
    @Test
    fun waitsForQueuedWork() = runBlocking {
        val ok = UUID.randomUUID()
        val failing = UUID.randomUUID()
        val asked = AtomicInteger()
        val watch = WorkWatch()
        watch.workQueued(ok)
        watch.workQueued(failing)
        val ended = { id: UUID ->
            // Both still run for the first few looks.
            if (asked.incrementAndGet() <= 4) null else id == ok
        }
        assertTrue(watch.await(System.currentTimeMillis() + 10_000, ended))
        assertFalse(watch.busy)
        assertTrue(watch.erred)
    }

    @Test
    fun workThatSucceedsLeavesItClean() = runBlocking {
        val watch = WorkWatch()
        watch.workQueued(UUID.randomUUID())
        assertTrue(watch.await(System.currentTimeMillis() + 1_000, { true }))
        assertFalse(watch.erred)
    }

    /** Work that never ends is let go at the deadline: the wait says so, and doesn't hang. */
    @Test
    fun aWaitEndsAtItsDeadline() = runBlocking {
        var clock = 0L
        val watch = WorkWatch()
        watch.workQueued(UUID.randomUUID())
        watch.jobStarted()
        val looks = AtomicInteger()
        val done = watch.await(untilMs = 1_000, ended = { looks.incrementAndGet(); null }, now = { clock.also { clock += 400 } })
        assertFalse(done)
        assertTrue(watch.busy)
        assertEquals(4, looks.get())
    }
}
