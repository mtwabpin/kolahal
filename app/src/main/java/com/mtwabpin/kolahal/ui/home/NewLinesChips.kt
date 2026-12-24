// LAST_UPDATED: [2026-12-24 Thu 12:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.NewSources
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.tty.TtyChipRow

/** The row's tag in both styles. A chip's is this, a dash and its place, as a name would show through `scramble`. */
internal const val NEW_LINES_TAG = "new-lines"

/** One chip: the source's [name] as it shows, how many of its lines are new ([count]), and whether the log shows only them ([on]). */
internal data class NewLinesChip(val name: String, val count: Int, val on: Boolean) {
    /** What a screen reader says: "Messages, 3 new". */
    val spoken: String get() = "$name, $count new"
}

/**
 * Lab's New lines by app ([Lab.Feature.NEW_LINES]): when you come back and lines from two or more sources are new, a chip
 * for each, right over the prompt ([NewSources]). A tap shows only that source's lines, as Filter in a line's sheet
 * does, and another tap shows every line. The row goes while something is typed, and for good with the next command.
 * While the feature is off, nothing is composed or read.
 */
@Composable
internal fun NewLinesChips(vm: TerminalViewModel, tty: Boolean, configVersion: Int) {
    if (!remember(configVersion) { Lab.has(vm.config, Lab.Feature.NEW_LINES) }) return
    val rows by vm.rows.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val shown = remember { NewSources.Shown() }
    var visit by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        shown.forget()
        visit++
    }
    val sources = remember(rows, filter, visit) { shown.update(rows, vm.rowsMarks, filter) }
    val typing by remember(vm) { derivedStateOf { vm.input.text.isNotEmpty() } }
    val scramble = LocalScramble.current
    val chips = remember(sources, filter, scramble) {
        sources.map { NewLinesChip(scrambledFilter(it.name, scramble), it.count, on = it.filter == filter) }
    }
    val onTap: (Int) -> Unit = { i -> sources.getOrNull(i)?.let { vm.filterLog(if (it.filter == filter) null else it.filter) } }
    val visible = chips.isNotEmpty() && !typing
    if (tty) {
        if (visible) TtyChipRow(
            chips.map { "${it.name} ${it.count}" to it.on },
            tag = NEW_LINES_TAG,
            chipTag = { "$NEW_LINES_TAG-$it" },
            spoken = { chips[it].spoken },
            onTap = onTap,
        )
        return
    }
    val motion = MaterialTheme.motionScheme
    // The last chips stay while the row shrinks.
    val drawn = lastShown(chips.takeIf { it.isNotEmpty() })
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Bottom) + fadeOut(motion.defaultEffectsSpec()),
    ) {
        drawn?.let { NewLinesRow(it, onTap) }
    }
}

/** The GUI style's row: Material's filter chips, 48 dp to touch, in one line that scrolls sideways. */
@Composable
private fun NewLinesRow(chips: List<NewLinesChip>, onTap: (Int) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(NEW_LINES_TAG),
    ) {
        itemsIndexed(chips) { i, chip ->
            FilterChip(
                selected = chip.on,
                onClick = { onTap(i) },
                shapes = FilterChipDefaults.shapes(),
                label = {
                    // A long name is cut, never the number after it.
                    Row(
                        Modifier
                            .widthIn(max = 200.dp)
                            .clearAndSetSemantics { contentDescription = chip.spoken },
                    ) {
                        Text(chip.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(" ${chip.count}", maxLines = 1)
                    }
                },
                colors = FilterChipDefaults.filterChipColors(),
                modifier = Modifier.testTag("$NEW_LINES_TAG-$i"),
            )
        }
    }
}
