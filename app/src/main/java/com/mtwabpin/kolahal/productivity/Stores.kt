// LAST_UPDATED: [2026-12-25 Fri 00:48]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.number
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.script.EventReceiver
import com.mtwabpin.kolahal.script.TriggerDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A todo: its [text], and whether it is [done].
 * - [description]: more text under it, newlines and all; null for none.
 * - [dueDay] and [dueTime]: when it is due, the day alone or the day at a time ([TodoDue]).
 *   [remind]: a reminder at that time ([TodoStore]); only with a time.
 * - [pinned]: it stays on top of the list.
 * - [tags]: its tags, such as `work` ([TodoTags]), in the order they were given.
 * - [position]: its place in your order ([TodoOrder]); [rank]: its place in the list's order as
 *   the store gave it, a done one's as if it were open ([TodoOrder.arrange]).
 */
data class Todo(
    val id: Long,
    val text: String,
    val done: Boolean,
    val description: String? = null,
    val dueDay: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val remind: Boolean = false,
    val pinned: Boolean = false,
    val position: Long = 0,
    val rank: Int = 0,
    val tags: List<String> = emptyList(),
)

/**
 * A note: [text] (its first line is the title), when it was made ([created]) and last edited
 * ([updated]), and whether it is pinned to the top of the list ([pinned]).
 */
data class Note(
    val id: Long,
    val text: String,
    val created: Long,
    val updated: Long = created,
    val pinned: Boolean = false,
)

/**
 * - [repeat]: a [Repeat] rule, or null for a reminder that fires once.
 * - [time]: the wall-clock time the user asked for a repeating reminder (`02:30`). It is null for a
 *   reminder set before 0.4.12, until that reminder next fires.
 * - [opens]: what a tap on it opens once it goes off, for one made from a log line ([ReminderTarget]), or null.
 */
data class Reminder(
    val id: Long,
    val at: Long,
    val text: String,
    val repeat: String? = null,
    val time: String? = null,
    val opens: LogContext? = null,
)

/**
 * A one-time reminder that went off, kept under Past on the Reminders page and listed by
 * `remind past` until it is removed:
 * - [id]: its row in the history; [reminder]: the id the reminder had, which its notification's
 *   buttons carry ([ReminderScheduler.EXTRA_ID]).
 * - [text]: the reminder's words; [at]: when it went off, in milliseconds.
 * - [handled]: Done or Snooze on its notification, or a new reminder set from it, was used. One
 *   that was swiped away or never touched is not handled.
 * - [opens]: as the reminder had it ([Reminder.opens]).
 */
data class PastReminder(
    val id: Long,
    val reminder: Long,
    val text: String,
    val at: Long,
    val handled: Boolean = false,
    val opens: LogContext? = null,
)

/**
 * Picks an item by what the user typed:
 * - `#12` is a database id. Tap actions use it, because it stays the same after edits.
 * - A plain `2` is the position in the list that `todo` / `notes` / `reminders` show.
 */
fun <T> pickRef(ref: String?, list: List<T>, id: (T) -> Long): T? {
    val r = ref?.trim() ?: return null
    if (r.startsWith("#")) return r.drop(1).toLongOrNull()
        ?.let { want -> list.firstOrNull { id(it) == want } }
    return r.toIntOrNull()?.let { list.getOrNull(it - 1) }
}

/** What [pickRefs] found: the [items], or the first of the words that names none ([missing]). */
class PickedRefs<T>(val items: List<T>, val missing: String?)

/**
 * Picks the items several [refs] name (`todo done 1 2`), each as [pickRef] does, in their order and each once.
 * All of them or none: when one names no item, there are no items and it is [PickedRefs.missing].
 */
fun <T> pickRefs(refs: List<String>, list: List<T>, id: (T) -> Long): PickedRefs<T> {
    val items = refs.map { pickRef(it, list, id) ?: return PickedRefs(emptyList(), it) }
    return PickedRefs(items.distinctBy(id), null)
}

/** Whether [word] has the form [pickRef] reads, there or not: `2` or `#12`. */
private fun isRef(word: String): Boolean = word.removePrefix("#").let { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }

/**
 * Whether [w], which starts with the word of a subcommand that takes an item's number (`cancel`, `done`), is a text
 * that only starts with it: `cancel the gym at 6pm`, `rm 3 old chairs`. One word after it stays what the
 * subcommand is about, right or not: `done milk` is an error, not a new todo. [more]: the subcommand takes words after the
 * number too (`edit 3 oat milk`).
 */
internal fun isItemText(w: List<String>, more: Boolean = false): Boolean =
    w.size > 2 && (!isRef(w[1]) || (!more && !w.drop(2).all(::isRef)))

/**
 * Counts the writes of one store, so that whoever shows its items knows when to read them again.
 * - It counts in this process only. The main process makes every write but a script's: `todos.setDone`
 *   writes in the `:script` process, to the todo and to its reminder, and so do `todos.add`, `notes.add`
 *   and `reminders.add`. Such a write tells the main process with a message ([tellHome]), and the
 *   counts rise there too ([TodoStore.changedElsewhere], [ReminderStore.changedElsewhere],
 *   [NoteStore.changedElsewhere]).
 * - A write that goes past the store (a backup that is restored) does not count.
 */
private class Changes {
    private val count = MutableStateFlow(0)
    val flow: StateFlow<Int> = count.asStateFlow()

    /** Counts one write, and hands [result] back: what the write returned. */
    fun <T> after(result: T): T = result.also { count.update { it + 1 } }
}

/**
 * Tells home that a script's run changed a list in the `:script` process: [action] is
 * [TodoStore.ACTION_CHANGED] or [NoteStore.ACTION_CHANGED]. In any other process it does nothing.
 */
internal fun tellHome(context: Context, action: String) {
    if (Singleton.inScriptProcess) runCatching { context.sendBroadcast(Intent(action).setPackage(context.packageName)) }
}

/**
 * The todos, in the list's order ([TodoOrder]): the open ones, pinned first, then in your order or
 * by due day ([sort]); then the done ones, the last one done first.
 * - A todo goes last in your order when it is added. A drag or Move up and Move down move it among
 *   the open ones pinned as it is ([move], [reorder]).
 * - A todo with a due time and Remind me has a reminder of its own ([ReminderStore]), set with
 *   the app's reminders, so its notification and log line come as a reminder's do and name the
 *   todo. The store keeps it in step with the todo: a new time moves it; no time, Remind me off,
 *   done or deleted cancels it; open again, or back with Undo, makes it again while its time is ahead.
 * - A reminder changed or deleted apart from its todo (the Reminders page, `remind rm`) leaves the
 *   todo's care ([release]): the todo's Remind me goes off, and the reminder stays as it was left.
 */
class TodoStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val db = Db.get(context)
    private val kv = KvStore(context, Stores.TODO_LIST)
    private val reminders = ReminderStore.get(context)
    private val written = Changes()

    /**
     * Rises on every write: one made in this process, and one a script made in the `:script`
     * process ([changedElsewhere]). The Todos widget reads the list again when it does.
     */
    val changes: StateFlow<Int> get() = written.flow

    /**
     * A script changed or added a todo in the `:script` process ([ACTION_CHANGED]). The count of writes rises
     * here too, so home reads the list again. LauncherApp calls this in the main process.
     */
    fun changedElsewhere() {
        written.after(Unit)
    }

    /** The order of the open todos: the Todo window's Sort. Custom when none was chosen, or it can't be read. */
    fun sort(): TodoSort = TodoSort.of(runCatching { kv.get(SORT) }.getOrNull())

    /** Sets the order of the open todos ([sort]). The list, the card, `todo` and `todos.list()` follow it. */
    fun setSort(sort: TodoSort) {
        kv.set(SORT, if (sort == TodoSort.CUSTOM) null else sort.key)
        written.after(Unit)
    }

    /**
     * The tag the Todo window shows the todos of, its tag picker: null for all of them, or when it
     * can't be read. A tag no todo has any more is still given: the window shows all then ([TodoTags.shown]).
     */
    fun tag(): String? = runCatching { kv.get(TAG) }.getOrNull()?.let(TodoTags::of)

    /** Sets the tag the Todo window shows the todos of ([tag]); null for all of them. */
    fun setTag(tag: String?) {
        kv.set(TAG, tag?.let(TodoTags::of))
        written.after(Unit)
    }

    /** Every todo, in the list's order ([TodoOrder.arrange]). */
    fun all(): List<Todo> {
        val out = ArrayList<Todo>()
        db.readableDatabase.rawQuery(
            "SELECT $COLUMNS FROM todos ORDER BY done, CASE WHEN done = 0 THEN 0 ELSE -done_at END, id",
            null,
        ).use { c -> while (c.moveToNext()) out += todoOf(c) }
        return TodoOrder.arrange(out, sort())
    }

    fun open(): List<Todo> = all().filter { !it.done }

    /** How many todos are open, without reading them. */
    fun openCount(): Int = db.readableDatabase.number("SELECT COUNT(*) FROM todos WHERE done = 0").toInt()

    /** Todo [id], or null when there is no such todo: what a todo's page shows. */
    fun byId(id: Long): Todo? = all().firstOrNull { it.id == id }

    /** A todo from a row of [COLUMNS]. */
    private fun todoOf(c: Cursor) = Todo(
        id = c.getLong(0),
        text = c.getString(1),
        done = c.getInt(2) != 0,
        description = c.getStringOrNull(3)?.takeIf { it.isNotBlank() },
        dueDay = TodoDue.day(c.getStringOrNull(4)),
        dueTime = TodoDue.time(c.getIntOrNull(5)),
        remind = c.getInt(6) != 0,
        pinned = c.getInt(7) != 0,
        position = c.getLongOrNull(8) ?: Long.MAX_VALUE,
        tags = TodoTags.read(c.getStringOrNull(9)),
    )

    /**
     * Adds an open todo, last in your order, and returns its id. A [dueTime] needs a [dueDay], and
     * [remind] a [dueTime]: without them they are dropped. Throws when it can't be stored.
     */
    fun add(
        text: String,
        description: String? = null,
        dueDay: LocalDate? = null,
        dueTime: LocalTime? = null,
        remind: Boolean = false,
        pinned: Boolean = false,
        tags: List<String> = emptyList(),
    ): Long {
        val w = db.writableDatabase
        w.beginTransaction()
        val id = try {
            val next = w.number("SELECT COALESCE(MAX(position) + 1, 0) FROM todos")
            w.insertOrThrow("todos", null, ContentValues().apply {
                put("text", text)
                put("created", System.currentTimeMillis())
                put("position", next)
                putFields(Fields(text, description, dueDay, dueTime, remind, pinned, tags))
            }).also { w.setTransactionSuccessful() }
        } finally {
            w.endTransaction()
        }
        syncReminder(id)
        return written.after(id)
    }

    /**
     * What a todo's page sets of a todo: all but whether it is done and its place. A [dueTime]
     * needs a [dueDay], and [remind] a [dueTime]: the store drops them without.
     */
    data class Fields(
        val text: String,
        val description: String? = null,
        val dueDay: LocalDate? = null,
        val dueTime: LocalTime? = null,
        val remind: Boolean = false,
        val pinned: Boolean = false,
        val tags: List<String> = emptyList(),
    )

    /** [fields] as the table's columns, the text aside: a time only with a day, Remind me only with a time. */
    private fun ContentValues.putFields(fields: Fields) {
        val time = fields.dueTime.takeIf { fields.dueDay != null }
        put("description", fields.description?.trim()?.takeIf { it.isNotEmpty() })
        put("due_day", fields.dueDay?.toString())
        put("due_time", time?.let(TodoDue::minutes))
        put("remind", if (fields.remind && time != null) 1 else 0)
        put("pinned", if (fields.pinned) 1 else 0)
        put("tags", TodoTags.write(fields.tags))
    }

    /** Sets todo [id]'s text and [fields], and moves or cancels its reminder to match. Whether there was such a todo. */
    fun update(id: Long, fields: Fields): Boolean {
        val rows = db.writableDatabase.update("todos", ContentValues().apply {
            put("text", fields.text)
            putFields(fields)
        }, "id = ?", arrayOf(id.toString()))
        if (rows > 0) syncReminder(id)
        return written.after(rows) > 0
    }

    /**
     * Sets todo [id]'s due [day] and [time], or takes them away with a null [day]. Remind me stays
     * while there is a time, and its reminder moves with it. Whether there was such a todo.
     */
    fun setDue(id: Long, day: LocalDate?, time: LocalTime?): Boolean {
        val keep = if (day != null) time else null
        val rows = db.writableDatabase.update("todos", ContentValues().apply {
            put("due_day", day?.toString())
            put("due_time", keep?.let(TodoDue::minutes))
            if (keep == null) put("remind", 0)
        }, "id = ?", arrayOf(id.toString()))
        if (rows > 0) syncReminder(id)
        return written.after(rows) > 0
    }

    /** Pins todo [id] to the top of the list, or unpins it. It keeps its place in your order. */
    fun setPinned(id: Long, pinned: Boolean): Boolean =
        written.after(
            db.writableDatabase.update(
                "todos",
                ContentValues().apply { put("pinned", if (pinned) 1 else 0) },
                "id = ?",
                arrayOf(id.toString()),
            )
        ) > 0

    /**
     * Sets todo [id]'s [tags] ([TodoTags.write]): each once, at most [TodoTags.MAX]; none takes them
     * all away. Whether there was such a todo.
     */
    fun setTags(id: Long, tags: List<String>): Boolean =
        written.after(
            db.writableDatabase.update(
                "todos",
                ContentValues().apply { put("tags", TodoTags.write(tags)) },
                "id = ?",
                arrayOf(id.toString()),
            )
        ) > 0

    /**
     * Moves todo [id] [by] places (−1 up, 1 down) among the open todos pinned as it is, in your
     * order ([TodoOrder.group]). Whether it moved: not past the first or the last.
     */
    fun move(id: Long, by: Int): Boolean {
        val all = all()
        val todo = all.firstOrNull { it.id == id } ?: return false
        val ids = TodoOrder.moved(TodoOrder.group(all, todo).map { it.id }, id, by) ?: return false
        reorder(ids)
        return true
    }

    /**
     * Puts the todos [ids] in this order: they take the places they hold between them, so the
     * others keep theirs. A drag gives the open todos that are not pinned, in their new order.
     */
    fun reorder(ids: List<Long>) {
        if (ids.size < 2) return
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            val held = ids.associateWith { id ->
                w.rawQuery("SELECT position FROM todos WHERE id = ?", arrayOf(id.toString()))
                    .use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
            }
            var next = w.number("SELECT COALESCE(MAX(position) + 1, 0) FROM todos")
            val places = held.values.map { it ?: next++ }.sorted()
            val place = w.compileStatement("UPDATE todos SET position = ? WHERE id = ?")
            ids.forEachIndexed { i, id ->
                place.bindLong(1, places[i])
                place.bindLong(2, id)
                place.executeUpdateDelete()
            }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        written.after(Unit)
    }

    /** Marks todo [id] done, or open again. One that is done already gets a new time, and so goes to the top of the done ones. */
    fun setDone(id: Long, done: Boolean) {
        if (mark(id, done)) return
        db.writableDatabase.update("todos", ContentValues().apply {
            put("done", if (done) 1 else 0)
            if (done) put("done_at", System.currentTimeMillis()) else putNull("done_at")
        }, "id = ?", arrayOf(id.toString()))
        syncReminder(id)
        written.after(Unit)
    }

    /**
     * Marks todo [id] done, or open again, only when it is not so already. Whether it changed:
     * false when no todo has the id, and when the todo is so already. A script's `todos.setDone`
     * uses it.
     * - It is one statement. When two callers ask at once, one of them gets true.
     * - A todo that is done already keeps the time it was done at. [setDone] would write a new
     *   time, which moves the todo to the top of the done ones.
     * - A call that changes nothing is not counted as a write.
     * - This is the one place where a todo becomes done, whatever did it, so `@on todo` starts here. Undo ([restore])
     *   and a restored backup only put back what was. [chain]: the scripts whose event runs led to it
     *   ([com.mtwabpin.kolahal.script.EventCauses]).
     */
    fun mark(id: Long, done: Boolean, chain: Set<Long> = emptySet()): Boolean {
        val rows = db.writableDatabase.update("todos", ContentValues().apply {
            put("done", if (done) 1 else 0)
            if (done) put("done_at", System.currentTimeMillis()) else putNull("done_at")
        }, "id = ? AND done != ?", arrayOf(id.toString(), if (done) "1" else "0"))
        if (rows > 0) {
            syncReminder(id)
            written.after(Unit)
            if (done) runCatching {
                if (Singleton.inMainProcess) TriggerDispatcher.get(app).todoDone(id, chain) else EventReceiver.todoDone(app, id, chain)
            }
        }
        return rows > 0
    }

    /** Sets todo [id]'s text. Its reminder, if it has one, takes the new text. */
    fun edit(id: Long, text: String) {
        val rows = db.writableDatabase.update(
            "todos",
            ContentValues().apply { put("text", text) },
            "id = ?",
            arrayOf(id.toString())
        )
        if (rows > 0) syncReminder(id)
        written.after(rows)
    }

    /** Deletes todo [id], and cancels its reminder. */
    fun remove(id: Long): Int = take(id)?.let { 1 } ?: 0

    /** Deletes finished items and returns how many it deleted. */
    fun clearDone(): Int = takeDone().size

    /**
     * A todo as the table holds it, with when it was made and finished ([doneAt], null while open):
     * what [take], [takeDone] and [peek] hand back, and [restore] puts back in its place in the list. Its
     * day is kept as the table keeps it (`2026-12-19`), its time in minutes from midnight, its tags as one text ([TodoTags.write]).
     */
    data class Kept(
        val id: Long,
        val text: String,
        val done: Boolean,
        val created: Long,
        val doneAt: Long?,
        val description: String? = null,
        val dueDay: String? = null,
        val dueTime: Int? = null,
        val remind: Boolean = false,
        val pinned: Boolean = false,
        val position: Long? = null,
        val tags: String? = null,
    )

    /** Deletes todo [id] and hands it back, for Undo ([restore]). Null when there is no such todo. */
    fun take(id: Long): Kept? = takeWhere("id = ?", arrayOf(id.toString())).firstOrNull()

    /**
     * Deletes the finished todos, as [clearDone] does, and hands them back for Undo ([restore]). With [among], only
     * those whose id is in it: the ones a list shows while a tag or a search leaves others out.
     */
    fun takeDone(among: Collection<Long>? = null): List<Kept> =
        takeWhere(if (among == null) "done = 1" else "done = 1 AND id IN (${among.joinToString(",")})", null)

    /**
     * Todo [id] as it is now, for Undo of a change to it: [restore] puts it back so. A tick, a todo's page as it
     * opens and a date taken away keep it first. Null when there is no such todo.
     */
    fun peek(id: Long): Kept? =
        db.readableDatabase.rawQuery("SELECT $KEPT_COLUMNS FROM todos WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) keptOf(c) else null }

    /** A todo from a row of [KEPT_COLUMNS]. */
    private fun keptOf(c: Cursor) = Kept(
        c.getLong(0),
        c.getString(1),
        c.getInt(2) != 0,
        c.getLong(3),
        c.getLongOrNull(4),
        c.getStringOrNull(5),
        c.getStringOrNull(6),
        c.getIntOrNull(7),
        c.getInt(8) != 0,
        c.getInt(9) != 0,
        c.getLongOrNull(10),
        c.getStringOrNull(11),
    )

    /**
     * Reads the rows [where] selects and deletes them, in one transaction, and cancels their
     * reminders. One write, when there were any.
     */
    private fun takeWhere(where: String, args: Array<String>?): List<Kept> {
        val w = db.writableDatabase
        val out = ArrayList<Kept>()
        val made = ArrayList<Long>()
        w.beginTransaction()
        try {
            w.rawQuery("SELECT $KEPT_COLUMNS, reminder FROM todos WHERE $where", args).use { c ->
                while (c.moveToNext()) {
                    out += keptOf(c)
                    c.getLongOrNull(12)?.let { made += it }
                }
            }
            if (out.isNotEmpty()) w.delete("todos", where, args)
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        made.forEach(::cancelReminder)
        if (out.isNotEmpty()) written.after(Unit)
        return out
    }

    /**
     * Puts [todos] back as they were, ids, times and places too, so each takes its old place: Undo
     * of a delete, and of a change ([peek]). An open one with Remind me gets its reminder again while
     * its time is ahead.
     * - A todo that is still there is written over. It keeps the reminder it has now until that is
     *   matched to it again ([syncReminder]): one at another time is canceled, so none is left behind.
     */
    fun restore(todos: List<Kept>) {
        if (todos.isEmpty()) return
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            for (t in todos) w.insertWithOnConflict("todos", null, ContentValues().apply {
                val has = w.rawQuery("SELECT reminder FROM todos WHERE id = ?", arrayOf(t.id.toString()))
                    .use { c -> if (c.moveToFirst()) c.getLongOrNull(0) else null }
                put("id", t.id)
                if (has != null) put("reminder", has)
                put("text", t.text)
                put("done", if (t.done) 1 else 0)
                put("created", t.created)
                if (t.doneAt != null) put("done_at", t.doneAt) else putNull("done_at")
                put("description", t.description)
                put("due_day", t.dueDay)
                put("due_time", t.dueTime)
                put("remind", if (t.remind) 1 else 0)
                put("pinned", if (t.pinned) 1 else 0)
                put("position", t.position)
                put("tags", t.tags)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            Db.placeTodos(w)
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        todos.forEach { syncReminder(it.id) }
        written.after(Unit)
    }

    /**
     * Makes todo [id]'s reminder match it: one at its due day and time while it is open, has Remind me
     * and the time is ahead, with its text; else none. [TodoReminder.plan] says what to do, and this
     * does it. The table's `reminder` holds the one the todo has now. Not counted as a write: its
     * caller counts one.
     * - One whose time has passed and whose alarm is still to come stays, and goes off.
     * - One that went off already (it is under Past) stays the todo's, and its notification stays,
     *   while the todo is changed: done takes the notification away, and a time still ahead makes a
     *   new reminder.
     * - With [passedFires], a time that has passed still makes one, which goes off at once, as one
     *   missed while the phone was off does: a reminder that hadn't gone off yet when its time moved
     *   behind the clock ([resyncReminders]).
     */
    private fun syncReminder(id: Long, passedFires: Boolean = false) {
        val w = db.writableDatabase
        val (todo, reminder) = w.rawQuery("SELECT $COLUMNS, reminder FROM todos WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) todoOf(c) to c.getLongOrNull(10) else null } ?: return
        val had = reminder?.let { runCatching { reminders.byId(it) }.getOrNull() }
        val now = System.currentTimeMillis()
        val made = when (val plan = TodoReminder.plan(todo, reminder != null, had, now, ZoneId.systemDefault(), passedFires)) {
            TodoReminder.Plan.Keep -> return
            TodoReminder.Plan.Retext -> {
                if (had != null) reminders.edit(had.id, had.at, todo.text, null, null)
                return
            }

            TodoReminder.Plan.Cancel -> {
                if (had != null) cancelReminder(had.id)
                null
            }

            TodoReminder.Plan.TakeNotification -> {
                if (reminder != null) runCatching { Notifier.cancelReminder(app, reminder) }
                null
            }

            is TodoReminder.Plan.SetAt -> {
                // The new one first: when it can't be stored (the storage is full), the log says so and
                // the one there was stays.
                val set = runCatching { reminders.add(plan.at, todo.text) }
                    .onFailure { Quietly.report(app, "Setting a todo's reminder", it) }.getOrNull() ?: return
                ReminderScheduler.schedule(app, set)
                if (had != null) cancelReminder(had.id)
                set.id
            }
        }
        w.update("todos", ContentValues().apply {
            if (made != null) put("reminder", made) else putNull("reminder")
        }, "id = ?", arrayOf(id.toString()))
    }

    /**
     * Matches each open todo's pending reminder to it again ([syncReminder]), in the phone's zone as
     * it is now. A todo keeps its due day and time on the wall clock, as its chip shows them, so after
     * a time-zone change its reminder moves there ([ReminderScheduler.followZone]). One that went off
     * already, or that the todo let go ([release]), stays as it is. One whose new time has passed
     * goes off at once, as a reminder missed while the phone was off does. One write, when there were
     * any.
     */
    fun resyncReminders() {
        val ids = db.readableDatabase.rawQuery(
            "SELECT id FROM todos WHERE done = 0 AND remind = 1 AND reminder IN (SELECT id FROM reminders)",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        ids.forEach { syncReminder(it, passedFires = true) }
        if (ids.isNotEmpty()) written.after(Unit)
    }

    /**
     * After a backup is restored: each todo whose reminder isn't among the reminders to come lets it
     * go. A todo keeps the id of a reminder that went off, and ids are used once on one phone. A
     * restore on another phone starts them again after the highest one in the backup, so a later
     * reminder there could get that id, and the todo's next change would cancel it.
     */
    fun forgetGoneReminders() {
        written.after(
            db.writableDatabase.update(
                "todos",
                ContentValues().apply { putNull("reminder") },
                "reminder IS NOT NULL AND reminder NOT IN (SELECT id FROM reminders)",
                null,
            )
        )
    }

    /**
     * Reminder [reminder] was changed or deleted apart from its todo: on the Reminders page, or by
     * `remind rm`. It leaves the todo's care, so the todo's next change neither puts it back nor
     * makes it again: the todo's Remind me goes off, its day and time stay. Returns the todo's id,
     * or null when no todo had it.
     */
    fun release(reminder: Long): Long? {
        val w = db.writableDatabase
        val todo = w.rawQuery("SELECT id FROM todos WHERE reminder = ?", arrayOf(reminder.toString()))
            .use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return null
        w.update("todos", ContentValues().apply {
            put("remind", 0)
            putNull("reminder")
        }, "id = ?", arrayOf(todo.toString()))
        return written.after(todo)
    }

    /**
     * Gives reminder [reminder] back to todo [todo], as it was before [release]: Undo of a delete on
     * the Reminders page. The todo has Remind me again. Nothing changes when the todo has no time
     * now, has a reminder again, or is done: the reminder comes back on its own then.
     */
    fun reclaim(todo: Long, reminder: Long) {
        val rows = db.writableDatabase.update(
            "todos",
            ContentValues().apply {
                put("remind", 1)
                put("reminder", reminder)
            },
            "id = ? AND done = 0 AND reminder IS NULL AND due_day IS NOT NULL AND due_time IS NOT NULL",
            arrayOf(todo.toString()),
        )
        if (rows > 0) written.after(Unit)
    }

    /** Cancels reminder [id]: its alarm, its row, and its notification if it is showing. */
    private fun cancelReminder(id: Long) {
        runCatching { ReminderScheduler.cancel(app, id) }
        runCatching { reminders.remove(id) }
        runCatching { Notifier.cancelReminder(app, id) }
    }

    companion object : Singleton<TodoStore>(::TodoStore) {
        /**
         * Sent inside the app when a script changed a todo in the `:script` process (`todos.setDone`), or added
         * a todo or a reminder there (`todos.add`, `reminders.add`),
         * as [com.mtwabpin.kolahal.widgets.WidgetStates.ACTION_CHANGED] is for a widget. LauncherApp
         * receives it and calls [changedElsewhere], and [ReminderStore.changedElsewhere] for the todo's reminder.
         * It carries nothing: home reads the lists again.
         */
        const val ACTION_CHANGED = "com.mtwabpin.kolahal.TODOS_CHANGED"

        /** The columns [todoOf] reads, in its order. [syncReminder] reads one more after them. */
        private const val COLUMNS = "id, text, done, description, due_day, due_time, remind, pinned, position, tags"

        /** The columns [keptOf] reads, in its order: a [Kept]. */
        private const val KEPT_COLUMNS =
            "id, text, done, created, done_at, description, due_day, due_time, remind, pinned, position, tags"

        /** The key of [sort] in the store's scope ([Stores.TODO_LIST]). */
        private const val SORT = "sort"

        /** The key of [tag] in the store's scope ([Stores.TODO_LIST]). */
        private const val TAG = "tag"
    }
}

/**
 * Notes, the pinned ones first, then the most recently edited ([NoteText.order]). A note is one
 * text: its first line is its title, the rest its body ([NoteText]).
 */
class NoteStore private constructor(context: Context) {
    private val db = Db.get(context)
    private val written = Changes()

    /**
     * Rises on every write: one made in this process, and a note a script added in the `:script` process
     * ([changedElsewhere]). The Notes widget and the Notes screen read the notes again when it does.
     */
    val changes: StateFlow<Int> get() = written.flow

    /**
     * A script added a note in the `:script` process ([ACTION_CHANGED]). The count of writes rises here too, so
     * home reads the notes again. LauncherApp calls this in the main process.
     */
    fun changedElsewhere() {
        written.after(Unit)
    }

    /**
     * Every note, the pinned ones first, then the most recently edited. [byCreated]: the pinned ones
     * first, then the newest made, as scripts' `notes.list` has them.
     */
    fun all(byCreated: Boolean = false): List<Note> {
        val out = ArrayList<Note>()
        db.readableDatabase.rawQuery("SELECT $COLUMNS FROM notes", null).use { c ->
            while (c.moveToNext()) out += note(c)
        }
        return NoteText.order(out, byCreated)
    }

    /** The note [id], or null when there is none. */
    fun byId(id: Long): Note? =
        db.readableDatabase.rawQuery("SELECT $COLUMNS FROM notes WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) note(c) else null }

    /** Adds a note, made and edited at [at], on top of the list when [pinned], and returns its id. Throws when it can't be stored. */
    fun add(text: String, at: Long = System.currentTimeMillis(), pinned: Boolean = false): Long =
        written.after(db.writableDatabase.insertOrThrow("notes", null, ContentValues().apply {
            put("text", text)
            put("created", at)
            put("updated", at)
            put("pinned", if (pinned) 1 else 0)
        }))

    /** Sets note [id]'s text, and its edit time to [at]. Whether there was such a note. */
    fun edit(id: Long, text: String, at: Long = System.currentTimeMillis()): Boolean =
        written.after(db.writableDatabase.update("notes", ContentValues().apply {
            put("text", text)
            put("updated", at)
        }, "id = ?", arrayOf(id.toString()))) > 0

    /** Puts [note] back as it was, id and times too: Undo of a delete. */
    fun restore(note: Note) {
        written.after(db.writableDatabase.insertWithOnConflict("notes", null, ContentValues().apply {
            put("id", note.id)
            put("text", note.text)
            put("created", note.created)
            put("updated", note.updated)
            put("pinned", if (note.pinned) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE))
    }

    /**
     * Pins note [id] to the top of the list, or unpins it ([pinned] false): it goes back to its place
     * by its last edit. Its edit time stays as it was. Whether there was such a note.
     */
    fun setPinned(id: Long, pinned: Boolean): Boolean =
        written.after(db.writableDatabase.update("notes", ContentValues().apply {
            put("pinned", if (pinned) 1 else 0)
        }, "id = ?", arrayOf(id.toString()))) > 0

    fun remove(id: Long): Int =
        written.after(db.writableDatabase.delete("notes", "id = ?", arrayOf(id.toString())))

    companion object : Singleton<NoteStore>(::NoteStore) {
        /**
         * Sent inside the app when a script added a note in the `:script` process (`notes.add`), as
         * [TodoStore.ACTION_CHANGED] is for a todo. LauncherApp receives it and calls [changedElsewhere].
         */
        const val ACTION_CHANGED = "com.mtwabpin.kolahal.NOTES_CHANGED"

        private const val COLUMNS = "id, text, created, COALESCE(updated, created), pinned"

        private fun note(c: Cursor) =
            Note(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3), c.getInt(4) != 0)
    }
}

/**
 * Pending reminders, soonest first, and the history of those that went off ([past]).
 * - A reminder is deleted when it is canceled. One that fires once moves to the history as it goes
 *   off ([moveToPast]); one that repeats stays, set for its next time, and isn't kept.
 * - The history is kept until it is deleted: one at a time ([removePast]) or all ([clearPast]),
 *   each with Undo ([putBack]). Nothing is removed by itself.
 */
class ReminderStore private constructor(context: Context) {
    private val db = Db.get(context)
    private val written = Changes()

    /**
     * Rises on every write, in this process: a reminder that is set, canceled or snoozed, one that
     * fires, and a change to the history; and one a script made in the `:script` process ([changedElsewhere]).
     * The Reminders page and widget read the list again when it does.
     */
    val changes: StateFlow<Int> get() = written.flow

    /**
     * A script ticked or unticked a todo in the `:script` process, which cancels or sets its reminder there,
     * or added a reminder ([TodoStore.ACTION_CHANGED]). The count of writes rises here too, so the Reminders page and card read
     * the list again. LauncherApp calls this in the main process.
     */
    fun changedElsewhere() {
        written.after(Unit)
    }

    fun all(): List<Reminder> {
        val out = ArrayList<Reminder>()
        db.readableDatabase.rawQuery(
            "SELECT id, at, text, repeat_rule, repeat_time, opens FROM reminders ORDER BY at, id",
            null
        ).use { c ->
            while (c.moveToNext()) out += Reminder(
                c.getLong(0),
                c.getLong(1),
                c.getString(2),
                c.getString(3),
                c.getString(4),
                ReminderTarget.read(c.getString(5)),
            )
        }
        return out
    }

    fun byId(id: Long): Reminder? = all().firstOrNull { it.id == id }

    fun add(at: Long, text: String, repeat: String? = null, time: String? = null, opens: LogContext? = null): Reminder {
        val id = written.after(
            db.writableDatabase.insertOrThrow(
                "reminders",
                null,
                ContentValues().apply {
                    put("at", at)
                    put("text", text)
                    put("created", System.currentTimeMillis())
                    put("repeat_rule", repeat)
                    put("repeat_time", time)
                    put("opens", opens?.toJson())
                })
        )
        return Reminder(id, at, text, repeat, time, opens)
    }

    /** Sets a repeating reminder's next time. When [time] is given, also sets the time of day it repeats at. */
    fun setAt(id: Long, at: Long, time: String? = null) {
        val values = ContentValues().apply {
            put("at", at)
            if (time != null) put("repeat_time", time)
        }
        written.after(
            db.writableDatabase.update(
                "reminders",
                values,
                "id = ?",
                arrayOf(id.toString())
            )
        )
    }

    /**
     * Changes reminder [id]'s time, text and how it repeats, as the Reminders window's Edit does:
     * [repeat] and [time] null make it fire once. What it opens stays. Returns it as it is now, or null when it is gone.
     */
    fun edit(id: Long, at: Long, text: String, repeat: String?, time: String?): Reminder? {
        val n = written.after(
            db.writableDatabase.update(
                "reminders",
                ContentValues().apply {
                    put("at", at)
                    put("text", text)
                    put("repeat_rule", repeat)
                    put("repeat_time", time)
                },
                "id = ?",
                arrayOf(id.toString())
            )
        )
        return if (n > 0) byId(id) else null
    }

    fun remove(id: Long): Int =
        written.after(db.writableDatabase.delete("reminders", "id = ?", arrayOf(id.toString())))

    /** Puts [r] back as it was, its id too: Undo of a cancel in the Reminders window. */
    fun restore(r: Reminder) {
        written.after(
            db.writableDatabase.insertWithOnConflict(
                "reminders",
                null,
                ContentValues().apply {
                    put("id", r.id)
                    put("at", r.at)
                    put("text", r.text)
                    put("created", System.currentTimeMillis())
                    put("repeat_rule", r.repeat)
                    put("repeat_time", r.time)
                    put("opens", r.opens?.toJson())
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        )
    }

    // ---- the history ---------------------------------------------------------------------------

    /** The reminders that went off, the last one first. */
    fun past(): List<PastReminder> {
        val out = ArrayList<PastReminder>()
        db.readableDatabase.rawQuery(
            "SELECT id, reminder, text, at, handled, opens FROM $PAST ORDER BY at DESC, id DESC",
            null
        ).use { c ->
            while (c.moveToNext()) out += PastReminder(
                c.getLong(0),
                c.getLong(1),
                c.getString(2),
                c.getLong(3),
                c.getInt(4) != 0,
                ReminderTarget.read(c.getString(5)),
            )
        }
        return out
    }

    /**
     * Moves [r], which went off at [at], to the history: it leaves the reminders and is kept under
     * Past, not handled, in one write. Returns it as the history holds it.
     */
    fun moveToPast(r: Reminder, at: Long = System.currentTimeMillis()): PastReminder {
        val w = db.writableDatabase
        w.beginTransaction()
        val id = try {
            w.delete("reminders", "id = ?", arrayOf(r.id.toString()))
            val made = w.insertOrThrow(PAST, null, ContentValues().apply {
                put("reminder", r.id)
                put("text", r.text)
                put("at", at)
                put("handled", 0)
                put("opens", r.opens?.toJson())
            })
            w.setTransactionSuccessful()
            made
        } finally {
            w.endTransaction()
        }
        return written.after(PastReminder(id, r.id, r.text, at, opens = r.opens))
    }

    /**
     * Marks the past one of reminder [reminder] handled: its notification's Done or Snooze was used.
     * Whether there was one; a repeating reminder has none.
     * - Only the last one kept with that id: the one whose notification shows. After a restore of
     *   an older backup, another reminder's entry can hold the same id.
     */
    fun markHandled(reminder: Long): Boolean =
        written.after(
            db.writableDatabase.update(
                PAST,
                handled(),
                "id = (SELECT MAX(id) FROM $PAST WHERE reminder = ?)",
                arrayOf(reminder.toString()),
            )
        ) > 0

    /** Marks past reminder [id] (its row in the history) handled: a new reminder was set from it. */
    fun handlePast(id: Long): Boolean =
        written.after(db.writableDatabase.update(PAST, handled(), "id = ?", arrayOf(id.toString()))) > 0

    private fun handled() = ContentValues().apply { put("handled", 1) }

    /** The past reminder whose row in the history is [id], or null. */
    fun pastById(id: Long): PastReminder? = past().firstOrNull { it.id == id }

    /** Removes past reminder [id] from the history. Returns it as it was, for Undo, or null when it was gone. */
    fun removePast(id: Long): PastReminder? {
        val p = pastById(id) ?: return null
        written.after(db.writableDatabase.delete(PAST, "id = ?", arrayOf(id.toString())))
        return p
    }

    /** Removes the whole history. Returns what it held, for Undo. */
    fun clearPast(): List<PastReminder> {
        val all = past()
        if (all.isNotEmpty()) written.after(db.writableDatabase.delete(PAST, null, null))
        return all
    }

    /** Puts [list] back in the history as it was, ids and all: Undo of a remove or of Clear history. */
    fun putBack(list: List<PastReminder>) {
        if (list.isEmpty()) return
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            for (p in list) w.insertWithOnConflict(PAST, null, ContentValues().apply {
                put("id", p.id)
                put("reminder", p.reminder)
                put("text", p.text)
                put("at", p.at)
                put("handled", if (p.handled) 1 else 0)
                put("opens", p.opens?.toJson())
            }, SQLiteDatabase.CONFLICT_REPLACE)
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        written.after(Unit)
    }

    companion object : Singleton<ReminderStore>(::ReminderStore) {
        /** The history's table ([Db], version 15). */
        internal const val PAST = "reminder_history"
    }
}
