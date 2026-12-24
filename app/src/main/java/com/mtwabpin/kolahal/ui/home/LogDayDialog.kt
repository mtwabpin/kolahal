// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.material3.SelectableDates
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.DayPickDialog
import com.mtwabpin.kolahal.ui.forms.FormDays
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import java.time.LocalDate

/** What a tap on the line that names a day does in the log ([com.mtwabpin.kolahal.data.Lab.Feature.LOG_DAYS]), or null: then it takes no tap. */
internal val LocalDayTap = compositionLocalOf<((LocalDate) -> Unit)?> { null }

/** What a screen reader says that the tap does. */
internal const val DAY_TAP_LABEL = "go to another day"

/** The days a calendar offers: only those of [days]. */
internal class OnlyDays(private val days: Set<LocalDate>) : SelectableDates {
    private val years = days.mapTo(HashSet()) { it.year }
    override fun isSelectableDate(utcTimeMillis: Long): Boolean = FormDays.of(utcTimeMillis) in days
    override fun isSelectableYear(year: Int): Boolean = year in years
}

/** The calendar over home that a tap on a day's line opens: the days with lines can be picked, and the log goes to the one that is. */
@Composable
internal fun LogDayDialog(vm: TerminalViewModel, scroll: LogScroll) {
    val asked = vm.logDays.asked.collectAsStateWithLifecycle().value ?: return
    HomeWindow(vm) { vm.logDays.goTo(null) }
    val offered = remember(asked) { OnlyDays(asked.first.keys) }
    GuiTheme {
        DayPickDialog(
            title = "Go to a day",
            day = asked.tapped.takeIf { it in asked.first },
            opens = asked.tapped,
            onDismiss = { vm.logDays.goTo(null) },
            onPick = { day ->
                scroll.dayToTop = asked.first[day]
                vm.logDays.goTo(day)
            },
            years = asked.first.keys.minOf { it.year }..asked.first.keys.maxOf { it.year },
            selectable = offered,
            confirmTag = "log-day-ok",
        )
    }
}
