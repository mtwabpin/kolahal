// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge
import java.time.ZoneId

// ---- countdown -------------------------------------------------------------------------------

/**
 * `countdown` in Bold, Split, Shape or Poster ([CountdownBody] draws Plain and Tonal, and does the ticking).
 * Shape and Poster have no badge.
 * - [count] is the time left, read only where it is drawn, so a tick draws the number again and no more.
 * - [bar] is how much of the wait is over, in steps, or null without a start.
 * - [moment] is the moment in words ("20 Dec", or "17:25" on the day), [ends] the start and the
 *   moment under a bar.
 * - [now] is the time in seconds, for Split's hours and minutes.
 */
@Composable
internal fun CountdownLook(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    look: WidgetLook,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    ends: Pair<String, String>?,
    now: LongState
) {
    when {
        look == WidgetLook.POSTER -> PosterCountdown(spec, box, count, moment)
        look == WidgetLook.BOLD -> NarrowOr(
            box,
            narrow = { NarrowCountdown(spec, count, bar, moment, ends = null) }
        ) { BoldCountdown(spec, box, count, bar, moment) }

        look == WidgetLook.SPLIT -> NarrowOr(
            box,
            narrow = { NarrowSplitCountdown(spec, count, bar, moment, now, maxHeight) }
        ) { SplitCountdown(spec, box, count, bar, moment, now) }

        LocalCardShaped.current -> ShapedCountdown(spec, box, count, bar)
        else -> TallOr(
            box,
            narrow = { NarrowShapeCountdown(spec, count, bar, moment, ends) }
        ) { ShapeBesideCountdown(spec, count, bar, moment, ends) }
    }
}

// ---- a tall, narrow card ------------------------------------------------------------------------

/**
 * A countdown in a tall, narrow card, in Plain, Tonal and Bold: the unit under the number, and the
 * label over the bar.
 * - Bold has its title and the [moment] at the top and the number at the foot. So has one that counts up.
 * - The others have the number at the top, and the bar with its [ends] at the foot.
 */
@Composable
internal fun NarrowCountdown(
    spec: WidgetSpec.Countdown,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    ends: Pair<String, String>?
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val bold = LocalWidgetLook.current == WidgetLook.BOLD
    val c = lookColors(role = role)
    val title = LocalUntitled.current
    // With no label the card's name says what the wait is for, and is under the number.
    val words = spec.label ?: title.takeIf { !bold && !spec.up }
    NarrowParts {
        if (bold) MomentTitle(title, moment, c)
        else if (spec.up || namedOverLabel(spec.label)) NarrowTop(spec.base.icon.takeIf { spec.up }, role, rank = 3)
        NarrowBadge(spec.cardBadge, role, rank = 7)
        if (bold || spec.up) NarrowSpace()
        CountParts(count, bold, if (bold) role else c.content, if (bold) c.content else c.muted)
        words?.let { StackWords(it, if (bold) type.bodySmall else type.bodyMedium, c.muted, rank = 1, lines = 3) }
        if (!bold && !spec.up) NarrowSpace()
        bar?.let { LevelBar(it, moving = false, role, Modifier.narrowPart(5, 10.dp), wavy = true) }
        ends?.let { BarEnds(it, type.bodySmall, c.muted, Modifier.narrowPart(6, (linesDp(type.bodySmall) * 2).dp)) }
    }
}

/** The top of a narrow countdown in a look with a small title: the title, on two lines, over the [moment]. */
@Composable
internal fun MomentTitle(title: String?, moment: String?, c: LookColors) {
    val style = MaterialTheme.typography.labelMedium
    title?.let { StackWords(it, style.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), c.content, rank = 2) }
    moment?.let { StackWords(it, style, c.muted, rank = 4, keeps = 2) }
}

/** The time left in a [NarrowParts], its unit under it. Only this is drawn again at a tick. */
@Composable
private fun CountParts(count: State<WidgetWords.Count>, bold: Boolean, color: Color, unitColor: Color) =
    CountParts(count.value, bold, color, unitColor)

/** A number and its unit in a [NarrowParts], one under the other. Both always stay. */
@Composable
internal fun CountParts(count: WidgetWords.Count, bold: Boolean, color: Color, unitColor: Color) {
    val type = MaterialTheme.typography
    val room = LocalNarrowRoom.current
    val value = StyledText.capitalized(count.value)
    val unitStyle = if (bold) type.titleSmall.copy(fontWeight = FontWeight.ExtraBold) else type.titleSmall
    // A low card has a smaller number, so its line is whole.
    val largest = when {
        bold -> boldValueStyle(if (narrowLong(room.height)) 64.sp else 48.sp)
        linesDp(type.displayMedium, unitStyle) <= room.height.value * 0.75f -> type.displayMedium.asValue()
        linesDp(type.headlineMedium, unitStyle) <= room.height.value -> type.headlineMedium.asValue()
        else -> type.titleLarge.asValue()
    }
    // The size that fits the width, so the number has its line's height and no more. The digits all count as 0: a tick keeps it.
    val style = fitWords(steadyWord(value), largest, room.width.value)
    val line = if (bold) (linesDp(style) * 4 + 4) / 5 else linesDp(style)
    Box(Modifier.narrowPart(0, line.dp)) {
        if (bold) BoldText(value, style.fontSize, color) else BigText(value, style, color = color)
    }
    count.unit?.let { StackWords(it, unitStyle, unitColor, rank = 0) }
}

/** [value] as one word with each digit as 0: its width is the same at each tick. */
internal fun steadyWord(value: String): String =
    value.map { if (it.isDigit() || it == ' ' || it == '-') '0' else it }.joinToString("")

/**
 * Shape's countdown in a tall card: the number and its unit in a sun at the top, and under it the
 * title, the bar with its [ends], or the label and the [moment]. A time too long for the sun
 * ("03:24:43") is under it whole, and the sun has the card's icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NarrowShapeCountdown(
    spec: WidgetSpec.Countdown,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    ends: Pair<String, String>?
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val smallest = type.labelMedium.asValue().copy(fontSize = 12.sp)
    // The time with its digits as 0: a tick changes it only where the time gets shorter or longer.
    val word by remember(count) { derivedStateOf { steadyWord(StyledText.capitalized(count.value.value)) } }
    val wide = remember(word, smallest, measurer, density) {
        with(density) { measurer.measure(word, smallest, maxLines = 1, softWrap = false).size.width.toDp() }
    }
    NarrowParts {
        val extra = cardInset()
        val side = LocalNarrowRoom.current.let { minOf(it.width, it.height / 2) }
        val inside = wide <= side * (2 / 3f - 2 * extra)
        NarrowShape(MaterialShapes.Sunny, c.shapeFill) {
            if (inside) CountWords(
                count,
                shapeValueStyle(it, 0.3f),
                type.labelSmallEmphasized,
                c.content,
                stacked = true,
                modifier = Modifier.padding(horizontal = it / 6)
            )
            else WidgetIconText(spec.base.icon ?: "timer", type.titleMedium, role, it * 0.4f)
        }
        if (!inside) CountParts(count, bold = false, c.content, c.muted)
        LocalUntitled.current?.let {
            StackWords(it, type.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), c.content, rank = 1, lines = 3, keeps = 2)
        }
        if (bar != null) {
            LevelBar(bar, moving = false, role, Modifier.narrowPart(2, 10.dp), wavy = true)
            ends?.let { BarEnds(it, type.bodySmall, c.muted, Modifier.narrowPart(3, (linesDp(type.bodySmall) * 2).dp)) }
        } else {
            spec.label?.let { StackWords(it, type.bodySmall, c.muted, rank = 2, lines = 3) }
            moment?.let { StackWords(it, type.bodySmall, c.muted, rank = 3) }
        }
    }
}

/**
 * Under a bar, its start and its end ([ends]): on one line, or the end under the start where they don't fit beside each
 * other. Without [stacks] the end alone is there then, at the bar's end.
 */
@Composable
private fun BarEnds(ends: Pair<String, String>, style: TextStyle, color: Color, modifier: Modifier = Modifier, stacks: Boolean = true) {
    Layout(
        content = {
            Text(ends.first, style = style, color = color, maxLines = 1)
            Text(ends.second, style = style, color = color, maxLines = 1)
        },
        modifier = modifier
    ) { texts, constraints ->
        val (start, end) = texts.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val beside = start.width + 8.dp.roundToPx() + end.width <= width
        val under = stacks && !beside
        layout(width, if (under) start.height + end.height else maxOf(start.height, end.height)) {
            if (beside || under) start.placeRelative(0, 0)
            end.placeRelative(width - end.width, if (under) start.height else 0)
        }
    }
}

/**
 * Split's countdown in a tall, narrow card, [height] tall: the title, the time left and the bar in
 * the first tile, and under it a tile as wide as the card for the hours and one for the minutes, or
 * for the [moment]. A short card has the first of them alone.
 */
@Composable
private fun NarrowSplitCountdown(
    spec: WidgetSpec.Countdown,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    now: LongState,
    height: Dp
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SPLIT, role)
    val exact = rememberTimeLeft(spec, count, now)
    val all by rememberTimeParts(spec, exact, moment, now, narrow = cardLayouts)
    val tile = (linesDp(type.titleLarge, type.labelSmall) + 14).dp
    // The first tile keeps 110 dp.
    val parts = all.take(((height - 110.dp) / (tile + SplitCorners.GAP)).toInt().coerceAtLeast(0))
    val tiles = parts.size + 1
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(SplitCorners.GAP)) {
        Tile(SplitCorners.inColumn(0, tiles), c.tile, Modifier.fillMaxWidth().weight(1f)) {
            NarrowParts(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                MomentTitle(LocalUntitled.current, null, c)
                NarrowBadge(spec.cardBadge, role, rank = 7)
                NarrowSpace()
                CountParts(if (parts.isEmpty()) count else exact, bold = false, c.content, c.content)
                spec.label?.let { StackWords(it, type.bodySmall, c.muted, rank = 3, lines = 3) }
                bar?.let { LevelBar(it, moving = false, role, Modifier.narrowPart(5, 10.dp), wavy = true) }
            }
        }
        parts.forEachIndexed { i, (value, caption) ->
            key(i) {
                Tile(SplitCorners.inColumn(i + 1, tiles), c.tile, Modifier.fillMaxWidth().height(tile)) {
                    Column(
                        Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BigText(value, type.titleLarge)
                        // Without the card layouts it is the label, which the first tile has.
                        if (caption.isNotEmpty() && (cardLayouts || caption != spec.label)) OneLine(caption, type.labelSmall, c.muted)
                    }
                }
            }
        }
    }
}

/** The time left for a card with the hours beside its days: whole days of 24 hours, where [count] has those on the calendar. */
@Composable
private fun rememberTimeLeft(spec: WidgetSpec.Countdown, count: State<WidgetWords.Count>, now: LongState): State<WidgetWords.Count> =
    remember(spec, count) {
        derivedStateOf {
            if (spec.up) count.value
            else WidgetWords.countdown(spec.to, now.longValue, spec.style, spec.reached, ZoneId.systemDefault(), calendar = false)
        }
    }

/**
 * What Split has in its small tiles, each a value and its words. With days left: the hours and the
 * minutes after them, which change with the minute. Else the [moment] and the label, which [cardLayouts] leave
 * out where it names the same day ([CountdownMoment]). With [narrow] tiles the moment's year is under its day.
 */
@Composable
private fun rememberTimeParts(
    spec: WidgetSpec.Countdown,
    count: State<WidgetWords.Count>,
    moment: String?,
    now: LongState,
    narrow: Boolean = false
): State<List<Pair<String, String>>> = remember(spec.to, count, moment, spec.label, narrow) {
    derivedStateOf {
        if (count.value.unit?.startsWith("day") == true) {
            val left = kotlin.math.abs(spec.to - now.longValue)
            listOf(
                "%02d".format((left % 86_400) / 3_600) to "Hours",
                "%02d".format((left % 3_600) / 60) to "Minutes"
            )
        } else {
            listOfNotNull(moment?.let {
                if (narrow) CountdownMoment.short(it, null).let { short -> short.day to short.under.orEmpty() }
                else it to spec.label.takeUnless { label -> cardLayouts && CountdownMoment.said(label, it) }.orEmpty()
            })
        }
    }
}

/** The time left in Bold's type, [size] at most, in [color], its unit smaller after it. Only this is drawn again at a tick. */
@Composable
private fun BoldCount(count: State<WidgetWords.Count>, size: TextUnit, color: Color) {
    val left = count.value
    BoldValue(StyledText.capitalized(left.value), left.unit, size, color)
}

/** The time left as a value in [style], its unit in [unitStyle] after it, or under it when [stacked]. Only this is drawn again at a tick. */
@Composable
private fun CountWords(
    count: State<WidgetWords.Count>,
    style: TextStyle,
    unitStyle: TextStyle,
    unitColor: Color,
    modifier: Modifier = Modifier,
    stacked: Boolean = false
) {
    val left = count.value
    if (stacked) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            BigText(StyledText.capitalized(left.value), style)
            left.unit?.let {
                Text(
                    it,
                    style = unitStyle,
                    color = unitColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    } else {
        Row(modifier) {
            BigText(
                StyledText.capitalized(left.value),
                style,
                Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline()
            )
            left.unit?.let {
                Text(
                    it,
                    style = unitStyle,
                    color = unitColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .alignByBaseline()
                )
            }
        }
    }
}

/**
 * The top line of a countdown: the [title] small, the card's [badge] after it where the title leaves it room
 * ([BadgedLine]), and the [moment] at the end. With [cardLayouts] the moment's year is left out where the title would be cut beside it.
 */
@Composable
internal fun TitleAndMoment(title: String?, moment: String?, c: LookColors, role: Color, badge: String?) {
    val style = MaterialTheme.typography.labelMedium
    val wide = if (cardLayouts) widestText(listOfNotNull(title), smallTitleStyle()) + widestText(listOfNotNull(moment), style) + MOMENT_GAP else 0.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val shown = moment?.let { if (wide <= maxWidth) it else CountdownMoment.parts(it).first }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (badge != null) BadgedLine(badge, role, Modifier.weight(1f)) { SmallTitle(title, c.content) }
            else SmallTitle(title, c.content, Modifier.weight(1f))
            shown?.let {
                Text(it, style = style, color = c.muted, maxLines = 1, modifier = Modifier.padding(start = MOMENT_GAP))
            }
        }
    }
}

/** The room between a countdown's title and its moment ([TitleAndMoment]). */
private val MOMENT_GAP = 8.dp

/**
 * Bold's countdown: the title small with the moment at its end, the number as big as it fits in the
 * role's color, and the bar or the label under it. A badge is at the top end, before the moment; it
 * goes when the title leaves no room for it ([BadgedLine]). A small card has none.
 */
@Composable
private fun BoldCountdown(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.BOLD, role)
    val title = LocalUntitled.current
    val badge = spec.cardBadge
    val top: @Composable () -> Unit = { TitleAndMoment(title, moment, c, role, badge) }
    when (box) {
        WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
            top()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.BottomStart
            ) { BoldCount(count, 96.sp, role) }
            if (bar != null) LevelBar(
                bar,
                moving = false,
                role,
                Modifier.padding(top = 10.dp),
                wavy = true
            )
            else spec.label?.let {
                Text(
                    it,
                    style = type.bodySmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        WidgetSizes.Box.WIDE -> Column(Modifier.fillMaxSize()) {
            top()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.BottomStart
            ) { BoldCount(count, 56.sp, role) }
            bar?.let {
                LevelBar(
                    it,
                    moving = false,
                    role,
                    Modifier.padding(top = 4.dp),
                    wavy = true
                )
            }
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                BoldCount(
                    count,
                    44.sp,
                    role
                )
            }
            spec.label?.let {
                Text(
                    it,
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
 * Split's countdown: a big tile with the title, the icon and the time left, over small tiles. With
 * days left they have the hours and the minutes after the days ("07 hours", "41 minutes"); else the
 * moment and the label. A 1-row card has the moment in a tile beside the time; a small one under it.
 * A badge is at the top end of the big tile, before the icon ([TitleAndIcon]). A small card has none.
 */
@Composable
private fun SplitCountdown(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    now: LongState
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SPLIT, role)
    val title = LocalUntitled.current
    val gap = SplitCorners.GAP
    val unitStyle = type.labelLargeEmphasized
    when (box) {
        WidgetSizes.Box.LARGE -> {
            val exact = rememberTimeLeft(spec, count, now)
            val parts by rememberTimeParts(spec, exact, moment, now)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                Tile(
                    SplitCorners.inColumn(0, if (parts.isEmpty()) 1 else 2),
                    c.tile,
                    Modifier
                        .fillMaxWidth()
                        .weight(1.6f)
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        TitleAndIcon(title, spec.base.icon, c.content, role, spec.cardBadge)
                        Spacer(Modifier.weight(1f))
                        CountWords(
                            exact,
                            type.displaySmall.copy(fontSize = 48.sp),
                            unitStyle,
                            c.content
                        )
                        bar?.let {
                            LevelBar(
                                it,
                                moving = false,
                                role,
                                Modifier.padding(top = 6.dp),
                                wavy = true
                            )
                        }
                    }
                }
                if (parts.isNotEmpty()) Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    parts.forEachIndexed { i, (value, caption) ->
                        key(i) {
                            Tile(
                                SplitCorners.tile(topStart = false, topEnd = false, bottomEnd = i == parts.lastIndex, bottomStart = i == 0),
                                c.tile,
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Column(
                                    Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    BigText(value, type.titleLarge)
                                    if (caption.isNotEmpty()) Text(
                                        caption,
                                        style = type.labelSmall,
                                        color = c.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        WidgetSizes.Box.WIDE -> Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            Tile(
                SplitCorners.inRow(0, 2), c.tile, Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    TitleAndIcon(title, spec.base.icon, c.content, role, spec.cardBadge)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) { CountWords(count, type.headlineMedium, unitStyle, c.content) }
                    bar?.let { LevelBar(it, moving = false, role, wavy = true) }
                }
            }
            Tile(
                SplitCorners.inRow(1, 2), c.tile, Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val short = moment?.let { if (cardLayouts) CountdownMoment.short(it, spec.label) else CountdownMoment.Short(it, spec.label) }
                    short?.let { BigText(it.day, type.titleMedium) }
                    val under = if (short != null) short.under else spec.label
                    under?.let {
                        Text(
                            it,
                            style = type.labelSmall,
                            color = c.muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            Tile(
                SplitCorners.inColumn(0, if (moment != null) 2 else 1),
                c.tile,
                Modifier
                    .fillMaxWidth()
                    .weight(1.5f)
            ) {
                CountWords(
                    count,
                    type.titleLarge,
                    type.labelSmallEmphasized,
                    c.content,
                    stacked = true,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 6.dp)
                )
            }
            moment?.let {
                Tile(
                    SplitCorners.inColumn(1, 2), c.tile, Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val style = type.labelSmallEmphasized
                    BoxWithConstraints(Modifier.align(Alignment.Center).padding(horizontal = if (cardLayouts) 4.dp else 0.dp)) {
                        // Without its year where the tile would cut it.
                        Text(
                            if (!cardLayouts || widestText(listOf(it), style) <= maxWidth) it else CountdownMoment.parts(it).first,
                            style = style,
                            color = c.content,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Shape's countdown in a card that is a sun ([CountdownSun], with a ray for each step left): the number, its unit, the label, and a thin ring for the wait. A small card has the number and its unit. */
@Composable
private fun ShapedCountdown(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    count: State<WidgetWords.Count>,
    bar: Float?
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val small = box == WidgetSizes.Box.SMALL
    val line = (spec.label ?: LocalUntitled.current).takeIf { !small }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth
        // The card's shape: a sun with a ray for each step of the wait that is left.
        CountdownSun(spec, c.shapeFill, Modifier.fillMaxSize())
        bar?.let {
            ThinRing(
                it,
                role,
                c.tile,
                side * 0.76f,
                (side * 0.025f).coerceAtLeast(2.dp),
                Modifier.align(Alignment.Center)
            )
        }
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = side * 0.2f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CountWords(
                count,
                if (small) type.titleLarge else type.displayMedium.copy(fontSize = 50.sp),
                if (small) type.labelSmallEmphasized else type.labelLargeEmphasized,
                c.content,
                stacked = true
            )
            line?.let {
                Text(
                    it,
                    style = type.labelSmall,
                    color = c.content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * Shape's countdown in a wide card: the number and its unit in a sun, and beside it the title over the bar (with its ends,
 * or its end alone where both don't fit) or the label and the moment. The moment is left out where the label names the same
 * day ([CountdownMoment]). The title takes a second line where the card has the height for it. Without [cardLayouts] the
 * title has one line, the bar both ends, and the moment always shows.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeBesideCountdown(
    spec: WidgetSpec.Countdown,
    count: State<WidgetWords.Count>,
    bar: Float?,
    moment: String?,
    ends: Pair<String, String>?
) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    BesideShape(MaterialShapes.Sunny, c.shapeFill, inShape = { side ->
        CountWords(
            count,
            shapeValueStyle(side, 0.3f),
            type.labelSmallEmphasized,
            c.content,
            stacked = true,
            modifier = Modifier.padding(horizontal = side / 6)
        )
    }) {
        val title = smallTitleStyle()
        val said = moment.takeUnless { cardLayouts && it != null && CountdownMoment.said(spec.label, it) }
        // What is under the title: the bar, 10 dp and 8 over it, and its ends; or the label and the moment.
        val under = if (bar != null) 20 + linesDp(type.bodySmall)
        else 3 + linesDp(type.bodySmall) * listOfNotNull(spec.label, said).size
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val lines = if (cardLayouts && maxHeight >= (linesDp(title, title) + under).dp) 2 else 1
            Column {
                SmallTitle(LocalUntitled.current, c.content, lines = lines)
                if (bar != null) {
                    LevelBar(bar, moving = false, role, Modifier.padding(top = 8.dp), wavy = true)
                    ends?.let { BarEnds(it, type.bodySmall, c.muted, Modifier.padding(top = 2.dp), stacks = !cardLayouts) }
                } else {
                    // "Winter tour · 27 Jan 2027" where it fits on one line, else the label over the moment.
                    DetailAndName(
                        spec.label?.let(::AnnotatedString),
                        said,
                        type.bodySmall,
                        c.muted,
                        Modifier.padding(top = 3.dp),
                        maxLines = 2
                    )
                }
            }
        }
    }
}

/** A thin ring from the top, [fraction] of the way round in [color] over [track], [side] across. It is drawn once per value. */
@Composable
private fun ThinRing(
    fraction: Float,
    color: Color,
    track: Color,
    side: Dp,
    line: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(side)) {
        val stroke = line.toPx()
        val inset = stroke / 2
        val arc = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
        drawArc(
            color,
            -90f,
            360f * fraction.coerceIn(0f, 1f),
            false,
            Offset(inset, inset),
            arc,
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
}
