// LAST_UPDATED: [2026-12-10 Thu 01:08]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * Kolahal's moments of touch feedback, each with the kind Android made for it ([kind], a
 * `HapticFeedbackConstants` value). Every haptic in the app is one of these, played by [Haptics].
 * A phone without a kind plays what `HapticFeedbackConstantsCompat` falls back to, or nothing.
 * Lab's haptics test lists the same kinds (HapticsLab.USED).
 */
enum class Haptic(val kind: Int) {
    /** A long-press takes effect: a line's, a chip's or a card's actions open, Arrange widgets opens. */
    PRESS(HapticFeedbackConstantsCompat.LONG_PRESS),

    /** A drag begins: a widget is lifted, a row is picked up by its handle. */
    LIFT(HapticFeedbackConstantsCompat.DRAG_START),

    /** What was lifted is let go. */
    DROP(HapticFeedbackConstantsCompat.GESTURE_END),

    /** A gesture passes the point where letting go acts: a swipe that will act, the app selector's list or far side. */
    THRESHOLD(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE),

    /** The gesture goes back under that point: letting go there no longer acts. */
    UNTHRESHOLD(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_DEACTIVATE),

    /** An action is done: a swipe's action, an app launched by holding still. */
    DONE(HapticFeedbackConstantsCompat.CONFIRM),

    /** A step on a stepped control: a letter, a landing place, a size, a row passed, a page turned. */
    STEP(HapticFeedbackConstantsCompat.SEGMENT_TICK),

    /** Frequent small steps: the apps in the app selector, the clock's hours. */
    FREQUENT_STEP(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK),

    /** A key of the key bar. */
    KEY(HapticFeedbackConstantsCompat.KEYBOARD_TAP);

    companion object {
        /** What a gesture that [was] past its threshold and [now] is (or isn't) plays: null when it stays on one side. */
        fun crossing(was: Boolean, now: Boolean): Haptic? = when {
            now && !was -> THRESHOLD
            was && !now -> UNTHRESHOLD
            else -> null
        }
    }
}

/** Plays [Haptic]s on [view], as the view's own touch feedback (`ViewCompat.performHapticFeedback`). */
@JvmInline
value class Haptics(private val view: View) {
    fun play(moment: Haptic) {
        ViewCompat.performHapticFeedback(view, moment.kind)
    }

    /** Plays the [Haptic.crossing] from [was] to [now], if any, and gives [now], for the next move. */
    fun cross(was: Boolean, now: Boolean): Boolean {
        Haptic.crossing(was, now)?.let(::play)
        return now
    }
}

/** [Haptics] on the screen's view. */
@Composable
@ReadOnlyComposable
fun currentHaptics(): Haptics = Haptics(LocalView.current)
