// LAST_UPDATED: [2026-12-25 Fri 00:29]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Test

/** How often a run writes its status line and its shader values, and that its last word counts ([RunWrites]). */
class RunWritesTest {
    /** What is stored, by key, and every change of it. */
    private val stored = HashMap<String, String?>()
    private val changes = ArrayList<String>()
    private val writes = RunWrites(max = 3)

    private fun set(key: String, value: String?) = writes.write(key) {
        (stored[key] != value).also { changed ->
            if (changed) {
                stored[key] = value
                changes += "$key=$value"
            }
        }
    }

    /** A progress bar of ten steps: three are shown on the way, and the run ends on the last. */
    @Test
    fun theLastWriteCounts() {
        for (i in 1..10) set("", "$i")
        assertEquals("3", stored[""])
        writes.end()
        assertEquals(listOf("=1", "=2", "=3", "=10"), changes)
    }

    /** A line taken away at the end is gone, also after the limit. */
    @Test
    fun aLineTakenAwayIsGone() {
        for (i in 1..10) set("", "$i")
        set("", null)
        writes.end()
        assertEquals(null, stored[""])
    }

    @Test
    fun theSameAgainDoesNotCount() {
        repeat(10) { set("", "same") }
        set("", "b")
        set("", "c")
        assertEquals("c", stored[""])
        writes.end()
        assertEquals(listOf("=same", "=b", "=c"), changes)
    }

    /** Each value has a last one of its own, and the end writes them once. */
    @Test
    fun eachKeyHasItsLast() {
        for (i in 1..5) for (key in listOf("rain", "wind")) set(key, "$i")
        writes.end()
        writes.end()
        assertEquals(mapOf("rain" to "5", "wind" to "5"), stored)
        assertEquals(5, changes.size)
    }
}
