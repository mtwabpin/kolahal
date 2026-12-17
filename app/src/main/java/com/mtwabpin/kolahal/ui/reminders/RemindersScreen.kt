// LAST_UPDATED: [2026-12-17 Thu 11:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderGroups
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.terminal.ReminderActions
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.ZoneId

/**
 * Reminders (`gui reminders`), in its window of its own ([RemindersActivity]): the reminders,
 * soonest first, under Today, Tomorrow, Later and Repeating ([ReminderGroups]), with a field to add
 * one docked at the bottom. Back closes the window ([onClose]).
 * - The composer ([ReminderComposer]): the words, When and Repeat chips, and Add. A time typed
 *   among the words is read as `remind` reads it ([ReminderPhrase]), first or last: `in 20 min call
 *   mom`, `call mom in 20 min`.
 * - Each row has the reminder's text, and its time and how it repeats under it ([ReminderRow]). A
 *   tap opens Edit; a swipe snoozes it or deletes it; a long press offers Snooze 10 min, Snooze 1 h,
 *   Edit and Delete ([ReminderActionsSheet]). Delete shows Undo ([ReminderActions]).
 * - The ? beside the title shows what you can type ([ReminderHelpSheet]).
 * - The list follows writes made anywhere: the prompt, a reminder that fires, a plugin
 *   ([ReminderStore.changes]), and the groups move on with the clock.
 */
@Composable
internal fun RemindersScreen(vm: RemindersViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val context = LocalContext.current
    val store = remember { ReminderStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val reminders by produceIo<List<Reminder>?>(null, changes, what = "Reminders") { store.all() }
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    val clock24 = rememberClock24()
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val nowMs = minute.time
    val groups = remember(reminders, nowMs, zone) { reminders?.let { ReminderGroups.of(it, nowMs, zone) } }
    val draft = rememberAddDraft()
    val at = rememberMoment()
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var holding by remember { mutableStateOf<Reminder?>(null) }
    var help by remember { mutableStateOf(false) }

    CommandScreen(
        title = { Text("Reminders") },
        onBack = onClose,
        snackbar = snackbar,
        titleActions = {
            LabeledIconButton(R.drawable.ic_help, "What you can type", onClick = { help = true }, modifier = Modifier.testTag("reminder-help"))
        },
        // Docked at the bottom like a chat box: Enter or Add sets the reminder and keeps the keyboard
        // up, with the field right on it, for the next one.
        bottomBar = { ReminderComposer(draft, at, clock24, onAdd = actions::add) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("reminder-list"),
        ) {
            when {
                groups == null -> Unit // the first read; the rows come within a frame or two
                // It fades out as the first reminder comes.
                groups.isEmpty() -> animatedItem(key = "empty") {
                    EmptyNote("No reminders\nAdd one below: what, then when")
                }
                else -> groups.forEach { (group, list) ->
                    item(key = "group-${group.name}") { Box(Modifier.animateItem()) { GroupHeader(group.title) } }
                    itemsIndexed(list, key = { _, r -> r.id }) { i, r ->
                        ReminderRow(
                            r,
                            ReminderGroups.timeLabel(r, group, nowMs, zone, clock24),
                            i,
                            list.size,
                            Modifier.animateItem(),
                            onEdit = { editing = r },
                            onHold = { holding = r },
                            onSnooze = { actions.snooze(r, 10) },
                            onDelete = { actions.cancel(r) },
                        )
                    }
                }
            }
        }
    }

    if (help) ReminderHelpSheet(at, clock24, onDismiss = { help = false })
    holding?.let { r ->
        val repeat = r.repeat?.let { runCatching { Repeat.label(it) }.getOrNull() } ?: "once"
        ReminderActionsSheet(
            r,
            "${TimeFormats.whenLabel(r.at, System.currentTimeMillis(), zone, clock24, capital = true)} · $repeat",
            onDismiss = { holding = null },
            onSnooze = { minutes -> actions.snooze(r, minutes) },
            onEdit = { editing = r },
            onDelete = { actions.cancel(r) },
        )
    }
    editing?.let { r ->
        EditReminderSheet(
            r,
            at,
            clock24,
            onDismiss = { editing = null },
            onSave = { due, text -> actions.edit(r, due, text) },
            onDelete = { actions.cancel(r) },
        )
    }
}
