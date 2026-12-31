// REVIEWED: no
package com.mtwabpin.kolahal.shader

import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * The `turn` uniform: how far a finger turned what a shader shows in 3D, in radians. [x] is around the upright axis,
 * positive when the front goes to the right, [y] up and down, positive when the front goes down.
 *
 * - What is under the finger goes with it: the surface's width is half a turn ([drag]).
 * - [x] goes on without an end. It is kept from -π to π, a whole turn apart, which a sine and a cosine don't notice.
 *   [y] stops at [MOST_Y] each way, so nothing ends up upside down.
 * - Let go, it glides to a stop ([fling]), and [goBack] takes it back to the start. Each [step] is one frame of that, and
 *   nothing moves once it is there ([moving]): then no frame is needed.
 *
 * Everywhere else than in a scene over the whole screen the uniform is 0, 0 ([ShaderFrame.turnX]).
 *
 * Plain Kotlin (ShaderTurnTest). For one thread at a time.
 */
class ShaderTurn {
    /** The uniform's first number: around the upright axis. */
    var x = 0f
        private set

    /** The uniform's second number: up and down. */
    var y = 0f
        private set

    /** In radians a second. */
    private var speedX = 0f
    private var speedY = 0f

    /** It is on its way back to 0, 0. */
    private var returns = false

    /** It moves by itself: each frame needs a [step]. */
    val moving: Boolean get() = returns || speedX != 0f || speedY != 0f

    /** Stops where it is, as when a finger touches it. */
    fun hold() {
        speedX = 0f
        speedY = 0f
        returns = false
    }

    /** Turned by [byX] and [byY], in radians. */
    fun turnBy(byX: Float, byY: Float) {
        hold()
        add(byX, byY)
    }

    /** A finger moved [byX], [byY] px on a surface [width] px wide. */
    fun drag(byX: Float, byY: Float, width: Float) = turnBy(angle(byX, width), angle(byY, width))

    /** The finger let go at [speedX], [speedY] px a second on a surface [width] px wide: it glides on from there. */
    fun fling(speedX: Float, speedY: Float, width: Float) {
        hold()
        this.speedX = angle(speedX, width).coerceIn(-MOST_SPEED, MOST_SPEED)
        this.speedY = angle(speedY, width).coerceIn(-MOST_SPEED, MOST_SPEED)
        rest()
    }

    /** Back to the start, the short way: at once, or with [glides] in the next steps. */
    fun goBack(glides: Boolean) {
        hold()
        if (glides) returns = x != 0f || y != 0f
        else {
            x = 0f
            y = 0f
        }
    }

    /** One frame, [seconds] after the one before. Nothing while it isn't [moving]. */
    fun step(seconds: Float) {
        if (!moving) return
        if (returns) {
            val left = exp(-seconds / BACK_S)
            x *= left
            y *= left
            if (hypot(x, y) < LEAST) goBack(glides = false)
            return
        }
        val left = exp(-seconds / GLIDE_S)
        add(speedX * GLIDE_S * (1f - left), speedY * GLIDE_S * (1f - left))
        speedX *= left
        speedY *= left
        // At its end up and down, only the way around goes on.
        if (abs(y) >= MOST_Y) speedY = 0f
        rest()
    }

    private fun add(byX: Float, byY: Float) {
        x = (x + byX).IEEErem(WHOLE)
        y = (y + byY).coerceIn(-MOST_Y, MOST_Y)
    }

    /** Too slow to see is stopped. */
    private fun rest() {
        if (hypot(speedX, speedY) < LEAST_SPEED) hold()
    }

    companion object {
        /** The uniform's name. */
        const val NAME = "turn"

        /** How many numbers it holds. */
        const val FLOATS = 2

        /** The furthest up and down: 80 degrees. */
        const val MOST_Y = (80 * PI / 180).toFloat()

        /** A glide slows down with this time constant, in seconds, about as a list does. */
        const val GLIDE_S = 0.25f

        /** Back to the start with this time constant, in seconds. */
        const val BACK_S = 0.1f

        /** The fastest glide, in radians a second: it goes on for three quarters of a turn. */
        const val MOST_SPEED = (6 * PI).toFloat()

        /** Slower than this, in radians a second, is standing still. */
        const val LEAST_SPEED = 0.02f

        /** So near the start, in radians, it is there. */
        private const val LEAST = 0.002f

        private const val WHOLE = (2 * PI).toFloat()

        /** [px] on a surface [width] px wide, as an angle. 0 for what is no number and for a surface without a size. */
        private fun angle(px: Float, width: Float): Float =
            if (width > 0f && px.isFinite()) (px / width * PI).toFloat() else 0f
    }
}
