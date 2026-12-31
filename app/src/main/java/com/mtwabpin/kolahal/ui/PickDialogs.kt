// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.VibrantTimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.theme.OnGround
import java.time.LocalDate
import java.time.LocalTime

/**
 * The time picker in its dialog, for every time picked by touch: a todo's due time, a form's time
 * field, a plugin's Daily at.
 * - [title] is its first line: the vibrant dialog has no title of its own.
 * - It opens on [start], or [fallback] when there is none, in 12- or 24-hour form as [clock24]
 *   says (`clock.24h`), as Kolahal's other clocks are.
 * - [confirm] (OK, or Add) gives the time to [onPick], and is tagged [confirmTag] when given. With
 *   [clearable], Clear, or the word [clear], gives null. Cancel and Back change nothing ([onDismiss]).
 */
@Composable
internal fun TimePickDialog(
    title: String,
    start: LocalTime?,
    clock24: Boolean,
    onDismiss: () -> Unit,
    onPick: (LocalTime?) -> Unit,
    fallback: LocalTime = LocalTime.of(9, 0),
    clearable: Boolean = false,
    clear: String = "Clear",
    confirm: String = "OK",
    confirmTag: String? = null,
) {
    val opens = start ?: fallback
    val clock = rememberTimePickerState(
        initialHour = opens.hour,
        initialMinute = opens.minute,
        is24Hour = clock24,
    )
    VibrantTimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onPick(LocalTime.of(clock.hour, clock.minute)) },
                modifier = if (confirmTag != null) Modifier.testTag(confirmTag) else Modifier,
            ) { Text(confirm) }
        },
        dismissButton = {
            DialogButtons {
                if (clearable) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(null) }) { Text(clear) }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        DialogBars()
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 20.dp),
        )
        TimePicker(clock, shapes = TimePickerDefaults.shapes())
    }
}

/**
 * Material's calendar in its dialog, for every day picked by touch: a todo's due day, a form's date
 * field.
 * - [title] on top; [day] picked, the calendar opening on the month of [opens].
 * - Only the days in [years] that [selectable] allows can be picked: all of them unless given.
 * - OK gives the day to [onPick], and is tagged [confirmTag] when given. With [clearable], Clear, or
 *   the word [clear], gives null. Cancel and Back change nothing ([onDismiss]).
 * - It has no pencil that turns it into a typed date: Material draws that field itself, where
 *   [noAutofill] can't reach it, in a dialog's window, which isn't kept from autofill.
 */
@Composable
internal fun DayPickDialog(
    title: String,
    day: LocalDate?,
    opens: LocalDate,
    onDismiss: () -> Unit,
    onPick: (LocalDate?) -> Unit,
    clearable: Boolean = false,
    clear: String = "Clear",
    years: IntRange = DatePickerDefaults.YearRange,
    selectable: SelectableDates = DatePickerDefaults.AllDates,
    confirmTag: String? = null,
) = OnGround(MaterialTheme.colorScheme.surfaceContainerHigh) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day?.let(FormDays::millis),
        initialDisplayedMonthMillis = FormDays.millis(opens),
        yearRange = years,
        selectableDates = selectable,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPick(FormDays.of(it)) } },
                modifier = if (confirmTag != null) Modifier.testTag(confirmTag) else Modifier,
            ) { Text("OK") }
        },
        dismissButton = {
            DialogButtons {
                if (clearable) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(null) }) { Text(clear) }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        DialogBars()
        DatePicker(
            state = state,
            title = {
                Text(title, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp))
            },
            showModeToggle = false,
        )
    }
}
