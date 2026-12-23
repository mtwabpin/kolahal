// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Agenda window's view model (`gui agenda`, [GuiWindow.AGENDA]): a todo's box there ticks it as the
 * Todo window's does ([todos]), with the same message and Undo ([notices]). It outlives the screen, so
 * an Undo is still there after a rotation.
 */
class AgendaViewModel(app: Application) : AndroidViewModel(app) {
    val notices = Notices(app)

    // Not the view model's own scope: that one stops in onCleared, and a tick just before Back would
    // be lost. Each write ends by itself, as in the Todo window.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val todos = TodoActions(app, writes) { text, undo, log -> notices.show(text, undo, log) }
}
