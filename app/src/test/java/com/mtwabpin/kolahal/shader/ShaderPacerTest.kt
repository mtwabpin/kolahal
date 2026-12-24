// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Which of the screen's frames a moving shader is drawn at ([ShaderPacer]), on screens of several rates. */
class ShaderPacerTest {
    /** What a loop did on a screen: the [frames] it drew, by the screen's own count, the [steps] of its clock, and how often it woke. */
    private class Run(val frames: List<Int>, val steps: List<Long>, val wakes: Int) {
        /** From each frame drawn to the next, in frames of the screen. */
        val gaps = frames.zipWithNext { a, b -> b - a }
    }

    /**
     * Runs a loop for [seconds] on a screen of [hz], as home's and the wallpaper's do: it sleeps as the pacer says, takes the
     * screen's next frame, and draws it when it is due, for [workMs]. [fps] may change with time. The frames' times waver by
     * [waverUs].
     */
    private fun run(hz: Double, seconds: Double = 2.0, waverUs: Int = 0, workMs: (Int) -> Double = { 2.0 }, fps: (Long) -> Int): Run {
        val pacer = ShaderPacer()
        val vsync = 1e9 / hz
        fun at(n: Int) = (START + n * vsync + (if (n % 2 == 0) waverUs else -waverUs) * 1_000L).toLong()
        val frames = ArrayList<Int>()
        val steps = ArrayList<Long>()
        var wakes = 0
        var now = START.toLong()
        var n = 0
        while (true) {
            val rate = fps(now - START.toLong())
            now += pacer.sleepMs(now, rate) * 1_000_000L
            while (at(n) <= now) n++
            if (at(n) - START > seconds * 1e9) return Run(frames, steps, wakes)
            wakes++
            now = at(n)
            if (!pacer.due(now, rate)) continue
            steps += pacer.drawn(now, rate)
            frames += n
            now += (workMs(frames.size) * 1e6).toLong()
        }
    }

    private fun even(hz: Double, fps: Int, each: Int, waverUs: Int = 0) {
        val run = run(hz, waverUs = waverUs) { fps }
        assertEquals("$fps a second at $hz Hz", setOf(each), run.gaps.toSet())
        // The clock keeps the frames' time: what moves is where it should be at each.
        val vsync = 1e9 / hz
        for (step in run.steps.drop(1)) assertTrue("$step", abs(step - each * vsync) <= 2_000 * waverUs + 2)
    }

    /** 60 a second is each frame or each Nth, never one and then two: even at every rate. It is never more than 60. */
    @Test
    fun sixtyIsEvenOnEveryScreen() {
        even(60.0, 60, 1)
        even(59.94, 60, 1)
        even(60.4, 60, 1)
        even(120.0, 60, 2)
        // 45 and 48 a second: the most that is even and not over 60.
        even(90.0, 60, 2)
        even(144.0, 60, 3)
    }

    @Test
    fun theOtherRatesAreEvenToo() {
        even(60.0, 120, 1)
        even(90.0, 120, 1)
        even(120.0, 120, 1)
        even(144.0, 120, 2)
        for ((hz, each) in listOf(60.0 to 2, 90.0 to 3, 120.0 to 4, 144.0 to 5)) even(hz, 30, each)
        for ((hz, each) in listOf(60.0 to 6, 90.0 to 9, 120.0 to 12)) even(hz, 10, each)
        for ((hz, each) in listOf(60.0 to 3, 120.0 to 6)) even(hz, 20, each)
        for ((hz, each) in listOf(60.0 to 4, 90.0 to 6, 120.0 to 8)) even(hz, ShaderClock.WARM_FPS, each)
    }

    /** A screen's frames waver by some tenths of a ms, and none is missed or drawn too soon for it. */
    @Test
    fun framesThatWaverStayEven() {
        for (us in listOf(100, 300)) {
            even(60.0, 60, 1, us)
            even(90.0, 60, 2, us)
            even(120.0, 60, 2, us)
            even(144.0, 60, 3, us)
            even(120.0, 120, 1, us)
            even(60.0, 30, 2, us)
        }
    }

    /** A slow scene sleeps: it wakes for the frame it draws, or one more, not for each of the screen's. */
    @Test
    fun aLowRateIsCheap() {
        for (hz in listOf(60.0, 90.0, 120.0, 144.0)) for (fps in listOf(1, 10, 15, 20, 30)) {
            val run = run(hz, seconds = 4.0) { fps }
            assertTrue("$fps at $hz Hz: ${run.frames.size} frames, ${run.wakes} wakes", run.wakes <= 2 * run.frames.size)
        }
        val mist = run(120.0, seconds = 4.0) { 10 }
        assertEquals(mist.frames.size, mist.wakes)
        // 60 a second takes each frame of the screen, as a sleep could miss one.
        assertEquals(0L, ShaderPacer().apply { drawn(0L, 60) }.sleepMs(1_000_000L, 60))
        assertEquals(94L, ShaderPacer().apply { drawn(0L, 10) }.sleepMs(0L, 10))
        assertEquals(84L, ShaderPacer().apply { drawn(0L, 10) }.sleepMs(10_000_000L, 10))
    }

    /** Another maximum, or a phone that gets warm, counts from the next frame on. */
    @Test
    fun anotherRateCountsAtOnce() {
        val pace = ShaderClock.Pace(fps = 120)
        // 60, then 120, then 30 for a second each, then a warm phone.
        val run = run(120.0, seconds = 4.0) { ns ->
            val second = (ns / 1_000_000_000L).toInt()
            ShaderClock.fps(pace, null, listOf(60, 120, 30, 30)[second.coerceAtMost(3)], warm = second >= 3)!!
        }
        fun gapsIn(second: Int) = run.frames.zipWithNext().filter { (a, b) -> a > 120 * second + 10 && b < 120 * (second + 1) }.map { (a, b) -> b - a }.toSet()
        assertEquals(setOf(2), gapsIn(0))
        assertEquals(setOf(1), gapsIn(1))
        assertEquals(setOf(4), gapsIn(2))
        assertEquals(setOf(8), gapsIn(3))
    }

    /** A frame that takes too long delays the next one, and none is made up for: no two come sooner than the rate says. */
    @Test
    fun aSlowFrameLeavesNoQueue() {
        val run = run(60.0, workMs = { if (it == 20) 90.0 else 2.0 }) { 60 }
        assertEquals(listOf(6), run.gaps.filter { it != 1 })
        // The clock takes the whole gap: what moves is where it should be.
        assertTrue(run.steps.any { abs(it - 100_000_000L) < 100 })
        // One that is always too slow draws as often as it can, evenly.
        assertEquals(setOf(2), run(60.0, workMs = { 20.0 }) { 60 }.gaps.toSet())
    }

    /** A pause moves the clock by a step, not by all the time that passed. The first frame of a loop moves it by one period. */
    @Test
    fun aPauseIsOneStep() {
        val pacer = ShaderPacer()
        assertEquals(ShaderPacer.periodNs(60), pacer.drawn(5_000_000_000L, 60))
        assertEquals(ShaderClock.PAUSE_NS, pacer.drawn(9_000_000_000L, 60))
        pacer.restart()
        assertTrue(pacer.due(9_000_000_001L, 1))
        assertEquals(0L, pacer.sleepMs(9_000_000_001L, 1))
        assertEquals(ShaderPacer.periodNs(1), pacer.drawn(9_500_000_000L, 1))
    }

    /** A touch on a slow scene doesn't wait for its next frame. */
    @Test
    fun aTouchHurriesTheNextFrame() {
        val pacer = ShaderPacer()
        pacer.drawn(0L, 10)
        assertFalse(pacer.due(16_666_667L, 10))
        pacer.hurry()
        assertEquals(0L, pacer.sleepMs(10_000_000L, 10))
        assertTrue(pacer.due(16_666_667L, 10))
        assertEquals(16_666_667L, pacer.drawn(16_666_667L, 30))
        // Only that one.
        assertFalse(pacer.due(33_333_333L, 30))
        assertTrue(pacer.due(50_000_000L, 30))
    }

    /** A loop that starts right after a draw waits a period for its first frame. */
    @Test
    fun aLoopAfterADrawWaits() {
        val pacer = ShaderPacer()
        pacer.start(1_000_000_000L)
        assertEquals(27L, pacer.sleepMs(1_000_000_000L, 30))
        assertFalse(pacer.due(1_016_666_667L, 30))
        assertTrue(pacer.due(1_033_333_333L, 30))
        assertEquals(ShaderPacer.periodNs(30), pacer.drawn(1_050_000_000L, 30))
    }

    private companion object {
        /** The clock of the screen's frames doesn't start at 0. */
        const val START = 3e12
    }
}
