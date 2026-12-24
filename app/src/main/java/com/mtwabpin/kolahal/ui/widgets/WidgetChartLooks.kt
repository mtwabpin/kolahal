// LAST_UPDATED: [2026-12-24 Thu 15:58]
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

// ---- chart -----------------------------------------------------------------------------------

/** `chart` in Bold, Split or Shape ([ChartBody] draws Plain and Tonal). Shape has no badge. */
@Composable
internal fun ChartLook(
    spec: WidgetSpec.Chart,
    box: WidgetSizes.Box,
    look: WidgetLook,
    color: Color
) {
    when {
        look == WidgetLook.BOLD -> BoldChart(spec, box, color)
        look == WidgetLook.SPLIT -> SplitChart(spec, box, color)
        LocalCardShaped.current -> ShapedChart(spec, box, color)
        else -> ShapeBesideChart(spec, box, color)
    }
}

/** From this width, a large card has a chart's value and its plot side by side. Under it, the plot goes under the value. */
internal val CHART_SIDE_FROM = 260.dp

/**
 * Bold's chart: the title small, the value as big as it fits in the role's color with its label,
 * and the points as round pills, the latest in the role's color. A role too dark or too light to
 * read on the card (a habit's dark green on a dark theme) gives the value the text color instead.
 * A wide large card has the pills beside the value, with the first and the last label under them. A chart of dots has its dots
 * where the pills go ([Dots]): a calendar in a large card, the last seven days in the others.
 * A badge is at the end of the title's line, at the top; it goes when the title leaves no room for
 * it ([BadgedLine]). A small card has none.
 * A goal is a dashed line across the pills, without its label, and marks are left out
 * ([ChartMarks.goalOnly]). A small card has neither. Of series, the first is drawn, without a
 * legend: a pill holds one number. A tall, narrow card has the label on more lines, and the last
 * label alone under the pills.
 */
@Composable
private fun BoldChart(spec: WidgetSpec.Chart, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.BOLD, color)
    // The value in the role's hue, moved just far enough to read on the card at 3:1 ([valueInk]).
    val ink = valueInk(color, c.card)
    val title = LocalUntitled.current
    val badge = spec.cardBadge
    val top: @Composable () -> Unit = {
        BadgedLine(badge, color, Modifier.fillMaxWidth()) { SmallTitle(title, c.content) }
    }
    val page = LocalOnPage.current
    val bars = spec.style == "bars"
    val rest = olderBars(color)
    val zones = zoneInks(spec.zones)
    val labelStyle = type.labelLargeEmphasized
    val plot: @Composable (List<String>, Dp, Dp, Modifier) -> Unit =
        { labels, thick, gap, modifier ->
            if (spec.style == "dots") Dots(
                spec,
                color,
                weeks = box == WidgetSizes.Box.LARGE,
                modifier
            )
            else PillChart(
                spec.points,
                bars,
                spec.min,
                spec.max,
                color,
                rest,
                labels,
                thick,
                gap,
                modifier,
                goal = ChartMarks.goalOnly(spec, box).goal?.value,
                zones = zones,
                empty = ChartPoints.emptyWords(spec),
                highlight = spec.highlight,
            )
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val valueWidth = min(maxWidth * 0.36f, 130.dp)
        val narrow = !page && NarrowCard.isNarrow(maxWidth, maxHeight)
        val lines = if (narrow) narrowLines(maxHeight) else 1
        when {
            box == WidgetSizes.Box.LARGE && maxWidth >= CHART_SIDE_FROM -> Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(valueWidth)
                        .fillMaxHeight()
                ) {
                    top()
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomStart
                    ) { spec.value?.let { BoldText(it, 92.sp, ink) } }
                    spec.label?.let {
                        Text(
                            it,
                            style = labelStyle,
                            color = c.content,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
                plot(
                    spec.labels,
                    18.dp,
                    11.dp,
                    Modifier
                        .padding(start = 16.dp)
                        .weight(1f)
                        .fillMaxHeight()
                )
            }

            box == WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
                if (narrow) WrappedTitle(title, c.content) else top()
                spec.value?.let { BoldText(it, 48.sp, ink, Modifier.padding(top = 6.dp)) }
                if (narrow) {
                    spec.label?.let { NarrowText(AnnotatedString(it), type.labelMediumEmphasized, c.content, lines, Modifier.padding(top = 2.dp)) }
                    StackBadge(badge, color)
                } else spec.label?.let {
                    Text(
                        it,
                        style = labelStyle,
                        color = c.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                plot(
                    if (narrow) lastAlone(spec.labels) else spec.labels,
                    14.dp,
                    8.dp,
                    Modifier
                        .padding(top = 8.dp)
                        .weight(1f)
                        .fillMaxWidth()
                )
            }

            box == WidgetSizes.Box.WIDE -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                ) {
                    top()
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomStart
                    ) { spec.value?.let { BoldText(it, 56.sp, ink) } }
                }
                plot(
                    emptyList(),
                    12.dp,
                    6.dp,
                    Modifier
                        .padding(start = 12.dp)
                        .weight(0.55f)
                        .fillMaxHeight()
                )
            }

            else -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                spec.value?.let { BoldText(it, 32.sp, ink) }
                plot(
                    emptyList(),
                    8.dp,
                    4.dp,
                    Modifier
                        .padding(top = 4.dp)
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

/** [labels] for a plot one cell wide: the last alone, at the end. The first has no room beside it. */
private fun lastAlone(labels: List<String>): List<String> = if (labels.size > 1) listOf("", labels.last()) else labels

/**
 * Split's chart: a tile with the title, the value and its label beside (or over) a tile with the
 * plot, and the first and the last label under the plot. A chart of dots has its dots in the
 * plot's tile ([Dots]): a calendar in a large card, the last seven days in the others.
 * A badge is at the top end of the value's tile, after the title. A small card has none.
 * Marks and a goal are drawn as in Plain, in the plot's tile ([ChartMarks.shown]), and so are
 * series ([ChartLines]). A large card's legend ([ChartLegend]) takes the label's place in the
 * value's tile when the tiles are one over the other (a 2×2); side by side (a 4×2) the value's tile
 * is too narrow, so it is at the top end of the plot's tile. In a tall, narrow card the value's tile
 * has the title, the value, the label and the series one under the other, and the plot's the last
 * label alone.
 */
@Composable
private fun SplitChart(spec: WidgetSpec.Chart, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SPLIT, color)
    val title = LocalUntitled.current
    val bars = spec.style == "bars"
    val dots = spec.style == "dots"
    val gap = SplitCorners.GAP
    val small = box == WidgetSizes.Box.SMALL
    val cardRole = spec.base.color ?: StyledText.ColorRole.ACCENT
    val lines = ChartLines.shown(spec, box, cardRole)
    val ink = ChartLines.lines(spec, cardRole).firstOrNull()?.let { colorOf(it.role) } ?: color
    val others = otherInks(lines)
    val zones = zoneInks(spec.zones)
    val labels: @Composable (List<String>) -> Unit = { shown ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Text(
                shown.first(),
                style = type.labelSmall,
                color = c.muted,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            if (shown.size > 1) Text(
                shown.last(),
                style = type.labelSmall,
                color = c.muted,
                maxLines = 1
            )
        }
    }
    val valueTile: @Composable (Modifier, Shape, TextStyle, Boolean) -> Unit = { modifier, shape, style, legend ->
        Tile(shape, c.tile, modifier) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (small) 8.dp else 14.dp,
                        vertical = if (box == WidgetSizes.Box.LARGE) 10.dp else 8.dp
                    ),
                verticalArrangement = if (small) Arrangement.Center else Arrangement.Top,
                horizontalAlignment = if (small) Alignment.CenterHorizontally else Alignment.Start
            ) {
                if (!small) {
                    BadgedLine(spec.cardBadge, color, Modifier.fillMaxWidth()) {
                        Text(
                            title.orEmpty(),
                            style = type.labelMediumEmphasized,
                            color = c.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                spec.value?.let { BigText(it, style) }
                // The legend in the label's place: a screen reader still hears the label.
                if (!small && legend) ChartLegend(lines, bars, c.muted, gap = 8.dp)
                else if (!small) spec.label?.let {
                    Text(
                        it,
                        style = type.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    val plotTile: @Composable (Modifier, Shape, Boolean, Boolean) -> Unit = { modifier, shape, legend, narrow ->
        Tile(shape, c.tile, modifier) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (narrow) 10.dp else 14.dp,
                        end = if (narrow) 10.dp else 14.dp,
                        top = if (small) 8.dp else 16.dp,
                        bottom = if (small) 8.dp else 10.dp
                    )
            ) {
                if (legend) ChartLegend(
                    lines,
                    bars,
                    c.muted,
                    Modifier
                        .align(Alignment.End)
                        .padding(bottom = 6.dp)
                )
                if (dots) Dots(
                    spec,
                    color,
                    weeks = box == WidgetSizes.Box.LARGE,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                else Plot(
                    spec.points,
                    bars,
                    spec.min,
                    spec.max,
                    ink,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    surface = c.tile,
                    shown = ChartMarks.shown(spec, box),
                    others = others,
                    zones = zones,
                    empty = ChartPoints.emptyWords(spec),
                    highlight = spec.highlight,
                )
                // Dots have the days of the week instead.
                if (!dots && box == WidgetSizes.Box.LARGE && spec.labels.isNotEmpty() && ChartPoints.emptyWords(spec) == null) {
                    labels(if (narrow) lastAlone(spec.labels) else spec.labels)
                }
            }
        }
    }
    val page = LocalOnPage.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val valueWidth = min(maxWidth * 0.36f, 124.dp)
        val legend = ChartLines.legend(spec, box, maxWidth.value, CHART_SIDE_FROM.value)
        when {
            box == WidgetSizes.Box.LARGE && maxWidth >= CHART_SIDE_FROM -> Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                valueTile(
                    Modifier
                        .width(valueWidth)
                        .fillMaxHeight(),
                    SplitCorners.inRow(0, 2),
                    type.displaySmall.copy(fontSize = 52.sp),
                    false
                )
                plotTile(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(), SplitCorners.inRow(1, 2), legend != ChartLines.Legend.NONE, false
                )
            }

            box == WidgetSizes.Box.LARGE && !page && NarrowCard.isNarrow(maxWidth, maxHeight) -> {
                val most = narrowLines(maxHeight)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    Tile(
                        SplitCorners.inColumn(0, 2),
                        c.tile,
                        Modifier
                            .fillMaxWidth()
                            // Two rows: the value's tile needs a little more than half for a name on two lines.
                            .weight(if (narrowLong(this@BoxWithConstraints.maxHeight)) 1f else 1.4f)
                    ) {
                        NarrowStack(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), must = if (title == null || spec.value == null) 0 else 1) {
                            WrappedTitle(title, c.content)
                            spec.value?.let { BigText(it, type.headlineMedium) }
                            spec.label?.let { NarrowText(AnnotatedString(it), type.bodySmall, c.muted, most) }
                            if (legend != ChartLines.Legend.NONE) lines.forEach { ChartLegend(listOf(it), bars, c.muted, narrow = true) }
                            StackBadge(spec.cardBadge, color)
                        }
                    }
                    plotTile(
                        Modifier
                            .fillMaxWidth()
                            .weight(1.1f), SplitCorners.inColumn(1, 2), false, true
                    )
                }
            }

            box == WidgetSizes.Box.LARGE -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                valueTile(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    SplitCorners.inColumn(0, 2),
                    type.headlineMedium,
                    legend != ChartLines.Legend.NONE
                )
                plotTile(
                    Modifier
                        .fillMaxWidth()
                        .weight(1.1f), SplitCorners.inColumn(1, 2), false, false
                )
            }

            box == WidgetSizes.Box.WIDE -> Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                valueTile(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    SplitCorners.inRow(0, 2),
                    type.headlineSmall,
                    false
                )
                plotTile(
                    Modifier
                        .weight(1.2f)
                        .fillMaxHeight(), SplitCorners.inRow(1, 2), false, false
                )
            }

            else -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                valueTile(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    SplitCorners.inColumn(0, 2),
                    type.titleLarge,
                    false
                )
                plotTile(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f), SplitCorners.inColumn(1, 2), false, false
                )
            }
        }
    }
}

/**
 * Shape's chart in a card that is a cookie: the value and its label. A chart without a value has
 * its plot in the cookie, or its dots ([Dots]). A habit's week is a flower instead ([HabitFlower]).
 * A large card has the plugin's note under them ([ShapeNote]).
 */
@Composable
private fun ShapedChart(spec: WidgetSpec.Chart, box: WidgetSizes.Box, color: Color) {
    if (ShapeSteps.weekFlower(spec.style, spec.points)) return HabitFlower(spec, box, color)
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, color)
    val small = box == WidgetSizes.Box.SMALL
    val value = spec.value
    ShapeLines {
        if (value != null) {
            BigText(
                value,
                if (small) type.titleLarge else type.displayMedium.copy(fontSize = 46.sp)
            )
            if (!small) spec.label?.let {
                Text(
                    it,
                    style = type.labelMediumEmphasized,
                    color = c.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        } else if (spec.style == "dots") {
            Dots(
                spec, color, weeks = !small, Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            Plot(
                spec.points,
                spec.style == "bars",
                spec.min,
                spec.max,
                color,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                surface = c.shapeFill,
                zones = zoneInks(spec.zones),
                empty = ChartPoints.emptyWords(spec),
                highlight = spec.highlight,
            )
        }
        // The plugin's note ("Done today", "42 today") as the last line, where Plain has it at the foot.
        if (!small) ShapeNote(spec.base, c.shapeFill, Modifier.padding(top = 4.dp))
    }
}

/**
 * Shape's chart in a wide card: the value in a cookie or the shape chosen for the card ([cardShape]), with its label in a large one, and beside
 * it the points: round pills for bars, the latest in the role's color, or the line, or dots
 * ([Dots]): a calendar in a large card, the last seven days in a 1-row one.
 * A goal is a dashed line across the pills or the line, without its label, and marks are left out
 * ([ChartMarks.goalOnly]). Of series, the first is drawn ([WidgetSpec.Chart.points]), without a
 * legend. In a tall, narrow card the shape has the value alone, and the label is under it, over the
 * points. A 2x4 has the shape over the points, as wide as the card.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeBesideChart(spec: WidgetSpec.Chart, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, color)
    NarrowOr(box, narrow = { BesideShapeChart(spec, box, color, type, c, narrowLines(maxHeight)) }) { BesideShapeChart(spec, box, color, type, c, 0) }
}

/** [ShapeBesideChart]'s shape and points. [narrow] is 0, or in a tall, narrow card the most lines of the label. */
@Composable
private fun BesideShapeChart(spec: WidgetSpec.Chart, box: WidgetSizes.Box, color: Color, type: Typography, c: LookColors, narrow: Int) {
    val large = box == WidgetSizes.Box.LARGE
    BesideShape(cardShape(), c.shapeFill, tall = true, inShape = { side ->
        Column(
            Modifier.padding(horizontal = side / 7),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            spec.value?.let { BigText(it, shapeValueStyle(side)) }
            if (large && narrow == 0) spec.label?.let {
                Text(
                    it,
                    style = type.labelMediumEmphasized,
                    color = c.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // A large card has the plugin's note ("Done today") under them, where Plain has it at the foot.
            if (large && narrow == 0) ShapeNote(spec.base, c.shapeFill, Modifier.padding(top = 2.dp))
        }
    }) {
        if (narrow > 0) {
            (spec.label ?: LocalUntitled.current)?.let {
                NarrowText(AnnotatedString(it), type.labelMediumEmphasized, c.content, narrow, Modifier.padding(bottom = 4.dp))
            }
        } else if (!large) (spec.label ?: LocalUntitled.current)?.let {
            Text(
                it,
                style = type.labelMediumEmphasized,
                color = c.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        if (spec.style == "bars") {
            PillChart(
                spec.points,
                true,
                spec.min,
                spec.max,
                color,
                olderBars(color),
                if (narrow > 0) lastAlone(spec.labels) else if (large) spec.labels else emptyList(),
                14.dp,
                8.dp,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                goal = ChartMarks.goalOnly(spec, box).goal?.value,
                zones = zoneInks(spec.zones),
                empty = ChartPoints.emptyWords(spec),
                highlight = spec.highlight,
            )
        } else if (spec.style == "dots") {
            Dots(
                spec, color, weeks = large, Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            Plot(
                spec.points,
                false,
                spec.min,
                spec.max,
                color,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                surface = c.card,
                shown = ChartMarks.goalOnly(spec, box),
                empty = ChartPoints.emptyWords(spec),
                highlight = spec.highlight,
            )
            if (large && spec.labels.isNotEmpty() && ChartPoints.emptyWords(spec) == null) Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                if (narrow == 0 || spec.labels.size == 1) Text(spec.labels.first(), style = type.labelSmall, color = c.muted, maxLines = 1)
                Spacer(Modifier.weight(1f))
                if (spec.labels.size > 1) Text(
                    spec.labels.last(),
                    style = type.labelSmall,
                    color = c.muted,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Bold's chart, and Shape's beside its value: a round-ended pill for each point, at most [thick]
 * wide with [gap] between, grouped at the end of the room. The latest pill is in [accent], the
 * others in [rest]. The first and the last of [labels] are under the group's ends, the last in
 * bold. A line's points get a scale with room under the lowest, so each pill shows its height.
 * A [goal] is a dashed line across the pills in the quiet color, on their scale, which takes it in.
 * With [zones], a bar's pill is in its value's zone's color ([inkOf]), lighter when it is not the latest.
 * With [empty], a chart's words for a plot with nothing to draw ([ChartPoints.emptyWords]), those words
 * take the pills' place ([EmptyPlot]). Without [highlight], a chart's own, every pill is in [accent]
 * ([ChartMarks.full]).
 */
@Composable
private fun PillChart(
    points: List<Float>,
    bars: Boolean,
    min: Float?,
    max: Float?,
    accent: Color,
    rest: Color,
    labels: List<String>,
    thick: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
    goal: Float? = null,
    zones: List<ZoneInk> = emptyList(),
    empty: String? = null,
    highlight: Boolean = true,
) {
    if (empty != null) {
        EmptyPlot(empty, modifier)
        return
    }
    val type = MaterialTheme.typography
    val quiet = lookColors().muted
    val scale = remember(points, bars, min, max, goal) {
        val (low, high) = WidgetWords.scale(points, min, max, bars, goal)
        if (bars) low to high else (low - (high - low) / 3) to high
    }
    BoxWithConstraints(modifier) {
        val n = points.size.coerceAtLeast(1)
        val full = thick * n + gap * (n - 1)
        val factor = if (full > maxWidth) maxWidth / full else 1f
        val pill = thick * factor
        val space = gap * factor
        val group = full * factor
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.End) {
            Canvas(
                Modifier
                    .width(group)
                    .weight(1f)
            ) {
                if (points.isEmpty() || size.height <= 0f) return@Canvas
                val (low, high) = scale
                val p = pill.toPx()
                val s = space.toPx()
                val round = CornerRadius(p / 2)
                points.forEachIndexed { i, v ->
                    // A value at the bottom of the scale is still a round dot.
                    val h = PillPlot.pillHeight(size.height, WidgetWords.fraction(v - low, high - low), p)
                    val full = ChartMarks.full(i == points.lastIndex, highlight)
                    val own = if (bars && zones.isNotEmpty()) zones.inkOf(v, accent) else null
                    drawRoundRect(
                        when {
                            own != null -> if (full) own else olderBars(own)
                            full -> accent
                            else -> rest
                        },
                        Offset(i * (p + s), size.height - h),
                        Size(p, h),
                        round
                    )
                }
                goal?.let {
                    val y = PillPlot.goalY(
                        size.height * (1f - WidgetWords.fraction(it - low, high - low)),
                        size.height,
                        0.75.dp.toPx()
                    )
                    drawLine(
                        quiet,
                        Offset(0f, y),
                        Offset(size.width, y),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                    )
                }
            }
            if (labels.isNotEmpty()) Row(
                Modifier
                    .width(group)
                    .padding(top = 4.dp)
            ) {
                Text(
                    labels.first(),
                    style = type.labelSmall,
                    color = lookColors().muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.weight(1f))
                if (labels.size > 1) Text(
                    labels.last(),
                    style = type.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}


/**
 * Where a pill chart's marks go on a plot [plot] pixels high. The plot can be lower than one pill
 * when the text above takes nearly the whole card (a large font size): the marks then fit the plot.
 */
internal object PillPlot {
    /** A pill's height for a value at [fraction] of the scale: at least one [pill] wide, so a low value is a round dot. */
    fun pillHeight(plot: Float, fraction: Float, pill: Float): Float =
        (plot * fraction).coerceIn(minOf(pill, plot), plot)

    /** The goal line's [y], kept [half] its width inside the plot. */
    fun goalY(y: Float, plot: Float, half: Float): Float =
        y.coerceIn(half, (plot - half).coerceAtLeast(half))
}
