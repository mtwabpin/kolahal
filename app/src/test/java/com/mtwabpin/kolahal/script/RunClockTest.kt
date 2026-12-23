// LAST_UPDATED: [2026-12-23 Wed 19:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A run's limits are counted on [RunClock], which the time of day can't move. No test can turn the clock of the
 * machine it runs on, so this one reads the sources: one guard on the other clock ends a run when that jumps.
 */
class RunClockTest {
    private fun wallClock(file: String): List<String> =
        sourceFile("src/main/java/com/mtwabpin/kolahal/script/$file.kt").readLines().filter { "currentTimeMillis" in it }

    @Test
    fun theLimitsOfARunDontReadTheTimeOfDay() {
        for (file in listOf("RunWatchdog", "ScreenRuns", "LuaEngine", "JsEngine", "ScriptWorker")) {
            assertEquals(file, emptyList<String>(), wallClock(file))
        }
        // Only a kept answer's age, which must outlive a restart of the phone.
        val host = wallClock("HostApi")
        assertTrue("$host", host.all { "maxAgeSeconds" in it || "\"at\" to" in it })
    }

    @Test
    fun itGoesForward() {
        val before = RunClock.now()
        Thread.sleep(30)
        assertTrue(RunClock.now() - before in 25..5_000)
    }
}
