// LAST_UPDATED: [2026-12-21 Mon 13:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.forms

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.SheetCloser
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.AppIcon
import com.mtwabpin.kolahal.ui.home.SheetShown
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.rememberKeyboardDown
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.widgets.PluginOwner
import com.mtwabpin.kolahal.ui.widgets.WidgetIconText
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import com.mtwabpin.kolahal.widgets.FormField
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The test tag of the sheet's button. */
internal const val FORM_SAVE_TAG = "form-save"

/** The test tag of the line under the sheet's title that names the plugin. */
internal const val FORM_PLUGIN_TAG = "form-plugin"

/** The test tag of the message under the sheet's title. */
internal const val FORM_TOP_TAG = "form-top"

/** The test tag of field [name]'s control: its text field, or its chips' row. */
internal fun formFieldTag(name: String) = "form-field-$name"

/**
 * The form open over home ([TerminalViewModel.form]), on the widgets pages and the log alike. Its
 * run goes through the view model ([TerminalViewModel.runForm]), off the main thread. Back, a tap
 * above the sheet, its run's end, or a Home press close it.
 */
@Composable
fun FormHost(vm: TerminalViewModel) {
    val request by vm.form.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
    // A Home press closes home's sheets, this one too. Leaving home closes it.
    LaunchedEffect(vm) { vm.sheetCloses.drop(1).collect { vm.closeForm() } }
    DisposableEffect(vm) { onDispose { vm.closeForm() } }
    val shown = request ?: return
    SheetShown(vm)
    GuiTheme {
        // A new form starts afresh, also when one replaces another.
        key(shown) {
            // A form that a page or a widget opened names its plugin under its title. A log line's
            // button sits under the plugin's own line, which names it.
            val plugin = if (shown.page) PluginOwner.title(shown.script, scripts) else null
            FormSheet(shown, run = { values -> vm.runForm(shown, values) }, onClose = vm::closeForm, apps = apps, plugin = plugin)
        }
    }
}

/**
 * The sheet of a form ([com.mtwabpin.kolahal.widgets.WidgetForm]), in Material 3 Expressive in
 * both home styles: the title, the fields in order, and the button at the foot, full width, over
 * the keyboard.
 * - The title is the form's, else the action's label, else "Save". Under it, [plugin]: the title
 *   of the plugin whose page or widget opened the form, or its file name when the form is titled
 *   as the plugin ([PluginOwner.formLine]). The button is the form's word, else "Save", red for an action that
 *   removes something ([FormRequest.danger]). A form whose only field is a choice has no button:
 *   picking a choice saves it.
 * - An optional field's label ends with "(optional)", or with its default when it has one:
 *   "(default: 30 days)" ([FormFill.suffix]). A needed field's label and a switch's have nothing.
 * - Each field says what is wrong under it as it is filled in ([FormFill.message]); Save is off
 *   until every field is right.
 * - The first text or number field has the focus and the keyboard; Enter on the last one saves.
 * - On Save the button shows that it is working and the fields lock while [run] runs. When it ran
 *   (or goes on past the wait) the sheet slides down and closes ([onClose]); when the script
 *   refused the values, its message shows under the field it names, or under the title, and the
 *   values stay. A failed run says "Failed:" and the error's first line under the title.
 * - Back or a tap above the sheet closes it without running ([onClose]). A run already going on
 *   isn't stopped.
 * [apps] are what an app field offers; [clock24] and [today] are the clock's form and the day the
 * date fields count from.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FormSheet(
    request: FormRequest,
    run: suspend (Map<String, Any>) -> FormRuns.Outcome,
    onClose: () -> Unit,
    apps: List<AppEntry> = emptyList(),
    clock24: Boolean = rememberClock24(),
    today: LocalDate = remember { LocalDate.now() },
    plugin: String? = null,
) {
    val form = request.form
    var fill by remember(request) { mutableStateOf(FormFill.start(form, today)) }
    val scope = rememberCoroutineScope()
    val closer = rememberSheetCloser(onClose)
    val runs by rememberUpdatedState(run)
    val save: (FormFill) -> Unit = { from ->
        val values = from.values
        when {
            from.running -> Unit
            values == null -> fill = from.tried()
            else -> {
                fill = from.saving()
                scope.launch {
                    val next = fill.answered(runs(values))
                    if (next == null) closer.close() else fill = next
                }
            }
        }
    }
    val typed = remember(form) { FormFill.typed(form) }
    val focus = remember { FocusRequester() }
    val foot: (@Composable ColumnScope.(SheetCloser) -> Unit)? = if (form.savesOnPick) null else {
        {
            SaveButton(FormFill.button(form), request.danger, fill.canSave, fill.running) { save(fill) }
        }
    }
    GuiSheet(onDismiss = onClose, scroll = true, closer = closer, foot = foot) {
        val title = FormFill.title(request)
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        plugin?.let { PluginOwner.formLine(it, title, request.script) }?.let { owner ->
            Text(
                owner,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(FORM_PLUGIN_TAG),
            )
        }
        // A refused or failed run's message opens under the title, so the sheet grows to it rather than jumping.
        AnimatedContent(targetState = fill.top, contentKey = { it != null }, transitionSpec = fadeSwap(), label = "form message") { top ->
            if (top != null) Text(
                top,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag(FORM_TOP_TAG),
            )
        }
        val enabled = !fill.running
        form.fields.forEach { field ->
            Spacer(Modifier.height(16.dp))
            val raw = fill.raw[field.name]
            val message = fill.message(field)
            val label = FormFill.label(field, today, clock24) { pkg -> apps.firstOrNull { it.pkg == pkg }?.label }
            val set = { value: String? -> fill = fill.set(field.name, value) }
            when (field) {
                is FormField.Text, is FormField.Number -> {
                    val last = typed.lastOrNull() == field
                    TypedField(
                        field, label, raw, message, enabled,
                        focus = focus.takeIf { typed.firstOrNull() == field },
                        ime = if (last) ImeAction.Done else ImeAction.Next,
                        onDone = { save(fill) },
                        onChange = set,
                    )
                }

                is FormField.Date -> DateField(field, label, raw, message, enabled, today, set)
                is FormField.Time -> TimeField(field, label, raw, message, enabled, clock24, set)
                is FormField.Choice -> ChoiceField(field, label, raw, message, enabled) { value ->
                    val next = fill.set(field.name, value)
                    fill = next
                    if (form.savesOnPick && value != null) save(next)
                }

                is FormField.Switch -> SwitchField(label, raw == "true", enabled) { set(it.toString()) }
                is FormField.App -> AppField(field, label, raw, message, enabled, apps, set)
            }
        }
    }
}

/**
 * The sheet's button: full width, in thumb reach, 56 dp tall. It is red with [danger], off while
 * a field isn't right ([enabled]), and while [running] it shows that the run is working.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SaveButton(word: String, danger: Boolean, enabled: Boolean, running: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val size = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(size),
        enabled = enabled,
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
        else ButtonDefaults.buttonColors(),
        contentPadding = ButtonDefaults.contentPaddingFor(size),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = size)
            .semantics { if (running) contentDescription = word }
            .testTag(FORM_SAVE_TAG),
    ) {
        // The word and the indicator cross-fade.
        AnimatedContent(targetState = running, transitionSpec = fadeSwap(), label = "form button") { busy ->
            if (busy) LoadingIndicator(
                Modifier
                    .size(32.dp)
                    .clearAndSetSemantics {},
                color = LocalContentColor.current,
            )
            else Text(word, style = ButtonDefaults.textStyleFor(size))
        }
    }
}

/** A field's label over chips or a row, as a text field has its own inside it. */
@Composable
private fun FieldLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

/** What is wrong with a field of chips or a row, under it, as a text field says it. It opens and closes rather than jumping. */
@Composable
private fun FieldMessage(message: String?) {
    AnimatedContent(targetState = message, contentKey = { it != null }, transitionSpec = fadeSwap(), label = "field message") { shown ->
        if (shown != null) Text(
            shown,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp),
        )
    }
}

/** A chip's check while it is picked, at the chip's icon size. */
@Composable
private fun Picked() {
    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize))
}

/**
 * A text or a number field: one line, its label inside it, the hint while it is empty, a number's
 * unit at its end from the start. A text says its length near its limit ([FormFill.counter]).
 * [ime] is Next, or Done on the last such field, where it saves ([onDone]). [focus], on the first,
 * takes the focus and so the keyboard when the sheet opens.
 */
@Composable
private fun TypedField(
    field: FormField,
    label: String,
    raw: String?,
    message: String?,
    enabled: Boolean,
    focus: FocusRequester?,
    ime: ImeAction,
    onDone: () -> Unit,
    onChange: (String?) -> Unit,
) {
    val start = raw.orEmpty()
    var value by remember(field.name) { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    val text = field as? FormField.Text
    val number = field as? FormField.Number
    val hint = text?.hint
    val unit = number?.unit
    val counter = text?.let { FormFill.counter(value.text.trim().length, it.max) }
    val below = message ?: counter
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = value,
        onValueChange = {
            val changed = it.text != value.text
            value = it
            if (changed) onChange(it.text)
        },
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = if (hint != null) {
            { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null,
        // A suffix shows only while the label is up, so the unit sits in the trailing slot: it
        // shows from the start, at the field's end, in the suffix's style.
        trailingIcon = if (unit != null) {
            {
                Text(
                    unit,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier = Modifier.padding(start = 4.dp, end = 16.dp),
                )
            }
        } else null,
        isError = message != null,
        supportingText = if (below != null) {
            { Text(below) }
        } else null,
        keyboardOptions = KeyboardOptions(
            capitalization = if (number != null) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
            keyboardType = when {
                number == null -> KeyboardType.Text
                number.decimals > 0 -> KeyboardType.Decimal
                else -> KeyboardType.Number
            },
            imeAction = ime,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.noAutofill()
            .fillMaxWidth()
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .testTag(formFieldTag(field.name)),
    )
    if (focus != null) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/**
 * A day: Today and Yesterday as chips where the field's limits allow them, and Pick a day…, which
 * opens the calendar limited to them. A day picked there shows on its chip ("2 Dec"). A field that
 * isn't needed is emptied by a tap on its picked chip.
 */
@Composable
private fun DateField(
    field: FormField.Date,
    label: String,
    raw: String?,
    message: String?,
    enabled: Boolean,
    today: LocalDate,
    onChange: (String?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val keyboardDown = rememberKeyboardDown()
    val day = FormDays.day(raw, today)
    val picked = FormDays.picked(field, raw, today)
    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(formFieldTag(field.name)),
        ) {
            FormDays.chips(field, today).forEach { (word, chip) ->
                val on = day == chip
                FilterChip(
                    selected = on,
                    onClick = { onChange(if (on && field.optional) null else chip.toString()) },
                    label = { Text(word) },
                    shapes = FilterChipDefaults.shapes(),
                    colors = FilterChipDefaults.filterChipColors(),
                    enabled = enabled,
                    leadingIcon = if (on) {
                        { Picked() }
                    } else null,
                )
            }
            FilterChip(
                selected = picked != null,
                onClick = {
                    keyboardDown()
                    picking = true
                },
                label = { Text(picked?.let { FormDays.short(it, today) } ?: FormDays.PICK) },
                shapes = FilterChipDefaults.shapes(),
                colors = FilterChipDefaults.filterChipColors(),
                enabled = enabled,
                leadingIcon = if (picked != null) {
                    { Picked() }
                } else null,
            )
        }
        FieldMessage(message)
    }
    if (picking) DayPicker(field, field.label ?: field.name, day, today, onDismiss = { picking = false }) {
        picking = false
        onChange(it.toString())
    }
}

/**
 * Material's calendar in its dialog, for a date field: [label] on top, [day] picked, and only the
 * days within the field's limits can be picked. OK gives the day to [onPick]. The calendar has no
 * pencil that turns it into a typed date: Material draws that field itself, where [noAutofill]
 * can't reach it, in a dialog's window, which isn't kept from autofill.
 */
@Composable
private fun DayPicker(
    field: FormField.Date,
    label: String,
    day: LocalDate?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    val allowed = remember(field, today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                FormDays.inside(FormDays.of(utcTimeMillis), field, today)

            override fun isSelectableYear(year: Int): Boolean = year in FormDays.years(field, today)
        }
    }
    // The calendar takes no day outside its years: it opens on the picked day, else today, else its first year.
    val years = remember(field, today) { FormDays.years(field, today) }
    val picked = day?.takeIf { it.year in years }
    val opens = picked ?: today.takeIf { it.year in years } ?: LocalDate.of(years.first, 1, 1)
    val state = rememberDatePickerState(
        initialSelectedDateMillis = picked?.let(FormDays::millis),
        initialDisplayedMonthMillis = FormDays.millis(opens),
        yearRange = years,
        selectableDates = allowed,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPick(FormDays.of(it)) } },
            ) { Text("OK") }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DialogBars()
        DatePicker(
            state = state,
            title = {
                Text(label, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp))
            },
            showModeToggle = false,
        )
    }
}

/**
 * A time of day: a chip with the time in the clock's form ([FormTimes.shown]), or Pick a time…,
 * which opens the time picker the script sheet uses for Daily at. A field that isn't needed has
 * Clear in the picker.
 */
@Composable
private fun TimeField(
    field: FormField.Time,
    label: String,
    raw: String?,
    message: String?,
    enabled: Boolean,
    clock24: Boolean,
    onChange: (String?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val keyboardDown = rememberKeyboardDown()
    val shown = FormTimes.shown(raw, clock24)
    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        FilterChip(
            selected = shown != null,
            onClick = {
                keyboardDown()
                picking = true
            },
            label = { Text(shown ?: FormTimes.PICK) },
            shapes = FilterChipDefaults.shapes(),
            colors = FilterChipDefaults.filterChipColors(),
            enabled = enabled,
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(FilterChipDefaults.IconSize))
            },
            modifier = Modifier.testTag(formFieldTag(field.name)),
        )
        FieldMessage(message)
    }
    if (picking) {
        val start = FormTimes.time(raw)
        val clock = rememberTimePickerState(
            initialHour = start?.hour ?: 8,
            initialMinute = start?.minute ?: 0,
            is24Hour = clock24,
        )
        // The vibrant dialog has no title of its own: its title is the first line of its content.
        VibrantTimePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    picking = false
                    onChange(FormTimes.raw(clock.hour, clock.minute))
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (field.optional && shown != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        picking = false
                        onChange(null)
                    }) { Text("Clear") }
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { picking = false }) { Text("Cancel") }
                }
            },
        ) {
            DialogBars()
            Text(
                field.label ?: field.name,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(bottom = 20.dp),
            )
            TimePicker(clock, shapes = TimePickerDefaults.shapes())
        }
    }
}

/**
 * One of a few choices, as chips, each with its icon where it has one ([WidgetIconText]), else a
 * check while it is picked. A choice that isn't needed is emptied by a tap on its picked chip.
 */
@Composable
private fun ChoiceField(
    field: FormField.Choice,
    label: String,
    raw: String?,
    message: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(formFieldTag(field.name)),
        ) {
            field.choices.forEach { choice ->
                val on = raw == choice.value
                val icon = choice.icon
                FilterChip(
                    selected = on,
                    onClick = { onPick(if (on && field.optional) null else choice.value) },
                    label = { Text(choice.label) },
                    shapes = FilterChipDefaults.shapes(),
                    colors = FilterChipDefaults.filterChipColors(),
                    enabled = enabled,
                    leadingIcon = when {
                        icon != null -> {
                            { WidgetIconText(icon, MaterialTheme.typography.labelLarge, size = FilterChipDefaults.IconSize) }
                        }

                        on -> {
                            { Picked() }
                        }

                        else -> null
                    },
                )
            }
        }
        FieldMessage(message)
    }
}

/** On or off: a row as wide as the sheet, its label and a switch. A tap anywhere on it toggles it. */
@Composable
private fun SwitchField(label: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * An app: a row with the picked app's icon and name, or Pick an app…, which opens the list of the
 * user's apps ([AppPicker]). The script gets the app's package name.
 */
@Composable
private fun AppField(
    field: FormField.App,
    label: String,
    raw: String?,
    message: String?,
    enabled: Boolean,
    apps: List<AppEntry>,
    onChange: (String?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val keyboardDown = rememberKeyboardDown()
    val app = remember(raw, apps) { raw?.let { pkg -> apps.firstOrNull { it.pkg == pkg } } }
    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        Surface(
            onClick = {
                keyboardDown()
                picking = true
            },
            enabled = enabled,
            shape = TextFieldDefaults.roundedShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag(formFieldTag(field.name)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (app != null) {
                    AppIcon(app, 32.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    app?.label ?: raw?.takeIf { it.isNotBlank() } ?: PICK_APP,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FieldMessage(message)
    }
    if (picking) AppPicker(apps, onDismiss = { picking = false }) {
        picking = false
        onChange(it.pkg)
    }
}

/** What an app field says before an app is picked, and its list's title. */
private const val PICK_APP = "Pick an app…"

/**
 * The user's apps as the app list shows them, hidden ones left out, each once, by name, with a
 * search field over them. A tap picks one ([onPick]).
 */
@Composable
private fun AppPicker(apps: List<AppEntry>, onDismiss: () -> Unit, onPick: (AppEntry) -> Unit) {
    var query by remember { mutableStateOf("") }
    val listed = remember(apps) {
        apps.filterNot { it.hidden }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }
    val shown = remember(listed, query) {
        val folded = Fuzzy.fold(query.trim())
        if (folded.isEmpty()) listed else listed.filter { folded in it.lower }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(PICK_APP.removeSuffix("…")) },
        text = {
            Column {
                SearchField(query, { query = it }, "Search apps", Modifier.fillMaxWidth(), clear = "Clear")
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.key }) { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { onPick(app) }
                                .padding(horizontal = 4.dp),
                        ) {
                            AppIcon(app, 40.dp)
                            Spacer(Modifier.width(16.dp))
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}
