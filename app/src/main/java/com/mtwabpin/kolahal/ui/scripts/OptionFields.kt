// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.script.OptionField
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogButtons
import com.mtwabpin.kolahal.ui.TimePickDialog
import com.mtwabpin.kolahal.ui.forms.AppPicker
import com.mtwabpin.kolahal.ui.forms.DayPicker
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.forms.FormFill
import com.mtwabpin.kolahal.ui.forms.FormTimes
import com.mtwabpin.kolahal.ui.forms.TypedField
import com.mtwabpin.kolahal.widgets.FormChecks
import com.mtwabpin.kolahal.widgets.FormField
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** What an option's row shows, on a card's settings page and on the plugin's sheet. Pure, for tests. */
internal object OptionWords {
    const val EMPTY = "—"

    /**
     * [value] of [option]: a number with its unit, a day as "25 Dec", a time in the clock's form, an app by its
     * name ([appName]), else its package. Any other option's value as it is.
     */
    fun shown(
        option: ScriptMeta.Option,
        value: String,
        today: LocalDate,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        appName: (String) -> String? = { null },
    ): String {
        if (value.isBlank()) return EMPTY
        return when (val field = option.field) {
            is FormField.Number -> field.unit?.let { "$value $it" } ?: value
            is FormField.Date -> FormDays.day(value, today)?.let { FormDays.short(it, today, locale) } ?: value
            is FormField.Time -> FormTimes.shown(value, clock24, locale) ?: value
            is FormField.App -> appName(value) ?: value
            else -> value
        }
    }

    /** The line under its name: what it is for, and with [unused] ([OptionField.unused]) that what was set isn't used. */
    fun detail(option: ScriptMeta.Option, unused: String?): String = listOfNotNull(
        option.desc.takeIf { it.isNotBlank() },
        unused?.let { value -> option.field?.let { OptionField.unused(it, value) } },
    ).joinToString("\n")
}

/**
 * What changes the option [field], titled [title]: the time picker, the calendar or the list of apps, which a tap on the
 * row opens at once, and where the pick is saved ([onSave]); or a number in a box. With [reset], Reset gives null.
 * [fallback] is the value Reset gives, which [fallbackLine] says. [unused] is a value that was set and isn't one the
 * option takes now: the number's box starts with it, and says what is wrong.
 */
@Composable
internal fun OptionFieldDialog(
    title: String,
    field: FormField,
    desc: String,
    current: String,
    unused: String?,
    reset: Boolean,
    fallback: String,
    fallbackLine: String,
    apps: List<AppEntry>,
    clock24: Boolean,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    val today = remember { LocalDate.now() }
    when (field) {
        is FormField.Time -> TimePickDialog(
            title = title,
            start = FormTimes.time(current),
            clock24 = clock24,
            fallback = FormTimes.time(fallback) ?: LocalTime.of(8, 0),
            clearable = reset,
            clear = "Reset",
            onDismiss = onDismiss,
            onPick = { time -> onSave(time?.let { FormTimes.raw(it.hour, it.minute) }) },
        )

        is FormField.Date -> DayPicker(
            field, title, FormDays.day(current, today), today,
            onDismiss = onDismiss,
            onReset = if (reset) {
                { onSave(null) }
            } else null,
        ) { onSave(it.toString()) }

        is FormField.App -> AppPicker(apps, clearable = reset, onDismiss = onDismiss, title = title, clear = "Reset") { onSave(it?.pkg) }
        is FormField.Number -> NumberDialog(title, field, desc, unused ?: current, unused != null, reset, fallbackLine, today, onDismiss, onSave)
        // An option has no other kind ([OptionField.KINDS]).
        else -> Unit
    }
}

/** A number in the forms' own box, which has the focus. It starts with [start]. Save is off while it isn't right ([FormChecks.error]). */
@Composable
private fun NumberDialog(
    title: String,
    field: FormField.Number,
    desc: String,
    start: String,
    wrong: Boolean,
    reset: Boolean,
    fallbackLine: String,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    var value by remember { mutableStateOf(start) }
    // As in a form: what is wrong shows once something was typed, or when what was set isn't right any more.
    var says by remember { mutableStateOf(wrong) }
    val focus = remember { FocusRequester() }
    val error = FormChecks.error(field, value, today)
    val save: () -> Unit = {
        if (error == null) onSave(OptionField.clean(field, value))
        else {
            says = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (desc.isNotBlank()) Text(desc, style = MaterialTheme.typography.bodyMedium)
                TypedField(
                    field,
                    label = "Number" + if (field.optional) FormFill.OPTIONAL else "",
                    raw = start,
                    message = error.takeIf { says },
                    enabled = true,
                    focus = focus,
                    ime = ImeAction.Done,
                    onDone = save,
                    onChange = {
                        value = it.orEmpty()
                        says = true
                    },
                )
                Text(
                    fallbackLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = error == null, onClick = save) { Text("Save") }
        },
        dismissButton = {
            DialogButtons {
                if (reset) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onSave(null) }) { Text("Reset") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
