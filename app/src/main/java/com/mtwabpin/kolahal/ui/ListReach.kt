// LAST_UPDATED: [2026-12-05 Sat 03:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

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
import androidx.compose.ui.unit.dp

/**
 * Lets a list come down at its top, for one hand: a drag down with the list at its first item moves
 * the list down until that item's top is at the middle of the list's area, so the top items are
 * within a thumb's reach. The list stays where it is left. The Feeds page and Settings use it.
 * - It is room above the first item, in the list's top padding ([padding]): the upper half is the
 *   page's background, with nothing drawn and nothing to tap. Dragged there, the list scrolls.
 * - As a [NestedScrollConnection] around the list, it takes what the list and the connections under
 *   it leave of a drag down. What it leaves past the middle goes on to the connections above it: on
 *   Feeds, pull to refresh, in the same drag.
 * - A drag or a fling up takes the room away first, then the list scrolls on through its items.
 * - A fling down stops at the first item, as in any list: only a drag brings the list down.
 * - When the list's area gets shorter, the list comes up with it to the new middle ([fit], from the
 *   list's `onSizeChanged`), so its first item never ends up below the area.
 *
 * [list] is the list's state, for its height; [top] is the room above the first item at rest, inside
 * the list's area.
 */
internal class ListReach(private val list: LazyListState, private val density: Density, private val top: Dp) :
    NestedScrollConnection {
    /** How far the list is down, in pixels: 0 at rest. */
    private var px by mutableFloatStateOf(0f)

    /** False while the page shows a note and no items, or a search: then the list doesn't come down. */
    var enabled = true
        set(value) {
            field = value
            if (!value) px = 0f
        }

    /** Puts the list's first item back at the top. */
    fun reset() {
        px = 0f
    }

    /**
     * Keeps the list within its area once its height changes (the window turned to landscape, split
     * screen): a list brought down farther than the middle of its new area comes up to that middle,
     * so its first item stays on the screen. Called each time the list is measured at a new size.
     */
    fun fit() {
        px = reachFitted(px, farthest())
    }

    /**
     * As far as the list comes down: its first item's top at the middle of the list's area. The area
     * starts under what covers the list's top (a top bar: the `frame` of [padding]), which the list's
     * top padding holds with [top] and the room.
     */
    private fun farthest(): Float = with(density) {
        val info = list.layoutInfo
        val frame = (info.beforeContentPadding - top.toPx() - px).coerceAtLeast(0f)
        (info.viewportSize.height - frame) / 2f - top.toPx()
    }

    // Up, by a drag or a fling: the room goes before the list scrolls.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f || px == 0f) return Offset.Zero
        val next = reachAfter(px, available.y, farthest())
        val used = next - px
        px = next
        return Offset(0f, used)
    }

    // Down, by a drag, with the list at its top: what the list and the connections under this one left.
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || !enabled || source != NestedScrollSource.UserInput) return Offset.Zero
        val next = reachAfter(px, available.y, farthest())
        val used = next - px
        px = next
        return Offset(0f, used)
    }

    /**
     * The list's padding: [frame] (what covers the list's top, as a top bar) and [top] at its top, with
     * the room above its first item added. The room is read as the list is measured, so a drag
     * measures the list again but composes nothing.
     */
    fun padding(start: Dp, end: Dp, bottom: Dp, frame: Dp = 0.dp): PaddingValues = object : PaddingValues {
        override fun calculateTopPadding(): Dp = frame + top + with(density) { px.toDp() }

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
 * [max] is under it, a drag down leaves it as it is rather than jump ([reachFitted] brings it to
 * [max] when the list's height changes).
 */
internal fun reachAfter(reach: Float, dy: Float, max: Float): Float =
    if (dy < 0f) maxOf(0f, reach + dy) else maxOf(reach, minOf(max, reach + dy))

/**
 * How far the list is down once its height changed, from [reach], with [max] as far as it now
 * comes: no farther than [max], and not up at all when it is within it. A list not measured yet
 * (a [max] under 0) comes up to the top.
 */
internal fun reachFitted(reach: Float, max: Float): Float = minOf(reach, maxOf(0f, max))
