// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What is left of runs whose process ended in the middle of them ([RunMarks]). */
class RunMarksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val alive = HashSet<Int>()
    private fun marks(pid: Int) = RunMarks(File(folder.root, "runs"), pid) { it in alive }
    private fun left() = marks(1).left().map { Triple(it.pid, it.id, it.at) }

    /** The runs of a process that is gone are left, in the order they began. Those of one that lives are its own business. */
    @Test
    fun onlyRunsOfAProcessThatIsGoneAreLeft() {
        assertEquals(emptyList<Any>(), left())
        alive += listOf(10, 20)
        marks(10).begin(id = 7, now = 2_000)
        marks(10).begin(id = 5, now = 1_000)
        marks(20).begin(id = 5, now = 9_000)
        assertEquals(emptyList<Any>(), left())
        alive -= 10
        assertEquals(listOf(Triple(10, 5L, 1_000L), Triple(10, 7L, 2_000L)), left())
    }

    /** A run that ended took its mark away. */
    @Test
    fun aRunThatEndedLeavesNone() {
        val mark = marks(10).begin(id = 7, now = 2_000)!!
        assertTrue(mark.delete())
        assertEquals(emptyList<Any>(), left())
    }

    /** They stay an hour, as Android may say later why the process ended. One from before the clock was set back goes at once. */
    @Test
    fun marksGoAfterAnHour() {
        for (at in listOf(1_000L, 3_000_000L, 9_000_000L)) marks(10).begin(id = at, now = at)
        marks(1).run { forget(left(), now = 3_700_000) }
        assertEquals(listOf(3_000_000L), left().map { it.third })
    }

    /** Another file in the folder is left alone, and a folder that can't be made stops no run. */
    @Test
    fun whatIsNoMarkIsIgnored() {
        val mark = marks(10).begin(id = 7, now = 2_000)!!
        File(mark.parentFile, "7.txt").writeText("x")
        assertEquals(listOf(Triple(10, 7L, 2_000L)), left())
        val file = folder.newFile("file")
        assertNull(RunMarks(File(file, "runs"), 10) { false }.begin(id = 1, now = 1))
    }

    /** Whether a plugin runs now: one of a process that is gone doesn't. */
    @Test
    fun whetherARunGoesOn() {
        assertEquals(false, marks(1).goesOn(7))
        alive += 10
        val mark = marks(10).begin(id = 7, now = 2_000)!!
        assertEquals(true, marks(1).goesOn(7))
        assertEquals(false, marks(1).goesOn(1))
        mark.delete()
        marks(20).begin(id = 7, now = 3_000)
        assertEquals(false, marks(1).goesOn(7))
    }
}
