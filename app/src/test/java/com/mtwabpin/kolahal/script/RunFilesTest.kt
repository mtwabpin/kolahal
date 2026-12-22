// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** A run's own files: the limits while they arrive, that nothing half written stays, and that they go. */
class RunFilesTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val root get() = File(folder.root, "plugin-files")

    private fun run(name: String = "1-1", file: Long = 100, run: Long = 250) = RunFiles(root, name, RunFiles.Limits(file, run))
    private fun bytes(n: Int) = ByteArrayInputStream(ByteArray(n) { it.toByte() })
    private fun left() = root.walkTopDown().filter { it.isFile }.count()
    private fun refused(block: () -> Unit): String = runCatching(block).exceptionOrNull()?.message ?: throw AssertionError("nothing was refused")

    @Test
    fun aFileIsKeptWhole() {
        val run = run()
        val file = run.receive(bytes(100), 100, keep = true)
        assertArrayEquals(ByteArray(100) { it.toByte() }, file.readBytes())
        val name = run.keep(file, "image/png")
        assertTrue(RunFiles.isKept(name))
        assertEquals(file, run.saved(name)?.file)
        assertEquals("image/png", run.saved(name)?.type)
        run.close()
    }

    @Test
    fun aFileOverTheLimitLeavesNothing() {
        val run = run()
        // By the length it was said to have: nothing is read.
        var read = false
        val input = object : InputStream() {
            override fun read(): Int {
                read = true
                return -1
            }
        }
        assertTrue(refused { run.receive(input, 101) }.startsWith("The file is over "))
        assertFalse(read)
        // By what arrives, whatever its length was said to be.
        for (said in listOf(-1L, 5L)) assertTrue(refused { run.receive(bytes(101), said) }.startsWith("The file is over "))
        assertEquals(0, left())
        run.close()
    }

    /** The run's limit counts what the script keeps, and gives back what a failed download had counted. */
    @Test
    fun aRunsFilesHaveALimitTogether() {
        val run = run()
        run.receive(bytes(100), keep = true)
        run.receive(bytes(100), keep = true)
        assertTrue(refused { run.receive(bytes(100), keep = true) }.startsWith("This run's saved files are over "))
        assertEquals(2, left())
        run.receive(bytes(50), keep = true)
        // One on its way to the plugin's folder doesn't count.
        run.receive(bytes(100))
        assertEquals(4, left())
        run.close()
    }

    /** What a call makes itself, such as a zip: the limit of one file holds while it is written. */
    @Test
    fun aFileThatIsMadeHasTheLimitOfOneFile() {
        val run = run()
        assertEquals(100L, run.write { it.write(ByteArray(100)) }.length())
        assertTrue(refused { run.write { out -> repeat(101) { out.write(1) } } }.startsWith("The file is over "))
        assertEquals("time is up", refused { run.write({ throw IllegalStateException("time is up") }) { it.write(ByteArray(10)) } })
        assertEquals(1, left())
        run.close()
        assertNotNull(refused { run.write { it.write(1) } })
    }

    /** A backup's zip may be larger than any other file, up to all that a run keeps. */
    @Test
    fun aFileMadeElsewhereCountsForTheRunAlone() {
        val run = run()
        fun made(size: Int) = run.create().apply { writeBytes(ByteArray(size)) }
        run.count(made(200))
        assertTrue(refused { run.count(made(60)) }.startsWith("This run's saved files are over "))
        assertEquals("the one over the limit is gone", 1, left())
        // What was refused doesn't count.
        run.count(made(50))
        assertEquals("kolahal.zip", run.saved(run.keep(made(0), "application/zip", "kolahal.zip"))?.name)
        run.close()
    }

    @Test
    fun aDownloadThatFailsLeavesNothing() {
        val run = run()
        val broken = object : InputStream() {
            private var given = 0
            override fun read() = if (given++ < 10) 1 else throw IOException("unexpected end of stream")
            override fun read(b: ByteArray, off: Int, len: Int) = if (given++ < 1) 10 else throw IOException("unexpected end of stream")
        }
        assertEquals("unexpected end of stream", refused { run.receive(broken) })
        assertEquals("time is up", refused { run.receive(bytes(50), going = { throw IllegalStateException("time is up") }) })
        assertEquals(0, left())
        run.close()
    }

    @Test
    fun everythingGoesWithTheRun() {
        val run = run()
        val name = run.keep(run.receive(bytes(10), keep = true), null)
        run.close()
        assertEquals(emptyList<File>(), root.listFiles().orEmpty().toList())
        assertNull(run.saved(name))
        // The run is over: nothing is written after it, and closing again is fine.
        assertNotNull(refused { run.receive(bytes(10)) })
        assertNotNull(refused { run.create() })
        run.close()
        assertEquals(emptyList<File>(), root.listFiles().orEmpty().toList())
    }

    /** A run that ends while a download goes on: the part goes too. */
    @Test
    fun aRunThatEndsMeanwhileLeavesNothing() {
        val run = run()
        var asked = 0
        assertNotNull(refused { run.receive(bytes(50), going = { if (asked++ == 1) run.close() }) })
        assertEquals(0, left())
        assertFalse(File(root, "1-1").exists())
    }

    @Test
    fun aRunSeesNoOtherRunsFiles() {
        val one = run("1-1")
        val two = run("1-2")
        val name = one.keep(one.receive(bytes(10)), null)
        assertNull(two.saved(name))
        assertNull(one.saved("saved/99"))
        assertNull(one.saved("saved/../../secret"))
        one.close()
        two.close()
    }

    @Test
    fun onlyWhatADeadRunLeftIsCleaned() {
        val going = run("7-1")
        going.receive(bytes(10))
        // This process's own from before (Android gives a number again), a dead process's, another's that runs, and no run's.
        for (name in listOf("7-2", "8-1", "9-1", "junk")) File(root, name).apply { mkdirs() }.resolve("1").writeText("x")
        RunFiles.clean(root, me = 7, running = setOf(7, 9))
        assertEquals(setOf("7-1", "9-1"), root.list().orEmpty().toSet())
        // Android didn't say which run: only this process's own are known to be dead.
        File(root, "8-1").mkdirs()
        RunFiles.clean(root, me = 7, running = null)
        assertEquals(setOf("7-1", "8-1", "9-1"), root.list().orEmpty().toSet())
        going.close()
    }
}
