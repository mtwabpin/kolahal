/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.feeds

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * Lets a list come down at its top, for one hand: a drag down with the list at its first item moves
 * the list down until that item's top is at the middle of the list's area, so the top items are
 * within a thumb's reach. The list stays where it is left.
 * - It is room above the first item, in the list's top padding ([padding]): the upper half is the
 *   page's background, with nothing drawn and nothing to tap. Dragged there, the list scrolls.
 * - As a [NestedScrollConnection] on the list, it takes what the list doesn't use of a drag down at
 *   its top. What is left past the middle goes on to the parent: pull to refresh, in the same drag.
 * - A drag or a fling up takes the room away first, then the list scrolls on through its items.
 * - A fling down stops at the first item, as in any list: only a drag brings the list down.
 *
 * [list] is the list's state, for its height; [top] is the list's own top padding.
 */
internal class ListReach(private val list: LazyListState, private val density: Density, private val top: Dp) :
    NestedScrollConnection {
    /** How far the list is down, in pixels: 0 at rest. */
    private var px by mutableFloatStateOf(0f)

    /** False while the page shows a note and no items: then the list doesn't come down. */
    var enabled = true
        set(value) {
            field = value
            if (!value) px = 0f
        }

    /** Puts the list's first item back at the top. */
    fun reset() {
        px = 0f
    }

    /** As far as the list comes down: its first item's top at the middle of the list's area. */
    private fun farthest(): Float = with(density) { list.layoutInfo.viewportSize.height / 2f - top.toPx() }

    // Up, by a drag or a fling: the room goes before the list scrolls.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f || px == 0f) return Offset.Zero
        val next = reachAfter(px, available.y, farthest())
        val used = next - px
        px = next
        return Offset(0f, used)
    }

    // Down, by a drag, with the list at its top: what the list left. What this leaves goes to pull to refresh.
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || !enabled || source != NestedScrollSource.UserInput) return Offset.Zero
        val next = reachAfter(px, available.y, farthest())
        val used = next - px
        px = next
        return Offset(0f, used)
    }

    /**
     * The list's padding, [top] at its top with the room above its first item added. The room is read
     * as the list is measured, so a drag measures the list again but composes nothing.
     */
    fun padding(start: Dp, end: Dp, bottom: Dp): PaddingValues = object : PaddingValues {
        override fun calculateTopPadding(): Dp = top + with(density) { px.toDp() }

        override fun calculateBottomPadding(): Dp = bottom

        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            if (layoutDirection == LayoutDirection.Ltr) start else end

        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            if (layoutDirection == LayoutDirection.Ltr) end else start
    }
}

/**
 * How far the list is down after a scroll of [dy] pixels (more than 0: down), from [reach], with
 * [max] as far as it comes. Up, the room goes, to none. Down, it grows to [max] and no further; if
 * [max] shrank under it (the window got shorter), it stays as it is rather than jump.
 */
internal fun reachAfter(reach: Float, dy: Float, max: Float): Float =
    if (dy < 0f) maxOf(0f, reach + dy) else maxOf(reach, minOf(max, reach + dy))
