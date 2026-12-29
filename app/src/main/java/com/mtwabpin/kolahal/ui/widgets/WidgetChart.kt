// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge
import kotlin.math.abs

/** The test tag of the plot of a chart that a finger can pick on a plugin's page ([ChartBody]). */
internal const val CHART_PLOT_TAG = "chart-plot"

/**
 * A plot of [count] points, or a calendar of as many dots, as one adjustable item for a screen
 * reader, named [name] ([ChartBody], [DotsBody]): a step up or down picks the next or the previous
 * point ([ChartPoints.step]), [onPick] gets it, and the item says the point [picked] gives, the last
 * at first, in the words [said] has for its index.
 */
internal fun Modifier.pointSteps(
    count: Int,
    picked: () -> Int?,
    name: String,
    said: (Int) -> String,
    onPick: (Int) -> Unit,
): Modifier = semantics(mergeDescendants = true) {
    val at = (picked() ?: (count - 1)).coerceIn(0, count - 1)
    contentDescription = name
    stateDescription = said(at)
    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..(count - 1).toFloat(), steps = (count - 2).coerceAtLeast(0))
    setProgress { target ->
        onPick(ChartPoints.step(at, target, count))
        true
    }
}.testTag(CHART_PLOT_TAG)

/** What a screen reader calls such a plot, or a calendar of dots, when the chart has no label and the card no name. */
internal const val POINTS = "Points"

/**
 * `chart`: numbers over time as a line or as bars, with a headline.
 * - Small: the headline over a small plot.
 * - Wide: the headline with a small plot beside it.
 * - Large: the value big, its label under it (as a stat has them), the plot, and under the plot
 *   the labels of the first and the last point.
 * - With `style = "dots"`, a dot for each day ([DotsBody]).
 * - A badge ([cardBadge]) is at the end of the value's line in a large card, and right after the
 *   value in a wide one; without a value, on the label's line. It never covers the plot, and it goes
 *   when the line can't hold it ([BadgedLine]). A small card leaves it out.
 * - Marks and a goal ([ChartMarks.shown]): with their labels in a large card, the rings and the
 *   goal's line in a wide one, left out in a small one.
 * - Series ([ChartLines]): every one in a large and a wide card, the first in a small one. A large
 *   card has a legend ([ChartLegend]) at the end of the label's line from [CHART_SIDE_FROM] wide (a
 *   4×2), in the label's place under it (a 2×2); a wide one has no room for it.
 * - While the plot has nothing to draw, the chart's `empty` words take its place ([EmptyPlot]), and
 *   a large card leaves out the labels under it. Every look does so ([ChartPoints.emptyWords]).
 * - A large card has its name over the value ([NameOverLabel]) where its label is another text
 *   ([ChartPoints.titled]): three charts that each say "In 24 hours" still say whose they are.
 * - On a plugin's page ([LocalOnPage]), a large card of a chart with a name for each point writes
 *   as many of them along the bottom as fit ([ChartPoints.bottomNames]), and one whose points have
 *   names or words calls out its highest point with its words, as a mark, and a line its lowest too,
 *   where the plugin gave none of its own ([ChartMarks.shown]). There too a finger on the plot of a chart with
 *   names or words picks the point under it ([Plot]): while the finger is on the plot, the head says
 *   the point's words in the value's place and its name in the label's ([ChartPoints.picked]), and
 *   the head keeps its lines so a pick moves nothing. A chart without a value has no value's line,
 *   so its label is at the top of the card: a pick says its words there, before its name
 *   ([ChartPoints.pickedLine]). It runs nothing. For a screen reader the plot is an adjustable item
 *   that steps through the points. The widgets page has none of this.
 * - A tall, narrow card has its label on two lines, the series of its legend one under the other, and
 *   under the plot the last label alone ([NarrowCard]).
 * The plot has no words of its own but the labels of its marks and its goal. The card's
 * description says the chart for a screen reader.
 */
@Composable
internal fun ChartBody(spec: WidgetSpec.Chart, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val color = roleColor(spec.base)
    val look = LocalWidgetLook.current
    if (look.untitled()) {
        ChartLook(spec, box, look, color)
        return
    }
    if (spec.style == "dots") {
        DotsBody(spec, box, color)
        return
    }
    val colors = lookColors(look, color)
    val muted = colors.muted
    val bars = spec.style == "bars"
    val value = spec.value
    // With no label, the card's name says what the chart is.
    val label = spec.label ?: LocalUntitled.current
    // The ring around the line's last dot is in the card's color.
    val surface = colors.card
    val badge = spec.cardBadge
    // With series, the first one's color draws the plot; without, the card's.
    val lines = ChartLines.shown(spec, box, spec.base.color ?: StyledText.ColorRole.ACCENT)
    val ink = ChartLines.lines(spec, spec.base.color ?: StyledText.ColorRole.ACCENT).firstOrNull()?.let { colorOf(it.role) } ?: color
    val others = otherInks(lines)
    val zones = zoneInks(spec.zones)
    // The chart's own words in the plot's place while it has nothing to draw.
    val empty = ChartPoints.emptyWords(spec)
    // On a plugin's page a large chart with a name for each point writes them along the bottom.
    val page = LocalOnPage.current
    val names = spec.labels.takeIf { page && box == WidgetSizes.Box.LARGE && ChartPoints.named(spec) }
    // There a finger picks a point of a chart with names or words, and the head says it in the
    // value's and the label's place; a screen reader steps through the points. Nothing runs.
    val slots = ChartPoints.slots(spec)
    val pickable = page && box == WidgetSizes.Box.LARGE && empty == null && slots >= 2 && ChartPoints.hasWords(spec)
    var picked by remember(spec) { mutableStateOf<Int?>(null) }
    val pick = picked?.takeIf { pickable }?.let { ChartPoints.picked(spec, it.coerceIn(0, slots - 1)) }
    val choose: (Int?) -> Unit = { picked = it }
    when (box) {
        WidgetSizes.Box.LARGE -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth
            val legend = ChartLines.legend(spec, box, width.value, CHART_SIDE_FROM.value)
            val narrow = !page && NarrowCard.isNarrow(maxWidth, maxHeight)
            // A chart that can be picked keeps the lines of its head, so a pick moves nothing. Without a
            // value it has no value's line: the label is at the top, and a pick says its words there, before
            // the point's name ([ChartPoints.pickedLine]).
            val headValue = if (value == null) null else pick?.value ?: value
            val headLabel: AnnotatedString? = when {
                pick != null && value == null -> ChartPoints.pickedLine(pick, ink = MaterialTheme.colorScheme.onSurface)
                else -> (pick?.name ?: label ?: "".takeIf { pickable })?.let { AnnotatedString(it) }
            }
            val labelText: @Composable () -> Unit = {
                if (narrow) NarrowText(headLabel ?: AnnotatedString(""), type.bodySmall, muted, if (narrowLong(maxHeight)) 3 else 2)
                else Text(
                    headLabel ?: AnnotatedString(""),
                    style = type.bodyMedium,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(Modifier.fillMaxSize()) {
                // A chart with a label of its own has its name over it, as a list has ("Room" over "now", or a
                // coin's name over "In 24 hours").
                if (narrow) NarrowName(spec.label) else NameOverLabel(spec.label, Modifier.padding(bottom = 4.dp))
                // The value on its own line with its label under it, as a stat has them.
                if (headValue != null) BadgedLine(badge, color, Modifier.fillMaxWidth()) { BigText(headValue, valueStyle(box)) }
                when (legend) {
                    ChartLines.Legend.NONE -> if (headLabel != null) BadgedLine(badge.takeIf { headValue == null }, color, Modifier.fillMaxWidth(), content = labelText)
                    // The legend at the end of the label's line.
                    ChartLines.Legend.END -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if (headLabel != null) BadgedLine(badge.takeIf { headValue == null }, color, Modifier.fillMaxWidth(), content = labelText)
                        }
                        ChartLegend(
                            lines,
                            bars,
                            muted,
                            Modifier
                                .padding(start = 10.dp)
                                .widthIn(max = width * 0.7f)
                        )
                    }
                    // The legend in the label's place: a screen reader still hears the label.
                    ChartLines.Legend.INSTEAD -> if (narrow) {
                        if (headLabel != null) labelText()
                        lines.forEach { ChartLegend(listOf(it), bars, muted, narrow = true) }
                    } else BadgedLine(badge.takeIf { headValue == null }, color, Modifier.fillMaxWidth()) {
                        ChartLegend(lines, bars, muted, gap = 8.dp)
                    }
                }
                // For a screen reader the plot is an adjustable item: a step up or down picks the next or the
                // previous point, and it says the point picked, the latest at first ([ChartPoints.said]).
                val steps = if (!pickable) Modifier else Modifier.pointSteps(slots, { picked }, label ?: POINTS, { ChartPoints.said(spec, it) }) { picked = it }
                Plot(
                    spec.points,
                    bars,
                    spec.min,
                    spec.max,
                    ink,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .then(steps),
                    surface,
                    shown = ChartMarks.shown(spec, box, page),
                    others = others,
                    zones = zones,
                    empty = empty,
                    names = names,
                    picked = picked.takeIf { pickable },
                    onPick = choose.takeIf { pickable },
                    highlight = spec.highlight,
                )
                // The first and the last name, or the two labels, under the plot.
                if (spec.labels.isNotEmpty() && empty == null && names == null) EndLabels(
                    spec.labels.first().takeIf { !narrow || spec.labels.size == 1 },
                    spec.labels.last().takeIf { spec.labels.size > 1 },
                    type.labelSmall,
                    muted,
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                )
            }
        }

        WidgetSizes.Box.WIDE -> Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (value != null || label != null) Column(
                Modifier
                    .padding(end = 12.dp)
                    .widthIn(max = 120.dp)
            ) {
                // The badge right after the value, so the headline's column stays as narrow as it is.
                if (value != null) BadgedLine(badge, color, end = false) { BigText(value, type.titleLarge) }
                if (label != null) BadgedLine(badge.takeIf { value == null }, color, end = false) {
                    Text(
                        label,
                        style = type.bodySmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Plot(
                spec.points,
                bars,
                spec.min,
                spec.max,
                ink,
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                surface,
                shown = ChartMarks.shown(spec, box),
                others = others,
                zones = zones,
                empty = empty,
                highlight = spec.highlight,
            )
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (value != null) BigText(value, type.titleMedium)
            if (empty != null) EmptyPlot(
                empty,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                small = true,
            ) else Plot(
                spec.points,
                bars,
                spec.min,
                spec.max,
                ink,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                surface,
                zones = zones,
                highlight = spec.highlight,
            )
        }
    }
}

/**
 * The [first] and the [last] label under a plot, one at each end, as wide as the two need or as
 * [modifier] asks for. Where both don't fit, they share the room and end in "…" ([ChartPoints.endWidths]).
 */
@Composable
internal fun EndLabels(
    first: String?,
    last: String?,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    lastStyle: TextStyle = style,
    lastColor: Color = color,
) = Layout(
    content = {
        if (first != null) Text(first, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (last != null) Text(last, style = lastStyle, color = lastColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    },
    modifier = modifier,
) { texts, constraints ->
    val start = if (first != null) texts.first() else null
    val end = if (last != null) texts.last() else null
    val gap = 4.dp.roundToPx()
    val (startWidth, endWidth) = ChartPoints.endWidths(
        start?.maxIntrinsicWidth(constraints.maxHeight) ?: 0,
        end?.maxIntrinsicWidth(constraints.maxHeight) ?: 0,
        constraints.maxWidth,
        gap
    )
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val a = start?.measure(loose.copy(maxWidth = startWidth))
    val b = end?.measure(loose.copy(maxWidth = endWidth))
    val between = if (startWidth > 0 && endWidth > 0) gap else 0
    val width = constraints.constrainWidth(startWidth + between + endWidth)
    layout(width, constraints.constrainHeight(maxOf(a?.height ?: 0, b?.height ?: 0))) {
        a?.placeRelative(0, 0)
        b?.let { it.placeRelative(width - it.width, 0) }
    }
}

/**
 * A chart's legend: for each of [lines], its mark and its label in the [muted] color. A line's mark
 * is a short stroke with the series' dash; a bar's, a small square. [gap] is between two; a label
 * that has no room ends in "…". With [narrow], in a card one cell wide, a label gets smaller first. The card's description says the series for a screen reader.
 */
@Composable
internal fun ChartLegend(
    lines: List<ChartLines.Line>,
    bars: Boolean,
    muted: Color,
    modifier: Modifier = Modifier,
    gap: Dp = 10.dp,
    narrow: Boolean = false,
) {
    val type = MaterialTheme.typography
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        lines.forEach { l ->
            val ink = colorOf(l.role)
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(if (bars) 8.dp else 12.dp, 8.dp)) {
                    if (bars) {
                        drawRoundRect(ink, cornerRadius = CornerRadius(2.dp.toPx()))
                        return@Canvas
                    }
                    val effect = when (l.dash) {
                        ChartLines.Dash.SOLID -> null
                        ChartLines.Dash.DASHED -> PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                        ChartLines.Dash.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(0.5f, 3.dp.toPx()))
                    }
                    val cap = if (l.dash == ChartLines.Dash.SOLID) StrokeCap.Butt else StrokeCap.Round
                    drawLine(
                        ink,
                        Offset(0f, size.height / 2),
                        Offset(size.width, size.height / 2),
                        strokeWidth = 2.dp.toPx(),
                        cap = cap,
                        pathEffect = effect
                    )
                }
                if (narrow) FittedLines(
                    AnnotatedString(l.label), type.labelSmall.copy(letterSpacing = 0.sp), muted,
                    Modifier.padding(start = 3.dp), maxLines = 1, least = 10.sp
                ) else Text(
                    l.label,
                    style = type.labelSmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}

/**
 * The color of a chart's older bars, or older pills, in [role]: lighter, so the latest, in full
 * color, is the news ([ChartMarks.full] says which is which). Plain's and Tonal's bars, and Bold's and Shape's pills ([PillChart]).
 */
internal fun olderBars(role: Color): Color = role.copy(alpha = 0.4f)

/**
 * A chart's second or third series on a [Plot]: its [points], its [color] and its [dash]
 * ([ChartLines.Dash]).
 */
internal data class SeriesInk(val points: List<Float>, val color: Color, val dash: ChartLines.Dash)

/** [lines] after the first, as a [Plot] draws them in this theme ([colorOf]). */
internal fun otherInks(lines: List<ChartLines.Line>): List<SeriesInk> =
    lines.drop(1).map { SeriesInk(it.points, colorOf(it.role), it.dash) }

/** One of a chart's zones as a drawing reads it: where it starts, and its role's color in this theme ([colorOf]). */
internal data class ZoneInk(val from: Float, val color: Color)

/** A chart's [zones] in the current theme's colors: read when the card is drawn, so a theme change recolors them. */
@Composable
internal fun zoneInks(zones: List<WidgetSpec.GaugeZone>): List<ZoneInk> = zones.map { ZoneInk(it.from, colorOf(it.color)) }

/** The color of a point of [value]: its zone's, the last that starts at or below it, or [card] below the first zone or with none. */
internal fun List<ZoneInk>.inkOf(value: Float, card: Color): Color = lastOrNull { it.from <= value }?.color ?: card

/**
 * The plot of a chart, on a Canvas, in [color]. There is no chart library.
 * - A line is 2 dp, with a wash under it. A dot marks the latest point. The dot has a ring in
 *   the card's color, so it stays clear of the line.
 * - A bar is at most 24 dp thick, with 4 dp between bars (less when there are many). The latest
 *   bar is in full color, the others lighter. A bar is round at its top and square at the
 *   baseline, which is a hairline.
 * - The scale is [min] to [max], or what the data gives ([WidgetWords.scale]). A value outside the
 *   scale is drawn at its edge.
 * - [surface] is the color under the plot, for the dot's ring.
 * - With [soft], a line's wash fades out toward the bottom: a stat's sparkline ([Sparkline]).
 * - [shown] are the chart's marks and goal, as its size draws them ([ChartMarks.shown]). The goal
 *   is a dashed line in the quiet color, on the scale, which takes it in. With its label, the plot
 *   ends short of its room by the label's width, so the label sits beside the line, on no bar and
 *   no dot; a label that would leave the plot less than [GOAL_ROOM] of its room is left out. A mark
 *   on a line is a ring on its point; on bars, its bar is in full color. With the labels, the plot
 *   keeps [ChartMarks.TOP_DP] at its top for them, a line's mark has a hairline up to its label,
 *   and of two labels that would touch the later one shows ([ChartMarks.place]).
 * - [zones]: each bar of the first series is in its value's zone's color ([inkOf]), lighter when
 *   it is not the latest. A line has none.
 * - [others] are a chart's second and third series ([ChartLines]); [points] and [color] are the
 *   first's. All share one scale, and a slot a point of the longest: each series ends at the last
 *   slot, so they line up at their newest point. The first keeps the wash, the dot and the marks;
 *   the others are lines without a wash, dashed and dotted. Bars stand in a group a slot, each at
 *   most [ChartLines.GROUP_BAR_DP] thick, the latest group in full color.
 * - With [empty], a chart's words for a plot with nothing to draw ([ChartPoints.emptyWords]), those
 *   words take the plot's place ([EmptyPlot]).
 * - [names], one for each slot, go along the bottom under their points, in the quiet color: as many
 *   as fit, evenly, the newest always ([ChartPoints.bottomNames]). The plot stands on the line they
 *   take.
 * - With [onPick], a finger on the plot picks the slot under it ([detectPicks]), and [picked] is the
 *   slot picked: a hairline in the quiet color stands through it, behind the plot; its bars are in
 *   full color, and on a line each series has a ring on its point there.
 * - Without [highlight], a chart's own, the latest bar is no news: the bars are alike but for the marked
 *   and the picked ones ([ChartMarks.full]).
 */
@Composable
internal fun Plot(
    points: List<Float>,
    bars: Boolean,
    min: Float?,
    max: Float?,
    color: Color,
    modifier: Modifier = Modifier,
    surface: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    soft: Boolean = false,
    shown: ChartMarks.Shown = ChartMarks.Shown.NONE,
    others: List<SeriesInk> = emptyList(),
    zones: List<ZoneInk> = emptyList(),
    empty: String? = null,
    names: List<String>? = null,
    picked: Int? = null,
    onPick: ((Int?) -> Unit)? = null,
    highlight: Boolean = true,
) {
    if (empty != null) {
        EmptyPlot(empty, modifier)
        return
    }
    val hairline = MaterialTheme.colorScheme.outlineVariant
    val goal = shown.goal
    val scale = remember(points, others, bars, min, max, goal?.value) {
        ChartLines.scale(listOf(points) + others.map { it.points }, min, max, bars, goal?.value)
    }
    val looks = lookColors()
    val quiet = looks.muted
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall
    val goalText = remember(goal, shown.words, small, quiet) {
        goal?.label?.takeIf { shown.words }?.let {
            measurer.measure(it, small.copy(color = quiet, fontWeight = FontWeight.Medium), maxLines = 1, softWrap = false)
        }
    }
    val markTexts = remember(shown, small, looks.content) {
        shown.marks.map { m ->
            m.label?.takeIf { shown.words }?.let {
                measurer.measure(it, small.copy(color = looks.content, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
            }
        }
    }
    val nameTexts = remember(names, small, quiet) {
        names?.map { measurer.measure(it, small.copy(color = quiet), maxLines = 1, softWrap = false) }
    }
    // A finger picks the slot under it, by the drawing's own room: short of the goal's label beside it.
    val currentPick by rememberUpdatedState(onPick)
    val slotCount = ChartLines.slots(listOf(points) + others.map { it.points })
    val touch = if (onPick == null) Modifier else Modifier.pointerInput(slotCount, bars, goalText) {
        val beside = 6.dp.toPx()
        detectPicks(
            slotAt = { at ->
                val full = size.width.toFloat()
                val width = goalText?.takeIf { full - it.size.width - beside >= full * GOAL_ROOM }?.let { full - it.size.width - beside } ?: full
                // A line's first point is half its stroke in, and its last short of the end dot's room.
                ChartLines.slotAt(at.x, width, slotCount, bars, start = 1.dp.toPx(), end = width - 6.dp.toPx())
            },
            pick = { slot -> currentPick?.invoke(slot) },
        )
    }
    Canvas(modifier.then(touch)) {
        // A slot a point of the longest series: each one ends at the last slot.
        val all = listOf(SeriesInk(points, color, ChartLines.Dash.SOLID)) + others
        val n = ChartLines.slots(all.map { it.points })
        if (n == 0 || size.width <= 0f || size.height <= 0f) return@Canvas
        // The names take a line under the plot, which stands on its floor.
        val nameRoom = nameTexts?.let { texts -> (texts.maxOfOrNull { it.size.height } ?: 0) + NAME_TOP_DP.dp.toPx() } ?: 0f
        val floor = (size.height - nameRoom).coerceAtLeast(0f)
        val (low, high) = scale
        val line = 2.dp.toPx()
        // The first series' first slot: the marks count its points.
        val first = ChartLines.slotOf(0, points.size, n)
        // The goal's label beside its line: the plot ends short of its room by the label's width.
        val beside = 6.dp.toPx()
        val label = goalText?.takeIf { size.width - it.size.width - beside >= size.width * GOAL_ROOM }
        val width = label?.let { size.width - it.size.width - beside } ?: size.width
        // The marks' labels, each over its point, and the room at the top for them.
        val marks = shown.marks.withIndex().filter { (_, m) -> m.at - 1 in points.indices }
        val top = if (marks.any { (k) -> markTexts[k] != null }) ChartMarks.TOP_DP.dp.toPx() else 0f

        // How high a value sits, from 0 at the bottom of the scale to 1 at its top.
        fun level(v: Float) = WidgetWords.fraction(v - low, high - low)
        val centers: List<Float>
        // The middle of each slot, where its name goes.
        val slotCenters: List<Float>
        val goalY: Float?
        val ringTops = mutableListOf<Float>()
        if (bars) {
            // 4 dp between bars, less when there are many: a bar keeps two thirds of its slot.
            val slot = width / n
            val gap = minOf(4.dp.toPx(), slot / 3)
            // Series stand side by side in a group a slot, each bar thinner.
            val count = all.size
            val inner = if (count > 1) ChartLines.GROUP_GAP_DP.dp.toPx() else 0f
            val thick = if (count > 1) ChartLines.groupBar(slot, gap, count, ChartLines.GROUP_BAR_DP.dp.toPx(), inner)
            else (slot - gap).coerceIn(1f, 24.dp.toPx())
            val group = thick * count + inner * (count - 1)
            val round = CornerRadius(minOf(5.dp.toPx(), thick / 2))
            val tall = floor - top
            val marked = marks.map { (_, m) -> first + m.at - 1 }.toSet()
            fun barLeft(s: Int, j: Int) = s * slot + (slot - group) / 2 + j * (thick + inner)
            // The picked slot's hairline, behind its bars.
            picked?.takeIf { it in 0 until n }?.let { drawPick(it * slot + slot / 2, floor, quiet) }
            // The latest group is in full color, the others lighter ([ChartMarks.full]). A marked bar of the first series is in full color too, and so is the picked group.
            val called = marked.isNotEmpty() || picked != null
            all.forEachIndexed { j, ink ->
                val before = Path()
                val latest = Path()
                // With zones, the first series' bars are drawn one by one, each in its zone's color.
                val zoned = j == 0 && zones.isNotEmpty()
                ink.points.forEachIndexed { i, v ->
                    val s = ChartLines.slotOf(i, ink.points.size, n)
                    val x = barLeft(s, j)
                    // A value at the bottom of the scale still shows as a sliver.
                    val barTop = (top + tall * (1f - level(v))).coerceAtMost(floor - line)
                    val full = ChartMarks.full(s == n - 1, highlight, marked = j == 0 && s in marked, picked = s == picked, called = called)
                    val bar = RoundRect(
                        Rect(
                            x,
                            barTop,
                            x + thick,
                            floor
                        ), topLeft = round, topRight = round
                    )
                    if (zoned) {
                        val own = zones.inkOf(v, ink.color)
                        drawPath(Path().apply { addRoundRect(bar) }, if (full) own else olderBars(own))
                    } else (if (full) latest else before).addRoundRect(bar)
                }
                drawPath(before, olderBars(ink.color))
                drawPath(latest, ink.color)
            }
            drawLine(
                hairline,
                Offset(0f, floor),
                Offset(width, floor),
                strokeWidth = 1.dp.toPx()
            )
            centers = marks.map { (_, m) -> barLeft(first + m.at - 1, 0) + thick / 2 }
            slotCenters = List(n) { s -> s * slot + slot / 2 }
            goalY = goal?.let { top + tall * (1f - level(it.value)) }
        } else {
            val dot = 4.dp.toPx()
            // Room for the dot and its ring at the end, the top and the bottom.
            val pad = dot + line
            val left = line / 2
            val right = (width - pad).coerceAtLeast(left)
            val tall = (floor - top - 2 * pad).coerceAtLeast(0f)
            fun x(s: Int) =
                if (n == 1) right else left + (right - left) * s / (n - 1)

            fun y(v: Float) = top + pad + tall * (1f - level(v))
            fun pathOf(ink: SeriesInk): Path {
                val path = Path()
                val from = ChartLines.slotOf(0, ink.points.size, n)
                ink.points.forEachIndexed { i, v ->
                    if (i == 0) path.moveTo(x(from + i), y(v)) else path.lineTo(x(from + i), y(v))
                }
                return path
            }
            // The picked slot's hairline, behind the line.
            picked?.takeIf { it in 0 until n }?.let { drawPick(x(it), floor, quiet) }
            if (points.size > 1) {
                val wash = Path()
                wash.moveTo(x(first), floor)
                points.forEachIndexed { i, v -> wash.lineTo(x(first + i), y(v)) }
                wash.lineTo(right, floor)
                wash.close()
                if (soft) drawPath(
                    wash,
                    Brush.verticalGradient(
                        listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0f)),
                        startY = pad,
                        endY = floor
                    )
                )
                else drawPath(wash, color.copy(alpha = 0.2f))
            }
            // The other series under the first: no wash, dashed or dotted.
            others.forEach { ink ->
                if (ink.points.size < 2) return@forEach
                val effect = when (ink.dash) {
                    ChartLines.Dash.SOLID -> null
                    ChartLines.Dash.DASHED -> PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                    // A dash of almost nothing with round ends: a dot.
                    ChartLines.Dash.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(0.5f, 4.dp.toPx()))
                }
                drawPath(
                    pathOf(ink),
                    ink.color,
                    style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
                )
            }
            if (points.size > 1) drawPath(
                pathOf(all.first()),
                color,
                style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            goalY = goal?.let { y(it.value) }
            drawGoal(goalY, width, floor, quiet)
            // A ring on each marked point, in the line's color, clear of the line.
            val ring = 4.5.dp.toPx()
            marks.forEach { (_, m) ->
                val at = Offset(x(first + m.at - 1), y(points[m.at - 1]))
                drawCircle(surface, radius = ring, center = at)
                drawCircle(color, radius = ring, center = at, style = Stroke(width = line))
                ringTops += at.y - ring - 1.dp.toPx()
            }
            // A ring on each series' point at the picked slot, in its color.
            picked?.takeIf { it in 0 until n }?.let { s ->
                all.forEach { ink ->
                    val i = s - ChartLines.slotOf(0, ink.points.size, n)
                    if (i !in ink.points.indices) return@forEach
                    val at = Offset(x(s), y(ink.points[i]))
                    drawCircle(surface, radius = ring, center = at)
                    drawCircle(ink.color, radius = ring, center = at, style = Stroke(width = line))
                }
            }
            if (points.isNotEmpty()) {
                val end = Offset(x(n - 1), y(points.last()))
                drawCircle(surface, radius = dot + line, center = end)
                drawCircle(color, radius = dot, center = end)
            }
            centers = marks.map { (_, m) -> x(first + m.at - 1) }
            slotCenters = List(n) { s -> x(s) }
        }
        if (bars) drawGoal(goalY, width, floor, quiet)
        label?.let {
            val gy = goalY ?: return@let
            drawText(it, topLeft = Offset(width + beside, (gy - it.size.height / 2f).coerceIn(0f, (floor - it.size.height).coerceAtLeast(0f))))
        }
        // The names under their points, as many as fit, the newest always.
        nameTexts?.let { texts ->
            val widths = texts.map { it.size.width.toFloat() }
            ChartPoints.bottomNames(slotCenters, widths, size.width, NAME_GAP_DP.dp.toPx()).forEach { (i, left) ->
                drawText(texts[i], topLeft = Offset(left, size.height - texts[i].size.height))
            }
        }
        if (top > 0f) {
            val texts = marks.map { (k) -> markTexts[k] }
            val lefts = ChartMarks.place(centers, texts.map { it?.size?.width?.toFloat() }, width, ChartMarks.GAP_DP.dp.toPx())
            lefts.forEachIndexed { i, l ->
                val text = texts[i] ?: return@forEachIndexed
                if (l == null) return@forEachIndexed
                // A line's mark has a hairline from its label down to its ring.
                ringTops.getOrNull(i)?.takeIf { it > top }?.let { bottom ->
                    drawLine(
                        quiet,
                        Offset(centers[i], top),
                        Offset(centers[i], bottom),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))
                    )
                }
                drawText(text, topLeft = Offset(l, (top - text.size.height) / 2f))
            }
        }
    }
}

/**
 * A chart's `empty` [words] in its plot's place ([ChartPoints.emptyWords]): quiet, in the middle, on
 * up to three lines, as a list's `empty` words are ([QuietLine]). [small]: a 1×1 card's smaller type.
 */
@Composable
internal fun EmptyPlot(words: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            words,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = lookColors().muted,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A plot keeps at least this share of its room when the goal's label is beside it. Less, and the label is left out. */
internal const val GOAL_ROOM = 0.6f

/** The room between the plot and the names under it ([Plot]), in dp, as the two labels under a chart have it. */
private const val NAME_TOP_DP = 2

/** The least room between two names under a plot ([ChartPoints.bottomNames]), in dp. */
private const val NAME_GAP_DP = 8

/** The hairline through a picked slot at [x], from the plot's top to its [floor], 1 dp, in the [quiet] color. */
private fun DrawScope.drawPick(x: Float, floor: Float, quiet: Color) =
    drawLine(quiet, Offset(x, 0f), Offset(x, floor), strokeWidth = 1.dp.toPx())

/**
 * A finger on a plot picks the slot under it: [pick] gets [slotAt] of where it is (a plot's slot, or a
 * day's dot; null where there is none, which keeps the pick as it was), and null when the finger lets
 * go. It runs nothing, and the card's own tap and long-press give way: the plot takes the press, and
 * the lift.
 * - A drag sideways moves along, and is the plot's from the touch slop on, in any way it then goes: a
 *   page's sideways swipe, which sees each move after the cards, gives way to it.
 * - A drag up or down past the touch slop first is the page's scroll: the plot lets go and takes
 *   nothing more of it. So does a drag something under the plot took first.
 */
internal suspend fun PointerInputScope.detectPicks(slotAt: (Offset) -> Int?, pick: (Int?) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    down.consume()
    slotAt(down.position)?.let(pick)
    try {
        var taken = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                change.consume()
                break
            }
            if (!taken) {
                val moved = change.position - down.position
                if (abs(moved.y) > viewConfiguration.touchSlop && abs(moved.y) > abs(moved.x)) break
                taken = abs(moved.x) > viewConfiguration.touchSlop
            }
            if (taken) {
                change.consume()
                slotAt(change.position)?.let(pick)
            } else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) break
        }
    } finally {
        pick(null)
    }
}

/** The goal's line at [y], from the plot's start to [width], above its [floor]: dashed, 1.5 dp, in the [quiet] color. */
private fun DrawScope.drawGoal(y: Float?, width: Float, floor: Float, quiet: Color) {
    if (y == null) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    val half = 0.75.dp.toPx()
    val at = y.coerceIn(half, (floor - half).coerceAtLeast(half))
    drawLine(quiet, Offset(0f, at), Offset(width, at), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
}

/**
 * The height of chart card [spec] on a plugin's page, in dp: its size's, [sizeDp], and at a larger
 * font as much more as its lines of words grow there ([fontGrowthDp]): the value, the label's line,
 * the names under the plot and the callouts over it. So its plot keeps the room it has at the usual
 * font size. A card lower than a large one keeps its size.
 */
@Composable
internal fun pageChartDp(spec: WidgetSpec.Chart, sizeDp: Int): Int {
    if (sizeDp < LARGE_LAYOUT_DP) return sizeDp
    val type = MaterialTheme.typography
    val value = if (spec.value != null) listOf(valueStyle(WidgetSizes.Box.LARGE)) else emptyList()
    val marks = if (spec.style != "dots") listOf(type.labelSmall) else emptyList()
    return sizeDp + fontGrowthDp(value + listOf(type.bodyMedium, type.labelSmall) + marks)
}

/**
 * How much taller lines of [styles] are at the phone's font size than at the usual one, in whole dp:
 * 0 at the usual size ([linesDp]).
 */
@Composable
internal fun fontGrowthDp(styles: List<TextStyle>): Int {
    val usual = styles.sumOf { s -> (if (s.lineHeight.isSp) s.lineHeight.value else s.fontSize.value * 1.25f).toDouble() }
    return (linesDp(*styles.toTypedArray()) - kotlin.math.ceil(usual).toInt()).coerceAtLeast(0)
}
