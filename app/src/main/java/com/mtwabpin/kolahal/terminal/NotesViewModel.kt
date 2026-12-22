// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.mtwabpin.kolahal.data.LogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Notes window's view model (`gui notes`, [GuiWindow.NOTES]): the open note and its saves
 * ([actions]), and the window's messages ([notices]). Home's view model has no part in it: the notes
 * are one store ([com.mtwabpin.kolahal.productivity.NoteStore]), so what is saved here shows in
 * `notes` and on the widgets at once, and the reverse.
 *
 * It lives as long as the window, through a rotation or a resize. The note open in the editor is
 * saved when the window goes to the background ([NoteActions.flush], the activity asks) and closed
 * when the window closes ([onCleared]).
 */
class NotesViewModel(app: Application) : AndroidViewModel(app) {
    val notices = Notices(LogRepository.get(app))

    // Not the view model's own scope: that one stops in onCleared, before the last save could run.
    // Each save ends by itself, so nothing is left running.
    private val saves = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val actions = NoteActions(app, saves) { text, undo -> notices.show(text, undo) }

    /** The window closed: the open note is saved, or deleted when it was emptied. */
    override fun onCleared() {
        actions.close(last = true)
    }
}
