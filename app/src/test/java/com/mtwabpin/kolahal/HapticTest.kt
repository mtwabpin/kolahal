// LAST_UPDATED: [2026-12-10 Thu 01:08]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Kolahal's moments of touch feedback ([Haptic]): the kind Android made for each, and a threshold's crossing. */
class HapticTest {
    @Test
    fun eachMomentPlaysTheKindAndroidMadeForIt() {
        assertEquals(
            mapOf(
                Haptic.PRESS to HapticFeedbackConstants.LONG_PRESS,
                Haptic.LIFT to HapticFeedbackConstants.DRAG_START,
                Haptic.DROP to HapticFeedbackConstants.GESTURE_END,
                Haptic.THRESHOLD to HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE,
                Haptic.UNTHRESHOLD to HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE,
                Haptic.DONE to HapticFeedbackConstants.CONFIRM,
                Haptic.STEP to HapticFeedbackConstants.SEGMENT_TICK,
                Haptic.FREQUENT_STEP to HapticFeedbackConstants.SEGMENT_FREQUENT_TICK,
                Haptic.KEY to HapticFeedbackConstants.KEYBOARD_TAP,
            ),
            Haptic.entries.associateWith { it.kind },
        )
        // Each moment is a kind of its own.
        assertEquals(Haptic.entries.size, Haptic.entries.map { it.kind }.toSet().size)
    }

    @Test
    fun aThresholdIsFeltEachWayItIsCrossed() {
        assertEquals(Haptic.THRESHOLD, Haptic.crossing(was = false, now = true))
        assertEquals(Haptic.UNTHRESHOLD, Haptic.crossing(was = true, now = false))
        assertNull(Haptic.crossing(was = false, now = false))
        assertNull(Haptic.crossing(was = true, now = true))
    }
}
