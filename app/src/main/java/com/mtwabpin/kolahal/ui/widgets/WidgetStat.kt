// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

/**
 * `stat`: one big value with its label.
 * - Small: the value and the label, centered.
 * - Wide: the value with its change at the start, and a column at the end with the label. The
 *   smaller values go between them in their order, as many as fit whole, and the next one under the
 *   label ([StatWide]). A box under 150 dp has no room for that column: the label goes under the
 *   value, and a bar takes the label's place. On a plugin's page the label is under the value at any
 *   width, on up to two lines, with the bar under both; a stat that would leave a value out there is
 *   given the large layout's height ([pageStatDp]).
 * - Large: the value and its label at the top. The smaller values and the bar are at the bottom.
 *   Without `points`, a long label takes the lines of the room between them, smaller to fit
 *   ([FittedLines]). With nothing at the bottom and [cardLayouts], the value is larger, as large as the
 *   card has room for ([grownValueStyle]), so the card isn't half empty.
 * - With no label, the card's name ([LocalUntitled]) is its label: there is no title line. With a
 *   label of its own, a large card has its name small over the value ([NameOverLabel]).
 * - With `points`, a wide or large card has them as a soft line under the value, from edge to edge
 *   ([Sparkline]): a wide card's value goes to the top, a large card's line takes the room between
 *   the label and the smaller values. A small card leaves it out.
 * - The value's digits roll to a new value ([RollingText]).
 * - With a `target` ("of 8,000"): a large card has it after the value when the line holds both,
 *   else at the start of the label's line ("of 8,000 · Steps"); a wide card has it after the value
 *   from [StatTarget.AFTER_FROM_DP] wide, else under the label at the end, or under the value when
 *   there is no column. Past the target the bar is full with a mark where the target was
 *   ([StatBar]), and a large card writes the share under it ([TargetShare]). A small card leaves it out.
 * - With a badge ([cardBadge]): a large card has it at the end of the value's line, a wide one at
 *   the top of the end column (at the end of the value's line when there is no column). A small
 *   card leaves it out.
 * - A tall, narrow card has all of it one under the other ([NarrowStat]).
 */
@Composable
internal fun StatBody(spec: WidgetSpec.Stat, box: WidgetSizes.Box) {
    val look = LocalWidgetLook.current
    if (look.untitled()) {
        StatLook(spec, box, look)
        return
    }
    val type = MaterialTheme.typography
    // Plain, or Tonal: the same layout, with chips and quiet text in the Tonal card's colors.
    val muted = lookColors(look).muted
    val label = spec.label ?: LocalUntitled.current
    if (box == WidgetSizes.Box.SMALL) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RollingBigText(WidgetWords.joined(spec.value, spec.unit), valueStyle(box))
            label?.let {
                Text(
                    cardText(it),
                    style = type.labelSmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }
    val color = roleColor(spec.base)
    val large = box == WidgetSizes.Box.LARGE
    val hasChange = spec.trend != null || spec.delta != null
    // The recent numbers run behind the card's lower part, under the value ([Sparkline]).
    val spark = spec.points.size >= 2
    val badge = spec.cardBadge
    val target = spec.target
    val ink = MaterialTheme.colorScheme.onSurface
    val onPage = LocalOnPage.current
    // With [after], the target follows the value and its unit, in the unit's style.
    val value: @Composable (Modifier, Boolean, TextStyle) -> Unit = { modifier, after, style ->
        Row(modifier) {
            RollingBigText(
                spec.value,
                style,
                Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline()
            )
            spec.unit?.let {
                Text(
                    it,
                    style = type.titleMedium,
                    color = muted,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .alignByBaseline()
                )
            }
            if (after && target != null) Text(
                StatTarget.words(target),
                style = type.titleMedium,
                color = muted,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(start = StatTarget.GAP_DP.dp)
                    .alignByBaseline()
            )
            // A large card has the change under the value, beside the label, as the mockup has it.
            if (hasChange && !large) ChangeText(
                spec.trend,
                spec.delta,
                color,
                type.labelLarge,
                Modifier
                    .padding(start = 8.dp)
                    .alignByBaseline(),
                ground = lookColors(look, color).card
            )
        }
    }
    // With [after], the target is after the value; else at the start of the label's line.
    // With [named], the card's name is over the value ([statNameFits]), which is in [style].
    val largeBody: @Composable (Boolean, Boolean, TextStyle) -> Unit = { after, named, style ->
        Column(Modifier.fillMaxSize()) {
            // With a label of its own, the card's name over the value, as a list has it ("Site visits").
            if (named) NameOverLabel(spec.label, Modifier.padding(bottom = 4.dp))
            BadgedLine(badge, color, Modifier.fillMaxWidth()) { value(Modifier, after, style) }
            val line = targetAndLabel(target.takeIf { !after }, label)
            // Without a line behind, the label's line takes the room down to the smaller values: a long
            // label wraps there, smaller where it must ([FittedLines]), as "Hydrogen · The most common
            // element in the universe". A short one is one line, as the change beside it.
            val roomy = !spark
            if (line != null || hasChange) Row(
                if (roomy) Modifier
                    .weight(1f)
                    .fillMaxWidth() else Modifier,
                verticalAlignment = if (roomy) Alignment.Top else Alignment.CenterVertically
            ) {
                line?.let {
                    if (roomy) FittedLines(
                        it,
                        type.bodyMedium,
                        muted,
                        Modifier.weight(1f, fill = false)
                    )
                    else Text(
                        it,
                        style = type.bodyMedium,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (hasChange) ChangeText(
                    spec.trend,
                    spec.delta,
                    color,
                    type.titleSmall,
                    Modifier.padding(start = if (line != null) 8.dp else 0.dp),
                    ground = lookColors(look, color).card
                )
            }
            if (spark) Sparkline(
                spec.points,
                color,
                lookColors(look).card,
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                side = SPARK_SIDE
            )
            // The label's line has the room ([roomy]); without one, the room is empty.
            else if (line == null && !hasChange) Spacer(Modifier.weight(1f))
            if (spec.more.isNotEmpty()) {
                if (look == WidgetLook.TONAL) {
                    // Tonal has the smaller values in chips of a lighter tint, as the mockup has them.
                    val tile = lookColors(look).tile
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        spec.more.forEach {
                            SmallValue(
                                it,
                                muted,
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(tile)
                                    .padding(vertical = 6.dp),
                                centered = true
                            )
                        }
                    }
                } else if (onPage) {
                    // A page has room under them: each keeps its full width, and those that don't fit go to the next row ([pageStatDp]).
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StatWide.GAP_DP.dp),
                        verticalArrangement = Arrangement.spacedBy(StatWide.ROW_GAP_DP.dp)
                    ) {
                        spec.more.forEach { SmallValue(it, muted) }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        spec.more.forEach {
                            SmallValue(
                                it,
                                muted,
                                Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }
            }
            spec.progress?.let { StatBar(spec, it, color, ink, Modifier.padding(top = 8.dp)) }
            TargetShare(spec, muted)
        }
    }
    if (large) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (!onPage && NarrowCard.isNarrow(maxWidth, maxHeight)) {
                NarrowStat(spec, look, maxHeight)
                return@BoxWithConstraints
            }
            // Only a card with a target measures its line, to know whether the target fits after the value.
            val after = if (target == null) false else targetFitsAfter(spec, target, valueStyle(box), maxWidth)
            val named = namedOverLabel(spec.label) && statNameFits(spec, after, look, maxWidth, maxHeight)
            val bare = cardLayouts && !onPage && !spark && spec.more.isEmpty() && spec.progress == null
            val style = if (bare) grownValueStyle(spec, label, after, named, maxWidth, maxHeight) else valueStyle(box)
            largeBody(after, named, style)
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // On a page the label is under the value, as a large card has it: the end column is for the widgets page.
        val side = !onPage && maxWidth >= STAT_SIDE_FROM
        // The target after the value where the card is wide enough, else under the label in the end column.
        val after = target != null && StatTarget.afterValue(maxWidth.value)
        val targetUnder = target != null && side && !after
        // Without the end column, the target is under the value, before the label; a bar takes the
        // label's place, but on a page, which has room for both.
        val under = if (side) null else targetAndLabel(target, label.takeIf { onPage || spec.progress == null })
        // The smaller values in the order given: as many as fit beside the value at their full width,
        // then the next under the label. The value keeps its own width.
        val split = StatWide.split(
            maxWidth.value,
            statWidths(spec, label, after, under.takeIf { onPage }),
            label != null,
            targetUnder = targetUnder,
            badge = badge != null,
            side = side
        )
        val between = spec.more.take(split.between)
        val first = if (split.inColumn) spec.more[split.between] else null
        // With a sparkline, the value is at the top and the line takes the room under it.
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = if (spark) Arrangement.Top else Arrangement.Center
        ) {
            // The bar keeps its height, and the lines beside the value have the rest.
            Row(
                if (spec.progress != null && !spark) Modifier.weight(1f, fill = false) else Modifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    // Without the end column, the badge is at the end of the value's line.
                    BadgedLine(badge.takeIf { !split.column }, color) { value(Modifier, after, valueStyle(box)) }
                    under?.let {
                        Text(
                            it,
                            style = type.bodySmall,
                            color = muted,
                            // A page gives it two lines ([pageStatDp]).
                            maxLines = if (onPage) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                between.forEach {
                    SmallValue(
                        it,
                        muted,
                        Modifier.padding(start = StatWide.GAP_DP.dp)
                    )
                }
                if (split.column) {
                    // On a low card, or at a large font size, what doesn't fit whole is left out.
                    WholeLines(
                        Modifier
                            .padding(start = StatWide.GAP_DP.dp)
                            .widthIn(max = split.columnDp.dp),
                        alignment = Alignment.End
                    ) {
                        // The badge is at the top of the column, over the label.
                        badge?.let { CardBadge(it, color, Modifier.padding(bottom = 2.dp)) }
                        label?.let {
                            // Over a smaller value or the target the label is the column's heading. Alone it is a quiet note, on up to two lines.
                            if (first != null || targetUnder) Text(
                                cardText(it),
                                style = type.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            else Text(
                                cardText(it),
                                style = type.bodySmall,
                                color = muted,
                                // Under a badge, one line: the column keeps to the card's height.
                                maxLines = if (badge != null) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End
                            )
                        }
                        // In place of a smaller value, the target ([StatWide.split] leaves that value out).
                        if (targetUnder && target != null) Text(
                            StatTarget.words(target),
                            style = type.bodySmall,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        first?.let {
                            Text(
                                smallLine(it),
                                style = type.bodySmall,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            spec.progress?.let { StatBar(spec, it, color, ink, Modifier.padding(top = 4.dp)) }
            if (spark) Sparkline(
                spec.points,
                color,
                lookColors(look).card,
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                side = SPARK_SIDE,
                down = SPARK_DOWN_WIDE
            )
        }
    }
}

/**
 * A stat in a tall, narrow card, in every look but Shape and Poster: the card's name, the value with
 * its unit after it or under it, the target, the label, the change and the bar, then the points as a
 * line, and the smaller values one under the other at the bottom ([more]). Each is whole or left out
 * ([NarrowStack]). [height] is the card's, and [side] and [down] are the room around this that the
 * line runs through ([Sparkline]). Split draws it in its first tile, with [more] in tiles of their own.
 */
@Composable
internal fun NarrowStat(
    spec: WidgetSpec.Stat,
    look: WidgetLook,
    height: Dp,
    modifier: Modifier = Modifier,
    more: List<WidgetSpec.Small> = spec.more,
    side: Dp = SPARK_SIDE,
    down: Dp = 0.dp
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(look, role)
    val ground = if (look == WidgetLook.SPLIT) c.tile else c.card
    val bold = look == WidgetLook.BOLD
    val plain = !look.untitled()
    val lines = narrowLines(height)
    val title = LocalUntitled.current
    val label = spec.label ?: title.takeIf { plain }
    val spark: @Composable () -> Unit = {
        Sparkline(spec.points, if (bold) c.content else role, ground, Modifier.fillMaxSize(), side = side, down = down)
    }
    // The value stays, also where its name and the line leave it no room.
    val named = if (plain) namedOverLabel(spec.label) else title != null
    NarrowStack(
        modifier,
        must = if (named) 1 else 0,
        plot = spark.takeIf { spec.points.size >= 2 },
        bottom = {
            more.forEachIndexed { i, small ->
                key(i) {
                    // Tonal has them in chips, as in a card with more width.
                    if (look == WidgetLook.TONAL) SmallValue(
                        small,
                        c.muted,
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.tile)
                            .padding(vertical = 6.dp),
                        centered = true,
                        lines = 2
                    ) else SmallValue(small, c.muted, lines = 2)
                }
            }
        }
    ) {
        if (plain) NarrowName(spec.label)
        else WrappedTitle(title, c.content)
        if (bold) BoldValue(spec.value, spec.unit, 88.sp, valueInk(role, c.card), rolls = true, narrow = true)
        else BesideOrUnder(
            gap = 2.dp,
            first = { RollingBigText(spec.value, valueStyle(WidgetSizes.Box.LARGE)) },
            second = { spec.unit?.let { Text(it, style = type.titleMedium, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
        spec.target?.let { NarrowText(AnnotatedString(StatTarget.words(it)), type.bodySmall, c.muted, 2) }
        label?.let {
            NarrowText(cardText(it), if (bold) type.labelLargeEmphasized else type.bodySmall, if (bold) c.content else c.muted, lines)
        }
        if (spec.trend != null || spec.delta != null) ChangeText(spec.trend, spec.delta, role, type.labelLarge, ground = ground)
        spec.progress?.let { StatBar(spec, it, role, c.content) }
        TargetShare(spec, c.muted)
        StackBadge(spec.cardBadge, role)
    }
}

/** From this width, a wide stat has a column at its end for its label and a smaller value. */
private val STAT_SIDE_FROM = StatWide.SIDE_FROM_DP.dp

/**
 * Where a wide stat puts its smaller values, always in the order given. Pure: widths are in dp, as
 * measured ([Widths], [statWidths]).
 * - The value's line keeps its full width: the smaller values give way, never the value.
 * - From [SIDE_FROM_DP] wide, the card has a column at its end for the label. As many smaller
 *   values as fit at their full width go between the value and that column, [GAP_DP] before each;
 *   the next one goes under the label when its line fits the column, and any after it are left out
 *   (a screen reader still says them). Nothing is cut: a value that doesn't fit is left out.
 * - The column is half the card at most, and never takes the value's room. A label alone in it may
 *   take two lines.
 * - When there is no label, no target under it and no badge, and every smaller value fits beside the
 *   value, there is no column.
 * - A target under the label ([targetUnder]) takes the next value's place: that value is left out.
 * - A badge sits at the top of the column, so a card with one has the column ([BADGE_DP]).
 * - Narrower ([side] false): no column; as many as fit beside the value, and the label goes under it. On a
 *   page (no column at any width), the line under the value ([Widths.under]) keeps [UNDER_DP] of it
 *   beside the smaller values, on two lines.
 */
internal object StatWide {
    const val SIDE_FROM_DP = 150f
    const val GAP_DP = 12f

    /** The room between two rows of smaller values in a large card on a page ([rows]). */
    const val ROW_GAP_DP = 4f

    /** The least room the line under the value keeps beside the smaller values on a page, in dp. */
    const val UNDER_DP = 120f

    /** The room a badge takes at the top of the end column, in dp, when the column has no wider line. */
    const val BADGE_DP = 56f

    /**
     * What a wide stat's parts need, in dp: [value], the value's line (the value, its unit, the target
     * after it and the change); [smalls], each smaller value over its label; [lines], each smaller
     * value and its label on one line, as under the end column's label; [label], the label as the
     * column's heading; [target], the target's words under it; [under], the line under the value on
     * a page (the target and the label), on one line.
     */
    data class Widths(
        val value: Float,
        val smalls: List<Float> = emptyList(),
        val lines: List<Float> = smalls,
        val label: Float = 0f,
        val target: Float = 0f,
        val under: Float = 0f,
    )

    /**
     * [between] values beside the big one; [column]: the end column is there, [columnDp] wide at most;
     * [inColumn]: the next value is under the label in it.
     */
    data class Split(val column: Boolean, val between: Int, val inColumn: Boolean, val columnDp: Float = 0f)

    /**
     * The split for a card [widthDp] wide whose parts are [w] wide, with a [label] or not, the target
     * under it or not and a badge or not; [side]: the card may have the end column.
     */
    fun split(
        widthDp: Float,
        w: Widths,
        label: Boolean,
        targetUnder: Boolean = false,
        badge: Boolean = false,
        side: Boolean = widthDp >= SIDE_FROM_DP
    ): Split {
        val count = w.smalls.size
        // How many smaller values fit in [room], in order, with the gap before each.
        fun fit(room: Float): Int {
            var left = room
            var n = 0
            for (small in w.smalls) {
                left -= GAP_DP + small
                if (left < 0f) break
                n++
            }
            return n
        }
        if (!side) {
            val block = maxOf(w.value, minOf(w.under, UNDER_DP))
            return Split(column = false, between = fit(widthDp - block), inColumn = false)
        }
        if (!label && !targetUnder && !badge && fit(widthDp - w.value) == count) {
            return Split(column = false, between = count, inColumn = false)
        }
        val half = widthDp / 2
        // The column's own lines need this much, half the card at most; the values beside take what is left.
        val heading = maxOf(if (label) w.label else 0f, if (targetUnder) w.target else 0f, if (badge) BADGE_DP else 0f)
        val between = fit(widthDp - w.value - GAP_DP - minOf(heading, half))
        val beside = w.smalls.take(between).sumOf { (GAP_DP + it).toDouble() }.toFloat()
        val room = minOf(half, widthDp - w.value - beside - GAP_DP).coerceAtLeast(0f)
        // The next value goes under the label only when it and the label each fit the column whole.
        val next = w.lines.getOrNull(between)
        val inColumn = !targetUnder && next != null && next <= room && (!label || w.label <= room)
        return Split(column = true, between = between, inColumn = inColumn, columnDp = room)
    }

    /**
     * Whether a wide stat whose content is [widthDp] wide leaves out one of [spec]'s smaller values
     * ([split]), its parts [w] wide, with the target and the badge where [StatBody] puts them. [label]
     * says whether it has a label: its own, or the card's name; [side]: whether it may have the end
     * column (not on a page).
     */
    fun leavesOut(spec: WidgetSpec.Stat, w: Widths, widthDp: Float, label: Boolean, side: Boolean = widthDp >= SIDE_FROM_DP): Boolean {
        val target = spec.target != null
        val after = target && StatTarget.afterValue(widthDp)
        val split = split(
            widthDp,
            w,
            label,
            targetUnder = target && side && !after,
            badge = spec.cardBadge != null,
            side = side
        )
        return split.between + (if (split.inColumn) 1 else 0) < spec.more.size
    }

    /**
     * How many rows the smaller values [smalls] wide take in a large card on a page, [widthDp] wide:
     * each at its full width, [GAP_DP] apart, the next row where one doesn't fit. None without any.
     */
    fun rows(smalls: List<Float>, widthDp: Float): Int {
        if (smalls.isEmpty()) return 0
        var rows = 1
        var used = 0f
        for (small in smalls) {
            val needs = if (used == 0f) small else used + GAP_DP + small
            if (needs > widthDp && used > 0f) {
                rows++
                used = small
            } else used = needs
        }
        return rows
    }
}

/**
 * The widths of a wide stat's parts ([StatWide.Widths]), measured as [StatBody] draws them: the
 * value at its full size with its unit, the target [after] it and the change; each smaller value
 * over its label ([SmallValue]) and on one line ([smallLine]); the [label] as the end column's
 * heading; the target's words under it; the line [under] the value on a page.
 */
@Composable
internal fun statWidths(spec: WidgetSpec.Stat, label: String?, after: Boolean, under: AnnotatedString? = null): StatWide.Widths {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val type = MaterialTheme.typography
    val big = valueStyle(WidgetSizes.Box.WIDE)
    val styled = label?.let { cardText(it) }
    return remember(spec, styled, after, under, big, type, density) {
        fun width(text: AnnotatedString, style: TextStyle): Float = with(density) {
            measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp().value
        }
        fun width(text: String, style: TextStyle) = width(AnnotatedString(text), style)
        val change = type.labelLarge
        val arrow = when (spec.trend) {
            "up", "down" -> with(density) { change.fontSize.toDp().value }
            else -> WidgetWords.arrow(spec.trend)?.let { width(it, change) } ?: 0f
        }
        val delta = spec.delta?.let { 2f + width(it, change.copy(fontWeight = FontWeight.Bold)) } ?: 0f
        val target = spec.target
        val value = width(spec.value, big.asValue()) +
            (spec.unit?.let { 2f + width(it, type.titleMedium) } ?: 0f) +
            (if (after && target != null) StatTarget.GAP_DP + width(StatTarget.words(target), type.titleMedium) else 0f) +
            (if (spec.trend != null || spec.delta != null) 8f + arrow + delta else 0f)
        StatWide.Widths(
            value = value,
            smalls = spec.more.map { small ->
                maxOf(
                    width(small.value, type.titleSmallEmphasized),
                    small.label?.let { width(StyledText.capitalized(it), type.labelSmall) } ?: 0f
                )
            },
            lines = spec.more.map { width(smallLine(it), type.bodySmall) },
            label = styled?.let { width(it, type.labelLargeEmphasized) } ?: 0f,
            target = target?.let { width(StatTarget.words(it), type.bodySmall) } ?: 0f,
            under = under?.let { width(it, type.bodySmall) } ?: 0f,
        )
    }
}

/**
 * The height of stat card [spec] on a plugin's page, [widthDp] wide, in dp. A stat keeps every
 * smaller value there:
 * - [sizeDp], its size's height, while the layout that height draws shows them all: a large one,
 *   or a wide one wide enough ([StatWide.leavesOut]). A wide one has its label under the value, on
 *   two lines where one is too short, and the bar under both: it is taller than its size where
 *   they need it, up to the large layout's height.
 * - Else the height of the large layout ([StatBody]), which has them in rows under the value, each
 *   at its full width ([StatWide.rows]): the value, its label and change, a sparkline's room
 *   ([PAGE_SPARK_DP]), the smaller values, the bar and the share past a target, with the card's edges
 *   and foot line, and at least a large box's height ([LARGE_LAYOUT_DP]).
 * - A large one is taller than its size by the rows its smaller values take past the first.
 */
@Composable
internal fun pageStatDp(spec: WidgetSpec.Stat, widthDp: Int, sizeDp: Int): Int {
    val box = WidgetSizes.box(widthDp, sizeDp)
    if (box == WidgetSizes.Box.SMALL) return sizeDp
    // A card's name is its label where it has none of its own; on a page that is its own title ([LocalOnPage]).
    val name = spec.label ?: spec.base.title
    val label = name != null
    // A wide card's content is as wide as the card less its 16 dp sides.
    val contentDp = (widthDp - PAGE_SIDES_DP).toFloat()
    val after = spec.target != null && StatTarget.afterValue(contentDp)
    // The line under the value: the target where it isn't after the value, and the label.
    val under = targetAndLabel(spec.target.takeIf { !after }, name)
    val widths = statWidths(spec, name, after, under)
    val type = MaterialTheme.typography
    val moreDp = linesDp(type.titleSmallEmphasized, type.labelSmall)
    // Each row of smaller values past the first, with the room over it.
    val rowsDp = (StatWide.rows(widths.smalls, contentDp) - 1).coerceAtLeast(0) * (moreDp + StatWide.ROW_GAP_DP.toInt())
    if (box == WidgetSizes.Box.LARGE) return sizeDp + rowsDp
    if (!StatWide.leavesOut(spec, widths, contentDp, label, side = false)) {
        // The value's column is what the smaller values beside it leave; the line under the value takes two lines where that is too short.
        val between = StatWide.split(contentDp, widths, label, badge = spec.cardBadge != null, side = false).between
        val beside = widths.smalls.take(between).sumOf { (StatWide.GAP_DP + it).toDouble() }.toFloat()
        val underLines = when {
            under == null -> 0
            widths.under <= contentDp - beside -> 1
            else -> 2
        }
        val wideDp = WIDE_EDGES_DP + linesDp(valueStyle(WidgetSizes.Box.WIDE)) + underLines * linesDp(type.bodySmall) +
            (if (spec.progress != null) 4 + STAT_BAR_DP else 0) + (if (spec.points.size >= 2) WIDE_SPARK_DP else 0) +
            pageFootDp(spec.base) + PAGE_SPARE_DP
        if (wideDp < LARGE_LAYOUT_DP) return maxOf(sizeDp, wideDp)
    }
    val change = spec.trend != null || spec.delta != null
    val labelDp = if (label || spec.target != null || change) maxOf(linesDp(type.bodyMedium), linesDp(type.titleSmall)) else 0
    val sparkDp = if (spec.points.size >= 2) PAGE_SPARK_DP else 0
    val barDp = if (spec.progress != null) 8 + STAT_BAR_DP else 0
    val shareDp = if (StatTarget.over(spec.target, spec.progress)) 2 + linesDp(type.labelSmall) else 0
    // The card's name over the value where it has a label of its own ([NameOverLabel]).
    val nameDp = if (ChartPoints.titled(spec.base.title, spec.label)) 4 + linesDp(type.labelMedium) else 0
    val content = nameDp + linesDp(valueStyle(WidgetSizes.Box.LARGE)) + labelDp + sparkDp + moreDp + rowsDp + barDp + shareDp
    return maxOf(sizeDp, LARGE_LAYOUT_DP, PAGE_EDGES_DP + content + pageFootDp(spec.base) + PAGE_SPARE_DP)
}

/** The room a large stat's sparkline gets on a plugin's page, in dp ([pageStatDp]): about what a 4x2 card leaves it. */
private const val PAGE_SPARK_DP = 64

/** The least room a wide stat's sparkline keeps on a plugin's page, in dp ([pageStatDp]). */
private const val WIDE_SPARK_DP = 16

/** What a wide card has over and under its content, in dp: 12 dp each ([CardLayout]). */
private const val WIDE_EDGES_DP = CARD_WIDE_EDGE_DP * 2

/** The room a stat's bar takes, in dp ([StatBar]), with some to spare. */
private const val STAT_BAR_DP = 16

/**
 * Where a stat's target goes ("of 8,000", [WidgetSpec.Stat.target]) and its bar past it. Pure:
 * widths are in dp.
 * - A wide card has the target after the value from [AFTER_FROM_DP] wide. Narrower, it goes under
 *   the label.
 * - A large card has it after the value when the line holds both, [GAP_DP] apart ([fitsAfter]).
 * - Past the target ([over]) the bar is full, with a mark where the target was ([mark]).
 */
internal object StatTarget {
    const val AFTER_FROM_DP = 240f
    const val GAP_DP = 4f

    /** The target as the card writes it: "of 8,000". */
    fun words(target: String): String = "of $target"

    /** Whether a wide card [widthDp] wide has the target after its value. */
    fun afterValue(widthDp: Float): Boolean = widthDp >= AFTER_FROM_DP

    /** Whether the target, [targetDp] wide, fits after a value [valueDp] wide (with its unit) on a line [lineDp] wide. */
    fun fitsAfter(lineDp: Float, valueDp: Float, targetDp: Float): Boolean =
        valueDp + GAP_DP + targetDp <= lineDp

    /** Whether a stat with [target] and [progress] is past its target. Without a target, progress is held at 1 and never is. */
    fun over(target: String?, progress: Float?): Boolean =
        target != null && progress != null && progress > 1f

    /** Where the target is along a full bar past it, from 0 at its start to 1 at its end: 1 / [progress]. */
    fun mark(progress: Float): Float = (1f / progress).coerceIn(0f, 1f)
}

/**
 * The target's words before the label on one line: "of 8,000 · Steps". Either alone is the line;
 * without both there is none. A label alone is drawn as it always is ([cardText]).
 */
@Composable
internal fun targetAndLabel(target: String?, label: String?): AnnotatedString? {
    val styled = label?.let { cardText(it) }
    val words = target?.let(StatTarget::words) ?: return styled
    return if (styled == null) AnnotatedString(words) else AnnotatedString("$words · ") + styled
}

/**
 * Whether a large card's line, [line] wide, holds the [target] after the value and its unit at
 * their full size ([StatTarget.fitsAfter]). The value in [style] grows smaller to fit its room
 * ([BigText]), so it is measured as it would be alone.
 */
@Composable
private fun targetFitsAfter(spec: WidgetSpec.Stat, target: String, style: TextStyle, line: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val small = MaterialTheme.typography.titleMedium
    return remember(spec.value, spec.unit, target, style, small, line, density) {
        fun width(text: String, of: TextStyle): Float = with(density) {
            measurer.measure(text, of, maxLines = 1, softWrap = false).size.width.toDp().value
        }
        // The unit is 2 dp after the value, as the line draws it.
        val value = width(spec.value, style.asValue()) + (spec.unit?.let { width(it, small) + 2f } ?: 0f)
        StatTarget.fitsAfter(line.value, value, width(StatTarget.words(target), small))
    }
}

/**
 * Whether a large stat ([StatBody]) has room for its name over the value ([NameOverLabel]) with its
 * label still whole at its own size. A long label ("Lanthanum · Used in camera lenses and hybrid car
 * batteries") takes the room between the value and the smaller values ([FittedLines]); where the name
 * would make it smaller or cut it, the name gives way, and the label is the card's words.
 * The label's room is the card's [height] less the name, the value's line, the smaller values ([look]:
 * Tonal has them in chips), the bar and the share past a target; its width is [width] less the change
 * beside it. A card with points has its label on one line over them, and the name always fits.
 */
@Composable
private fun statNameFits(spec: WidgetSpec.Stat, after: Boolean, look: WidgetLook, width: Dp, height: Dp): Boolean {
    if (spec.points.size >= 2) return true
    val line = targetAndLabel(spec.target.takeIf { !after }, spec.label) ?: return true
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = type.bodyMedium.lineHeightInEm()
    val changeStyle = type.titleSmall
    val nameDp = 4 + linesDp(type.labelMedium)
    val valueDp = linesDp(valueStyle(WidgetSizes.Box.LARGE))
    // Tonal's chips have 6 dp over and under their words.
    val moreDp = if (spec.more.isEmpty()) 0 else linesDp(type.titleSmallEmphasized, type.labelSmall) + if (look == WidgetLook.TONAL) 12 else 0
    val barDp = if (spec.progress != null) 8 + STAT_BAR_DP else 0
    val shareDp = if (StatTarget.over(spec.target, spec.progress)) 2 + linesDp(type.labelSmall) else 0
    val roomDp = height.value - nameDp - valueDp - moreDp - barDp - shareDp
    val change = spec.trend != null || spec.delta != null
    return remember(line, labelStyle, changeStyle, width, roomDp, change, spec.delta, measurer, density) {
        with(density) {
            val changeDp = if (change) changeDp(spec.delta, changeStyle, measurer) else 0f
            val room = (width.value - changeDp).coerceAtLeast(1f).dp.roundToPx()
            val laid = measurer.measure(line, labelStyle, constraints = Constraints(maxWidth = room))
            // A whole dp to spare: a label that only just fits keeps its name off.
            laid.size.height.toDp().value + 1f <= roomDp
        }
    }
}

/** What a stat's change takes after its label, in dp: its arrow as wide as its type is high, 2 dp, the [delta], and 8 dp before it all. */
private fun Density.changeDp(delta: String?, style: TextStyle, measurer: TextMeasurer): Float =
    8f + style.fontSize.toDp().value + 2f +
        (delta?.let { measurer.measure(it, style.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false).size.width.toDp().value } ?: 0f)

/**
 * The type of a large stat's value with nothing under its label ([StatBody]): as large as the card has room for
 * ([ValueGrowth]), up to display large, so the lower half is not empty. The value keeps its line whole with its unit,
 * the target [after] it and the badge, and leaves the name ([named]) and the [label] their full size in [height].
 */
@Composable
private fun grownValueStyle(spec: WidgetSpec.Stat, label: String?, after: Boolean, named: Boolean, width: Dp, height: Dp): TextStyle {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = valueStyle(WidgetSizes.Box.LARGE)
    val most = type.displayLarge.fontSize
    val small = type.titleMedium
    val pill = type.labelMediumEmphasized
    val changeStyle = type.titleSmall
    val labelStyle = type.bodyMedium.lineHeightInEm()
    val line = targetAndLabel(spec.target.takeIf { !after }, label)
    val nameDp = if (named) 4 + linesDp(type.labelMedium) else 0
    return remember(spec, line, after, nameDp, width, height, base, most, small, pill, changeStyle, labelStyle, measurer, density) {
        with(density) {
            fun wide(text: String, style: TextStyle): Float =
                measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp().value
            val target = spec.target.takeIf { after }
            // What is on the value's line after it: 2 dp and the unit, the target, and the badge in its pill.
            val beside = (spec.unit?.let { 2f + wide(it, small) } ?: 0f) +
                (target?.let { StatTarget.GAP_DP + wide(StatTarget.words(it), small) } ?: 0f) +
                (spec.cardBadge?.let { BADGE_GAP.value + 16f + wide(it, pill) } ?: 0f)
            val change = if (spec.trend != null || spec.delta != null) changeDp(spec.delta, changeStyle, measurer) else 0f
            val room = Constraints(maxWidth = (width.value - change).coerceAtLeast(1f).dp.roundToPx())
            val labelDp = line?.let { measurer.measure(it, labelStyle, constraints = room).size.height.toDp().value } ?: 0f
            val size = ValueGrowth.size(base.fontSize.value, most.value) { sp ->
                val style = base.sized(sp)
                // A whole dp to spare on both, as a text is laid out in whole pixels.
                wide(spec.value, style.asValue()) + beside + 1f <= width.value &&
                    nameDp + style.lineHeight.toDp().value + labelDp + 1f <= height.value
            }
            if (size > base.fontSize.value) base.sized(size) else base
        }
    }
}

/** How large a value gets in a card with room to spare ([grownValueStyle]). Pure, so it is unit tested. */
internal object ValueGrowth {
    /** The room between two sizes, in sp: a value that gets a little longer changes its size a little. */
    const val STEP_SP = 3f

    /** The largest size from [most] down to [base], in steps of [STEP_SP], that [fits]; [base] where none does. */
    fun size(base: Float, most: Float, fits: (Float) -> Boolean): Float =
        generateSequence(most) { it - STEP_SP }.takeWhile { it > base }.firstOrNull(fits) ?: base
}

/**
 * A stat's bar at [progress] in [color] ([LevelBar]). Past its target ([StatTarget.over]) it is
 * full, with a mark 2 dp wide in [mark] (the card's text color) where the target was, and a little
 * of the bar cleared at each side of it so it reads on the bar. Not past it, it is the plain bar.
 */
@Composable
internal fun StatBar(
    spec: WidgetSpec.Stat,
    progress: Float,
    color: Color,
    mark: Color,
    modifier: Modifier = Modifier
) {
    if (!StatTarget.over(spec.target, progress)) {
        LevelBar(progress, spec.moving, color, modifier)
        return
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val at = StatTarget.mark(progress)
    LevelBar(
        progress,
        spec.moving,
        color,
        modifier
            .testTag(TARGET_MARK_TAG)
            // Drawn apart from the card, so the clearing shows the card through the bar.
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val line = TARGET_MARK.toPx()
                val x = size.width * (if (rtl) 1f - at else at)
                drawRect(
                    Color.Black,
                    Offset(x - line * 1.5f, 0f),
                    Size(line * 3f, size.height),
                    blendMode = BlendMode.Clear
                )
                drawRect(mark, Offset(x - line / 2, 0f), Size(line, size.height))
            }
    )
}

/** The width of the mark on a stat's bar where its target was ([StatBar]). */
private val TARGET_MARK = 2.dp

/** The tag of a stat's bar past its target: it has the mark. */
internal const val TARGET_MARK_TAG = "stat-target-mark"

/**
 * Under a large card's bar past its target ([StatTarget.over]), at its end in [color], the share
 * of the target reached: "112%" ([WidgetWords.share]). It says nothing good or bad. Nothing when
 * the bar is not past it.
 */
@Composable
internal fun TargetShare(spec: WidgetSpec.Stat, color: Color) {
    val progress = spec.progress ?: return
    if (!StatTarget.over(spec.target, progress)) return
    Text(
        WidgetWords.share(progress),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        textAlign = TextAlign.End,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
    )
}

/**
 * A stat's change in [color]: a drawn arrow for up or down (a text arrow for flat), then the
 * delta in bold. The arrow is as tall as the text. With [ground] (what the change is drawn on), the
 * color is taken just far enough to read there as small text ([smallInk]).
 */
@Composable
internal fun ChangeText(
    trend: String?,
    delta: String?,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    ground: Color? = null
) {
    val ink = ground?.let { smallInk(color, it) } ?: color
    val drawn = when (trend) {
        "up" -> R.drawable.ic_arrow_up
        "down" -> R.drawable.ic_arrow_down
        else -> null
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (drawn != null) Icon(
            painterResource(drawn),
            null,
            tint = ink,
            modifier = Modifier.size(with(LocalDensity.current) { style.fontSize.toDp() })
        )
        else WidgetWords.arrow(trend)?.let { Text(it, style = style, color = ink, maxLines = 1) }
        delta?.let {
            Text(
                it,
                style = style.copy(fontWeight = FontWeight.Bold),
                color = ink,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
    }
}

/**
 * A smaller value and its label on one line, a space between them: "62% humidity", "31° 15:00".
 * A label is never a unit ([WidgetWords.joined]): a label that starts with a digit (an hour) still
 * gets its space.
 */
internal fun smallLine(small: WidgetSpec.Small): String =
    listOfNotNull(small.value, small.label).joinToString(" ")

/**
 * The color of a big value drawn as ink in a card's [color] on [ground] (the card's own surface):
 * [color] as it is where it reads there at 3:1 ([INK_MIN]), else the same hue moved toward white or
 * black just far enough ([inkOn]). A color a person chooses, or a theme's dim role such as Rosé
 * Pine's good, keeps its hue and still reads. Only for a value as text: fills, bars, rings and
 * shapes are areas and keep the theme's color. Bold's and Poster's values, Bold's chart, and Bold's
 * score, sky and day countdowns use it; so do the Next look's check and the Stack look's +, icons
 * in the role's color on its container.
 */
internal fun valueInk(color: Color, ground: Color): Color = inkOn(ground, color, color)

/**
 * The color of small words in a card's [color] on [ground]: [color] where it reads there at 4.5:1
 * ([TEXT_MIN]), else the same hue darker (or lighter on a dark card) just far enough ([inkOn]). A
 * stat's change, an agenda's day headings and Bold's list title use it.
 */
internal fun smallInk(color: Color, ground: Color): Color = inkOn(ground, color, color, TEXT_MIN)

/**
 * One of a stat's smaller values, over its label in [muted]. With [centered], both are centered.
 * - The label starts with a capital here, on a line of its own. Where a look writes it after the
 *   value on one line ("62% humidity"), it keeps the script's case.
 * - It has one line, or up to [lines] in a narrow card ([NarrowText]).
 */
@Composable
internal fun SmallValue(
    small: WidgetSpec.Small,
    muted: Color,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    lines: Int = 1
) {
    Column(
        modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(
            small.value,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        small.label?.let {
            if (lines > 1) NarrowText(
                AnnotatedString(StyledText.capitalized(it)),
                MaterialTheme.typography.labelSmall,
                muted,
                lines,
                textAlign = if (centered) TextAlign.Center else TextAlign.Unspecified
            ) else Text(
                StyledText.capitalized(it),
                style = MaterialTheme.typography.labelSmall,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
