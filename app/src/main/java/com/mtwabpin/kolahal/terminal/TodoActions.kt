// LAST_UPDATED: [2026-12-02 Wed 14:08]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the Todo window (`gui todo`) does to the list. [TodoViewModel] holds one.
 * - A tap ticks a todo or unticks it, as the widget and the log do ([toggle]).
 * - Delete and Delete finished show a notice with Undo, which puts the todos back in their places.
 * - Writes run one at a time on their own thread, in the order they were asked for. The screen
 *   reads the list again on [TodoStore.changes].
 */
class TodoActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the screen needs from the view model. */
    fun interface Host {
        /** Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log. */
        fun notice(text: String, undo: (() -> Unit)?)
    }

    private val store = TodoStore.get(context)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun write(block: () -> Unit) {
        scope.launch(writes) { runCatching { block() } }
    }

    /** Adds [text] as an open todo. Blank text adds nothing. */
    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        write { store.add(t) }
    }

    /** Ticks [todo], or unticks it when it is ticked. */
    fun toggle(todo: Todo) = write { store.setDone(todo.id, !todo.done) }

    /** Changes [todo]'s text to [text]. Blank text, or the same text, changes nothing. */
    fun edit(todo: Todo, text: String) {
        val t = text.trim()
        if (t.isEmpty() || t == todo.text) return
        write { store.edit(todo.id, t) }
    }

    /** Deletes [todo], with Undo. */
    fun delete(todo: Todo) {
        scope.launch {
            val gone = withContext(writes) { runCatching { store.take(todo.id) }.getOrNull() } ?: return@launch
            host.notice("Deleted todo", undo = { write { store.restore(listOf(gone)) } })
        }
    }

    /** Deletes the finished todos, as `todo clear` does, with Undo. */
    fun deleteFinished() {
        scope.launch {
            val gone = withContext(writes) { runCatching { store.takeDone() }.getOrDefault(emptyList()) }
            if (gone.isEmpty()) return@launch host.notice("No finished todos to delete", undo = null)
            val n = gone.size
            host.notice(
                "Deleted $n finished todo${if (n == 1) "" else "s"}",
                undo = { write { store.restore(gone) } },
            )
        }
    }
}
