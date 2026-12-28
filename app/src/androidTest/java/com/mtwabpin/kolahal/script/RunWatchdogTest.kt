// LAST_UPDATED: [2026-12-28 Mon 18:20]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** When one run takes the script process down, the others in it say so first, with what they had waiting. */
@RunWith(AndroidJUnit4::class)
class RunWatchdogTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val stuck = "wd-stuck${System.nanoTime() % 100_000}"
    private val other = "wd-other${System.nanoTime() % 100_000}"
    private val done = "wd-done${System.nanoTime() % 100_000}"

    private fun host(name: String) = HostApi(context, name, scriptId = null, notifyEnabled = false)
    private fun lines(name: String) = logs.recent(200).filter { it.source == name }.map { it.text }

    private val before = logs.maxId()

    /** The lines about several runs that name one of these: they belong to no plugin. */
    private fun shared() = logs.recent(200).filter { it.id > before && it.source == null && (stuck in it.text || other in it.text) }

    @After
    fun tearDown() = (logs.recent(200).filter { it.source in setOf(stuck, other, done) } + shared())
        .forEach { logs.delete(it.id) }

    /** The reading of the process's memory grows, and two runs are open: the one whose watchdog looks first isn't blamed. */
    @Test
    fun memoryOfSeveralRunsBlamesNone() {
        val first = host(stuck)
        val second = host(other)
        var used = 0L
        RunWatchdog(first, 60_000, 128, heap = { used }).use {
            RunWatchdog(second, 60_000, null).use {
                first.log("half way")
                used = 200L * 1024 * 1024
                waitUntil("nothing said") { shared().isNotEmpty() }
            }
        }
        val names = listOf(stuck, other).sorted().joinToString()
        assertEquals(listOf("Plugins stopped: they used too much memory\nRunning: $names"), shared().map { it.text })
        assertEquals(listOf("half way"), lines(stuck))
        assertEquals(emptyList<String>(), lines(other))
    }

    /** One run alone is the one that used it. */
    @Test
    fun memoryOfOneRunNamesIt() {
        var used = 0L
        RunWatchdog(host(stuck), 60_000, 128, heap = { used }).use {
            used = 200L * 1024 * 1024
            waitUntil("nothing said") { lines(stuck).isNotEmpty() }
        }
        assertEquals(listOf("$stuck: used over 128 MB, killed plugin process"), lines(stuck))
        assertEquals(emptyList<String>(), shared().map { it.text })
    }

    /** A run past its time is the one that is stuck, whoever else runs. */
    @Test
    fun aRunPastItsTimeIsNamed() {
        var now = 0L
        RunWatchdog(host(other), 60_000, null).use {
            RunWatchdog(host(stuck), 60_000, 128, now = { now }, heap = { 0L }).use {
                now = 66_000
                waitUntil("nothing said") { lines(stuck).isNotEmpty() }
            }
        }
        assertEquals(listOf("$stuck: still running after timeout, killed plugin process"), lines(stuck))
        assertEquals(emptyList<String>(), shared().map { it.text })
    }

    /** A run's code is interrupted at its end, and again until it ends; never before, and not once its screen shows. */
    @Test
    fun aRunIsInterruptedAtItsEnd() {
        val stops = java.util.concurrent.atomic.AtomicInteger()
        val now = java.util.concurrent.atomic.AtomicLong()
        RunWatchdog(host(other), 300, null, now = now::get, interrupt = { stops.incrementAndGet() }).use {
            Thread.sleep(500)
            assertEquals("before its end", 0, stops.get())
            now.set(301)
            waitUntil("not interrupted") { stops.get() > 1 }
            it.call(60_000)
            val then = stops.get()
            Thread.sleep(100)
            assertEquals("in a call of its screen", then, stops.get())
        }
    }

    @Test
    fun otherRunsSayTheyWereStoppedToo() {
        val stuckRun = host(stuck)
        val otherRun = host(other)
        val doneRun = host(done)
        // A run that already ended isn't in the process any more.
        RunWatchdog(doneRun, 60_000, null).close()
        RunWatchdog(stuckRun, 60_000, null).use {
            RunWatchdog(otherRun, 60_000, null).use {
                otherRun.log("half way")
                RunWatchdog.stopOthers(stuckRun)
            }
        }
        assertEquals(
            listOf(
                "half way",
                "$other: stopped, because $stuck had to be stopped (plugins run in one process)"
            ), lines(other)
        )
        assertEquals(emptyList<String>(), lines(stuck))
        assertEquals(emptyList<String>(), lines(done))
    }
}
