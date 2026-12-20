// LAST_UPDATED: [2026-12-20 Sun 10:02]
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
 * - What loses something a second step wouldn't bring back shows a notice with Undo: a tick and an
 *   untick, Save in the edit sheet, a date taken away, Delete and Delete finished. Undo puts the
 *   todos back exactly as they were ([TodoStore.restore]): in their places, pinned, with their tags,
 *   description, due day and time, reminder, and the time they were done. A pin, a move and a drag
 *   have none: doing it again takes it back.
 * - One notice at a time: a new one takes the last one's Undo away.
 * - Ticks, saves and dates are not written in the log, deletes are ([Host.notice]).
 * - Writes run one at a time on their own thread, in the order they were asked for. The screen
 *   reads the list again on [TodoStore.changes].
 */
class TodoActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the screen needs from the view model. */
    fun interface Host {
        /**
         * Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log
         * unless [log] is false.
         */
        fun notice(text: String, undo: (() -> Unit)?, log: Boolean)
    }

    private val store = TodoStore.get(context)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun write(block: () -> Unit) {
        scope.launch(writes) { runCatching { block() } }
    }

    /**
     * Keeps todo [id] as it is ([TodoStore.peek]), runs [change] on it, and shows [text] with Undo,
     * which puts it back as it was. Not written in the log. Nothing shows when there is no such todo,
     * or [change] says it changed nothing.
     */
    private fun undoable(id: Long, text: String, change: () -> Boolean) {
        scope.launch {
            val was = withContext(writes) { runCatching { store.peek(id)?.takeIf { change() } }.getOrNull() }
                ?: return@launch
            host.notice(text, undo = { write { store.restore(listOf(was)) } }, log = false)
        }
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

    /**
     * Ticks [todo], or unticks it when it is ticked, with Undo: a ticked one goes back open in its
     * place, with its reminder; an unticked one goes back among the done ones where it was.
     */
    fun toggle(todo: Todo) {
        val done = !todo.done
        undoable(todo.id, ticked(done)) {
            store.setDone(todo.id, done)
            true
        }
    }

    /** Changes [todo]'s text to [text]. Blank text, or the same text, changes nothing. */
    fun edit(todo: Todo, text: String) {
        val t = oneLine(text)
        if (t.isEmpty() || t == todo.text) return
        write { store.edit(todo.id, t) }
    }

    /**
     * Saves the edit sheet's [fields] for [todo]: its text, description, due day and time, Remind me
     * and pin, and its tags, with those typed in its text added ([TodoTags.split]), with Undo: one
     * Save can take a description, tags or a reminder away. Blank text, or the todo as it was,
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
        undoable(todo.id, SAVED) { store.update(todo.id, clean) }
    }

    /**
     * Sets [todo]'s due [day], keeping its time. Null (Clear) takes the day, the time and Remind me
     * away, with Undo, which puts them back with the reminder.
     */
    fun setDay(todo: Todo, day: LocalDate?) {
        if (day == todo.dueDay) return
        if (day == null) undoable(todo.id, UNDATED) { store.setDue(todo.id, null, null) }
        else write { store.setDue(todo.id, day, todo.dueTime) }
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
            host.notice("Deleted todo", undo = { write { store.restore(listOf(gone)) } }, log = true)
        }
    }

    /** Deletes the finished todos, as `todo clear` does, with Undo. */
    fun deleteFinished() {
        scope.launch {
            val gone = withContext(writes) { runCatching { store.takeDone() }.getOrDefault(emptyList()) }
            if (gone.isEmpty()) return@launch host.notice("No finished todos to delete", undo = null, log = true)
            host.notice(deletedFinished(gone.size), undo = { write { store.restore(gone) } }, log = true)
        }
    }

    companion object {
        /** What Save in the edit sheet says. */
        const val SAVED = "Saved todo"

        /** What Clear in Set date… says: the date, its time and its reminder went. */
        const val UNDATED = "Removed date"

        /** What a tick says: [done], or open again. */
        fun ticked(done: Boolean): String = if (done) "Marked done" else "Marked not done"

        /** What Delete finished says when it deleted [n] todos. */
        fun deletedFinished(n: Int): String = "Deleted $n finished todo${if (n == 1) "" else "s"}"

        /** [text] as a todo's text: trimmed, each line break (and the space around it) one space. A todo is one paragraph. */
        fun oneLine(text: String): String = text.trim().replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
    }
}
