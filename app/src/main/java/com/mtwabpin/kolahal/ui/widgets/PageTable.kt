// LAST_UPDATED: [2026-12-12 Sat 01:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetSpec

/** The test tag of a table's columns, which scroll sideways when they are wider than the card ([TableBody]). */
internal const val PAGE_TABLE_TAG = "page-table"

/** A row's least height, and the header's, in dp. A larger font makes a row taller ([tableRowDp]). */
private const val ROW_DP = 32
private const val HEAD_DP = 28

/** The room a row has over and under its line, in dp, together. */
private const val ROW_ROOM_DP = 8

/** The line under the header, in dp. */
private const val RULE_DP = 1

/** The room between the name line and the table, in dp. */
private const val NAME_GAP_DP = 4

/** The room between two columns. */
private val COLUMN_GAP = 12.dp

/** The narrowest a column is cut to, about five letters, before the table scrolls sideways in its card ([tableColumns]). */
private val LEAST_COLUMN = 56.dp

/** The fading edge of a table that scrolls sideways, as the log's table has it. */
private val FADE = 28.dp

/**
 * A large card's room over and under its content (CardLayout), and a few dp to spare for lines that
 * round up to whole pixels, in dp ([pageTableDp]).
 */
private const val CARD_ROOM_DP = 28
private const val SPARE_DP = 4

/** How many columns [spec] has: as many as its longest row, as `fmt.table` counts them ([StyledText.table]). */
internal fun tableColumnCount(spec: WidgetSpec.Table): Int =
    spec.rows.maxOfOrNull { it.size }?.coerceIn(1, StyledText.TABLE_COLUMNS) ?: 0

/** The rows of [spec] under its header: the ones it draws, and says, as the table's content. */
internal fun tableBody(spec: WidgetSpec.Table): List<List<String>> =
    if (spec.header) spec.rows.drop(1) else spec.rows

/**
 * The rows of [spec] as the log's table has them ([StyledText.table]): the header first, every row
 * with a cell for each column, each cell with its side. So a table on a page and the same rows
 * in the log are one table.
 */
internal fun tableRows(spec: WidgetSpec.Table): List<StyledText.Row> =
    StyledText.lines(StyledText.table(spec.rows, spec.header, spec.align.orEmpty())).mapNotNull { it.row }

/** A row's height in dp: its line of [lineDp] with room over and under it, and at least [least]. Pure. */
internal fun tableRowDp(lineDp: Int, least: Int): Int = maxOf(least, lineDp + ROW_ROOM_DP)

/**
 * The widths of a table's columns, in px, from [natural], the width of each column's widest cell.
 * Pure, for [TableBody].
 * - All fit in [room] with [gap] between two: each is as wide as its widest cell, and the first takes
 *   the room left over, so the table is as wide as its card and the last column ends at its edge.
 * - Else the widest columns are cut to one width, the largest with which the table fits, and their
 *   long cells end in "…": the narrow ones, such as numbers, stay whole.
 * - No column is cut narrower than [least] (one narrower to begin with keeps its width). A table
 *   still too wide then is wider than [room], and scrolls sideways.
 */
internal fun tableColumns(natural: List<Int>, room: Int, gap: Int, least: Int): List<Int> {
    if (natural.isEmpty()) return emptyList()
    val gaps = gap * (natural.size - 1)
    val total = natural.sum() + gaps
    if (total <= room) return natural.mapIndexed { i, w -> if (i == 0) w + room - total else w }
    // From the narrowest up: a column narrower than its share of the room left keeps its width, and
    // the first that isn't sets the width of it and of every wider one.
    var left = room - gaps
    var cut = 0
    for ((i, w) in natural.sorted().withIndex()) {
        val share = left / (natural.size - i)
        if (w > share) {
            cut = share
            break
        }
        left -= w
    }
    val width = maxOf(cut, least)
    return natural.map { minOf(it, width) }
}

/**
 * The height of table card [spec] on a plugin's page, in dp: as tall as its rows, with no more room
 * at the foot. Counted at the phone's font size, as [TableBody] places it: the card's room, the
 * name line when the card is [named], the header and the line under it, and each row; or the one
 * line that says the table has nothing to show.
 */
@Composable
internal fun pageTableDp(spec: WidgetSpec.Table, named: Boolean): Int {
    val type = MaterialTheme.typography
    val name = if (named) linesDp(type.labelMedium) + NAME_GAP_DP else 0
    val row = tableRowDp(linesDp(type.bodyMedium), ROW_DP)
    val body = tableBody(spec).size
    val rows = if (body == 0) row else {
        val head = if (spec.header) tableRowDp(linesDp(type.bodySmall), HEAD_DP) + RULE_DP else 0
        head + body * row
    }
    return CARD_ROOM_DP + name + rows + SPARE_DP
}

/**
 * A table on a plugin's page ([WidgetSpec.Table]): the card's name, then its rows in columns, as
 * the log's table lines them up ([StyledText.table]), in the page's type.
 * - The header is quiet and small, with a line under it. Every cell is one line, its digits of one
 *   width, so numbers line up; a column whose letter in `align` is `r` lines up at the right.
 * - A long cell is cut with "…" before the table grows wider than the card ([tableColumns]). A table
 *   still too wide scrolls sideways inside the card, and its edge fades while there is more to see.
 * - A screen reader hears the card's description, which says each row with its columns' names
 *   ([WidgetWords.description]); the cells themselves are no items.
 * - No rows: "Nothing to show".
 * The card is as tall as all of it ([pageTableDp]): nothing is cut at the foot.
 */
@Composable
internal fun TableBody(spec: WidgetSpec.Table) {
    Column(Modifier.fillMaxSize()) {
        if (LocalUntitled.current != null) {
            NameLine(spec.base.badge, roleColor(spec.base), Modifier.padding(bottom = NAME_GAP_DP.dp))
        }
        if (tableBody(spec).isEmpty()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { QuietLine(WidgetWords.NOTHING) }
        } else {
            TableColumns(spec)
        }
    }
}

/** The rows of [spec] in their columns ([TableBody]). */
@Composable
private fun TableColumns(spec: WidgetSpec.Table) {
    val type = MaterialTheme.typography
    val columns = tableColumnCount(spec)
    val muted = lookColors().muted
    val rule = MaterialTheme.colorScheme.outlineVariant
    // Digits of one width, so a column of numbers lines up.
    val cellStyle = remember(type) { type.bodyMedium.copy(fontFeatureSettings = "tnum") }
    val headStyle = remember(type) { type.bodySmall.copy(fontFeatureSettings = "tnum") }
    val density = LocalDensity.current
    val rowPx = with(density) { tableRowDp(linesDp(type.bodyMedium), ROW_DP).dp.roundToPx() }
    val headPx = with(density) { tableRowDp(linesDp(type.bodySmall), HEAD_DP).dp.roundToPx() }
    val rulePx = with(density) { RULE_DP.dp.roundToPx() }
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        Box(
            Modifier
                .testTag(PAGE_TABLE_TAG)
                .fadingEdge(scroll)
                .horizontalScroll(scroll)
        ) {
            Layout(
                content = {
                    spec.rows.forEachIndexed { r, row ->
                        val header = spec.header && r == 0
                        for (c in 0 until columns) {
                            Text(
                                cardText(row.getOrNull(c).orEmpty()),
                                style = if (header) headStyle else cellStyle,
                                color = if (header) muted else Color.Unspecified,
                                textAlign = if (spec.align?.getOrNull(c) == 'r') TextAlign.End else TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                modifier = Modifier
                    // The card's description says the table, row by row: the cells are no items of their own.
                    .clearAndSetSemantics {}
                    .drawBehind {
                        if (spec.header) drawLine(
                            rule,
                            Offset(0f, headPx + rulePx / 2f),
                            Offset(size.width, headPx + rulePx / 2f),
                            rulePx.toFloat(),
                        )
                    },
            ) { measurables, _ ->
                val count = spec.rows.size
                val gap = COLUMN_GAP.roundToPx()
                // Each column as wide as its widest cell, then cut to fit the card where it is too wide.
                val natural = List(columns) { c ->
                    (0 until count).maxOf { r -> measurables[r * columns + c].maxIntrinsicWidth(Constraints.Infinity) }
                }
                val widths = tableColumns(natural, room, gap, LEAST_COLUMN.roundToPx())
                val cells = measurables.mapIndexed { i, m ->
                    val w = widths[i % columns]
                    m.measure(Constraints(minWidth = w, maxWidth = w))
                }
                val heights = List(count) { r -> if (spec.header && r == 0) headPx else rowPx }
                val ruled = if (spec.header) rulePx else 0
                layout(widths.sum() + gap * (columns - 1), heights.sum() + ruled) {
                    var y = 0
                    for (r in 0 until count) {
                        var x = 0
                        for (c in 0 until columns) {
                            val cell = cells[r * columns + c]
                            // Centered in its row: a symbol from a fallback font can be taller.
                            cell.placeRelative(x, y + (heights[r] - cell.height) / 2)
                            x += widths[c] + gap
                        }
                        y += heights[r]
                        if (spec.header && r == 0) y += ruled
                    }
                }
            }
        }
    }
}

/**
 * The end of a table that scrolls sideways fades while there is more to see, as the log's table
 * does: a mask over it, so it works on any card. The mask needs its own layer, and only a table
 * that scrolls has a fade. In a right-to-left language the table ends at the left.
 */
private fun Modifier.fadingEdge(scroll: ScrollState): Modifier = this
    .graphicsLayer {
        compositingStrategy = if (scroll.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        if (scroll.value < scroll.maxValue) {
            val w = FADE.toPx()
            val rtl = layoutDirection == LayoutDirection.Rtl
            val from = if (rtl) w else size.width - w
            val to = if (rtl) 0f else size.width
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = from, endX = to),
                topLeft = Offset(if (rtl) 0f else size.width - w, 0f),
                size = Size(w, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }
