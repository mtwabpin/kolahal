// LAST_UPDATED: [2026-12-28 Mon 18:28]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.terminal.PinnedTurns
import com.mtwabpin.kolahal.ui.lastShown
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * What the pinned line shows now, the same for both looks of home ([PinnedHeader], and `TtyPinned` on the grid): its [items],
 * and the [index] of the one whose turn it is. Made by [rememberPinnedLine].
 */
internal class PinnedLineState(val items: List<PinnedItem>, val index: Int, val dots: Boolean, val showNext: () -> Unit, private val hold: (Boolean) -> Unit) {
    /** The items stay while a finger is on the line. It only watches the touches, so the item's own tap and long press still work. */
    val holding: Modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                hold(event.changes.any { it.pressed })
            }
        }
    }
}

/**
 * The pinned line's turns, for either look: which items there are, whose turn it is, and what a tap on the dots does. Null: there is
 * nothing to show. While the line is on screen, it calls [onRefresh] every second to run lines that ask to run again. The settings
 * are `header.pinned-seconds` ([seconds]) and `header.pinned-dots` ([dotsUpTo]).
 */
@Composable
internal fun rememberPinnedLine(
    nowPlaying: NowPlaying?,
    lines: List<StatusLine>,
    seconds: Int,
    dotsUpTo: Int,
    screenReader: Boolean,
    keepLast: Boolean,
    onRefresh: () -> Unit,
): PinnedLineState? {
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val refresh by rememberUpdatedState(onRefresh)
    if (lines.any { it.refresh != null }) LaunchedEffect(lifecycle) {
        // Run only while home is on screen. A plain delay loop would not stop with the activity.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refresh()
                delay(1.seconds)
            }
        }
    }

    // While home shrinks the line away after its last item went, it keeps showing that item ([keepLast]).
    val now = pinnedItems(nowPlaying, lines)
    val items = if (keepLast) lastShown(now.takeIf { it.isNotEmpty() }).orEmpty() else now
    if (items.isEmpty()) return null
    val keys = items.map { it.key }
    var current by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf(false) }
    val index = PinnedTurns.index(keys, current)

    // Each turn lasts the full time. A text change does not restart the timer, but releasing the finger does.
    LaunchedEffect(keys, seconds, held, screenReader, lifecycle) {
        if (keys.size < 2 || held || screenReader) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(seconds.seconds)
                current = PinnedTurns.next(keys, current ?: keys.first())
            }
        }
    }

    val dots = PinnedTurns.showsDots(items.size, dotsUpTo) || (screenReader && items.size > 1)
    return PinnedLineState(items, index, dots, showNext = { current = PinnedTurns.next(keys, keys[index]) }, hold = { held = it })
}
