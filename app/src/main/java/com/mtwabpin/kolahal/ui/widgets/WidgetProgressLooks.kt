// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlin.math.roundToInt

// ---- progress --------------------------------------------------------------------------------

/** `progress` in Bold, Split or Shape ([ProgressBody] draws Plain and Tonal). */
@Composable
internal fun ProgressLook(
    spec: WidgetSpec.Progress,
    box: WidgetSizes.Box,
    look: WidgetLook,
    color: Color
) {
    when {
        spec.items.isNotEmpty() -> when (look) {
            WidgetLook.BOLD -> NarrowBarsOr(spec, box, color) { BoldBars(spec, box, color) }
            WidgetLook.SPLIT -> NarrowOr(box, tall = true, narrow = { NarrowSplitBars(spec, color, maxHeight) }) { SplitBars(spec, box, color) }
            // A card that is one shape has a square box, never a narrow one.
            else -> NarrowBarsOr(spec, box, color) { ShapeBars(spec, box, color) }
        }

        look == WidgetLook.BOLD -> NarrowOr(box, narrow = { NarrowBoldProgress(spec, maxHeight) }) { BoldProgress(spec, box) }
        look == WidgetLook.SPLIT -> SplitProgress(spec, box, color)
        LocalCardShaped.current -> ShapedProgress(spec, box, color)
        else -> ShapeBesideProgress(spec, box, color)
    }
}

/** Bold's progress in a tall, narrow card: the title, the number with its "%" after it or under it, and the label, one under the other. */
@Composable
private fun NarrowBoldProgress(spec: WidgetSpec.Progress, height: Dp) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.BOLD, role)
    val (number, unit) = splitPercent(spec.text ?: WidgetWords.percent(spec.value, spec.max))
    NarrowStack(must = if (LocalUntitled.current == null) 0 else 1) {
        WrappedTitle(LocalUntitled.current, c.content)
        BoldValue(number, unit, 92.sp, c.content, narrow = true)
        spec.label?.let {
            LabelUnderIcon(it, spec.labelIcon, type.labelLarge.copy(fontWeight = FontWeight.SemiBold), c.content, narrowLines(height))
        }
        StackBadge(shownBadge(spec, WidgetSizes.Box.LARGE), role)
    }
}

/**
 * Split's bars in a card much taller than wide: a tile for each, one under the other, as many as fit, each
 * filled from its start to its level, with its label over its percent.
 */
@Composable
private fun NarrowSplitBars(spec: WidgetSpec.Progress, color: Color, height: Dp) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SPLIT, color)
    val gap = SplitCorners.GAP
    val least = (linesDp(type.labelSmall, type.titleMedium) + 8).dp
    val count = ((height + gap) / (least + gap)).toInt().coerceIn(1, spec.items.size)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        spec.items.take(count).forEachIndexed { i, bar ->
            key(i) {
                val tint = bar.color?.let { colorOf(it) } ?: color
                Tile(
                    SplitCorners.inColumn(i, count),
                    c.tile,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(WidgetWords.fraction(bar.value, bar.max))
                            .background(roleContainer(tint))
                    )
                    Column(
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = 10.dp)
                    ) {
                        bar.label?.let {
                            Text(it, style = type.labelSmall, color = c.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        BigText(WidgetWords.percent(bar.value, bar.max), type.titleMedium)
                    }
                }
            }
        }
    }
}

/**
 * Bold's progress: the card fills from the bottom to the level (the frame draws that), the title
 * small at the top, the number as big as it fits with "%" smaller, and the label under it.
 * The card's badge is at the top end: at the title's end, or in a 1-row card over the title at the
 * end, where it is no wider than the words there ([BadgeOver]), so the number keeps its room.
 */
@Composable
private fun BoldProgress(spec: WidgetSpec.Progress, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.BOLD, role)
    val title = LocalUntitled.current
    val badge = shownBadge(spec, box)
    val (number, unit) = splitPercent(spec.text ?: WidgetWords.percent(spec.value, spec.max))
    when (box) {
        WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
            BadgedLine(badge, role) { SmallTitle(title, c.content) }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.BottomStart
            ) { BoldValue(number, unit, 92.sp, c.content) }
            spec.label?.let {
                RingLabel(
                    it,
                    spec.labelIcon,
                    type.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    c.content,
                    Modifier.padding(top = 8.dp)
                )
            }
        }

        WidgetSizes.Box.WIDE -> Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterStart
            ) { BoldValue(number, unit, 64.sp, c.content) }
            BadgeOver(badge, role) {
                Column(
                    Modifier
                        .padding(start = 12.dp)
                        .widthIn(max = 120.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    SmallTitle(title, c.content)
                    spec.label?.let { RingLabel(it, spec.labelIcon, type.labelMedium, c.content) }
                }
            }
        }

        WidgetSizes.Box.SMALL -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                BoldValue(
                    number,
                    unit,
                    48.sp,
                    c.content
                )
            }
            spec.label?.let {
                Text(
                    it,
                    style = type.labelSmall,
                    color = c.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Bold's bars: the title small, then each bar with its label and its text in Bold's type over it, as
 * many as fit. The card's badge is at the title's end; a 1-row card, with no title, has it after the
 * first bar's label. Each goes where its line has no room for it.
 */
@Composable
private fun BoldBars(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.BOLD, color)
    val title = LocalUntitled.current.takeIf { box == WidgetSizes.Box.LARGE }
    val badge = shownBadge(spec, box)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The title and the line over each bar grow with the font: a bar's text is in 18 sp, a line as tall as its type.
        val titleDp = if (title != null) WidgetWords.textRowDp(20, linesDp(type.labelMedium) + 4).dp else 0.dp
        val barDp = NAMED_BAR_DP.dp + with(LocalDensity.current) { (18.sp.toDp() - 18.dp).coerceAtLeast(0.dp) }
        val count = ((maxHeight - titleDp) / barDp).toInt()
            .coerceIn(1, spec.items.size)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            val large = box == WidgetSizes.Box.LARGE
            if (large) BadgedLine(badge, color) { SmallTitle(title, c.content) }
            else SmallTitle(title, c.content)
            spec.items.take(count).forEachIndexed { i, bar ->
                key(i) {
                    val tint = bar.color?.let { colorOf(it) } ?: color
                    Column {
                        Row(verticalAlignment = Alignment.Bottom) {
                            BadgedLine(badge.takeIf { i == 0 && !large }, color, Modifier.weight(1f)) {
                                Text(
                                    bar.label.orEmpty(),
                                    style = type.bodySmall,
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            BoldText(
                                bar.text ?: WidgetWords.percent(bar.value, bar.max),
                                18.sp,
                                tint,
                                Modifier.padding(start = 8.dp)
                            )
                        }
                        LevelBar(
                            WidgetWords.fraction(bar.value, bar.max),
                            spec.moving,
                            tint,
                            Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Split's progress: a tile that fills from the bottom to the level, with the number at its top, beside
 * a tile with the title and the label, or over it in a tall, narrow card. A small card has the level
 * tile alone. The card's badge is
 * at the level tile's top end, where the number leaves it room ([CenteredBadged]).
 */
@Composable
private fun SplitProgress(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SPLIT, color)
    val title = LocalUntitled.current
    val fraction = WidgetWords.fraction(spec.value, spec.max)
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val badge = shownBadge(spec, box)
    val level: @Composable (Modifier, Shape) -> Unit = { modifier, shape ->
        Tile(shape, c.tile, modifier) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(fraction)
                    .background(roleContainer(color))
            )
            val style = if (box == WidgetSizes.Box.LARGE) type.headlineMedium else type.titleLarge
            val place = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 8.dp, end = 8.dp)
            if (badge != null) CenteredBadged(badge, color, place) { BigText(text, style) }
            else BigText(text, style, place)
            spec.labelIcon?.let {
                Icon(
                    painterResource(it),
                    contentDescription = null,
                    tint = c.content,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                        .size(20.dp)
                )
            }
        }
    }
    if (box == WidgetSizes.Box.SMALL) {
        level(Modifier.fillMaxSize(), SplitCorners.inRow(0, 1))
        return
    }
    NarrowOr(
        box,
        narrow = {
            val lines = narrowLines(maxHeight)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(SplitCorners.GAP)) {
                level(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(), SplitCorners.inColumn(0, 2)
                )
                Tile(
                    SplitCorners.inColumn(1, 2),
                    c.tile,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    NarrowStack(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                        WrappedTitle(title, c.content)
                        spec.label?.let { NarrowText(AnnotatedString(it), type.bodySmall, c.muted, lines) }
                    }
                }
            }
        }
    ) { Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(SplitCorners.GAP)) {
        level(
            Modifier
                .weight(1f)
                .fillMaxHeight(), SplitCorners.inRow(0, 2)
        )
        Tile(
            SplitCorners.inRow(1, 2),
            c.tile,
            Modifier
                .weight(if (box == WidgetSizes.Box.LARGE) 1f else 1.4f)
                .fillMaxHeight()
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                SmallTitle(title, c.content, lines = 2)
                Spacer(Modifier.weight(1f))
                spec.label?.let {
                    Text(
                        it,
                        style = type.bodySmall,
                        color = c.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } }
}

/**
 * Split's bars: a tile for each bar, side by side, each filled from the bottom to its level, with its
 * percent at the top and its label at the bottom. The card's badge is at the first tile's top end,
 * where its percent leaves it room ([CenteredBadged]).
 */
@Composable
private fun SplitBars(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SPLIT, color)
    val gap = SplitCorners.GAP
    val badge = shownBadge(spec, box)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val count = ((maxWidth + gap) / (56.dp + gap)).toInt().coerceIn(1, spec.items.size)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            spec.items.take(count).forEachIndexed { i, bar ->
                key(i) {
                    val tint = bar.color?.let { colorOf(it) } ?: color
                    Tile(
                        SplitCorners.inRow(i, count),
                        c.tile,
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(WidgetWords.fraction(bar.value, bar.max))
                                .background(roleContainer(tint))
                        )
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val percent = WidgetWords.percent(bar.value, bar.max)
                            if (i == 0 && badge != null) CenteredBadged(badge, color) { BigText(percent, type.titleMedium) }
                            else BigText(percent, type.titleMedium)
                            Spacer(Modifier.weight(1f))
                            bar.label?.let {
                                Text(
                                    it,
                                    style = type.labelSmall,
                                    color = c.content,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * [text] over Shape's level, in the box it shares with a fill that reaches [fraction] of the way up:
 * drawn twice, each clipped at the fill's line. On each side of the line it is in the content color
 * or the fill's "on" color, whichever reads better there ([inkOn]): over the fill (the accent) and
 * over the empty part (the highest container). So a number across the line reads on both sides, in
 * every theme. A screen reader hears it once.
 */
@Composable
private fun BoxScope.OnLevel(
    fraction: Float,
    colors: LookColors,
    text: @Composable BoxScope.(Color) -> Unit
) {
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        Modifier
            .matchParentSize()
            .levelClip(fraction, overFill = false)
    ) { text(inkOn(empty, colors.content, colors.onAccent)) }
    Box(
        Modifier
            .matchParentSize()
            .levelClip(fraction, overFill = true)
            .clearAndSetSemantics {}
    ) { text(inkOn(colors.accent, colors.onAccent, colors.content)) }
}

/** Draws only the part over a fill that reaches [fraction] of the way up ([overFill]), or only the part above it. */
private fun Modifier.levelClip(fraction: Float, overFill: Boolean): Modifier = drawWithContent {
    val line = size.height * (1f - fraction.coerceIn(0f, 1f))
    clipRect(
        top = if (overFill) line else 0f,
        bottom = if (overFill) size.height else line
    ) { this@drawWithContent.drawContent() }
}

/**
 * Places what it is on centered across its room and [below] the middle (a share of the height), or
 * just clear of a fill's line at [level] (a share from the bottom) where that would cross it
 * ([ShapeSteps.clearOfLine]): its top kept under [least] of the height, its bottom over [most].
 */
private fun Modifier.clearOfLevel(level: Float, below: Float, least: Float, most: Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val start = (h - placeable.height) / 2f + h * below
        val top = ShapeSteps.clearOfLine(
            start,
            placeable.height.toFloat(),
            h * (1f - level),
            LEVEL_GAP.toPx(),
            h * least,
            h * most
        )
        layout(w, h) { placeable.placeRelative((w - placeable.width) / 2, top.roundToInt()) }
    }

/** The room between a fill's line and a value moved clear of it ([clearOfLevel]). */
private val LEVEL_GAP = 4.dp

/**
 * Shape's progress in a card that is a clover, or the shape chosen for it: the shape fills from the
 * bottom of its body to the level ([levelIn]), with the label above and the value a little under
 * the middle; where the fill's line would cross the value, the value goes just above or under it
 * ([clearOfLevel]), so it is whole in one ink.
 */
@Composable
private fun ShapedProgress(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, color)
    // The frame's shape: the battery's by its level, else the card's.
    val level = levelIn(batteryPolygon(spec) ?: cardShape(), WidgetWords.fraction(spec.value, spec.max))
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val small = box == WidgetSizes.Box.SMALL
    val line = spec.label ?: LocalUntitled.current
    val extra = cardInset()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(level)
                .background(color)
        )
        if (!small) line?.let {
            Text(
                it,
                style = type.labelLargeEmphasized,
                color = c.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = side * (0.15f + extra),
                        start = side * (0.22f + extra),
                        end = side * (0.22f + extra)
                    )
            )
        }
        // A little under the middle, where the fill reaches at half; under the label, and clear of the shape's bottom.
        val edge = 0.16f + extra
        OnLevel(level, c) { ink ->
            BigText(
                text,
                if (small) type.titleMedium else type.displaySmall,
                Modifier
                    .clearOfLevel(level, below = 0.06f, least = if (!small && line != null) edge + 0.12f else edge, most = 1f - edge)
                    .padding(start = side * (0.18f + extra), end = side * (0.18f + extra)),
                color = ink
            )
        }
    }
}

/**
 * Shape's progress in a wide card: a clover (or the shape chosen for the card, [cardShape]) filled
 * to the level with the value on it, and beside it the title over the label, or under it in a tall,
 * narrow card. The card's badge is at
 * the title's end, where the title leaves it room.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeBesideProgress(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, color)
    val fraction = WidgetWords.fraction(spec.value, spec.max)
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val title = LocalUntitled.current
    val shape = batteryPolygon(spec) ?: cardShape()
    val level = levelIn(shape, fraction)
    val extra = cardInset()
    val page = LocalOnPage.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A 2x4 has the shape over the words too, large, not a small one beside them.
        val narrow = NarrowCard.isNarrow(maxWidth, maxHeight) || !page && isTall(maxWidth, maxHeight)
        val lines = narrowLines(maxHeight)
        val side = if (narrow) minOf(maxWidth, maxHeight / 2) else minOf(maxHeight, 140.dp, maxWidth / 2)
        val filled: @Composable () -> Unit = {
            ShapedLevel(shape, fraction, color, side) {
                // Where the fill's line would cross the value, it goes just above or under it ([clearOfLevel]).
                val edge = 1f / 6 + extra
                OnLevel(level, c) { ink ->
                    BigText(
                        text,
                        shapeValueStyle(side, 0.25f),
                        Modifier
                            .clearOfLevel(level, below = 0.09f, least = edge, most = 1f - edge)
                            .padding(start = side * edge, end = side * edge),
                        color = ink
                    )
                }
            }
        }
        if (narrow) NarrowStack(centered = true, gap = 10.dp) {
            filled()
            WrappedTitle(title, c.content, textAlign = TextAlign.Center)
            spec.label?.let { LabelUnderIcon(it, spec.labelIcon, type.bodySmall, c.muted, lines, TextAlign.Center) }
        } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            filled()
            Column(
                Modifier
                    .padding(start = 14.dp)
                    .weight(1f)
            ) {
                BadgedLine(shownBadge(spec, box), color) { SmallTitle(title, c.content) }
                spec.label?.let {
                    RingLabel(
                        it,
                        spec.labelIcon,
                        type.bodySmall,
                        c.muted,
                        Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Shape's bars: a row for each bar, as many as fit, with a small clover filled to its level, its
 * label, and its text. The card's badge is on the first row, after its label, where it has room.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeBars(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, color)
    val badge = shownBadge(spec, box)
    val page = LocalOnPage.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The rows of a card much taller than wide are far apart: a long label has a second line there.
        val lines = if (!page && isTall(maxWidth, maxHeight)) 2 else 1
        val rowDp = WidgetWords.textRowDp(NAMED_BAR_DP, maxOf(linesDp(type.bodySmall), linesDp(type.labelMediumEmphasized)))
        val count = (maxHeight / rowDp.dp).toInt().coerceIn(1, spec.items.size)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            spec.items.take(count).forEachIndexed { i, bar ->
                key(i) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShapedLevel(
                            MaterialShapes.Clover4Leaf,
                            WidgetWords.fraction(bar.value, bar.max),
                            bar.color?.let { colorOf(it) } ?: color,
                            26.dp)
                        val place = Modifier
                            .padding(start = 10.dp)
                            .weight(1f)
                        val label: @Composable (Modifier) -> Unit = {
                            Text(
                                bar.label.orEmpty(),
                                style = type.bodySmall,
                                color = c.content,
                                maxLines = lines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = it
                            )
                        }
                        if (i == 0 && badge != null) BadgedLine(badge, color, place) { label(Modifier) }
                        else label(place)
                        Text(
                            bar.text ?: WidgetWords.percent(bar.value, bar.max),
                            style = type.labelMediumEmphasized,
                            color = c.content,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/** One of Shape's bars as a small clover [side] across, filled to [fraction] in [color] ([NarrowBarsOr]). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SmallLevel(fraction: Float, color: Color, side: Dp) = ShapedLevel(MaterialShapes.Clover4Leaf, fraction, color, side)

/**
 * A Material shape [side] across, empty in the theme's highest surface and filled from the bottom
 * of its body up to [fraction] of the way in [color] ([levelIn]): Shape's level. [content] is drawn
 * over the fill. A new [polygon] (the battery's, as its level changes) morphs from the one before
 * and settles.
 */
@Composable
private fun ShapedLevel(
    polygon: RoundedPolygon,
    fraction: Float,
    color: Color,
    side: Dp,
    content: @Composable BoxScope.() -> Unit = {}
) {
    Box(
        Modifier
            .size(side)
            .settledShape(rememberSettle(polygon), MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(levelIn(polygon, fraction))
                .background(color)
        )
        content()
    }
}

/** "68%" as "68" and its unit "%", so the unit can be smaller. Any other text is all value. */
private fun splitPercent(text: String): Pair<String, String?> =
    if (text.length > 1 && text.endsWith("%")) text.dropLast(1) to "%" else text to null
