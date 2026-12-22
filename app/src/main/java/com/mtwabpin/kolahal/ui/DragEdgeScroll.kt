// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive

/**
 * While a row of [list] is held in a drag, the list scrolls when the row is near its top or bottom
 * edge, so the row can go past the rows on screen. Feeds, Arrange the header, Page order
 * and Todo's Reorder use it.
 * - [held] gives the key of the row being dragged, or null: the screen's own state, read each frame.
 * - Within 56 dp of an edge the list moves 6 dp a frame. What it scrolls goes into the row's
 *   [offset] from where the list lays it out, so the row stays under the finger. It stops where the
 *   row's own place would leave the screen: the row has nothing left to pass there.
 * - Every frame it runs [follow], the screen's step that moves the row past the one under it: a move
 *   can wait for the list to lay out the last one. That step calls [keepPlace] before it moves a row.
 */
@Composable
internal fun DragEdgeScroll(list: LazyListState, held: () -> Any?, offset: MutableFloatState, follow: () -> Unit) {
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val step = with(LocalDensity.current) { 6.dp.toPx() }
    val follows by rememberUpdatedState(follow)
    val dragging = held()
    LaunchedEffect(dragging) {
        if (dragging == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val key = held() ?: break
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: continue
            val top = item.offset + offset.floatValue
            val bottom = top + item.size
            val by = when {
                bottom > info.viewportEndOffset - edge -> step
                top < info.viewportStartOffset + edge -> -step
                else -> 0f
            }
            // The row's own place in the list, where it is laid out, stays on screen: past it the list
            // would let the row go, and it would vanish under the finger. A row with nothing left to
            // pass (Todo's Done rows, the pinned ones) then stops the scroll there.
            val stays = if (by > 0f) item.offset - by >= info.viewportStartOffset
            else item.offset + item.size - by <= info.viewportEndOffset
            // A move's [keepPlace] cancels a scroll under way: this frame's step then moves nothing.
            if (by != 0f && stays) offset.floatValue += try {
                list.scrollBy(by)
            } catch (e: CancellationException) {
                if (!isActive) throw e
                0f
            }
            follows()
        }
    }
}

/**
 * Before the row at list index [from] trades places with the one at [to] in a drag: a lazy list keeps
 * its first visible row where it is, by its key, so a move of that row (the held one, or the one it
 * passes, as it does going up while the list scrolls) would carry the whole list along and leave the
 * held row behind the finger. The list is asked to stay at its place instead, for that layout.
 */
internal fun LazyListState.keepPlace(from: Int, to: Int) {
    if (from == firstVisibleItemIndex || to == firstVisibleItemIndex) {
        requestScrollToItem(firstVisibleItemIndex, firstVisibleItemScrollOffset)
    }
}
