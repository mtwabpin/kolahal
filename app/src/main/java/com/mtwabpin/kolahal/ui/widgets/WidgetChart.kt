/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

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
    when (box) {
        WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
            // The value on its own line with its label under it, as a stat has them.
            if (value != null) BadgedLine(badge, color, Modifier.fillMaxWidth()) { BigText(value, valueStyle(box)) }
            if (label != null) BadgedLine(badge.takeIf { value == null }, color, Modifier.fillMaxWidth()) {
                Text(
                    label,
                    style = type.bodyMedium,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Plot(
                spec.points,
                bars,
                spec.min,
                spec.max,
                color,
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                surface,
                shown = ChartMarks.shown(spec, box)
            )
            if (spec.labels.isNotEmpty()) Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            ) {
                Text(spec.labels.first(), style = type.labelSmall, color = muted, maxLines = 1)
                Spacer(Modifier.weight(1f))
                if (spec.labels.size > 1) Text(
                    spec.labels.last(),
                    style = type.labelSmall,
                    color = muted,
                    maxLines = 1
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
                color,
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                surface,
                shown = ChartMarks.shown(spec, box)
            )
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (value != null) BigText(value, type.titleMedium)
            Plot(
                spec.points,
                bars,
                spec.min,
                spec.max,
                color,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                surface
            )
        }
    }
}

/**
 * The color of a chart's older bars, or older pills, in [role]: lighter, so the latest, in full
 * color, is the news. Plain's and Tonal's bars, and Bold's and Shape's pills ([PillChart]).
 */
internal fun olderBars(role: Color): Color = role.copy(alpha = 0.4f)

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
) {
    val hairline = MaterialTheme.colorScheme.outlineVariant
    val goal = shown.goal
    val scale = remember(points, bars, min, max, goal?.value) {
        WidgetWords.scale(points, min, max, bars, goal?.value)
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
    Canvas(modifier) {
        if (points.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas
        val (low, high) = scale
        val line = 2.dp.toPx()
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
        val goalY: Float?
        val ringTops = mutableListOf<Float>()
        if (bars) {
            // 4 dp between bars, less when there are many: a bar keeps two thirds of its slot.
            val slot = width / points.size
            val gap = minOf(4.dp.toPx(), slot / 3)
            val thick = (slot - gap).coerceIn(1f, 24.dp.toPx())
            val round = CornerRadius(minOf(5.dp.toPx(), thick / 2))
            val tall = size.height - top
            val marked = marks.map { (_, m) -> m.at - 1 }.toSet()
            // The latest bar is in full color, the others lighter: the latest value is the news. A marked one is in full color too.
            val before = Path()
            val latest = Path()
            points.forEachIndexed { i, v ->
                val x = i * slot + (slot - thick) / 2
                // A value at the bottom of the scale still shows as a sliver.
                val barTop = (top + tall * (1f - level(v))).coerceAtMost(size.height - line)
                (if (i == points.lastIndex || i in marked) latest else before).addRoundRect(
                    RoundRect(
                        Rect(
                            x,
                            barTop,
                            x + thick,
                            size.height
                        ), topLeft = round, topRight = round
                    )
                )
            }
            drawPath(before, olderBars(color))
            drawPath(latest, color)
            drawLine(
                hairline,
                Offset(0f, size.height),
                Offset(width, size.height),
                strokeWidth = 1.dp.toPx()
            )
            centers = marks.map { (_, m) -> (m.at - 1) * slot + slot / 2 }
            goalY = goal?.let { top + tall * (1f - level(it.value)) }
        } else {
            val dot = 4.dp.toPx()
            // Room for the dot and its ring at the end, the top and the bottom.
            val pad = dot + line
            val left = line / 2
            val right = (width - pad).coerceAtLeast(left)
            val tall = (size.height - top - 2 * pad).coerceAtLeast(0f)
            fun x(i: Int) =
                if (points.size == 1) right else left + (right - left) * i / (points.size - 1)

            fun y(v: Float) = top + pad + tall * (1f - level(v))
            if (points.size > 1) {
                val path = Path()
                val wash = Path()
                wash.moveTo(left, size.height)
                points.forEachIndexed { i, v ->
                    if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
                    wash.lineTo(x(i), y(v))
                }
                wash.lineTo(right, size.height)
                wash.close()
                if (soft) drawPath(
                    wash,
                    Brush.verticalGradient(
                        listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0f)),
                        startY = pad,
                        endY = size.height
                    )
                )
                else drawPath(wash, color.copy(alpha = 0.2f))
                drawPath(
                    path,
                    color,
                    style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            goalY = goal?.let { y(it.value) }
            drawGoal(goalY, width, quiet)
            // A ring on each marked point, in the line's color, clear of the line.
            val ring = 4.5.dp.toPx()
            marks.forEach { (_, m) ->
                val at = Offset(x(m.at - 1), y(points[m.at - 1]))
                drawCircle(surface, radius = ring, center = at)
                drawCircle(color, radius = ring, center = at, style = Stroke(width = line))
                ringTops += at.y - ring - 1.dp.toPx()
            }
            val end = Offset(x(points.lastIndex), y(points.last()))
            drawCircle(surface, radius = dot + line, center = end)
            drawCircle(color, radius = dot, center = end)
            centers = marks.map { (_, m) -> x(m.at - 1) }
        }
        if (bars) drawGoal(goalY, width, quiet)
        label?.let {
            val gy = goalY ?: return@let
            drawText(it, topLeft = Offset(width + beside, (gy - it.size.height / 2f).coerceIn(0f, (size.height - it.size.height).coerceAtLeast(0f))))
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

/** A plot keeps at least this share of its room when the goal's label is beside it. Less, and the label is left out. */
internal const val GOAL_ROOM = 0.6f

/** The goal's line at [y], from the plot's start to [width]: dashed, 1.5 dp, in the [quiet] color. */
private fun DrawScope.drawGoal(y: Float?, width: Float, quiet: Color) {
    if (y == null) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    val half = 0.75.dp.toPx()
    val at = y.coerceIn(half, (size.height - half).coerceAtLeast(half))
    drawLine(quiet, Offset(0f, at), Offset(width, at), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
}
