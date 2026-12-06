// LAST_UPDATED: [2026-12-05 Sat 02:39]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What makes two taps on the prompt a double tap. The limits are Android's defaults: a long press at
 * 400 ms, a touch slop of 8 dp, a second tap 40 to 300 ms after the first, and a double-tap slop of
 * 100 dp, here in pixels at density 2.625 (21 px and 262.5 px).
 */
class PromptTapsTest {
    private val longPress = 400L
    private val touchSlop = 21f
    private val minGap = 40L
    private val maxGap = 300L
    private val doubleTapSlop = 262.5f

    private fun tap(downMs: Long, upMs: Long, farthest: Float = 0f) =
        PromptTaps.isTap(downMs, upMs, farthest, longPress, touchSlop)

    private fun second(lastUpMs: Long, downMs: Long, dx: Float = 0f, dy: Float = 0f) =
        PromptTaps.isSecondTap(lastUpMs, 100f, 50f, downMs, 100f + dx, 50f + dy, minGap, maxGap, doubleTapSlop)

    /** A quick press that stays put is a tap. */
    @Test
    fun aQuickStillPressIsATap() {
        assertTrue(tap(1_000, 1_080))
        assertTrue(tap(1_000, 1_080, farthest = 21f))
    }

    /** Held to the long-press time it is a long press (paste), not a tap. */
    @Test
    fun aLongPressIsNoTap() {
        assertTrue(tap(1_000, 1_399))
        assertFalse(tap(1_000, 1_400))
        assertFalse(tap(1_000, 2_000))
    }

    /** A press that moves past the touch slop is a drag or a swipe, not a tap. */
    @Test
    fun aPressThatMovesIsNoTap() {
        assertFalse(tap(1_000, 1_080, farthest = 21.5f))
        assertFalse(tap(1_000, 1_080, farthest = 200f))
    }

    /** A second tap from 40 to 300 ms after the first was let go makes a double tap. */
    @Test
    fun aSecondTapInTimeMakesADoubleTap() {
        assertTrue(second(1_000, 1_040))
        assertTrue(second(1_000, 1_150))
        assertTrue(second(1_000, 1_300))
    }

    /** Too soon is a bounce of the same finger, too late is a tap of its own. */
    @Test
    fun aSecondTapTooSoonOrTooLateDoesNot() {
        assertFalse(second(1_000, 1_039))
        assertFalse(second(1_000, 1_301))
        assertFalse(second(1_000, 5_000))
        // Before the first one was let go: never.
        assertFalse(second(1_000, 990))
    }

    /** The second tap must land within the double-tap slop of the first, in any direction. */
    @Test
    fun aSecondTapFarAwayDoesNot() {
        assertTrue(second(1_000, 1_150, dx = 262.5f))
        assertTrue(second(1_000, 1_150, dx = -150f, dy = 150f))
        assertFalse(second(1_000, 1_150, dx = 263f))
        assertFalse(second(1_000, 1_150, dx = 200f, dy = -200f))
    }
}
