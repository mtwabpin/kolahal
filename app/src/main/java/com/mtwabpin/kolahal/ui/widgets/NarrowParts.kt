// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.widgets.WidgetSizes

/** Which parts of a [NarrowParts] stay. Pure, so it is unit tested. */
internal object PartsFit {
    /**
     * The places of the parts that fit in [room], each with its least height in [leasts] and [gap] between two.
     * They are taken by [ranks], the lowest first, and those of one rank from the top. Rank 0 always stays.
     * The parts of a rank in [together] stay or go as one.
     */
    fun kept(leasts: List<Int>, ranks: List<Int>, gap: Int, room: Int, together: Set<Int> = emptySet()): Set<Int> {
        val kept = mutableSetOf<Int>()
        var used = 0
        for (rank in ranks.distinct().sorted()) {
            val parts = leasts.indices.filter { ranks[it] == rank }
            for (group in if (rank in together) listOf(parts) else parts.map { listOf(it) }) {
                val more = group.sumOf { leasts[it] + gap } - if (kept.isEmpty()) gap else 0
                if (rank == 0 || used + more <= room) {
                    kept += group
                    used += more
                }
            }
        }
        return kept
    }
}

/** How [NarrowParts] treats a part ([narrowPart]). */
private data class NarrowPart(val rank: Int = 0, val least: Dp = 0.dp, val fills: Boolean = false, val together: Boolean = false)

/**
 * A part of a [NarrowParts]:
 * - [rank] 0 always stays. The others go when the height is short, the highest first.
 * - [least] is the height it needs to be of use: one line of a text. With more room it gets more.
 * - One that [fills] takes the height that is left. Two of them share it.
 * - With [together], all parts of its rank stay or go as one: the marks of two sides.
 */
internal fun Modifier.narrowPart(
    rank: Int = 0,
    least: Dp = 0.dp,
    fills: Boolean = false,
    together: Boolean = false,
): Modifier = layoutId(NarrowPart(rank, least, fills, together))

/**
 * The content of a tall, narrow card, one part under the other ([narrowPart]).
 * - A part with no room for its least height is left out ([PartsFit]). Nothing is drawn outside the card.
 * - The height left over goes to the parts by rank: a title gets its second line before a detail does.
 */
@Composable
internal fun NarrowParts(
    modifier: Modifier = Modifier,
    gap: Dp = 4.dp,
    centered: Boolean = false,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNarrowRoom provides DpSize(maxWidth, maxHeight)) {
            NarrowPartsLayout(gap, centered, content)
        }
    }
}

/** The room of the [NarrowParts] around, for a part that fits its type to it. Zero outside one. */
internal val LocalNarrowRoom = compositionLocalOf { DpSize.Zero }

@Composable
private fun NarrowPartsLayout(gap: Dp, centered: Boolean, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize()) { parts, constraints ->
        val specs = parts.map { it.layoutId as? NarrowPart ?: NarrowPart() }
        val leasts = specs.map { it.least.roundToPx() }
        val between = gap.roundToPx()
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val groups = specs.filter { it.together }.map { it.rank }.toSet()
        val kept = PartsFit.kept(leasts, specs.map { it.rank }, between, height, groups)
        val placed = arrayOfNulls<Placeable>(parts.size)
        var left = height - between * (kept.size - 1).coerceAtLeast(0)
        // What the parts not yet measured need.
        var reserved = kept.sumOf { leasts[it] }
        var filling = kept.count { specs[it].fills }
        for (i in kept.sortedWith(compareBy<Int>({ specs[it].fills }, { specs[it].rank }, { it }))) {
            reserved -= leasts[i]
            val free = (left - reserved).coerceAtLeast(0)
            val room = if (specs[i].fills) free / filling-- else free
            val part = parts[i].measure(Constraints(maxWidth = width, minHeight = if (specs[i].fills) room else 0, maxHeight = room))
            left -= part.height
            placed[i] = part
        }
        layout(width, height) {
            var y = 0
            placed.forEach { part ->
                if (part == null) return@forEach
                part.placeRelative(if (centered) (width - part.width) / 2 else 0, y)
                y += part.height + between
            }
        }
    }
}

/** The free height of a [NarrowParts]: what follows is at the foot of the card. */
@Composable
internal fun NarrowSpace() = Spacer(Modifier.narrowPart(fills = true))

/**
 * [narrow] in a large card that is taller than wide by half ([isTall]): a 1x2 and longer, a 2x4. Else
 * [other], as in a card in another [box] and one on a plugin's page. [NarrowOr] is for one cell across alone.
 */
@Composable
internal fun TallOr(box: WidgetSizes.Box, narrow: @Composable BoxWithConstraintsScope.() -> Unit, other: @Composable () -> Unit) {
    if (box != WidgetSizes.Box.LARGE || LocalOnPage.current) return other()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (isTall(maxWidth, maxHeight) || NarrowCard.isNarrow(maxWidth, maxHeight)) narrow() else other()
    }
}

/**
 * The shape at the top of a Shape card's [NarrowParts], as [BesideShape] has it: as wide as the card, up
 * to half its height, with [inShape] in it.
 */
@Composable
internal fun NarrowShape(polygon: RoundedPolygon, fill: Color, inShape: @Composable BoxScope.(Dp) -> Unit) {
    val room = LocalNarrowRoom.current
    val side = minOf(room.width, room.height / 2)
    val extra = cardInset()
    Box(Modifier.narrowPart(0, side).width(room.width), contentAlignment = Alignment.Center) {
        ShapedBox(polygon, fill, side) {
            if (extra > 0f) Box(Modifier.padding(side * extra), contentAlignment = Alignment.Center) { inShape(side) }
            else inShape(side)
        }
    }
}

/**
 * A text of a [NarrowParts], on up to [lines] lines. A long word makes it smaller before it is broken
 * ([fitWords]). It needs the height of the lines it takes, up to [keeps] of them.
 */
@Composable
internal fun StackWords(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    rank: Int,
    lines: Int = 2,
    centered: Boolean = false,
    modifier: Modifier = Modifier,
    keeps: Int = 1,
    together: Boolean = false,
) {
    val width = LocalNarrowRoom.current.width.value
    val fitted = fitWords(text.text, style, width)
    // A word that is still too long is broken with a hyphen, not just anywhere.
    val own = if (lines > 1) fitted.copy(hyphens = Hyphens.Auto) else fitted
    val least = if (keeps > 1) linesTaken(text, own, width).coerceIn(1, keeps) else 1
    Text(
        text,
        modifier = Modifier.narrowPart(rank, (linesDp(own) * least).dp, together = together).then(modifier),
        style = own,
        color = color,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
}

/** How many lines [text] takes in [style] in a column [widthDp] wide. 1 for a column with no width. */
@Composable
internal fun linesTaken(text: AnnotatedString, style: TextStyle, widthDp: Float): Int {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, widthDp, measurer, density) {
        if (widthDp <= 0f) 1
        else measurer.measure(text, style, constraints = Constraints(maxWidth = with(density) { widthDp.dp.roundToPx() })).lineCount
    }
}

/** [style] smaller, down to 11 sp, until all of [text] is on one line [widthDp] wide. Null where it needs two lines even then. */
@Composable
internal fun oneLineStyle(text: String, style: TextStyle, widthDp: Float): TextStyle? =
    // With spaces and hyphens that don't break, the text is one word.
    fitWords(text.replace(' ', '\u00a0').replace('-', '\u2011'), style, widthDp).takeIf { it.hyphens != Hyphens.Auto }

/** [StackWords] for a text with no styles. */
@Composable
internal fun StackWords(
    text: String,
    style: TextStyle,
    color: Color,
    rank: Int,
    lines: Int = 2,
    centered: Boolean = false,
    modifier: Modifier = Modifier,
    keeps: Int = 1,
    together: Boolean = false,
) = StackWords(AnnotatedString(text), style, color, rank, lines, centered, modifier, keeps, together)

/** The card's [icon] in [iconColor] over its name, on two lines: the top of a [NarrowParts]. The icon goes before the name. */
@Composable
internal fun NarrowTop(icon: String?, iconColor: Color, rank: Int) {
    icon?.let {
        Box(Modifier.narrowPart(rank + 1, 18.dp)) { WidgetIconText(it, MaterialTheme.typography.titleSmall, iconColor, 18.dp) }
    }
    LocalUntitled.current?.let { StackWords(cardText(it), MaterialTheme.typography.labelMedium, lookColors().muted, rank) }
}

/** The card's [badge] in a [NarrowParts], on a line of its own. It is left out where the line can't hold it whole. */
@Composable
internal fun NarrowBadge(badge: String?, role: Color, rank: Int) {
    if (badge == null) return
    val least = linesDp(MaterialTheme.typography.labelMediumEmphasized) + 2
    BadgeLayout(badge, role, Modifier.narrowPart(rank, least.dp), content = {}) { _, pill, constraints, pills ->
        val shown = if (pill.width <= constraints.maxWidth) pills() else emptyList()
        layout(shown.maxOfOrNull { it.width } ?: 0, shown.maxOfOrNull { it.height } ?: 0) {
            shown.forEach { it.placeRelative(0, 0) }
        }
    }
}

/** The smallest a style gets for its longest word ([fitWords]), in sp. */
private const val WORD_LEAST_SP = 11f

/**
 * [style] for [text] in a column [widthDp] wide, so that no word is broken: smaller, down to 11 sp, until
 * the longest word fits on a line, with its line height in proportion. A word that doesn't fit even then
 * is broken with a hyphen. A text whose words fit keeps [style] as it is.
 */
@Composable
internal fun fitWords(text: String, style: TextStyle, widthDp: Float): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, widthDp, measurer, density) { fitWords(text, style, widthDp, measurer, density) }
}

/** [fitWords] for a layout that measures its texts itself, down to [leastSp]. */
internal fun fitWords(
    text: String,
    style: TextStyle,
    widthDp: Float,
    measurer: TextMeasurer,
    density: Density,
    leastSp: Float = WORD_LEAST_SP,
): TextStyle {
    if (widthDp <= 0f || !style.fontSize.isSp) return style
    val room = with(density) { widthDp.dp.toPx() }
    val shown = widgetText(text, tags = true)
    val words = wordRanges(shown.text).map { shown.subSequence(it.first, it.last + 1) }
    fun fits(s: TextStyle) = words.all { measurer.measure(it, s, softWrap = false, maxLines = 1).size.width <= room }
    if (fits(style)) return style
    val full = style.fontSize.value
    var size = full - 1f
    while (size >= leastSp) {
        val smaller = style.sized(size)
        if (fits(smaller)) return smaller
        size -= 1f
    }
    return style.sized(minOf(full, leastSp)).copy(hyphens = Hyphens.Auto)
}

/** The smallest a button's label gets for its longest word ([fitLabel]), as drawn at the usual font size, in sp. */
internal const val LABEL_LEAST_SP = 10f

/** A button's label as [fitLabel] has it: its [style], and how many [lines] it may take. */
internal data class FittedLabel(val style: TextStyle, val lines: Int)

/**
 * How the label [text] of a button goes on up to [lines] lines [widthDp] wide with no word broken: smaller, down to
 * [LABEL_LEAST_SP], until its longest word fits on a line ([fitWords]). Where one doesn't even then, the label has one
 * line, which ends in "…". For the buttons of a plugin's page, and those, the switches and the options of a card.
 */
@Composable
internal fun fitLabel(text: String, style: TextStyle, widthDp: Float, lines: Int = 2): FittedLabel {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, widthDp, lines, measurer, density) {
        labelFit(fitWords(text, style, widthDp, measurer, density, leastSp = LABEL_LEAST_SP / density.fontScale), lines)
    }
}

/** [fitted], as [fitWords] made it, for a label of up to [lines] lines: one line where a word would be broken. Pure. */
internal fun labelFit(fitted: TextStyle, lines: Int): FittedLabel =
    if (fitted.hyphens == Hyphens.Auto) FittedLabel(fitted.copy(hyphens = Hyphens.None), 1) else FittedLabel(fitted, lines)

/**
 * [fits], the labels of buttons in one row as each fits alone ([fitLabel]), in one size: the smallest one's. A label
 * keeps its number of lines. Pure.
 */
internal fun evenFits(fits: List<FittedLabel>): List<FittedLabel> {
    val least = fits.minByOrNull { it.style.fontSize.value } ?: return fits
    return fits.map { it.copy(style = least.style) }
}

/** The labels of a row of choices as [fitChoices] has them: each one's fit, and the room at each side of it, in dp. */
internal data class FittedChoices(val labels: List<FittedLabel>, val sideDp: Float)

/** The room at each side of a choice's label in a connected group, Material's, and the least where a word needs more. */
private const val CHOICE_SIDE_DP = 16f
private const val CHOICE_NARROW_SIDE_DP = 8f

/**
 * How [labels] go in a connected group of choices in [style], each choice [widthDp] wide: on up to two lines, with no
 * word broken. A word too long for its line gets the room at its sides first, then all labels get smaller together
 * ([evenFits]). Where a word is too long even then, its label ends in "…".
 */
@Composable
internal fun fitChoices(labels: List<String>, style: TextStyle, widthDp: Float): FittedChoices {
    val usual = labels.map { fitLabel(it, style, widthDp - 2 * CHOICE_SIDE_DP) }
    val narrow = labels.map { fitLabel(it, style, widthDp - 2 * CHOICE_NARROW_SIDE_DP) }
    return if (usual.all { it.style == style }) FittedChoices(usual, CHOICE_SIDE_DP) else FittedChoices(evenFits(narrow), CHOICE_NARROW_SIDE_DP)
}

/** [this] at [sp], with a line height in sp in proportion. */
internal fun TextStyle.sized(sp: Float): TextStyle =
    copy(fontSize = sp.sp, lineHeight = if (lineHeight.isSp) (lineHeight.value * sp / fontSize.value).sp else lineHeight)

/** Where the words of [text] are: a line may break at a space, and after a hyphen inside a word. Pure. */
internal fun wordRanges(text: String): List<IntRange> = WORDS.findAll(text).map { it.range }.toList()

/** A space that doesn't break is a part of its word. Android's `\s` has it, Java's doesn't, so it is named here. */
private val WORDS = Regex("""(?:[^\s-]|[\u00a0\u2007\u202f])+-*|-+""")
