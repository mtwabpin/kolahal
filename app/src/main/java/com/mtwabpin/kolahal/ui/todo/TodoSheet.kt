// LAST_UPDATED: [2026-12-17 Thu 17:10]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.VibrantTimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.rememberKeyboardDown
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** The test tags of the edit sheet's parts. */
internal object TodoSheetTags {
    const val TEXT = "todo-edit"
    const val DESCRIPTION = "todo-edit-description"
    const val DAYS = "todo-edit-days"
    const val TIME = "todo-edit-time"
    const val REMIND = "todo-edit-remind"
    const val PIN = "todo-edit-pin"
    const val TAGS = "todo-edit-tags"
    const val ADD_TAG = "todo-edit-add-tag"
    const val NEW_TAG = "todo-edit-new-tag"
    const val SAVE = "todo-edit-save"
}

/**
 * A todo's edit sheet, over the list: its text, which wraps but keeps no line break; its
 * Description (optional), line breaks and all; its Tags, a chip for each with × to take it away
 * and Add tag ([TagsRow]); its Due date (Today · Tomorrow · Pick a day… · None, as a form's date
 * field has them); its Time (optional), in the phone's 12- or 24-hour form; Remind
 * me, which makes a reminder at that time ([TodoStore]), only with a time; and Pin to top. Cancel and
 * Save are at its foot. Save, or Enter in the text, keeps it ([onSave]); empty text can't be saved.
 * A `#tag` typed in its text is added to its tags on Save ([com.mtwabpin.kolahal.terminal.TodoActions.save]).
 * [known]: the tags of every todo, most used first, which Add tag offers.
 */
@Composable
internal fun EditTodoSheet(
    todo: Todo,
    today: LocalDate,
    clock24: Boolean,
    known: List<String>,
    onDismiss: () -> Unit,
    onSave: (TodoStore.Fields) -> Unit,
) {
    var text by remember(todo.id) { mutableStateOf(TextFieldValue(todo.text, TextRange(todo.text.length))) }
    var description by remember(todo.id) { mutableStateOf(TextFieldValue(todo.description.orEmpty())) }
    var day by remember(todo.id) { mutableStateOf(todo.dueDay) }
    var time by remember(todo.id) { mutableStateOf(todo.dueTime) }
    var remind by remember(todo.id) { mutableStateOf(todo.remind) }
    var pinned by remember(todo.id) { mutableStateOf(todo.pinned) }
    var tags by remember(todo.id) { mutableStateOf(todo.tags) }
    var pickingDay by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    val ok = text.text.isNotBlank()
    val closer = rememberSheetCloser(onDismiss)
    val focus = remember { FocusRequester() }
    val hasTime = day != null && time != null
    val save: () -> Unit = {
        if (ok) {
            val fields = TodoStore.Fields(
                text = text.text,
                description = description.text,
                dueDay = day,
                dueTime = time.takeIf { day != null },
                remind = remind && hasTime,
                pinned = pinned,
                tags = tags,
            )
            closer.close { onSave(fields) }
        }
    }
    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            // One row, the two buttons sharing it evenly.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { closer.close() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) { Text("Cancel") }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = ok,
                    onClick = { save() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TodoSheetTags.SAVE),
                ) { Text("Save") }
            }
        },
    ) {
        // The day and time pickers put the keyboard down: it would come back over Remind me after OK.
        val keyboardDown = rememberKeyboardDown()
        Text("Edit todo", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        TextField(
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors(),
            value = text,
            // A todo is one paragraph: a line break typed or pasted becomes a space.
            onValueChange = { text = it.copy(text = it.text.replace('\n', ' ').replace('\r', ' ')) },
            label = { Text("Todo") },
            maxLines = 6,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.noAutofill()
                .fillMaxWidth()
                .focusRequester(focus)
                .testTag(TodoSheetTags.TEXT),
        )
        // In the sheet's own window, once the field is there: the keyboard opens with it.
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Spacer(Modifier.height(12.dp))
        TextField(
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors(),
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (optional)") },
            minLines = 2,
            maxLines = 8,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.noAutofill()
                .fillMaxWidth()
                .testTag(TodoSheetTags.DESCRIPTION),
        )
        Spacer(Modifier.height(16.dp))
        SheetLabel("Tags")
        TagsRow(tags, known) { tags = it }
        Spacer(Modifier.height(16.dp))
        SheetLabel("Due date")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(TodoSheetTags.DAYS),
        ) {
            val tomorrow = today.plusDays(1)
            DayChip("Today", day == today, "today") { day = today }
            DayChip("Tomorrow", day == tomorrow, "tomorrow") { day = tomorrow }
            val other = day?.takeIf { it != today && it != tomorrow }
            DayChip(other?.let { TimeFormats.dayName(it, today) } ?: FormDays.PICK, other != null, "pick") {
                keyboardDown()
                pickingDay = true
            }
            DayChip("None", day == null, "none") {
                day = null
                time = null
                remind = false
            }
        }
        Spacer(Modifier.height(16.dp))
        SheetLabel("Time")
        FilterChip(
            selected = hasTime,
            onClick = {
                keyboardDown()
                pickingTime = true
            },
            label = { Text(time?.let { TimeFormats.clockFormat(clock24).format(it) } ?: "Pick a time…") },
            shapes = FilterChipDefaults.shapes(),
            colors = FilterChipDefaults.filterChipColors(),
            enabled = day != null,
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(FilterChipDefaults.IconSize))
            },
            modifier = Modifier.testTag(TodoSheetTags.TIME),
        )
        Spacer(Modifier.height(8.dp))
        SwitchRow("Remind me", remind && hasTime, enabled = hasTime, tag = TodoSheetTags.REMIND) { remind = it }
        SwitchRow("Pin to top", pinned, enabled = true, tag = TodoSheetTags.PIN) { pinned = it }
    }
    if (pickingDay) TodoDayPicker(
        day = day,
        today = today,
        clearable = false,
        onDismiss = { pickingDay = false },
        onPick = {
            pickingDay = false
            day = it
        },
    )
    if (pickingTime) TodoTimePicker(
        time = time,
        clearable = time != null,
        onDismiss = { pickingTime = false },
        onPick = {
            pickingTime = false
            time = it
            if (it == null) remind = false
        },
    )
}

/** A label over the sheet's chips or a row, as a text field has its own inside it. */
@Composable
private fun SheetLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

/**
 * The sheet's Tags: a chip for each of [tags], outlined in the accent, whose tap (or its ×) takes it
 * away, and Add tag while there is room ([TodoTags.MAX]). Add tag opens a small field under them:
 * the tags of [known] that start with what is typed, a tap adding one, and New tag “…” for a word
 * that is none of them yet; Enter adds what is typed. The field keeps only what a tag may hold,
 * in lower case ([TodoTags.of]). Each change goes to [onChange].
 */
@Composable
private fun TagsRow(tags: List<String>, known: List<String>, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val add: (String) -> Unit = { tag ->
        onChange(TodoTags.merged(tags, listOf(tag)))
        typed = ""
        adding = false
    }
    val accent = MaterialTheme.colorScheme.secondary
    val tagColors = InputChipDefaults.inputChipColors(
        labelColor = accent,
        trailingIconColor = accent,
    )
    val tagBorder = InputChipDefaults.inputChipBorder(enabled = true, selected = false, borderColor = accent.copy(alpha = 0.6f))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag(TodoSheetTags.TAGS),
    ) {
        tags.forEach { tag ->
            InputChip(
                selected = false,
                onClick = { onChange(tags - tag) },
                label = { Text(tag) },
                trailingIcon = {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Remove $tag",
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
                shapes = InputChipDefaults.shapes(),
                colors = tagColors,
                border = tagBorder,
                modifier = Modifier.testTag("${TodoSheetTags.TAGS}-$tag"),
            )
        }
        InputChip(
            selected = adding,
            onClick = { adding = !adding },
            label = { Text("Add tag") },
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(InputChipDefaults.IconSize))
            },
            enabled = tags.size < TodoTags.MAX,
            shapes = InputChipDefaults.shapes(),
            modifier = Modifier.testTag(TodoSheetTags.ADD_TAG),
        )
    }
    if (!adding) return
    val wanted = TodoTags.of(typed)
    val offered = known.filter { it !in tags && it.startsWith(typed) }.take(8)
    Spacer(Modifier.height(8.dp))
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = typed,
        // Only what a tag may hold, in lower case: a `#` typed first goes.
        onValueChange = { v ->
            typed = v.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(TodoTags.MAX_LENGTH)
        },
        label = { Text("Tag") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { wanted?.let(add) }),
        modifier = Modifier.noAutofill()
            .fillMaxWidth()
            .focusRequester(focus)
            .testTag(TodoSheetTags.NEW_TAG),
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    if (offered.isEmpty() && (wanted == null || wanted in tags)) return
    Spacer(Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        offered.forEach { tag ->
            InputChip(
                selected = false,
                onClick = { add(tag) },
                label = { Text(tag) },
                shapes = InputChipDefaults.shapes(),
                modifier = Modifier.testTag("${TodoSheetTags.NEW_TAG}-$tag"),
            )
        }
        if (wanted != null && wanted !in tags && wanted !in known) InputChip(
            selected = false,
            onClick = { add(wanted) },
            label = { Text("New tag “$wanted”") },
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(InputChipDefaults.IconSize))
            },
            shapes = InputChipDefaults.shapes(),
            colors = InputChipDefaults.inputChipColors(
                labelColor = MaterialTheme.colorScheme.primary,
                leadingIconColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.testTag("${TodoSheetTags.NEW_TAG}-new"),
        )
    }
}

/** A day's chip, tagged [TodoSheetTags.DAYS] and [tag]: its check while it is the picked one, as a form's date field has them. */
@Composable
private fun DayChip(word: String, on: Boolean, tag: String, onClick: () -> Unit) {
    FilterChip(
        selected = on,
        onClick = onClick,
        modifier = Modifier.testTag("${TodoSheetTags.DAYS}-$tag"),
        label = { Text(word) },
        shapes = FilterChipDefaults.shapes(),
        colors = FilterChipDefaults.filterChipColors(),
        leadingIcon = if (on) {
            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
    )
}

/** On or off: a row as wide as the sheet, its label and a switch. A tap anywhere on it toggles it. */
@Composable
private fun SwitchRow(label: String, on: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp)
            .testTag(tag),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * Material's calendar in its dialog, to pick a todo's due day: [day] picked, or today shown. OK
 * gives the day to [onPick]; with [clearable], Clear gives null, which takes the day away. The
 * calendar has no pencil that turns it into a typed date, as a form's has none.
 */
@Composable
internal fun TodoDayPicker(
    day: LocalDate?,
    today: LocalDate,
    clearable: Boolean,
    onDismiss: () -> Unit,
    onPick: (LocalDate?) -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day?.let(FormDays::millis),
        initialDisplayedMonthMillis = FormDays.millis(day ?: today),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPick(FormDays.of(it)) } },
                modifier = Modifier.testTag("todo-day-ok"),
            ) { Text("OK") }
        },
        dismissButton = {
            Row {
                if (clearable) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(null) }) { Text("Clear") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        DialogBars()
        DatePicker(
            state = state,
            title = {
                Text("Due date", modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp))
            },
            showModeToggle = false,
        )
    }
}

/**
 * The time picker, in the phone's 12- or 24-hour form, for a todo's due time: [time] picked, or
 * 9:00. OK gives the time to [onPick]; with [clearable], Clear gives null.
 */
@Composable
private fun TodoTimePicker(
    time: LocalTime?,
    clearable: Boolean,
    onDismiss: () -> Unit,
    onPick: (LocalTime?) -> Unit,
) {
    val context = LocalContext.current
    val clock = rememberTimePickerState(
        initialHour = time?.hour ?: 9,
        initialMinute = time?.minute ?: 0,
        is24Hour = remember { DateFormat.is24HourFormat(context) },
    )
    // The vibrant dialog has no title of its own: its title is the first line of its content.
    VibrantTimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onPick(LocalTime.of(clock.hour, clock.minute)) },
                modifier = Modifier.testTag("todo-time-ok"),
            ) { Text("OK") }
        },
        dismissButton = {
            Row {
                if (clearable) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(null) }) { Text("Clear") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        DialogBars()
        Text(
            "Time",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 20.dp),
        )
        TimePicker(clock, shapes = TimePickerDefaults.shapes())
    }
}

