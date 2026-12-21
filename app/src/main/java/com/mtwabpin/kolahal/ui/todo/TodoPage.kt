// LAST_UPDATED: [2026-12-21 Mon 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.rememberToday
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberKeyboardDown
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** The test tags of a todo's page's parts. */
internal object TodoPageTags {
    const val PAGE = "todo-page"
    const val TEXT = "todo-edit"
    const val DESCRIPTION = "todo-edit-description"
    const val DAYS = "todo-edit-days"
    const val TIME = "todo-edit-time"
    const val REMIND = "todo-edit-remind"
    const val PIN = "todo-edit-pin"
    const val TAGS = "todo-edit-tags"
    const val ADD_TAG = "todo-edit-add-tag"
    const val NEW_TAG = "todo-edit-new-tag"
    const val DONE = "todo-page-done"
}

/** What a todo's page reads of the store at once: the todo (null once it is deleted), and the tags of every todo, most used first. */
private data class PageRead(val todo: Todo?, val known: List<String>)

/**
 * Todo [id]'s own page, over the list in the Todo window ([TodoScreen]): a tap on its row, a tap on
 * its words on the widgets page's Todos card, or `gui todo <id>` opens it. Back goes to the list.
 * - Its parts, one under the other, the page scrolling: its text, which wraps but keeps no line break;
 *   its Description, line breaks and all; its Tags, a chip for each with × to take it away and Add tag
 *   ([TagsRow]); its Due date (Today · Tomorrow · Pick a day… · None, as a form's date field has them);
 *   with a day, its Time, in 12- or 24-hour form as the 24-hour setting says (`clock.24h`); with a
 *   time, Remind me, which makes a reminder then ([TodoStore]); and Pin to top. What can't be used
 *   yet is left out, not greyed.
 * - Saving as you go, with no Save or Cancel ([com.mtwabpin.kolahal.terminal.TodoActions.keep]): a day,
 *   a time, a switch or a tag is kept at once; the text and the description are kept when their field
 *   loses the focus, at Enter in the text, when the page is left and when the window goes to the
 *   background. A `#tag` typed in the text goes to its tags. Emptied text can't be kept: the field
 *   says Required, and leaving it puts the text it had back.
 * - Back after any change shows Saved todo with Undo on the list, which puts the todo back as it was
 *   when the page opened ([com.mtwabpin.kolahal.terminal.TodoActions.leavePage]).
 * - At its bottom, in reach of a thumb: Mark done, or Mark not done for a finished todo, which ticks
 *   or unticks it with the usual Undo and goes back to the list. Its menu (⋮) has Delete, which goes
 *   back to the list with Undo.
 * - It follows changes made elsewhere while it is open, as the list does ([TodoStore.changes]): the
 *   widget, a script, the prompt. A field being typed in keeps what is typed. Deleted elsewhere, the
 *   page closes to the list.
 */
@Composable
internal fun TodoPage(id: Long, vm: TodoViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val store = remember { TodoStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val read by produceIo<PageRead?>(null, changes, what = "Todo") {
        val all = store.all()
        PageRead(all.firstOrNull { it.id == id }, TodoTags.byUse(all))
    }
    // Deleted elsewhere: back to the list, unless another todo's page has opened since.
    LaunchedEffect(read) {
        if (read != null && read?.todo == null && vm.opened.value == id) vm.dropTodo()
    }
    val todo = read?.todo
    if (todo == null) {
        // The first read, a frame or two; or the todo has gone and the list comes back.
        CommandScreen(title = {}, onBack = vm::closeTodo, large = false, snackbar = snackbar) {}
        return
    }
    TodoPageContent(todo, read?.known.orEmpty(), vm, snackbar)
}

/** [TodoPage] once its [todo] is read: [known] is the tags of every todo, most used first, which Add tag offers. */
@Composable
private fun TodoPageContent(todo: Todo, known: List<String>, vm: TodoViewModel, snackbar: SnackbarHostState) {
    val actions = vm.actions
    val id = todo.id
    // Moves at midnight: Today on a page left open overnight sets the new day.
    val today = rememberToday()
    val clock24 = rememberClock24()
    val latest by rememberUpdatedState(todo)
    val focus = LocalFocusManager.current
    val keyboardDown = rememberKeyboardDown()
    var menu by remember { mutableStateOf(false) }
    var pickingDay by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }

    // The text and the description as typed. Each takes the store's while it isn't changed here, so a
    // change made elsewhere shows; once typed in, it keeps what is typed until it is kept.
    var text by remember { mutableStateOf(TextFieldValue(todo.text, TextRange(todo.text.length))) }
    var textTyped by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf(TextFieldValue(todo.description.orEmpty())) }
    var descriptionTyped by remember { mutableStateOf(false) }
    LaunchedEffect(todo.text) { if (!textTyped) text = TextFieldValue(todo.text, TextRange(todo.text.length)) }
    LaunchedEffect(todo.description) { if (!descriptionTyped) description = TextFieldValue(todo.description.orEmpty()) }

    // Keeps what is typed: the text with its `#tags` moved out, or the text it had when it was emptied.
    val keepTyped: () -> Unit = {
        if (textTyped) {
            textTyped = false
            val typed = text.text
            val now = latest
            val shown = com.mtwabpin.kolahal.terminal.TodoActions.kept(
                com.mtwabpin.kolahal.terminal.TodoActions.fieldsOf(now),
                com.mtwabpin.kolahal.terminal.TodoActions.fieldsOf(now).copy(text = typed),
            ).text
            text = TextFieldValue(shown, TextRange(shown.length))
            actions.keep(id) { it.copy(text = typed) }
        }
        if (descriptionTyped) {
            descriptionTyped = false
            val typed = description.text
            actions.keep(id) { it.copy(description = typed) }
        }
    }
    val keep by rememberUpdatedState(keepTyped)
    // The window going to the background, and the page going (another todo's page opened over it).
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { keep() }
    DisposableEffect(Unit) { onDispose { keep() } }

    val leave: () -> Unit = {
        keepTyped()
        vm.closeTodo()
    }
    val hasTime = todo.dueDay != null && todo.dueTime != null

    CommandScreen(
        title = {},
        onBack = leave,
        large = false,
        snackbar = snackbar,
        titleActions = {
            Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true })
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                            ),
                            onClick = {
                                menu = false
                                vm.dropTodo()
                                actions.delete(latest)
                            },
                        )
                    }
                }
            }
        },
        // One filled button across the bar at the bottom, as the Notes editor's Open link is.
        actions = {
            Button(
                onClick = {
                    keepTyped()
                    val now = latest
                    vm.dropTodo()
                    actions.toggle(now)
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag(TodoPageTags.DONE),
            ) {
                Icon(painterResource(R.drawable.ic_check), null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(if (todo.done) "Mark not done" else "Mark done")
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(TodoPageTags.PAGE),
        ) {
            val blank = text.text.isBlank()
            TextField(
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                value = text,
                // A todo is one paragraph: a line break typed or pasted becomes a space.
                onValueChange = {
                    val next = it.copy(text = it.text.replace('\n', ' ').replace('\r', ' '))
                    if (next.text != text.text) textTyped = true
                    text = next
                },
                label = { Text("Todo") },
                isError = blank,
                supportingText = if (blank) {
                    { Text("Required") }
                } else null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    keepTyped()
                    focus.clearFocus()
                }),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .onFocusChanged { if (!it.isFocused) keepTyped() }
                    .testTag(TodoPageTags.TEXT),
            )
            Spacer(Modifier.height(12.dp))
            TextField(
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                value = description,
                onValueChange = {
                    if (it.text != description.text) descriptionTyped = true
                    description = it
                },
                label = { Text("Description") },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .onFocusChanged { if (!it.isFocused) keepTyped() }
                    .testTag(TodoPageTags.DESCRIPTION),
            )
            Spacer(Modifier.height(16.dp))
            PageLabel("Tags")
            TagsRow(todo.tags, known) { tags -> actions.keep(id) { it.copy(tags = tags) } }
            Spacer(Modifier.height(16.dp))
            PageLabel("Due date")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag(TodoPageTags.DAYS),
            ) {
                val day = todo.dueDay
                val tomorrow = today.plusDays(1)
                DayChip("Today", day == today, "today") { actions.keep(id) { it.copy(dueDay = today) } }
                DayChip("Tomorrow", day == tomorrow, "tomorrow") { actions.keep(id) { it.copy(dueDay = tomorrow) } }
                val other = day?.takeIf { it != today && it != tomorrow }
                DayChip(other?.let { TimeFormats.dayName(it, today) } ?: FormDays.PICK, other != null, "pick") {
                    // The pickers put the keyboard down: it would come back over the switches after OK.
                    keyboardDown()
                    pickingDay = true
                }
                DayChip("None", day == null, "none") {
                    actions.keep(id) { it.copy(dueDay = null, dueTime = null, remind = false) }
                }
            }
            // A time needs a day, and Remind me a time: left out until there is one.
            if (todo.dueDay != null) {
                Spacer(Modifier.height(16.dp))
                PageLabel("Time")
                FilterChip(
                    selected = hasTime,
                    onClick = {
                        keyboardDown()
                        pickingTime = true
                    },
                    label = { Text(todo.dueTime?.let { TimeFormats.clockFormat(clock24).format(it) } ?: "Pick a time…") },
                    shapes = FilterChipDefaults.shapes(),
                    colors = FilterChipDefaults.filterChipColors(),
                    leadingIcon = {
                        Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(FilterChipDefaults.IconSize))
                    },
                    modifier = Modifier.testTag(TodoPageTags.TIME),
                )
            }
            Spacer(Modifier.height(8.dp))
            if (hasTime) SwitchRow("Remind me", todo.remind, tag = TodoPageTags.REMIND) { on ->
                actions.keep(id) { it.copy(remind = on) }
            }
            SwitchRow("Pin to top", todo.pinned, tag = TodoPageTags.PIN) { on -> actions.keep(id) { it.copy(pinned = on) } }
        }
    }
    // In the window's GUI theme, as the page under them.
    if (pickingDay) GuiTheme {
        TodoDayPicker(
            day = todo.dueDay,
            today = today,
            clearable = false,
            onDismiss = { pickingDay = false },
            onPick = { day ->
                pickingDay = false
                actions.keep(id) { it.copy(dueDay = day) }
            },
        )
    }
    if (pickingTime) GuiTheme {
        TodoTimePicker(
            time = todo.dueTime,
            clock24 = clock24,
            clearable = todo.dueTime != null,
            onDismiss = { pickingTime = false },
            onPick = { time ->
                pickingTime = false
                actions.keep(id) { it.copy(dueTime = time, remind = if (time == null) false else it.remind) }
            },
        )
    }
}

/** A label over the page's chips or a row, as a text field has its own inside it. */
@Composable
private fun PageLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

/**
 * The page's Tags: a chip for each of [tags], outlined in the accent, whose tap (or its ×) takes it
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
        modifier = Modifier.testTag(TodoPageTags.TAGS),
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
                modifier = Modifier.testTag("${TodoPageTags.TAGS}-$tag"),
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
            modifier = Modifier.testTag(TodoPageTags.ADD_TAG),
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
            .testTag(TodoPageTags.NEW_TAG),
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
                modifier = Modifier.testTag("${TodoPageTags.NEW_TAG}-$tag"),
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
            modifier = Modifier.testTag("${TodoPageTags.NEW_TAG}-new"),
        )
    }
}

/** A day's chip, tagged [TodoPageTags.DAYS] and [tag]: its check while it is the picked one, as a form's date field has them. */
@Composable
private fun DayChip(word: String, on: Boolean, tag: String, onClick: () -> Unit) {
    FilterChip(
        selected = on,
        onClick = onClick,
        modifier = Modifier.testTag("${TodoPageTags.DAYS}-$tag"),
        label = { Text(word) },
        shapes = FilterChipDefaults.shapes(),
        colors = FilterChipDefaults.filterChipColors(),
        leadingIcon = if (on) {
            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
    )
}

/** On or off: a row as wide as the page, its label and a switch. A tap anywhere on it toggles it. */
@Composable
private fun SwitchRow(label: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp)
            .testTag(tag),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = on, onCheckedChange = null)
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
 * The time picker, for a todo's due time: in 12- or 24-hour form as [clock24] says (`clock.24h`), as
 * the chip beside it shows the time; [time] picked, or 9:00. OK gives the time to [onPick]; with
 * [clearable], Clear gives null.
 */
@Composable
private fun TodoTimePicker(
    time: LocalTime?,
    clock24: Boolean,
    clearable: Boolean,
    onDismiss: () -> Unit,
    onPick: (LocalTime?) -> Unit,
) {
    val clock = rememberTimePickerState(
        initialHour = time?.hour ?: 9,
        initialMinute = time?.minute ?: 0,
        is24Hour = clock24,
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

