// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.widgets.CardWords
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge
import java.time.ZoneId

/**
 * `countdown`: the time to a moment, or since it. Kolahal does the ticking: the script gave the
 * moment once, and no run is needed as time passes.
 * - The time moves by the minute, with the header's clock ([rememberNow]).
 * - It moves by the second ([EverySecond]) only while the text shows seconds and the card can be seen.
 *   A tick draws the number again ([CountdownValue]), not the whole card.
 * - The number is big and its unit small: "36 days" ([WidgetWords.Count]).
 * - With a start (`from`), a bar runs from the start to the moment. In a wide box the bar takes the
 *   label's place. A small box has no bar. A large box has the time at its top and the bar at its
 *   bottom, with the start and the moment under its ends: "1 Oct" and "20 Dec"
 *   ([WidgetWords.countdownEnds]).
 * - The bar is a wave that stands still ([LevelBar] with `wavy`). A countdown that waits is not at
 *   work. A wave that moves is drawn again on every frame, for days; a still one costs nothing.
 * - The bar moves in steps ([WidgetWords.barStep]), so a clock that ticks does not draw it again
 *   every second.
 * - With [cardLayouts], a large card with no bar has the number a step larger, where its height has room for it.
 * - A badge ([cardBadge]) is at the end of the number's line; where a wide card's label shares that
 *   line, right after the number. It goes when the line can't hold it ([BadgedLine]). A small card
 *   leaves it out.
 * - With no label the card's name is the label. With one, a large card has the name small over the
 *   number ([NameOverLabel]).
 * - A tall, narrow card has the unit under the number, in every look ([NarrowCountdown]).
 * - One that counts up ([WidgetSpec.Countdown.up]) has the time that has passed ([CountUp]) and no
 *   bar. Plain and Tonal lay it out their own way ([CountUpBody]); the other looks draw it as they
 *   draw a wait without a start, with the day it began as the moment.
 */
@Composable
internal fun CountdownBody(spec: WidgetSpec.Countdown, box: WidgetSizes.Box) {
    // A dot a day or a calendar page ([CountdownDaysBody]), in every look but Poster, which keeps its number.
    if (CountdownDays.counts(spec.style) && LocalWidgetLook.current != WidgetLook.POSTER) return CountdownDaysBody(spec, box)
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    // The time now, in seconds. Only what changes with it reads it: the count and the bar's step.
    val now = remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    // The minute's tick. It also comes when home is back on screen, and when the clock is set. A new moment is counted from at once.
    LaunchedEffect(minute, spec.to) { now.longValue = System.currentTimeMillis() / 1000 }
    val count = remember(spec.to, spec.style, spec.reached, spec.up, zone) {
        derivedStateOf {
            if (spec.up) CountUp.count(spec.to, now.longValue, spec.style)
            // Poster on a dot a day or a page counts days on the calendar, as the style's other looks do.
            else if (CountdownDays.counts(spec.style)) CountdownDays.count(spec.to, now.longValue, zone, spec.reached, left = false)
            else WidgetWords.countdown(
                spec.to,
                now.longValue,
                spec.style,
                spec.reached,
                zone
            )
        }
    }
    val ticks by remember(count) { derivedStateOf { count.value.ticks } }
    EverySecond(ticks) { now.longValue = it / 1000 }
    val small = box == WidgetSizes.Box.SMALL
    val large = box == WidgetSizes.Box.LARGE
    val look = LocalWidgetLook.current
    // Shape draws the wait as a ring around a small card too.
    val barless = small && look != WidgetLook.SHAPE
    val bar by remember(barless, spec.from, spec.to) {
        derivedStateOf {
            if (barless) null else WidgetWords.countdownFraction(
                spec.from,
                spec.to,
                now.longValue
            )?.let(WidgetWords::barStep)
        }
    }
    val clock24 = rememberClock24()
    // A large box writes the start and the moment under the bar's ends. They change at most once a day.
    // Bold, Split and Shape write the moment in any box, also without a start: then it is the day
    // ("27 Dec"), or the time on the day itself.
    val from = spec.from
    val day by remember(zone) { derivedStateOf { WidgetWords.localDay(now.longValue, zone) } }
    val ends = if ((large && from != null) || look.untitled()) {
        remember(from, spec.to, zone, clock24, day) {
            val at = Snapshot.withoutReadObservation { now.longValue }
            WidgetWords.countdownEnds(from ?: at, spec.to, at, zone, clock24)
        }
    } else {
        null
    }
    if (look.untitled()) {
        CountdownLook(spec, box, look, count, bar, ends?.second, ends.takeIf { from != null }, now)
        return
    }
    NarrowOr(
        box,
        narrow = { NarrowCountdown(spec, count, bar, moment = null, ends = ends) }
    ) { PlainCountdown(spec, box, count, bar, ends) }
}

/** Plain and Tonal's countdown ([CountdownBody]), with the start and the moment under its bar in [ends]. */
@Composable
private fun PlainCountdown(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    count: State<WidgetWords.Count>,
    bar: Float?,
    ends: Pair<String, String>?
) {
    if (spec.up) {
        CountUpBody(spec, box, count)
        return
    }
    val type = MaterialTheme.typography
    if (!cardLayouts || box != WidgetSizes.Box.LARGE || bar != null || LocalOnPage.current) return PlainCountdownLines(spec, box, count, bar, ends, type.displayMedium)
    // Nothing is under the label: a step larger, so the lower half isn't empty, where the name and the label still fit.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fits = maxHeight >= (linesDp(type.labelMedium, type.displayLarge, type.bodyMedium) + 4).dp
        PlainCountdownLines(spec, box, count, null, ends, if (fits) type.displayLarge.lineHeightInEm() else type.displayMedium)
    }
}

/** The lines of [PlainCountdown], a large card's number in [largest]. */
@Composable
private fun PlainCountdownLines(
    spec: WidgetSpec.Countdown,
    box: WidgetSizes.Box,
    count: State<WidgetWords.Count>,
    bar: Float?,
    ends: Pair<String, String>?,
    largest: TextStyle
) {
    val small = box == WidgetSizes.Box.SMALL
    val large = box == WidgetSizes.Box.LARGE
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    val style = if (large) largest else valueStyle(box)
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = if (large) Arrangement.Top else Arrangement.Center,
        horizontalAlignment = if (small) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        // With no label, the card's name says what the wait is for: "Goa trip". With one, a large card
        // has the name over the number, as a list has it ([NameOverLabel]).
        val label = spec.label ?: LocalUntitled.current
        if (large) NameOverLabel(spec.label, Modifier.padding(bottom = 4.dp))
        // A small card has no badge.
        val badge = spec.cardBadge.takeIf { !small }
        if (!small && !large && bar != null && label != null) {
            // A wide card's bar takes the line under the number: the label goes at the end of the number's line, and the badge right after the number.
            // The number is whole first. A label that gets less than its 160 dp has two lines, and goes where hardly any room is left (a clock at 2x1).
            val number = countWidth(count, style)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val room = (maxWidth - number - 12.dp).coerceAtMost(160.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        BadgedLine(badge, roleColor(spec.base), end = false) { CountdownValue(count, large = false, style) }
                    }
                    if (room >= 40.dp) Text(
                        label,
                        style = type.bodySmall,
                        color = muted,
                        maxLines = if (room < 160.dp) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .widthIn(max = room)
                    )
                }
            }
        } else {
            BadgedLine(badge, roleColor(spec.base), Modifier.fillMaxWidth()) { CountdownValue(count, large, style) }
        }
        if (bar == null || large) label?.let {
            // A small box has room for two short lines: "to 20 / December".
            Text(
                it,
                style = if (large) type.bodyMedium else type.bodySmall,
                color = muted,
                maxLines = if (small) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (small) TextAlign.Center else TextAlign.Start
            )
        }
        bar?.let { fraction ->
            // A large box has the bar at its bottom.
            if (large) Spacer(Modifier.weight(1f))
            // A wave that stands still: a countdown waits, it is not at work.
            LevelBar(
                fraction,
                moving = false,
                roleColor(spec.base),
                Modifier.padding(top = 4.dp),
                wavy = true
            )
            ends?.let { (start, end) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                ) {
                    Text(start, style = type.bodySmall, color = muted, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Text(
                        end,
                        style = type.bodySmall,
                        color = muted,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

/** The width of [CountdownValue] in [style], not large, at its full size. Its digits count as 0, so a tick doesn't change it. */
@Composable
private fun countWidth(count: State<WidgetWords.Count>, style: TextStyle): Dp {
    val word by remember(count) { derivedStateOf { steadyWord(StyledText.capitalized(count.value.value)) } }
    val unit by remember(count) { derivedStateOf { count.value.unit } }
    val unitWidth = widestText(listOfNotNull(unit), MaterialTheme.typography.titleMedium)
    return widestText(listOf(word), style.asValue()) + if (unit == null) 0.dp else unitWidth + 4.dp
}

/** A countdown's number big, in [style], and its unit small: "36 days". It alone is drawn again at each tick. */
@Composable
private fun CountdownValue(count: State<WidgetWords.Count>, large: Boolean, style: TextStyle) {
    val type = MaterialTheme.typography
    val now = count.value
    Row {
        BigText(
            StyledText.capitalized(now.value),
            style,
            Modifier
                .weight(1f, fill = false)
                .alignByBaseline()
        )
        now.unit?.let {
            val unitStyle =
                if (large) type.titleLarge.copy(fontWeight = FontWeight.Bold) else type.titleMedium
            Text(
                it,
                style = unitStyle,
                color = lookColors().muted,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .alignByBaseline()
            )
        }
    }
}

// ---- counting up -----------------------------------------------------------------------------

/** The time since a moment, for a countdown that counts up ([WidgetSpec.Countdown.up]). Pure, so it is unit tested. */
internal object CountUp {
    /**
     * The time from [since] to [now], both in seconds. In [style] "clock" it is hours, minutes and
     * seconds, "1:24:07", and the hours go on past a day; else whole days, "12" and "days". Before
     * [since] it is 0.
     */
    fun count(since: Long, now: Long, style: String?): WidgetWords.Count {
        val (value, unit) = CardWords.passed(since, now, style)
        return WidgetWords.Count(value, unit, ticks = style == "clock")
    }
}

/**
 * Plain and Tonal's countdown that counts up:
 * - Large: the icon and the name at the top, the time at the bottom with the label under it.
 * - A long row: the icon, the name over the label, and the time at the end.
 * - Narrower: the name over the time, in the middle on a small card.
 * A badge is at the end of the name's line ([BadgedLine]); a small card has none.
 */
@Composable
private fun CountUpBody(spec: WidgetSpec.Countdown, box: WidgetSizes.Box, count: State<WidgetWords.Count>) {
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    val role = roleColor(spec.base)
    val small = box == WidgetSizes.Box.SMALL
    val name: @Composable (Modifier) -> Unit = { modifier ->
        BadgedLine(spec.cardBadge.takeIf { !small }, role, modifier) { CardName() }
    }
    val icon: @Composable () -> Unit = {
        spec.base.icon?.let { WidgetIconText(it, type.titleMedium, role, 24.dp) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val named = maxHeight >= 44.dp
        when {
            box == WidgetSizes.Box.LARGE -> Column(Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    icon()
                    name(Modifier.weight(1f))
                }
                Spacer(Modifier.weight(1f))
                CountUpValue(count, 56)
                spec.label?.let { OneLine(it, type.bodyMedium, muted) }
            }

            width >= 240.dp -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                icon()
                Column(Modifier.weight(1f)) {
                    name(Modifier.fillMaxWidth())
                    spec.label?.let { OneLine(it, type.bodySmall, muted) }
                }
                Box(Modifier.widthIn(max = width * 0.6f)) { CountUpValue(count, 40) }
            }

            else -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = if (small) Alignment.CenterHorizontally else Alignment.Start
            ) {
                if (named) name(if (small) Modifier else Modifier.fillMaxWidth())
                CountUpValue(count, if (small) 24 else 36)
            }
        }
    }
}

/** The time that has passed, [size] sp at most, and its unit small after it. It alone is drawn again at each tick. */
@Composable
private fun CountUpValue(count: State<WidgetWords.Count>, size: Int) {
    val type = MaterialTheme.typography
    val now = count.value
    Row {
        BigText(
            now.value,
            type.displayMedium.copy(fontSize = size.sp, lineHeight = (size * 1.12f).sp),
            Modifier
                .weight(1f, fill = false)
                .alignByBaseline()
        )
        now.unit?.let {
            OneLine(
                it,
                type.titleMedium,
                lookColors().muted,
                Modifier
                    .padding(start = 4.dp)
                    .alignByBaseline()
            )
        }
    }
}
