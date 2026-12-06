// LAST_UPDATED: [2026-12-05 Sat 01:31]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One-off shaders ([ShaderPlay]): one at a time, for a bounded time. */
class ShaderPlayTest {
    @After
    fun tearDown() {
        ShaderPlay.current.value?.let(ShaderPlay::done)
    }

    @Test
    fun oneAtATime() {
        assertTrue(ShaderPlay.play("hearts", null, at = 1_000))
        assertFalse(ShaderPlay.play("confetti", null, at = 2_000))
        val playing = ShaderPlay.current.value!!
        assertEquals("hearts", playing.name)
        ShaderPlay.done(playing)
        assertNull(ShaderPlay.current.value)
        assertTrue(ShaderPlay.play("confetti", 4f, at = 3_000))
        // Done with the one before doesn't end this one.
        ShaderPlay.done(playing)
        assertEquals("confetti", ShaderPlay.current.value?.name)
        assertEquals(4f, ShaderPlay.current.value?.seconds)
    }

    /** One that home never showed doesn't keep others out for ever. */
    @Test
    fun oneThatWaitedTooLongMakesRoom() {
        assertTrue(ShaderPlay.play("hearts", null, at = 0))
        assertFalse(ShaderPlay.play("confetti", null, at = ShaderPlay.WAIT_MS))
        assertTrue(ShaderPlay.play("confetti", null, at = ShaderPlay.WAIT_MS + 1))
    }

    /** `ShaderActions.playHere` turns a shader that was turned off on again in [ShaderPlay.play]'s first: only when it plays. */
    @Test
    fun firstRunsOnlyWhenItStarts() {
        var ran = 0
        assertTrue(ShaderPlay.play("hearts", null, at = 1_000) { ran++ })
        assertEquals(1, ran)
        assertFalse(ShaderPlay.play("confetti", null, at = 2_000) { ran++ })
        assertEquals(1, ran)
        assertEquals("hearts", ShaderPlay.current.value?.name)
    }

    /**
     * The Shaders screen's Play takes the place of the one that plays (`replace`): the new one starts from its beginning,
     * and the end of the one it replaced doesn't end it. Its first runs, as it starts. Without `replace`, as for
     * `shader play` and a script's `shader.play`, the second is still left out.
     */
    @Test
    fun theShadersScreenPlaysAtOnce() {
        assertTrue(ShaderPlay.play("hearts", null, at = 1_000))
        val hearts = ShaderPlay.current.value!!
        hearts.elapsed = 2.5f
        assertFalse(ShaderPlay.play("pulse", null, at = 2_000))
        assertEquals(hearts, ShaderPlay.current.value)
        var ran = 0
        assertTrue(ShaderPlay.play("pulse", null, at = 2_000, replace = true) { ran++ })
        assertEquals(1, ran)
        val pulse = ShaderPlay.current.value!!
        assertEquals("pulse", pulse.name)
        assertEquals(0f, pulse.elapsed)
        // The replaced one's screen saying it is done changes nothing.
        ShaderPlay.done(hearts)
        assertEquals(pulse, ShaderPlay.current.value)
        ShaderPlay.done(pulse)
        assertNull(ShaderPlay.current.value)
    }

    /** A tap on the one that plays starts it again, as a new play that the old one's end can't end, even in the same millisecond. */
    @Test
    fun theSameOneStartsAgain() {
        assertTrue(ShaderPlay.play("hearts", 4f, at = 5_000))
        val first = ShaderPlay.current.value!!
        first.elapsed = 3f
        assertTrue(ShaderPlay.play("hearts", 4f, at = 5_000, replace = true))
        val again = ShaderPlay.current.value!!
        assertNotEquals(first, again)
        assertTrue(again.at > first.at)
        assertEquals(0f, again.elapsed)
        // Back and forth within one millisecond: each is still a play of its own.
        assertTrue(ShaderPlay.play("pulse", null, at = 5_000, replace = true))
        assertTrue(ShaderPlay.play("hearts", 4f, at = 5_000, replace = true))
        val third = ShaderPlay.current.value!!
        ShaderPlay.done(first)
        ShaderPlay.done(again)
        assertEquals(third, ShaderPlay.current.value)
    }

    /** How far it has played goes with the play, for the next screen to draw it to go on from; it isn't part of what it equals. */
    @Test
    fun itKeepsHowFarItHasPlayed() {
        assertTrue(ShaderPlay.play("hearts", 4f, at = 1_000))
        val playing = ShaderPlay.current.value!!
        assertEquals(0f, playing.elapsed)
        playing.elapsed = 2.5f
        assertEquals(2.5f, ShaderPlay.current.value?.elapsed)
        assertEquals(ShaderPlay.Playing("hearts", 4f, 1_000), playing)
        // Done with an equal one ends it all the same.
        ShaderPlay.done(ShaderPlay.Playing("hearts", 4f, 1_000))
        assertNull(ShaderPlay.current.value)
    }

    @Test
    fun itsTimeIsBounded() {
        ShaderPlay.play("hearts", 600f, at = 0)
        assertEquals(ShaderPlay.MAX_SECONDS, ShaderPlay.current.value?.seconds)
        ShaderPlay.done(ShaderPlay.current.value!!)
        ShaderPlay.play("hearts", 0.1f, at = 0)
        assertEquals(ShaderPlay.MIN_SECONDS, ShaderPlay.current.value?.seconds)
    }
}
