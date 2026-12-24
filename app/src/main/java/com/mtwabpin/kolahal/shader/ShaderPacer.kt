// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

/**
 * Which of the screen's own frames one frame loop draws a moving shader at, for a rate in frames a second
 * ([ShaderClock.fps]). Every loop has one: home's, a card's, a one-off's, the live wallpaper's.
 *
 * - It draws at the first frame of the screen that comes a whole period after the frame it drew last ([due]). That is each
 *   Nth one, always the same N, so the motion is even: 60 a second is every frame at 60 Hz and every second one at 120 Hz.
 *   Where the rate doesn't divide the screen's, N is the next larger: 45 a second at 90 Hz and 48 at 144 Hz, for 60. So
 *   it never draws more often than asked.
 * - A low rate sleeps until just before the frame it wants, rather than wake at each frame of the screen ([sleepMs]). A
 *   high one asks for each frame: a sleep ends a little late now and then, and would miss one.
 * - The shader's clock moves by the time between the two frames ([drawn]), so what moves is where it should be at each.
 * - It counts from the frame drawn last, not from a plan: after a frame that took too long the next one is a period later,
 *   and none is made up for.
 *
 * Times are in ns, on the clock of the screen's frames (`System.nanoTime`).
 */
class ShaderPacer {
    /** The frame drawn last, or when the loop began ([start]); null when the next frame is to be drawn. */
    private var last: Long? = null

    /** The next frame is the first of its loop: there is none before it to measure from. */
    private var first = true

    /** The next frame of the screen is to be drawn, whatever the rate ([hurry]). */
    private var hurried = false

    /** Starts over: the next frame of the screen is drawn. */
    fun restart() {
        last = null
        first = true
        hurried = false
    }

    /** Starts over at [nowNs], when a frame was just drawn outside the loop: the next one is a period later. */
    fun start(nowNs: Long) {
        restart()
        last = nowNs
    }

    /** The next frame of the screen is drawn: a touch doesn't wait for a slow shader's next frame. */
    fun hurry() {
        hurried = true
    }

    /** Whether the screen's frame at [frameNs] is one to draw, at [fps] frames a second. */
    fun due(frameNs: Long, fps: Int): Boolean {
        val from = last ?: return true
        val gap = frameNs - from
        // A clock that went back is another one.
        return hurried || gap < 0L || gap >= periodNs(fps) - slackNs(fps)
    }

    /**
     * The frame at [frameNs] is drawn: how far the shader's clock moves for it, in ns. One period for the first frame of a
     * loop, and at most [ShaderClock.PAUSE_NS] or two periods after a pause ([ShaderClock.step]), so nothing jumps.
     */
    fun drawn(frameNs: Long, fps: Int): Long {
        val from = last
        val step = if (first || from == null) periodNs(fps) else ShaderClock.step(frameNs - from, periodNs(fps))
        last = frameNs
        first = false
        hurried = false
        return step
    }

    /** How long to sleep at [nowNs] before asking for the screen's next frame, in ms; 0 to ask at once. */
    fun sleepMs(nowNs: Long, fps: Int): Long {
        val from = last ?: return 0L
        if (hurried) return 0L
        val spent = (nowNs - from).coerceAtLeast(0L)
        val sleep = (periodNs(fps) - spent) / 1_000_000L - EARLY_MS
        return if (sleep < LEAST_SLEEP_MS) 0L else sleep
    }

    companion object {
        /** From one frame to the next at [fps] frames a second. */
        fun periodNs(fps: Int): Long = 1_000_000_000L / fps.coerceAtLeast(1)

        /**
         * How much sooner than a period a frame still counts as one later: a screen of 60 Hz isn't exactly one, and the
         * times of its frames waver. Less than what tells one N from the next: 1.4 ms, for 120 a second at 144 Hz.
         */
        private fun slackNs(fps: Int): Long = maxOf(1_000_000L, periodNs(fps) / 25)

        /** How much before the frame it wants a sleep ends. Less than a frame at 144 Hz, so it wakes for one frame, or two. */
        const val EARLY_MS = 6L

        /** A sleep shorter than this isn't worth the frames it may miss. */
        const val LEAST_SLEEP_MS = 12L
    }
}
