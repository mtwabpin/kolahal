// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.home.TAG_CHIP
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlin.math.ceil

// ---- a list in a tall card --------------------------------------------------------------------

/** How a tall list is laid out ([listForm]). */
internal enum class ListForm {
    /** Two cells wide and taller than that: rows as in a 2x2 card, with longer titles and their details. */
    TALL,

    /** One cell wide ([NarrowCard]): a row's words under each other, each as wide as the card. */
    NARROW,
}

/** A body this many times as tall as it is wide is tall. A 2x2 card's is up to 1.3 times. */
private const val TALL_RATIO = 1.5f

/**
 * The form of a large list whose body is [width] by [height], or null for the usual layout. A list
 * on a plugin's [page] has the usual one: its card grows with its rows. Pure.
 */
internal fun listForm(width: Dp, height: Dp, page: Boolean): ListForm? = when {
    page -> null
    NarrowCard.isNarrow(width, height) -> ListForm.NARROW
    width.value < WIDE_LIST_DP && height >= width * TALL_RATIO -> ListForm.TALL
    else -> null
}

/** What a row has before its title in the usual layout, in dp, and the room between a title and its end text. */
private const val ROW_MARK_DP = 28
private const val ROW_END_GAP_DP = 8

/** The room "+3 more" has at the end of a list's name line, in dp. */
private const val NAME_MORE_DP = 52

/**
 * The form of a large list of [items] on the widgets page ([listForm]). In a narrow card whose rows each fit on a line of
 * their own with nothing cut, such as "Sat" and "22–31°" in a card a little over one cell wide, the usual layout stays
 * (null): with the words under each other fewer rows would show. [style] is the titles', [first] the first one's where it
 * is larger, [endStyle] the end texts', and [name] what the name line says in [nameStyle].
 */
@Composable
internal fun rowsForm(
    items: List<WidgetSpec.Row>,
    width: Dp,
    height: Dp,
    style: TextStyle,
    endStyle: TextStyle,
    name: String?,
    nameStyle: TextStyle,
    first: TextStyle = style,
): ListForm? {
    val form = listForm(width, height, LocalOnPage.current)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val doneMark = LocalDoneMark.current
    val fits = remember(items, width, form, style, endStyle, name, nameStyle, first, doneMark, measurer, density) {
        fun wide(text: String, s: TextStyle): Float =
            with(density) { measurer.measure(widgetText(text, tags = true), s, softWrap = false, maxLines = 1).size.width.toDp().value }
        form == ListForm.NARROW && items.all { it.detail == null } && (name == null || wide(name, nameStyle) + NAME_MORE_DP <= width.value) &&
                items.withIndex().all { (i, row) ->
                    val marked = row.icon != null || row.hasPicture || row.color != null || row.done != null || checked(row, doneMark)
                    val end = row.trailing?.let { wide(it, endStyle) + ROW_END_GAP_DP } ?: 0f
                    (if (marked) ROW_MARK_DP else 0) + wide(row.title, if (i == 0) first else style) + end <= width.value
                }
    }
    return if (fits) null else form
}

/**
 * The rows a tall list draws ([tallRows]): the [heights] of those that fit, in dp, the [lines] a
 * title takes at most, and whether the rows have their [details]. [moreLine] says that rows are left
 * out and "+3 more" has room under them. [marks] is where a narrow list has its marks, and [titles] the
 * style of each row's title, in which no word is broken ([fitWords]).
 */
@Immutable
internal data class TallRows(
    val lines: Int,
    val details: Boolean,
    val heights: List<Float>,
    val moreLine: Boolean,
    val marks: NarrowMarks = NarrowMarks.END,
    val titles: List<TextStyle> = emptyList(),
) {
    val shown: Int get() = heights.size
}

/** Where a narrow list's rows have their marks, the same in every row ([narrowMarks]). */
internal enum class NarrowMarks {
    /** Before the title, on its line. */
    TITLE,

    /** Under the words, before the end text. */
    END,

    /** Under the words, on a line of its own, with the end text under it. */
    ALONE,

    /** Nowhere: every row has the same icon, which says nothing. */
    HIDDEN,
}

/**
 * Where the rows of a narrow list, [widthDp] wide, have their marks. [marks] are their widths (0 for a row
 * without one, [narrowMarkDp]) and [ends] those of the end texts, in dp. Pure.
 * - Before the titles, where every title fits on its line beside its mark ([titlesFit]).
 * - Else before the end texts, where all fit there.
 * - Else on a line of their own, or left out where the rows have the [same] icon.
 */
internal fun narrowMarks(marks: List<Float>, ends: List<Float>, titlesFit: Boolean, same: Boolean, widthDp: Float): NarrowMarks {
    val marked = marks.indices.filter { marks[it] > 0f }
    return when {
        marked.isEmpty() -> NarrowMarks.END
        titlesFit -> NarrowMarks.TITLE
        same && marked.any { ends[it] == 0f || narrowStacks(marks[it], ends[it], widthDp) } -> NarrowMarks.HIDDEN
        marked.any { narrowStacks(marks[it], ends[it], widthDp) } -> NarrowMarks.ALONE
        else -> NarrowMarks.END
    }
}

/** The ways to draw a tall list's rows, the best first: a title's lines at most, and whether with details ([tallRows]). */
private val NARROW_WAYS = listOf(4 to true, 3 to true, 2 to true, 4 to false, 3 to false, 2 to false)
private val TALL_WAYS = listOf(3 to true, 2 to true, 1 to true, 3 to false, 2 to false, 1 to false)
private val ONE_LINE_WAYS = listOf(1 to true, 1 to false)

/**
 * Which of [count] rows a tall list draws in [roomDp], and how. Pure.
 * - The first of [ways] with which every row fits. So the details show when all rows fit with them,
 *   and long titles take the room that is left.
 * - Where the rows don't fit in any way, titles have [cutLines] at most and as many rows show as fit,
 *   [atLeast] or more. [moreDp] is kept for "+3 more" under them (0 where it is elsewhere). Their
 *   details show only where they cost no row.
 * - The rows share the room that is left, up to [growDp] each (0: they keep their height).
 * [heights] measures the rows for a way: as many of the first ones as could fit. [gapDp] is between two rows.
 */
internal fun tallRows(
    count: Int,
    roomDp: Float,
    moreDp: Float,
    gapDp: Float,
    growDp: Float,
    ways: List<Pair<Int, Boolean>>,
    cutLines: Int,
    atLeast: Int = 1,
    heights: (lines: Int, details: Boolean) -> List<Float>
): TallRows {
    fun used(rows: List<Float>) = rows.sum() + gapDp * (rows.size - 1).coerceAtLeast(0)
    fun fit(rows: List<Float>, room: Float): Int = (rows.size downTo 1).firstOrNull { used(rows.take(it)) <= room } ?: 0
    fun grown(rows: List<Float>, room: Float): List<Float> {
        if (rows.isEmpty()) return rows
        val share = ((room - used(rows)) / rows.size).coerceAtLeast(0f)
        return rows.map { minOf(it + share, maxOf(it, growDp)) }
    }
    for ((lines, details) in ways) {
        val rows = heights(lines, details)
        if (rows.size == count && fit(rows, roomDp) == count) return TallRows(lines, details, grown(rows, roomDp), moreLine = false)
    }
    val plain = heights(cutLines, false)
    val detailed = heights(cutLines, true)
    val fits = fit(plain, roomDp - moreDp)
    val details = fits > 0 && detailed != plain && fit(detailed, roomDp - moreDp) == fits
    val shown = (if (details) detailed else plain).take(maxOf(fits, atLeast))
    val more = moreDp > 0f && used(shown) + moreDp <= roomDp
    return TallRows(cutLines, details, grown(shown, if (more) roomDp - moreDp else roomDp), more)
}

/** The room over and under the words of a row whose words take more than one line, in dp, together. */
private const val TALL_PAD_DP = 8
private const val NARROW_PAD_DP = 12

/** The lines of a row's detail in a tall list, at most. */
private const val DETAIL_LINES = 2

/** The room between a narrow row's lines, and between its mark and its end text, in dp. */
private const val LINE_GAP_DP = 2
private const val MARK_GAP_DP = 6

/** The room between a mark and the title beside it, in dp ([NarrowMarks.TITLE]). */
private const val TITLE_GAP_DP = 4

/** The smallest a narrow row's end text gets, and its title beside a mark, in sp. */
private const val END_LEAST_SP = 11f
private const val TITLE_LEAST_SP = 12f

/** What a narrow row's mark takes, in dp: a picture, and the room an icon has. */
private const val NARROW_PICTURE_DP = 24

/** A narrow row's range bar with the room over it, in dp. */
private const val NARROW_BAR_DP = 16

/** The lines of a row's detail at most: one beside a range's bar, whose rows line up. */
internal fun detailLines(rows: List<WidgetSpec.Row>): Int = if (rows.any { it.range != null }) 1 else DETAIL_LINES

/**
 * What a narrow row has before its end text, in dp, with the room between ([NarrowMark]): its
 * checkbox, then its picture, its icon or its color's dot. A todo has nothing there: a narrow Todos
 * card draws no dots ([NarrowWords]). Pure.
 */
internal fun narrowMarkDp(row: WidgetSpec.Row, mark: DoneMark): Float {
    val box = if (checked(row, mark)) 18f else 0f
    val other = when {
        row.hasPicture || row.icon != null -> NARROW_PICTURE_DP.toFloat()
        row.color != null && row.done == null -> DoneDots.DOT_DP
        else -> 0f
    }
    return box + other + if (box > 0f && other > 0f) MARK_GAP_DP else 0
}

/** Whether a narrow row's end text, [endDp] wide, goes under its mark of [markDp]: the two don't fit beside each other in [widthDp]. Pure. */
internal fun narrowStacks(markDp: Float, endDp: Float, widthDp: Float): Boolean =
    markDp > 0f && endDp > 0f && markDp + MARK_GAP_DP + endDp > widthDp

/**
 * The rows of a list in a [form] of its own, as [tallRows] picks them, measured at the phone's font size.
 * - [widths] is the room of each row's words, in dp: with its end text in a tall list, where the two
 *   share a line, and the row's whole width in a narrow one.
 * - [style] is the titles' and [endStyle] the end texts'. [first] is the first row's, where it is larger.
 * - A row is [leastDp] tall at least.
 * - Without [detailsFit] the details don't show: they would cost a range its bar.
 */
@Composable
internal fun rememberTallRows(
    items: List<WidgetSpec.Row>,
    form: ListForm,
    widths: List<Float>,
    roomDp: Float,
    moreDp: Float,
    leastDp: Int,
    growDp: Float,
    style: TextStyle,
    endStyle: TextStyle,
    gapDp: Float = 0f,
    atLeast: Int = 1,
    first: TextStyle? = null,
    detailsFit: Boolean = true,
): TallRows {
    val narrow = form == ListForm.NARROW
    val detailStyle = MaterialTheme.typography.bodySmall.let { if (narrow) it.copy(hyphens = Hyphens.Auto) else it }
    val iconDp = iconWidth(items, MaterialTheme.typography.titleMedium).value
    val endDp = linesDp(endStyle)
    val doneMark = LocalDoneMark.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(
        items, form, widths, roomDp, moreDp, leastDp, growDp, style, endStyle, gapDp, atLeast, first, detailsFit,
        detailStyle, iconDp, endDp, doneMark, measurer, density
    ) {
        fun dpOf(px: Int): Float = with(density) { px.toDp().value }
        fun wide(text: String, s: TextStyle): Float =
            ceil(dpOf(measurer.measure(widgetText(text, tags = true), s, softWrap = false, maxLines = 1).size.width))

        fun high(text: String, s: TextStyle, widthDp: Float, lines: Int): Float {
            val px = with(density) { widthDp.dp.toPx() }.toInt().coerceAtLeast(0)
            val laid = measurer.measure(widgetText(text, tags = true), s, maxLines = lines, constraints = Constraints(maxWidth = px))
            return ceil(dpOf(laid.size.height))
        }

        val ranged = items.any { it.range != null }
        // No more rows than could fit are measured.
        val some = items.take((roomDp / leastDp).toInt().coerceAtLeast(0) + 1)
        // A narrow row's end text gets smaller before it is cut ([NarrowEnd]), but one with chips.
        val endLeast = if (narrow) endStyle.sized(minOf(END_LEAST_SP, endStyle.fontSize.value)) else endStyle
        val ends = some.map { row ->
            row.trailing?.let {
                val chips = widgetText(it, tags = true).let { t -> t.getStringAnnotations(TAG_CHIP, 0, t.length).isNotEmpty() }
                wide(it, if (chips) endStyle else endLeast)
            } ?: 0f
        }

        fun base(i: Int) = if (i == 0 && first != null) first else style
        fun baseAt(i: Int, sp: Float) = base(i).let { if (it.fontSize.value > sp) it.sized(sp) else it }
        val markDps = some.map { if (narrow) narrowMarkDp(it, doneMark) else 0f }
        // What a mark beside the title takes, with the room after it: an icon is as wide as it is.
        fun besideDp(i: Int): Float =
            markDps[i] + TITLE_GAP_DP + if (some[i].icon != null && !some[i].hasPicture) iconDp - NARROW_PICTURE_DP else 0f

        // The largest size at which every title fits beside its mark, or null.
        val besideSp = if (markDps.none { it > 0f }) null else generateSequence(style.fontSize.value) { it - 1f }
            .takeWhile { it >= TITLE_LEAST_SP }
            .firstOrNull { sp -> some.indices.all { markDps[it] == 0f || besideDp(it) + wide(some[it].title, baseAt(it, sp)) <= widths[it] } }
        val same = items.size > 1 && items.all {
            it.icon != null && !it.hasPicture && !checked(it, doneMark) && it.icon == items[0].icon && it.color == items[0].color
        }
        val marks = if (narrow) narrowMarks(markDps, ends, besideSp != null, same, widths.firstOrNull() ?: 0f) else NarrowMarks.END

        // The room of a tall row's title: its end text with the 8 dp before it is as wide as it is where it fits ([trailingShare]).
        fun titleDp(i: Int): Float {
            val end = if (ends[i] > 0f) ends[i] + 8f else 0f
            return widths[i] - if (end <= widths[i]) end else widths[i] - minOf(wide(some[i].title, base(i)), widths[i] / 2f)
        }

        val titles = some.mapIndexed { i, row ->
            when {
                ranged && !narrow -> base(i)
                marks == NarrowMarks.TITLE && besideSp != null && markDps[i] > 0f -> baseAt(i, besideSp)
                else -> fitWords(row.title, base(i), if (narrow) widths[i] else titleDp(i), measurer, density)
            }
        }

        fun narrowDp(i: Int, row: WidgetSpec.Row, lines: Int, details: Boolean): Float {
            val width = widths[i]
            val beside = marks == NarrowMarks.TITLE && markDps[i] > 0f
            val mark = if (beside || marks == NarrowMarks.HIDDEN) 0f else markDps[i]
            var dp = if (beside) maxOf(NARROW_PICTURE_DP.toFloat(), high(row.title, titles[i], width, 1))
            else high(row.title, titles[i], width, lines)
            if (details && row.detail != null) dp += LINE_GAP_DP + high(row.detail, detailStyle, width, DETAIL_LINES)
            if (row.range != null) dp += NARROW_BAR_DP
            val markHigh = if (mark == 0f) 0 else NARROW_PICTURE_DP
            val end = if (row.trailing != null) endDp else 0
            if (marks == NarrowMarks.ALONE && mark > 0f && end > 0) dp += 2 * LINE_GAP_DP + markHigh + end
            else if (mark > 0f || end > 0) dp += LINE_GAP_DP + maxOf(markHigh, end)
            return maxOf(leastDp.toFloat(), dp + NARROW_PAD_DP)
        }

        fun tallDp(i: Int, row: WidgetSpec.Row, lines: Int, details: Boolean): Float {
            val s = titles[i]
            val one = ceil(dpOf(measurer.measure(widgetText(row.title, tags = true), s, softWrap = false, maxLines = 1).size.height))
            val width = titleDp(i)
            val title = high(row.title, s, width, lines)
            val detail = if (details && row.detail != null) high(row.detail, detailStyle, width, if (ranged) 1 else DETAIL_LINES) else 0f
            val words = title + detail
            return maxOf(leastDp.toFloat(), if (words > one) words + TALL_PAD_DP else words)
        }

        tallRows(
            items.size,
            roomDp,
            moreDp,
            gapDp,
            growDp,
            ways = (if (narrow) NARROW_WAYS else if (ranged) ONE_LINE_WAYS else TALL_WAYS).filter { detailsFit || !it.second },
            cutLines = if (narrow) 3 else if (ranged) 1 else 2,
            atLeast = atLeast,
        ) { lines, details ->
            some.mapIndexed { i, row ->
                val detailed = details && detailsFit
                if (narrow) narrowDp(i, row, lines, detailed) else tallDp(i, row, lines, detailed)
            }
        }.copy(marks = marks, titles = titles)
    }
}

/**
 * A narrow list's rows in Plain, Tonal, Bold and Shape, as many as fit, then "+3 more" under them. The
 * looks share them ([NarrowWords]); [style] is the titles', and [first] the first title's where it is
 * larger (Bold's).
 * - [endInk] is the color of a row's end text, by its index.
 * - [check] is a checkbox's color where the row has none of its own.
 * - The rows grow up to [growDp] each (0: they keep their height).
 */
@Composable
internal fun NarrowRows(
    items: List<WidgetSpec.Row>,
    onTap: ((WidgetTap) -> Unit)?,
    role: Color,
    style: TextStyle,
    endStyle: TextStyle,
    pictures: Shape,
    under: Color,
    modifier: Modifier = Modifier,
    check: Color = role,
    growDp: Float = WidgetWords.ROW_MAX_DP.toFloat(),
    atLeast: Int = 1,
    first: TextStyle? = null,
    endInk: ((Int) -> Color)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val moreDp = narrowMoreDp()
        val width = maxWidth.value
        val widths = remember(items, width) { items.map { width } }
        val plan = rememberTallRows(
            items,
            ListForm.NARROW,
            widths,
            maxHeight.value,
            moreDp.toFloat(),
            listRowLeastDp(items, details = false, page = false),
            growDp,
            style,
            endStyle,
            atLeast = atLeast,
            first = first,
        )
        val rows = items.take(plan.shown)
        val scale = WidgetWords.rangeScale(rows.map { it.range })
        val keys = rowKeys(rows.map { it.title })
        Column(Modifier.fillMaxSize()) {
            rows.forEachIndexed { i, row ->
                key(keys[i]) {
                    MovingRow {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(plan.heights[i].dp)
                                .struck(row.done)
                                .then(rowPress(row, onTap, mark = false)),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            NarrowWords(
                                row,
                                plan,
                                plan.titles.getOrNull(i) ?: style,
                                endStyle,
                                role,
                                check,
                                pictures,
                                under,
                                scale,
                                endInk?.invoke(i),
                            )
                        }
                    }
                }
            }
            if (plan.moreLine) NarrowMore(items.size - plan.shown, Modifier.height(moreDp.dp).wrapContentHeight())
        }
    }
}

/** The height of the "+3 more" line under a narrow list's rows, in dp: 20, or its line in a larger font. */
@Composable
private fun narrowMoreDp(): Int = WidgetWords.textRowDp(20, linesDp(MaterialTheme.typography.labelMedium))

/** "+3 more" under a narrow list's rows, as wide as the card. With [LocalListOpen] a tap on it opens the whole list. */
@Composable
private fun NarrowMore(more: Int, modifier: Modifier) {
    Text(
        "+$more more",
        style = MaterialTheme.typography.labelMedium,
        color = lookColors().muted,
        maxLines = 1,
        modifier = Modifier
            .fillMaxWidth()
            .opensList()
            .then(modifier)
    )
}

/** A tile over the rows' tiles in a narrow Split card ([NarrowTiles]): its [heightDp] and its [content]. */
internal class NarrowHead(val heightDp: Int, val content: @Composable BoxScope.() -> Unit)

/** The room at each side of the words in a narrow Split card's tile, in dp. */
internal const val NARROW_TILE_SIDE_DP = 12

/**
 * A narrow list in Split: the [heads]' tiles, then a tile for each row that fits ([NarrowWords]), then
 * a small one with "+3 more". The rows' tiles share the height by what each needs.
 */
@Composable
internal fun NarrowTiles(
    heads: List<NarrowHead>,
    items: List<WidgetSpec.Row>,
    onTap: ((WidgetTap) -> Unit)?,
    role: Color,
    pictures: Shape,
    endInk: ((Int) -> Color)? = null,
) {
    val type = MaterialTheme.typography
    val style = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val endStyle = type.labelMediumEmphasized
    val tile = lookColors(role = role).tile
    val gap = SplitCorners.GAP
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val moreDp = maxOf(28, narrowMoreDp())
        val width = maxWidth.value - 2 * NARROW_TILE_SIDE_DP
        val widths = remember(items, width) { items.map { width } }
        val plan = rememberTallRows(
            items,
            ListForm.NARROW,
            widths,
            maxHeight.value - heads.sumOf { it.heightDp } - gap.value * heads.size,
            moreDp + gap.value,
            listRowLeastDp(items, details = true, page = false),
            growDp = 0f,
            style,
            endStyle,
            gapDp = gap.value,
            atLeast = if (heads.size > 1) 0 else 1,
        )
        val rows = items.take(plan.shown)
        val scale = WidgetWords.rangeScale(rows.map { it.range })
        val keys = rowKeys(rows.map { it.title })
        val count = heads.size + rows.size + if (plan.moreLine) 1 else 0
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            heads.forEachIndexed { i, head ->
                Tile(
                    SplitCorners.inColumn(i, count),
                    tile,
                    // With no rows the last tile takes what is left.
                    Modifier
                        .fillMaxWidth()
                        .then(if (rows.isEmpty() && i == heads.lastIndex) Modifier.weight(1f) else Modifier.height(head.heightDp.dp)),
                    content = head.content
                )
            }
            rows.forEachIndexed { i, row ->
                key(keys[i]) {
                    Tile(
                        SplitCorners.inColumn(heads.size + i, count),
                        tile,
                        Modifier
                            .moving()
                            .struck(row.done)
                            .fillMaxWidth()
                            .weight(plan.heights[i]),
                        press = rowPress(row, onTap, mark = false)
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(horizontal = NARROW_TILE_SIDE_DP.dp)
                        ) {
                            NarrowWords(row, plan, plan.titles.getOrNull(i) ?: style, endStyle, role, role, pictures, tile, scale, endInk?.invoke(i))
                        }
                    }
                }
            }
            if (plan.moreLine) Tile(
                SplitCorners.inColumn(count - 1, count),
                tile,
                Modifier
                    .fillMaxWidth()
                    .height(moreDp.dp)
            ) {
                NarrowMore(
                    items.size - plan.shown,
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(horizontal = NARROW_TILE_SIDE_DP.dp)
                )
            }
        }
    }
}

/**
 * A narrow list's row, its parts under each other, each as wide as the card: its title on up to
 * [TallRows.lines], its detail where all rows fit with one, its range's bar on [scale], and its mark
 * ([NarrowMark]) with its end text after it. The end text gets smaller before it is cut. Where the marks
 * are is the same in every row ([NarrowMarks]): before the title, before the end text, over it, or nowhere.
 * - A rank alone is left out: it says no more than the row's place does.
 * - A todo has no dot, and a tap anywhere on it opens it: the 48 dp of a dot's tap would be most of
 *   the row, and tick todos meant to be opened. A screen reader still has the tick ([rowPress]).
 */
@Composable
private fun NarrowWords(
    row: WidgetSpec.Row,
    plan: TallRows,
    style: TextStyle,
    endStyle: TextStyle,
    role: Color,
    check: Color,
    pictures: Shape,
    under: Color,
    scale: Pair<Float, Float>?,
    endInk: Color?,
) {
    val type = MaterialTheme.typography
    val colors = lookColors(role = role)
    val color = row.color?.let { colorOf(it) }
    val struck = isStruck(row.done)
    val doneMark = LocalDoneMark.current
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LINE_GAP_DP.dp)) {
            val hasMark = narrowMarkDp(row, doneMark) > 0f
            val beside = hasMark && plan.marks == NarrowMarks.TITLE
            val title: @Composable () -> Unit = {
                RowText(
                    rowText(row.title),
                    style.struck(struck),
                    if (struck) colors.muted else colors.content,
                    maxLines = if (beside) 1 else plan.lines
                )
            }
            if (beside) Row(verticalAlignment = Alignment.CenterVertically) {
                NarrowMark(row, color, role, check, pictures)
                Box(Modifier.padding(start = TITLE_GAP_DP.dp)) { title() }
            } else title()
            if (plan.details) row.detail?.let { RowText(rowText(it), type.bodySmall.copy(hyphens = Hyphens.Auto), colors.muted, maxLines = DETAIL_LINES) }
            if (scale != null) row.range?.let { RangeBar(it, scale, color ?: role, under, Modifier.fillMaxWidth()) }
            val marked = hasMark && (plan.marks == NarrowMarks.END || plan.marks == NarrowMarks.ALONE)
            val end = row.trailing
            val mark: @Composable () -> Unit = { NarrowMark(row, color, role, check, pictures) }
            val words: @Composable (Modifier) -> Unit = { m -> if (end != null) NarrowEnd(end, endStyle, endInk ?: colors.muted, m) }
            if (marked && end != null && plan.marks == NarrowMarks.ALONE) {
                mark()
                words(Modifier)
            } else if (marked || end != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (marked) {
                    mark()
                    if (end != null) Box(Modifier.padding(start = MARK_GAP_DP.dp))
                }
                words(Modifier.weight(1f))
            }
        }
    }
}

/** A narrow row's checkbox, then its picture, its icon or its color's dot, in the line under its words ([narrowMarkDp]). */
@Composable
private fun NarrowMark(row: WidgetSpec.Row, color: Color?, role: Color, check: Color, pictures: Shape) {
    val boxed = checked(row, LocalDoneMark.current)
    val icon = row.icon
    Row(
        Modifier.height(NARROW_PICTURE_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(MARK_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (boxed) RowCheck(row.done == true, color ?: check)
        if (row.hasPicture) RowPicture(row, NARROW_PICTURE_DP.dp, pictures, role)
        else if (icon != null) WidgetIconText(icon, MaterialTheme.typography.titleMedium, color ?: lookColors(role = role).muted, size = 18.dp)
        else if (color != null && row.done == null) RowDot(color)
    }
}

/** A narrow row's end [text], on one line: smaller, down to 11 sp, before it is cut. One with tags keeps its size, and its chips. */
@Composable
private fun NarrowEnd(text: String, style: TextStyle, color: Color, modifier: Modifier) {
    val words = rowText(text)
    if (words.getStringAnnotations(TAG_CHIP, 0, words.length).isEmpty()) {
        FittedText(
            words,
            style,
            style.fontSize,
            color,
            modifier
                .fillMaxWidth()
                .height(linesDp(style).dp)
        )
    } else RowText(words, style, color, modifier)
}

// ---- the name over a narrow card ----------------------------------------------------------------

/** From this height a tall, narrow card has the room for a name on two lines, in dp. */
private const val NAME_TWO_LINES_FROM_DP = 240

/** The lines the name takes at most over a narrow card's content, [heightDp] tall. Pure. */
internal fun narrowNameLines(heightDp: Float): Int = if (heightDp >= NAME_TWO_LINES_FROM_DP) 2 else 1

/** [style] for a narrow card's [name] in [widthDp]: smaller, down to 11 sp, before one of its words is cut ([fitWords]). */
@Composable
private fun narrowNameStyle(name: String, style: TextStyle, widthDp: Float): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(name, style, widthDp, measurer, density) { fitWords(name, style, widthDp, measurer, density, END_LEAST_SP) }
}

/** How tall [NarrowTitle] draws [title], in dp. */
@Composable
internal fun narrowTitleDp(title: String?, style: TextStyle, widthDp: Float, lines: Int): Int =
    textDp(cardText(title.orEmpty()), narrowNameStyle(title.orEmpty(), style, widthDp), widthDp.toInt(), maxLines = lines)

/**
 * The name over a narrow card's content, [widthDp] wide, on up to [lines] of its own, with the card's
 * [badge] at its end where it fits. "+3 more" is under the rows.
 */
@Composable
internal fun NarrowTitle(
    title: String?,
    badge: String?,
    role: Color,
    style: TextStyle,
    color: Color,
    widthDp: Float,
    lines: Int,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BadgedLine(badge, role, Modifier.weight(1f)) {
            Text(
                cardText(title.orEmpty()),
                style = narrowNameStyle(title.orEmpty(), style, widthDp),
                color = color,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        FadingUndo(LocalListUndo.current, role, style, Modifier.padding(start = 4.dp))
    }
}

/** [NameLine] over a narrow card's content, [widthDp] by [heightDp]: the name on two lines where the card has the height. */
@Composable
internal fun NarrowName(badge: String?, role: Color, widthDp: Float, heightDp: Float, modifier: Modifier = Modifier) {
    val name = LocalUntitled.current
    if (name == null || LocalCardButton.current != null) NameLine(badge, role, modifier)
    else NarrowTitle(
        name,
        badge,
        role,
        MaterialTheme.typography.labelMedium,
        lookColors().muted,
        widthDp,
        narrowNameLines(heightDp),
        modifier.opensList(),
    )
}

/** How tall [NarrowName] is, in dp: a [NameLine] at least. */
@Composable
internal fun narrowNameDp(widthDp: Float, heightDp: Float): Int {
    val name = LocalUntitled.current
    if (name == null || LocalCardButton.current != null) return nameLineDp()
    return maxOf(nameLineDp(), narrowTitleDp(name, MaterialTheme.typography.labelMedium, widthDp, narrowNameLines(heightDp)))
}
