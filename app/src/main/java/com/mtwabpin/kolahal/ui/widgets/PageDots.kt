// LAST_UPDATED: [2026-12-20 Sun 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.HomeEntry
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.ui.theme.Term

/** What a mark in the page dots stands for: the log, a widgets page, the Assistant's page or Lab's Apps page. */
internal enum class PageKind { LOG, WIDGETS, ASSISTANT, APPS }

/** One mark in the page dots: a page of [kind], [current] when it is the page shown. */
internal data class PageMark(val kind: PageKind, val current: Boolean)

/**
 * The marks for home's pages in [order], the one at [place] (from 0, the pager's place) current: one per
 * page home shows, in home's order from the start edge, as the pager lays them out. Pure, so it can be unit
 * tested. The Assistant is only ever a [HomeEntry.Assistant] in [order], never there in the Play build.
 */
internal fun pageMarks(order: HomeOrder, place: Int): List<PageMark> = order.entries.mapIndexed { i, entry ->
    PageMark(
        when (entry) {
            HomeEntry.Log -> PageKind.LOG
            HomeEntry.Assistant -> PageKind.ASSISTANT
            HomeEntry.Apps -> PageKind.APPS
            is HomeEntry.Widgets -> PageKind.WIDGETS
        },
        i == place,
    )
}

/**
 * The dots after a widgets page's name: one mark for each of home's pages ([marks], [pageMarks]), in
 * home's order. A widgets page is a dot, the current one a longer dash in the prompt's color; the log and
 * the Assistant are their icons (as in Page order), the current one in the prompt's color. A Row, so in a
 * right-to-left layout the marks run from the right, as the pager's pages do. A screen reader hears
 * "Page 2 of 3".
 *
 * With the pager's [position] (its page plus the offset), the marks follow a swipe: each is as lit as
 * [WidgetsStripLayout.lit] says, a dash as long and in as much of the prompt's color, read while
 * laying out and drawing. Without it, the current mark is lit.
 */
@Composable
internal fun WidgetPageDots(marks: List<PageMark>, modifier: Modifier = Modifier, position: (() -> Float)? = null) {
    val current = marks.indexOfFirst { it.current }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics { contentDescription = "Page ${current + 1} of ${marks.size}" },
    ) {
        marks.forEachIndexed { i, mark ->
            fun lit() = position?.let { WidgetsStripLayout.lit(i, it()) } ?: if (mark.current) 1f else 0f
            when (mark.kind) {
                PageKind.WIDGETS -> Box(
                    Modifier
                        .layout { measurable, _ ->
                            val w = (6.dp + 8.dp * lit()).roundToPx()
                            val h = 6.dp.roundToPx()
                            val placeable = measurable.measure(Constraints.fixed(w, h))
                            layout(w, h) { placeable.place(0, 0) }
                        }
                        .drawBehind {
                            drawRoundRect(lerp(Term.dim, Term.prompt, lit()), cornerRadius = CornerRadius(size.height / 2))
                        }
                )
                // The icon in the dim color, the prompt's over it as far as it is lit.
                PageKind.LOG, PageKind.ASSISTANT, PageKind.APPS -> Box {
                    val icon = painterResource(
                        when (mark.kind) {
                            PageKind.LOG -> R.drawable.ic_stat_terminal
                            PageKind.APPS -> R.drawable.ic_apps
                            else -> R.drawable.ic_forum
                        }
                    )
                    Icon(icon, null, tint = Term.dim, modifier = Modifier.size(12.dp))
                    Icon(icon, null, tint = Term.prompt, modifier = Modifier.size(12.dp).graphicsLayer { alpha = lit() })
                }
            }
        }
    }
}
