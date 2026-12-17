// LAST_UPDATED: [2026-12-17 Thu 10:40]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoSort
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * What the Todo window (`gui todo`) does to the list. [TodoViewModel] holds one.
 * - A tap ticks a todo or unticks it, as the widget and the log do ([toggle]).
 * - Delete and Delete finished show a notice with Undo, which puts the todos back in their places,
 *   with their reminders.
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

    /**
     * Adds [text] as an open todo, last in your order, tagged with the tags typed in it (`Buy milk
     * #errands`, [TodoTags.split]), and with [tag] (the one the window shows) too. Text that is blank,
     * or only tags, adds nothing; a line break is a space.
     */
    fun add(text: String, tag: String? = null) {
        val typed = TodoTags.split(oneLine(text))
        if (typed.text.isEmpty()) return
        val tags = TodoTags.merged(typed.tags, listOfNotNull(tag))
        write { store.add(typed.text, tags = tags) }
    }

    /** Ticks [todo], or unticks it when it is ticked. */
    fun toggle(todo: Todo) = write { store.setDone(todo.id, !todo.done) }

    /** Changes [todo]'s text to [text]. Blank text, or the same text, changes nothing. */
    fun edit(todo: Todo, text: String) {
        val t = oneLine(text)
        if (t.isEmpty() || t == todo.text) return
        write { store.edit(todo.id, t) }
    }

    /**
     * Saves the edit sheet's [fields] for [todo]: its text, description, due day and time, Remind me
     * and pin, and its tags, with those typed in its text added ([TodoTags.split]). Blank text
     * changes nothing.
     */
    fun save(todo: Todo, fields: TodoStore.Fields) {
        val typed = TodoTags.split(oneLine(fields.text))
        val t = typed.text
        if (t.isEmpty()) return
        val description = fields.description?.trim()?.takeIf { it.isNotEmpty() }
        val clean = fields.copy(text = t, description = description, tags = TodoTags.merged(fields.tags, typed.tags))
        val now = TodoStore.Fields(todo.text, todo.description, todo.dueDay, todo.dueTime, todo.remind, todo.pinned, todo.tags)
        if (clean == now) return
        write { store.update(todo.id, clean) }
    }

    /** Sets [todo]'s due [day], keeping its time; null takes the day and the time away. */
    fun setDay(todo: Todo, day: LocalDate?) {
        if (day == todo.dueDay) return
        write { store.setDue(todo.id, day, todo.dueTime) }
    }

    /** Pins [todo] to the top of the list, or unpins it. */
    fun setPinned(todo: Todo, pinned: Boolean) = write { store.setPinned(todo.id, pinned) }

    /** Moves [todo] one place up ([by] −1) or down (1) among the open todos pinned as it is. */
    fun move(todo: Todo, by: Int) = write { store.move(todo.id, by) }

    /** Puts the todos [ids] in this order, as a drag left them. */
    fun reorder(ids: List<Long>) = write { store.reorder(ids) }

    /** Sets the order of the open todos: Custom or By due date. */
    fun sort(sort: TodoSort) = write { store.setSort(sort) }

    /** Shows the todos tagged [tag] in the window, or all of them for null. It is remembered. */
    fun showTag(tag: String?) = write { store.setTag(tag) }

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

    companion object {
        /** [text] as a todo's text: trimmed, each line break (and the space around it) one space. A todo is one paragraph. */
        fun oneLine(text: String): String = text.trim().replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
    }
}
