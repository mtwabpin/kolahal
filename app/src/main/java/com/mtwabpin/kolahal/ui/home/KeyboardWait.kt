// LAST_UPDATED: [2026-12-25 Fri 13:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.platform.SoftwareKeyboardController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The prompt's on-screen keyboard, which can come up a moment later. It is up about 0.1 s after a tap, over the place
 * where the finger is, so the second tap of a double tap on the prompt (`gesture.prompt-double-tap`) would go to its keys.
 * After a tap that may be the first of two ([firstTap]), what asks for the keyboard waits: the prompt's input as it
 * starts ([comesUp]), and [show]. One tap brings it up once the time for a second one is over. A double tap leaves it down.
 *
 * With nothing to wait for, [show] and [hide] are [keyboard]'s own. Used on the main thread alone.
 */
internal class KeyboardWait(
    private val scope: CoroutineScope,
    private val keyboard: () -> SoftwareKeyboardController?,
) : SoftwareKeyboardController {
    private val waiting = MutableStateFlow(false)

    /** Something asked for the keyboard during the wait. */
    private var asked = false

    /** What the last wait ended with: the keyboard comes up. */
    private var up = true
    private var timer: Job? = null

    val isWaiting: Boolean get() = waiting.value

    /** A tap that may be the first of two was let go. Without a second one in [ms], the keyboard comes up. */
    fun firstTap(ms: Long) {
        waiting.value = true
        endIn(ms)
    }

    /** A finger went down again during the wait: what it does decides ([end]), at the latest when it is a long press, after [ms]. */
    fun pressed(ms: Long) {
        if (isWaiting) endIn(ms)
    }

    /**
     * The second tap was let go: the keyboard stays down. The wait lasts until this touch is over: the text field and the
     * line get it after this, and what they ask for is still the double tap's.
     */
    fun doubleTap() {
        if (isWaiting) endIn(0, show = false)
    }

    /** Ends the wait. The keyboard comes up if it was asked for, or stays down when not [show]. */
    fun end(show: Boolean) {
        if (!isWaiting) return
        timer?.cancel()
        timer = null
        val wanted = asked
        asked = false
        up = show
        waiting.value = false
        if (show && wanted) keyboard()?.show()
    }

    /** Waits until the wait is over, and says whether the keyboard is to come up. True at once with nothing to wait for. */
    suspend fun comesUp(): Boolean {
        if (!isWaiting) return true
        waiting.first { !it }
        return up
    }

    override fun show() {
        if (isWaiting) asked = true else keyboard()?.show()
    }

    override fun hide() {
        end(show = false)
        keyboard()?.hide()
    }

    private fun endIn(ms: Long, show: Boolean = true) {
        timer?.cancel()
        timer = scope.launch {
            delay(ms)
            // This job is the timer: ending it must not cancel what comes after.
            timer = null
            end(show)
        }
    }
}
