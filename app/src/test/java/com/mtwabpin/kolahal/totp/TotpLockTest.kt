// LAST_UPDATED: [2026-12-09 Wed 02:38]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the 2FA screen locks again: on opening, after more than a minute away, and when the phone's screen turns off. */
class TotpLockTest {
    private val unlocked = TotpLock().unlock()

    @Test
    fun lockedWhenItOpens() {
        assertTrue(TotpLock().locked)
        assertTrue(unlocked.unlocked)
    }

    @Test
    fun aShortTimeAwayKeepsItUnlocked() {
        val back = unlocked.stop(1_000).start(31_000)
        assertTrue(back.unlocked)
        // Exactly a minute is not more than a minute.
        assertTrue(unlocked.stop(1_000).start(61_000).unlocked)
        // Back, it counts from the next stop.
        assertTrue(back.stop(100_000).start(150_000).unlocked)
    }

    @Test
    fun moreThanAMinuteAwayLocks() {
        assertTrue(unlocked.stop(1_000).start(61_001).locked)
        assertTrue(unlocked.stop(0).start(3_600_000).locked)
    }

    @Test
    fun theFirstStopCounts() {
        assertTrue(unlocked.stop(0).stop(50_000).start(60_001).locked)
    }

    @Test
    fun theScreenTurningOffLocksAtOnce() {
        assertTrue(unlocked.screenOff().locked)
        assertTrue(unlocked.stop(0).screenOff().start(1_000).locked)
    }

    @Test
    fun lockedStaysLocked() {
        assertTrue(TotpLock().stop(0).start(1_000).locked)
        assertTrue(TotpLock().start(1_000).locked)
    }

    @Test
    fun aStartWithoutAStopChangesNothing() {
        assertEquals(unlocked, unlocked.start(1_000_000))
    }

    /** Opened while in front: unlocked, and a start changes nothing. */
    @Test
    fun openedInFront() {
        val opened = TotpLock().opened(5_000, started = true, screenOn = true)
        assertEquals(unlocked, opened)
        assertEquals(unlocked, opened.start(1_000_000))
    }

    /** Left while the accounts opened: the minute away counts from the moment they opened. */
    @Test
    fun openedAfterLeaving() {
        val opened = TotpLock().opened(5_000, started = false, screenOn = true)
        assertTrue(opened.unlocked)
        assertEquals(unlocked.stop(5_000), opened)
        assertTrue(opened.start(65_000).unlocked)
        assertTrue(opened.start(65_001).locked)
        // A stop after it keeps the time it opened.
        assertTrue(opened.stop(30_000).start(65_001).locked)
    }

    /** The phone's screen turned off while the accounts opened: locked at once, in front or not. */
    @Test
    fun openedWithTheScreenOff() {
        assertTrue(TotpLock().opened(5_000, started = false, screenOn = false).locked)
        assertTrue(TotpLock().opened(5_000, started = true, screenOn = false).locked)
    }

    @Test
    fun unlockingAgainAfterALock() {
        assertTrue(unlocked.stop(0).start(100_000).unlock().unlocked)
    }
}
