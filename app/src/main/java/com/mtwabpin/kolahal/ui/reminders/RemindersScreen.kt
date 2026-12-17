// LAST_UPDATED: [2026-12-17 Thu 11:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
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
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.Instant
import java.time.LocalDateTime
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
            clock24,
            onDismiss = { editing = null },
            onSave = { due, text -> actions.edit(r, due, text) },
        )
    }
}

/**
 * The line under a field that reads a time, always one line, so neither typing nor a failed Add or
 * Save moves the field: the first line of [error] in the error color once Add or Save was pressed on
 * words it can't read ("Usage: remind <when> <text>", read out by TalkBack as it comes), else what
 * the words say ([said]) in the muted color, else an empty line.
 */
@Composable
private fun UnderField(error: String?, said: String?, tag: String) {
    Text(
        error?.lineSequence()?.first() ?: said.orEmpty(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = (if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            .testTag(tag),
    )
}

/** [w] read as a time alone, as the Edit sheet's When field holds it, at this moment in [zone]. */
private fun readWhen(w: List<String>, zone: ZoneId): ReminderPhrase.When? {
    val nowMs = System.currentTimeMillis()
    return ReminderPhrase.readWhen(w, LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone), nowMs, zone)
}

/**
 * The sheet that changes a reminder: its text, and When, read as `remind` reads a time ("tomorrow
 * 9:00", "in 20 min", "every mon 19:00"), with what it understood under it. Save keeps both; on a
 * time it can't read it says so under When instead, until the words change. When starts as the
 * reminder's time in words ([ReminderPhrase.whenWords]).
 */
@Composable
private fun EditReminderSheet(
    r: Reminder,
    clock24: Boolean,
    onDismiss: () -> Unit,
    onSave: (ReminderPhrase.When, String) -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val text = remember(r.id) { TextFieldState(r.text) }
    val whenField = remember(r.id) {
        TextFieldState(ReminderPhrase.whenWords(r, System.currentTimeMillis(), zone, clock24))
    }
    val closer = rememberSheetCloser(onDismiss)
    val (minute, _) = rememberNow()
    val whenTyped = whenField.text.toString()
    val due = remember(whenTyped, minute) { readWhen(ReminderPhrase.words(whenTyped), zone) }
    val said = due?.let { ReminderPhrase.said(it, System.currentTimeMillis(), zone, clock24) }
    val ok = whenTyped.isNotBlank() && text.text.isNotBlank()
    val focus = remember { FocusRequester() }
    // The words Save couldn't read: the message shows until they change.
    var unread by remember(r.id) { mutableStateOf<String?>(null) }
    val error = if (unread == whenTyped) ReminderPhrase.NOT_A_TIME else null

    fun save() {
        if (!ok) return
        // Read again as it is saved: `in 20 min` counts from now.
        val now = readWhen(ReminderPhrase.words(whenField.text.toString()), zone)
        if (now == null) {
            unread = whenField.text.toString()
            return
        }
        closer.close { onSave(now, text.text.toString()) }
    }

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { closer.close() }) { Text("Cancel") }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = ok,
                    onClick = ::save,
                    modifier = Modifier.testTag("reminder-edit-save"),
                ) { Text("Save") }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Edit reminder", style = MaterialTheme.typography.titleLarge)
            TextField(
                state = text,
                label = { Text("Text") },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("reminder-edit-text"),
            )
            TextField(
                state = whenField,
                label = { Text("When") },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { save() },
                isError = error != null,
                supportingText = { UnderField(error, said, "reminder-edit-said") },
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .testTag("reminder-edit-when"),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
    }
}
