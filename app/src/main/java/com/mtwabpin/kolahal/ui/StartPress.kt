// LAST_UPDATED: [2026-12-21 Mon 12:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * Where the press on a row went down: at its start or not, for a row whose start is a control of its
 * own, as a todo's checkbox on the Todo page and the Todos card's dot are. The row's tap asks [take],
 * and taps at the start go to the control instead: the row's padding beside the control is part of
 * the control's reach, as Material counts it, not the row's.
 *
 * The answer holds from the press until the row's tap takes it, also when the row taps a moment after
 * the lift (the widgets page waits for a second quick tap); a press that becomes a scroll drops it, and
 * the next press notes its own. A screen reader's click has no touch, so it is the row's.
 */
internal class StartPress {
    private var atStart = false

    /** Whether the press that ends in this tap went down at the row's start. */
    fun take(): Boolean = atStart.also { atStart = false }

    internal fun note(start: Boolean) {
        atStart = start
    }
}

/** A [StartPress] for one row, kept while it shows. */
@Composable
internal fun rememberStartPress(): StartPress = remember { StartPress() }

/**
 * Notes in [press] whether each press goes down within [reach] of the row's start, its right edge in
 * a right-to-left layout, without taking the press from the row: the row still sees it and taps.
 */
@Composable
internal fun Modifier.startPress(press: StartPress, reach: Dp): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return pointerInput(press, reach, rtl) {
        val px = reach.toPx()
        awaitEachGesture {
            // Before the row: it taps on the lift, in the main pass.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            press.note(if (rtl) down.position.x >= size.width - px else down.position.x < px)
            // Until the finger lifts: a move the list takes for a scroll drops it.
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if (change.isConsumed && change.positionChanged()) press.note(false)
            }
        }
    }
}
