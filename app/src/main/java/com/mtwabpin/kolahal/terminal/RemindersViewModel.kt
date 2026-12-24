// LAST_UPDATED: [2026-12-24 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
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
    val notices = Notices(app)

    // Not the view model's own scope: that one stops in onCleared, and a write still waiting then
    // (an Add just before Back) would be lost. Each write ends by itself, as in Notes.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val actions = ReminderActions(app, writes) { text, undo, ctx -> notices.show(text, undo, ctx = ctx) }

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

    private val _asked = MutableStateFlow<Long?>(null)

    /** The reminder whose Edit is asked for, by its id: a tap on it in the agenda. Null once it is open. */
    val asked: StateFlow<Long?> = _asked.asStateFlow()

    /** Asks for reminder [id]'s Edit, as a tap on its row opens it. */
    fun edit(id: Long) {
        _asked.value = id
    }

    /** Its Edit is open, or there is no such reminder: the ask is done. */
    fun askedDone() {
        _asked.value = null
    }
}
