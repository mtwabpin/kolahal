// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.time.Instant
import java.time.ZoneId

/** The line of a trip card and the mark that moves on it, for tests. */
internal const val TRIP_LINE_TAG = "trip-line"
internal const val TRIP_MARK_TAG = "trip-mark"

/** How far along a trip is and what is left of it, for the card and for a screen reader. Pure, so it is unit tested. */
internal object TripWords {
    private const val DAY = 86_400L

    /**
     * How far along [spec] is at [now] (in seconds), from 0 to 1.
     * - Its own progress wins. Without one, the clock moves it from the first stop's time to the last one's.
     * - With one time alone, it is known only before the start (0) or after the end (1).
     * - Null when nothing says it.
     */
    fun along(spec: WidgetSpec.Trip, now: Long): Float? {
        spec.progress?.takeIf { it.isFinite() }?.let { return it.coerceIn(0f, 1f) }
        val departs = spec.from.at
        val arrives = spec.to.at
        return when {
            departs != null && now < departs -> 0f
            arrives != null && now >= arrives -> 1f
            departs != null && arrives != null -> ((now - departs).toDouble() / (arrives - departs)).toFloat()
            else -> null
        }
    }

    /**
     * What is left of [spec] at [now] (in seconds): its own words, else by its times "Leaves in 2h 5m",
     * "3h left", "Arrives in 3h" where nothing says it has left, or "Arrived". Its own progress is believed
     * over the times: a late train at 0.8 has not arrived. Null when nothing says it.
     */
    fun left(spec: WidgetSpec.Trip, now: Long): String? {
        spec.left?.let { return it }
        val progress = spec.progress?.takeIf { it.isFinite() }
        val departs = spec.from.at
        val arrives = spec.to.at
        val underway = (progress ?: 0f) > 0f
        return when {
            progress != null && progress >= 1f -> "Arrived"
            departs != null && now < departs && !underway -> "Leaves in ${span(departs - now)}"
            arrives != null && now < arrives -> if (underway || departs != null) "${span(arrives - now)} left" else "Arrives in ${span(arrives - now)}"
            arrives != null && progress == null -> "Arrived"
            else -> null
        }
    }

    /** [seconds], above 0, in days from two days on, else in hours and minutes. A started minute counts, so it is never "0m". */
    private fun span(seconds: Long): String =
        if (seconds >= 2 * DAY) "${seconds / DAY} days" else TimeFormats.duration((seconds + 59) / 60 * 60_000)
}

/**
 * `trip`: something on its way from one stop to another, how far along it is, and its status.
 * - The clock moves it each minute, with no run ([TripWords]).
 * - A large card has the two stops with their times, the line between them, the status and, along its
 *   bottom, the facts. A narrower one and a wide one keep the stops and the line, and one line of words.
 *   A small one has where it goes and what is left. A tall, narrow one has the stops one over the other
 *   with the line running down between them. A tall one has the facts too, one under the other.
 * - The card's icon moves on the line; without one, a dot does.
 */
@Composable
internal fun TripBody(spec: WidgetSpec.Trip, box: WidgetSizes.Box) {
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    // The time itself, not the last tick's: new content counts from the moment it comes.
    val now = remember(minute, spec) { System.currentTimeMillis() / 1000 }
    val clock24 = rememberClock24()
    val format = remember(clock24) { TimeFormats.clockFormat(clock24) }
    fun time(stop: WidgetSpec.Stop): String? = stop.at?.let { Instant.ofEpochSecond(it).atZone(zone).format(format) }
    val from = spec.from
    val to = spec.to
    val along = TripWords.along(spec, now)
    val left = TripWords.left(spec, now)
    val status = spec.status
    val firstFact = spec.facts.firstOrNull()?.let { "${it.label} ${it.value}" }
    val icon = spec.base.icon
    val role = cardRoleColor(spec.base)
    val type = MaterialTheme.typography

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        when {
            box == WidgetSizes.Box.SMALL || (h < 110.dp && w < 200.dp) -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BigText(to.short, type.titleLarge)
                if (h >= 56.dp) TripLine(along, icon, role)
                (left ?: status ?: time(to))?.let { TripQuiet(it, style = type.labelSmall) }
            }

            h >= 110.dp && w >= 240.dp -> Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { CardName() }
                    status?.let { TripStatus(it, spec.statusColor?.let { c -> colorOf(c) } ?: role) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TripEnd(from, time(from), 40, false, Modifier.widthIn(max = w * 0.3f))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        TripLine(along, icon, role)
                        left?.let { TripQuiet(it) }
                    }
                    TripEnd(to, time(to), 40, true, Modifier.widthIn(max = w * 0.3f))
                }
                Spacer(Modifier.weight(1f))
                if (h >= 130.dp) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    // As many as have 72 dp each.
                    spec.facts.take((w / 72.dp).toInt()).forEach { fact ->
                        Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TripQuiet(fact.label, Modifier.alignByBaseline(), type.bodyMedium)
                            Text(
                                fact.value,
                                Modifier.alignByBaseline(),
                                style = type.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            NarrowCard.isNarrow(w, h) -> NarrowParts(gap = 2.dp) {
                val stop = (linesDp(type.titleSmall) + 34).dp
                CardName(Modifier.narrowPart(6, linesDp(type.labelMedium).dp))
                TripEnd(from, time(from), 28, false, Modifier.narrowPart(0, stop))
                TripDown(along, icon, role, Modifier.narrowPart(2, 26.dp, fills = true))
                TripEnd(to, time(to), 28, false, Modifier.narrowPart(0, stop))
                (left ?: status)?.let {
                    StackWords(it, type.titleSmallEmphasized, lookColors().content, rank = 1)
                }
                status?.takeIf { left != null }?.let {
                    StackWords(it, type.bodySmall, lookColors().muted, rank = 3)
                }
                spec.facts.forEach { fact -> StackWords("${fact.label} ${fact.value}", type.bodySmall, lookColors().muted, rank = 5, keeps = 2) }
            }

            h >= 110.dp -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                // A card taller than a 2x2 has the name and each fact on a line of its own.
                val tall = isTall(w, h)
                if (tall) CardName()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TripEnd(from, time(from), 28, false, Modifier.widthIn(max = w * 0.48f))
                    TripEnd(to, time(to), 28, true, Modifier.widthIn(max = w * 0.48f))
                }
                TripLine(along, icon, role)
                Column {
                    (left ?: status)?.let {
                        Text(it, style = type.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    listOfNotNull(status.takeIf { left != null }, firstFact.takeIf { !tall }).joinToString(", ").ifEmpty { null }?.let { TripQuiet(it) }
                }
                if (tall && spec.facts.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val row = linesDp(type.titleSmall) + 4
                    // What the name, the stops, the line and the words leave, with a little air between them.
                    val room = h.value.toInt() - 60 - linesDp(type.labelMedium, type.titleSmall, type.titleSmall, type.bodySmall) - 60
                    spec.facts.take((room / row).coerceAtLeast(0)).forEach { fact ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TripQuiet(fact.label, Modifier.weight(1f).alignByBaseline())
                            Text(
                                fact.value,
                                Modifier.weight(1f, fill = false).alignByBaseline(),
                                style = type.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            else -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TripEnd(from, time(from), 28, false, Modifier.widthIn(max = w * 0.28f))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    TripLine(along, icon, role)
                    val words = listOfNotNull(status ?: left, firstFact).joinToString(", ")
                    if (words.isNotEmpty() && h >= 44.dp) TripQuiet(words)
                }
                TripEnd(to, time(to), 28, true, Modifier.widthIn(max = w * 0.28f))
            }
        }
    }
}

/** What a stop is called where there is room for one name: its code, else its name. The parser asks for one of them. */
private val WidgetSpec.Stop.short: String get() = code ?: name.orEmpty()

/** One end of a trip: its code (else its name) large, and the time under it. */
@Composable
private fun TripEnd(stop: WidgetSpec.Stop, time: String?, size: Int, atEnd: Boolean, modifier: Modifier) =
    Column(modifier, horizontalAlignment = if (atEnd) Alignment.End else Alignment.Start) {
        BigText(stop.short, MaterialTheme.typography.headlineLarge.copy(fontSize = size.sp, lineHeight = (size + 6).sp))
        time?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false) }
    }

/** One quiet line. */
@Composable
private fun TripQuiet(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall) =
    Text(text, modifier, color = lookColors().muted, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The status in its [color], on a pill. A theme's dim color, such as Rosé Pine's good, is moved just far enough to read there ([smallInk]). */
@Composable
private fun TripStatus(text: String, color: Color) {
    val pill = if (LocalWidgetLook.current == WidgetLook.TONAL) lookColors().tile.compositeOver(lookColors().card) else roleContainer(color)
    Text(
        text,
        Modifier
            .padding(start = 8.dp)
            .widthIn(max = 160.dp)
            .clip(CircleShape)
            .background(pill)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        color = smallInk(color, pill),
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** [TripLine] for a tall, narrow card: the way runs down from the first stop to the last. */
@Composable
private fun TripDown(along: Float?, icon: String?, color: Color, modifier: Modifier) {
    val ahead = lookColors().muted.copy(alpha = 0.35f)
    BoxWithConstraints(modifier.width(26.dp).testTag(TRIP_LINE_TAG), contentAlignment = Alignment.TopCenter) {
        val mark = 22.dp
        val y = (maxHeight - mark).coerceAtLeast(0.dp) * (along ?: 0.5f)
        Canvas(Modifier.fillMaxSize()) {
            val line = 4.dp.toPx()
            val x = size.width / 2
            val start = y.toPx() - 5.dp.toPx()
            val rest = (y + mark).toPx() + 5.dp.toPx()
            val end = size.height - line
            if (start > line) drawLine(if (along == null) ahead else color, Offset(x, line / 2), Offset(x, start), line, StrokeCap.Round)
            if (rest < end) {
                drawLine(ahead, Offset(x, rest), Offset(x, end), line, StrokeCap.Round)
                drawCircle(color, line, Offset(x, end))
            }
        }
        Box(Modifier.offset(y = y).size(mark).testTag(TRIP_MARK_TAG), contentAlignment = Alignment.Center) {
            if (icon == null) Box(Modifier.size(12.dp).background(color, CircleShape))
            else {
                // A plane's drawing points up: here it flies down.
                val turn = if (icon == "plane" || icon == "flight") 180f else 0f
                WidgetIconText(icon, MaterialTheme.typography.titleMedium, color, mark, Modifier.rotate(turn))
            }
        }
    }
}

/**
 * The way between the stops, in the direction the card is read: what is behind in [color], what is ahead
 * quiet, and the [icon] at [along]. Null puts it in the middle of a quiet line: on its way, no one knows how far.
 */
@Composable
private fun TripLine(along: Float?, icon: String?, color: Color) {
    val ahead = lookColors().muted.copy(alpha = 0.35f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(26.dp).testTag(TRIP_LINE_TAG),
        contentAlignment = Alignment.CenterStart,
    ) {
        val mark = 22.dp
        val x = (maxWidth - mark).coerceAtLeast(0.dp) * (along ?: 0.5f)
        Canvas(Modifier.fillMaxSize().scale(if (rtl) -1f else 1f, 1f)) {
            val line = 4.dp.toPx()
            val y = size.height / 2
            val start = x.toPx() - 5.dp.toPx()
            val rest = (x + mark).toPx() + 5.dp.toPx()
            val end = size.width - line
            if (start > line) drawLine(if (along == null) ahead else color, Offset(line / 2, y), Offset(start, y), line, StrokeCap.Round)
            if (rest < end) {
                drawLine(ahead, Offset(rest, y), Offset(end, y), line, StrokeCap.Round)
                drawCircle(color, line, Offset(end, y))
            }
        }
        Box(Modifier.offset(x = x).size(mark).testTag(TRIP_MARK_TAG), contentAlignment = Alignment.Center) {
            if (icon == null) {
                Box(Modifier.size(12.dp).background(color, CircleShape))
            } else {
                // A plane's drawing points up: it is turned to where it goes.
                val turn = if (icon != "plane" && icon != "flight") 0f else if (rtl) -90f else 90f
                WidgetIconText(icon, MaterialTheme.typography.titleMedium, color, mark, Modifier.rotate(turn))
            }
        }
    }
}
