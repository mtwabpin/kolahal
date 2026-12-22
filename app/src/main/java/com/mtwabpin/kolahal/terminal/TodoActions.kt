// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoSort
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the Todo window (`gui todo`) does to the list. [TodoViewModel] holds one.
 * - The checkbox ticks a todo or unticks it, as a tap on its line does in the widget and the log ([toggle]).
 * - A todo's page keeps each change as it is made ([openPage], [keep], [leavePage]): leaving it after
 *   a change shows Saved todo with Undo, which puts the todo back as it was when the page opened.
 * - What loses something a second step wouldn't bring back shows a notice with Undo: a tick and an
 *   untick, the changes on a todo's page, a date taken away, Delete and Delete finished. Undo puts the
 *   todos back exactly as they were ([TodoStore.restore]): in their places, pinned, with their tags,
 *   description, due day and time, reminder, and the time they were done. A pin, a move and a drag
 *   have none: doing it again takes it back.
 * - One notice at a time: a new one takes the last one's Undo away.
 * - Ticks, a page's changes and dates are not written in the log, deletes are ([Host.notice]).
 * - Writes run one at a time on their own thread, in the order they were asked for. The screen
 *   reads the list again on [TodoStore.changes].
 * - A write that fails (the storage is full) says so ([Saving.orSay]).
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

    private val app = context.applicationContext
    private val store = TodoStore.get(context)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun write(block: () -> Unit) {
        scope.launch(writes) { saving(NOT_CHANGED, block) }
    }

    /** Runs [block]. When it fails, the page says [what] and why, and this returns null. */
    private fun <T> saving(what: String, block: () -> T): T? =
        Saving.orSay(what, { host.notice(it, undo = null, log = true) }, block)

    /**
     * Keeps todo [id] as it is ([TodoStore.peek]), runs [change] on it, and shows [text] with Undo,
     * which puts it back as it was. Not written in the log. Nothing shows when there is no such todo,
     * or [change] says it changed nothing.
     */
    private fun undoable(id: Long, text: String, change: () -> Boolean) {
        scope.launch {
            val was = withContext(writes) { saving(NOT_CHANGED) { store.peek(id)?.takeIf { change() } } }
                ?: return@launch
            host.notice(text, undo = { write { store.restore(listOf(was)) } }, log = false)
        }
    }

    /**
     * Adds [text] as an open todo, last in your order, tagged with the tags typed in it (`Buy milk
     * #errands`, [TodoTags.split]), and with [tag] (the one the window shows) too. Text that is blank,
     * or only tags, adds nothing; a line break is a space. When it can't be stored, the page says so
     * and [lost] runs, on the main thread: the composer takes the words back.
     */
    fun add(text: String, tag: String? = null, lost: () -> Unit = {}) {
        val typed = TodoTags.split(oneLine(text))
        if (typed.text.isEmpty()) return
        val tags = TodoTags.merged(typed.tags, listOfNotNull(tag))
        scope.launch(writes) {
            saving(NOT_ADDED) { store.add(typed.text, tags = tags) } ?: withContext(Dispatchers.Main) { lost() }
        }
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

    /**
     * The todo whose page is open ([id]), as it was when the page opened ([was]), and whether the page
     * has changed it since ([changed]). Only the writes read and set it, one at a time.
     */
    private class Page(val id: Long, val was: TodoStore.Kept?) {
        var changed = false
    }

    @Volatile
    private var page: Page? = null

    /**
     * Todo [id]'s page opened: the todo is kept as it is now ([TodoStore.peek]), for the Undo that
     * leaving the page shows ([leavePage]). The page that was open before is forgotten.
     */
    fun openPage(id: Long) = write { page = Page(id, store.peek(id)) }

    /**
     * A change made on todo [id]'s page, kept at once, with no notice: [change] gets the todo's fields
     * as the store has them now, so a change made elsewhere since stays, and gives them back changed.
     * They are kept as [kept] says: a `#tag` typed in the text goes to the tags, and emptied text keeps
     * the text it had. Nothing is written when nothing changed, or there is no such todo.
     * - Remind me turned on says so when the reminder can't come as it should, as the Reminders
     *   window does ([ReminderScheduler.offNotice]): notifications or exact alarms are off.
     * - A reminder set for a time that has passed says so ([remindPassed]): none is made.
     */
    fun keep(id: Long, change: (TodoStore.Fields) -> TodoStore.Fields) = write {
        val todo = store.byId(id) ?: return@write
        val now = fieldsOf(todo)
        val next = kept(now, change(now))
        if (next == now || !store.update(id, next)) return@write
        page?.takeIf { it.id == id }?.changed = true
        if (!todo.done && sayPassed(now, next)) return@write
        if (next.remind && !now.remind) ReminderScheduler.offNotice(app)?.let { host.notice(it, undo = null, log = true) }
    }

    /** Says [PASSED] when the change from [now] to [next] sets a reminder for a time that has passed ([remindPassed]). Whether it did. */
    private fun sayPassed(now: TodoStore.Fields, next: TodoStore.Fields): Boolean =
        remindPassed(now, next, System.currentTimeMillis(), ZoneId.systemDefault())
            .also { if (it) host.notice(PASSED, undo = null, log = false) }

    /**
     * The page was left by Back: when it changed the todo, Saved todo with Undo, which puts the todo
     * back as it was when the page opened ([TodoStore.restore]). Not written in the log. Its writes
     * come first, as they were asked for first.
     */
    fun leavePage() {
        scope.launch {
            val left = withContext(writes) { page.also { page = null } } ?: return@launch
            val was = left.was ?: return@launch
            if (left.changed) host.notice(SAVED, undo = { write { store.restore(listOf(was)) } }, log = false)
        }
    }

    /** The page was left by Mark done or Delete, or its todo was deleted elsewhere: those show their own notice, or none. */
    fun dropPage() = write { page = null }

    /**
     * Sets [todo]'s due [day], keeping its time. Null (Clear) takes the day, the time and Remind me
     * away, with Undo, which puts them back with the reminder. A day that puts the reminder's time in
     * the past says so ([remindPassed]).
     */
    fun setDay(todo: Todo, day: LocalDate?) {
        if (day == todo.dueDay) return
        if (day == null) undoable(todo.id, UNDATED) { store.setDue(todo.id, null, null) }
        else write {
            store.setDue(todo.id, day, todo.dueTime)
            val now = fieldsOf(todo)
            if (!todo.done) sayPassed(now, now.copy(dueDay = day))
        }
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
            val gone = withContext(writes) { saving(NOT_DELETED) { store.take(todo.id) } } ?: return@launch
            host.notice("Deleted todo", undo = { write { store.restore(listOf(gone)) } }, log = true)
        }
    }

    /** Deletes the finished todos, as `todo clear` does, with Undo. */
    fun deleteFinished() {
        scope.launch {
            val gone = withContext(writes) { saving(NONE_DELETED) { store.takeDone() } } ?: return@launch
            if (gone.isEmpty()) return@launch host.notice("No finished todos to delete", undo = null, log = true)
            host.notice(deletedFinished(gone.size), undo = { write { store.restore(gone) } }, log = true)
        }
    }

    companion object {
        /** What leaving a todo's page after a change says. */
        const val SAVED = "Saved todo"

        /** What Clear in Set date… says: the date, its time and its reminder went. */
        const val UNDATED = "Removed date"

        /** What a change, a new todo, Delete and Delete finished say when they can't be stored, over the reason. */
        const val NOT_CHANGED = "Couldn't save the change"
        const val NOT_ADDED = "Couldn't save the todo"
        const val NOT_DELETED = "Couldn't delete the todo"
        const val NONE_DELETED = "Couldn't delete the finished todos"

        /** What a reminder set for a time that has passed says: the todo keeps its time, and nothing goes off. */
        const val PASSED = "That time has passed\nNo reminder is set"

        /**
         * Whether the change from [now] to [next] turns Remind me on, or moves its time, to a time
         * that isn't ahead of [at] (milliseconds) in [zone]. No reminder is made then. A todo changed
         * in other ways after its time doesn't count.
         */
        fun remindPassed(now: TodoStore.Fields, next: TodoStore.Fields, at: Long, zone: ZoneId): Boolean {
            if (!next.remind || (now.remind && now.dueDay == next.dueDay && now.dueTime == next.dueTime)) return false
            val day = next.dueDay ?: return false
            val time = next.dueTime ?: return false
            return TodoDue.at(day, time, zone) <= at
        }

        /** What a tick says: [done], or open again. */
        fun ticked(done: Boolean): String = if (done) "Marked done" else "Marked not done"

        /** What Delete finished says when it deleted [n] todos. */
        fun deletedFinished(n: Int): String = "Deleted $n finished todo${if (n == 1) "" else "s"}"

        /** What a todo's page shows of [todo] and can change: all but whether it is done and its place. */
        fun fieldsOf(todo: Todo): TodoStore.Fields =
            TodoStore.Fields(todo.text, todo.description, todo.dueDay, todo.dueTime, todo.remind, todo.pinned, todo.tags)

        /**
         * The fields [next] as a todo's page keeps them, over [now], as the store would hold them: the
         * text on one line, a `#tag` typed in it moved to the tags ([TodoTags.split]), and text that
         * is empty, or only tags, kept as it was in [now]; the description trimmed, none when blank; a
         * time only with a day, Remind me only with a time.
         */
        fun kept(now: TodoStore.Fields, next: TodoStore.Fields): TodoStore.Fields {
            val typed = TodoTags.split(oneLine(next.text))
            val time = next.dueTime.takeIf { next.dueDay != null }
            return next.copy(
                text = typed.text.ifEmpty { now.text },
                description = next.description?.trim()?.takeIf { it.isNotEmpty() },
                dueTime = time,
                remind = next.remind && time != null,
                tags = TodoTags.merged(next.tags, typed.tags),
            )
        }

        /** [text] as a todo's text: trimmed, each line break (and the space around it) one space. A todo is one paragraph. */
        fun oneLine(text: String): String = text.trim().replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
    }
}
