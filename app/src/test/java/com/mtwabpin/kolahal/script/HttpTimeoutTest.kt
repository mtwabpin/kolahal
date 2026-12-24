// LAST_UPDATED: [2026-12-25 Fri 01:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** A request's `timeout` ([HostApi.requestTimeoutMs]) and the room a run makes for it ([HostApi.stretchedEnd]). */
class HttpTimeoutTest {
    /** `sleep(1000 / 3)` waits 333 ms in both languages, and a number written as text counts. */
    @Test
    fun aPauseDropsItsFraction() {
        assertEquals(333L, HostApi.sleepMs(1000.0 / 3))
        assertEquals(1000L, HostApi.sleepMs(1000L))
        assertEquals(500L, HostApi.sleepMs(" 500 "))
        assertEquals(Long.MAX_VALUE, HostApi.sleepMs(Double.POSITIVE_INFINITY))
        for (none in listOf(null, "soon", true, Double.NaN)) assertEquals(0L, HostApi.sleepMs(none))
    }

    /** `http.cached(url, seconds)`: 600 without a number, and one too large is the longest there is. */
    @Test
    fun aCachedResponseIsKeptForTheSecondsGiven() {
        assertEquals(85, HostApi.cachedSeconds(600.0 / 7))
        assertEquals(3600, HostApi.cachedSeconds("3600"))
        assertEquals(0, HostApi.cachedSeconds(-5))
        assertEquals(Int.MAX_VALUE, HostApi.cachedSeconds(1.0e10))
        for (none in listOf(null, "soon", true)) assertEquals(600, HostApi.cachedSeconds(none))
    }

    @Test
    fun missingKeepsTheUsualWait() {
        assertNull(HostApi.requestTimeoutMs(null))
    }

    @Test
    fun secondsBecomeMilliseconds() {
        assertEquals(45_000L, HostApi.requestTimeoutMs(45L))
        assertEquals(45_000L, HostApi.requestTimeoutMs(45))
        assertEquals(2_500L, HostApi.requestTimeoutMs(2.5))
    }

    @Test
    fun cappedAtSixtySeconds() {
        assertEquals(60_000L, HostApi.requestTimeoutMs(120L))
        assertEquals(60_000L, HostApi.requestTimeoutMs(Double.POSITIVE_INFINITY))
        assertEquals(1_000L, HostApi.requestTimeoutMs(0))
        assertEquals(1_000L, HostApi.requestTimeoutMs(-5.0))
    }

    @Test
    fun notANumberIsAnError() {
        for (v in listOf("60", true, Double.NaN)) {
            try {
                HostApi.requestTimeoutMs(v)
                fail("expected an error for $v")
            } catch (e: IllegalArgumentException) {
                assertEquals("http.request: timeout is a number of seconds", e.message)
            }
        }
    }

    @Test
    fun aRunMakesRoomForTheWait() {
        val start = 1_000_000L
        val usualEnd = start + ScriptWorker.TIMEOUT_MS
        // A minute's wait asked a second in: the wait and ten seconds after it.
        assertEquals(start + 71_000, HostApi.stretchedEnd(start + 1_000, 60_000, usualEnd, start))
        // A wait that fits in the run changes nothing.
        assertEquals(usualEnd, HostApi.stretchedEnd(start + 1_000, 20_000, usualEnd, start))
        // Never past twice the usual limit, however many requests ask.
        assertEquals(start + HostApi.MAX_RUN_MS, HostApi.stretchedEnd(start + 100_000, 60_000, start + 110_000, start))
        // Never earlier than it was.
        assertEquals(start + 110_000, HostApi.stretchedEnd(start + 1_000, 1_000, start + 110_000, start))
    }
}
