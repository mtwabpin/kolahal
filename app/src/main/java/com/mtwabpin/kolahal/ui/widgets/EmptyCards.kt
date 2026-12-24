// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes

/**
 * An empty card's button, under its words ([EmptyCard]): [label] ("Add todo", "Add reminder"), and
 * what a tap does, [onAdd]: the card's page opens, ready to type a new one.
 */
@Immutable
internal class EmptyAdd(val label: String, val onAdd: () -> Unit)

/**
 * The button an empty card offers ([EmptyAdd]): Kolahal's own Todos and Reminders cards give one
 * where the card takes taps ([OwnCard]). Null everywhere else: nothing is offered, not a dimmed button.
 */
internal val LocalEmptyAdd = compositionLocalOf<EmptyAdd?> { null }

/** The test tag of an empty card's button ([EmptyCard]). */
internal const val EMPTY_ADD_TAG = "empty-add"

/** How wide an empty card's icon is with its ground, in dp: in a large card, and on one line ([EmptyCard]). */
private val EMBLEM = 44.dp
private val EMBLEM_LINE = 40.dp

/** From this width an empty card's button has its label ([EmptyButton]). */
private val EMPTY_LABEL_WIDTH = 120.dp

/**
 * A list's or an agenda's card with nothing to show, in every look: the card's own [icon] and its
 * [words] ("No todos yet"), centered, with [detail] under them, smaller and muted, where the
 * description gives one. No dash and no blank card.
 * - The icon is on a ground of the look's: a circle in Plain, Split and the other looks, a shade
 *   of the tint in Tonal, an accent tile (a rounded square) in Bold, and the Shape look's cookie in
 *   Shape ([rankPolygon]). Without an icon (the card has none, or it is hidden), the words alone.
 * - Large: the name line over them ([NameLine], with the card's badge, its button and Undo), in
 *   Split a tile of its own over a tile that holds the rest. With [LocalEmptyAdd], a tonal button
 *   at the bottom: "Add todo". A name that is hidden leaves its room to the rest. In a tall card
 *   ([listForm]) the words take more lines, and in one a cell wide the button is its + alone.
 * - Wide (a 4x1, a 2x1): icon, words (the detail under them) and the card's name at the end, on one line.
 * - Small: the words and the detail alone.
 * - Bold writes the words in the text color, semibold; the other looks in the quiet color.
 * The card's description says the words and the detail; nothing here is an item of its own but
 * the button.
 */
@Composable
internal fun EmptyCard(words: String, detail: String?, icon: String?, box: WidgetSizes.Box, role: Color, badge: String?) {
    val look = LocalWidgetLook.current
    when (box) {
        WidgetSizes.Box.LARGE -> if (look == WidgetLook.SPLIT) {
            // Split: the name's tile, then one tile with the rest.
            val named = nameShown() || badge != null
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(SplitCorners.GAP)) {
                if (named) Tile(SplitCorners.inColumn(0, 2), lookColors().tile, Modifier.fillMaxWidth().height(40.dp)) {
                    InTile {
                        NameLine(badge, role, Modifier.align(Alignment.CenterStart).padding(horizontal = 18.dp))
                    }
                }
                Tile(
                    SplitCorners.inColumn(if (named) 1 else 0, if (named) 2 else 1),
                    lookColors().tile,
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    InTile {
                        EmptyLarge(words, detail, icon, role, Modifier.padding(horizontal = if (cardLayouts) 16.dp else 12.dp, vertical = 12.dp))
                    }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            NameLine(badge, role)
            EmptyLarge(words, detail, icon, role, Modifier.weight(1f))
        }

        WidgetSizes.Box.WIDE -> UndoCorner(role) {
            SplitWhole { BoxWithConstraints(Modifier.fillMaxSize()) {
                // With the card layouts the name keeps its own width, at the card's end: the words have all the rest.
                val most = maxWidth * 0.36f
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        EmptyEmblem(icon, role, EMBLEM_LINE)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) { EmptyWords(words, detail, centered = false, lines = 1) }
                    LocalUntitled.current?.let {
                        Text(
                            cardText(it),
                            style = MaterialTheme.typography.labelMedium,
                            color = lookColors().muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .then(if (cardLayouts) Modifier.widthIn(max = most) else Modifier.weight(0.6f, fill = false))
                        )
                    }
                }
            } }
        }

        WidgetSizes.Box.SMALL -> UndoCorner(role) {
            SplitWhole {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { EmptyWords(words, detail, centered = true, lines = 2, small = true) }
            }
        }
    }
}

/** [content] marked as drawn inside a Split tile ([LocalInTile]), so nothing in it adds a tile of its own. */
@Composable
private fun InTile(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalInTile provides true, content = content)

/**
 * A large empty card's middle and foot ([EmptyCard]): the icon, the words and the detail centered in
 * the room, and the button at the bottom ([LocalEmptyAdd]). The icon is left out where the room is
 * too low for it (a larger font), and the words keep theirs.
 */
@Composable
private fun EmptyLarge(words: String, detail: String?, icon: String?, role: Color, modifier: Modifier) {
    val add = LocalEmptyAdd.current
    val type = MaterialTheme.typography
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val wordsDp = linesDp(type.bodyMedium) + if (detail != null) linesDp(type.bodySmall) + 2 else 0
            val room = maxHeight.value >= EMBLEM.value + 8 + wordsDp
            // A tall card has the height for more lines, where the icon keeps its own.
            val tall = listForm(maxWidth, maxHeight, LocalOnPage.current) != null &&
                maxHeight.value >= EMBLEM.value + 8 + 4 * wordsDp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (icon != null && room) {
                    EmptyEmblem(icon, role, EMBLEM)
                    Spacer(Modifier.height(8.dp))
                }
                EmptyWords(
                    words,
                    detail,
                    centered = true,
                    lines = if (tall) 4 else if (room) 2 else 3,
                    widthDp = if (tall) this@BoxWithConstraints.maxWidth.value else null
                )
            }
        }
        if (add != null) EmptyButton(add)
    }
}

/**
 * An empty card's [words], and its [detail] under them, smaller and muted: on [lines] lines at most
 * each, cut with "…". A detail that takes more than one breaks between its parts ([DotLines]). In a tall card, [widthDp] wide, no word is broken ([fitWords]). Bold has the words in the text color, semibold; the other looks in the quiet color.
 */
@Composable
private fun EmptyWords(words: String, detail: String?, centered: Boolean, lines: Int, small: Boolean = false, widthDp: Float? = null) {
    val type = MaterialTheme.typography
    val c = lookColors()
    val bold = LocalWidgetLook.current == WidgetLook.BOLD
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Text(
        words,
        style = (if (small) type.bodySmall else type.bodyMedium).let {
            if (bold) it.copy(fontWeight = FontWeight.SemiBold) else it
        }.let { if (widthDp == null) it else fitWords(words, it, widthDp) },
        color = if (bold) c.content else c.muted,
        textAlign = align,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
    if (detail != null) DotText(detail, if (small) type.labelSmall else type.bodySmall, c.muted, lines, Modifier.padding(top = 2.dp), align)
}

/** [text] on up to [lines] lines, broken between its parts where it has some joined with " · " ([DotLines]) and the [cardLayouts] are on. */
@Composable
internal fun DotText(
    text: String,
    style: TextStyle,
    color: Color,
    lines: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified
) {
    if (!cardLayouts) return Text(text, style = style, color = color, textAlign = textAlign, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val broken = remember(text, style, room, lines, measurer) {
            DotLines.wrap(text, lines) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room }
        }
        Text(broken, style = style, color = color, textAlign = textAlign, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Where a line of parts joined with " · " breaks when it takes more than one line: between two parts, with no dot at the
 * line's end, never inside one ("Next: IND v NZ · Sat" over "14:00"). Pure, so it is unit tested.
 */
internal object DotLines {
    /**
     * [text] with its line breaks, on up to [lines] lines, as many parts on each as [fits]. Where a part alone is wider
     * than a line it wraps as any text, but the parts that do fit are not broken. As it is where it is one line, or where
     * the parts need more lines.
     */
    fun wrap(text: String, lines: Int, fits: (String) -> Boolean): String {
        if (lines < 2 || DotJoin.DOT !in text || fits(text)) return text
        val parts = text.split(DotJoin.DOT)
        // A space that doesn't break, inside a part that fits.
        if (!parts.all(fits)) return parts.joinToString(DotJoin.DOT) { if (fits(it)) it.replace(' ', '\u00A0') else it }
        val broken = mutableListOf<String>()
        for (part in parts) {
            val joined = broken.lastOrNull()?.let { it + DotJoin.DOT + part }
            if (joined != null && fits(joined)) broken[broken.lastIndex] = joined else broken += part
        }
        return if (broken.size > lines) text else broken.joinToString("\n")
    }
}

/**
 * The card's [icon] on its look's ground, [side] across ([EmptyCard]): a circle a little lighter
 * than the card (in Tonal a shade of its tint), Bold's accent tile, or Shape's cookie in the role's
 * container. The icon is in the quiet color, the text color on Tonal, the role's on Bold and Shape.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyEmblem(icon: String, role: Color, side: Dp) {
    val scheme = MaterialTheme.colorScheme
    val c = lookColors(LocalWidgetLook.current, role)
    val (shape: Shape, ground: Color, ink: Color) = when (LocalWidgetLook.current) {
        WidgetLook.TONAL -> Triple(CircleShape, scheme.surface.copy(alpha = 0.3f), c.content)
        WidgetLook.BOLD -> scheme.surfaceContainerHighest.let { Triple(RoundedCornerShape(side * 0.32f), it, smallInk(role, it)) }
        WidgetLook.SHAPE -> Triple(rankPolygon(0).toShape(), c.shapeFill, smallInk(role, c.shapeFill))
        else -> Triple(CircleShape, scheme.surfaceContainerHighest, c.muted)
    }
    Box(
        Modifier
            .size(side)
            .background(ground, shape),
        contentAlignment = Alignment.Center
    ) {
        WidgetIconText(icon, MaterialTheme.typography.titleMedium, ink, size = side / 2)
    }
}

/**
 * An empty card's button ([EmptyAdd]): tonal, as wide as the card's content, with + before its
 * label. On Tonal's tinted card its container is a shade of the tint, as the icon's circle is.
 * Under [EMPTY_LABEL_WIDTH] there is no room for the label: + alone, and a screen reader still hears the label.
 */
@Composable
private fun EmptyButton(add: EmptyAdd) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val tonal = LocalWidgetLook.current == WidgetLook.TONAL
    val defaults = ButtonDefaults.filledTonalButtonColors()
    val colors = if (tonal) defaults.copy(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.3f),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) else defaults
    val place = Modifier
        .fillMaxWidth()
        .testTag(EMPTY_ADD_TAG)
    if (maxWidth < EMPTY_LABEL_WIDTH) FilledTonalButton(
        onClick = add.onAdd,
        shapes = ButtonDefaults.shapes(),
        colors = colors,
        contentPadding = PaddingValues(0.dp),
        modifier = place.height(48.dp),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = add.label, modifier = Modifier.size(24.dp))
    } else FilledTonalButton(
        onClick = add.onAdd,
        shapes = ButtonDefaults.shapes(),
        colors = colors,
        modifier = place.height(40.dp),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(add.label, maxLines = 1)
    }
}
