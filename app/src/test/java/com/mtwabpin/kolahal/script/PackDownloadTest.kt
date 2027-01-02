// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.sha256Hex
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** How the files that a plugin brings are downloaded: a few at a time, all of them or none, and only what isn't here ([PackDownload]). */
class PackDownloadTest {
    private fun text(i: Int) = "<p>$i é</p>"

    private fun file(name: String, text: String) = text.toByteArray().let { ScriptCatalog.PackFile(name, "scripts/atoms/web/$name", it.size.toLong(), sha256Hex(it)) }

    private fun files(count: Int) = (1..count).map { file("f$it.html", text(it)) }

    private fun textOf(file: ScriptCatalog.PackFile) = text(file.name.removePrefix("f").removeSuffix(".html").toInt())

    /** Runs [block], which should be over in a moment, also when a download would take a minute. */
    private fun <T> soon(block: suspend CoroutineScope.() -> T): T = runBlocking { withTimeout(20_000, block) }

    @Test
    fun aFewComeAtATimeAndAllAreThere() {
        val now = AtomicInteger()
        val most = AtomicInteger()
        // The first ones wait for each other: they are downloaded together.
        val together = CountDownLatch(PackDownload.AT_ONCE)
        val got = soon {
            PackDownload.all(files(300), here = { null }) { f ->
                most.accumulateAndGet(now.incrementAndGet()) { a, b -> maxOf(a, b) }
                together.countDown()
                assertTrue("they came one after another", together.await(10, TimeUnit.SECONDS))
                textOf(f).also { now.decrementAndGet() }
            }
        }
        assertEquals("in the list's order", (1..300).map { "f$it.html" to text(it) }, got.toList())
        assertEquals(PackDownload.AT_ONCE, most.get())
        assertEquals(emptyMap<String, String>(), soon { PackDownload.all(emptyList(), here = { null }) { error("nothing to download") } })
    }

    /** One that fails ends the others, also those that would take long, and there is no map with some of them. */
    @Test
    fun itIsAllOfThemOrNone() {
        val asked = AtomicInteger()
        val failed = assertThrows(IOException::class.java) {
            soon {
                PackDownload.all(files(300), here = { null }) { f ->
                    asked.incrementAndGet()
                    if (f.name == "f3.html") throw IOException("no connection")
                    Thread.sleep(60_000)
                    textOf(f)
                }
            }
        }
        assertEquals("no connection", failed.message)
        assertTrue("${asked.get()} were asked for", asked.get() <= 2 * PackDownload.AT_ONCE)
    }

    /** A file that isn't the list's is an error, as one that can't be downloaded. */
    @Test
    fun aWrongHashInstallsNothing() {
        val files = files(20)
        fun get(f: ScriptCatalog.PackFile, wrong: String?) =
            ScriptCatalog.checked((if (f.name == wrong) "<p>other</p>" else textOf(f)).toByteArray(), f.sha256, "atoms", "plugin")
        val failed = assertThrows(IOException::class.java) { soon { PackDownload.all(files, here = { null }) { get(it, wrong = "f17.html") } } }
        assertEquals("atoms doesn't match the plugin list; refresh it and try again", failed.message)
        assertEquals(20, soon { PackDownload.all(files, here = { null }) { get(it, wrong = null) } }.size)
    }

    @Test
    fun cancelingEndsTheDownloads() {
        val started = CompletableDeferred<Unit>()
        val asked = AtomicInteger()
        val ended = AtomicInteger()
        var done = false
        soon {
            val job = launch(Dispatchers.IO) {
                PackDownload.all(files(300), here = { null }) { f ->
                    asked.incrementAndGet()
                    started.complete(Unit)
                    try {
                        Thread.sleep(60_000)
                    } finally {
                        ended.incrementAndGet()
                    }
                    textOf(f)
                }
                done = true
            }
            started.await()
            job.cancelAndJoin()
        }
        assertFalse(done)
        assertEquals("each one begun was interrupted", asked.get(), ended.get())
        assertTrue("${asked.get()} were asked for", asked.get() <= PackDownload.AT_ONCE)
    }

    /** An update downloads the files that changed. One here counts only when it is as the list has it. */
    @Test
    fun whatIsHereIsntDownloadedAgain() {
        val here = (1..300).associate { "f$it.html" to text(it) } + ("f7.html" to "<p>old</p>") - "f9.html"
        val asked = ConcurrentLinkedQueue<String>()
        val got = soon { PackDownload.all(files(300), { here[it.name] }) { f -> asked += f.name; textOf(f) } }
        assertEquals(setOf("f7.html", "f9.html"), asked.toSet())
        assertEquals(2, asked.size)
        assertEquals(text(7), got["f7.html"])
        assertEquals(300, got.size)
        val same = file("a.html", "abc")
        assertTrue(PackDownload.isOf(same, "abc"))
        assertFalse("of the same size", PackDownload.isOf(same, "abd"))
        assertFalse(PackDownload.isOf(same.copy(size = 4), "abc"))
    }

    /** What is downloaded in all is known before the first file, and counts only what isn't here. */
    @Test
    fun itSaysHowMuchComes() {
        val files = files(300)
        val here = files.drop(2).associate { it.name to textOf(it) }
        val said = ConcurrentLinkedQueue<Long>()
        soon {
            PackDownload.all(files, { here[it.name] }, coming = { said += it }) { f ->
                assertEquals(1, said.size)
                textOf(f)
            }
        }
        assertEquals(listOf(files[0].size + files[1].size), said.toList())
    }
}
