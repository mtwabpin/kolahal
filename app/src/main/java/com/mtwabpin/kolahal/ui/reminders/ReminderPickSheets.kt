// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderChoice.Repeats
import com.mtwabpin.kolahal.productivity.ReminderChoice.Time
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The sheets a draft's chips open: Pick… and More…. */
internal enum class DraftSheet { PICK, MORE }

/**
 * The [open] sheet of [draft], if any: Pick… ([PickSheet]) starts at the draft's time, or tomorrow
 * at 9:00; More… ([MoreSheet]) at its repeat. Done gives the draft what was picked, a time typed
 * among its words leaving them first ([ReminderDraft.lift]). Both close with [onClose]. Their tags
 * start with [tag]: `<tag>-pick-done`.
 */
@Composable
internal fun DraftSheets(open: DraftSheet?, draft: ReminderDraft, at: Moment, clock24: Boolean, tag: String, onClose: () -> Unit) {
    if (open == null) return
    val look = remember(open) { draft.look(Moment.now(at.zone)) }
    val now = at.local
    when (open) {
        DraftSheet.PICK -> PickSheet(
            start = look.time?.let { ReminderChoice.local(it, now) }
                ?: now.toLocalDate().plusDays(1).atTime(TimeSpec.DEFAULT_TIME),
            repeats = look.repeats,
            at = at,
            clock24 = clock24,
            tag = tag,
            onDismiss = onClose,
            onDone = { picked, repeats ->
                draft.lift(Moment.now(at.zone))
                draft.time = Time.At(picked)
                draft.repeats = repeats
            },
        )

        DraftSheet.MORE -> MoreSheet(
            repeats = look.repeats,
            day = look.day(at),
            tag = tag,
            onDismiss = onClose,
            onDone = { repeats ->
                draft.lift(Moment.now(at.zone))
                draft.repeats = repeats
            },
        )
    }
}

/**
 * Pick…: a day and a time, and how it repeats. Today, Tomorrow and the day after as chips over a
 * month's calendar (Material's, from today on), the hour and the minutes with − and + (5 minutes a
 * step), in 12- or 24-hour form as the 24-hour setting says ([clock24], `clock.24h`), the Repeat
 * chips, and what will be set. Done ([onDone]) is off while that time has passed; Cancel and Back
 * change nothing.
 */
@Composable
internal fun PickSheet(
    start: LocalDateTime,
    repeats: Repeats,
    at: Moment,
    clock24: Boolean,
    tag: String,
    onDismiss: () -> Unit,
    onDone: (LocalDateTime, Repeats) -> Unit,
) {
    val today = at.local.toLocalDate()
    val first = start.toLocalDate().let { if (it.isBefore(today)) today else it }
    val allowed = remember(today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = !FormDays.of(utcTimeMillis).isBefore(today)
            override fun isSelectableYear(year: Int): Boolean = year >= today.year
        }
    }
    val calendar = rememberDatePickerState(
        initialSelectedDateMillis = FormDays.millis(first),
        initialDisplayedMonthMillis = FormDays.millis(first),
        yearRange = today.year..maxOf(today.year, LAST_YEAR),
        selectableDates = allowed,
    )
    var hour by remember { mutableIntStateOf(start.hour) }
    var minute by remember { mutableIntStateOf(start.minute) }
    var repeat by remember { mutableStateOf(repeats) }
    val day = calendar.selectedDateMillis?.let(FormDays::of) ?: first
    val picked = day.atTime(hour, minute)
    val due = ReminderChoice.due(Time.At(picked), repeat, at.local, at.ms, at.zone)
    val closer = rememberSheetCloser(onDismiss)

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { closer.close() },
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON),
                ) { Text("Cancel") }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = due != null,
                    onClick = { closer.close { onDone(picked, repeat) } },
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON)
                        .testTag("$tag-pick-done"),
                ) { Text("Done") }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle("Pick a time")
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                val dayAfter = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())
                listOf(today to "Today", today.plusDays(1) to "Tomorrow", today.plusDays(2) to null)
                    .forEachIndexed { i, (d, word) ->
                        ChoiceChip(word ?: d.format(dayAfter), day == d, "$tag-pick-day-$i", onClick = {
                            calendar.selectedDateMillis = FormDays.millis(d)
                            calendar.displayedMonthMillis = FormDays.millis(d.withDayOfMonth(1))
                        })
                    }
            }
            DatePicker(
                state = calendar,
                title = null,
                headline = null,
                showModeToggle = false,
                colors = DatePickerDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.testTag("$tag-pick-calendar"),
            )
            // With large text the minutes go under the hours: beside them their + had no room.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Stepper(
                    hourLabel(hour, clock24),
                    less = "Hour earlier",
                    more = "Hour later",
                    tag = "$tag-pick-hour",
                    onLess = { hour = (hour + 23) % 24 },
                    onMore = { hour = (hour + 1) % 24 },
                )
                Text(":", style = MaterialTheme.typography.headlineMedium)
                Stepper(
                    String.format(Locale.ROOT, "%02d", minute),
                    less = "5 minutes earlier",
                    more = "5 minutes later",
                    tag = "$tag-pick-minute",
                    onLess = { minute = if (minute % 5 != 0) minute - minute % 5 else (minute + 55) % 60 },
                    onMore = { minute = (minute / 5 * 5 + 5) % 60 },
                )
            }
            RepeatChips(repeat, day, "$tag-pick", PaddingValues(), onRepeats = { repeat = it }, onMore = null)
            val colors = MaterialTheme.colorScheme
            Text(
                due?.let { ReminderChoice.summary(Time.At(picked), it, at.ms, at.zone, clock24) } ?: PASSED,
                style = MaterialTheme.typography.labelLarge,
                color = if (due != null) colors.primary else colors.error,
                maxLines = if (largeText()) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("$tag-pick-summary"),
            )
        }
    }
}

/** [hour] (0 to 23) as the stepper shows it: `08`, or `8 AM` without [clock24]. */
private fun hourLabel(hour: Int, clock24: Boolean): String =
    if (clock24) String.format(Locale.ROOT, "%02d", hour)
    else "${if (hour % 12 == 0) 12 else hour % 12} ${if (hour < 12) "AM" else "PM"}"

/** A number between − and + buttons, in a pill. [less] and [more] name the buttons for a screen reader. */
@Composable
private fun Stepper(value: String, less: String, more: String, tag: String, onLess: () -> Unit, onMore: () -> Unit) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LabeledIconButton(R.drawable.ic_remove, less, onClick = onLess, modifier = Modifier.testTag("$tag-less"))
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .testTag(tag),
            )
            LabeledIconButton(R.drawable.ic_add, more, onClick = onMore, modifier = Modifier.testTag("$tag-more"))
        }
    }
}

/**
 * More…: how it repeats, beyond the Repeat row's chips, in the rules `remind every` takes: on the
 * days chosen (Mon to Sun), or every month or every year on [day]'s date. A rule set before that
 * is neither shows chosen too. Done ([onDone]) is off until something is chosen.
 */
@Composable
internal fun MoreSheet(
    repeats: Repeats,
    day: LocalDate,
    tag: String,
    onDismiss: () -> Unit,
    onDone: (Repeats) -> Unit,
) {
    val was = ReminderChoice.rule(repeats, day)
    var days by remember { mutableStateOf(ReminderChoice.daysOf(was)) }
    var dated by remember { mutableStateOf(was?.takeIf { it.startsWith("month:") || it.startsWith("year:") }) }
    val rule = dated ?: ReminderChoice.daysRule(days)
    val closer = rememberSheetCloser(onDismiss)
    val dates = listOfNotNull(
        was?.takeIf { it == dated && it != ReminderChoice.monthlyRule(day) && it != ReminderChoice.yearlyRule(day) },
        ReminderChoice.monthlyRule(day),
        ReminderChoice.yearlyRule(day),
    )

    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { closer.close() },
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON),
                ) { Text("Cancel") }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = rule != null,
                    onClick = { if (rule != null) closer.close { onDone(ReminderChoice.repeatsOf(rule, day)) } },
                    modifier = Modifier
                        .weight(1f)
                        .height(SHEET_BUTTON)
                        .testTag("$tag-more-done"),
                ) { Text("Done") }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle("Repeat")
            SectionTitle("On these days")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in DayOfWeek.entries) {
                    val on = dated == null && d in days
                    ChoiceChip(d.getDisplayName(TextStyle.SHORT, Locale.getDefault()), on, "$tag-more-${ReminderChoice.dayWord(d)}", onClick = {
                        days = if (dated != null) setOf(d) else if (on) days - d else days + d
                        dated = null
                    })
                }
            }
            SectionTitle("On a date")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in dates) {
                    val on = dated == r
                    ChoiceChip(Repeat.label(r).replaceFirstChar { it.uppercase() }, on, "$tag-more-${r.substringBefore(':')}", onClick = {
                        dated = if (on) null else r
                    })
                }
            }
        }
    }
}

/** The height of a sheet's foot buttons: a text field's, so the row lines up with the field above. */
internal val SHEET_BUTTON = 56.dp

/** The calendar's last year: Material's date picker goes to 2100. */
private const val LAST_YEAR = 2100
