// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

// ---- stat ------------------------------------------------------------------------------------

/**
 * The most lines a large card's label takes in Bold and Shape, where the value shares the room with
 * it: a 60-character label fits them in a 2x2 card, and the value keeps most of the card.
 */
private const val LARGE_LABEL_LINES = 3

/** `stat` in Bold, Split, Shape or Poster ([StatBody] draws Plain and Tonal). */
@Composable
internal fun StatLook(spec: WidgetSpec.Stat, box: WidgetSizes.Box, look: WidgetLook) {
    when {
        look == WidgetLook.POSTER -> PosterStat(spec, box)
        look == WidgetLook.BOLD -> NarrowOr(box, narrow = { NarrowStat(spec, look, maxHeight) }) { BoldStat(spec, box) }
        look == WidgetLook.SPLIT -> NarrowOr(box, narrow = { NarrowSplitStat(spec, maxHeight) }) { SplitStat(spec, box) }
        LocalCardShaped.current -> ShapedStat(spec, box)
        else -> NarrowOr(box, tall = true, narrow = { NarrowShapeStat(spec, maxHeight) }) { ShapeBesideStat(spec, box) }
    }
}

/**
 * Split's stat in a tall, narrow card: the first tile has what [NarrowStat] draws, and under it is a
 * tile for each smaller value, as many as leave the first one its words.
 */
@Composable
private fun NarrowSplitStat(spec: WidgetSpec.Stat, height: Dp) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SPLIT, roleColor(spec.base))
    val gap = SplitCorners.GAP
    val small = (linesDp(type.titleSmallEmphasized, type.labelSmall) + 14).dp
    val least = (linesDp(type.labelMedium, valueStyle(WidgetSizes.Box.LARGE), type.titleMedium, type.bodySmall) + 32).dp
    val more = spec.more.take(((height - least) / (small + gap)).toInt().coerceIn(0, 3))
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Tile(
            SplitCorners.inColumn(0, more.size + 1),
            c.tile,
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            NarrowStat(
                spec, WidgetLook.SPLIT, height,
                Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                more = emptyList(),
                side = 10.dp,
                down = 12.dp
            )
        }
        more.forEachIndexed { i, value ->
            key(i) {
                Tile(
                    SplitCorners.inColumn(i + 1, more.size + 1),
                    c.tile,
                    Modifier
                        .fillMaxWidth()
                        .height(small)
                ) {
                    SmallValue(
                        value,
                        c.muted,
                        Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 6.dp),
                        centered = true
                    )
                }
            }
        }
    }
}

/**
 * Shape's stat in a card much taller than wide: the value in the shape, and under it the label, the
 * name, the change, the bar and the smaller values. A unit that is a word ("visits") goes under the
 * shape, first; a sign ("%", "°C") stays with the value.
 */
@Composable
private fun NarrowShapeStat(spec: WidgetSpec.Stat, height: Dp) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val lines = narrowLines(height)
    val whole = WidgetWords.joined(spec.value, spec.unit)
    val word = spec.unit?.takeIf { whole != spec.value + it }
    BesideShape(cardShape(), c.shapeFill, tall = true, inShape = { side ->
        RollingBigText(
            if (word != null) spec.value else whole,
            shapeValueStyle(side),
            Modifier.padding(horizontal = side / 7)
        )
    }) {
        NarrowStack {
            word?.let { NarrowText(AnnotatedString(it), type.titleMedium, c.muted, 2) }
            labelAndTarget(spec.label, spec.target)?.let { NarrowText(it, type.labelLargeEmphasized, c.content, lines) }
            LocalUntitled.current?.let { NarrowText(AnnotatedString(it), type.bodySmall, c.muted, 2) }
            if (spec.trend != null || spec.delta != null) ChangeText(spec.trend, spec.delta, role, type.labelLarge)
            spec.progress?.let { StatBar(spec, it, role, c.content) }
            TargetShare(spec, c.muted)
            spec.more.forEachIndexed { i, small -> key(i) { SmallValue(small, c.muted, lines = 2) } }
        }
    }
}

/**
 * Bold's stat: the title small at the top with the icon on a cookie at its end, the value as big as
 * it fits in the role's color, and the label in bold under it, with the change or the smaller
 * values ("28° · 19°") at the end of that line. With `points`, a wide or large card has them as a
 * line under all of that, in the card's text color, so it stays apart from the value ([Sparkline]).
 * - A target is on the label's line: "of 8,000 · Steps". Past it the bar has its mark ([StatBar]),
 *   and a large card writes the share under it ([TargetShare]).
 * - A badge is at the top end, before the icon's cookie; a wide card has it at the top of its end
 *   column, over the label.
 * - A small card has neither.
 * - A large card's long label wraps, up to [LARGE_LABEL_LINES] lines, smaller to fit ([FittedLines]).
 */
@Composable
private fun BoldStat(spec: WidgetSpec.Stat, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.BOLD, role)
    // The value in the role's hue, moved just far enough to read on the card ([valueInk]).
    val ink = valueInk(role, c.card)
    val title = LocalUntitled.current
    val hasChange = spec.trend != null || spec.delta != null
    val spark = spec.points.size >= 2
    val badge = spec.cardBadge
    val target = spec.target
    val end: @Composable () -> Unit = {
        if (hasChange) ChangeText(spec.trend, spec.delta, role, type.labelLarge, ground = c.card)
        else SmallsLine(spec.more.map { it.value }, type.labelMedium, c.muted)
    }
    when (box) {
        WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.Top) {
                if (badge != null) BadgedLine(
                    badge, role, Modifier
                        .weight(1f)
                        .padding(top = 4.dp, end = 6.dp)
                ) { SmallTitle(title, c.content) }
                else SmallTitle(
                    title, c.content, Modifier
                        .weight(1f)
                        .padding(top = 4.dp)
                )
                spec.base.icon?.let { IconCookie(it, role, 40.dp) }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.BottomStart
            ) { BoldValue(spec.value, spec.unit, 88.sp, ink, rolls = true) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The label takes all the room the change leaves: a spacer beside it would take half of it.
                // A long one takes up to three lines, smaller to fit, and the value gets smaller for them.
                val label = targetAndLabel(target, spec.label)
                if (label != null) FittedLines(
                    label,
                    type.titleSmallEmphasized,
                    c.content,
                    Modifier.weight(1f),
                    maxLines = LARGE_LABEL_LINES
                )
                else Spacer(Modifier.weight(1f))
                Box(Modifier.padding(start = 8.dp)) { end() }
            }
            spec.progress?.let { StatBar(spec, it, role, c.content, Modifier.padding(top = 8.dp)) }
            TargetShare(spec, c.muted)
            if (spark) Sparkline(
                spec.points,
                c.content,
                c.card,
                Modifier
                    .weight(0.7f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                side = SPARK_SIDE,
                down = SPARK_DOWN_LARGE
            )
        }

        WidgetSizes.Box.WIDE -> Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    SmallTitle(title, c.content)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomStart
                    ) { BoldValue(spec.value, spec.unit, 64.sp, ink, rolls = true) }
                }
                // The label's column takes at most about two fifths of the width: the value is the main thing.
                // On a low card, or at a large font size, the smaller values go first, and the label gives a line to the change.
                WholeLines(
                    Modifier
                        .padding(start = 12.dp)
                        .weight(0.7f, fill = false),
                    alignment = Alignment.End,
                    keepsLast = hasChange
                ) {
                    badge?.let { CardBadge(it, role, Modifier.padding(bottom = 2.dp)) }
                    // Smaller before a word is broken ("Thunderstorm") or a line is cut. Under a badge, one line: the column
                    // keeps to the card's height.
                    targetAndLabel(target, spec.label)?.let {
                        if (!cardLayouts) Text(
                            it,
                            style = type.labelLargeEmphasized,
                            color = c.content,
                            maxLines = if (badge != null) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End
                        )
                        else if (badge != null) FittedLines(it, type.labelLargeEmphasized, c.content, maxLines = 1, textAlign = TextAlign.End)
                        else NarrowText(it, type.labelLargeEmphasized, c.content, lines = 2, textAlign = TextAlign.End)
                    }
                    end()
                }
            }
            spec.progress?.let { StatBar(spec, it, role, c.content, Modifier.padding(top = 4.dp)) }
            // The line takes about a third of a 1-row card, under the value.
            if (spark) Sparkline(
                spec.points,
                c.content,
                c.card,
                Modifier
                    .weight(0.45f)
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                side = SPARK_SIDE,
                down = SPARK_DOWN_WIDE
            )
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val shown = WidgetWords.joined(spec.value, spec.unit)
                RollingText(shown) { roll, laid -> BoldText(shown, 48.sp, ink, roll, laid) }
            }
            spec.label?.let {
                Text(
                    cardText(it),
                    style = type.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Split's stat: a big tile with the title, the icon, the value and the label, over a row of small
 * tiles, one for each smaller value (three at most). A 1-row card has the smaller values beside
 * the value, as many as fit; a small one has the label in a tile under the value.
 * With `points`, the big tile has them as a line under the value, from edge to edge of the tile
 * ([Sparkline]). In a 1-row card the line takes the label's place, as a bar does.
 * - A target is in the big tile under the value: "of 8,000 · Steps", or "of 8,000" alone where a
 *   bar or the line takes the label's place. Past it the bar has its mark ([StatBar]), and a large
 *   card writes the share under it ([TargetShare]).
 * - A badge is at the top end of the big tile, before the icon ([TitleAndIcon]).
 * - A small card has neither.
 */
@Composable
private fun SplitStat(spec: WidgetSpec.Stat, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SPLIT, role)
    val title = LocalUntitled.current
    val gap = SplitCorners.GAP
    val hasChange = spec.trend != null || spec.delta != null
    val spark = spec.points.size >= 2
    val badge = spec.cardBadge
    val target = spec.target
    val value: @Composable (TextStyle) -> Unit = { style ->
        Row {
            RollingBigText(
                spec.value, style, Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline()
            )
            spec.unit?.let {
                Text(
                    it,
                    style = type.titleMedium,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .alignByBaseline()
                )
            }
            if (hasChange) ChangeText(
                spec.trend,
                spec.delta,
                role,
                type.labelLarge,
                Modifier
                    .padding(start = 8.dp)
                    .alignByBaseline()
            )
        }
    }
    when (box) {
        WidgetSizes.Box.LARGE -> {
            val more = spec.more.take(3)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                Tile(
                    SplitCorners.inColumn(0, if (more.isEmpty()) 1 else 2),
                    c.tile,
                    Modifier
                        .fillMaxWidth()
                        .weight(1.9f)
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        TitleAndIcon(title, spec.base.icon, c.content, role, badge)
                        // With a line, the value goes up under the title and the line takes the room under it.
                        if (!spark) Spacer(Modifier.weight(1f))
                        value(type.displaySmall.copy(fontSize = 44.sp))
                        // A long label takes a second line, as the other looks give it.
                        targetAndLabel(target, spec.label)?.let {
                            val under = Modifier.padding(top = 4.dp)
                            if (cardLayouts) FittedLines(it, type.bodySmall, c.muted, under, maxLines = if (spark) 1 else 2)
                            else Text(it, style = type.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = under)
                        }
                        spec.progress?.let {
                            StatBar(
                                spec,
                                it,
                                role,
                                c.content,
                                Modifier.padding(top = 6.dp)
                            )
                        }
                        TargetShare(spec, c.muted)
                        // The tile's room around its content is 16 dp at the sides and 12 dp under it.
                        if (spark) Sparkline(
                            spec.points,
                            role,
                            c.tile,
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            side = 16.dp,
                            down = 12.dp
                        )
                    }
                }
                if (more.isNotEmpty()) Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    more.forEachIndexed { i, small ->
                        key(i) {
                            Tile(
                                SplitCorners.tile(topStart = false, topEnd = false, bottomEnd = i == more.lastIndex, bottomStart = i == 0),
                                c.tile,
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                SmallValue(
                                    small,
                                    c.muted,
                                    Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = 4.dp),
                                    centered = true
                                )
                            }
                        }
                    }
                }
            }
        }

        WidgetSizes.Box.WIDE -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit =
                ((maxWidth - 112.dp) / (64.dp + gap)).toInt().coerceIn(0, minOf(3, spec.more.size))
            val more = spec.more.take(fit)
            val count = more.size + 1
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Tile(
                    SplitCorners.inRow(0, count), c.tile, Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        TitleAndIcon(title, spec.base.icon, c.content, role, badge)
                        val progress = spec.progress
                        // The target under the value: with the label where it shows, else alone.
                        val under: @Composable () -> Unit = {
                            if (target != null) targetAndLabel(target, spec.label.takeIf { progress == null && !spark })?.let {
                                Text(
                                    it,
                                    style = type.bodySmall,
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        // Without a bar, the line takes the label's place, under the value. The tile's room is 14 dp at the sides, 8 dp under.
                        if (spark && progress == null) {
                            value(type.headlineSmall)
                            under()
                            Sparkline(
                                spec.points,
                                role,
                                c.tile,
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                side = 14.dp,
                                down = 8.dp
                            )
                        } else {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart
                            ) { value(type.headlineSmall) }
                            under()
                        }
                        if (progress != null) StatBar(spec, progress, role, c.content)
                        else if (!spark && target == null) spec.label?.let {
                            Text(
                                cardText(it),
                                style = type.bodySmall,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                more.forEachIndexed { i, small ->
                    key(i) {
                        Tile(
                            SplitCorners.inRow(i + 1, count),
                            c.tile,
                            Modifier
                                .width(64.dp)
                                .fillMaxHeight()
                        ) {
                            SmallValue(
                                small,
                                c.muted,
                                Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 4.dp),
                                centered = true
                            )
                        }
                    }
                }
            }
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            val label = spec.label
            Tile(
                SplitCorners.inColumn(0, if (label != null) 2 else 1),
                c.tile,
                Modifier
                    .fillMaxWidth()
                    .weight(1.6f)
            ) {
                RollingBigText(
                    WidgetWords.joined(spec.value, spec.unit),
                    type.titleLarge,
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 8.dp)
                )
            }
            if (label != null) Tile(
                SplitCorners.inColumn(1, 2),
                c.tile,
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Text(
                    cardText(label),
                    style = type.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 8.dp)
                )
            }
        }
    }
}

/** A stat's label with its [target] after it: "Steps of 8,000". Shape writes the card's name after this ([DetailAndName]). */
@Composable
private fun labelAndTarget(label: String?, target: String? = null): AnnotatedString? {
    val words = target?.let(StatTarget::words)
    return label?.let { cardText(it) }.let {
        when {
            words == null -> it
            it == null -> AnnotatedString(words)
            else -> it + AnnotatedString(" $words")
        }
    }
}

/**
 * A stat's smaller values on one line, joined with " · ": as many as fit whole, from the first ([SmallsFit]).
 * None is cut ("62% · 9…"); only the first is, where even it alone is too long. Bold's end column, and Shape beside its shape.
 * Without [cardLayouts], the whole line, cut at its end.
 */
@Composable
private fun SmallsLine(parts: List<String>, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    if (parts.isEmpty()) return
    if (!cardLayouts) return Text(parts.joinToString(DotJoin.DOT), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val words = remember(parts, style, room, measurer) {
            SmallsFit.line(parts) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room }
        }
        Text(words, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Which of a stat's smaller values are on one line ([SmallsLine]). Pure, so it is unit tested. */
internal object SmallsFit {
    /** As many of [parts], from the first, as [fits] says fit on a line together; the first alone where none does. */
    fun line(parts: List<String>, fits: (String) -> Boolean): String =
        (parts.size downTo 1).firstNotNullOfOrNull { n -> parts.take(n).joinToString(DotJoin.DOT).takeIf(fits) }
            ?: parts.firstOrNull().orEmpty()
}

/**
 * Where Shape's line of a detail and a name breaks ([DetailAndName]): "Sunny · Tokyo" on one line
 * where that [fits], else the detail over the name, so no line starts or ends at the dot and the
 * name is never cut for the detail. Either alone is the one line. Pure, so it is unit tested.
 */
internal object DotJoin {
    const val DOT = " · "

    fun lines(detail: AnnotatedString?, name: String?, fits: (AnnotatedString) -> Boolean): List<AnnotatedString> {
        if (detail == null) return listOfNotNull(name?.let(::AnnotatedString))
        if (name == null) return listOf(detail)
        val joined = detail + AnnotatedString("$DOT$name")
        return if (fits(joined)) listOf(joined) else listOf(detail, AnnotatedString(name))
    }
}

/**
 * Shape's line of a [detail] and a [name] (a stat's label and the card's name, a countdown's label
 * and its moment): joined with " · " where both fit on one line, else the detail over the name
 * ([DotJoin]). It takes [maxLines] at the most, and two where it stacks: the name keeps one line,
 * the detail the rest. With [fitted] they get smaller to fit their lines ([FittedLines]), the name with [cardLayouts] only. The
 * Shape look's stat, wide and in a cookie, and its wide countdown.
 */
@Composable
internal fun DetailAndName(
    detail: AnnotatedString?,
    name: String?,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    fitted: Boolean = false,
    textAlign: TextAlign = TextAlign.Unspecified,
) {
    val part: @Composable (AnnotatedString, Int, Boolean) -> Unit = { text, lines, fit ->
        if (fit) FittedLines(text, style, color, maxLines = lines, textAlign = textAlign)
        else Text(
            text,
            style = style,
            color = color,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign
        )
    }
    if (detail == null || name == null) {
        val only = DotJoin.lines(detail, name) { true }.firstOrNull() ?: return
        Box(modifier) { part(only, maxLines, fitted) }
        return
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val lines = remember(detail, name, style, room, measurer) {
            DotJoin.lines(detail, name) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room }
        }
        Column(
            horizontalAlignment = if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start
        ) {
            if (lines.size == 1) part(lines[0], 1, false)
            else {
                part(lines[0], (maxLines - 1).coerceAtLeast(1), fitted)
                part(lines[1], 1, fitted && cardLayouts)
            }
        }
    }
}

/**
 * Shape's stat in a card that is a cookie: the icon, the value, and "Sunny · Tokyo", with a target
 * after the label ("Steps of 8,000 · Tokyo"); where that is too long for one line, the label over
 * the name ([DetailAndName]). A small card has the value and the label. It has no badge: the card
 * is one shape.
 */
@Composable
private fun ShapedStat(spec: WidgetSpec.Stat, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val small = box == WidgetSizes.Box.SMALL
    val detail = labelAndTarget(spec.label, spec.target.takeIf { !small })
    val name = LocalUntitled.current.takeIf { !small }
    ShapeLines {
        if (!small) spec.base.icon?.let { WidgetIconText(it, type.titleMedium, role, size = 22.dp) }
        RollingBigText(
            WidgetWords.joined(spec.value, spec.unit),
            if (small) type.titleLarge else type.displayMedium.copy(fontSize = 46.sp)
        )
        val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
        // In a large shape a long line takes the room left under the value, smaller to fit.
        DetailAndName(
            detail,
            name,
            type.labelMedium,
            ink,
            maxLines = if (small) 1 else LARGE_LABEL_LINES,
            fitted = !small,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Shape's stat in a wide card: the value in a cookie (or the shape chosen for the card, [cardShape]),
 * and beside it "Sunny · Tokyo" over the smaller values; where that is too long for one line, the
 * label over the name ([DetailAndName]). A target follows the label ("Steps of 8,000 · Tokyo"); past
 * it the bar has its mark ([StatBar]), and a large card writes the share under it ([TargetShare]).
 * Shape has no badge.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeBesideStat(spec: WidgetSpec.Stat, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val detail = labelAndTarget(spec.label, spec.target)
    val name = LocalUntitled.current
    val more = spec.more.map(::smallLine)
    val large = box == WidgetSizes.Box.LARGE
    BesideShape(cardShape(), c.shapeFill, inShape = { side ->
        RollingBigText(
            WidgetWords.joined(spec.value, spec.unit),
            shapeValueStyle(side),
            Modifier.padding(horizontal = side / 7)
        )
    }) {
        val lines: @Composable () -> Unit = {
            // A long line gets smaller to fit, on a wide card with the card layouts. A large card's wraps too.
            DetailAndName(
                detail,
                name,
                type.titleSmallEmphasized,
                c.content,
                maxLines = when {
                    large -> LARGE_LABEL_LINES
                    more.isEmpty() -> 2
                    else -> 1
                },
                fitted = large || cardLayouts
            )
            if (large && more.isNotEmpty()) Text(
                more.joinToString(" · "),
                style = type.bodySmall,
                color = c.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            ) else SmallsLine(more, type.bodySmall, c.muted, Modifier.padding(top = 3.dp))
            if (spec.trend != null || spec.delta != null) ChangeText(
                spec.trend,
                spec.delta,
                role,
                type.labelLarge,
                Modifier.padding(top = 4.dp)
            )
            spec.progress?.let { StatBar(spec, it, role, c.content, Modifier.padding(top = 6.dp)) }
        }
        if (large) {
            lines()
            TargetShare(spec, c.muted)
        } else WholeLines(content = lines)
    }
}

/** The card's [icon] in its [role] color on a cookie of the role's container, [side] across: Bold's badge. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IconCookie(icon: String, role: Color, side: Dp) {
    ShapedBox(MaterialShapes.Cookie12Sided, roleContainer(role), side) {
        WidgetIconText(
            icon,
            MaterialTheme.typography.titleMedium,
            role,
            size = side / 2
        )
    }
}
