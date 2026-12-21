// LAST_UPDATED: [2026-12-21 Mon 20:18]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.mtwabpin.kolahal.data.LogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Reminders window's view model (`gui reminders`, [GuiWindow.REMINDERS]): the writes to the
 * reminders ([actions]) and the window's messages ([notices]). Home's view model has no part in it:
 * the reminders are one store ([com.mtwabpin.kolahal.productivity.ReminderStore]), so a change made
 * here shows in `reminders` and on the Reminders card at once, and the reverse.
 */
class RemindersViewModel(app: Application) : AndroidViewModel(app) {
    val notices = Notices(LogRepository.get(app))

    // Not the view model's own scope: that one stops in onCleared, and a write still waiting then
    // (an Add just before Back) would be lost. Each write ends by itself, as in Notes.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val actions = ReminderActions(app, writes) { text, undo -> notices.show(text, undo) }

    private val _composing = MutableStateFlow(false)

    /** Whether the composer is asked to take the focus, the keyboard up: an empty Reminders card's Add reminder. */
    val composing: StateFlow<Boolean> = _composing.asStateFlow()

    /** Asks for the composer, ready to type a new reminder. */
    fun compose() {
        _composing.value = true
    }

    /** The composer has the focus: the ask is done. */
    fun composed() {
        _composing.value = false
    }
}
