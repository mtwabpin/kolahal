// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.data.Keys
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
        for (fps in listOf(30, 60, 120)) assertEquals(15, ShaderClock.fps(ShaderClock.Pace(fps = fps), null, ShaderClock.MAX_FPS, warm = true))
        assertEquals(30, ShaderClock.fps(ShaderClock.Pace.DEFAULT, null, ShaderClock.MAX_FPS, warm = false))
        // One that is drawn less often anyway stays as it is.
        assertEquals(10, ShaderClock.fps(ShaderClock.Pace(fps = 10), null, ShaderClock.MAX_FPS, warm = true))
        // A touch is followed at that rate too, and doesn't hurry the frame it waits for.
        val sand = pace("// @animated", "// @fps 10", uniforms = "uniform float time; uniform float2 touch;")
        assertEquals(15, ShaderClock.fps(sand, 0L, ShaderClock.MAX_FPS, warm = true))
        assertTrue(ShaderClock.touchHurries(sand, 10, ShaderClock.MAX_FPS))
        assertFalse(ShaderClock.touchHurries(sand, 10, ShaderClock.MAX_FPS, warm = true))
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

    private val full = ShaderClock.FPS

    /** Under the highest maximum, on a cool phone. */
    private fun fps(pace: ShaderClock.Pace, sinceTouchMs: Long?) = ShaderClock.fps(pace, sinceTouchMs, ShaderClock.MAX_FPS)
    private fun hurries(pace: ShaderClock.Pace, fps: Int) = ShaderClock.touchHurries(pace, fps, ShaderClock.MAX_FPS)

    /** Without `@fps` and `@settles`, a shader that moves is drawn 30 times a second, touched or not, as it always was. */
    @Test
    fun withoutTheLinesNothingChanges() {
        for (uniforms in listOf("uniform float time;", "uniform float time; uniform float2 touch;", "uniform float touchAge;", "uniform float time; uniform float pressed;")) {
            val p = pace("// @animated", uniforms = uniforms)
            assertEquals(uniforms, ShaderClock.FPS, p.fps)
            assertEquals(uniforms, ShaderClock.IDLE_MS, p.settlesMs)
            assertFalse(uniforms, p.onlyAfterTouch)
            for (since in listOf(null, 0L, 2_000L, ShaderClock.IDLE_MS - 1, 10 * ShaderClock.IDLE_MS)) {
                assertEquals("$uniforms $since", full, fps(p, since))
            }
            assertFalse(hurries(p, full))
        }
        assertEquals(ShaderClock.Pace.DEFAULT, pace("// @animated"))
        assertEquals(30, full)
    }

    /** A slow scene is drawn as often as it says; one that doesn't read the touch stays so when touched. */
    @Test
    fun aSlowSceneIsDrawnAsOftenAsItSays() {
        val mist = pace("// @animated", "// @fps 10")
        assertFalse(mist.readsTouch)
        for (since in listOf(null, 0L, 2_000L, 8_000L)) assertEquals(10, fps(mist, since))
        assertFalse(hurries(mist, 10))
        assertEquals(1, fps(pace("// @animated", "// @fps 1"), null))
    }

    /** One with `@fps 10` that reads the touch: 30 a second while a touch settles (5 s), then 10 again. */
    @Test
    fun aTouchIsFollowedSmoothlyUntilItSettles() {
        val sand = pace("// @animated", "// @fps 10", "// @settles 5", uniforms = "uniform float time; uniform float2 touch; uniform float touchAge;")
        assertTrue(sand.readsTouch)
        assertFalse(sand.onlyAfterTouch)
        assertEquals(5_000L, sand.settlesMs)
        assertEquals(10, fps(sand, null))
        assertEquals(full, fps(sand, 0L))
        assertEquals(full, fps(sand, 2_000L))
        assertEquals(full, fps(sand, 4_999L))
        assertEquals(10, fps(sand, 5_000L))
        assertEquals(10, fps(sand, 8_000L))
        // A loop that draws 10 a second wakes at a touch; one at 30 a second needn't.
        assertTrue(hurries(sand, 10))
        assertFalse(hurries(sand, full))
        // `pressed` is reading the touch too.
        assertTrue(pace("// @fps 10", uniforms = "uniform float time; uniform float pressed;").readsTouch)
        // Without `@settles`, a touch is followed for the idle time.
        val noSettles = pace("// @animated", "// @fps 10", uniforms = "uniform float time; uniform float2 touch;")
        assertEquals(full, fps(noSettles, ShaderClock.IDLE_MS - 1))
        assertEquals(10, fps(noSettles, null))
    }

    /** A shader that moves only with the touch (`ink`), with `@settles`: drawn while a touch settles, not before the first, not after. */
    @Test
    fun aShaderThatMovesOnlyWithTheTouchStops() {
        val ink = pace("// @animated", "// @settles 4", uniforms = "uniform float2 touch; uniform float touchAge;")
        assertTrue(ink.onlyAfterTouch)
        assertNull(fps(ink, null))
        assertEquals(full, fps(ink, 0L))
        assertEquals(full, fps(ink, 3_999L))
        assertNull(fps(ink, 4_000L))
        assertNull(fps(ink, 60_000L))
        // Its `@fps` matters only for the frames it has, which are all after a touch.
        val slow = pace("// @animated", "// @fps 5", "// @settles 4", uniforms = "uniform float touchAge;")
        assertEquals(full, fps(slow, 1_000L))
        assertNull(fps(slow, 5_000L))
        // Without `@settles`, as it always was: the idle time stops it, and turning it on counts as a touch there.
        val plain = pace("// @animated", uniforms = "uniform float touchAge;")
        assertFalse(plain.onlyAfterTouch)
        assertEquals(full, fps(plain, null))
        // With `time` or `progress` it has a clock of its own, and doesn't stop.
        for (other in listOf("uniform float time;", "uniform float progress;")) {
            val p = pace("// @animated", "// @settles 4", uniforms = "uniform float touchAge; $other")
            assertFalse(other, p.onlyAfterTouch)
            assertEquals(other, full, fps(p, 10_000L))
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
        for (since in listOf(null, 0L, 2_000L, 8_000L)) assertEquals("$since", 10, fps(sand, since))
        assertFalse(hurries(sand, 10))
        val ink = off("// @animated", "// @settles 4", uniforms = "uniform float2 touch; uniform float touchAge;")
        assertTrue(ink.onlyAfterTouch)
        assertTrue(ink.stands)
        for (since in listOf(null, 0L, 3_999L)) assertNull("$since", fps(ink, since))
        assertFalse(hurries(ink, full))
        // One that doesn't read the touch is drawn as with it on.
        val mist = off("// @animated", "// @fps 10", uniforms = "uniform float time;")
        assertEquals(pace("// @animated", "// @fps 10").copy(touch = false), mist)
        assertEquals(10, fps(mist, 0L))
        // On, as it always was: the default, and nothing stands.
        assertTrue(ShaderClock.Pace.DEFAULT.touch)
        assertFalse(pace("// @animated", "// @settles 4", uniforms = "uniform float touchAge;").stands)
    }

    /** A shader may ask for more than 30: then it has it, touched or not, and it has no more than the user's maximum. */
    @Test
    fun aFastShaderIsDrawnAsOftenAsItSaysUnderTheMaximum() {
        val rain = pace("// @animated", "// @fps 60", "// @settles 5", uniforms = "uniform float time; uniform float2 touch;")
        for (since in listOf(null, 0L, 8_000L)) {
            assertEquals(60, fps(rain, since))
            assertEquals(60, ShaderClock.fps(rain, since, 60))
            assertEquals(30, ShaderClock.fps(rain, since, 30))
        }
        assertFalse(hurries(rain, 60))
        assertEquals(120, fps(pace("// @animated", "// @fps 120"), null))
        // A higher maximum raises none that didn't ask for more: a slow one follows a touch at 30.
        val sand = pace("// @animated", "// @fps 10", uniforms = "uniform float time; uniform float2 touch;")
        assertEquals(30, fps(sand, 0L))
        assertEquals(10, ShaderClock.fps(sand, null, 30))
        assertEquals(30, fps(pace("// @animated"), null))
        // One that moves only with the touch, too.
        val ink = pace("// @animated", "// @fps 60", "// @settles 4", uniforms = "uniform float touchAge;")
        assertEquals(60, fps(ink, 0L))
        assertNull(fps(ink, null))
    }

    /** What `screen.shader-fps` says, and its default, the one that the clock counts with where nothing is known yet. */
    @Test
    fun theMaximumIsTheSetting() {
        assertEquals(listOf(30, 60, 120), Keys.SHADER_FPS.choices.map(ShaderClock::most))
        assertEquals(ShaderClock.MOST, ShaderClock.most(Keys.SHADER_FPS.default))
        assertEquals(ShaderClock.MOST, ShaderClock.most(""))
        assertEquals(ShaderClock.MAX_FPS, ShaderClock.most("500"))
    }

    /** The screen is asked for a rate only above 30, which every screen shows evenly. */
    @Test
    fun onlyAFastShaderAsksTheScreen() {
        assertEquals(listOf(0f, 0f, 0f, 60f, 120f), listOf(1, 10, 30, 60, 120).map(ShaderClock::asks))
    }

    /** The phone's lean is read as often as before, but for a moving shader that is drawn more often. */
    @Test
    fun theLeanComesAsOftenAsAFastShaderNeeds() {
        assertEquals(30, ShaderClock.tiltFps(pace("// @animated", "// @fps 10"), moves = true, 120))
        assertEquals(60, ShaderClock.tiltFps(pace("// @animated", "// @fps 60"), moves = true, 120))
        assertEquals(30, ShaderClock.tiltFps(pace("// @animated", "// @fps 60"), moves = true, 30))
        assertEquals(30, ShaderClock.tiltFps(pace("// @fps 60"), moves = false, 120))
    }

    /**
     * A shader that a finger can turn has no clock of it: a still one stays still, and one that moves keeps its own rate.
     * The frames of a glide come at the user's maximum, fewer on a warm phone, and also where nothing else moves.
     */
    @Test
    fun aTurnHasFramesOfItsOwn() {
        val slow = pace("// @animated", "// @fps 10", uniforms = "uniform float time; uniform float2 turn;")
        assertEquals(pace("// @animated", "// @fps 10"), slow)
        assertFalse(slow.readsTouch)
        assertFalse(ShaderMeta.parse("uniform shader content; uniform float2 turn;").animated)
        assertEquals(listOf(30, 60, 120), listOf(30, 60, 120).map { ShaderClock.turnFps(calm, it) })
        assertEquals(60, ShaderClock.turnFps(calm.copy(batterySaver = true, animationsOff = true, batteryPercent = 5), 60))
        assertEquals(ShaderClock.WARM_FPS, ShaderClock.turnFps(calm.copy(warm = true), 60))
        assertEquals(ShaderClock.WARM_FPS, ShaderClock.turnFps(calm.copy(hot = true), 60))
    }

    /** A one-off shader is drawn as often as the maximum lets it, or as its header says; a touch changes nothing. */
    @Test
    fun aOneOffShaderIsAsSmoothAsItCanBe() {
        val hearts = pace("// @once 6", "// @settles 1", uniforms = "uniform float touchAge;")
        assertEquals(ShaderClock.Pace(fps = ShaderClock.MAX_FPS), hearts)
        for (most in listOf(30, 60, 120)) assertEquals(most, ShaderClock.fps(hearts, null, most))
        assertEquals(24, ShaderClock.fps(pace("// @once 6", "// @fps 24"), null, 60))
    }

    /** The clock keeps time over two weeks of movement at 30 frames a second, and still moves at the end. */
    @Test
    fun theClockKeepsTimeForDays() {
        val elapsed = ShaderClock.Elapsed()
        val period = ShaderPacer.periodNs(ShaderClock.FPS)
        val day = 86_400L * ShaderClock.FPS
        for (d in 1..14) {
            for (i in 0 until day) elapsed.add(period)
            // A float is exact to a sixteenth of a second there.
            assertEquals("day $d", d * day * period / 1e9, elapsed.seconds.toDouble(), 0.07)
        }
        val before = elapsed.seconds
        for (i in 0 until ShaderClock.FPS) elapsed.add(period)
        assertEquals(1f, elapsed.seconds - before, 0.13f)
        // One that goes on from a moment starts exactly there.
        val later = ShaderClock.Elapsed(1.2f)
        assertEquals(1.2f, later.seconds, 0f)
        later.add(500_000_000L)
        assertEquals(1.7f, later.seconds, 0.0001f)
    }

    /** A step of the clock is the time between frames, but a pause is one frame, also at a few frames a second. */
    @Test
    fun aPauseIsOneStep() {
        val period = ShaderPacer.periodNs(60)
        assertEquals(period, ShaderClock.step(period, period))
        assertEquals(ShaderClock.PAUSE_NS, ShaderClock.step(5_000_000_000L, period))
        assertEquals(0L, ShaderClock.step(-10L, period))
        assertEquals(1_000_000_000L, ShaderClock.step(1_000_000_000L, 1_000_000_000L))
        assertEquals(2_000_000_000L, ShaderClock.step(9_000_000_000L, 1_000_000_000L))
    }
}
