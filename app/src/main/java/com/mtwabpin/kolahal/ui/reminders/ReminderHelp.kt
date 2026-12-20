// LAST_UPDATED: [2026-12-20 Sun 12:56]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import java.time.LocalTime

/** The examples of What you can type, in their groups. */
private val EXAMPLES_BY_KIND = listOf(
    "In…" to listOf("in 20 min tea", "in 2 h call back"),
    "At a time" to listOf("19:00 bins", "7am run"),
    "On a day" to listOf("tomorrow 9am dentist", "fri 8am gym"),
    "Repeating" to listOf("every day 8:00 pills", "every weekday 11:00 stretch", "every mon 19:00 bins"),
)

/**
 * What [example] becomes at [at], read as `remind` reads it: "16:52", "tomorrow 07:00", "Fri 18 Dec
 * 08:00", "every day at 08:00". Null if it isn't a reminder.
 */
private fun becomes(example: String, at: Moment, clock24: Boolean): String? {
    val read = ReminderPhrase.read(ReminderPhrase.words(example), at.local, at.ms, at.zone) as? ReminderPhrase.Good
        ?: return null
    val due = read.due
    val rule = due.rule
    if (rule != null) {
        val time = due.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: due.local.toLocalTime()
        return "${Repeat.label(rule)} at ${time.format(TimeFormats.clockFormat(clock24))}"
    }
    return TimeFormats.whenLabel(due.at, at.ms, at.zone, clock24)
}

/**
 * What you can type (the ? beside the title): examples grouped In…, At a time, On a day and
 * Repeating, each with what it becomes now ([becomes]), and a note that the time may also come
 * last, and that `remind` at the prompt takes the same words.
 */
@Composable
internal fun ReminderHelpSheet(at: Moment, clock24: Boolean, onDismiss: () -> Unit) {
    val closer = rememberSheetCloser(onDismiss)
    GuiSheet(
        onDismiss = onDismiss,
        scroll = true,
        closer = closer,
        foot = {
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { closer.close() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SHEET_BUTTON),
            ) { Text("Close") }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("reminder-help-sheet")) {
            Text("What you can type", style = MaterialTheme.typography.titleLarge)
            for ((kind, examples) in EXAMPLES_BY_KIND) {
                Column(Modifier.fillMaxWidth()) {
                    SectionTitle(kind)
                    for (example in examples) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            // At least a line's room, and taller when an example or what it becomes
                            // wraps onto a second line: a fixed height cut the second line off.
                            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(vertical = 4.dp)
                                .testTag("reminder-help-row"),
                        ) {
                            Text(example, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                            becomes(example, at, clock24)?.let {
                                Text("→ $it", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            val code = SpanStyle(fontFamily = FontFamily.Monospace)
            Text(
                buildAnnotatedString {
                    append("The time can also come last, starting with in, at, on or every, or with a clock time: ")
                    withStyle(code) { append("call mom in 20 min") }
                    append(". The same words work at the prompt: ")
                    withStyle(code) { append("remind in 20 min tea") }
                    append(". Or skip typing and tap the chips.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
