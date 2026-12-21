// LAST_UPDATED: [2026-12-21 Mon 14:00]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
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
 */
class ReminderActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the screen needs from the view model. */
    fun interface Host {
        /** Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log. */
        fun notice(text: String, undo: (() -> Unit)?)
    }

    private val app = context.applicationContext
    private val store = ReminderStore.get(app)
    private val todos = TodoStore.get(app)
    private val config = Config.get(app)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun write(block: () -> Unit) {
        scope.launch(writes) { runCatching { block() } }
    }

    /**
     * Sets the reminder [read] says, as `remind` does. Without notifications it says so: the
     * reminder then shows only in the log.
     */
    fun add(read: ReminderPhrase.Good) = write {
        val r = store.add(read.due.at, read.text, read.due.rule, read.due.time)
        ReminderScheduler.schedule(app, r)
        if (!Notifier.canPost(app, Notifier.CHANNEL_REMINDERS)) {
            host.notice("Notifications are off\nThe reminder will only appear in the log", undo = null)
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
     * One that went off meanwhile says so ([gone]).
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
            ReminderScheduler.schedule(app, store.add(at, r.text))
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
        host.notice("Snoozed until $label: ${r.text}", undo = null)
    }

    /**
     * What Save and Snooze say when [r] is no longer set: it went off while its sheet was open, or
     * between a swipe and its write, and is under Past; or it was deleted.
     */
    private fun gone(r: Reminder) {
        val past = runCatching { store.past().any { it.reminder == r.id } }.getOrDefault(false)
        host.notice(if (past) "Reminder already went off\nIt is under Past" else "Reminder was deleted", undo = null)
    }

    /** Deletes [r] and its alarm, as `remind rm` does, with Undo. */
    fun cancel(r: Reminder) {
        scope.launch {
            val gone = withContext(writes) {
                runCatching {
                    ReminderScheduler.cancel(app, r.id)
                    store.byId(r.id)?.also { store.remove(it.id) }?.let { it to todos.release(it.id) }
                }.getOrNull()
            } ?: return@launch
            val (was, todo) = gone
            host.notice("Deleted reminder: ${was.text}", undo = {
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
        val r = store.add(now + minutes * 60_000L, p.text)
        ReminderScheduler.schedule(app, r)
        handled(p)
        val label = TimeFormats.whenLabel(r.at, now, ZoneId.systemDefault(), config[Keys.CLOCK_24H])
        host.notice("Reminder set for $label: ${p.text}", undo = null)
    }

    /**
     * Sets [p] again as a new reminder: [text] at [due], as the sheet chose them, and marks it
     * handled. Blank text sets nothing.
     */
    fun remindAgain(p: PastReminder, due: ReminderPhrase.When, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        write {
            ReminderScheduler.schedule(app, store.add(due.at, t, due.rule, due.time))
            handled(p)
            if (!Notifier.canPost(app, Notifier.CHANNEL_REMINDERS)) {
                host.notice("Notifications are off\nThe reminder will only appear in the log", undo = null)
            }
        }
    }

    private fun handled(p: PastReminder) {
        store.handlePast(p.id)
        runCatching { Notifier.cancelReminder(app, p.reminder) }
    }

    /** Removes [p] from the history, with Undo. */
    fun removePast(p: PastReminder) {
        scope.launch {
            val gone = withContext(writes) { runCatching { store.removePast(p.id) }.getOrNull() } ?: return@launch
            host.notice("Removed from history: ${gone.text}", undo = { write { store.putBack(listOf(gone)) } })
        }
    }

    /** Removes the whole history, with one Undo that puts it all back. */
    fun clearPast() {
        scope.launch {
            val gone = withContext(writes) { runCatching { store.clearPast() }.getOrNull() }
            if (gone.isNullOrEmpty()) return@launch
            host.notice(
                "Cleared ${gone.size} past reminder${if (gone.size == 1) "" else "s"}",
                undo = { write { store.putBack(gone) } },
            )
        }
    }
}
