// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * `progress`: how far along something is.
 * - A ring with its text in the middle, or a bar. With no `style`, a wide box gets the bar and the
 *   others get the ring.
 * - With `items`, it is several bars, each with its label and its text while there is room. A large
 *   card has its name over them ([CardName]).
 * - With `moving`, the ring and the bars are waves while the page is in view.
 * - Stages, a gauge and rings draw in every look themselves: [StagesBody], [GaugeBody], [RingsBody].
 * - The card's badge ([shownBadge]): at the end of the name line over bars, else at the end of the
 *   first line (a wide card's first bar, the bar's value, the words beside a ring), or at the top
 *   end beside a large ring. It goes where the line has no room for it.
 * - A tall, narrow card has the name, the ring or the bar, and the label one under the other
 *   ([NarrowProgress]), and each of several bars under its label and its text ([NarrowBarsOr]).
 */
@Composable
internal fun ProgressBody(spec: WidgetSpec.Progress, box: WidgetSizes.Box) {
    val color = roleColor(spec.base)
    val look = LocalWidgetLook.current
    val badge = shownBadge(spec, box)
    when {
        ProgressStyles.isStages(spec) -> StagesBody(spec, box, look, color)
        ProgressStyles.isGauge(spec) -> GaugeBody(spec, box, look, color)
        ProgressStyles.isRings(spec) -> RingsBody(spec, box, look, color)
        look.untitled() -> ProgressLook(spec, box, look, color)
        spec.items.isNotEmpty() && box == WidgetSizes.Box.LARGE -> NarrowBarsOr(spec, box, color) {
            Column(Modifier.fillMaxSize()) {
                // Each bar says what it is: a large card says what they are together over them, as a list does ("Disk").
                if (badge != null) BadgedLine(badge, color, Modifier.padding(bottom = 8.dp)) { CardName() }
                else CardName(Modifier.padding(bottom = 8.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { BarsBody(spec, color) }
            }
        }

        spec.items.isNotEmpty() -> BarsBody(spec, color, badge)
        spec.style == "ring" || (spec.style != "bar" && box != WidgetSizes.Box.WIDE) ->
            NarrowOr(box, narrow = { NarrowProgress(spec, color, badge, maxWidth, maxHeight, ring = true) }) {
                RingBody(spec, box, color, badge)
            }

        else -> NarrowOr(box, narrow = { NarrowProgress(spec, color, badge, maxWidth, maxHeight, ring = false) }) {
            BarBody(spec, box, color, badge)
        }
    }
}

/** A ring ([ring]) or a bar in a tall, narrow body [width] by [height]: the name, the value, and the label under it on as many lines as it takes. */
@Composable
private fun NarrowProgress(
    spec: WidgetSpec.Progress,
    color: Color,
    badge: String?,
    width: Dp,
    height: Dp,
    ring: Boolean
) {
    val type = MaterialTheme.typography
    val c = lookColors()
    val fraction = WidgetWords.fraction(spec.value, spec.max)
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val label = spec.label ?: LocalUntitled.current
    val align = if (ring) TextAlign.Center else TextAlign.Start
    NarrowStack(centered = ring) {
        NarrowName(spec.label, align)
        if (ring) Box(Modifier.size(width), contentAlignment = Alignment.Center) {
            Ring(fraction, spec.moving, color, width)
            // The text stays clear of the ring's line, which is an eighth of the side.
            BigText(text, if (width >= 96.dp) type.titleLarge else type.titleSmall, Modifier.padding(horizontal = width / 5))
        } else {
            BigText(text, valueStyle(WidgetSizes.Box.LARGE))
            LevelBar(fraction, spec.moving, color)
        }
        label?.let {
            // On Tonal's card of the card's color the label is in the text color, as in a wider card.
            val ink = if (ring && LocalWidgetLook.current != WidgetLook.TONAL) color else if (ring) c.content else c.muted
            LabelUnderIcon(it, spec.labelIcon, if (ring) type.labelLargeEmphasized else type.bodySmall, ink, narrowLines(height), align)
        }
        StackBadge(badge, color)
    }
}

/** A progress card's [label] in a narrow card, on up to [lines] lines, with its [icon] (a drawable) over it when it has one. */
@Composable
internal fun LabelUnderIcon(label: String, icon: Int?, style: TextStyle, color: Color, lines: Int, textAlign: TextAlign = TextAlign.Start) {
    Column(horizontalAlignment = if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start) {
        if (icon != null) Icon(
            painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier
                .padding(bottom = 2.dp)
                .size(with(LocalDensity.current) { style.fontSize.toDp() })
        )
        NarrowText(AnnotatedString(label), style, color, lines, textAlign = textAlign)
    }
}

/**
 * Several bars in a tall, narrow card, in Plain, Tonal, Bold and Shape: each has its label, its text
 * and its bar one under the other, and Shape a small level in its shape in place of the bar. A label
 * takes a second line where every bar still fits. A card too low for all of them leaves out its own
 * name first, then the bars from the last. Any other card draws [other].
 */
@Composable
internal fun NarrowBarsOr(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color, other: @Composable () -> Unit) {
    val type = MaterialTheme.typography
    val look = LocalWidgetLook.current
    val c = lookColors(look, color)
    val value = if (look == WidgetLook.BOLD) boldValueStyle(18.sp) else type.labelMedium
    // Under a label: the text and a bar 10 dp tall, or Shape's level of 22 dp, with 6 dp between two of them.
    val underDp = linesDp(value) + (if (look == WidgetLook.SHAPE) 22 else 12) + 6
    NarrowOr(
        box,
        narrow = {
            val name = LocalUntitled.current
            val nameDp = if (name == null) 0 else textDp(cardText(name), type.labelMediumEmphasized, maxWidth.value.toInt(), 2) + 8
            val labelsDp = spec.items.sumOf { textDp(AnnotatedString(it.label.orEmpty()), type.bodySmall, maxWidth.value.toInt(), 2) }
            val wrapped = maxHeight >= (labelsDp + underDp * spec.items.size).dp
            val barsDp = underDp * spec.items.size + if (wrapped) labelsDp else linesDp(type.bodySmall) * spec.items.size
            NarrowStack(spread = true) {
                if (name != null && maxHeight >= (nameDp + barsDp).dp) {
                    if (look.untitled()) WrappedTitle(name, c.content)
                    else NarrowText(cardText(name), type.labelMedium, c.muted, 2)
                }
                spec.items.forEachIndexed { i, bar ->
                    key(i) {
                        val tint = bar.color?.let { colorOf(it) } ?: color
                        val fraction = WidgetWords.fraction(bar.value, bar.max)
                        val text = bar.text ?: WidgetWords.percent(bar.value, bar.max)
                        val number: @Composable () -> Unit = {
                            if (look == WidgetLook.BOLD) BoldText(text, 18.sp, tint)
                            // "41 / 64 GB" is a little wider than one cell: smaller, and not cut.
                            else FittedLines(AnnotatedString(text), type.labelMediumEmphasized, c.content, maxLines = 1, least = 10.sp)
                        }
                        Column {
                            bar.label?.let { NarrowText(AnnotatedString(it), type.bodySmall, c.muted, if (wrapped) 2 else 1) }
                            if (look == WidgetLook.SHAPE) BesideOrUnder(first = { SmallLevel(fraction, tint, 22.dp) }, second = number)
                            else {
                                number()
                                LevelBar(fraction, spec.moving, tint, Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
                StackBadge(shownBadge(spec, box), color)
            }
        },
        other = other
    )
}

/**
 * A ring from 0 to 1 in [color], [side] across, with a line [line] wide: a bigger ring gets a thicker one, an eighth
 * of its side. It moves to a new value on the theme's spring.
 * Like [LevelBar], it is a wave only with [moving] and in view, and it is no item for a screen reader.
 */
@Composable
internal fun Ring(
    fraction: Float,
    moving: Boolean,
    color: Color,
    side: Dp,
    line: Dp = (side / 8).coerceIn(4.dp, 14.dp),
) {
    val shown by animateFloatAsState(
        fraction,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "ring"
    )
    val stroke = with(LocalDensity.current) { Stroke(width = line.toPx(), cap = StrokeCap.Round) }
    val wave = moving && cardSeen()
    CircularWavyProgressIndicator(
        progress = { shown.coerceIn(0f, 1f) },
        modifier = Modifier
            .size(side)
            .clearAndSetSemantics {},
        color = color,
        trackColor = color.copy(alpha = 0.24f),
        stroke = stroke,
        trackStroke = stroke,
        amplitude = if (wave) WavyProgressIndicatorDefaults.indicatorAmplitude else STILL,
        wavelength = WavyProgressIndicatorDefaults.CircularWavelength,
        waveSpeed = if (wave) WavyProgressIndicatorDefaults.CircularWavelength else 0.dp,
    )
}

/**
 * The ring.
 * - Small and large: as big as the box allows, with its text inside. Large has the label under it,
 *   in bold and in the card's color.
 * - Large with a label of its own: the card's name at the top ([NameOverLabel]), with the badge at its
 *   end, and the ring centred under it.
 * - Wide: the ring at the start. With no title line ([LocalUntitled]), as the mockup has it: the
 *   text inside the ring, and the title in bold beside it over the label. With a title line: the
 *   text and the label beside the ring.
 * - The card's [badge]: at the end of the first line beside a wide card's ring, and at the top end
 *   of a large one, where the ring leaves the room ([CenteredBadged]).
 */
@Composable
private fun RingBody(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color, badge: String?) {
    val type = MaterialTheme.typography
    val tonal = LocalWidgetLook.current == WidgetLook.TONAL
    val muted = lookColors().muted
    val fraction = WidgetWords.fraction(spec.value, spec.max)
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val untitled = LocalUntitled.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (box == WidgetSizes.Box.WIDE) {
            // Without a title line the title shares the row, so the ring takes less of the width.
            val side = (if (untitled != null) min(maxHeight, maxWidth * 0.42f) else min(
                maxHeight,
                maxWidth / 2
            )).coerceAtLeast(24.dp)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (untitled != null) {
                    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                        Ring(fraction, spec.moving, color, side)
                        BigText(
                            text,
                            if (side >= 96.dp) type.titleLarge else type.titleSmall,
                            Modifier.padding(horizontal = side / 5)
                        )
                    }
                    Column(
                        Modifier
                            .padding(start = 12.dp)
                            .weight(1f)
                    ) {
                        BadgedLine(badge, color) {
                            Text(
                                cardText(untitled),
                                style = type.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        spec.label?.let { RingLabel(it, spec.labelIcon, type.bodyMedium, muted) }
                    }
                } else {
                    Ring(fraction, spec.moving, color, side)
                    Column(
                        Modifier
                            .padding(start = 12.dp)
                            .weight(1f)
                    ) {
                        BadgedLine(badge, color) { BigText(text, type.titleLarge) }
                        spec.label?.let { RingLabel(it, spec.labelIcon, type.bodySmall, muted) }
                    }
                }
            }
        } else {
            // With no label, the card's name says what the ring is.
            val label = (spec.label ?: untitled).takeIf { box == WidgetSizes.Box.LARGE }
            // The label's line grows with the font size.
            val labelRoom = if (label != null) maxOf(24.dp, linesDp(type.titleSmallEmphasized).dp) else 0.dp
            // With a label of its own, a large card has its name at the top with the badge at its end
            // ([NameOverLabel]), and the ring centred in the room under it.
            val named = box == WidgetSizes.Box.LARGE && namedOverLabel(spec.label)
            // The badge's pill is 2 dp taller than the name's line ([CardBadge]).
            val nameRoom = if (named) (NAME_GAP_DP + linesDp(type.labelMedium) + if (badge != null) 2 else 0).dp else 0.dp
            val side = min(maxWidth, maxHeight - labelRoom - nameRoom).coerceAtLeast(24.dp)
            val ring: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                        Ring(fraction, spec.moving, color, side)
                        // The text stays clear of the ring's line, which is an eighth of the side.
                        BigText(
                            text,
                            if (side >= 96.dp) type.titleLarge else type.titleSmall,
                            Modifier.padding(horizontal = side / 5)
                        )
                    }
                    // The label in bold and in the card's color, as the mockup has it: it says what the number means.
                    // On Tonal's card of that color it is in the text color.
                    if (label != null) {
                        RingLabel(
                            label,
                            spec.labelIcon,
                            type.titleSmallEmphasized,
                            if (tonal) MaterialTheme.colorScheme.onSurface else color,
                            Modifier
                                .height(labelRoom)
                                .wrapContentHeight()
                        )
                    }
                }
            }
            when {
                named -> Column(Modifier.fillMaxSize()) {
                    NameOverLabel(spec.label, Modifier.padding(bottom = NAME_GAP_DP.dp), badge, color)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) { ring() }
                }
                // The badge at the top end, where the ring leaves the room beside it.
                badge != null -> CenteredBadged(badge, color) { ring() }
                else -> ring()
            }
        }
    }
}

/** The room under the name over a large ring or bar ([NameOverLabel]), in dp. */
private const val NAME_GAP_DP = 4

/** A ring's label in [style] and [color], after its [icon] (a drawable) when it has one: the Battery card's network. */
@Composable
internal fun RingLabel(
    label: String,
    icon: Int?,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            // As tall as the text's font size, in the text's color.
            val side = with(LocalDensity.current) { style.fontSize.toDp() }
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(side)
            )
        }
        Text(label, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One bar under its text. The label is beside the text, or under it where the line can't hold both
 * ([BarLine]). A large box has the text at its top and the bar at its bottom; the others have both in
 * the middle. The card's [badge] is at the end of
 * the text's line, where the text and the label leave it room ([BadgedLine]).
 */
@Composable
private fun BarBody(spec: WidgetSpec.Progress, box: WidgetSizes.Box, color: Color, badge: String?) {
    val large = box == WidgetSizes.Box.LARGE
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = if (large) Arrangement.SpaceBetween else Arrangement.Center
    ) {
        // With a label of its own, a large card has its name over the text, as a list has it ([NameOverLabel]).
        Column {
            if (large) NameOverLabel(spec.label, Modifier.padding(bottom = NAME_GAP_DP.dp))
            BadgedLine(badge, color) { BarLine(spec, box) }
        }
        LevelBar(
            WidgetWords.fraction(spec.value, spec.max),
            spec.moving,
            color,
            Modifier.padding(top = 4.dp)
        )
    }
}

/**
 * A bar's text, large, and its label (or the card's name) beside it ([BarBody]). Where the line
 * can't hold both whole, the label is on a line of its own under the text, cut only past that line.
 */
@Composable
private fun BarLine(spec: WidgetSpec.Progress, box: WidgetSizes.Box) {
    val text = spec.text ?: WidgetWords.percent(spec.value, spec.max)
    val label = (spec.label ?: LocalUntitled.current).takeIf { box != WidgetSizes.Box.SMALL }
    val big = valueStyle(box)
    val small = MaterialTheme.typography.bodySmall
    val muted = lookColors().muted
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val room = constraints.maxWidth
        val beside = label == null || remember(text, label, big, small, room, density) {
            fun width(t: String, style: TextStyle) = measurer.measure(t, style, maxLines = 1, softWrap = false).size.width
            width(text, big.asValue()) + with(density) { LABEL_GAP.roundToPx() } + width(label, small) <= room
        }
        val labelText = @Composable { modifier: Modifier ->
            label?.let { Text(it, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier) }
        }
        if (beside) Row {
            BigText(
                text,
                big,
                Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline()
            )
            labelText(
                Modifier
                    .padding(start = LABEL_GAP)
                    .alignByBaseline()
            )
        } else Column {
            BigText(text, big)
            labelText(Modifier)
        }
    }
}

/** The room between a bar's text and its label beside it ([BarLine]). */
private val LABEL_GAP = 8.dp

/** A bar with its label and its text over it needs this much height, in dp, at the usual font size. */
internal const val NAMED_BAR_DP = 30

/** A bar alone needs this much. */
private const val BAR_DP = 14

/**
 * Several bars. Each has its label and its text over it when the box is tall enough for all of
 * them. A lower box draws the bars alone, as many as fit. A bar's own color wins over the card's.
 * The card's [badge] (a wide card's, with no name line over the bars) is on the first bar's line,
 * after its label and before its text, where the label leaves it room. Bars alone have none.
 */
@Composable
private fun BarsBody(spec: WidgetSpec.Progress, color: Color, badge: String? = null) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val muted = lookColors().muted
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The line over a bar grows with the font.
        val namedDp = WidgetWords.textRowDp(NAMED_BAR_DP, maxOf(linesDp(type.bodySmall), linesDp(type.labelMedium)) + BAR_DP)
        val named = maxHeight >= namedDp.dp * spec.items.size
        val count = if (named) spec.items.size else (maxHeight / BAR_DP.dp).toInt()
            .coerceIn(1, spec.items.size)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            spec.items.take(count).forEachIndexed { i, bar ->
                key(i) {
                    Column {
                        if (named) Row {
                            BadgedLine(badge.takeIf { i == 0 }, color, Modifier.weight(1f)) {
                                Text(
                                    bar.label.orEmpty(),
                                    style = type.bodySmall,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                bar.text ?: WidgetWords.percent(bar.value, bar.max),
                                style = type.labelMedium,
                                color = scheme.onSurface,
                                maxLines = 1
                            )
                        }
                        LevelBar(
                            WidgetWords.fraction(bar.value, bar.max),
                            spec.moving,
                            bar.color?.let { colorOf(it) } ?: color)
                    }
                }
            }
        }
    }
}
