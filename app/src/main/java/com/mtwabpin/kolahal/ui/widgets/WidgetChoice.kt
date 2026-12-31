// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.delay

/** The room between two options. */
private val OPTION_GAP = 4.dp

/** The least width of an option on a wide card, and the least height of one on a large card. */
private val OPTION_WIDTH = 48.dp
private val OPTION_HEIGHT = 44.dp

/** From this height, a large card has its name over the options. */
private val NAMED_FROM = 150.dp

/** The least height of the name's line there. */
private val NAME_HEIGHT = 22.dp

/**
 * `choice`: a few options, the chosen one filled. The script reports which is chosen, as a switch's does.
 * - A tap fills the option at once and hands its action to [onTap]. When the run ends ([stamp] moves),
 *   the card shows what the script reports: the new option, or the old one again if the change didn't
 *   work. With no answer in 10 seconds ([WidgetWords.WORKING_MS]) the old one is back too.
 * - A tap on the chosen option starts nothing, and neither does one within 2 seconds of the last with
 *   the same arguments ([WidgetWords.tooSoon]), as on a switch.
 * - A wide card has the options in one row; a large one in up to four columns, with the card's name
 *   over them where it is tall enough. A tall, narrow one has them in one column. Where not all fit, the chosen one is among those shown. A small
 *   card has the chosen one alone, and a tap there is the card's.
 */
@Composable
internal fun ChoiceBody(spec: WidgetSpec.Choice, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?, stamp: Long) {
    val items = spec.items
    // The option tapped, until the run ends.
    var waiting by remember(stamp) { mutableStateOf<Int?>(null) }
    val lastTaps = remember { HashMap<String, Long>() }
    LaunchedEffect(waiting) {
        if (waiting != null) {
            delay(WidgetWords.WORKING_MS)
            waiting = null
        }
    }
    val chosen = (waiting ?: spec.selected?.minus(1))?.takeIf { it in items.indices }
    fun clickOf(index: Int): (() -> Unit)? = onTap?.let { tap ->
        {
            val args = items[index].tap.args.orEmpty()
            val at = SystemClock.elapsedRealtime()
            if (chosen != index && !WidgetWords.tooSoon(lastTaps[args], at)) {
                lastTaps[args] = at
                waiting = index
                tap(items[index].tap)
            }
        }
    }

    val role = cardRoleColor(spec.base)
    if (box == WidgetSizes.Box.SMALL) {
        val shown = chosen ?: 0
        OptionCell(items[shown], shown == chosen, role, clickOf(shown).takeIf { shown != chosen }, Modifier.fillMaxSize())
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val large = box == WidgetSizes.Box.LARGE
        val narrow = large && NarrowCard.isNarrow(maxWidth, maxHeight)
        // How many rows of 48 dp a narrow card has. Its name is there only where all options fit under it.
        fun rowsIn(height: Dp) = ((height + OPTION_GAP) / (48.dp + OPTION_GAP)).toInt()
        val columns = when {
            !large -> (maxWidth / OPTION_WIDTH).toInt()
            narrow -> 1
            maxWidth < 220.dp -> if (items.size <= 3) 1 else 2
            items.size <= 4 -> items.size
            else -> (items.size + 1) / 2
        }.coerceIn(1, items.size)
        // The options that fit in [height].
        fun fitIn(height: Dp): Int {
            val rows = if (narrow) rowsIn(height) else if (large) (height / OPTION_HEIGHT).toInt() else 1
            return minOf(items.size, columns * rows.coerceAtLeast(1))
        }
        // The name's line grows with the font size. Where that would cost an option, the name is left out.
        val nameHeight = maxOf(NAME_HEIGHT, linesDp(MaterialTheme.typography.labelMedium).dp)
        val underName = fitIn(maxHeight - nameHeight - OPTION_GAP)
        val named = large && maxHeight >= NAMED_FROM &&
                underName >= if (narrow) items.size else fitIn(maxHeight - NAME_HEIGHT - OPTION_GAP)
        val fits = if (named) underName else fitIn(maxHeight)
        // The chosen one is always among those shown.
        val shown = if (chosen != null && chosen >= fits) (0 until fits - 1) + chosen else (0 until fits).toList()
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(OPTION_GAP)) {
            if (named) IconAndName(spec.base.icon, role, Modifier.fillMaxWidth().height(nameHeight))
            shown.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(OPTION_GAP)) {
                    row.forEach { OptionCell(items[it], it == chosen, role, clickOf(it), Modifier.weight(1f).fillMaxHeight(), narrow) }
                    // A short last row keeps its options as wide as the others.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * One option: filled in [role] and rounder while [on], else on the look's tile. A narrow cell has its
 * icon over the label, and the value under it where it is tall enough; a wide or a low one has them in
 * a row. A screen reader hears the value either way. A null [onClick] takes no tap. In a [narrow] card an
 * option with a value has it in place of the icon, and the label takes a second line where the cell is tall enough.
 */
@Composable
private fun OptionCell(option: WidgetSpec.Option, on: Boolean, role: Color, onClick: (() -> Unit)?, modifier: Modifier, narrow: Boolean = false) {
    val looks = lookColors(role = role)
    val type = MaterialTheme.typography
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val ground by animateColorAsState(if (on) looks.accent else looks.tile, effects, label = "option")
    val ink by animateColorAsState(if (on) looks.onAccent else looks.content, effects, label = "option ink")
    val corner by animateDpAsState(if (on) 28.dp else 12.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "option corner")
    val (label, tap, _, value) = option
    // A narrow card has the value in the icon's place: it says more.
    val icon = option.icon.takeUnless { narrow && value != null }
    // The height of all a cell has, with its label on two lines.
    val twoLines = (if (icon == null) 0 else 22) + linesDp(type.labelMedium) * 2 + (if (value == null) 0 else linesDp(type.labelSmall)) + 4
    BoxWithConstraints(
        modifier
            // The spring can swing under 0.
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(ground)
            .partTap(tap.label, Role.RadioButton, onClick = onClick)
            .semantics {
                selected = on
                contentDescription = ControlValues.said(label, value)
            },
        contentAlignment = Alignment.Center
    ) {
        val high = maxHeight
        val wide = maxWidth
        if (icon == null || (high >= 48.dp && maxWidth < 120.dp)) {
            Column(Modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                icon?.let { WidgetIconText(it, type.titleMedium, ink, 22.dp) }
                if (narrow && high >= twoLines.dp) {
                    val fit = fitLabel(label, type.labelMedium, wide.value - 8)
                    Text(
                        label, color = ink, style = fit.style, maxLines = fit.lines,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    )
                } else OneLine(label, type.labelMedium, ink)
                if (value != null && high >= (if (icon == null) 40.dp else 60.dp)) {
                    OneLine(value, type.labelSmall, ink.copy(alpha = 0.8f))
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WidgetIconText(icon, type.titleMedium, ink, 20.dp)
                OneLine(label, type.labelMedium, ink, Modifier.weight(1f))
                value?.let { OneLine(it, type.labelSmall, ink.copy(alpha = 0.8f)) }
            }
        }
    }
}

/** The card's [icon], where it has one, in [color], and its name ([CardName]): the top line of a choice and a counter. */
@Composable
internal fun IconAndName(icon: String?, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon?.let { WidgetIconText(it, MaterialTheme.typography.titleSmall, color, 18.dp) }
        CardName(Modifier.weight(1f))
    }
}

/** [text] on one line, cut at its end. */
@Composable
internal fun OneLine(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
