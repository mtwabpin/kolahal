// LAST_UPDATED: [2026-12-22 Tue 16:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.RunWidget.Companion.EVERY_MS
import com.mtwabpin.kolahal.script.RunWidget.Companion.STANDS_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a run's card hears of what the run sets ([RunWidget]), and what is kept when the run ends. */
class RunWidgetTest {
    private var clock = 10_000L

    /** What the card was told of, in order: each content's description. */
    private val told = mutableListOf<String?>()

    /** The timers set, each with the time it is due at. */
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var placed = true
    private val run = RunWidget(
        tell = { content -> placed.also { if (it) told += content.json } },
        later = { ms, action -> timers += clock + ms to action },
        now = { clock },
    )

    /** [ms] pass, and the timers due by then fire at their times. */
    private fun pass(ms: Long) {
        val until = clock + ms
        while (true) {
            val next = timers.filter { it.first <= until }.minByOrNull { it.first } ?: break
            timers -= next
            clock = next.first
            next.second()
        }
        clock = until
    }

    private fun kept(failed: Boolean = false, stopped: Boolean = false) = run.end(failed, stopped)?.json

    /** Most runs: one call, and the end. The card hears of the end only, so nothing is told here. */
    @Test
    fun aCallRightBeforeTheEndTellsNothing() {
        run.set("sunny")
        pass(STANDS_MS - 1)
        assertEquals(RunWidget.Content("sunny", 10_000), run.end(failed = false, stopped = false))
        pass(1_000)
        assertEquals(emptyList<String?>(), told)
        assertFalse(run.shown)
    }

    /** A content that stands is told once, also while the plugin sleeps, and its end keeps the last one. */
    @Test
    fun aContentThatStandsIsTold() {
        run.set("connecting")
        run.goesOn()
        pass(STANDS_MS)
        assertEquals(listOf<String?>("connecting"), told)
        assertTrue(run.shown)
        pass(5_000)
        run.set("connected")
        assertEquals("connected", kept())
        pass(5_000)
        assertEquals(listOf<String?>("connecting"), told)
    }

    /** Calls in quick succession are told a few times a second, each time as the last one was. */
    @Test
    fun aLoopOfCallsIsToldAFewTimesASecond() {
        for (i in 1..20) {
            run.set("$i")
            pass(50)
        }
        assertTrue("$told", told.size in 2..4)
        pass(EVERY_MS)
        assertEquals("20", told.last())
    }

    /** The same content again, or a change taken back before it was told, tells nothing. */
    @Test
    fun theSameContentIsNotToldAgain() {
        run.set("on")
        pass(1_000)
        run.set("on")
        pass(1_000)
        run.set("off")
        run.set("on")
        pass(1_000)
        assertEquals(listOf<String?>("on"), told)
    }

    /** `widget.clear` is a content like any other: told when it stands, and kept at the end. */
    @Test
    fun aClearIsToldAndKept() {
        run.set(null)
        pass(STANDS_MS)
        assertEquals(listOf<String?>(null), told)
        val end = run.end(failed = false, stopped = false)
        assertEquals(RunWidget.Content(null, 10_000), end)
    }

    /** A run that fails after a step keeps nothing: it stood, or the plugin waited after it, however short. */
    @Test
    fun aFailedRunDropsAStep() {
        run.set("connecting")
        pass(STANDS_MS)
        assertNull(kept(failed = true))
    }

    @Test
    fun aRequestThatFailsAtOnceDropsTheStepBeforeIt() {
        run.set("connecting")
        run.goesOn()
        assertNull(run.end(failed = true, stopped = false))
        assertFalse(run.shown)
    }

    /** The state as it is, and then the error: the plugin's last word stays. */
    @Test
    fun aContentSetRightBeforeTheErrorStays() {
        run.set("connecting")
        run.goesOn()
        pass(2_000)
        run.set("disconnected")
        assertEquals("disconnected", kept(failed = true))
    }

    /** A run that Android stopped said no last word. */
    @Test
    fun aStoppedRunKeepsNothing() {
        run.set("connecting")
        assertNull(kept(stopped = true))
    }

    /** A widget that isn't placed hears nothing. */
    @Test
    fun aWidgetThatIsNotPlacedIsNotTold() {
        placed = false
        run.set("connecting")
        pass(1_000)
        assertFalse(run.shown)
    }

    /** A run that set nothing keeps nothing, and a call after the end changes nothing. */
    @Test
    fun nothingComesFromNothing() {
        assertNull(kept())
        run.set("late")
        pass(1_000)
        assertEquals(emptyList<String?>(), told)
    }
}
