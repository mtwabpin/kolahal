// REVIEWED: no
package com.mtwabpin.kolahal.shader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The `turn` uniform ([ShaderTurn]): how far a drag turns it, where it stops, how it glides, and that it comes to rest. */
class ShaderTurnTest {
    private val turn = ShaderTurn()
    private val half = PI.toFloat()

    /** Steps at 60 frames a second until it rests; returns how many that took. */
    private fun glide(): Int {
        var frames = 0
        while (turn.moving) {
            turn.step(1 / 60f)
            assertTrue("it never rests", ++frames < 600)
        }
        return frames
    }

    @Test
    fun aDragOverTheWidthIsHalfATurn() {
        turn.drag(540f, 0f, 1080f)
        assertEquals(half / 2, turn.x, 1e-4f)
        assertEquals(0f, turn.y, 0f)
        turn.drag(-1080f, 108f, 1080f)
        assertEquals(-half / 2, turn.x, 1e-4f)
        assertEquals(half / 10, turn.y, 1e-4f)
        assertFalse(turn.moving)
    }

    /** A hundred turns: it stays within half a turn each way, and its sine and cosine never jump. */
    @Test
    fun aroundItGoesOnWithoutAnEnd() {
        var all = 0.0
        repeat(2_000) {
            val (s, c) = sin(turn.x) to cos(turn.x)
            turn.drag(100f, 0f, 1000f)
            all += PI / 10
            assertTrue("${turn.x}", abs(turn.x) <= half + 1e-3f)
            assertTrue("it jumped at $all", abs(sin(turn.x) - s) < 0.33f && abs(cos(turn.x) - c) < 0.33f)
        }
        assertEquals(sin(all).toFloat(), sin(turn.x), 0.01f)
        assertEquals(cos(all).toFloat(), cos(turn.x), 0.01f)
    }

    @Test
    fun upAndDownItStops() {
        turn.drag(0f, 5_000f, 1080f)
        assertEquals(ShaderTurn.MOST_Y, turn.y, 0f)
        // Back at once: what was dragged past the end doesn't count.
        turn.drag(0f, -108f, 1080f)
        assertEquals(ShaderTurn.MOST_Y - half / 10, turn.y, 1e-4f)
        turn.drag(0f, -5_000f, 1080f)
        assertEquals(-ShaderTurn.MOST_Y, turn.y, 0f)
        assertEquals(80f, Math.toDegrees(ShaderTurn.MOST_Y.toDouble()).toFloat(), 1e-3f)
    }

    /** It goes the way the finger went, slower and slower, and then nothing changes any more. */
    @Test
    fun letGoItGlidesToAStop() {
        turn.fling(800f, -300f, 1000f)
        assertTrue(turn.moving)
        var x = turn.x
        var step = Float.MAX_VALUE
        var frames = 0
        while (turn.moving) {
            turn.step(1 / 60f)
            assertTrue("faster after $frames", turn.x - x in 0f..step + 1e-5f)
            step = turn.x - x
            x = turn.x
            assertTrue("it never rests", ++frames < 180)
        }
        assertEquals(0.8f * half * ShaderTurn.GLIDE_S, turn.x, 0.01f)
        assertEquals(-0.3f * half * ShaderTurn.GLIDE_S, turn.y, 0.01f)
        val y = turn.y
        repeat(10) { turn.step(1f) }
        assertEquals(x, turn.x, 0f)
        assertEquals(y, turn.y, 0f)
    }

    /** The same way at every frame rate. */
    @Test
    fun aGlideDoesntDependOnTheFrames() {
        val ends = listOf(15, 60, 120).map { fps ->
            ShaderTurn().apply {
                fling(700f, 200f, 1000f)
                while (moving) step(1f / fps)
            }
        }
        for (end in ends) {
            assertEquals(ends[0].x, end.x, 0.01f)
            assertEquals(ends[0].y, end.y, 0.01f)
        }
    }

    @Test
    fun aGlideHasAFastestSpeedAndStopsAtTheEndUpAndDown() {
        turn.fling(0f, 1e9f, 1000f)
        assertTrue(glide() < 120)
        assertEquals(ShaderTurn.MOST_Y, turn.y, 0f)
        turn.goBack(glides = false)
        // Three quarters of a turn to the right is a quarter to the left.
        turn.fling(1e9f, 0f, 1000f)
        assertTrue(glide() < 120)
        assertEquals(-half / 2, turn.x, 0.02f)
    }

    @Test
    fun aFingerStopsAGlide() {
        turn.fling(800f, 0f, 1000f)
        turn.step(1 / 60f)
        val x = turn.x
        turn.hold()
        assertFalse(turn.moving)
        turn.step(1 / 60f)
        assertEquals(x, turn.x, 0f)
        turn.fling(800f, 0f, 1000f)
        turn.drag(10f, 0f, 1000f)
        assertFalse(turn.moving)
    }

    @Test
    fun itGoesBackToTheStart() {
        turn.drag(700f, 300f, 1000f)
        turn.goBack(glides = true)
        assertTrue(turn.moving)
        assertTrue(glide() < 60)
        assertEquals(0f, turn.x, 0f)
        assertEquals(0f, turn.y, 0f)
        // Nothing to do there.
        turn.goBack(glides = true)
        assertFalse(turn.moving)
        turn.drag(700f, 300f, 1000f)
        turn.goBack(glides = false)
        assertFalse(turn.moving)
        assertEquals(0f, turn.x, 0f)
        assertEquals(0f, turn.y, 0f)
    }

    /** A finger that rests before it lifts, a surface without a size, a speed that is no number. */
    @Test
    fun whatIsNoMoveMovesNothing() {
        turn.fling(1f, 0f, 1000f)
        assertFalse(turn.moving)
        turn.drag(10f, 10f, 0f)
        turn.fling(Float.NaN, Float.POSITIVE_INFINITY, 1000f)
        assertFalse(turn.moving)
        assertEquals(0f, turn.x, 0f)
        assertEquals(0f, turn.y, 0f)
    }
}
