// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How often what moves on home may be drawn while a shader is on it, and where. */
class MovesOverShaderTest {
    private val moves = MovesOverShader()

    @Test
    fun withoutAShaderItMovesAsOftenAsItAsks() {
        assertFalse(moves.over)
        assertEquals(30, moves.rate(30))
    }

    /** Over a picture it is drawn beside the shader, so the shader's rate and its pauses don't matter. */
    @Test
    fun overAPictureTheShadersRateDoesntMatter() {
        moves.shown(picture = true) { 0 }
        assertTrue(moves.over)
        assertEquals(30, moves.rate(30))
    }

    /** Each frame under a shader for text draws the shader too: never more often than it draws by itself. */
    @Test
    fun underAShaderForTextItMovesWithTheShader() {
        var fps = 10
        moves.shown(picture = false) { fps }
        assertFalse(moves.over)
        assertEquals(10, moves.rate(30))
        fps = 60
        assertEquals(30, moves.rate(30))
        fps = 0
        assertEquals("the shader is paused", 0, moves.rate(30))
    }

    /** One for text that never moves has no rate of its own to follow. */
    @Test
    fun underAStillShaderForTextItMovesAsOftenAsItAsks() {
        moves.shown(picture = false, rate = null)
        assertEquals(30, moves.rate(30))
    }

    @Test
    fun onceTheShaderIsGoneItIsDrawnInItsPlace() {
        moves.shown(picture = true, rate = null)
        moves.gone()
        assertFalse(moves.over)
        assertEquals(30, moves.rate(30))
    }
}
