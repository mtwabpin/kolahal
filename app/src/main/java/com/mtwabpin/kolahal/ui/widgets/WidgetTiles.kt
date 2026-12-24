// LAST_UPDATED: [2026-12-24 Thu 16:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The room between two tiles, and between the name line and the tiles, in dp. */
private const val TILE_GAP_DP = 6f

/** The least width and height a tile is given, in dp. A larger font needs more ([tileGrid]). */
private const val TILE_WIDTH_DP = 66f
private const val TILE_HEIGHT_DP = 48f

/** The height a tile looks best at, in dp: with room to spare, the tiles take the rows that come closest to it. */
private const val TILE_LIKES_DP = 85f

/** How much of its color a tile is filled with. */
private const val TILE_TINT = 0.14f

/** How much lower or narrower than its least a tile may be so that "+2 more" has room beside the tiles at large text ([tilePlan]). */
private const val TILE_GIVES = 0.9f

/** The rows and columns of a tiles card, and how many tiles it draws ([tileGrid]). */
internal data class TileGrid(val rows: Int, val columns: Int, val shown: Int)

/**
 * How [count] tiles are laid out in a box [widthDp] by [heightDp], with text [scale] times its usual
 * size. As many as fit are shown, the first ones first. In a tall box they take
 * more rows than they need, so a tile stays about [TILE_LIKES_DP] tall. With [gives] under 1 a tile
 * may be that much smaller than its least. Pure.
 */
internal fun tileGrid(count: Int, widthDp: Float, heightDp: Float, scale: Float = 1f, gives: Float = 1f): TileGrid {
    val grow = scale.coerceAtLeast(1f) * gives
    fun fit(room: Float, least: Float) = ((room + TILE_GAP_DP) / (least * grow + TILE_GAP_DP)).toInt().coerceAtLeast(1)
    val mostColumns = fit(widthDp, TILE_WIDTH_DP)
    val mostRows = fit(heightDp, TILE_HEIGHT_DP)
    val shown = minOf(count, mostColumns * mostRows)
    val needed = ceil(shown / mostColumns.toFloat()).toInt()
    val liked = minOf(mostRows, shown, (heightDp / (TILE_LIKES_DP * grow)).roundToInt())
    val rows = maxOf(needed, liked, 1)
    return TileGrid(rows, ceil(shown / rows.toFloat()).toInt().coerceAtLeast(1), shown)
}

/** Where a tiles card says how many tiles it leaves out: at the end of its name line, under the tiles or after them, or nowhere. */
internal enum class TilesMore { NONE, NAME, UNDER, END }

/** The tiles a card draws, and where it says how many more there are ([tilePlan]). */
internal data class TilePlan(val grid: TileGrid, val more: TilesMore)

/**
 * The [tileGrid] of [count] tiles, and where "+2 more" goes when some don't fit: on the name line where there is one
 * to take it ([onName]), else on a line [moreHeightDp] tall under the tiles, else at the end of their row, [moreWidthDp]
 * wide. Under or after them it never costs a tile: with large text the tiles get a little smaller for it
 * ([TILE_GIVES]), and where that isn't enough it isn't said. Pure.
 */
internal fun tilePlan(
    count: Int, widthDp: Float, heightDp: Float, scale: Float, onName: Boolean, moreWidthDp: Float, moreHeightDp: Float,
): TilePlan {
    val grid = tileGrid(count, widthDp, heightDp, scale, gives = 1f)
    if (grid.shown >= count) return TilePlan(grid, TilesMore.NONE)
    if (onName) return TilePlan(grid, TilesMore.NAME)
    val gives = if (scale > 1f) TILE_GIVES else 1f
    // A grid with the words beside it, or null where a tile would go for them, or get too small.
    fun beside(width: Float, height: Float): TileGrid? = tileGrid(grid.shown, width, height, scale, gives).takeIf {
        val grow = scale.coerceAtLeast(1f) * gives
        it.shown == grid.shown &&
            (width + TILE_GAP_DP) / it.columns - TILE_GAP_DP >= TILE_WIDTH_DP * grow &&
            (height + TILE_GAP_DP) / it.rows - TILE_GAP_DP >= TILE_HEIGHT_DP * grow
    }
    beside(widthDp, heightDp - moreHeightDp - TILE_GAP_DP)?.let { return TilePlan(it, TilesMore.UNDER) }
    beside(widthDp - moreWidthDp - TILE_GAP_DP, heightDp)?.takeIf { it.rows == 1 }?.let { return TilePlan(it, TilesMore.END) }
    return TilePlan(grid, TilesMore.NONE)
}

/**
 * `tiles`: up to eight figures of equal weight, each on a tile of its own.
 * - The tiles share the box in rows and columns ([tileGrid]). Those that don't fit, as with large text, are left out,
 *   and "+2 more" says so ([tilePlan]); the card's description still says them.
 * - A large card has its name line over them ([NameLine]).
 * - A tile with a tap takes it before the card does ([partPress]).
 */
@Composable
internal fun TilesBody(spec: WidgetSpec.Tiles, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val gap = Arrangement.spacedBy(TILE_GAP_DP.dp)
    val scale = LocalDensity.current.fontScale
    val type = MaterialTheme.typography
    val muted = lookColors(role = cardRoleColor(spec.base)).muted
    val badge = shownBadge(spec, box)
    val named = box == WidgetSizes.Box.LARGE && (nameShown() || badge != null)
    val moreDp = linesDp(type.labelMedium)
    val moreWidth = widestText(listOf("+${spec.items.size} more"), type.labelMedium)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrowName = named && NarrowCard.isNarrow(maxWidth, maxHeight) && !LocalOnPage.current
        val nameDp = when {
            !named -> 0f
            narrowName -> narrowNameDp(maxWidth.value, maxHeight.value) + TILE_GAP_DP
            // As tall as its words, or as its badge or button.
            badge == null && LocalCardButton.current == null -> moreDp + TILE_GAP_DP
            else -> nameLineDp() + TILE_GAP_DP
        }
        val plan = tilePlan(
            spec.items.size, maxWidth.value, maxHeight.value - nameDp, scale, onName = named && !narrowName, moreWidth.value, moreDp.toFloat(),
        )
        val left = spec.items.size - plan.grid.shown
        val width = maxWidth.value
        val height = maxHeight.value
        Column(Modifier.fillMaxSize(), verticalArrangement = gap) {
            if (narrowName) NarrowName(badge, cardRoleColor(spec.base), width, height)
            else if (named) NameLine(badge, cardRoleColor(spec.base), more = if (plan.more == TilesMore.NAME) left else 0)
            Row(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = gap,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TileRows(spec, plan.grid, onTap, Modifier.weight(1f))
                if (plan.more == TilesMore.END) MoreTiles(left, muted)
            }
            if (plan.more == TilesMore.UNDER) MoreTiles(left, muted)
        }
    }
}

/** "+2 more" under a card's tiles or after them, where it has no name line to say it on ([tilePlan]). */
@Composable
private fun MoreTiles(left: Int, color: Color) =
    Text("+$left more", style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, softWrap = false)

/** The tiles of [spec] that [grid] has, in its rows. */
@Composable
private fun TileRows(spec: WidgetSpec.Tiles, grid: TileGrid, onTap: ((WidgetTap) -> Unit)?, modifier: Modifier) {
    val gap = Arrangement.spacedBy(TILE_GAP_DP.dp)
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val narrow = NarrowCard.isNarrow(maxWidth, maxHeight)
        val tall = narrow || (isTall(maxWidth, maxHeight) && !LocalOnPage.current)
        Column(Modifier.fillMaxSize(), verticalArrangement = gap) {
            spec.items.take(grid.shown).chunked(grid.columns).forEach { line ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = gap
                ) {
                    line.forEach {
                        TileCell(
                            it, spec, onTap, Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            narrow,
                            tall
                        )
                    }
                }
            }
        }
    }
}

/**
 * One tile, tinted in its own color or the card's: its icon and label, and under them the value with
 * its unit and its trend. The value gets smaller to fit. A value in `warn` or `bad` is written in
 * that color; the trend's arrow never is, since rising is good for one figure and bad for another.
 * A low tile has the value alone, and a narrow one leaves the icon out. In a [narrow] card the value is
 * never cut: the arrow gives way where the three don't fit, and then the unit. In a [tall] card the label
 * takes a second line where the tile has the height for it.
 */
@Composable
private fun TileCell(item: WidgetSpec.Tile, spec: WidgetSpec.Tiles, onTap: ((WidgetTap) -> Unit)?, modifier: Modifier, narrow: Boolean, tall: Boolean) {
    val role = item.color?.let { colorOf(it) } ?: cardRoleColor(spec.base)
    val colors = lookColors(role = cardRoleColor(spec.base))
    val fill = role.copy(alpha = TILE_TINT)
    val ground = fill.compositeOver(colors.card)
    val loud = item.color == StyledText.ColorRole.WARN || item.color == StyledText.ColorRole.BAD
    val type = MaterialTheme.typography
    val labelDp = linesDp(type.labelMedium)
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(fill)
            .partPress(item.tap, null, onTap)
            .padding(horizontal = if (narrow) 6.dp else 10.dp, vertical = 4.dp)
    ) {
        val named = maxHeight >= (labelDp + 20).dp
        val labelLines = if (tall && maxHeight >= (2 * labelDp + 24).dp) 2 else 1
        val labelStyle = if (tall) fitWords(item.label, type.labelMedium, maxWidth.value) else type.labelMedium
        val roomy = maxWidth >= 64.dp
        // What the value takes at its smallest, and the arrow with the room before it ([ChangeText]).
        val least = VALUE_STYLE.copy(fontSize = VALUE_LEAST)
        val valueDp = widestText(listOf(item.value), least)
        val unitDp = item.unit?.let { widestText(listOf("\u00A0$it"), least.copy(fontSize = VALUE_LEAST * UNIT_SHARE)) } ?: 0.dp
        val arrowDp = with(LocalDensity.current) { type.labelLarge.fontSize.toDp() } + 2.dp
        val trend = item.trend?.takeIf { !narrow || valueDp + unitDp + arrowDp <= maxWidth }
        val unit = item.unit?.takeIf { !narrow || valueDp + unitDp <= maxWidth }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            if (named) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.icon != null && roomy) WidgetIconText(item.icon, type.labelMedium, role, 16.dp)
                Text(
                    cardText(item.label),
                    style = labelStyle,
                    color = colors.content,
                    maxLines = labelLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                TileValue(item.value, unit, if (loud) valueInk(role, ground) else colors.content, colors.muted, Modifier.weight(1f, fill = false))
                if (trend != null) ChangeText(trend, null, colors.muted, type.labelLarge, Modifier.padding(start = 2.dp))
            }
        }
    }
}

/** A tile's value: its style, its smallest size, and how large its unit is beside it. */
private val VALUE_STYLE = TextStyle(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
private val VALUE_LEAST = 11.sp
private const val UNIT_SHARE = 0.5f

/** A tile's [value] in [color] with its [unit] half as large in [muted], on one line, as large as its room lets it be. */
@Composable
private fun TileValue(value: String, unit: String?, color: Color, muted: Color, modifier: Modifier) {
    Text(
        buildAnnotatedString {
            append(value)
            if (unit != null) withStyle(SpanStyle(color = muted, fontSize = UNIT_SHARE.em, fontWeight = FontWeight.Medium)) {
                append("\u00A0$unit")
            }
        },
        style = VALUE_STYLE,
        color = color,
        autoSize = TextAutoSize.StepBased(minFontSize = VALUE_LEAST, maxFontSize = 28.sp, stepSize = 1.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}
