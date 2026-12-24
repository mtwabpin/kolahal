// LAST_UPDATED: [2026-12-24 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.ReminderTarget
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.TodoStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What the Reminders window (`gui reminders`) does to the reminders. [RemindersViewModel] holds one.
 * - Add and Edit take words read as `remind` reads them ([ReminderPhrase]), and set the alarm.
 * - Snooze moves a reminder later; Delete ([cancel]) removes it and its alarm, with Undo, which puts
 *   it back.
 * - A past one (under Past) is set again as a new reminder, in a while ([remindIn]) or at a time
 *   chosen ([remindAgain]), which marks it handled; Remove ([removePast]) and Clear history
 *   ([clearPast]) take it out of the history, with Undo.
 * - A todo's reminder that is edited, snoozed or deleted here leaves the todo's care
 *   ([TodoStore.release]), so the todo's next change doesn't undo what was done here. Undo of a
 *   delete gives it back to the todo ([TodoStore.reclaim]).
 * - Writes run one at a time on their own thread, in the order they were asked for. The screen
 *   reads the list again on [ReminderStore.changes].
 * - A write that fails (the storage is full) says so ([Saving.orSay]).
 */
class ReminderActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the screen needs from the view model. */
    fun interface Host {
        /** Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log with [ctx]. */
        fun notice(text: String, undo: (() -> Unit)?, ctx: LogContext)
    }

    /** Says [text], which repeats the words of a reminder with [opens] when that is given ([ReminderTarget.mark]). */
    private fun say(text: String, opens: LogContext? = null, undo: (() -> Unit)? = null) = host.notice(text, undo, LogContext(ReminderTarget.mark(opens)))

    private val app = context.applicationContext
    private val store = ReminderStore.get(app)
    private val todos = TodoStore.get(app)
    private val config = Config.get(app)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun write(what: String = NOT_SAVED, block: () -> Unit) {
        scope.launch(writes) { saving(what, block) }
    }

    /** Runs [block]. When it fails, the page says [what] and why, and this returns null. */
    private fun <T> saving(what: String, block: () -> T): T? =
        Saving.orSay(what, { say(it) }, block)

    /**
     * Sets the reminder [read] says, as `remind` does. Without notifications, or exact alarms, it
     * says so ([ReminderScheduler.offNotice]): the reminder then shows only in the log, or may be late.
     * When it can't be stored, the page says so and [lost] runs, on the main thread: the composer
     * takes the words back.
     */
    fun add(read: ReminderPhrase.Good, lost: () -> Unit = {}) {
        scope.launch(writes) {
            val r = saving(NOT_SAVED) { store.add(read.due.at, read.text, read.due.rule, read.due.time) }
                ?: return@launch withContext(Dispatchers.Main) { lost() }
            ReminderScheduler.schedule(app, r)
            ReminderScheduler.offNotice(app)?.let { say(it) }
        }
    }

    /** Changes [r] to [text] at [due]. Blank text changes nothing. One that went off meanwhile says so ([gone]). */
    fun edit(r: Reminder, due: ReminderPhrase.When, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        write {
            val now = store.edit(r.id, due.at, t, due.rule, due.time) ?: return@write gone(r)
            ReminderScheduler.schedule(app, now)
            if (now != r) todos.release(r.id)
        }
    }

    /**
     * Moves [r] [minutes] later: from its time, or from now when that has passed. One that repeats
     * keeps its own times: this time moves, as a reminder of its own, and the next one stays as it was.
     * One that went off or was deleted meanwhile says so ([gone]).
     */
    fun snooze(r: Reminder, minutes: Int) = write {
        val now = System.currentTimeMillis()
        val at = maxOf(r.at, now) + minutes * 60_000L
        val rule = r.repeat
        if (rule == null) {
            val moved = store.edit(r.id, at, r.text, null, null) ?: return@write gone(r)
            ReminderScheduler.schedule(app, moved)
            todos.release(r.id)
        } else {
            if (store.byId(r.id) == null) return@write gone(r)
            ReminderScheduler.schedule(app, store.add(at, r.text, opens = r.opens))
            // The rule's next time after this one. An unreadable rule leaves the reminder as it was.
            val zone = ZoneId.systemDefault()
            val fired = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime()
            val after = maxOf(fired, LocalDateTime.now(zone))
            runCatching { Repeat.next(rule, ReminderScheduler.timeOf(r, fired), after).atZone(zone).toInstant().toEpochMilli() }
                .getOrNull()?.let { next ->
                    store.setAt(r.id, next)
                    ReminderScheduler.schedule(app, r.copy(at = next))
                }
        }
        val label = TimeFormats.whenLabel(at, now, ZoneId.systemDefault(), config[Keys.CLOCK_24H])
        say("Snoozed until $label: ${r.text}", r.opens)
    }

    /**
     * What Save and Snooze say when [r] is no longer set: it went off while its sheet was open, or
     * between a swipe and its write, and is under Past; or it was deleted.
     */
    private fun gone(r: Reminder) {
        val past = runCatching { store.past().any { it.reminder == r.id } }.getOrDefault(false)
        say(if (past) "Reminder already went off\nIt is under Past" else "Reminder was deleted")
    }

    /** Deletes [r] and its alarm, as `remind rm` does, with Undo. */
    fun cancel(r: Reminder) {
        scope.launch {
            val gone = withContext(writes) {
                saving(NOT_DELETED) {
                    // The alarm goes after the row: a reminder that can't be deleted still goes off.
                    val row = store.byId(r.id)?.also { store.remove(it.id) }
                    ReminderScheduler.cancel(app, r.id)
                    row?.let { it to todos.release(it.id) }
                }
            } ?: return@launch
            val (was, todo) = gone
            say("Deleted reminder: ${was.text}", was.opens, undo = {
                write {
                    store.restore(was)
                    ReminderScheduler.schedule(app, was)
                    todo?.let { todos.reclaim(it, was.id) }
                }
            })
        }
    }

    // ---- past reminders ------------------------------------------------------------------------

    /**
     * Sets [p] again as a new reminder [minutes] from now, once, and marks it handled. Its
     * notification, if it still shows, goes.
     */
    fun remindIn(p: PastReminder, minutes: Int) = write {
        val now = System.currentTimeMillis()
        val r = store.add(now + minutes * 60_000L, p.text, opens = p.opens)
        ReminderScheduler.schedule(app, r)
        handled(p)
        val label = TimeFormats.whenLabel(r.at, now, ZoneId.systemDefault(), config[Keys.CLOCK_24H])
        say("Reminder set for $label: ${p.text}", p.opens)
    }

    /**
     * Sets [p] again as a new reminder: [text] at [due], as the sheet chose them, and marks it
     * handled. Blank text sets nothing. Without notifications, or exact alarms, it says so, as [add] does.
     */
    fun remindAgain(p: PastReminder, due: ReminderPhrase.When, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        write {
            ReminderScheduler.schedule(app, store.add(due.at, t, due.rule, due.time, p.opens))
            handled(p)
            ReminderScheduler.offNotice(app)?.let { say(it) }
        }
    }

    private fun handled(p: PastReminder) {
        store.handlePast(p.id)
        runCatching { Notifier.cancelReminder(app, p.reminder) }
    }

    /** Removes [p] from the history, with Undo. */
    fun removePast(p: PastReminder) {
        scope.launch {
            val gone = withContext(writes) { saving(NOT_REMOVED) { store.removePast(p.id) } } ?: return@launch
            say("Removed from history: ${gone.text}", gone.opens, undo = { write { store.putBack(listOf(gone)) } })
        }
    }

    /** Removes the whole history, with one Undo that puts it all back. */
    fun clearPast() {
        scope.launch {
            val gone = withContext(writes) { saving(NOT_REMOVED) { store.clearPast() } }
            if (gone.isNullOrEmpty()) return@launch
            say(
                "Cleared ${gone.size} past reminder${if (gone.size == 1) "" else "s"}",
                undo = { write { store.putBack(gone) } },
            )
        }
    }

    private companion object {
        /** What a write that can't be stored says, over the reason. */
        const val NOT_SAVED = "Couldn't save the reminder"
        const val NOT_DELETED = "Couldn't delete the reminder"
        const val NOT_REMOVED = "Couldn't change the history"
    }
}
