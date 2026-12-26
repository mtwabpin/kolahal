// LAST_UPDATED: [2026-12-26 Sat 09:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mtwabpin.kolahal.productivity.ReminderChoice.Repeats
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.ui.reminders.Moment
import com.mtwabpin.kolahal.ui.reminders.PickSheet
import com.mtwabpin.kolahal.ui.reminders.rememberMoment
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.LocalDateTime

/**
 * Pick a day and time… of a log line's Remind me…: the Reminders page's own sheet over home, from tomorrow at 9:00 on, as there. In the
 * terminal style too, as a plugin's form is.
 */
@Composable
fun LaterPickSheet(onDismiss: () -> Unit, onDone: (LocalDateTime, Repeats) -> Unit) {
    val at: Moment = rememberMoment()
    val start = remember { at.local.toLocalDate().plusDays(1).atTime(TimeSpec.DEFAULT_TIME) }
    GuiTheme {
        PickSheet(start, Repeats.Once, at, rememberClock24(), "later", onDismiss, onDone)
    }
}
