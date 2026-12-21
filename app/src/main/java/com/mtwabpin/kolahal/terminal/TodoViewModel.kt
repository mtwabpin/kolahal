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
 * The Todo window's view model (`gui todo`, [GuiWindow.TODO]): the writes to the list ([actions]),
 * the window's messages ([notices]), and the todo whose page is open ([opened]). Home's view model has
 * no part in it: the todos are one store ([com.mtwabpin.kolahal.productivity.TodoStore]), so a change
 * made here shows in `todo` and on the widgets at once, and the reverse.
 */
class TodoViewModel(app: Application) : AndroidViewModel(app) {
    val notices = Notices(LogRepository.get(app))

    // Not the view model's own scope: that one stops in onCleared, and a write still waiting then
    // (a page's last change behind an Undo) would be lost. Each write ends by itself, as in Notes.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val actions = TodoActions(app, writes) { text, undo, log -> notices.show(text, undo, log) }

    private val _opened = MutableStateFlow<Long?>(null)

    /** The todo whose page shows over the list, by its id; null while the list shows. */
    val opened: StateFlow<Long?> = _opened.asStateFlow()

    /**
     * Opens todo [id]'s page: a tap on its row, a tap on its words on the widgets page, `gui todo <id>`.
     * A page that was open for another todo is left first, with its Undo ([TodoActions.leavePage]).
     */
    fun openTodo(id: Long) {
        if (_opened.value == id) return
        if (_opened.value != null) actions.leavePage()
        actions.openPage(id)
        _opened.value = id
    }

    /** Back on a todo's page: the list again, with Saved todo and Undo when the page changed the todo. */
    fun closeTodo() {
        if (_opened.value == null) return
        actions.leavePage()
        _opened.value = null
    }

    private val _composing = MutableStateFlow(false)

    /** Whether the list's composer is asked to take the focus, the keyboard up: an empty Todos card's Add todo. */
    val composing: StateFlow<Boolean> = _composing.asStateFlow()

    /** Asks for the composer, ready to type a new todo: the list, its page left first ([closeTodo]). */
    fun compose() {
        closeTodo()
        _composing.value = true
    }

    /** The composer has the focus: the ask is done. */
    fun composed() {
        _composing.value = false
    }

    /** The list again, with no notice of the page's own: after Mark done or Delete, or the todo deleted elsewhere. */
    fun dropTodo() {
        if (_opened.value == null) return
        actions.dropPage()
        _opened.value = null
    }
}
