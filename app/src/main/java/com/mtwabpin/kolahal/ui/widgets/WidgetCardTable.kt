// LAST_UPDATED: [2026-12-23 Wed 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlin.math.ceil

/** The test tag of a table card's marked row. */
internal const val TABLE_MARK_TAG = "table-mark"

/** A cell's room at each side, in dp. The marked row's fill reaches this far past its words. */
internal const val CELL_SIDE_DP = 7

/** The room at each side of a row's words in a narrow card, in dp ([NarrowTableRows]). */
private const val NARROW_CELL_SIDE_DP = 3

/** The corners of the marked row's fill. */
internal val MARK_CORNER = 13.dp

/** The narrowest a column of words is cut to, in dp, before a column is left out ([cardTableColumns]). */
private const val WORDS_LEAST_DP = 64f

/** The room over and under a row's line, in dp, together: the least, and the most when the rows share a tall card. */
private const val ROW_LEAST_ROOM_DP = 4
private const val ROW_MOST_ROOM_DP = 16

/** The index in [WidgetSpec.Table.rows] of the marked row, or null for none or one the table doesn't have. Pure. */
internal fun markedRow(spec: WidgetSpec.Table): Int? {
    val mark = spec.mark?.takeIf { it >= 1 } ?: return null
    return (if (spec.header) mark else mark - 1).takeIf { it in spec.rows.indices }
}

/** Whether column [c] (from 0) of [spec] lines up at the right, by its letter in `align`. Pure. */
internal fun atRight(spec: WidgetSpec.Table, c: Int): Boolean = spec.align?.getOrNull(c) == 'r'

/**
 * The columns a table card draws in [room], each with its width, all in dp. [natural] is the width of
 * each column's widest cell with its room, [right] says which line up at the right (numbers), and
 * [strong] is the strong column's index, or null. Pure.
 * - All fit: the room left over goes to the columns of words, or to every column where there are none.
 * - Else the columns of words get narrower, to [WORDS_LEAST_DP] at least; numbers are never cut.
 * - Else columns are left out, the last first, but the first and the strong one stay as long as they can.
 */
internal fun cardTableColumns(natural: List<Float>, right: List<Boolean>, strong: Int?, room: Float): List<Pair<Int, Float>> {
    fun least(c: Int) = if (right[c]) natural[c] else minOf(natural[c], WORDS_LEAST_DP)
    val columns = natural.indices.toMutableList()
    while (columns.size > 1 && columns.map(::least).sum() > room) {
        columns.remove(columns.lastOrNull { it != strong && it != 0 } ?: columns.last())
    }
    val spare = room - columns.map { natural[it] }.sum()
    val words = columns.filter { !right[it] }
    val give = words.map { natural[it] - least(it) }.sum()
    return columns.map { c ->
        c to when {
            spare < 0f && give > 0f -> natural[c] + spare * (natural[c] - least(c)) / give
            spare < 0f -> minOf(natural[c], room)
            words.isEmpty() -> natural[c] + spare / columns.size
            right[c] -> natural[c]
            else -> natural[c] + spare / words.size
        }.coerceAtLeast(0f)
    }
}

/**
 * The first of [count] rows drawn where [fit] of them fit: the first one, or as far down as it takes
 * for the marked one ([mark], an index, or null) to be the last in view. Pure.
 */
internal fun cardTableFrom(count: Int, fit: Int, mark: Int?): Int =
    if (mark == null) 0 else (mark - fit + 1).coerceIn(0, (count - fit).coerceAtLeast(0))

/**
 * A table on a widget ([WidgetSpec.Table]): its rows in columns, each cell on one line, as many rows
 * as fit. A plugin's page has [TableBody], which shows them all.
 * - The marked row is filled in the card's color, and is always among the rows drawn ([cardTableFrom]).
 *   The strong column is bold.
 * - A column lines up at the right by its letter in `align`. Columns that don't fit are left out
 *   ([cardTableColumns]); the card's description still says every cell.
 * - The header stays while two rows fit under it. The rows share the height, up to a limit.
 * - A tall card one cell wide ([NarrowCard]) has no room for columns: a row is its name over its value
 *   ([narrowTableCells], [NarrowTableRows]).
 * - A large card has its name line over the table. With no rows it says "Nothing to show".
 */
@Composable
internal fun CardTableBody(spec: WidgetSpec.Table, box: WidgetSizes.Box) {
    Column(Modifier.fillMaxSize()) {
        if (box == WidgetSizes.Box.LARGE) {
            BoxWithConstraints {
                if (NarrowCard.isNarrow(maxWidth, maxHeight) && !LocalOnPage.current) NarrowName(
                    shownBadge(spec, box),
                    cardRoleColor(spec.base),
                    maxWidth.value - 2 * NARROW_CELL_SIDE_DP,
                    maxHeight.value,
                    Modifier.padding(start = NARROW_CELL_SIDE_DP.dp, bottom = 2.dp)
                ) else NameLine(shownBadge(spec, box), cardRoleColor(spec.base), Modifier.padding(start = CELL_SIDE_DP.dp, bottom = 2.dp))
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (tableBody(spec).isEmpty()) QuietLine(WidgetWords.NOTHING, small = box == WidgetSizes.Box.SMALL)
            else BoxWithConstraints(Modifier.fillMaxSize()) {
                if (box == WidgetSizes.Box.LARGE && NarrowCard.isNarrow(maxWidth, maxHeight)) NarrowTableRows(spec, maxHeight)
                else CardTableRows(spec, named = box == WidgetSizes.Box.LARGE)
            }
        }
    }
}

/**
 * The rows of [spec] that fit, under its header ([CardTableBody]). With room to spare they start at the
 * top on a card with its name line over them ([named]), and stand in the middle on one without.
 */
@Composable
private fun CardTableRows(spec: WidgetSpec.Table, named: Boolean) {
    val type = MaterialTheme.typography
    val natural = cardTableWidths(spec)
    val lineDp = linesDp(type.bodyMedium)
    val least = (lineDp + ROW_LEAST_ROOM_DP).dp
    val headHeight = (linesDp(type.labelMedium) + ROW_LEAST_ROOM_DP).dp
    val first = if (spec.header) 1 else 0
    val count = spec.rows.size - first
    val mark = markedRow(spec)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = cardTableColumns(natural, natural.indices.map { atRight(spec, it) }, spec.strong?.let { it - 1 }, maxWidth.value)
        // The header goes before the last two rows do.
        val headed = spec.header && maxHeight >= headHeight + least * 2
        val room = if (headed) maxHeight - headHeight else maxHeight
        val fit = (room / least).toInt().coerceIn(1, count)
        val from = first + cardTableFrom(count, fit, mark?.let { it - first })
        val height = (room / fit).coerceAtMost((lineDp + ROW_MOST_ROOM_DP).dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = if (named) Arrangement.Top else Arrangement.Center) {
            if (headed) CardTableRow(spec, 0, columns, headHeight, marked = false)
            for (r in from until from + fit) CardTableRow(spec, r, columns, height, marked = r == mark)
        }
    }
}

/**
 * What a row of a table has in a tall card one cell wide: the columns on its first line, and the one
 * under them, or null. [right] says which columns line up at the right (numbers), and [strong] is the
 * strong column's index, or null. Pure.
 * - The first line is the first column of words, with the numbers before it: "1 Arsenal".
 * - Under it is the strong column, or else the last one.
 */
internal fun narrowTableCells(right: List<Boolean>, strong: Int?): Pair<List<Int>, Int?> {
    val name = right.indexOfFirst { !it }.coerceAtLeast(0)
    val value = strong?.takeIf { it != name && it in right.indices } ?: right.lastIndex.takeIf { it > name }
    return (0..name).filter { it != value } to value
}

/**
 * The rows of [spec] in a tall card one cell wide, [height] tall ([narrowTableCells]): as many as fit,
 * the marked one among them. There is no header, as nothing is in columns.
 */
@Composable
private fun NarrowTableRows(spec: WidgetSpec.Table, height: Dp) {
    val type = MaterialTheme.typography
    val role = cardRoleColor(spec.base)
    val colors = lookColors(role = role)
    val (names, value) = narrowTableCells(List(tableColumnCount(spec)) { atRight(spec, it) }, spec.strong?.let { it - 1 })
    val nameDp = linesDp(type.bodyMedium)
    val valueDp = if (value != null) linesDp(type.bodyMedium) else 0
    val first = if (spec.header) 1 else 0
    val count = spec.rows.size - first
    val least = nameDp + valueDp + 8
    val fit = (height.value / least).toInt().coerceIn(1, count)
    val mark = markedRow(spec)
    val from = first + cardTableFrom(count, fit, mark?.let { it - first })
    val rowHeight = (height / fit).coerceAtMost((least + ROW_MOST_ROOM_DP).dp)
    Column(Modifier.fillMaxSize()) {
        for (r in from until from + fit) {
            val marked = r == mark
            val cells = spec.rows[r]
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .then(
                        if (!marked) Modifier else Modifier
                            .testTag(TABLE_MARK_TAG)
                            .clip(RoundedCornerShape(MARK_CORNER))
                            .background(role)
                    )
                    .padding(horizontal = NARROW_CELL_SIDE_DP.dp),
                verticalArrangement = Arrangement.Center
            ) {
                val ink = if (marked) colors.onAccent else colors.content
                val style = type.bodyMedium.copy(fontFeatureSettings = "tnum")
                FittedText(
                    tableCellText(names.map { cells.getOrNull(it).orEmpty() }.filter { it.isNotEmpty() }.joinToString(" "), marked),
                    if (marked) style.copy(fontWeight = FontWeight.Bold) else style,
                    style.fontSize,
                    ink,
                    Modifier
                        .fillMaxWidth()
                        .height(nameDp.dp)
                )
                if (value != null) FittedText(
                    tableCellText(cells.getOrNull(value).orEmpty(), marked),
                    if (marked || value + 1 == spec.strong) style.copy(fontWeight = FontWeight.Bold) else style,
                    style.fontSize,
                    if (marked) ink else if (value + 1 == spec.strong) colors.content else colors.muted,
                    Modifier
                        .fillMaxWidth()
                        .height(valueDp.dp)
                )
            }
        }
    }
}

/** Row [r] of [spec] in its [columns], [height] tall ([CardTableRows]). */
@Composable
private fun CardTableRow(spec: WidgetSpec.Table, r: Int, columns: List<Pair<Int, Float>>, height: Dp, marked: Boolean) {
    val role = cardRoleColor(spec.base)
    val colors = lookColors(role = role)
    val type = MaterialTheme.typography
    val header = spec.header && r == 0
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (!marked) Modifier else Modifier
                    .testTag(TABLE_MARK_TAG)
                    .clip(RoundedCornerShape(MARK_CORNER))
                    .background(role)
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for ((c, width) in columns) Text(
            tableCellText(spec.rows[r].getOrNull(c).orEmpty(), marked),
            style = (if (header) type.labelMedium else type.bodyMedium).copy(fontFeatureSettings = "tnum"),
            fontWeight = if (!header && (marked || c + 1 == spec.strong)) FontWeight.Bold else null,
            color = if (header) colors.muted else if (marked) colors.onAccent else colors.content,
            textAlign = if (atRight(spec, c)) TextAlign.End else TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(width.dp)
                .padding(horizontal = CELL_SIDE_DP.dp)
        )
    }
}

/** A cell's text with its styles; in the [marked] row its plain words, as a color of its own may not read on the fill. */
@Composable
internal fun tableCellText(text: String, marked: Boolean): AnnotatedString =
    cardText(text).let { if (marked) AnnotatedString(it.text) else it }

/** The width of each column's widest cell with its room, in dp. All are measured in bold, so a mark that moves changes no width. */
@Composable
private fun cardTableWidths(spec: WidgetSpec.Table): List<Float> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.bodyMedium
    return remember(spec.rows, style, density, measurer, Term.palette, Term.code.fontFamily) {
        val bold = style.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)
        List(tableColumnCount(spec)) { c ->
            val px = spec.rows.maxOf { row ->
                measurer.measure(widgetText(row.getOrNull(c).orEmpty()), bold, maxLines = 1, softWrap = false).size.width
            }
            // A whole dp, and one more: a text laid out in it is never cut.
            with(density) { ceil(px.toDp().value) } + 1f + CELL_SIDE_DP * 2
        }
    }
}
