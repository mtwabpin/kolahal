// LAST_UPDATED: [2026-12-23 Wed 14:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/** How long after the last tap the script runs with the final number, in milliseconds. */
internal const val SETTLE_MS = 900L

/** What a screen reader calls − and +. */
internal const val LESS = "Less"
internal const val MORE = "More"

/**
 * What a tap on the card itself does. A counter's own tap only names what − and + run, with the number
 * after it, so a tap beside them is a tap on a card without one.
 */
internal val WidgetSpec.cardTap: WidgetTap?
    get() = if (this is WidgetSpec.Counter) null else base.tap

/** A counter's numbers, exact in decimals: a script's 0.1 + 0.2 is 0.3. Pure, so it is unit tested. */
internal object CounterNumbers {
    /** The most decimals a number keeps. */
    private const val DECIMALS = 4

    /** A number as large as this has no use on a card, and its digits would not be exact. */
    private const val TOO_LARGE = 1e12

    /** [n] with up to [DECIMALS] decimals, and none that are needless: 5.0 is 5. Null for one too large to show. */
    fun exact(n: Double?): BigDecimal? =
        n?.takeIf { it.isFinite() && abs(it) < TOO_LARGE }?.let { trimmed(BigDecimal.valueOf(it).setScale(DECIMALS, RoundingMode.HALF_UP)) }

    /** [n] without needless zeros at its end: 6.0 is 6, and 100 stays 100. */
    fun trimmed(n: BigDecimal): BigDecimal = n.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }

    /** The number a tap that adds [by] (less than 0 for −) makes of [from]: never past [min] or [max]. One already past a limit doesn't move away from it. */
    fun next(from: BigDecimal, by: BigDecimal, min: BigDecimal?, max: BigDecimal?): BigDecimal {
        val n = from + by
        return when {
            by.signum() > 0 && max != null && n > max -> max.max(from)
            by.signum() < 0 && min != null && n < min -> min.min(from)
            else -> n
        }
    }

    /** What the script runs with: the tap's [args], a space and the number [n]: "set 7". */
    fun args(args: String, n: BigDecimal): String = "$args ${trimmed(n).toPlainString()}".trim()
}

/** The number tapped to, and whether the run with it was [sent]. Each tap makes a new one. */
private class Tapped(val number: BigDecimal, val sent: Boolean = false)

/**
 * `counter`: a number with − and +.
 * - Quick taps add up on the card. [SETTLE_MS] after the last one, the script runs once with the final
 *   number after the words of the card's tap ([CounterNumbers.args]). A card that goes away before that
 *   sends the number at once.
 * - When the run ends ([stamp] moves), the card shows what the script reports. With no answer in 10
 *   seconds ([WidgetWords.WORKING_MS]) it is the script's last number again.
 * - A tap at `min` or `max` does nothing, and that button is dim.
 * - Without a tap, the card has the number alone. A null [onTap] (the Widgets screen) draws the buttons, and they take no taps.
 * - A small card has no room for buttons: a tap on it is +. A large one has a bar toward the goal.
 * - A tall, narrow card has the words under the number, and + over −, each as wide as the card.
 */
@Composable
internal fun CounterBody(spec: WidgetSpec.Counter, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?, stamp: Long) =
    // Another day's counter in the same card is another one: this one's number goes with its own words first.
    key(spec.base.tap?.args) { CounterOf(spec, box, onTap, stamp) }

@Composable
private fun CounterOf(spec: WidgetSpec.Counter, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?, stamp: Long) {
    val given = CounterNumbers.exact(spec.value) ?: BigDecimal.ZERO
    val step = CounterNumbers.exact(spec.step)?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
    val min = CounterNumbers.exact(spec.min)
    val max = CounterNumbers.exact(spec.max)
    val sets = spec.base.tap?.args != null
    var tapped by remember { mutableStateOf<Tapped?>(null) }
    val value = tapped?.number ?: given
    val send by rememberUpdatedState<(BigDecimal) -> Unit> { n ->
        spec.base.tap?.let { tap ->
            tap.args?.let { onTap?.invoke(tap.copy(args = CounterNumbers.args(it, n))) }
        }
    }
    LaunchedEffect(stamp) { if (tapped?.sent == true) tapped = null }
    LaunchedEffect(tapped) {
        val now = tapped ?: return@LaunchedEffect
        if (now.sent) {
            delay(WidgetWords.WORKING_MS)
            tapped = null
        } else {
            delay(SETTLE_MS)
            tapped = Tapped(now.number, sent = true)
            send(now.number)
        }
    }
    DisposableEffect(Unit) { onDispose { tapped?.let { if (!it.sent) send(it.number) } } }

    fun change(by: BigDecimal): (() -> Unit)? = if (onTap == null || !sets) null else {
        {
            val from = tapped?.number ?: given
            val to = CounterNumbers.next(from, by, min, max)
            if (to.compareTo(from) != 0) tapped = Tapped(to)
        }
    }

    val looks = lookColors(role = cardRoleColor(spec.base))
    val type = MaterialTheme.typography
    // As many decimals as the numbers and the step have, so the digits stay in place: 1.0, 1.5, 2.0.
    val number = value.setScale(maxOf(value.scale(), step.scale(), given.scale()), RoundingMode.HALF_UP).toPlainString()
    val goal = CounterNumbers.exact(spec.goal)?.takeIf { it.signum() > 0 }
    val under = goal?.let { listOfNotNull("of ${it.toPlainString()}", spec.unit).joinToString(" ") } ?: spec.unit
    val said = listOfNotNull(number, under).joinToString(" ")
    val less: @Composable (Modifier) -> Unit = {
        StepButton("−", LESS, said, filled = false, enabled = min == null || value > min, looks, change(step.negate()), it)
    }
    val more: @Composable (Modifier) -> Unit = {
        StepButton("+", MORE, said, filled = true, enabled = max == null || value < max, looks, change(step), it)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val high = maxHeight
        val roomy = maxWidth >= 240.dp
        when (box) {
            WidgetSizes.Box.SMALL -> Column(
                Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).partTap(MORE, onClick = change(step)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                RollingBigText(number, type.headlineMedium, Modifier.weight(1f, fill = false), looks.content)
                (under ?: spec.label)?.let { OneLine(it, type.labelSmall, looks.muted) }
            }

            WidgetSizes.Box.WIDE -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val button = Modifier.size(minOf(high, 52.dp))
                if (roomy) Column(Modifier.weight(1f)) {
                    IconAndName(spec.base.icon, looks.accent)
                    (spec.label ?: under)?.let { OneLine(it, type.bodySmall, looks.muted) }
                }
                if (sets) less(button)
                Column(if (roomy) Modifier else Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RollingBigText(number, type.headlineMedium, Modifier.weight(1f, fill = false), looks.content)
                        if (roomy && goal == null) spec.unit?.let { OneLine(" $it", type.labelMedium, looks.muted) }
                    }
                    if (!roomy && high >= 46.dp) (spec.label ?: under)?.let { OneLine(it, type.labelSmall, looks.muted) }
                }
                if (sets) more(button)
            }

            WidgetSizes.Box.LARGE -> if (NarrowCard.isNarrow(maxWidth, high)) NarrowParts(gap = 6.dp) {
                NarrowTop(spec.base.icon, looks.accent, rank = 3)
                Box(Modifier.narrowPart(0, 36.dp)) { RollingBigText(number, type.displayMedium, color = looks.content) }
                under?.let { StackWords(it, type.bodySmall, looks.muted, rank = 1, keeps = 2) }
                spec.label?.let { StackWords(it, type.bodySmall, looks.muted, rank = 2, lines = 3) }
                NarrowSpace()
                if (goal != null) Box(Modifier.narrowPart(5, 6.dp)) { GoalBar(value.toFloat() / goal.toFloat(), looks) }
                if (sets) {
                    val button = Modifier.narrowPart(0, 48.dp).fillMaxWidth().height(48.dp)
                    more(button)
                    less(button)
                }
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (high >= 116.dp) IconAndName(spec.base.icon, looks.accent, Modifier.fillMaxWidth())
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RollingBigText(number, type.displayMedium, Modifier.weight(1f, fill = false), looks.content)
                    Column {
                        under?.let { OneLine(it, type.bodySmall, looks.muted) }
                        spec.label?.let { OneLine(it, type.bodySmall, looks.muted) }
                    }
                }
                if (goal != null && high >= 130.dp) GoalBar(value.toFloat() / goal.toFloat(), looks)
                if (sets) Row(Modifier.fillMaxWidth().height(minOf(48.dp, high / 2)), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    less(Modifier.weight(1f).fillMaxHeight())
                    more(Modifier.weight(1.5f).fillMaxHeight())
                }
            }
        }
    }
}

/** How much of the goal is reached: a thin bar, full from the goal on. */
@Composable
private fun GoalBar(part: Float, looks: LookColors) {
    val shown by animateFloatAsState(part.coerceIn(0f, 1f), MaterialTheme.motionScheme.defaultSpatialSpec(), label = "goal")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(looks.tile)) {
        Box(Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(looks.accent))
    }
}

/**
 * − or +: a round button whose corners tighten while pressed. At the limit (not [enabled]) it is dim,
 * and a tap does nothing. A screen reader calls it [says] and hears the number, [said], after each tap.
 */
@Composable
private fun StepButton(
    sign: String,
    says: String,
    said: String,
    filled: Boolean,
    enabled: Boolean,
    looks: LookColors,
    onClick: (() -> Unit)?,
    modifier: Modifier
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 10.dp else 26.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "step")
    val ground: Color = if (filled) looks.accent else looks.accent.copy(alpha = 0.24f)
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(ground)
            .partTap(source = source, onClick = onClick)
            .semantics {
                contentDescription = says
                stateDescription = said
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(sign, style = MaterialTheme.typography.titleLarge, color = if (filled) looks.onAccent else looks.content, maxLines = 1)
    }
}
