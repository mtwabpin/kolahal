// LAST_UPDATED: [2026-12-14 Mon 14:31]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's coming and going: when the log's page is read, what arrived while away, and log.fresh's and log.fresh-on-lock's clean screen, applied before home is seen again. */
class HomeSessionTest {
    private class FakeHost : HomeSession.Host {
        override var newest: Long? = null
        override var storedSeenUpTo: Long = Long.MAX_VALUE
        override var freshMinutes: Long = 10
        override var freshOnLock: Boolean = false
        var max = 0L
        var maxFails = false
        var hidden: Long? = null
        var reloads = 0
        override var rowsMarks: Pair<Long, Long>? = null

        /** What the session asked for, in order. */
        val events = ArrayList<String>()

        override fun dropScreen(seen: Long) {
            events += "drop $seen"
        }

        override fun hideScreen(seen: Long) {
            events += "hide $seen"
            hidden = seen
        }

        override fun maxId(): Long = if (maxFails) error("no database") else max
        override fun requestReload() {
            reloads++
        }
    }

    private var now = 1_000_000L
    private val host = FakeHost()

    // Unconfined: what onResume launches has run when it returns.
    private val session = HomeSession(host, Dispatchers.Unconfined) { now }
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private fun away(minutes: Long, lock: Boolean = false) {
        session.onPause()
        session.onStarted(false, scope)
        if (lock) session.onLocked(scope)
        now += minutes * 60_000L
        session.onStarted(true, scope)
        session.onResume(scope)
    }

    @Test
    fun backAfterAStopTheLogIsReadOnceAtOnce() {
        session.onStarted(false, scope)
        assertFalse(session.reading.value)
        session.onStarted(true, scope)
        session.onResume(scope)
        assertTrue(session.reading.value)
        assertTrue(session.back)
        assertEquals(0, host.reloads)
    }

    @Test
    fun aResumeWithoutAStopReadsThePageAgain() {
        session.onResume(scope)
        assertEquals(1, host.reloads)
        assertFalse(session.back)
    }

    /** At start, the first read may already have built the rows with the marks of this resume: it isn't read twice. */
    @Test
    fun rowsWithTheNewMarksAreNotReadAgain() {
        host.storedSeenUpTo = 42
        host.max = 50
        host.rowsMarks = 42L to 50L
        session.onResume(scope)
        assertEquals(0, host.reloads)
        // Built before the marks were known: read again, so the lines that came while away are marked.
        host.rowsMarks = Long.MAX_VALUE to Long.MAX_VALUE
        session.onResume(scope)
        assertEquals(1, host.reloads)
    }

    @Test
    fun aResumeWhileStoppedReadsNothing() {
        session.onStarted(false, scope)
        session.onResume(scope)
        assertFalse(session.reading.value)
        assertEquals(0, host.reloads)
    }

    @Test
    fun leavingKeepsTheNewestLineAsSeen() {
        host.newest = 42
        host.max = 50
        away(1)
        assertEquals(42L, host.storedSeenUpTo)
        assertEquals(42L, session.seenUpTo)
        assertEquals(50L, session.unreadUntil)
    }

    @Test
    fun afterLongEnoughAwayOnlyTheSeenLinesAreHidden() {
        host.newest = 42
        away(10)
        assertEquals(42L, host.hidden)
    }

    /** Runs what is launched in it only when told ([run]). */
    private class Later {
        val queued = ArrayList<Runnable>()
        val scope = CoroutineScope(java.util.concurrent.Executor { queued += it }.asCoroutineDispatcher())
        fun run() {
            while (queued.isNotEmpty()) queued.removeAt(0).run()
        }
    }

    /**
     * After a stop, the seen lines leave the screen at onStart, before the window shows: Android may show it
     * before onResume. The hide is written after, on another thread, and the page is read only once it is.
     */
    @Test
    fun theSeenLinesLeaveTheScreenAtStartBeforeTheHideIsWritten() {
        host.newest = 42
        host.max = 50
        val later = Later()
        session.onPause()
        session.onStarted(false, scope)
        now += 10 * 60_000L
        session.onStarted(true, later.scope)
        assertEquals(listOf("drop 42"), host.events)
        session.onResume(later.scope)
        assertEquals(listOf("drop 42"), host.events)
        assertNull(host.hidden)
        assertFalse(session.reading.value)
        later.run()
        assertEquals(listOf("drop 42", "hide 42"), host.events)
        assertTrue(session.reading.value)
    }

    /** A pause with no stop (the shade pulled down) leaves home shown: the clean screen comes at onResume. */
    @Test
    fun withoutAStopTheSeenLinesLeaveAtResume() {
        host.newest = 42
        session.onPause()
        now += 10 * 60_000L
        assertTrue(host.events.isEmpty())
        session.onResume(scope)
        assertEquals(listOf("drop 42", "hide 42"), host.events)
    }

    @Test
    fun aShortTimeAwayHidesNothing() {
        host.newest = 42
        away(9)
        assertNull(host.hidden)
        assertTrue(host.events.isEmpty())
    }

    @Test
    fun freshOffHidesNothing() {
        host.newest = 42
        host.freshMinutes = 0
        away(60)
        assertNull(host.hidden)
    }

    @Test
    fun nothingSeenYetHidesNothing() {
        away(60)
        assertNull(host.hidden)
    }

    @Test
    fun theFirstResumeHidesNothing() {
        host.storedSeenUpTo = 42
        session.onResume(scope)
        assertNull(host.hidden)
    }

    @Test
    fun aFailedReadKeepsTheLastUnreadMark() {
        host.newest = 42
        host.max = 50
        away(1)
        host.maxFails = true
        away(1)
        assertEquals(50L, session.unreadUntil)
    }

    @Test
    fun aLockSincePauseStartsFresh() {
        host.newest = 42
        host.freshOnLock = true
        away(1, lock = true)
        assertEquals(42L, host.hidden)
    }

    @Test
    fun noLockAndInsideTheTimeKeepsTheScreen() {
        host.newest = 42
        host.freshOnLock = true
        away(1)
        assertNull(host.hidden)
    }

    /** A lock home was already shown after doesn't count at the next return. */
    @Test
    fun aLockBeforeThePauseDoesntCount() {
        host.newest = 42
        host.freshOnLock = true
        away(1, lock = true)
        host.hidden = null
        away(1)
        assertNull(host.hidden)
    }

    @Test
    fun withFreshOnLockOffOnlyTheTimeCounts() {
        host.newest = 42
        away(1, lock = true)
        assertNull(host.hidden)
        away(10, lock = true)
        assertEquals(42L, host.hidden)
    }

    /** With log.fresh at 0, a lock still starts fresh. */
    @Test
    fun aLockStartsFreshWithTheTimeOff() {
        host.newest = 42
        host.freshMinutes = 0
        host.freshOnLock = true
        away(1, lock = true)
        assertEquals(42L, host.hidden)
    }

    /**
     * A lock while home is stopped (the keyguard over it) makes it clean at once, so the unlock shows it
     * clean: the start and the resume after it change nothing more.
     */
    @Test
    fun aLockWhileStoppedStartsFreshAtTheLock() {
        host.newest = 42
        host.freshOnLock = true
        session.onPause()
        session.onStarted(false, scope)
        session.onLocked(scope)
        assertEquals(listOf("drop 42", "hide 42"), host.events)
        session.onStarted(true, scope)
        session.onResume(scope)
        assertEquals(listOf("drop 42", "hide 42"), host.events)
        assertTrue(session.reading.value)
    }

    /** Seen again before the unlock (the screen coming on with the keyguard up), the lock changes nothing more. */
    @Test
    fun aLockSeenTwiceStartsFreshOnce() {
        host.newest = 42
        host.freshOnLock = true
        session.onPause()
        session.onStarted(false, scope)
        session.onLocked(scope)
        session.onLocked(scope)
        session.onStarted(true, scope)
        session.onResume(scope)
        assertEquals(listOf("drop 42", "hide 42"), host.events)
    }

    /** Paused but still shown, home waits for its resume: it isn't cleaned in front of you. */
    @Test
    fun aLockWhilePausedButShownWaitsForTheResume() {
        host.newest = 42
        host.freshOnLock = true
        session.onPause()
        session.onLocked(scope)
        assertTrue(host.events.isEmpty())
        session.onResume(scope)
        assertEquals(42L, host.hidden)
    }

    /** An unlock seen just after the resume is the one home came back from: it doesn't count for the next time away. */
    @Test
    fun aLockSeenWhileShownDoesntCount() {
        host.newest = 42
        host.freshOnLock = true
        session.onResume(scope)
        session.onLocked(scope)
        away(1)
        assertNull(host.hidden)
    }

    /** With log.fresh-on-lock off, a lock while stopped hides nothing, and the time still counts at the start. */
    @Test
    fun withFreshOnLockOffALockWhileStoppedHidesNothing() {
        host.newest = 42
        session.onPause()
        session.onStarted(false, scope)
        session.onLocked(scope)
        assertTrue(host.events.isEmpty())
        now += 10 * 60_000L
        session.onStarted(true, scope)
        assertEquals(listOf("drop 42", "hide 42"), host.events)
    }

    /** Long enough away, a lock seen while stopped makes home clean then too. */
    @Test
    fun aLockWhileStoppedAfterTheTimeStartsFreshThen() {
        host.newest = 42
        session.onPause()
        session.onStarted(false, scope)
        now += 10 * 60_000L
        session.onLocked(scope)
        assertEquals(42L, host.hidden)
    }

    /**
     * With log.fresh-on-lock on, home hides its content as the screen goes off: the frames as the keyguard comes
     * in and the phone's picture of home for the unlock would show the old lines. Any other time it doesn't.
     */
    @Test
    fun homeHidesItsContentAsTheScreenGoesOffWithFreshOnLock() {
        assertTrue(HomeSession.hidesAsScreenGoesOff(freshOnLock = true, interactive = false))
        assertFalse("leaving for an app", HomeSession.hidesAsScreenGoesOff(freshOnLock = true, interactive = true))
        assertFalse("setting off", HomeSession.hidesAsScreenGoesOff(freshOnLock = false, interactive = false))
        assertFalse(HomeSession.hidesAsScreenGoesOff(freshOnLock = false, interactive = true))
    }
}
