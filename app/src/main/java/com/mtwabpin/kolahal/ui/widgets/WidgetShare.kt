// LAST_UPDATED: [2026-12-24 Thu 17:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/** The test tags of a share card's bar and of its ring ([ShareBody]). */
internal const val SHARE_BAR_TAG = "share-bar"
internal const val SHARE_RING_TAG = "share-ring"

/** From this height a share card has its parts under one another or in a ring; from this width it has a bar. */
private val SHARE_TALL = 110.dp
private val SHARE_WIDE = 220.dp

/** From this height a card has its ring and a line for each part, with its value: a 2x4 and a 4x4. */
private val SHARE_LISTED = 260.dp

/** The least a part takes of the bar, as a share of the whole, so a tiny one can still be seen. */
private const val LEAST_PART = 0.015f

/** The colors of the parts that name none, in order, after the card's own. */
private val PART_ROLES = listOf(ColorRole.ACCENT, ColorRole.LINK, ColorRole.WARN, ColorRole.BAD, ColorRole.GOOD, ColorRole.INFO)

/**
 * The color role of each part of a share card, from the ones they name (null for none) and the
 * [card]'s own. A part that names none takes the next color no other part has: the card's first,
 * then [PART_ROLES]. Pure.
 */
internal fun shareRoles(named: List<ColorRole?>, card: ColorRole): List<ColorRole> {
    val free = (listOf(card) + PART_ROLES).distinct().filter { it !in named }.ifEmpty { PART_ROLES }
    var next = 0
    return named.map { it ?: free[next++ % free.size] }
}

/** A part as it is drawn: what the plugin gave, and its color. */
private class SharePart(val spec: WidgetSpec.Part, val color: Color)

/**
 * `share`: the parts of a whole, each as long as its share of it.
 * - A wide or large card: one bar, with the card's name and `label` over it and the parts' names and
 *   values under it, as many as fit.
 * - A narrow large card: a ring with `value` and `unit` in it, and the parts' names under it; a tall
 *   one has the name and `label` over it and the parts' values too. A 1x1 has the ring alone.
 * - A tall card one cell wide has each part's value under its name ([NarrowShare]).
 * - A wide card that is tall too, a 4x4: the name and `label`, the ring, and a line for each part.
 * - A part of 0 has its line and no piece of the bar. When every part is 0, "Nothing to show".
 */
@Composable
internal fun ShareBody(spec: WidgetSpec.Share, box: WidgetSizes.Box) {
    val card = LocalCardColor.current ?: spec.base.color ?: ColorRole.ACCENT
    val ground = lookColors(role = colorOf(card)).card
    // Quieter than any color: what is left, or the rest.
    val quiet = lerp(ground, MaterialTheme.colorScheme.onSurfaceVariant, 0.45f)
    val parts = spec.items.zip(shareRoles(spec.items.map { it.color }, card)) { part, role ->
        SharePart(part, if (role == ColorRole.MUTED) quiet else colorOf(role))
    }
    val drawn = parts.filter { it.spec.value > 0f }
    if (drawn.isEmpty()) return QuietLine(WidgetWords.NOTHING, small = box == WidgetSizes.Box.SMALL)
    val type = MaterialTheme.typography
    val smallLine = (linesDp(type.bodySmall) + 4).dp
    val line = (linesDp(type.bodyMedium) + 4).dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        when {
            box == WidgetSizes.Box.LARGE && NarrowCard.isNarrow(w, h) -> NarrowShare(spec, drawn, parts, w, h)

            h >= SHARE_LISTED && w >= SHARE_WIDE -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                ShareHead(spec, w / 2) { NameLine(shownBadge(spec, box), cardRoleColor(spec.base)) }
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) { ShareRing(drawn, spec, minOf(maxWidth, maxHeight)) }
                parts.forEach { PartLine(it, type.bodyMedium, line, Modifier.fillMaxWidth()) }
            }

            h >= SHARE_TALL && w < SHARE_WIDE -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val listed = h >= SHARE_LISTED
                val shown = parts.take(if (listed) 6 else 4)
                val rows = if (listed) shown.size else (shown.size + 1) / 2
                val head = if (listed) (linesDp(type.labelMedium, type.bodySmall) + 8).dp else 0.dp
                if (listed) {
                    NameLine(shownBadge(spec, box), cardRoleColor(spec.base), Modifier.fillMaxWidth())
                    spec.label?.let {
                        Text(
                            cardText(it),
                            Modifier.fillMaxWidth(),
                            style = type.bodySmall,
                            color = lookColors().muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                ShareRing(drawn, spec, minOf(w, h - smallLine * rows - head - 8.dp).coerceAtLeast(48.dp))
                Spacer(Modifier.height(8.dp))
                if (listed) shown.forEach { PartLine(it, type.bodySmall, smallLine, Modifier.fillMaxWidth()) }
                else PartPairs(shown, type.bodySmall, smallLine, gap = 8.dp, values = false)
            }

            w < SHARE_TALL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ShareRing(drawn, spec, minOf(w, h))
            }

            h >= SHARE_TALL -> Column(Modifier.fillMaxSize()) {
                ShareHead(spec, w / 2) { NameLine(shownBadge(spec, box), cardRoleColor(spec.base)) }
                Spacer(Modifier.height(10.dp))
                ShareBar(drawn, 20.dp)
                Spacer(Modifier.height(10.dp))
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val rows = (maxHeight / line).toInt().coerceAtLeast(1)
                    Column { PartPairs(parts.take(rows * 2), type.bodyMedium, line, gap = 20.dp, values = true) }
                }
            }

            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                val headDp = linesDp(type.labelMedium, type.bodySmall) / 2
                if (h >= (headDp + 24).dp) ShareHead(spec, w / 2) { CardName() }
                ShareBar(drawn, 14.dp)
                if (h >= (headDp + linesDp(type.bodySmall) + 30).dp && w >= SHARE_WIDE) PartWords(parts)
            }
        }
    }
}

/**
 * A share one cell wide and two rows or more tall, [width] by [height]: the name and `label`, the
 * ring, and each part's name over its value. A card too low for that leaves out the name and the
 * label, and a lower one the values too.
 */
@Composable
private fun NarrowShare(spec: WidgetSpec.Share, drawn: List<SharePart>, parts: List<SharePart>, width: Dp, height: Dp) {
    val type = MaterialTheme.typography
    val shown = parts.take(6)
    val name = (linesDp(type.bodySmall) + 4).dp
    val value = linesDp(type.labelLarge).dp
    val valued = width + 8.dp + name * shown.size + value * shown.count { it.spec.text != null }
    val lines = narrowLines(height)
    val headed = height >= valued + (linesDp(type.labelMedium) + linesDp(type.bodySmall) * lines).dp + 8.dp
    NarrowStack(centered = true, gap = 0.dp) {
        if (headed) Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            CardName()
            spec.label?.let { NarrowText(cardText(it), type.bodySmall, lookColors().muted, lines) }
        }
        ShareRing(drawn, spec, width)
        Spacer(Modifier.height(8.dp))
        shown.forEach { part ->
            Column(Modifier.fillMaxWidth()) {
                PartLine(part, type.bodySmall, name, Modifier.fillMaxWidth(), values = false)
                if (height >= valued) part.spec.text?.let {
                    Text(it, style = type.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The line over a share card's bar: its [name], and at the end its `label`, at most [most] wide. */
@Composable
private fun ShareHead(spec: WidgetSpec.Share, most: Dp, name: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { name() }
        spec.label?.let {
            Text(
                cardText(it),
                style = MaterialTheme.typography.bodySmall,
                color = lookColors().muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .widthIn(max = most)
            )
        }
    }
}

/** The [parts] in one bar, each as long as its share. */
@Composable
private fun ShareBar(parts: List<SharePart>, height: Dp) {
    val least = parts.map { it.spec.value }.sum() * LEAST_PART
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .testTag(SHARE_BAR_TAG),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        parts.forEach {
            Box(
                Modifier
                    .weight(maxOf(it.spec.value, least))
                    .height(height)
                    .clip(RoundedCornerShape(5.dp))
                    .background(it.color)
            )
        }
    }
}

/** The room at each side of a ring's words, as a share of its width, and the least, where the value is on a line alone in the middle. */
private const val RING_SIDE = 0.17f
private const val RING_LEAST_SIDE = 0.13f

/** The smallest a ring's value gets, in dp: as 8 sp at the usual font size. */
private const val RING_LEAST_TEXT = 8f

/**
 * How large a ring's value is, in dp, in a ring [ringDp] across, where it is [wideDp] wide at a size of [atDp] and too wide
 * for the usual room: as large as the room to the ring's edge lets it be, [atDp] at most, or null where that is under
 * [RING_LEAST_TEXT], so it is cut. Pure.
 */
internal fun ringValueDp(ringDp: Float, wideDp: Float, atDp: Float): Float? =
    (atDp * minOf(1f, ringDp * (1 - 2 * RING_LEAST_SIDE) / wideDp)).takeIf { it >= RING_LEAST_TEXT }

/**
 * The [parts] in a ring from the top, [size] across, with the card's `value` and `unit` in it. A value too wide for the
 * ring at 12 sp, as with large text, has the room to the ring's edge, without the unit, and is as small as it needs
 * to be whole ([ringValueDp]).
 */
@Composable
private fun ShareRing(parts: List<SharePart>, spec: WidgetSpec.Share, size: Dp) {
    Box(
        Modifier
            .size(size)
            .testTag(SHARE_RING_TAG),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val line = this.size.minDimension * 0.1f
            val side = this.size.minDimension - line
            if (side <= 0f) return@Canvas
            val sum = parts.map { it.spec.value }.sum()
            // The round ends reach past an arc by half the line each; the rest is the gap seen.
            val gap = if (parts.size == 1) 0f else Math.toDegrees((line * 1.4f / (side / 2)).toDouble()).toFloat()
            var from = -90f
            parts.forEach {
                val sweep = it.spec.value / sum * 360f
                drawArc(
                    it.color,
                    startAngle = from + gap / 2,
                    sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                    useCenter = false,
                    topLeft = Offset(line / 2, line / 2),
                    size = Size(side, side),
                    style = Stroke(line, cap = StrokeCap.Round),
                )
                from += sweep
            }
        }
        val style = MaterialTheme.typography.titleLarge
        val wide = spec.value?.let { widestText(listOf(it), style.asValue().copy(fontSize = 12.sp)) } ?: 0.dp
        if (spec.value != null && wide > size * (1 - 2 * RING_SIDE)) {
            val density = LocalDensity.current
            val whole = ringValueDp(size.value, wide.value, with(density) { 12.sp.toDp().value })
            Text(
                spec.value,
                // The line's height goes with the size: titleLarge's own would be taller than the ring at large text.
                style = style.asValue().lineHeightInEm().copy(fontSize = with(density) { (whole ?: RING_LEAST_TEXT).dp.toSp() }),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = if (whole != null) TextOverflow.Visible else TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = size * RING_LEAST_SIDE)
            )
        } else Column(Modifier.padding(size * RING_SIDE), horizontalAlignment = Alignment.CenterHorizontally) {
            spec.value?.let { BigText(it, style) }
            if (size >= 84.dp) spec.unit?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = lookColors().muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The dot in a part's color before its name. */
@Composable
private fun PartDot(color: Color) = Box(
    Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(color)
)

/** [parts] in two columns, [gap] apart, each on a line [height] tall. */
@Composable
private fun PartPairs(parts: List<SharePart>, style: TextStyle, height: Dp, gap: Dp, values: Boolean) {
    parts.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            pair.forEach { PartLine(it, style, height, Modifier.weight(1f), values) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** A part's dot and name, and with [values] its text at the line's end. */
@Composable
private fun PartLine(part: SharePart, style: TextStyle, height: Dp, modifier: Modifier, values: Boolean = true) {
    Row(
        modifier.height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PartDot(part.color)
        Text(cardText(part.spec.label), Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (values) part.spec.text?.let {
            Text(it, style = style, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

/** The parts of a wide card on one line, one after the other: as many as fit whole. */
@Composable
private fun PartWords(parts: List<SharePart>) {
    val style = MaterialTheme.typography.bodySmall
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), maxLines = 1) {
        parts.forEach { part ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PartDot(part.color)
                Text(cardText(part.spec.label), style = style, maxLines = 1, softWrap = false)
                part.spec.text?.let { Text(it, style = style, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
            }
        }
    }
}
