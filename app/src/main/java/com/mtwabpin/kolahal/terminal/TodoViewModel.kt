// LAST_UPDATED: [2026-12-20 Sun 10:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.data.LogRepository

/**
 * The Todo window's view model (`gui todo`, [GuiWindow.TODO]): the writes to the list ([actions])
 * and the window's messages ([notices]). Home's view model has no part in it: the todos are one
 * store ([com.mtwabpin.kolahal.productivity.TodoStore]), so a change made here shows in `todo` and
 * on the widgets at once, and the reverse.
 */
class TodoViewModel(app: Application) : AndroidViewModel(app) {
    val notices = Notices(LogRepository.get(app))
    val actions = TodoActions(app, viewModelScope) { text, undo, log -> notices.show(text, undo, log) }
}
