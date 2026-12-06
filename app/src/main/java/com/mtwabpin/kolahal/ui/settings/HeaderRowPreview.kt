// LAST_UPDATED: [2026-11-30 Mon 19:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.HeaderFigures
import com.mtwabpin.kolahal.terminal.HeaderOptions
import com.mtwabpin.kolahal.terminal.HeaderPart
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.MonitorFigures
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.headerParts
import com.mtwabpin.kolahal.terminal.tty.CellStyle
import com.mtwabpin.kolahal.terminal.tty.HeaderCells
import com.mtwabpin.kolahal.ui.home.HeaderMonitor
import com.mtwabpin.kolahal.ui.home.HeaderPartShown
import com.mtwabpin.kolahal.ui.home.inkColor
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.home.rememberNowEachSecond
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.tty.paintCells
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import java.util.Locale

/**
 * What a part's row in Arrange the header (and a module's page) needs to show the part as the header
 * draws it now: the clock setting, the daily unlock limit, the home style ([tty]: the character grid),
 * the modules' own options, the time and the phone's status.
 */
@Immutable
internal data class RowPreviewInputs(
    val clock24: Boolean,
    val unlockLimit: Int,
    val tty: Boolean,
    val now: Long,
    val zone: Int,
    val status: Status,
    val unlocks: Int,
    val profiles: List<Profile>,
    val todoCount: Int,
    val options: HeaderOptions = HeaderOptions.DEFAULT,
)

/**
 * The inputs of every row's preview, read once for the screen. They change with the settings, the
 * status and each minute, or each second while the time module shows seconds (`header.time.seconds`).
 */
@Composable
internal fun rememberRowPreviewInputs(vm: TerminalViewModel): RowPreviewInputs {
    val config = vm.config
    val version by config.version.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val unlocks by vm.unlocksToday.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val todoCount by vm.todoCount.collectAsStateWithLifecycle()
    val seconds = remember(version) { config[Keys.HEADER_TIME_SECONDS] }
    val (now, zone) = if (seconds) rememberNowEachSecond() else rememberNow()
    return remember(version, status, unlocks, profiles, todoCount, now, zone) {
        RowPreviewInputs(
            clock24 = config[Keys.CLOCK_24H],
            unlockLimit = config[Keys.USAGE_UNLOCK_LIMIT],
            tty = HomeStyles.ttyNow(config),
            now = now.time,
            zone = zone,
            status = status,
            unlocks = unlocks,
            profiles = profiles,
            todoCount = todoCount,
            options = HeaderOptions.of(config),
        )
    }
}

/** What a part's row shows of the part, and says of it. This logic does not depend on Compose drawing. */
internal object RowPreview {
    /** The longest words a row's preview adds to what a screen reader says of the row. Longer ones aren't said. */
    const val MAX_WORDS = 32

    /**
     * What part [kind] (`time`, `memory`, …) shows now, as either side of the header would show it:
     * none when it has nothing to show (no alarm set, no todos open, no work profile), and one for
     * each profile. [figures]: the monitor parts' figures ([HeaderFigures]).
     */
    fun parts(
        kind: String,
        inputs: RowPreviewInputs,
        figures: MonitorFigures,
        locale: Locale = Locale.getDefault(),
    ): List<HeaderPart> = headerParts(
        listOf(kind),
        emptyList(),
        inputs.clock24,
        inputs.now,
        inputs.status,
        inputs.unlocks,
        inputs.profiles,
        inputs.todoCount,
        inputs.unlockLimit,
        locale,
        figures,
        inputs.options,
    ).left

    /**
     * What a screen reader hears of [parts] after the row's name: each part's own words, or its text
     * (`14:02`, `memory 62% in use`). Null when there is nothing to say, for the settings button (its
     * name says it all), for the speed (two figures, each second), and when it is longer than [MAX_WORDS].
     */
    fun words(parts: List<HeaderPart>): String? {
        if (parts.any { it.kind == HeaderPart.Kind.SPEED }) return null
        val said = parts.filter { it.kind != HeaderPart.Kind.SETTINGS }
            .map { it.description ?: it.text }
            .filter { it.isNotBlank() }
        if (said.isEmpty()) return null
        return said.joinToString(", ").takeIf { it.length <= MAX_WORDS }
    }

    /**
     * [part] as the tty style's header writes it ([HeaderCells]), each piece in its ink ([color]),
     * bold where the grid is bold, and inverse where the grid is (a profile's tag).
     */
    fun ttyText(part: HeaderPart, color: (Ink) -> Color): AnnotatedString = buildAnnotatedString {
        for (seg in HeaderCells.segs(part)) {
            val style = seg.style
            val inverse = style.has(CellStyle.INVERSE)
            withStyle(
                SpanStyle(
                    color = color(if (inverse) style.bg else style.fg),
                    background = if (inverse) color(style.fg) else Color.Unspecified,
                    fontWeight = if (style.has(CellStyle.BOLD)) FontWeight.Bold else null,
                )
            ) { append(seg.text) }
        }
    }
}

/**
 * Part [kind] on its row in Arrange the header, live, as home's header draws it in the current home
 * style: in the gui style its icon and figure in its ink ([HeaderPartShown]); in the tty style its
 * text as the grid writes it. Nothing when the part has nothing to show now. It isn't a tap target;
 * a screen reader hears its words with the row's, when they are short ([RowPreview.words]).
 * The screen holds the monitor parts' figures ([HeaderMonitor.Hold]).
 */
@Composable
internal fun RowPartPreview(kind: String, inputs: RowPreviewInputs, modifier: Modifier = Modifier) {
    val monitored = remember(kind) { HeaderFigures.kinds(listOf(kind)) }
    // Reads only this part's figure, so a new one each second redraws this row's preview alone.
    val figures = HeaderMonitor.figures(monitored)
    val parts = remember(kind, inputs, figures) { RowPreview.parts(kind, inputs, figures) }
    if (parts.isEmpty()) return
    val words = RowPreview.words(parts)
    val offline = inputs.status.network == "offline"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .widthIn(max = 168.dp)
            .clearAndSetSemantics {
                words?.let { contentDescription = it }
                testTag = "preview-$kind"
            },
    ) {
        for (part in parts) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (inputs.tty) TtyPartShown(part) else HeaderPartShown(part, offline)
            }
        }
    }
}

/**
 * [part] as the tty style's header writes it: its text in the terminal font; for the battery, after
 * the battery the grid's painter draws ([HeaderCells.battery]) and the cell of room after it.
 */
@Composable
private fun TtyPartShown(part: HeaderPart) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (part.kind == HeaderPart.Kind.BATTERY) {
            val grid = rememberTtyGrid()
            val cells = remember(part.battery, part.charging, part.ink) { HeaderCells.battery(part) }
            val m = grid.metrics
            val size = with(LocalDensity.current) { DpSize((cells.grid.cols * m.cellW).toDp(), m.cellH.toDp()) }
            Canvas(Modifier.size(size)) { paintCells(grid, cells.grid, 0f, 0f) }
        }
        Text(RowPreview.ttyText(part) { inkColor(it) }, style = Term.code, maxLines = 1, softWrap = false)
    }
}
