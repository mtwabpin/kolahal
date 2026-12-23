// LAST_UPDATED: [2026-12-23 Wed 19:34]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The line for several runs that were stopped for their memory together ([RunWatchdog.stoppedTogether]). */
class WatchdogWordsTest {
    @Test
    fun itNamesWhatRanAndBlamesNone() {
        val line = RunWatchdog.stoppedTogether(listOf("weather", "hn", "weather"))
        assertEquals("Plugins stopped: they used too much memory\nRunning: hn, weather", line)
        // The first line fits a phone's row in the log.
        assertTrue(line.lines().first().length <= 43)
    }

    @Test
    fun manyAreCounted() = assertEquals(
        "Running: a, b, c, d, e and 2 more",
        RunWatchdog.stoppedTogether(listOf("g", "f", "e", "d", "c", "b", "a")).lines()[1],
    )
}
