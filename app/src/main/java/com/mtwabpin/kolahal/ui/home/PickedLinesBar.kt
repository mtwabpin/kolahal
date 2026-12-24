// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.tty.TtyChipRow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter

/** The log lines picked now, by id ([com.mtwabpin.kolahal.terminal.PickedLines]); null while none are being picked. The log lights them. */
internal val LocalPicked = compositionLocalOf<Set<Long>?> { null }

/** The bar's tag in both styles, and its buttons': this, a dash and the button's name. */
internal const val PICKED_TAG = "picked"

/** What ends the picking of lines: Back, a Home press, leaving home, and typing. */
@Composable
internal fun PickedLinesEnd(vm: TerminalViewModel, picking: Boolean) {
    BackHandler(enabled = picking && LocalTerminalShown.current) { vm.picked.end() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.picked.end() }
    if (picking) LaunchedEffect(vm) { snapshotFlow { vm.input.text }.filter { it.isNotEmpty() }.collect { vm.picked.end() } }
    if (picking) LaunchedEffect(vm) { vm.sheetCloses.drop(1).collect { vm.picked.end() } }
}

/**
 * How many lines are picked and what to do with them, right over the prompt: Cancel, Copy, Star (Unstar when each has a star) and
 * Delete. Nothing while no lines are being picked.
 */
@Composable
internal fun PickedLinesBar(vm: TerminalViewModel, state: HomeState, tty: Boolean) {
    val picked = LocalPicked.current
    val shown = lastShown(picked) ?: return
    val entries by vm.entries.collectAsStateWithLifecycle()
    val starred = remember(shown, entries) { entries.filter { it.id in shown }.let { lines -> lines.isNotEmpty() && lines.all { it.starred } } }
    val count = shown.size
    // One line's says what a swipe on it says.
    val lines = if (count == 1) "" else " $count lines"
    val star = if (starred) "Unstar" else "Star"
    val onCopy = {
        vm.picked.copy()
        state.swiped("Copied$lines")
    }
    val onStar = {
        vm.picked.star(!starred)
        state.swiped("${star}red$lines")
    }
    val onDelete = { state.moveLines(vm.picked::delete) }
    if (tty) {
        val names = listOf("cancel", "copy", "star", "delete")
        if (picked != null) TtyChipRow(
            listOf("✕ $count" to false, "Copy" to false, star to false, "Delete" to false),
            tag = PICKED_TAG,
            chipTag = { "$PICKED_TAG-${names[it]}" },
            spoken = { listOf("Cancel, $count selected", "Copy", star, "Delete")[it] },
            onTap = { listOf(vm.picked::end, onCopy, onStar, onDelete)[it]() },
        )
        return
    }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = picked != null,
        enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Bottom) + fadeOut(motion.defaultEffectsSpec()),
    ) {
        // The icons at both ends stand on the log's 12 dp margin: a button's own edge is 12 dp around its icon.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(PICKED_TAG),
        ) {
            LabeledIconButton(R.drawable.ic_close, "Cancel", vm.picked::end, Modifier.testTag("$PICKED_TAG-cancel"), tint = Term.fg)
            Text(
                "$count selected",
                style = MaterialTheme.typography.titleMedium,
                color = Term.fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            LabeledIconButton(R.drawable.ic_content_copy, "Copy", onCopy, Modifier.testTag("$PICKED_TAG-copy"), tint = Term.fg)
            LabeledIconButton(
                if (starred) R.drawable.ic_star_fill else R.drawable.ic_star, star, onStar, Modifier.testTag("$PICKED_TAG-star"), tint = Term.fg,
            )
            LabeledIconButton(R.drawable.ic_delete, "Delete", onDelete, Modifier.testTag("$PICKED_TAG-delete"), tint = Term.error)
        }
    }
}
