// LAST_UPDATED: [2026-12-17 Thu 11:53]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.Repeat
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

    /** Changes [r] to [text] at [due]. Blank text changes nothing. */
    fun edit(r: Reminder, due: ReminderPhrase.When, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        write {
            val now = store.edit(r.id, due.at, t, due.rule, due.time) ?: return@write
            ReminderScheduler.schedule(app, now)
        }
    }

    /**
     * Moves [r] [minutes] later: from its time, or from now when that has passed. One that repeats
     * keeps its own times: this time moves, as a reminder of its own, and the next one stays as it was.
     */
    fun snooze(r: Reminder, minutes: Int) = write {
        val now = System.currentTimeMillis()
        val at = maxOf(r.at, now) + minutes * 60_000L
        val rule = r.repeat
        if (rule == null) {
            store.edit(r.id, at, r.text, null, null)?.let { ReminderScheduler.schedule(app, it) }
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

    /** Deletes [r] and its alarm, as `remind rm` does, with Undo. */
    fun cancel(r: Reminder) {
        scope.launch {
            val gone = withContext(writes) {
                runCatching {
                    ReminderScheduler.cancel(app, r.id)
                    store.byId(r.id)?.also { store.remove(it.id) }
                }.getOrNull()
            } ?: return@launch
            host.notice("Deleted reminder: ${gone.text}", undo = {
                write {
                    store.restore(gone)
                    ReminderScheduler.schedule(app, gone)
                }
            })
        }
    }
}
