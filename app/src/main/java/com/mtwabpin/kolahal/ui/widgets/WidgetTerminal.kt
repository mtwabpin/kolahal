// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/** The cursor of a running terminal card, for tests. */
internal const val TERMINAL_CURSOR_TAG = "terminal-cursor"

/**
 * `terminal`: the newest lines that fit, in the terminal's own font, each on one line with its styles
 * ([cardText]). A longer line ends in "…"; in a tall, narrow card ([NarrowCard]) it goes on, to [WRAP_LINES] at most.
 * - A large card has its icon and its name over them.
 * - While the program is [running][WidgetSpec.Terminal.running], a cursor blinks after the last line.
 */
@Composable
internal fun TerminalBody(spec: WidgetSpec.Terminal, box: WidgetSizes.Box) {
    val small = box == WidgetSizes.Box.SMALL
    val large = box == WidgetSizes.Box.LARGE
    val colors = lookColors()
    val style = Term.code.copy(
        color = colors.content,
        fontSize = if (small) 9.sp else 12.sp,
        lineHeight = if (small) 12.sp else 17.sp,
    )
    Column(Modifier.fillMaxSize()) {
        if (large && LocalUntitled.current != null) {
            BoxWithConstraints {
                // One cell wide the name has the line alone.
                if (NarrowCard.isNarrow(maxWidth, maxHeight)) NarrowName(null, cardRoleColor(spec.base), maxWidth.value, maxHeight.value)
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    spec.base.icon?.let { WidgetIconText(it, MaterialTheme.typography.titleSmall, cardRoleColor(spec.base), 18.dp) }
                    CardName(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f),
            contentAlignment = if (large) Alignment.BottomStart else Alignment.CenterStart,
        ) {
            val line = with(LocalDensity.current) { style.lineHeight.toDp() }
            val fit = (maxHeight / line).toInt().coerceAtLeast(1)
            Column(Modifier.fillMaxWidth()) {
                if (spec.lines.isEmpty() && !spec.running) Text("No output yet", style = style, color = colors.muted, maxLines = 1)
                // A program that runs and wrote nothing yet has a line for its cursor.
                val newest = spec.lines.takeLast(fit).ifEmpty { if (spec.running) listOf("") else emptyList() }
                val wraps = large && NarrowCard.isNarrow(this@BoxWithConstraints.maxWidth, this@BoxWithConstraints.maxHeight)
                val tall = if (wraps) wrappedLines(newest, style, this@BoxWithConstraints.maxWidth, spec.running) else null
                val shown = if (tall == null) newest else newest.takeLast(newestShown(tall, fit))
                shown.forEachIndexed { i, text ->
                    val lines = tall?.let { it[it.size - shown.size + i] } ?: 1
                    Row(Modifier.height(line * lines), verticalAlignment = if (lines > 1) Alignment.Bottom else Alignment.CenterVertically) {
                        Text(
                            cardText(text),
                            style = style,
                            maxLines = lines,
                            softWrap = wraps,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (spec.running && i == shown.lastIndex) TerminalCursor(cardRoleColor(spec.base), small)
                    }
                }
            }
        }
    }
}

/** The most lines one line of output takes in a tall, narrow card. */
private const val WRAP_LINES = 4

/** What the cursor takes after the last line of a large card, in dp ([TerminalCursor]). */
private const val CURSOR_DP = 10

/** How many lines each of [texts] takes in [style] in a card [width] wide, up to [WRAP_LINES]. The last one leaves the cursor its room while the program is [running]. */
@Composable
private fun wrappedLines(texts: List<String>, style: TextStyle, width: Dp, running: Boolean): List<Int> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, width, running, measurer, density, Term.palette) {
        texts.mapIndexed { i, text ->
            val room = if (running && i == texts.lastIndex) width - CURSOR_DP.dp else width
            val px = with(density) { room.toPx() }.toInt().coerceAtLeast(0)
            measurer.measure(widgetText(text), style, maxLines = WRAP_LINES, constraints = Constraints(maxWidth = px))
                .lineCount.coerceIn(1, WRAP_LINES)
        }
    }
}

/** How many of the newest texts show in [room] lines, where each takes as many as [lines] says: at least the last one. Pure. */
internal fun newestShown(lines: List<Int>, room: Int): Int {
    var used = 0
    return lines.reversed().takeWhile { used += it; used <= room }.size.coerceAtLeast(minOf(1, lines.size))
}

/** The block after the last line. It blinks while the card can be seen ([cardSeen]) and stands still otherwise. */
@Composable
private fun TerminalCursor(color: Color, small: Boolean) {
    val blink = if (!cardSeen()) null else rememberInfiniteTransition(label = "cursor")
        .animateFloat(1f, 0.1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "cursor")
    Box(
        Modifier
            .padding(start = 3.dp)
            .size(if (small) 5.dp else 7.dp, if (small) 10.dp else 14.dp)
            .graphicsLayer { alpha = blink?.value ?: 1f }
            .background(color, RoundedCornerShape(1.dp))
            .testTag(TERMINAL_CURSOR_TAG)
    )
}
