// LAST_UPDATED: [2026-12-24 Thu 16:03]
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlin.math.ceil

/** The test tag of a table's columns, which scroll sideways when they are wider than the card ([TableBody]). */
internal const val PAGE_TABLE_TAG = "page-table"

/** A row's least height, and the header's, in dp. A larger font makes a row taller ([tableRowDp]). */
private const val ROW_DP = 32
private const val HEAD_DP = 28

/** The room a row has over and under its line, in dp, together. */
private const val ROW_ROOM_DP = 8

/** The lines a cell of a cut column takes before it ends in "…"; a header's cell takes one. */
private const val CELL_LINES = 2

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
 * - All fit in [room] with [gap] between two: each is as wide as its widest cell and shares the room
 *   left over by that width ([shareSpare]), so the table is as wide as its card, its columns spread over it.
 * - Else a header wider than its column's cells takes a second line, as narrow as its cells or its
 *   longest word ([headed]), where that is enough for the table to fit, so a date range keeps its line
 *   beside a column of numbers; the room left over is shared the same way.
 * - Else the widest columns are cut to one width, the largest with which the table fits, and their
 *   long cells end in "…": the narrow ones, such as numbers, stay whole.
 * - No column is cut narrower than [least] (one narrower to begin with keeps its width), nor than
 *   its [words], the width of its longest word: a cut cell takes a second line between words, never
 *   in one. A table still too wide then is wider than [room], and scrolls sideways.
 */
internal fun tableColumns(
    natural: List<Int>,
    room: Int,
    gap: Int,
    least: Int,
    words: List<Int> = emptyList(),
    headed: List<Int> = emptyList(),
): List<Int> {
    if (natural.isEmpty()) return emptyList()
    val gaps = gap * (natural.size - 1)
    // Widths that fit, with the room left over shared; null for widths too wide.
    fun filled(widths: List<Int>): List<Int>? {
        val spare = room - gaps - widths.sum()
        return if (spare < 0) null else shareSpare(widths, spare)
    }
    filled(natural)?.let { return it }
    val narrow = natural.mapIndexed { c, w -> minOf(w, headed.getOrElse(c) { w }) }
    filled(narrow)?.let { return it }
    return cutColumns(narrow, room, gaps, least, words)
}

/**
 * [widths] with [spare] shared among them in proportion to each, as a browser lays out a table: a column of long
 * words gets more of it than one of two digits. Whole numbers that add up to all of it. Pure.
 */
internal fun shareSpare(widths: List<Int>, spare: Int): List<Int> {
    val total = widths.sum()
    if (total <= 0) return widths.mapIndexed { i, w -> if (i == 0) w + spare else w }
    var before = 0
    return widths.map { w ->
        // From one running edge to the next, so nothing is lost to rounding.
        val from = (spare.toLong() * before / total).toInt()
        before += w
        w + (spare.toLong() * before / total).toInt() - from
    }
}

/** The widest of [natural] cut to one width so they fit [room] less [gaps] ([tableColumns]). */
private fun cutColumns(natural: List<Int>, room: Int, gaps: Int, least: Int, words: List<Int>): List<Int> {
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
    return natural.mapIndexed { c, w -> minOf(w, maxOf(width, words.getOrElse(c) { 0 })) }
}

/** The style of the cell in row [r], column [c] of [spec]: [head] in the header, else [cell], bold in the marked row and the strong column. Pure. */
private fun tableStyle(spec: WidgetSpec.Table, r: Int, c: Int, head: TextStyle, cell: TextStyle): TextStyle = when {
    spec.header && r == 0 -> head
    r == markedRow(spec) || c + 1 == spec.strong -> cell.copy(fontWeight = FontWeight.Bold)
    else -> cell
}

/** The room at each side of the rows of [spec], in dp: a marked row's fill reaches past its words. None without one. Pure. */
private fun tableSideDp(spec: WidgetSpec.Table): Int = if (markedRow(spec) != null) CELL_SIDE_DP else 0

/**
 * The height of table card [spec] on a plugin's page, [widthDp] wide, in dp: as tall as its rows,
 * with no more room at the foot. Counted at the phone's font size, as [TableBody] places it: the
 * card's room, the name line ([pageNameDp]), the header and the line under it, and each row, two
 * lines tall where a cell of a cut column takes two ([tableColumns], [CELL_LINES]), or the one line
 * that says the table has nothing to show; and the foot line with the plugin's note or footer
 * ([pageFootDp]).
 */
@Composable
internal fun pageTableDp(spec: WidgetSpec.Table, widthDp: Int): Int {
    val type = MaterialTheme.typography
    val name = pageNameDp(spec.base).let { if (it > 0) it + NAME_GAP_DP else 0 }
    val line = linesDp(type.bodyMedium)
    val body = tableBody(spec)
    val lines = tableLines(spec, (widthDp - PAGE_SIDES_DP - 2 * tableSideDp(spec)).dp)
    val rows = if (body.isEmpty()) tableRowDp(line, ROW_DP) else {
        val head = if (spec.header) tableRowDp(lines.first() * linesDp(type.bodySmall), HEAD_DP) + RULE_DP else 0
        head + lines.drop(if (spec.header) 1 else 0).sumOf { tableRowDp(it * line, ROW_DP) }
    }
    return PAGE_EDGES_DP + name + rows + pageFootDp(spec.base) + PAGE_SPARE_DP
}

/**
 * How many lines each row of [spec], its header first, takes in a card whose content is [room] wide:
 * the most its cells take in their columns ([tableColumns]), up to [CELL_LINES]. Measured as
 * [TableColumns] draws them.
 */
@Composable
private fun tableLines(spec: WidgetSpec.Table, room: Dp): List<Int> {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    return remember(spec, room, type, density, fonts, Term.palette, Term.code.fontFamily) {
        val columns = tableColumnCount(spec)
        val cell = type.bodyMedium.copy(fontFeatureSettings = "tnum")
        val head = type.bodySmall.copy(fontFeatureSettings = "tnum")
        val texts = spec.rows.map { row -> List(columns) { c -> widgetText(row.getOrNull(c).orEmpty()) } }
        fun style(r: Int, c: Int) = tableStyle(spec, r, c, head, cell)
        // Each cell is measured once on one line, and once for its longest word: the widths below
        // all come from these.
        val oneLine = texts.mapIndexed { r, row ->
            row.mapIndexed { c, text -> measurer.measure(text, style(r, c), maxLines = 1, softWrap = false).size.width }
        }
        val longestWord = texts.mapIndexed { r, row ->
            row.mapIndexed { c, text -> ceil(MultiParagraphIntrinsics(text, style(r, c), emptyList(), density, fonts).minIntrinsicWidth).toInt() }
        }
        val natural = List(columns) { c -> texts.indices.maxOf { r -> oneLine[r][c] } }
        // The longest word of each column, as a cell's least width without breaking one.
        val words = List(columns) { c -> texts.indices.maxOf { r -> longestWord[r][c] } }
        val headed = if (!spec.header) natural else List(columns) { c ->
            maxOf(longestWord[0][c], (1 until texts.size).maxOfOrNull { r -> oneLine[r][c] } ?: 0)
        }
        val widths = with(density) {
            tableColumns(natural, room.roundToPx(), COLUMN_GAP.roundToPx(), LEAST_COLUMN.roundToPx(), words, headed)
        }
        texts.indices.map { r ->
            (0 until columns).maxOf { c ->
                measurer.measure(texts[r][c], style(r, c), maxLines = CELL_LINES, constraints = Constraints(maxWidth = widths[c])).lineCount
            }
        }
    }
}

/**
 * A table on a plugin's page ([WidgetSpec.Table]): the card's name, then its rows in columns, as
 * the log's table lines them up ([StyledText.table]), in the page's type.
 * - The header is quiet and small, with a line under it. A cell's digits are of one width, so numbers
 *   line up; a column whose letter in `align` is `r` lines up at the right.
 * - The marked row is filled in the card's color, and the strong column is bold, as on a widget ([CardTableBody]).
 * - A header wider than its column's cells, and then a long cell, take a second line before the
 *   table grows wider than the card, and a cell then ends in "…" ([tableColumns]). A table still too
 *   wide scrolls sideways inside the card, and its edge fades while there is more to see.
 * - A screen reader hears the card's description, which says each row with its columns' names
 *   ([WidgetWords.description]); the cells themselves are no items.
 * - No rows: "Nothing to show".
 * The card is as tall as all of it ([pageTableDp]): nothing is cut at the foot.
 */
@Composable
internal fun TableBody(spec: WidgetSpec.Table) {
    Column(Modifier.fillMaxSize()) {
        if (LocalUntitled.current != null || spec.base.badge != null) {
            NameLine(spec.base.badge, roleColor(spec.base), Modifier.padding(start = tableSideDp(spec).dp, bottom = NAME_GAP_DP.dp))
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
    val role = cardRoleColor(spec.base)
    val colors = lookColors(role = role)
    val mark = markedRow(spec)
    val rule = MaterialTheme.colorScheme.outlineVariant
    // Digits of one width, so a column of numbers lines up.
    val cellStyle = remember(type) { type.bodyMedium.copy(fontFeatureSettings = "tnum") }
    val headStyle = remember(type) { type.bodySmall.copy(fontFeatureSettings = "tnum") }
    val density = LocalDensity.current
    val rowPx = with(density) { tableRowDp(linesDp(type.bodyMedium), ROW_DP).dp.roundToPx() }
    val headPx = with(density) { tableRowDp(linesDp(type.bodySmall), HEAD_DP).dp.roundToPx() }
    // The header's height as laid out, taller where a header takes two lines: the line under it is drawn there.
    val headShown = remember { mutableIntStateOf(0) }
    // The marked row's top and height as laid out: its fill is drawn there.
    val markTop = remember { mutableIntStateOf(0) }
    val markShown = remember { mutableIntStateOf(0) }
    val sidePx = with(density) { tableSideDp(spec).dp.roundToPx() }
    val rulePx = with(density) { RULE_DP.dp.roundToPx() }
    val roomPx = with(density) { ROW_ROOM_DP.dp.roundToPx() }
    // Another page's table starts at its first column; a run that changes this one leaves it where it is.
    val scroll = key(LocalPageKey.current) { rememberScrollState() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = constraints.maxWidth - 2 * sidePx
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
                                tableCellText(row.getOrNull(c).orEmpty(), marked = r == mark),
                                style = tableStyle(spec, r, c, headStyle, cellStyle),
                                color = if (header) colors.muted else if (r == mark) colors.onAccent else Color.Unspecified,
                                textAlign = if (atRight(spec, c)) TextAlign.End else TextAlign.Start,
                                // A cut column's long cell, or a header wider than its column, takes a second line before
                                // it ends in "…" ([pageTableDp]).
                                maxLines = CELL_LINES,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                modifier = Modifier
                    // The card's description says the table, row by row: the cells are no items of their own.
                    .clearAndSetSemantics {}
                    .drawBehind {
                        if (mark != null) drawRoundRect(
                            role,
                            Offset(0f, markTop.intValue.toFloat()),
                            Size(size.width, markShown.intValue.toFloat()),
                            CornerRadius(MARK_CORNER.toPx()),
                        )
                        if (spec.header) drawLine(
                            rule,
                            Offset(0f, headShown.intValue + rulePx / 2f),
                            Offset(size.width, headShown.intValue + rulePx / 2f),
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
                // And never narrower than its longest word, so a cut cell wraps between words.
                val words = List(columns) { c ->
                    (0 until count).maxOf { r -> measurables[r * columns + c].minIntrinsicWidth(Constraints.Infinity) }
                }
                // A column as wide as its cells under a header on two lines, the header no narrower than its longest word.
                val headed = if (!spec.header) natural else List(columns) { c ->
                    maxOf(
                        measurables[c].minIntrinsicWidth(Constraints.Infinity),
                        (1 until count).maxOfOrNull { r -> measurables[r * columns + c].maxIntrinsicWidth(Constraints.Infinity) } ?: 0,
                    )
                }
                val widths = tableColumns(natural, room, gap, LEAST_COLUMN.roundToPx(), words, headed)
                val cells = measurables.mapIndexed { i, m ->
                    val w = widths[i % columns]
                    m.measure(Constraints(minWidth = w, maxWidth = w))
                }
                // A row is as tall as its tallest cell needs: a cell on two lines makes it taller.
                val heights = List(count) { r ->
                    val least = if (spec.header && r == 0) headPx else rowPx
                    maxOf(least, (0 until columns).maxOf { c -> cells[r * columns + c].height } + roomPx)
                }
                headShown.intValue = heights.firstOrNull() ?: 0
                val ruled = if (spec.header) rulePx else 0
                if (mark != null) {
                    markTop.intValue = heights.take(mark).sum() + ruled
                    markShown.intValue = heights[mark]
                }
                layout(widths.sum() + gap * (columns - 1) + 2 * sidePx, heights.sum() + ruled) {
                    var y = 0
                    for (r in 0 until count) {
                        var x = sidePx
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
