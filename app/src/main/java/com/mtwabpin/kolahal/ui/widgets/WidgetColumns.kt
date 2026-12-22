// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/** The test tag of the level bar of a column ([ColumnsBody]). */
internal const val COLUMN_LEVEL_TAG = "column-level"

/** Under this width the columns stand closer and their type is smaller: a 2x2 card. */
private val NARROW_COLUMNS = 200.dp

/** The least width of a column, and the width past which a long text is cut rather than given more room. */
private val COLUMN_LEAST = 18.dp
private val COLUMN_ENOUGH = 48.dp

/** From this height a column without a level has room for an icon beside its value. */
private val ICON_FROM = 72.dp

/** The corners of a level bar. */
private val LEVEL_SHAPE = RoundedCornerShape(4.dp)

/**
 * The first of [count] columns drawn where [fit] of them fit: the one before the current one ([now],
 * -1 for none), so the card shows what comes next. Pure.
 */
internal fun columnsFrom(count: Int, fit: Int, now: Int): Int = (now - 1).coerceIn(0, (count - fit).coerceAtLeast(0))

/**
 * `columns`: up to twelve moments side by side, such as hours or days, with the current one filled.
 * - As many as fit whole are drawn, from the one before the current one ([columnsFrom]); the card's
 *   description still says them all.
 * - From the top: its name, its icon, its level as an upright bar, its value and its detail. The level
 *   and the detail are for a large card. Where a column is low, the icon gives way to the value.
 * - When any column has a level, all have a bar, so they line up.
 * - A card much taller than wide ([isTall]) has them as rows, one under the other, with the level
 *   lying under the words ([MomentRow]): more of them fit so.
 */
@Composable
internal fun ColumnsBody(spec: WidgetSpec.Columns, box: WidgetSizes.Box) {
    val items = spec.items
    val large = box == WidgetSizes.Box.LARGE
    val type = MaterialTheme.typography
    val page = LocalOnPage.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (large) NameLine(shownBadge(spec, box), cardRoleColor(spec.base))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (large && !page && isTall(maxWidth, maxHeight)) return@BoxWithConstraints MomentRows(spec, maxWidth, maxHeight)
            val narrow = maxWidth < NARROW_COLUMNS
            val gap = if (narrow) 3.dp else 4.dp
            val valueStyle = columnStyle(
                (if (narrow) type.labelLarge.copy(fontSize = 13.sp) else type.titleSmall).copy(fontWeight = FontWeight.Bold)
            )
            val widest = maxOf(
                widestText(items.map { it.top }, columnStyle(type.labelMedium)),
                widestText(items.mapNotNull { it.value }, valueStyle),
                if (large) widestText(items.mapNotNull { it.detail }, columnStyle(type.bodySmall)) else 0.dp,
            )
            // A column has 1 dp at each side of its texts.
            val least = (widest + 2.dp).coerceIn(COLUMN_LEAST, COLUMN_ENOUGH * LocalDensity.current.fontScale.coerceAtLeast(1f))
            val fit = ((maxWidth + gap) / (least + gap)).toInt().coerceIn(1, items.size)
            val from = columnsFrom(items.size, fit, items.indexOfFirst { it.now })
            val leveled = large && items.any { it.level != null }
            val low = maxHeight < ICON_FROM
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                items.subList(from, from + fit).forEach {
                    MomentColumn(
                        it, spec, valueStyle, narrow, large, leveled, low, Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

/** The room at each side of a row's words, and between them ([MomentRow]). */
private val ROW_SIDE = 4.dp

/** The tallest a row gets past its words, so a few moments don't stand far apart. */
private val ROW_SPARE = 20.dp

/**
 * The moments of a columns card much taller than wide, [width] by [height], as rows from the one
 * before the current one, as many as fit. The value goes under the name where the two don't fit on
 * one line; the icon and the detail are drawn where every row has room for them.
 */
@Composable
private fun MomentRows(spec: WidgetSpec.Columns, width: Dp, height: Dp) {
    val type = MaterialTheme.typography
    val items = spec.items
    val top = columnStyle(type.labelMedium)
    val value = columnStyle(type.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
    val detail = columnStyle(type.bodySmall)
    val room = width - ROW_SIDE * 2
    val tops = widestText(items.map { it.top }, top)
    val values = widestText(items.mapNotNull { it.value }, value)
    val details = widestText(items.mapNotNull { it.detail }, detail)
    val lined = tops + ROW_SIDE + values <= room
    val words = if (lined) tops + ROW_SIDE + values else maxOf(tops, values)
    val icons = items.any { it.icon != null } && words + ROW_SIDE + ROW_ICON <= room
    val detailed = lined && details > 0.dp && words + (if (icons) ROW_SIDE + ROW_ICON else 0.dp) + ROW_SIDE * 2 + details <= room
    val leveled = items.any { it.level != null }
    val wordsDp = if (lined) maxOf(linesDp(top), linesDp(value)) else linesDp(top) + if (values > 0.dp) linesDp(value) else 0
    val least = maxOf(wordsDp.dp, if (icons) ROW_ICON else 0.dp) + 6.dp + if (leveled) 8.dp else 0.dp
    val gap = 3.dp
    val fit = ((height + gap) / (least + gap)).toInt().coerceIn(1, items.size)
    val from = columnsFrom(items.size, fit, items.indexOfFirst { it.now })
    val tall = minOf((height - gap * (fit - 1)) / fit, least + ROW_SPARE)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        items.subList(from, from + fit).forEach {
            MomentRow(
                it, spec, top, value, detail, lined, icons, detailed, leveled,
                Modifier
                    .fillMaxWidth()
                    .height(tall)
            )
        }
    }
}

/** The width of a row's icon ([MomentRow]). */
private val ROW_ICON = 18.dp

/** One moment as a row ([MomentRows]). The current one is filled in the card's color. */
@Composable
private fun MomentRow(
    item: WidgetSpec.Moment,
    spec: WidgetSpec.Columns,
    top: TextStyle,
    value: TextStyle,
    detail: TextStyle,
    lined: Boolean,
    icon: Boolean,
    detailed: Boolean,
    leveled: Boolean,
    modifier: Modifier,
) {
    val card = cardRoleColor(spec.base)
    val colors = lookColors(role = card)
    val now = item.now
    val mark = if (now) colors.onAccent else item.color?.let { colorOf(it) } ?: card
    val ink = if (now) colors.onAccent else colors.content
    val quiet = if (now) colors.onAccent else colors.muted
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (now) card else Color.Transparent)
            .padding(horizontal = ROW_SIDE),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ROW_SIDE)) {
            Column(Modifier.weight(1f)) {
                ColumnText(item.top, top, quiet)
                if (!lined) item.value?.let { ColumnText(it, value, ink) }
            }
            if (icon) item.icon?.let { WidgetIconText(it, MaterialTheme.typography.titleMedium, mark, ROW_ICON) }
            if (detailed) item.detail?.let { ColumnText(it, detail, quiet) }
            if (lined) item.value?.let { ColumnText(it, value, ink) }
        }
        if (leveled) Box(
            Modifier
                .padding(top = 2.dp)
                .fillMaxWidth()
                .height(5.dp)
                .clip(LEVEL_SHAPE)
                .background(mark.copy(alpha = if (now) 0.35f else 0.22f))
                .testTag(COLUMN_LEVEL_TAG)
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(item.level ?: 0f)
                    .clip(LEVEL_SHAPE)
                    .background(mark)
            )
        }
    }
}

/** One column of a columns card ([ColumnsBody]). The current one is filled in the card's color. */
@Composable
private fun MomentColumn(
    item: WidgetSpec.Moment,
    spec: WidgetSpec.Columns,
    valueStyle: TextStyle,
    narrow: Boolean,
    large: Boolean,
    leveled: Boolean,
    low: Boolean,
    modifier: Modifier,
) {
    val card = cardRoleColor(spec.base)
    val colors = lookColors(role = card)
    val now = item.now
    val mark = if (now) colors.onAccent else item.color?.let { colorOf(it) } ?: card
    val ink = if (now) colors.onAccent else colors.content
    val quiet = if (now) colors.onAccent else colors.muted
    val type = MaterialTheme.typography
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (now) card else Color.Transparent)
            .padding(horizontal = 1.dp, vertical = if (large) 6.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        ColumnText(item.top, columnStyle(type.labelMedium), quiet)
        if (item.icon != null && (item.value == null || !low)) {
            WidgetIconText(item.icon, type.titleMedium, mark, if (narrow) 18.dp else 22.dp)
        }
        if (leveled) Box(
            Modifier
                .padding(vertical = 3.dp)
                .weight(1f)
                .width(8.dp)
                .clip(LEVEL_SHAPE)
                .background(mark.copy(alpha = if (now) 0.35f else 0.22f))
                .testTag(COLUMN_LEVEL_TAG),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(item.level ?: 0f)
                    .clip(LEVEL_SHAPE)
                    .background(mark)
            )
        }
        item.value?.let { ColumnText(it, valueStyle, ink) }
        if (large) item.detail?.let { ColumnText(it, columnStyle(type.bodySmall), quiet) }
    }
}

/** [style] with digits of one width, so the columns' figures line up. */
private fun columnStyle(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")

/** One line of a column, cut with "…" where it is wider than the column. */
@Composable
private fun ColumnText(text: String, style: TextStyle, color: Color) {
    Text(cardText(text), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
