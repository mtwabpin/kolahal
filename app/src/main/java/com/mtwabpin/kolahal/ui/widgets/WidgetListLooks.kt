// LAST_UPDATED: [2026-12-24 Thu 12:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

// ---- list ------------------------------------------------------------------------------------

/**
 * `list` in Bold, Split or Shape ([RowsBody] draws Plain and Tonal, and an empty list). A list's card
 * is never one shape. In the Todos card a row's checkbox is a dot, a ticked row is struck through
 * until it leaves ([DoneMark.DOT]), and Undo is at the end of the title, or in the corner of a small
 * card with none ([UndoCorner]).
 */
@Composable
internal fun RowsLook(
    spec: WidgetSpec.Rows,
    box: WidgetSizes.Box,
    onTap: ((WidgetTap) -> Unit)?,
    look: WidgetLook
) {
    when (look) {
        WidgetLook.BOLD -> BoldRows(spec, box, onTap)
        WidgetLook.SPLIT -> SplitRows(spec, box, onTap)
        else -> ShapeRows(spec, box, onTap)
    }
}

/** The height of one of Bold's lines under its lead row: a tap's least height, as the lines touch. */
private val BOLD_LINE = 44.dp

/** Split's "+3 more" tile under the rows of a narrow card with its name hidden, 28 dp, and the gap over it. */
private val SPLIT_MORE_TILE = 32.dp

/**
 * Bold's list: the title small in the role's color with "+3 more" at its end, the first row (or
 * the list's lead) large, then as many rows as fit as plain lines: as many as the first row leaves
 * room for as it is drawn ([boldFirstDp]), so a short first row leaves room for more. Every row keeps its own tap.
 * A line has its row's detail muted under its title where the details cost no line ([boldLines]) and each fits whole ([boldDetailsFit]).
 * Rows with a range have a bar ([boldBars]): a line before its end text, the first row at the end
 * of its second line, all in one column. The card's badge is at the title's end, before "+3 more",
 * where the title leaves it room. In a large card the first row has its picture ([RowPictures.BOLD_DP])
 * before its words, after its checkbox; it gives way to that row's bar.
 * With the name hidden there is no title line: the first row is at the top, the lines may be as low
 * as [NAMELESS_ROW_DP] so one more fits, and "+3 more" is at the bottom end, ending the last line of
 * a wide large card. The Todos card's Undo is then in the corner ([UndoCorner]).
 * In a tall card ([listForm]) the lines have longer titles, and their details where these cost no
 * line ([tallRows]). One cell wide, the rows are [NarrowRows], the first one large.
 */
@Composable
private fun BoldRows(spec: WidgetSpec.Rows, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.BOLD, role)
    val title = LocalUntitled.current
    val badge = shownBadge(spec, box)
    val lead = spec.lead
    // Without a lead, the first row is the lead.
    val first = if (lead == null) spec.items.firstOrNull() else null
    val rest = if (first != null) spec.items.drop(1) else spec.items
    val lineStyle = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val endStyle = type.labelMediumEmphasized
    // A large card's first row: a size under the lead's, so a long one wraps less, and leaves room for the lines.
    val firstStyle = boldValueStyle(if (box == WidgetSizes.Box.LARGE) BOLD_FIRST_SP.sp else 20.sp, FontWeight.ExtraBold)
        .copy(lineHeight = 1.05.em, fontFeatureSettings = null)
    // With the name hidden (and no badge, which has its place at the title's end) there is no title
    // line: the first row is at the top, more lines fit, and "+3 more" is at the bottom end.
    val nameless = title == null && badge == null && box != WidgetSizes.Box.SMALL
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val form = when {
            box != WidgetSizes.Box.LARGE -> null
            lead != null -> listForm(maxWidth, maxHeight, LocalOnPage.current)
            else -> rowsForm(spec.items, maxWidth, maxHeight, lineStyle, endStyle, title, type.labelMediumEmphasized, firstStyle)
        }
        if (form == ListForm.NARROW) {
            UndoCornerIf(nameless, role) {
                Column(Modifier.fillMaxSize()) {
                    if (!nameless) NarrowTitle(
                        title,
                        badge,
                        role,
                        type.labelMediumEmphasized,
                        smallInk(role, c.card),
                        this@BoxWithConstraints.maxWidth.value,
                        narrowNameLines(this@BoxWithConstraints.maxHeight.value),
                        Modifier.padding(bottom = 6.dp)
                    )
                    if (lead != null) {
                        BoldValue(lead.value, lead.unit, 40.sp, role, narrow = true)
                        lead.label?.let { NarrowLabel(it, c.muted, Modifier.padding(top = 4.dp, bottom = 8.dp)) }
                    }
                    NarrowRows(
                        spec.items,
                        onTap,
                        role,
                        lineStyle,
                        endStyle,
                        RowPictures.shape(spec.avatars),
                        c.card,
                        Modifier.weight(1f),
                        growDp = 0f,
                        atLeast = if (lead != null) 0 else 1,
                        first = if (lead == null) firstStyle.copy(fontSize = BOLD_NARROW_SP.sp) else null,
                    )
                }
            }
            return@BoxWithConstraints
        }
        // The lines fit under the title and the first row as it is drawn: its words on one or two
        // lines, and its second line. A lead keeps its room for the value and its label.
        val firstDp = if (box != WidgetSizes.Box.LARGE) 0 else boldFirstDp(first, lead, maxWidth, firstStyle, top = !nameless)
        val titleDp = if (nameless) 0 else linesDp(type.labelMediumEmphasized)
        val roomDp = maxHeight.value.toInt() - titleDp - firstDp
        val moreDp = linesDp(type.labelMedium) + 4
        // A wide large card with its name hidden ends its last line with "+3 more"; the others give it a line.
        val moreEnds = nameless && box == WidgetSizes.Box.LARGE && maxWidth.value >= WIDE_LIST_DP
        val least = if (nameless) NAMELESS_ROW_DP else BOLD_LINE.value.toInt()
        // A line with its detail under its title: the two lines and 4 dp over and under them.
        val detailedDp = maxOf(BOLD_LINE.value.toInt(), linesDp(lineStyle, type.bodySmall) + 8)
        // A tall card's lines, but with ranges: those keep one line each, so their bars line up.
        val tall = if (form == ListForm.TALL && rest.none { it.range != null }) {
            val before = if (LocalDoneMark.current == DoneMark.DOT) DoneDots.DOT_DP + 8f else 18f + 8f
            val width = maxWidth.value
            val widths = remember(rest, width, before) { rest.map { if (it.done != null) width - before else width } }
            rememberTallRows(
                rest,
                ListForm.TALL,
                widths,
                roomDp.toFloat(),
                if (nameless) moreDp.toFloat() else 0f,
                WidgetWords.textRowDp(least, linesDp(lineStyle)),
                growDp = BOLD_LINE.value,
                style = lineStyle,
                endStyle = endStyle,
                atLeast = 0,
            )
        } else null
        val (lines, roomy) = if (tall != null) tall.shown to tall.details else if (box == WidgetSizes.Box.LARGE) {
            boldLines(rest.map { it.detail != null }, roomDp, least, detailedDp, moreDp, nameless && !moreEnds)
        } else 0 to false
        val more = rest.size - lines
        val moreLine = tall?.moreLine ?: (nameless && more > 0 && (!moreEnds || lines == 0))
        if (box == WidgetSizes.Box.SMALL) UndoCorner(role) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (first != null) {
                    FittedText(
                        cardText(first.title),
                        boldValueStyle(18.sp, FontWeight.ExtraBold).copy(
                            lineHeight = 1.05.em,
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = null
                        ).struck(isStruck(first.done)),
                        18.sp,
                        c.content,
                        Modifier
                            .weight(1f, fill = false)
                            .struck(first.done)
                            // No dot here: a tap is the row's, which opens a todo ([rowPress]).
                            .then(rowPress(first, onTap, mark = false))
                    )
                } else if (lead != null) {
                    BoldValue(lead.value, lead.unit, 40.sp, role)
                }
                if (more > 0) Text(
                    "+$more more",
                    style = type.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier.opensList()
                )
            }
        }
        if (box == WidgetSizes.Box.SMALL) return@BoxWithConstraints
        val shown = rest.take(lines)
        // The first row's second line: its detail and its end text.
        val second =
            first?.let { listOfNotNull(it.detail, it.trailing).joinToString(" · ") }.orEmpty()
        val large = box == WidgetSizes.Box.LARGE
        val pictureRoom = if (large && first?.hasPicture == true) (RowPictures.BOLD_DP + BOLD_PICTURE_GAP).dp else 0.dp
        val (bars, firstBar, pictured) =
            boldBars(first, second, shown, maxWidth, lineStyle, endStyle, pictureRoom)
        // The details have the height ([boldLines]); they show only where each fits whole beside its bar or end text.
        val detailed = if (tall != null) roomy else roomy && boldDetailsFit(shown, bars, maxWidth, endStyle)
        // Nameless lines share their room, as tall as a line of a titled card at most.
        val tallest = if (detailed) detailedDp.toFloat() else BOLD_LINE.value
        val lineHeight = if (nameless && lines > 0) {
            minOf(tallest, (roomDp - if (moreLine) moreDp else 0).toFloat() / lines).dp
        } else tallest.dp
        UndoCornerIf(nameless, role) { Column(Modifier.fillMaxSize()) {
            if (!nameless) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BadgedLine(badge, role, Modifier.weight(1f)) {
                    Text(
                        title.orEmpty(),
                        style = type.labelMediumEmphasized,
                        color = smallInk(role, c.card),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                // The Todos card's Undo, for a few seconds after a tick, in the title's line height.
                FadingUndo(LocalListUndo.current, role, type.labelMediumEmphasized, Modifier.padding(start = 8.dp))
                if (more > 0) Text(
                    "+$more more",
                    style = type.labelMedium,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier
                        .opensList()
                        .padding(start = 8.dp)
                )
            }
            if (first != null) {
                val firstColor = first.color?.let { k -> colorOf(k) } ?: role
                val firstStruck = isStruck(first.done)
                // At least a line's height inside its own bounds: Compose widens a tap target under 48 dp by
                // half the rest on each side, and from a short row at 2×1 that would reach over the title. The
                // room comes from the Spacer below, so nothing moves.
                val press = Modifier
                    .fillMaxWidth()
                    .padding(top = if (nameless) 0.dp else if (large) 8.dp else 2.dp)
                    .heightIn(min = BOLD_LINE)
                    .struck(first.done)
                    .then(rowPress(first, onTap))
                // With its picture, the row's checkbox comes before the picture, not before its title.
                val words: @Composable (Modifier) -> Unit = { modifier -> Column(modifier) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!pictured) first.done?.let {
                            RowDone(
                                it,
                                first.color?.let { k -> colorOf(k) },
                                role,
                                Modifier.padding(end = 8.dp))
                        }
                        RowText(
                            rowText(first.title),
                            style = firstStyle.struck(firstStruck),
                            color = if (firstStruck) c.muted else c.content,
                            maxLines = if (large) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (bars != null && firstBar) {
                        // The bar in the lines' column: its end text is in the line already, so that column stays empty.
                        Row(
                            Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RowText(
                                rowText(second),
                                style = type.bodySmall,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            RangeSlot(
                                first.copy(trailing = null),
                                bars,
                                firstColor,
                                c.card,
                                endStyle,
                                c.muted)
                        }
                    } else if (second.isNotEmpty()) {
                        RowText(
                            rowText(second),
                            style = type.bodySmall,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                } }
                if (pictured) Row(press, verticalAlignment = Alignment.CenterVertically) {
                    first.done?.let { RowDone(it, first.color?.let { k -> colorOf(k) }, role, Modifier.padding(end = 8.dp)) }
                    RowPicture(
                        first,
                        RowPictures.BOLD_DP.dp,
                        RowPictures.shape(spec.avatars),
                        role,
                        Modifier.padding(end = BOLD_PICTURE_GAP.dp)
                    )
                    words(Modifier.weight(1f))
                } else words(press)
            } else if (lead != null) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.BottomStart
                ) { BoldValue(lead.value, lead.unit, if (large) 56.sp else 40.sp, role) }
                lead.label?.let {
                    Text(
                        it,
                        style = type.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
                }
            }
            if (first != null) Spacer(Modifier.weight(1f))
            val keys = rowKeys(shown.map { it.title })
            shown.forEachIndexed { i, row ->
                key(keys[i]) {
                    val struck = isStruck(row.done)
                    Row(
                        Modifier
                            .moving()
                            .fillMaxWidth()
                            .height(tall?.heights?.get(i)?.dp ?: lineHeight)
                            .struck(row.done)
                            .then(rowPress(row, onTap)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        row.done?.let {
                            RowDone(
                                it,
                                row.color?.let { k -> colorOf(k) },
                                role,
                                Modifier.padding(end = 8.dp))
                        }
                        val titleStyle = tall?.titles?.getOrNull(i) ?: lineStyle
                        val detail = row.detail?.takeIf { detailed }
                        if (detail == null) RowText(
                            rowText(row.title),
                            style = titleStyle.struck(struck),
                            color = if (struck) c.muted else c.content,
                            maxLines = tall?.lines ?: 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        ) else Column(Modifier.weight(1f)) {
                            RowText(
                                rowText(row.title),
                                style = titleStyle.struck(struck),
                                color = if (struck) c.muted else c.content,
                                maxLines = tall?.lines ?: 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            // The row's detail, muted, as the first row has its second line.
                            RowText(
                                rowText(detail),
                                style = type.bodySmall,
                                color = c.muted,
                                maxLines = if (tall != null) detailLines(rest) else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (bars != null) RangeSlot(
                            row,
                            bars,
                            row.color?.let { colorOf(it) } ?: role,
                            c.card,
                            endStyle,
                            c.muted)
                        else row.trailing?.let {
                            RowText(
                                rowText(it),
                                style = endStyle,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .trailingShare(titleWidth(rowText(row.title), titleStyle))
                                    .padding(start = 8.dp)
                            )
                        }
                        // A wide card with its name hidden: "+3 more" ends the last line.
                        if (moreEnds && i == shown.size - 1 && more > 0) MoreWords(more, c.muted)
                    }
                }
            }
            // The name hidden: "+3 more" at the bottom end, under the lines.
            if (moreLine) Text(
                "+$more more",
                style = type.labelMedium,
                color = c.muted,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .opensList()
                    .height(moreDp.dp)
                    .wrapContentHeight(Alignment.Bottom)
            )
        } }
    }
}

/**
 * How many lines fit under Bold's first row in [roomDp], each [leastDp] at least, one for each of
 * [details] (whether that row has a detail), and whether they show their details under their
 * titles, each line then [detailedDp]. The details show where they cost no line: a row is not left out for another's detail.
 * With [moreLine], "+3 more" takes [moreDp] under the lines when some are left out.
 */
internal fun boldLines(
    details: List<Boolean>,
    roomDp: Int,
    leastDp: Int,
    detailedDp: Int,
    moreDp: Int,
    moreLine: Boolean
): Pair<Int, Boolean> {
    val rows = details.size
    fun fit(least: Int): Int {
        val n = (roomDp / least).coerceIn(0, rows)
        return if (moreLine && n < rows) ((roomDp - moreDp) / least).coerceIn(0, rows) else n
    }
    val lines = fit(leastDp)
    return lines to (details.take(lines).any { it } && fit(maxOf(leastDp, detailedDp)) == lines)
}

/** The room after Bold's first row's picture, in dp. */
private const val BOLD_PICTURE_GAP = 12

/** The size of Bold's first row in a large card, in sp: small enough that a long one seldom wraps. */
private const val BOLD_FIRST_SP = 22

/** The size of the first row in Bold's narrow card ([ListForm.NARROW]), in sp. */
private const val BOLD_NARROW_SP = 18

/** A lead's label in a narrow card, on up to three lines. */
@Composable
private fun NarrowLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** What Bold's lead (a list's [WidgetSpec.Lead]) takes in a large card, its value and its label, in dp. */
private const val BOLD_LEAD_DP = 82

/**
 * How tall Bold's [first] row is in a large card [width] wide, in dp, as [BoldRows] draws it: 8 dp
 * over it under the title ([top]; none with the name hidden), then its words in [style] on up to two lines (after its checkbox or dot, and its picture)
 * with its second line under them, at least a line's height ([BOLD_LINE]). With a [lead] and no first
 * row, the lead's room ([BOLD_LEAD_DP]).
 */
@Composable
private fun boldFirstDp(first: WidgetSpec.Row?, lead: WidgetSpec.Lead?, width: Dp, style: TextStyle, top: Boolean = true): Int {
    if (first == null) return if (lead != null) BOLD_LEAD_DP else 0
    val type = MaterialTheme.typography
    val mark = when {
        first.done == null -> 0f
        LocalDoneMark.current == DoneMark.DOT -> DoneDots.DOT_DP + 8f
        else -> 18f + 8f
    }
    val picture = if (first.hasPicture) (RowPictures.BOLD_DP + BOLD_PICTURE_GAP).toFloat() else 0f
    val words = textDp(rowText(first.title), style, (width.value - mark - picture).toInt(), maxLines = 2)
    val second = if (first.detail != null || first.trailing != null) 4 + linesDp(type.bodySmall) else 0
    return (if (top) 8 else 0) + maxOf(BOLD_LINE.value.toInt(), words + second)
}

/**
 * What Bold's list draws of its bars and its first row's picture ([boldBars]): the [bars], whether
 * the [first] row has its bar too, and whether it has its [picture].
 */
private data class BoldBars(val bars: RangeBars?, val first: Boolean, val picture: Boolean)

/**
 * The bars of Bold's list ([RangeBars]), [width] wide: its [lines] under the [first] row, and that
 * row itself, which has its bar at the end of its [second] line.
 * - All the bars are in one column. So the first row's second line counts as words, as the lines'
 *   titles do: a checkbox takes 26 dp before a line's title, a dot 16.
 * - When the second line leaves no room, only the lines have bars. Bold's lines have no icons.
 * - The first row's picture takes [picture] before its second line (0 for none). It gives way
 *   first: the row has its bar without its picture where both don't fit.
 */
@Composable
private fun boldBars(
    first: WidgetSpec.Row?,
    second: String,
    lines: List<WidgetSpec.Row>,
    width: Dp,
    lineStyle: TextStyle,
    endStyle: TextStyle,
    picture: Dp = 0.dp
): BoldBars {
    val pictured = picture > 0.dp
    val rows = listOfNotNull(first) + lines
    if (rows.none { it.range != null }) return BoldBars(null, false, pictured)
    // A checkbox is 18 dp and 8 after it; the Todos card's dot ([DoneMark.DOT]) 8 and 8.
    val mark = if (LocalDoneMark.current == DoneMark.DOT) DoneDots.DOT_DP.dp else 18.dp
    val check = if (lines.any { it.done != null }) mark + 8.dp else 0.dp
    val titles =
        if (lines.isEmpty()) 0.dp else widestText(lines.map { it.title }, lineStyle) + check
    val trailing = widestText(lines.mapNotNull { it.trailing }, endStyle)
    if (first?.range != null) {
        val words = widestText(listOf(second), MaterialTheme.typography.bodySmall)
        rangeBars(rows, width, maxOf(titles, words + picture), trailing, 0.dp)
            ?.let { return BoldBars(it, true, pictured) }
        if (pictured) rangeBars(rows, width, maxOf(titles, words), trailing, 0.dp)
            ?.let { return BoldBars(it, true, false) }
    }
    if (lines.none { it.range != null }) return BoldBars(null, false, pictured)
    return BoldBars(rangeBars(rows, width, titles, trailing, 0.dp), false, pictured)
}

/**
 * Whether each of Bold's [lines] that has a detail has room for it whole under its title, in rows
 * [width] wide: what the row's checkbox or dot, its bar's column ([bars], as [RangeSlot] lays it out)
 * or else its end text in [endStyle] leave. Where one would be cut ("Ove…" beside a bar at 2×2), the
 * lines stay one line each.
 */
@Composable
private fun boldDetailsFit(lines: List<WidgetSpec.Row>, bars: RangeBars?, width: Dp, endStyle: TextStyle): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val detailStyle = MaterialTheme.typography.bodySmall
    // A checkbox is 18 dp and 8 after it; the Todos card's dot ([DoneMark.DOT]) 8 and 8.
    val mark = (if (LocalDoneMark.current == DoneMark.DOT) DoneDots.DOT_DP.dp else 18.dp) + 8.dp
    return remember(lines, bars, width, endStyle, detailStyle, mark, measurer, density) {
        // As [widestText] measures: rounded up to a whole dp and one more, so a text in it is never cut.
        fun dp(text: String, style: TextStyle): Dp = with(density) {
            val px = measurer.measure(widgetText(text, tags = true), style, softWrap = false, maxLines = 1).size.width
            (kotlin.math.ceil(px.toDp().value) + 1).dp
        }
        val gap = WidgetWords.RANGE_GAP_DP.dp
        lines.all { row ->
            val detail = row.detail ?: return@all true
            val end = when {
                bars != null -> gap + bars.bar + if (bars.trailing > 0.dp) gap + bars.trailing else 0.dp
                row.trailing != null -> dp(row.trailing, endStyle) + 8.dp
                else -> 0.dp
            }
            dp(detail, detailStyle) <= width - (if (row.done != null) mark else 0.dp) - end
        }
    }
}

/**
 * What starts a row of Split or Shape: its checkbox, or its icon, or else its rank. The rank is on
 * [shape], [side] across: the first in the role's color, a row with a color in that color, the
 * others in the role's container ([roleContainer]). With [inShape], an icon sits on that shape too.
 * With [cardLayouts], rows under a list's lead have no rank ([ranked] false), as the lead is the first of them (the next reminder): a dot in
 * its place, in the row's color or the role's.
 */
@Composable
private fun RowMark(
    index: Int,
    row: WidgetSpec.Row,
    role: Color,
    shape: Shape,
    side: Dp,
    inShape: Boolean,
    ranked: Boolean = true
) {
    val type = MaterialTheme.typography
    val colors = lookColors()
    val color = row.color?.let { colorOf(it) }
    val done = row.done
    val icon = row.icon
    when {
        done != null -> RowDone(done, color, role)
        icon != null && !inShape -> WidgetIconText(
            icon,
            type.titleMedium,
            color ?: colors.muted,
            size = 18.dp
        )

        icon == null && !ranked -> Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Box(Modifier.size(DoneDots.DOT_DP.dp).background(color ?: role, CircleShape))
        }

        else -> {
            val strong = color != null || index == 0
            // The others are on the role's container: the card's highest surface is too close to the card to see.
            val container = roleContainer(role)
            val fill =
                if (icon != null) container else color ?: if (index == 0) role else container
            Box(
                Modifier
                    .size(side)
                    .background(fill, shape), contentAlignment = Alignment.Center
            ) {
                if (icon != null) WidgetIconText(
                    icon,
                    type.titleMedium,
                    color ?: role,
                    size = side / 2
                )
                else Text(
                    "${index + 1}",
                    style = type.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (strong) colors.onAccent else colors.content,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * What starts a row of Split or Shape that has its picture ([RowPicture]): its checkbox, if it has
 * one, [gap] before the picture, then the picture, [side] across in [shape].
 */
@Composable
private fun PicturedMark(row: WidgetSpec.Row, role: Color, shape: Shape, side: Dp, gap: Dp) {
    row.done?.let { RowDone(it, row.color?.let { k -> colorOf(k) }, role, Modifier.padding(end = gap)) }
    RowPicture(row, side, shape, role)
}

/**
 * A row's title, with its second line under it when [details] has room for one, and its end text in [muted].
 * With [bars], the row's range has its bar before the end text ([RangeSlot]): in the row's color or
 * the card's [role], with [under] the color beneath it. With [more] (the last row of a wide card
 * with its name hidden) it ends with "+3 more" ([MoreWords]). The title takes up to [titleLines] lines
 * and the second line up to [detailLines]: more than one in a tall card ([tallRows]).
 */
@Composable
private fun RowWords(
    row: WidgetSpec.Row,
    details: Boolean,
    content: Color,
    muted: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    bars: RangeBars? = null,
    role: Color = Color.Unspecified,
    under: Color = Color.Unspecified,
    more: Int = 0,
    titleLines: Int = 1,
    detailLines: Int = 1,
) {
    val type = MaterialTheme.typography
    val end = type.labelMediumEmphasized
    // A todo ticked in the Todos card: struck through, in the quiet color, until it leaves ([struck]).
    val struck = isStruck(row.done)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            RowText(
                rowText(row.title),
                style = style.struck(struck),
                color = if (struck) muted else content,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis
            )
            if (details) row.detail?.let {
                RowText(
                    rowText(it),
                    style = type.bodySmall,
                    color = muted,
                    maxLines = detailLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (bars != null) RangeSlot(
            row,
            bars,
            row.color?.let { colorOf(it) } ?: role,
            under,
            end,
            muted)
        else row.trailing?.let {
            RowText(
                rowText(it),
                style = end,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .trailingShare(titleWidth(rowText(row.title), style))
                    .padding(start = 8.dp)
            )
        }
        // The last row of a wide card with its name hidden ends with "+3 more".
        if (more > 0) MoreWords(more, muted)
    }
}

/**
 * The bars of Split's or Shape's [rows] ([RangeBars]), [width] wide from a row's start to the end of
 * its words. Where a row's words start:
 * - with a checkbox, [checked] from its start. The checkbox stays.
 * - with its mark ([RowMark]), [start], the mark and [gap]. The mark is a rank [side] across, or an
 *   icon: in a shape of that side with [inShape], else as wide as it is drawn. The marks give way
 *   to the bars.
 * - with its picture, when the rows have them ([picture] across, else 0): after its checkbox or
 *   [start], then [gap]. It gives way to the bars as a mark does; a checkbox stays.
 * - without, [start].
 */
@Composable
private fun lookBars(
    rows: List<WidgetSpec.Row>,
    width: Dp,
    start: Dp,
    checked: Dp,
    side: Dp,
    gap: Dp,
    style: TextStyle,
    inShape: Boolean,
    details: Boolean,
    picture: Dp = 0.dp
): RangeBars? {
    if (rows.none { it.range != null }) return null
    val type = MaterialTheme.typography
    val icon = if (inShape) side else iconWidth(rows, type.titleMedium)
    // Where the words of a row with `done` start: after its checkbox, or after the Todos card's dot ([DoneMark.DOT]).
    val doneAt = if (LocalDoneMark.current == DoneMark.DOT) start + DoneDots.DOT_DP.dp + gap else checked
    fun marked(r: WidgetSpec.Row) = when {
        picture > 0.dp && r.hasPicture -> (if (r.done != null) doneAt else start) + picture + gap
        r.done != null -> doneAt
        r.icon != null -> start + icon + gap
        else -> start + side + gap
    }

    val bare = rows.maxOf { if (it.done != null) doneAt else start }
    return rangeBars(
        rows,
        room = width - bare,
        // A row's second line sits under its title, in the same column: it must fit too.
        words = maxOf(
            widestText(rows.map { it.title }, style),
            widestText(if (details) rows.mapNotNull { it.detail } else emptyList(),
                type.bodySmall)),
        trailing = widestText(
            rows.mapNotNull { it.trailing },
            type.labelMediumEmphasized
        ),
        mark = rows.maxOf { marked(it) } - bare,
    )
}

/**
 * The height that each of [items]' rows needs in Split or Shape: [least], or its lines when a larger
 * font makes them taller ([WidgetWords.textRowDp]): the title in [style], and with [details] the
 * second line under it.
 */
@Composable
private fun lookRowDp(least: Int, items: List<WidgetSpec.Row>, style: TextStyle, details: Boolean): Dp {
    val lines = if (details && items.any { it.detail != null }) linesDp(style, MaterialTheme.typography.bodySmall) else linesDp(style)
    return WidgetWords.textRowDp(least, lines).dp
}

/**
 * The rows of Split's or Shape's list in a tall card two cells wide ([ListForm.TALL], [rememberTallRows]),
 * in [roomDp]. [bars] gives the rows' bars with their details or without: the details don't show where
 * they would cost a bar or a mark. The rest is as [lookBars] has it: a row's words start after its mark,
 * and [width] ends where they do.
 */
@Composable
private fun lookTallRows(
    items: List<WidgetSpec.Row>,
    width: Dp,
    start: Dp,
    checked: Dp,
    side: Dp,
    gap: Dp,
    style: TextStyle,
    inShape: Boolean,
    picture: Dp,
    roomDp: Float,
    moreDp: Float,
    leastDp: Int,
    growDp: Float,
    gapDp: Float = 0f,
    atLeast: Int = 1,
    bars: @Composable (details: Boolean) -> RangeBars?,
): TallRows {
    val doneAt = if (LocalDoneMark.current == DoneMark.DOT) start + DoneDots.DOT_DP.dp + gap else checked
    val icon = if (inShape) side else iconWidth(items, MaterialTheme.typography.titleMedium)
    val widths = remember(items, width, start, doneAt, side, gap, icon, picture) {
        items.map { r ->
            val before = when {
                picture > 0.dp && r.hasPicture -> (if (r.done != null) doneAt else start) + picture + gap
                r.done != null -> doneAt
                r.icon != null -> start + icon + gap
                else -> start + side + gap
            }
            (width - before).value
        }
    }
    val with = bars(true)
    val without = bars(false)
    return rememberTallRows(
        items,
        ListForm.TALL,
        widths,
        roomDp,
        moreDp,
        WidgetWords.textRowDp(leastDp, linesDp(style)),
        growDp,
        style,
        MaterialTheme.typography.labelMediumEmphasized,
        gapDp = gapDp,
        atLeast = atLeast,
        detailsFit = with?.marks == without?.marks,
    )
}

/** A list's lead as Split writes it: the value big with its unit, and the label under them, on up to [labelLines]. */
@Composable
private fun LeadWords(
    lead: WidgetSpec.Lead,
    style: TextStyle,
    muted: Color,
    modifier: Modifier = Modifier,
    labelLines: Int = 1,
) {
    Column(modifier) {
        BigText(WidgetWords.joined(lead.value, lead.unit), style)
        lead.label?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                maxLines = labelLines,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * What a lead has in Shape's cookie, [side] across: its value, with the unit under it ("42" over "min") where the cookie
 * holds the unit, or after it where it is a sign ("62%"). A longer unit is [beside] the cookie, null when it is inside.
 * Without [cardLayouts] the unit is always beside it.
 */
private class LeadInShape(val value: String, val under: String?, val beside: String?)

@Composable
private fun leadInShape(lead: WidgetSpec.Lead, side: Dp): LeadInShape {
    val unit = lead.unit ?: return LeadInShape(lead.value, null, null)
    if (!cardLayouts) return LeadInShape(lead.value, null, unit)
    val whole = WidgetWords.joined(lead.value, unit)
    if (whole == lead.value + unit) return LeadInShape(whole, null, null)
    // The cookie is about two thirds of its width across where the unit sits.
    val fits = widestText(listOf(unit), MaterialTheme.typography.labelSmallEmphasized) <= side * 0.68f
    return if (fits) LeadInShape(lead.value, unit, null) else LeadInShape(lead.value, null, unit)
}

/** A lead's cookie in Shape, [side] across, with [parts] in it ([leadInShape]). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LeadCookie(parts: LeadInShape, c: LookColors, side: Dp) = ShapedBox(MaterialShapes.Cookie12Sided, c.shapeFill, side) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BigText(
            parts.value,
            shapeValueStyle(side, if (parts.under != null) 0.3f else 0.35f),
            Modifier.padding(horizontal = side / 7)
        )
        parts.under?.let {
            Text(it, style = MaterialTheme.typography.labelSmallEmphasized, color = c.content, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * How tall the tile of a lead is over [rows] rows in Split's large list, in dp. Pure, so it is unit tested. The tiles
 * share [roomDp]: the lead's is as tall as one and a half of a row's, and at least [leadDp]; a row's is at least [rowDp].
 * So one or two rows are not stretched over a lead that keeps its least height.
 */
internal fun splitLeadDp(roomDp: Float, rows: Int, rowDp: Float, leadDp: Float): Float =
    if (rows <= 0) roomDp else maxOf(leadDp, roomDp - rows * maxOf(rowDp, roomDp / (rows + SPLIT_LEAD_SHARE)))

/** The height of a lead's tile as a part of a row's ([splitLeadDp]). */
private const val SPLIT_LEAD_SHARE = 1.5f

/**
 * Split's list: a header tile with the title and "+3 more", then a tile for each row that fits,
 * with its rank on a round chip (a dot under a lead). A 1-row card has the title in a tile at the start and the rows
 * beside it; a small one has the rows alone. Rows with a range have a bar before their end text
 * ([RangeBars]), where the tiles have room: the ranks give way first. A small card's rows have
 * their titles alone, so no bars either. The card's badge is in the title's tile, at the title's
 * end (before "+3 more"), where the title leaves it room. In a large card a row's picture
 * ([RowPictures.SPLIT_DP]) takes its rank's place, after its checkbox; it gives way as the ranks do.
 * With the name hidden there is no title tile: the first tile takes the top corners (the start ones
 * at 1 row), more rows fit, and "+3 more" is a small tile at the bottom of a narrow card, or ends the
 * last row of a wide one.
 * In a tall card ([listForm]) the rows have longer titles, and their details where every row still fits
 * with them ([tallRows]). One cell wide, the tiles are [NarrowTiles].
 */
@Composable
private fun SplitRows(spec: WidgetSpec.Rows, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SPLIT, role)
    val title = LocalUntitled.current
    val badge = shownBadge(spec, box)
    val lead = spec.lead
    val items = spec.items
    val gap = SplitCorners.GAP
    val rowStyle = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    // With the name hidden (and no badge, which is in the title's tile) there is no title tile.
    val headed = title != null || badge != null
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val form = if (box == WidgetSizes.Box.LARGE) listForm(maxWidth, maxHeight, LocalOnPage.current) else null
        if (form == ListForm.NARROW) {
            val labelDp = lead?.label?.let { textDp(cardText(it), type.bodySmall, (maxWidth.value - 2 * NARROW_TILE_SIDE_DP).toInt(), maxLines = 3) } ?: 0
            val leadDp = maxOf(64, linesDp(type.headlineMedium) + labelDp + 16)
            val inside = maxWidth.value - 2 * NARROW_TILE_SIDE_DP
            val nameLines = narrowNameLines(maxHeight.value)
            val name = NarrowHead(maxOf(40, narrowTitleDp(title, type.labelLargeEmphasized, inside, nameLines) + 16)) {
                NarrowTitle(
                    title,
                    badge,
                    role,
                    type.labelLargeEmphasized,
                    c.content,
                    inside,
                    nameLines,
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(horizontal = NARROW_TILE_SIDE_DP.dp)
                )
            }
            val figure = lead?.let {
                NarrowHead(leadDp) {
                    LeadWords(
                        it,
                        type.headlineMedium,
                        c.muted,
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = NARROW_TILE_SIDE_DP.dp),
                        labelLines = 3
                    )
                }
            }
            UndoCornerIf(!headed, role) {
                NarrowTiles(listOfNotNull(name.takeIf { headed }, figure), items, onTap, role, RowPictures.shape(spec.avatars))
            }
            return@BoxWithConstraints
        }
        val wideDetails = maxWidth >= 200.dp
        when (box) {
            WidgetSizes.Box.LARGE -> UndoCornerIf(!headed, role) {
                // In a tall card a lead's label takes two lines, and its tile their height.
                val leadHeight = if (form != ListForm.TALL || lead?.label == null) 64.dp else {
                    maxOf(64, linesDp(type.headlineMedium) + textDp(cardText(lead.label), type.bodySmall, maxWidth.value.toInt() - 32, maxLines = 2) + 12).dp
                }
                val leadRoom = if (lead != null) leadHeight + gap else 0.dp
                val rowDp = lookRowDp(44, items, rowStyle, wideDetails)
                val tallPicture = if (items.any { it.hasPicture }) RowPictures.SPLIT_DP.dp else 0.dp
                val barWidth = maxWidth - 16.dp
                val tall = if (form == ListForm.TALL) lookTallRows(
                    items,
                    barWidth,
                    start = 10.dp,
                    checked = 34.dp,
                    side = 24.dp,
                    gap = 10.dp,
                    style = rowStyle,
                    inShape = false,
                    picture = tallPicture,
                    roomDp = (maxHeight - leadRoom - if (headed) 40.dp + gap else 0.dp).value,
                    moreDp = if (headed) 0f else SPLIT_MORE_TILE.value,
                    leastDp = 44,
                    growDp = 0f,
                    gapDp = gap.value,
                    atLeast = if (lead != null) 0 else 1,
                ) { with ->
                    lookBars(items, barWidth, 10.dp, 34.dp, 24.dp, 10.dp, rowStyle, inShape = false, details = with, picture = tallPicture)
                } else null
                val details = tall?.details ?: wideDetails
                fun fitIn(room: Dp) = (room / (rowDp + gap)).toInt().coerceIn(0, items.size)
                // Without the title's tile the first row takes the top corners, and more rows fit. "+3 more"
                // is then a small tile at the bottom of a narrow card, and ends the last row of a wide one.
                val narrow = maxWidth.value < WIDE_LIST_DP
                val fit = tall?.shown ?: if (headed) fitIn(maxHeight - 40.dp - leadRoom) else fitIn(maxHeight + gap - leadRoom).let {
                    if (it < items.size && narrow) fitIn(maxHeight - leadRoom - SPLIT_MORE_TILE) else it
                }
                val more = items.size - fit
                val moreEnds = !headed && more > 0 && !narrow && fit > 0
                val moreTile = tall?.moreLine ?: (!headed && more > 0 && !moreEnds)
                val count = (if (headed) 1 else 0) + (if (lead != null) 1 else 0) + fit + (if (moreTile) 1 else 0)
                val firstRow = count - fit - (if (moreTile) 1 else 0)
                // What the lead and the rows share: the card less the title's tile, the "+3 more" tile and the gaps.
                val sharedDp = maxHeight - (if (headed) 40.dp + gap else 0.dp) - (if (moreTile) SPLIT_MORE_TILE else 0.dp) - gap * fit
                val leadTile = if (tall != null || !cardLayouts) leadHeight else splitLeadDp(sharedDp.value, fit, rowDp.value, leadHeight.value).dp
                val picture = if (items.take(fit).any { it.hasPicture }) RowPictures.SPLIT_DP.dp else 0.dp
                // A row's words start 10 dp in, after its mark: a check at 6 dp, or a rank at 10 dp. Its end has 16 dp.
                val bars = lookBars(
                    items.take(fit),
                    maxWidth - 16.dp,
                    start = 10.dp,
                    checked = 34.dp,
                    side = 24.dp,
                    gap = 10.dp,
                    rowStyle,
                    inShape = false,
                    details = details,
                    picture = picture
                )
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    // The last tile takes what is left, so the tiles reach the card's bottom.
                    if (headed) Tile(
                        SplitCorners.inColumn(0, count),
                        c.tile,
                        Modifier
                            .fillMaxWidth()
                            .then(if (count == 1) Modifier.weight(1f) else Modifier.height(40.dp))
                    ) {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BadgedLine(badge, role, Modifier.weight(1f)) {
                                Text(
                                    title.orEmpty(),
                                    style = type.labelLargeEmphasized,
                                    color = c.content,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            FadingUndo(LocalListUndo.current, role, type.labelLargeEmphasized, Modifier.padding(start = 8.dp))
                            if (more > 0) Text(
                                "+$more more",
                                style = type.labelMedium,
                                color = c.muted,
                                maxLines = 1,
                                modifier = Modifier
                                    .opensList()
                                    .padding(start = 8.dp)
                            )
                        }
                    }
                    if (lead != null) Tile(
                        SplitCorners.inColumn(if (headed) 1 else 0, count),
                        c.tile,
                        Modifier
                            .fillMaxWidth()
                            .then(if (fit == 0) Modifier.weight(1f) else Modifier.height(leadTile))
                    ) {
                        LeadWords(
                            lead,
                            type.headlineMedium,
                            c.muted,
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(horizontal = 16.dp),
                            labelLines = if (tall != null) 2 else 1
                        )
                    }
                    val keys = rowKeys(items.take(fit).map { it.title })
                    items.take(fit).forEachIndexed { i, row ->
                        key(keys[i]) {
                            val at = firstRow + i
                            Tile(
                                SplitCorners.inColumn(at, count),
                                c.tile,
                                Modifier
                                    .moving()
                                    .struck(row.done)
                                    .fillMaxWidth()
                                    .weight(tall?.heights?.get(i) ?: 1f),
                                press = rowPress(row, onTap)
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(
                                            start = if (checked(row, LocalDoneMark.current)) 6.dp else 10.dp,
                                            end = 16.dp
                                        ), verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val marked = bars?.marks != false || row.done != null
                                    if (picture > 0.dp && row.hasPicture && bars?.marks != false) PicturedMark(
                                        row,
                                        role,
                                        RowPictures.shape(spec.avatars),
                                        picture,
                                        10.dp
                                    ) else if (marked) RowMark(
                                        i,
                                        row,
                                        role,
                                        CircleShape,
                                        24.dp,
                                        inShape = false,
                                        ranked = lead == null || !cardLayouts
                                    )
                                    RowWords(
                                        row,
                                        details,
                                        c.content,
                                        c.muted,
                                        tall?.titles?.getOrNull(i) ?: rowStyle,
                                        Modifier.padding(start = if (marked) 10.dp else 0.dp),
                                        bars,
                                        role,
                                        c.tile,
                                        more = if (moreEnds && i == fit - 1) more else 0,
                                        titleLines = tall?.lines ?: 1,
                                        detailLines = if (tall != null) detailLines(items) else 1,
                                    )
                                }
                            }
                        }
                    }
                    if (moreTile) Tile(
                        SplitCorners.inColumn(count - 1, count),
                        c.tile,
                        Modifier
                            .fillMaxWidth()
                            .height(SPLIT_MORE_TILE - gap)
                    ) {
                        Text(
                            "+$more more",
                            style = type.labelMedium,
                            color = c.muted,
                            maxLines = 1,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxWidth()
                                .opensList()
                                .padding(horizontal = 16.dp)
                        )
                    }
                }
            }

            WidgetSizes.Box.WIDE -> UndoCornerIf(!headed, role) {
                val fit = ((maxHeight + gap) / (lookRowDp(36, items, rowStyle, details = false) + gap)).toInt()
                    .coerceIn(1, items.size.coerceAtLeast(1))
                val more = items.size - (if (lead != null) 0 else fit)
                // With the name hidden there is no title's tile: the rows take the card's width, and "+3 more" ends the last.
                val head = if (headed) min(maxWidth * 0.32f, 120.dp) else 0.dp
                // The rows' tiles are what the title's tile leaves. A row's words start 8 dp in, after its mark; its end has 14 dp.
                val bars = if (lead != null) null else lookBars(
                    items.take(fit),
                    maxWidth - head - (if (headed) gap else 0.dp) - 14.dp,
                    start = 8.dp,
                    checked = 34.dp,
                    side = 22.dp,
                    gap = 8.dp,
                    rowStyle,
                    inShape = false,
                    details = false
                )
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    if (headed) Tile(
                        SplitCorners.inRow(0, 2), c.tile, Modifier
                            .fillMaxHeight()
                            .width(head)
                    ) {
                        Column(
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(horizontal = 12.dp)
                        ) {
                            BadgedLine(badge, role) {
                                Text(
                                    title.orEmpty(),
                                    style = type.labelMediumEmphasized,
                                    color = c.content,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // The Todos card's Undo, for a few seconds after a tick, before "+3 more".
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FadingUndo(LocalListUndo.current, role, type.labelMediumEmphasized, Modifier.padding(end = 8.dp))
                                if (more > 0) Text(
                                    "+$more more",
                                    style = type.labelSmall,
                                    color = c.muted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (lead != null) {
                        Tile(
                            if (headed) SplitCorners.inRow(1, 2) else SplitCorners.inColumn(0, 1),
                            c.tile,
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            LeadWords(
                                lead,
                                type.headlineSmall,
                                c.muted,
                                Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(horizontal = 14.dp)
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            val keys = rowKeys(items.take(fit).map { it.title })
                            items.take(fit).forEachIndexed { i, row ->
                                key(keys[i]) {
                                    Tile(
                                        if (headed) SplitCorners.tile(false, i == 0, i == fit - 1, false)
                                        else SplitCorners.inColumn(i, fit),
                                        c.tile,
                                        Modifier
                                            .moving()
                                            .struck(row.done)
                                            .fillMaxWidth()
                                            .weight(1f),
                                        press = rowPress(row, onTap)
                                    ) {
                                        Row(
                                            Modifier
                                                .fillMaxSize()
                                                .padding(start = 8.dp, end = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val marked = bars?.marks != false || row.done != null
                                            if (marked) RowMark(
                                                i,
                                                row,
                                                role,
                                                CircleShape,
                                                22.dp,
                                                inShape = false
                                            )
                                            RowWords(
                                                row,
                                                false,
                                                c.content,
                                                c.muted,
                                                rowStyle,
                                                Modifier.padding(start = if (marked) 8.dp else 0.dp),
                                                bars,
                                                role,
                                                c.tile,
                                                more = if (!headed && i == fit - 1) more else 0,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WidgetSizes.Box.SMALL -> {
                if (lead != null) {
                    Tile(SplitCorners.inColumn(0, 1), c.tile, Modifier.fillMaxSize()) {
                        BigText(
                            WidgetWords.joined(lead.value, lead.unit),
                            type.titleLarge,
                            Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 8.dp)
                        )
                    }
                } else {
                    val fit = ((maxHeight + gap) / (lookRowDp(32, items, type.bodySmall, details = false) + gap)).toInt().coerceIn(1, items.size)
                    UndoCorner(role) { Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        val keys = rowKeys(items.take(fit).map { it.title })
                        items.take(fit).forEachIndexed { i, row ->
                            key(keys[i]) {
                                Tile(
                                    SplitCorners.inColumn(i, fit),
                                    c.tile,
                                    Modifier
                                        .moving()
                                        .struck(row.done)
                                        .fillMaxWidth()
                                        .weight(1f),
                                    press = rowPress(row, onTap)
                                ) {
                                    RowText(
                                        rowText(row.title),
                                        style = type.bodySmall.copy(fontWeight = FontWeight.SemiBold).struck(isStruck(row.done)),
                                        color = if (isStruck(row.done)) c.muted else c.content,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .padding(horizontal = 12.dp)
                                    )
                                }
                            }
                        }
                    } }
                }
            }
        }
    }
}

/**
 * Shape's list: the title with "+3 more" (in a large card), then as many rows as fit, each with
 * its rank in a small shape: a cookie, a clover, a sun, in turn. A list's lead is in a cookie, with its unit
 * ([leadInShape]), and the rows under it have a dot, not a rank ([RowMark]).
 * Rows with a range have a bar before their end text ([RangeBars]) where they have room: the
 * shapes give way first. A large card has the card's badge at the title's end, before "+3 more",
 * where the title leaves it room; the others have no title line, and no badge. In a large card a
 * row's picture is cut to its rank's shape, in its place, after its checkbox; it gives way as the
 * shapes do.
 * With the name hidden a large card has no title line: its rows start at the top, as low as
 * [NAMELESS_ROW_DP] so one more fits, and "+3 more" is a line under them. A row is never lower than
 * its lines ([lookRowDp]).
 * In a tall card ([listForm]) the rows have longer titles, and their details where every row still fits
 * with them ([tallRows]). One cell wide, they are [NarrowRows] under the title and the lead's shape.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeRows(spec: WidgetSpec.Rows, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val title = LocalUntitled.current
    val badge = shownBadge(spec, box)
    val lead = spec.lead
    val items = spec.items
    val large = box == WidgetSizes.Box.LARGE
    val rowStyle = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val form = if (large) listForm(maxWidth, maxHeight, LocalOnPage.current) else null
        if (form == ListForm.NARROW) {
            val named = title != null || badge != null
            UndoCornerIf(!named, role) {
                Column(Modifier.fillMaxSize()) {
                    if (named) NarrowTitle(
                        title,
                        badge,
                        role,
                        type.labelLargeEmphasized,
                        c.content,
                        this@BoxWithConstraints.maxWidth.value,
                        narrowNameLines(this@BoxWithConstraints.maxHeight.value),
                        Modifier.padding(bottom = 6.dp)
                    )
                    if (lead != null) {
                        val across = min(this@BoxWithConstraints.maxWidth, 64.dp)
                        val parts = leadInShape(lead, across)
                        LeadCookie(parts, c, across)
                        parts.beside?.let {
                            Text(
                                it,
                                style = type.titleSmallEmphasized,
                                color = c.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        lead.label?.let { NarrowLabel(it, c.muted) }
                        Spacer(Modifier.height(8.dp))
                    }
                    NarrowRows(
                        items,
                        onTap,
                        role,
                        rowStyle,
                        type.labelMediumEmphasized,
                        RowPictures.shape(spec.avatars),
                        c.card,
                        Modifier.weight(1f),
                        growDp = 0f,
                        atLeast = if (lead != null) 0 else 1,
                    )
                }
            }
            return@BoxWithConstraints
        }
        val wideDetails = large && maxWidth >= 200.dp
        val style =
            if (box == WidgetSizes.Box.SMALL) type.bodySmall.copy(fontWeight = FontWeight.SemiBold) else rowStyle
        val leastDp = when (box) {
            WidgetSizes.Box.LARGE -> 44
            WidgetSizes.Box.WIDE -> 36
            WidgetSizes.Box.SMALL -> 30
        }
        val rowHeight = lookRowDp(leastDp, items, style, wideDetails)
        val mark = when (box) {
            WidgetSizes.Box.LARGE -> 32.dp
            WidgetSizes.Box.WIDE -> 28.dp
            WidgetSizes.Box.SMALL -> 22.dp
        }
        // With the name hidden (and no badge, which is at the title's end) a large card has no title line:
        // its rows start at the top, as low as [NAMELESS_ROW_DP], and "+3 more" is a line under them.
        val nameless = large && title == null && badge == null
        val head = if (large && !nameless) 30.dp else 0.dp
        // A small or a wide card with a lead has room for the lead alone.
        val leadRoom = if (lead == null) 0.dp else if (large) 64.dp else maxHeight
        val room = maxHeight - head - leadRoom
        val moreDp = (linesDp(type.labelMedium) + 4).dp
        val least = if (nameless) lookRowDp(NAMELESS_ROW_DP, items, style, wideDetails) else rowHeight
        val tallPicture = if (large && items.any { it.hasPicture }) mark else 0.dp
        val barWidth = maxWidth
        val tall = if (form == ListForm.TALL) lookTallRows(
            items,
            barWidth,
            start = 0.dp,
            checked = 28.dp,
            side = mark,
            gap = 10.dp,
            style = style,
            inShape = true,
            picture = tallPicture,
            roomDp = room.value,
            moreDp = if (nameless) moreDp.value else 0f,
            leastDp = if (nameless) NAMELESS_ROW_DP else leastDp,
            growDp = leastDp.toFloat(),
            atLeast = if (lead != null) 0 else 1,
        ) { with ->
            lookBars(items, barWidth, 0.dp, 28.dp, mark, 10.dp, style, inShape = true, details = with, picture = tallPicture)
        } else null
        val details = tall?.details ?: wideDetails
        fun fitIn(r: Dp) = (r / least).toInt().coerceIn(0, items.size)
        val fits = tall?.shown ?: fitIn(room).let { if (nameless && it < items.size) fitIn(room - moreDp) else it }
        // A small or a wide card spreads its rows over its height and into its padding ([spreadRows]).
        val spread = !large && lead == null
        val (fit, slot) =
            if (spread) spreadRows(maxHeight.value, SHAPE_ROW_REACH.value, fits).let { (n, h) -> n to h.dp }
            else fits to (if (nameless && fits > 0) minOf(rowHeight, (room - if (fits < items.size) moreDp else 0.dp) / fits) else rowHeight)
        val more = items.size - fit
        val leadHeight = minOf(leadRoom, maxHeight)
        val leadSide = minOf(leadHeight, 64.dp)
        val picture = if (large && items.take(fit).any { it.hasPicture }) mark else 0.dp
        // A row's words start 10 dp after its shape, or after its checkbox.
        val bars = lookBars(
            items.take(fit),
            maxWidth,
            start = 0.dp,
            checked = 28.dp,
            side = mark,
            gap = 10.dp,
            style,
            inShape = true,
            details = details,
            picture = picture
        )
        Column(Modifier.fillMaxSize()) {
            if (large && !nameless) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BadgedLine(badge, role, Modifier.weight(1f)) {
                        Text(
                            title.orEmpty(),
                            style = type.labelLargeEmphasized,
                            color = c.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (more > 0) Text(
                        "+$more more",
                        style = type.labelMedium,
                        color = c.muted,
                        maxLines = 1,
                        modifier = Modifier
                            .opensList()
                            .padding(start = 8.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            if (lead != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(leadHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val parts = leadInShape(lead, leadSide)
                    LeadCookie(parts, c, leadSide)
                    Column(
                        Modifier
                            .padding(start = 12.dp)
                            .weight(1f)
                    ) {
                        parts.beside?.let {
                            Text(
                                it,
                                style = type.titleSmallEmphasized,
                                color = c.content,
                                maxLines = 1,
                                overflow = if (cardLayouts) TextOverflow.Ellipsis else TextOverflow.Clip
                            )
                        }
                        lead.label?.let { DotText(it, type.bodySmall, c.muted, lines = 2) }
                    }
                }
            }
            Column(if (spread) Modifier.fillMaxWidth().requiredHeight(slot * fit) else Modifier) {
                val keys = rowKeys(items.take(fit).map { it.title })
                items.take(fit).forEachIndexed { i, row ->
                    key(keys[i]) {
                        Row(
                            Modifier
                                .moving()
                                .struck(row.done)
                                .fillMaxWidth()
                                .height(tall?.heights?.get(i)?.dp ?: slot)
                                .then(rowPress(row, onTap)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val marked = bars?.marks != false || row.done != null
                            if (picture > 0.dp && row.hasPicture && bars?.marks != false) PicturedMark(
                                row,
                                role,
                                rankPolygon(i).toShape(),
                                picture,
                                10.dp
                            ) else if (marked) RowMark(
                                i,
                                row,
                                role,
                                rankPolygon(i).toShape(),
                                mark,
                                inShape = true,
                                ranked = lead == null || !cardLayouts
                            )
                            RowWords(
                                row,
                                details,
                                c.content,
                                c.muted,
                                tall?.titles?.getOrNull(i) ?: style,
                                Modifier.padding(start = if (marked) 10.dp else 0.dp),
                                bars,
                                role,
                                c.card,
                                titleLines = tall?.lines ?: 1,
                                detailLines = if (tall != null) detailLines(items) else 1,
                            )
                        }
                    }
                }
            }
            // The name hidden: "+3 more" under the rows, at their end.
            if (tall?.moreLine ?: (nameless && more > 0)) Text(
                "+$more more",
                style = type.labelMedium,
                color = c.muted,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .opensList()
                    .height(moreDp)
                    .wrapContentHeight()
            )
        }
    }
}

/**
 * How far Shape's rows reach into the card's padding above and below in a small or a wide card:
 * the padding there ([UntitledLayout]'s room), so the first and the last row's taps reach the
 * card's edge.
 */
private val SHAPE_ROW_REACH = 8.dp

/**
 * Shape's rows in a small or a wide card: [fit] rows spread over the card's [boxDp] height and
 * [reachDp] of its padding above and below, each one tappable across its share. Fewer rows when a
 * share would be under a tap's least height ([TAP_ROW_DP]). Returns how many rows and each one's
 * height, in dp.
 */
internal fun spreadRows(boxDp: Float, reachDp: Float, fit: Int): Pair<Int, Float> {
    val room = boxDp + 2 * reachDp
    val rows = minOf(fit, (room / TAP_ROW_DP).toInt()).coerceAtLeast(0)
    return rows to if (rows > 0) room / rows else 0f
}
