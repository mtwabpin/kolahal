// LAST_UPDATED: [2026-12-22 Tue 18:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.PlannedRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** When a plugin's card says it runs next ([nextRun]), and the words for a run it set, on its sheet. */
class NextRunTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val noon = ZonedDateTime.of(2026, 12, 22, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun script(every: Int = 0, at: List<String> = emptyList(), enabled: Boolean = true, lastRun: Long? = noon) =
        Script(1, "s", ScriptLang.LUA, "", every, enabled, false, lastRun, null, atTimes = at)

    /** The earliest of its interval, its daily times and its own runs. Only the interval is about that time. */
    @Test
    fun theEarliestOfTheThree() {
        assertNull(nextRun(script(), null, noon))
        assertEquals(noon + hour to true, nextRun(script(), noon + hour, noon))
        assertEquals(noon + hour to true, nextRun(script(every = 120), noon + hour, noon))
        assertEquals(noon + 30 * minute to false, nextRun(script(every = 30), noon + hour, noon))
        assertEquals(noon + hour to true, nextRun(script(at = listOf("14:00")), noon + hour, noon))
        assertEquals(noon + 2 * hour to true, nextRun(script(at = listOf("14:00")), noon + 3 * hour, noon))
    }

    /** One whose time has passed is about to run. A plugin that is off runs nothing. */
    @Test
    fun passedAndOff() {
        assertEquals(noon to true, nextRun(script(), noon - minute, noon))
        assertNull(nextRun(script(enabled = false), noon + hour, noon))
    }

    /** A run's time has its day, in the clock the user chose. Its id shows unless it is the default one. */
    @Test
    fun theWordsOnTheSheet() {
        val now = ZonedDateTime.of(2026, 12, 22, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("Today 18:20", plannedRunTime(now + 6 * hour + 20 * minute, now, ZoneOffset.UTC, clock24 = true))
        assertEquals("Tomorrow 09:00", plannedRunTime(now + 21 * hour, now, ZoneOffset.UTC, clock24 = true))
        assertNull(plannedRunDetail(PlannedRun("run", now)))
        assertEquals("match", plannedRunDetail(PlannedRun("match", now)))
        assertEquals("remind", plannedRunDetail(PlannedRun("run", now, "remind")))
        assertEquals("match · remind", plannedRunDetail(PlannedRun("match", now, "remind")))
    }
}
