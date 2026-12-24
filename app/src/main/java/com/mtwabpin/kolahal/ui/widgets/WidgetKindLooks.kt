// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.widgets.WidgetSizes

/*
 * The kinds' bodies in the looks without a title line: Bold, Split and Shape ([WidgetLook]). This
 * file has the pieces they share; each kind's looks are in a file of their own (WidgetStatLooks.kt,
 * WidgetListLooks.kt, …). Plain and Tonal draw in the kind's own file (WidgetStat.kt,
 * WidgetList.kt, …). Each body gets the card's title from [LocalUntitled] and places
 * it as small text where it fits, or leaves it to the screen reader. The card's description says
 * every field, also those a look leaves out.
 */

// ---- pieces the looks share ------------------------------------------------------------------

/** The title of a card without a title line, as a small bold line in [color]. */
@Composable
internal fun SmallTitle(
    text: String?,
    color: Color,
    modifier: Modifier = Modifier,
    lines: Int = 1
) {
    if (text == null) return
    Text(
        text,
        style = smallTitleStyle(),
        color = color,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Whether the cards draw with Lab's Card layouts ([Lab.Feature.CARD_LAYOUTS]). Without it each is drawn as it was before them:
 * where a drawing asks this, the other branch is the old one. A card that is on the screen is drawn again when it changes.
 */
internal val cardLayouts: Boolean get() = Lab.has(Lab.Feature.CARD_LAYOUTS)

/** The type of a card's title in the looks without a title line ([SmallTitle], [WrappedTitle]). */
@Composable
internal fun smallTitleStyle(): TextStyle = MaterialTheme.typography.labelMedium.copy(
    fontSize = 13.sp,
    fontWeight = FontWeight.Bold
)

/** A Split tile: [shape] on [color], with [press] inside its corners, so a ripple keeps to them. */
@Composable
internal fun Tile(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    press: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .clip(shape)
            .background(color)
            .then(press)
    ) {
        CompositionLocalProvider(LocalInTile provides true) { content() }
    }
}

/** A Material shape [side] across, filled with [fill], with [content] in its middle. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShapedBox(
    polygon: RoundedPolygon,
    fill: Color,
    side: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .size(side)
            .clip(polygon.toShape())
            .background(fill),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** The big value's type in a shape [side] across: about a third of the side. */
@Composable
internal fun shapeValueStyle(side: Dp, share: Float = 0.35f): TextStyle =
    MaterialTheme.typography.displayLarge.copy(
        fontSize = (side.value * share).sp,
        lineHeight = 1.15.em
    )

/**
 * A few short lines centered in a card that is one shape ([LocalCardShaped]). A shape's points and
 * bites take about a sixth of each side, so the lines keep inside that; a burst's take more ([cardInset]).
 */
@Composable
internal fun ShapeLines(content: @Composable ColumnScope.() -> Unit) {
    val extra = cardInset()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(maxWidth * (0.16f + extra)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

/** Whether a body [width] by [height] is much taller than wide: a 1x2 and longer, a 2x4, not a 2x2. */
internal fun isTall(width: Dp, height: Dp): Boolean = height > width * 1.5f

/**
 * [narrow] in a large card that is tall and narrow ([NarrowCard.isNarrow]), else [other]. A card in
 * another [box], and one on a plugin's page, always draws [other]. With [tall], a wider card much
 * taller than wide ([isTall]: a 2x4) draws [narrow] too.
 */
@Composable
internal fun NarrowOr(
    box: WidgetSizes.Box,
    tall: Boolean = false,
    narrow: @Composable BoxWithConstraintsScope.() -> Unit,
    other: @Composable () -> Unit
) {
    if (box != WidgetSizes.Box.LARGE || LocalOnPage.current) return other()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (NarrowCard.isNarrow(maxWidth, maxHeight) || tall && isTall(maxWidth, maxHeight)) narrow() else other()
    }
}

/** Under this height a narrow card is two rows tall: its texts take fewer lines, and an ornament goes. */
private val NARROW_LONG = 200.dp

/** Whether a narrow body [height] tall has room for more than its words: three rows and longer. */
internal fun narrowLong(height: Dp): Boolean = height >= NARROW_LONG

/** The most lines a name or a label takes in a narrow body [height] tall. */
internal fun narrowLines(height: Dp): Int = if (narrowLong(height)) 4 else 2

/**
 * A text in a narrow card, on up to [lines] lines. It gets smaller where its longest word is wider
 * than its room, and only then a word breaks with a hyphen ([fitWords]).
 */
@Composable
internal fun NarrowText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    lines: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified
) {
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        Text(
            text,
            style = fitWords(text.text, style, maxWidth.value),
            color = color,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign
        )
    }
}

/** The title of a narrow card in the looks without a title line: [SmallTitle] on up to [lines] lines, with no word cut. */
@Composable
internal fun WrappedTitle(text: String?, color: Color, lines: Int = 2, textAlign: TextAlign = TextAlign.Unspecified) {
    if (text != null) NarrowText(AnnotatedString(text), smallTitleStyle(), color, lines, textAlign = textAlign)
}

/**
 * A line at the foot of a card: one line, or in a tall, narrow card up to three. A card two rows
 * tall gives it [low] of them.
 */
@Composable
internal fun CaptionText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified,
    low: Int = 2
) {
    val page = LocalOnPage.current
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        if (!page && NarrowCard.isNarrow(maxWidth, maxHeight)) {
            NarrowText(text, style, color, if (narrowLong(maxHeight)) 3 else low, textAlign = textAlign)
        } else Text(
            text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign
        )
    }
}

/** The card's name over a narrow card whose [label] says something else, as [NameOverLabel], on two lines. */
@Composable
internal fun NarrowName(label: String?, textAlign: TextAlign = TextAlign.Unspecified) {
    val name = LocalUntitled.current
    if (name == null || !namedOverLabel(label)) return
    NarrowText(cardText(name), MaterialTheme.typography.labelMedium, lookColors().muted, 2, textAlign = textAlign)
}

/** The card's [badge] in [role], on a line of its own at its end, in a narrow card. It goes when it is wider than the card. */
@Composable
internal fun StackBadge(badge: String?, role: Color) {
    if (badge != null) BadgedLine(badge, role, Modifier.fillMaxWidth()) {}
}

/**
 * How many things [heights] tall, from the first, fit in [room] one under the other, [gap] apart.
 * With [first], one is always counted. Pure.
 */
internal fun stackedCount(heights: List<Int>, room: Int, gap: Int, first: Boolean): Int {
    var used = 0
    heights.forEachIndexed { i, height ->
        val needs = used + height + if (i > 0) gap else 0
        if (needs > room && !(first && i == 0)) return i
        used = needs
    }
    return heights.size
}

/**
 * Which of the parts [heights] tall stay in [room], [gap] apart: as many as fit from the first
 * ([stackedCount]). The part [must] always stays: where the ones before it leave it no room, it is
 * kept first, and the others only where they fit beside it. Pure.
 */
internal fun stackedParts(heights: List<Int>, room: Int, gap: Int, must: Int): List<Int> {
    val count = stackedCount(heights, room, gap, first = true)
    if (must < count || must !in heights.indices) return (0 until count).toList()
    val kept = mutableListOf(must)
    var used = heights[must]
    for (i in heights.indices) {
        if (i == must) continue
        if (used + gap + heights[i] > room) break
        used += gap + heights[i]
        kept += i
    }
    return kept.sorted()
}

/**
 * Lines of a one-row card one under the other, each whole or left out from the end, so nothing is cut across a line of
 * text ([stackedCount]). The first always stays. With [keepsLast] the last one stays too (a stat's change), and the texts
 * before it take the lines it leaves them.
 */
@Composable
internal fun WholeLines(
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
    keepsLast: Boolean = false,
    content: @Composable () -> Unit
) {
    Layout(content, modifier) { parts, constraints ->
        val free = Constraints(maxWidth = constraints.maxWidth)
        val room = constraints.maxHeight
        val last = if (keepsLast && parts.size > 1) parts.last().measure(free) else null
        val left = if (last == null || room == Constraints.Infinity) room else (room - last.height).coerceAtLeast(0)
        val before = if (last == null) parts.map { it.measure(free) } else {
            var over = left
            parts.dropLast(1).map { part -> part.measure(free.copy(maxHeight = over)).also { if (over != Constraints.Infinity) over -= it.height } }
        }
        val drawn = before.take(stackedCount(before.map { it.height }, left, 0, first = true)) + listOfNotNull(last)
        val width = maxOf(constraints.minWidth, drawn.maxOfOrNull { it.width } ?: 0)
        layout(width, constraints.constrainHeight(drawn.sumOf { it.height })) {
            var y = 0
            drawn.forEach {
                it.place(alignment.align(it.width, width, layoutDirection), y)
                y += it.height
            }
        }
    }
}

/**
 * The parts of a tall, narrow card one under the other, the most important first. Each is drawn whole
 * or left out, so nothing is cut across a line of text.
 * - [top] is at the top, [bottom] at the bottom, each child a part of its own, [gap] apart. What has
 *   no room goes from the end: first [bottom]'s, then [top]'s. The first part always stays.
 *   With [must], that part of [top] stays instead, and what is before it goes: the value under a name.
 * - [plot] takes the height between them, and has [plotLeast] kept for it. It goes where [must] and
 *   what is before it have no room beside it.
 * - With [centered], parts are centered across, and with [spread] the free height goes between them.
 */
@Composable
internal fun NarrowStack(
    modifier: Modifier = Modifier,
    gap: Dp = 6.dp,
    centered: Boolean = false,
    spread: Boolean = false,
    plotLeast: Dp = 40.dp,
    must: Int = 0,
    plot: (@Composable () -> Unit)? = null,
    bottom: @Composable () -> Unit = {},
    top: @Composable () -> Unit
) {
    val middle: @Composable () -> Unit = plot ?: {}
    Layout(contents = listOf(top, middle, bottom), modifier = modifier.fillMaxSize()) { (tops, plots, bottoms), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val between = gap.roundToPx()
        val free = Constraints(maxWidth = width)
        // The first part gets smaller to fit the card. The others are as tall as they are.
        val measured = tops.mapIndexed { i, it -> it.measure(if (i == 0 || i == must) free.copy(maxHeight = height) else free) }
        val plotRoom = height - plotLeast.roundToPx() - between
        val needed = measured.take(must + 1).sumOf { it.height } + between * must
        val plotted = plots.isNotEmpty() && (must == 0 || needed <= plotRoom)
        val room = if (plotted) plotRoom else height
        val over = stackedParts(measured.map { it.height }, room, between, must).map { measured[it] }
        val overHeight = over.sumOf { it.height } + between * (over.size - 1).coerceAtLeast(0)
        val left = room - overHeight - if (over.isEmpty()) 0 else between
        // Nothing goes under a part that was left out.
        val rest = if (over.size < measured.size) emptyList() else bottoms.map { it.measure(free) }
        val under = rest.take(stackedCount(rest.map { it.height }, left, between, first = false))
        val underHeight = under.sumOf { it.height } + between * (under.size - 1).coerceAtLeast(0)
        val from = if (over.isEmpty()) 0 else overHeight + between
        val to = height - if (under.isEmpty()) 0 else underHeight + between
        val drawn = if (!plotted || to <= from) emptyList() else plots.map { it.measure(Constraints(maxWidth = width, maxHeight = to - from)) }
        val spare = if (spread) (height - overHeight).coerceAtLeast(0) / (over.size + 1) else 0
        layout(width, height) {
            fun put(part: Placeable, y: Int) = part.placeRelative(if (centered) (width - part.width) / 2 else 0, y)
            var y = spare
            over.forEach {
                put(it, y)
                y += it.height + between + spare
            }
            drawn.forEach { put(it, from) }
            y = height - underHeight
            under.forEach {
                put(it, y)
                y += it.height + between
            }
        }
    }
}

/**
 * Shape outside a square box: the main value in a shape at the start, the rest beside it. The shape
 * is as tall as the card's room (about 72 dp in a 1-row card), up to 140 dp, and at most half the width.
 * In a shape chosen for the card that cuts deeper, what is in it keeps more room ([cardInset]).
 * In a tall, narrow card ([NarrowCard.isNarrow]) the shape is as wide as the card and at its top,
 * with the rest under it. With [tall], also in a wider card much taller than wide ([isTall]: a 2x4).
 */
@Composable
internal fun BesideShape(
    polygon: RoundedPolygon,
    fill: Color,
    tall: Boolean = false,
    inShape: @Composable BoxScope.(Dp) -> Unit,
    beside: @Composable ColumnScope.() -> Unit
) {
    val extra = cardInset()
    val page = LocalOnPage.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = NarrowCard.isNarrow(maxWidth, maxHeight) || tall && !page && isTall(maxWidth, maxHeight)
        val side = if (narrow) minOf(maxWidth, maxHeight / 2) else minOf(maxHeight, 140.dp, maxWidth / 2)
        val shape: @Composable () -> Unit = {
            ShapedBox(polygon, fill, side) {
                if (extra > 0f) Box(Modifier.padding(side * extra), contentAlignment = Alignment.Center) { inShape(side) }
                else inShape(side)
            }
        }
        if (narrow) Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            shape()
            Column(
                Modifier
                    .padding(top = 10.dp)
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                content = beside
            )
        } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            shape()
            Column(
                Modifier
                    .padding(start = 14.dp)
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                content = beside
            )
        }
    }
}

/**
 * A value in Bold's type, [size] at most, in [color], with its [unit] smaller after it. With [rolls], its digits roll ([RollingText]).
 * With [narrow], and always where its own room is tall and narrow ([NarrowCard.isNarrow]), the unit
 * goes under the value when the line can't hold both at full size.
 */
@Composable
internal fun BoldValue(
    value: String,
    unit: String?,
    size: TextUnit,
    color: Color,
    unitColor: Color = MaterialTheme.colorScheme.onSurface,
    rolls: Boolean = false,
    narrow: Boolean = false
) {
    val number: @Composable (Modifier) -> Unit = { place ->
        if (rolls) RollingText(value) { roll, laid -> BoldText(value, size, color, place.then(roll), laid) }
        else BoldText(value, size, color, place)
    }
    val after: @Composable (String, Modifier) -> Unit = { text, place ->
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = maxOf(size.value * 0.22f, 12f).sp,
                fontWeight = FontWeight.ExtraBold
            ),
            color = unitColor,
            maxLines = 1,
            softWrap = false,
            modifier = place
        )
    }
    val line: @Composable () -> Unit = {
        Row {
            number(
                Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline()
            )
            unit?.let {
                after(
                    it,
                    Modifier
                        .padding(start = 4.dp)
                        .alignByBaseline()
                )
            }
        }
    }
    if (unit == null) return line()
    val stacked: @Composable () -> Unit = {
        BesideOrUnder(first = { number(Modifier) }, second = { after(unit, Modifier) })
    }
    if (narrow) return stacked()
    BoxWithConstraints { if (NarrowCard.isNarrow(maxWidth, maxHeight)) stacked() else line() }
}

/**
 * A row of a title in [color] and the card's [icon] in its [role] color at the end: the top of a Split tile.
 * With [cardLayouts] the icon gives way where the title would be cut beside it and is whole without it. The card's [badge]
 * is at the end of the title's room, before the icon, where the title leaves it room ([BadgedLine]).
 */
@Composable
internal fun TitleAndIcon(title: String?, icon: String?, color: Color, role: Color, badge: String? = null) {
    val style = MaterialTheme.typography.labelMediumEmphasized
    val wide = if (!cardLayouts || title == null || icon == null) 0.dp else widestText(listOf(title), style)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val shown = icon.takeUnless { wide > maxWidth - TITLE_ICON - TITLE_ICON_GAP && wide <= maxWidth }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val words: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    title.orEmpty(),
                    style = style,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = modifier
                )
            }
            if (badge == null) words(Modifier.weight(1f))
            else BadgedLine(badge, role, Modifier.weight(1f)) { words(Modifier) }
            shown?.let {
                WidgetIconText(
                    it,
                    MaterialTheme.typography.titleMedium,
                    role,
                    size = TITLE_ICON,
                    modifier = Modifier.padding(start = TITLE_ICON_GAP)
                )
            }
        }
    }
}

/** The icon after a Split tile's title ([TitleAndIcon]), and the room before it. */
private val TITLE_ICON = 18.dp
private val TITLE_ICON_GAP = 6.dp

/**
 * A text that fills its room: as large as [largest], and smaller until all of it fits, down to 11 sp. With [cardLayouts] its lines get closer
 * with its size ([fittedLineHeight]), so a smaller size has room for more of them: a note at 2x1 has a third line.
 */
@Composable
internal fun FittedText(
    text: AnnotatedString,
    style: TextStyle,
    largest: TextUnit,
    color: Color,
    modifier: Modifier = Modifier
) {
    val auto = remember(largest) {
        TextAutoSize.StepBased(
            minFontSize = 11.sp,
            maxFontSize = largest,
            stepSize = 1.sp
        )
    }
    val closer = cardLayouts
    val scaled = remember(style, largest, closer) { if (closer) style.copy(lineHeight = fittedLineHeight(style.lineHeight, largest)) else style }
    Text(
        text,
        style = scaled,
        color = color,
        autoSize = auto,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * [lineHeight] as a share of a text's size, for a text at most [largest] ([FittedText]): what it is at that size, but no
 * closer than [CLOSEST]. A height that is a share already stays. Pure.
 */
internal fun fittedLineHeight(lineHeight: TextUnit, largest: TextUnit): TextUnit =
    if (lineHeight.isSp && largest.isSp && largest.value > 0f) maxOf(lineHeight.value / largest.value, CLOSEST).em else lineHeight

/** The least height of a line as a share of its type's size, for a text of several lines. */
private const val CLOSEST = 1.1f
