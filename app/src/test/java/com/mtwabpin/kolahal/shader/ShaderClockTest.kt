// LAST_UPDATED: [2026-12-22 Tue 21:29]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a moving shader's time moves ([ShaderClock]). */
class ShaderClockTest {
    private val calm = ShaderClock.Phone(
        batterySaver = false,
        animationsOff = false,
        hot = false,
        charging = false,
        batteryPercent = 80,
    )

    @Test
    fun timeMovesWhileHomeIsUsed() {
        assertTrue(ShaderClock.moves(calm, 0))
        assertTrue(ShaderClock.moves(calm, ShaderClock.IDLE_MS - 1))
    }

    /** It stops after a minute without a touch, and where the phone should rest, but a charger keeps it going. */
    @Test
    fun timeStopsWhenTheScreenIsLeftAloneOrThePhoneShouldRest() {
        assertFalse(ShaderClock.moves(calm, ShaderClock.IDLE_MS))
        assertFalse(ShaderClock.moves(calm.copy(batteryPercent = ShaderClock.LOW_BATTERY - 1), 0))
        val charging = calm.copy(charging = true, batteryPercent = 3)
        assertTrue(ShaderClock.moves(charging, 10 * ShaderClock.IDLE_MS))
        // But nothing beats battery saver, the accessibility setting or a hot phone.
        assertFalse(ShaderClock.moves(charging.copy(batterySaver = true), 0))
        assertFalse(ShaderClock.moves(charging.copy(animationsOff = true), 0))
        assertFalse(ShaderClock.moves(charging.copy(hot = true), 0))
    }

    /** A warm phone keeps a shader moving, 15 times a second at most; only a hot one stops it. */
    @Test
    fun aWarmPhoneDrawsLessOftenAndAHotOneStops() {
        // 0 none, 1 light, 2 moderate, 3 severe, 4 critical, 5 emergency, 6 shutdown.
        assertEquals(listOf(2), (0..6).filter { ShaderPhone.warm(it) })
        assertEquals(listOf(3, 4, 5, 6), (0..6).filter { ShaderPhone.hot(it) })
        assertTrue(ShaderClock.moves(calm.copy(warm = true), 0))
        assertEquals(66L, ShaderClock.eased(33L, warm = true))
        assertEquals(33L, ShaderClock.eased(33L, warm = false))
        // One that is drawn less often anyway stays as it is.
        assertEquals(100L, ShaderClock.eased(100L, warm = true))
    }

    /** The Shaders tab and `shader` say that shaders are paused, with the first reason that holds, or slowed down. */
    @Test
    fun itSaysWhyShadersArePausedOrSlowedDown() {
        assertNull(ShaderClock.note(calm))
        assertNull(ShaderClock.paused(calm.copy(warm = true)))
        assertEquals("Moving shaders use a lower frame rate while the phone is warm", ShaderClock.note(calm.copy(warm = true)))
        assertEquals("Moving shaders are paused in battery saver", ShaderClock.note(calm.copy(batterySaver = true, warm = true)))
        assertEquals("Moving shaders are paused while the phone is hot", ShaderClock.note(calm.copy(hot = true, batteryPercent = 5)))
        assertEquals("Moving shaders are paused in battery saver", ShaderClock.note(calm.copy(batterySaver = true, hot = true)))
        assertEquals("Moving shaders are paused with Remove animations on", ShaderClock.note(calm.copy(animationsOff = true)))
        assertEquals("Moving shaders are paused while the phone is nearly out of battery", ShaderClock.note(calm.copy(batteryPercent = 5)))
    }

    private fun pace(vararg lines: String, uniforms: String = "uniform float time;") =
        ShaderClock.Pace.of(ShaderMeta.parse(lines.joinToString("\n") + "\nuniform shader content; $uniforms"))

    private val full = 1_000L / ShaderClock.FPS

    /** Without `@fps` and `@settles`, a shader that moves is drawn 30 times a second, touched or not, as it always was. */
    @Test
    fun withoutTheLinesNothingChanges() {
        for (uniforms in listOf("uniform float time;", "uniform float time; uniform float2 touch;", "uniform float touchAge;", "uniform float time; uniform float pressed;")) {
            val p = pace("// @animated", uniforms = uniforms)
            assertEquals(uniforms, ShaderClock.FPS, p.fps)
            assertEquals(uniforms, ShaderClock.IDLE_MS, p.settlesMs)
            assertFalse(uniforms, p.onlyAfterTouch)
            for (since in listOf(null, 0L, 2_000L, ShaderClock.IDLE_MS - 1, 10 * ShaderClock.IDLE_MS)) {
                assertEquals("$uniforms $since", full, ShaderClock.frameMs(p, since))
            }
            assertFalse(ShaderClock.touchHurries(p, full))
        }
        assertEquals(ShaderClock.Pace.DEFAULT, pace("// @animated"))
        // 33 ms, the frame it always had.
        assertEquals(33L, full)
    }

    /** A slow scene is drawn as often as it says; one that doesn't read the touch stays so when touched. */
    @Test
    fun aSlowSceneIsDrawnAsOftenAsItSays() {
        val mist = pace("// @animated", "// @fps 10")
        assertFalse(mist.readsTouch)
        for (since in listOf(null, 0L, 2_000L, 8_000L)) assertEquals(100L, ShaderClock.frameMs(mist, since))
        assertFalse(ShaderClock.touchHurries(mist, 100L))
        assertEquals(1_000L, ShaderClock.frameMs(pace("// @animated", "// @fps 1"), null))
    }

    /** One with `@fps 10` that reads the touch: 30 a second while a touch settles (5 s), then 10 again. */
    @Test
    fun aTouchIsFollowedSmoothlyUntilItSettles() {
        val sand = pace("// @animated", "// @fps 10", "// @settles 5", uniforms = "uniform float time; uniform float2 touch; uniform float touchAge;")
        assertTrue(sand.readsTouch)
        assertFalse(sand.onlyAfterTouch)
        assertEquals(5_000L, sand.settlesMs)
        assertEquals(100L, ShaderClock.frameMs(sand, null))
        assertEquals(full, ShaderClock.frameMs(sand, 0L))
        assertEquals(full, ShaderClock.frameMs(sand, 2_000L))
        assertEquals(full, ShaderClock.frameMs(sand, 4_999L))
        assertEquals(100L, ShaderClock.frameMs(sand, 5_000L))
        assertEquals(100L, ShaderClock.frameMs(sand, 8_000L))
        // A loop that sleeps 100 ms wakes at a touch; one at 30 a second needn't.
        assertTrue(ShaderClock.touchHurries(sand, 100L))
        assertFalse(ShaderClock.touchHurries(sand, full))
        // `pressed` is reading the touch too.
        assertTrue(pace("// @fps 10", uniforms = "uniform float time; uniform float pressed;").readsTouch)
        // Without `@settles`, a touch is followed for the idle time.
        val noSettles = pace("// @animated", "// @fps 10", uniforms = "uniform float time; uniform float2 touch;")
        assertEquals(full, ShaderClock.frameMs(noSettles, ShaderClock.IDLE_MS - 1))
        assertEquals(100L, ShaderClock.frameMs(noSettles, null))
    }

    /** A shader that moves only with the touch (`ink`), with `@settles`: drawn while a touch settles, not before the first, not after. */
    @Test
    fun aShaderThatMovesOnlyWithTheTouchStops() {
        val ink = pace("// @animated", "// @settles 4", uniforms = "uniform float2 touch; uniform float touchAge;")
        assertTrue(ink.onlyAfterTouch)
        assertNull(ShaderClock.frameMs(ink, null))
        assertEquals(full, ShaderClock.frameMs(ink, 0L))
        assertEquals(full, ShaderClock.frameMs(ink, 3_999L))
        assertNull(ShaderClock.frameMs(ink, 4_000L))
        assertNull(ShaderClock.frameMs(ink, 60_000L))
        // Its `@fps` matters only for the frames it has, which are all after a touch.
        val slow = pace("// @animated", "// @fps 5", "// @settles 4", uniforms = "uniform float touchAge;")
        assertEquals(full, ShaderClock.frameMs(slow, 1_000L))
        assertNull(ShaderClock.frameMs(slow, 5_000L))
        // Without `@settles`, as it always was: the idle time stops it, and turning it on counts as a touch there.
        val plain = pace("// @animated", uniforms = "uniform float touchAge;")
        assertFalse(plain.onlyAfterTouch)
        assertEquals(full, ShaderClock.frameMs(plain, null))
        // With `time` or `progress` it has a clock of its own, and doesn't stop.
        for (other in listOf("uniform float time;", "uniform float progress;")) {
            val p = pace("// @animated", "// @settles 4", uniforms = "uniform float touchAge; $other")
            assertFalse(other, p.onlyAfterTouch)
            assertEquals(other, full, ShaderClock.frameMs(p, 10_000L))
        }
    }

    /**
     * With `screen.shader-touch` off no touch changes how often a shader is drawn: one that reads the touch keeps its
     * `@fps`, a touch hurries nothing, and one that moves only with the touch never moves, so nothing runs for it.
     */
    @Test
    fun withTouchOffATouchStartsNoFrames() {
        fun off(vararg lines: String, uniforms: String) =
            ShaderClock.Pace.of(ShaderMeta.parse(lines.joinToString("\n") + "\nuniform shader content; $uniforms"), touch = false)
        val sand = off("// @animated", "// @fps 10", "// @settles 5", uniforms = "uniform float time; uniform float2 touch; uniform float touchAge;")
        assertFalse(sand.touch)
        assertFalse(sand.readsTouch)
        assertFalse(sand.stands)
        for (since in listOf(null, 0L, 2_000L, 8_000L)) assertEquals("$since", 100L, ShaderClock.frameMs(sand, since))
        assertFalse(ShaderClock.touchHurries(sand, 100L))
        val ink = off("// @animated", "// @settles 4", uniforms = "uniform float2 touch; uniform float touchAge;")
        assertTrue(ink.onlyAfterTouch)
        assertTrue(ink.stands)
        for (since in listOf(null, 0L, 3_999L)) assertNull("$since", ShaderClock.frameMs(ink, since))
        assertFalse(ShaderClock.touchHurries(ink, full))
        // One that doesn't read the touch is drawn as with it on.
        val mist = off("// @animated", "// @fps 10", uniforms = "uniform float time;")
        assertEquals(pace("// @animated", "// @fps 10").copy(touch = false), mist)
        assertEquals(100L, ShaderClock.frameMs(mist, 0L))
        // On, as it always was: the default, and nothing stands.
        assertTrue(ShaderClock.Pace.DEFAULT.touch)
        assertFalse(pace("// @animated", "// @settles 4", uniforms = "uniform float touchAge;").stands)
    }

    /** A one-off shader keeps the default, whatever its header says. */
    @Test
    fun aOneOffShaderIsNotPaced() {
        assertEquals(ShaderClock.Pace.DEFAULT, pace("// @once 6", "// @fps 5", "// @settles 1", uniforms = "uniform float touchAge;"))
    }

    /** The clock keeps time over two weeks of movement at 30 frames a second, and still moves at the end. */
    @Test
    fun theClockKeepsTimeForDays() {
        val elapsed = ShaderClock.Elapsed()
        val day = 86_400_000L / full
        for (d in 1..14) {
            for (i in 0 until day) elapsed.add(full)
            // A float is exact to a sixteenth of a second there.
            assertEquals("day $d", d * day * full / 1000.0, elapsed.seconds.toDouble(), 0.07)
        }
        val before = elapsed.seconds
        for (i in 0 until ShaderClock.FPS) elapsed.add(full)
        assertEquals(1f, elapsed.seconds - before, 0.13f)
        // One that goes on from a moment starts exactly there.
        val later = ShaderClock.Elapsed(1.2f)
        assertEquals(1.2f, later.seconds, 0f)
        later.add(500L)
        assertEquals(1.7f, later.seconds, 0.0001f)
    }

    /** A step of the clock is the time between frames, but a pause is one frame, also at a few frames a second. */
    @Test
    fun aPauseIsOneStep() {
        assertEquals(full, ShaderClock.step(full, full))
        assertEquals(ShaderClock.PAUSE_MS, ShaderClock.step(5_000L, full))
        assertEquals(0L, ShaderClock.step(-10L, full))
        assertEquals(1_000L, ShaderClock.step(1_000L, 1_000L))
        assertEquals(2_000L, ShaderClock.step(9_000L, 1_000L))
    }
}
