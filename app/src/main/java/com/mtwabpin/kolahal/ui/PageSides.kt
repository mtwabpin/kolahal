// LAST_UPDATED: [2026-12-23 Wed 23:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The sides of a page. On a phone held sideways the camera, and the three navigation buttons, are at a
 * side of the window. A Material top bar and the bars at the bottom keep clear of them by themselves; a
 * page's list doesn't: Scaffold hands it the room to leave, and a list that takes only the top and the
 * bottom of it runs under the camera. So a page's list takes its sides from [pageSides], and what isn't a
 * list, from [clearOfSides].
 */

/** The margin at each side of a page's rows. */
internal val PAGE_MARGIN = 16.dp

/** The room at the [start] and the [end] of a page's rows, each with the [margin] every page has. */
internal data class PageSides(val start: Dp, val end: Dp, val margin: Dp = PAGE_MARGIN) {
    /** What each side has beyond the margin: for what is over the list and has a margin of its own. */
    val beyond: PaddingValues get() = PaddingValues(start = start - margin, end = end - margin)

    /** A list's content padding: these sides, [top] and [bottom]. */
    fun padding(top: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues =
        PaddingValues(start = start, end = end, top = top, bottom = bottom)
}

/** The sides of a page's list: [margin], clear of the camera and of navigation buttons at a side. */
@Composable
internal fun pageSides(margin: Dp = PAGE_MARGIN): PageSides {
    val direction = LocalLayoutDirection.current
    val taken = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    return PageSides(
        start = taken.calculateStartPadding(direction) + margin,
        end = taken.calculateEndPadding(direction) + margin,
        margin = margin,
    )
}

/** Keeps what isn't a list clear of the camera and of navigation buttons at a side. */
@Composable
internal fun Modifier.clearOfSides(): Modifier =
    windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))

/**
 * Whether a press at [x] is on the drag handles of a list's rows, which end [reach] from the list's edge on
 * a page with only its margins. The handles are at the rows' end, or at their start ([atStart]).
 */
internal fun AwaitPointerEventScope.onHandle(x: Float, sides: PageSides, reach: Dp, rtl: Boolean, atStart: Boolean = false): Boolean =
    handleAt(
        fromEdge = if (atStart != rtl) x else size.width - x,
        beyond = ((if (atStart) sides.start else sides.end) - sides.margin).toPx(),
        reach = reach.toPx(),
    )

/** The same, in pixels from the edge the handles are at: past what the side has [beyond] its margin, and within [reach] of there. */
internal fun handleAt(fromEdge: Float, beyond: Float, reach: Float): Boolean = fromEdge >= beyond && fromEdge <= beyond + reach
