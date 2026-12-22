// LAST_UPDATED: [2026-12-22 Tue 14:16]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.os.SystemClock
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The runs that taps on widgets started and that go on now, so that a button can show its own
 * ([WidgetCardActions.going]). The view model's [WidgetActions] keeps it, not the page: a page that
 * was left and is opened again still knows its runs.
 * - A tap is counted from the moment it starts its run ([started]) until that run ends ([ended]). A
 *   quick second tap that waits for its turn ([TapGate.runOrWait]) counts once it runs.
 * - Each [started] needs exactly one [ended]. Both may be called on any thread.
 * - [now] is a clock in milliseconds (elapsed time on the phone; a fake one in tests).
 */
class TapRuns(private val now: () -> Long = { SystemClock.elapsedRealtime() }) {
    /**
     * What was tapped: the action [tap] on the widget with the key [widget]. Two buttons of one card
     * with the same action are one: they do the same thing.
     */
    data class Item(val widget: String, val tap: WidgetTap)

    /** The runs of one item: how many go on, and since when at least one has, on the clock [now]. */
    data class Going(val since: Long, val count: Int)

    private val _going = MutableStateFlow<Map<Item, Going>>(emptyMap())

    /** The items with a run that goes on. */
    val going: StateFlow<Map<Item, Going>> = _going.asStateFlow()

    /** A tap on [item] starts its run. */
    fun started(item: Item) {
        val at = now()
        _going.update { all ->
            val before = all[item]
            all + (item to (before?.copy(count = before.count + 1) ?: Going(at, 1)))
        }
    }

    /** A run of [item] ended, or never started. */
    fun ended(item: Item) = _going.update { all ->
        val before = all[item]
        when {
            before == null -> all
            before.count > 1 -> all + (item to before.copy(count = before.count - 1))
            else -> all - item
        }
    }

    companion object {
        /**
         * Whether a button shows the run that [tap] starts. Not for a link, for a form (its sheet
         * shows the run after Save), or for a tap that opens the plugin's page or turns to the log.
         */
        fun shows(tap: WidgetTap): Boolean = tap.args != null && tap.form == null && !tap.toPage && !tap.toLog
    }
}
