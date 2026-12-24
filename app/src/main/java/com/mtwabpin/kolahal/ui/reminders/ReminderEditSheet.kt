// LAST_UPDATED: [2026-12-25 Fri 00:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.shrinkToFit
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn

/**
 * The sheet that changes a reminder ([r]), with the composer's parts: its words, the When and Repeat
 * chips, and what will be set. It opens on the reminder as it is: its time on its chip (Tomorrow
 * 9:00), or on a chip of its own, and how it repeats ([ReminderChoice.of]). A time typed in the
 * words works as in the composer ([ReminderDraft]); one the words had already ("Standup at 18:30")
 * stays part of them.
 * - Save ([onSave]) sets the words without the time, at the time chosen, read again as it is saved, or
 *   at its own time to the second when that was left alone;
 *   when it can't (no time, one that has passed, no words), the summary's line says why instead,
 *   until something changes. Delete ([onDelete]) deletes it, with Undo; Cancel and Back change
 *   nothing. The three are as tall as the field.
 */
@Composable
internal fun EditReminderSheet(
    r: Reminder,
    at: Moment,
    clock24: Boolean,
    onDismiss: () -> Unit,
    onSave: (ReminderPhrase.When, String) -> Unit,
    onDelete: () -> Unit,
) {
    val draft = remember(r.id) {
        val (time, repeats) = ReminderChoice.of(r, at.zone)
        ReminderDraft(TextFieldState(r.text), time, repeats, original = r.text, edited = r)
    }
    ReminderSheet(draft, at, clock24, "Edit reminder", "Save", "reminder-edit", onDismiss, onSave, onDelete)
}

/**
 * The same sheet for a past reminder ([p], under Past): "Remind again", on its words with no time
 * chosen yet. Add ([onSave]) sets them as a new reminder at the time chosen, as Save does above;
 * Cancel and Back set nothing. It has no Delete: the long press and the swipe remove a past one.
 */
@Composable
internal fun RemindAgainSheet(
    p: PastReminder,
    at: Moment,
    clock24: Boolean,
    onDismiss: () -> Unit,
    onSave: (ReminderPhrase.When, String) -> Unit,
) {
    val draft = remember(p.id) { ReminderDraft(TextFieldState(p.text), original = p.text) }
    ReminderSheet(draft, at, clock24, "Remind again", "Add", "reminder-again", onDismiss, onSave, onDelete = null)
}

/**
 * The body of [EditReminderSheet] and [RemindAgainSheet]: [title], the field and chips on [draft],
 * and the buttons at the foot, Delete (when there is [onDelete]), Cancel and [save]. [tag] names
 * its parts in tests: `<tag>-text`, `<tag>-save`, `<tag>-when-…`.
 */
@Composable
private fun ReminderSheet(
    draft: ReminderDraft,
    at: Moment,
    clock24: Boolean,
    title: String,
    save: String,
    tag: String,
    onDismiss: () -> Unit,
    onSave: (ReminderPhrase.When, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val look = rememberLook(draft, at)
    var sheet by remember { mutableStateOf<DraftSheet?>(null) }
    // What Save was refused on, and why: it shows until the words or the chips change.
    var problem by remember { mutableStateOf<Pair<Any, String>?>(null) }
    val error = problem?.takeIf { it.first == draft.key() }?.second
    val closer = rememberSheetCloser(onDismiss)

    fun save() {
        val now = draft.look(Moment.now(at.zone))
        val why = when {
            now.line.isBlank() -> return
            now.time == null -> "Pick a time"
            now.text.isBlank() -> NO_TEXT
            now.due == null -> PASSED
            else -> {
                val due = now.due
                val text = now.text
                closer.close { onSave(due, text) }
                null
            }
        }
        problem = why?.let { draft.key() to it }
    }

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { closer.close(onDelete) },
                    colors = ButtonDefaults.filledTonalButtonColors(contentColor = rememberWordsOn(MaterialTheme.colorScheme.secondaryContainer).error),
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON)
                        .testTag("$tag-delete"),
                ) { Text("Delete", maxLines = 1, autoSize = shrinkToFit()) }
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { closer.close() },
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON),
                ) { Text("Cancel", maxLines = 1, autoSize = shrinkToFit()) }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = look.line.isNotBlank(),
                    onClick = ::save,
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON)
                        .testTag("$tag-save"),
                ) { Text(save, maxLines = 1, autoSize = shrinkToFit()) }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle(title)
            ReminderField(
                draft,
                look,
                at,
                placeholder = null,
                tag = "$tag-text",
                onDone = ::save,
                isError = error != null,
                modifier = Modifier.fillMaxWidth(),
            )
            WhenChips(look, at, clock24, tag, PaddingValues(), onTime = {
                draft.lift(at)
                draft.time = it
            }, onPick = { sheet = DraftSheet.PICK })
            RepeatChips(look.repeats, look.day(at), tag, PaddingValues(), onRepeats = {
                draft.lift(at)
                draft.repeats = it
            }, onMore = { sheet = DraftSheet.MORE })
            SummaryLine(look, at, clock24, "$tag-summary", error = error)
        }
    }
    DraftSheets(sheet, draft, at, clock24, tag = tag, onClose = { sheet = null })
}
