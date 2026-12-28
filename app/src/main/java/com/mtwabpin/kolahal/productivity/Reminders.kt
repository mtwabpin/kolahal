// LAST_UPDATED: [2026-12-28 Mon 18:20]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.RunOnce
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.script.EventCauses
import com.mtwabpin.kolahal.script.TriggerDispatcher
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Schedules `remind` alarms with AlarmManager. They are exact when allowed, otherwise inexact (allowed while idle). */
object ReminderScheduler {
    const val EXTRA_ID = "reminder_id"

    /** On Android 12+, exact alarms need SCHEDULE_EXACT_ALARM, and the user may have turned it off. */
    fun canBeExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)
            .canScheduleExactAlarms()

    /**
     * What a reminder set by touch (the Reminders page, a todo's Remind me) says when it can't come as
     * it should, or null: notifications are off, so it shows only in the log; else exact alarms are
     * off ([canBeExact]), so it may come late. `remind` says each, with a tap to allow it.
     */
    fun offNotice(context: Context): String? = when {
        !Notifier.canPost(context, Notifier.CHANNEL_REMINDERS) -> "Notifications are off\nThe reminder will only appear in the log"
        !canBeExact(context) -> "Exact alarms are off\nThe reminder may be up to an hour late"
        else -> null
    }

    /**
     * Sets an alarm for [at] that also goes off while the phone is idle. Reminders and scripts' daily
     * times use it.
     * - It is exact when Kolahal may set exact alarms ([canBeExact]). Otherwise it is inexact.
     * - If Android refuses the exact one after all, the inexact one is set instead.
     * - What the inexact one throws (Android refuses an app's 500th alarm) is the caller's to handle.
     */
    fun setAlarm(context: Context, at: Long, pi: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (canBeExact(context)) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun pending(
        context: Context,
        id: Long,
        flags: Int = PendingIntent.FLAG_UPDATE_CURRENT
    ): PendingIntent? =
        PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_ID, id)
                .setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or flags,
        )

    fun schedule(context: Context, r: Reminder) {
        val pi = pending(context, r.id) ?: return
        // If the time passed while the phone was off, the alarm fires right away.
        val at = r.at.coerceAtLeast(System.currentTimeMillis() + 1_000)
        // Android refuses an app's 500th alarm. A failure here must not stop the other alarms.
        runCatching { setAlarm(context, at, pi) }
    }

    fun cancel(context: Context, id: Long) {
        val pi = pending(context, id, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }

    /**
     * Sets the alarms again on app start, boot and restore, because alarms don't survive a reboot or a
     * force stop.
     * - Only the earliest [MAX_ALARMS] reminders get an alarm. Each fired alarm makes room for the next.
     * - If the time zone changed while Kolahal wasn't running, nothing saw the change. So this first
     *   moves the repeating reminders, and the todos' reminders, to the new zone.
     * - The same for a clock that was set back meanwhile ([followClock]).
     */
    fun rescheduleAll(context: Context) {
        if (zoneChanged(context)) {
            moveToZone(context)
            todosToZone(context)
        }
        moveAfterClockBack(context)
        ReminderStore.get(context).all().sortedBy { it.at }.take(MAX_ALARMS)
            .forEach { schedule(context, it) }
    }

    /**
     * After a backup is restored, before [rescheduleAll]: a reminder whose time passed before [now]
     * doesn't go off at once. One that fires once goes to Past at its own time, not handled, with
     * no notification; one that repeats moves to its next time after [now]. One whose repeat rule
     * can't be read goes to Past, as it would when it went off.
     *
     * First the todos let go of reminders the backup doesn't have ([TodoStore.forgetGoneReminders]).
     * Last, the reminders still to come move to this phone's time zone, as [followZone] moves them:
     * the backup may be from another one, and it doesn't say which.
     */
    fun passRestored(context: Context, now: Long = System.currentTimeMillis()) {
        TodoStore.get(context).forgetGoneReminders()
        EventCauses.forgetReminders(context)
        forgetWentOff(context) { true }
        val store = ReminderStore.get(context)
        val zone = ZoneId.systemDefault()
        val after = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        for (r in store.all()) {
            if (r.at > now) continue
            val time = timeOf(r, Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime())
            val next = r.repeat?.let { rule ->
                runCatching { Repeat.next(rule, time, after).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            }
            // A reminder set before 0.4.12 keeps the time it was set for, as when it goes off.
            if (next == null) store.moveToPast(r, at = r.at)
            else store.setAt(r.id, next, if (r.time == null) time.toString() else null)
        }
        moveToZone(context)
        todosToZone(context)
    }

    /** Well below Android's limit of 500 alarms per app. */
    const val MAX_ALARMS = 400

    /**
     * Returns the time of day a repeating reminder fires at: the time the user asked for. If there is
     * none (set before 0.4.12, or unreadable), returns the time it fired at, [fired].
     */
    fun timeOf(r: Reminder, fired: LocalDateTime): LocalTime =
        r.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: fired.toLocalTime()

    /**
     * Call on a new time zone. Each future repeating reminder moves to its requested time in the new
     * zone (a 9:00 reminder set in Delhi fires at 9:00 in London). A reminder that is already due, has
     * no saved time, or is at its time in the new zone too, stays as it is. A todo's reminder moves to the todo's due time in the new
     * zone, as its chip shows it ([TodoStore.resyncReminders]).
     */
    fun followZone(context: Context) {
        zoneChanged(context)
        todosToZone(context)
        if (moveToZone(context)) rescheduleAll(context)
    }

    /**
     * Call when the clock was set. A repeating reminder that went off while the clock was ahead has its next time from
     * there, maybe a year away: it goes back to the next of its times by the clock as it is now ([WentOff]). One that
     * went off a moment ago, before the clock was set back a few minutes, doesn't go off again at once.
     */
    fun followClock(context: Context) {
        if (moveAfterClockBack(context)) rescheduleAll(context)
    }

    /** Moves reminders like [followClock], but doesn't set the alarms. Returns true when one moved. */
    private fun moveAfterClockBack(context: Context): Boolean {
        val store = ReminderStore.get(context)
        val prefs = Stores.REMINDERS.open(context)
        val zone = ZoneId.systemDefault()
        val now = clocks(context)
        val all = store.all()
        var moved = false
        for (r in all) {
            val went = WentOff.read(prefs.getString("$WENT${r.id}", null)) ?: continue
            // An unreadable rule leaves the reminder as it is.
            val back = runCatching { WentOff.afterClockBack(r, went, now, zone) }.getOrNull() ?: continue
            if (back.at != r.at) {
                store.setAt(r.id, back.at)
                moved = true
            }
            if (back.went != went) prefs.edit { putString("$WENT${r.id}", back.went.write()) }
        }
        val ids = all.mapTo(HashSet()) { it.id }
        forgetWentOff(context) { it !in ids }
        return moved
    }

    /** Before a repeating reminder's id: when it last went off ([WentOff]). */
    internal const val WENT = "went:"

    /** What the phone says of the time now. */
    internal fun clocks(context: Context): Clocks = Clocks(
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull(),
    )

    /** Notes that [r], which repeats, went off now for its time ([Reminder.at]). */
    fun noteWentOff(context: Context, r: Reminder) {
        Stores.REMINDERS.open(context).edit { putString("$WENT${r.id}", WentOff(r.at, clocks(context)).write()) }
    }

    /** Drops what [noteWentOff] kept of the reminders whose id is [gone]. */
    private fun forgetWentOff(context: Context, gone: (Long) -> Boolean) {
        val prefs = Stores.REMINDERS.open(context)
        val keys = prefs.all.keys.filter { key -> key.startsWith(WENT) && key.removePrefix(WENT).toLongOrNull()?.let(gone) != false }
        if (keys.isNotEmpty()) prefs.edit { keys.forEach { remove(it) } }
    }

    /** Moves the todos' reminders to the phone's zone. A failure must not stop the other reminders. */
    private fun todosToZone(context: Context) {
        runCatching { TodoStore.get(context).resyncReminders() }
    }

    /** The zone the reminders were last moved to. It is the phone's zone, unless that changed while Kolahal wasn't running. */
    internal const val KEY_ZONE = "zone"

    /** True when the phone's zone differs from the reminders' zone. In both cases, it saves the phone's zone as theirs. */
    private fun zoneChanged(context: Context): Boolean {
        val prefs = Stores.REMINDERS.open(context)
        val now = ZoneId.systemDefault().id
        val was = prefs.getString(KEY_ZONE, null)
        if (was == now) return false
        prefs.edit { putString(KEY_ZONE, now) }
        // The first time, there is nothing to compare with.
        return was != null
    }

    /** Moves reminders like [followZone], but doesn't set the alarms. Returns true when one moved. */
    private fun moveToZone(context: Context): Boolean {
        val store = ReminderStore.get(context)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var moved = false
        for ((id, at, _, repeat, repeatTime) in store.all()) {
            val rule = repeat ?: continue
            val time = repeatTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: continue
            if (at <= now) continue
            // At its time here already. Its next time may be one further on, as after a snooze.
            if (Instant.ofEpochMilli(at).atZone(zone).toLocalTime() == time) continue
            val next = runCatching { inZone(rule, time, at, now, zone) }.getOrNull() ?: continue
            if (next == at) continue
            store.setAt(id, next)
            moved = true
        }
        return moved
    }

    /**
     * When a reminder that repeats by [rule] at [time], and was to go off at [at], goes off in [zone]: the next of its
     * days after [now]. One that was to start on a later day than its next (a plugin's `reminders.add` can say so)
     * keeps that day. All moments are in milliseconds.
     *
     * The zone it was set in isn't kept, but [at] was [time] o'clock there. That gives how far it was from UTC, but
     * for a whole day: -11 and +13 hours read the same. It is taken as -10:59 to +13:00, which has nearly everybody.
     */
    internal fun inZone(rule: String, time: LocalTime, at: Long, now: Long, zone: ZoneId): Long {
        val utc = Instant.ofEpochMilli(at).atOffset(ZoneOffset.UTC).toLocalTime()
        val day = 24 * 60
        val ahead = Math.floorMod(Duration.between(utc, time).toMinutes().toInt() + 11 * 60 - 1, day) - 11 * 60 + 1
        val old = ZoneOffset.ofTotalSeconds(ahead * 60)
        val first = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), old)
        val startsLater = Repeat.next(rule, time, LocalDateTime.ofInstant(Instant.ofEpochMilli(now), old)).isBefore(first)
        val here = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val after = if (startsLater) maxOf(here, first.minusNanos(1)) else here
        return Repeat.next(rule, time, after).atZone(zone).toInstant().toEpochMilli()
    }
}

/**
 * A reminder that was canceled, for Undo: the [reminder] as it was, and the [todo] whose Remind me it was, or null.
 * `remind rm` and the Reminders window both cancel with it.
 */
class CanceledReminder private constructor(val reminder: Reminder, private val todo: Long?) {
    /**
     * Sets the reminder again as it was, its id, its repeat and its alarm too, and gives it back to its todo
     * ([TodoStore.reclaim]). One whose time passed meanwhile goes off at once.
     */
    fun putBack(context: Context) {
        ReminderStore.get(context).restore(reminder)
        ReminderScheduler.schedule(context, reminder)
        todo?.let { TodoStore.get(context).reclaim(it, reminder.id) }
    }

    companion object {
        /**
         * Cancels reminder [id] and its alarm. A todo's leaves its care ([TodoStore.release]): the todo's next change
         * must not make it again. Null when there is no such reminder: it went off, or was canceled.
         */
        fun cancel(context: Context, id: Long): CanceledReminder? {
            val store = ReminderStore.get(context)
            // The alarm goes after the row: a reminder that can't be deleted still goes off.
            val was = store.byId(id)?.also { store.remove(id) }
            ReminderScheduler.cancel(context, id)
            return was?.let { CanceledReminder(it, TodoStore.get(context).release(id)) }
        }
    }
}

/**
 * Fires one reminder: a notification and a log line. Then one that fires once moves to the history
 * ([ReminderStore.moveToPast]), kept under Past until it is deleted; one that repeats is set for its
 * next time and isn't kept. One whose repeat rule can't be read fires this once and is kept, as
 * one that fires once.
 * - The notification comes before the writes, and a write that fails (the disk is full) is logged,
 *   not thrown: on this bare thread it would end home's process. A one-time reminder that can't
 *   move to Past is deleted, so the next start doesn't set it off again; one that repeats is left
 *   as it is.
 * - One that can't be read just then is logged, not taken for one that was canceled: it goes off at the next start.
 * - One whose time is still ahead doesn't fire: its alarm is set again. As Android starts Kolahal for
 *   a reminder, the start sets every alarm too ([StartScheduling]), and with a list read just before
 *   this one moved to its next time it can set the alarm for the time that just fired.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, -1)
        if (id < 0) return
        val result = goAsync()
        Thread {
            try {
                val store = ReminderStore.get(context)
                val r = try {
                    store.byId(id)
                } catch (e: Exception) {
                    // Not canceled: it is still stored, so the next start sets it off ([ReminderScheduler.rescheduleAll]).
                    Quietly.report(context, "Reading a reminder that was due", e)
                    return@Thread
                } ?: return@Thread // canceled meanwhile
                if (r.at > System.currentTimeMillis() + EARLY_MS) {
                    ReminderScheduler.schedule(context, r)
                    return@Thread
                }
                val rule = r.repeat
                // One made from a log line opens what the line opened.
                val opens = r.opens?.takeIf(ReminderTarget::opens)
                // The line repeats somebody's words, so it stays out of backups as theirs does.
                val personal = ReminderTarget.mark(r.opens)
                val zone = ZoneId.systemDefault()
                val fired = Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime()
                val time = ReminderScheduler.timeOf(r, fired)
                // Next time: the requested time on the next matching day. If the phone was off for days,
                // it skips to the next day in the future.
                val next = rule?.let {
                    // An unreadable rule fires only this once. An exception here would crash the app at every start.
                    runCatching {
                        Repeat.next(it, time, maxOf(fired, LocalDateTime.now(zone))).atZone(zone)
                            .toInstant().toEpochMilli()
                    }.getOrNull()
                }
                Notifier.postReminder(context, id, r.text, opens, keeps = r.opens)
                // Before it leaves the reminders: the note about it may go then.
                val chain = runCatching { EventCauses.ofReminder(context, id) }.getOrDefault(emptySet())
                runCatching {
                    if (next == null) {
                        store.moveToPast(r)
                        if (rule != null) LogRepository.get(context).add(
                            LogKind.ERROR,
                            "Reminder '${r.text}' won't repeat\nIts repeat rule is invalid",
                            ctx = LogContext(personal),
                        )
                    } else {
                        // A reminder set before 0.4.12 keeps the time it fired at from now on, as if the user asked for it.
                        store.setAt(id, next, if (r.time == null) time.toString() else null)
                        ReminderScheduler.schedule(context, r.copy(at = next))
                        // For a clock that turns out to be ahead ([ReminderScheduler.followClock]).
                        ReminderScheduler.noteWentOff(context, r)
                    }
                    // If there are more reminders than alarms, the next waiting reminder gets its alarm now.
                    if (store.all().size >= ReminderScheduler.MAX_ALARMS) ReminderScheduler.rescheduleAll(
                        context
                    )
                }.onFailure { e ->
                    if (next == null) runCatching { store.remove(id) }
                    Quietly.report(context, "Saving a reminder that went off", e)
                }
                LogRepository.get(context).add(
                    LogKind.SCRIPT, "Reminder: ${r.text}", "remind",
                    // A tap opens what the reminder was made from ([ReminderTarget]), else puts a 10-minute snooze command in the prompt.
                    LogContext.of(
                        LogContext.COMMAND to "remind 10m ${r.text}".takeIf { opens == null },
                        LogContext.COPY to r.text,
                    ) + opens?.values.orEmpty() + personal,
                )
                // For `@on reminder`. Last, as it waits until the runs are queued, if a plugin has any.
                runCatching { TriggerDispatcher.get(context).reminderDue(r, chain) }
            } finally {
                result.finish()
            }
        }.start()
    }

    private companion object {
        /** How far ahead a reminder's time may be when it fires, in milliseconds: a clock set back a little. */
        const val EARLY_MS = 2_000L
    }
}

/**
 * Handles the reminder notification's buttons:
 * - Snooze sets a one-time reminder [EXTRA_MINUTES] from now. A repeating reminder also keeps its own times.
 * - Done removes the notification. Snooze does once its reminder is stored: when it can't be (the
 *   storage is full), the notification stays and the log says why.
 * - Both mark the reminder handled in the history ([ReminderStore.markHandled]); one that repeats has
 *   none there. A notification swiped away, or never touched, leaves it not handled.
 */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, -1)
        val text = intent.getStringExtra(EXTRA_TEXT) ?: return
        val snooze = intent.action == ACTION_SNOOZE
        if (!snooze && intent.action != ACTION_DONE) return
        if (!snooze) Notifier.cancelReminder(context, id)
        val minutes = intent.getIntExtra(EXTRA_MINUTES, 10)
        val result = goAsync()
        Thread {
            try {
                val store = ReminderStore.get(context)
                if (!snooze) {
                    if (id >= 0) store.markHandled(id)
                    return@Thread
                }
                val opens = ReminderTarget.read(intent.getStringExtra(EXTRA_OPENS))
                val r = store.add(System.currentTimeMillis() + minutes * 60_000L, text, opens = opens)
                ReminderScheduler.schedule(context, r)
                Notifier.cancelReminder(context, id)
                if (id >= 0) runCatching { store.markHandled(id) }
                LogRepository.get(context).add(
                    LogKind.SCRIPT,
                    "Snoozed for ${TimeSpec.formatDuration(minutes * 60L)}: $text",
                    "remind",
                    LogContext.of(LogContext.REMINDER to r.id.toString(), LogContext.COPY to text) + ReminderTarget.mark(opens),
                )
            } catch (e: Exception) {
                // On this bare thread it would end home's process.
                Quietly.report(context, if (snooze) "Snoozing a reminder" else "Marking a reminder done", e)
            } finally {
                result.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_SNOOZE = "com.mtwabpin.kolahal.REMINDER_SNOOZE"
        const val ACTION_DONE = "com.mtwabpin.kolahal.REMINDER_DONE"
        const val EXTRA_TEXT = "text"
        const val EXTRA_MINUTES = "minutes"

        /** What the reminder keeps of its line ([Reminder.opens]), as JSON: a snoozed one keeps it too. */
        const val EXTRA_OPENS = "opens"
    }
}

/** Sets reminder alarms again after a reboot, an app update, or a change of the exact-alarm permission. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val result = goAsync()
                Thread {
                    try {
                        // A boot or an update starts the process, and its start asks for the same:
                        // it runs once, and this waits for it. A change of the permission comes
                        // later, and makes the alarms exact or inexact: it always runs.
                        if (intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
                            StartScheduling.again(context)
                        } else {
                            StartScheduling.once(context)
                        }
                    } finally {
                        result.finish()
                    }
                }.start()
            }
        }
    }
}

/**
 * Sets the reminders and the scripts' timers again, as a process starts. At boot and after an
 * update, home's start ([com.mtwabpin.kolahal.LauncherApp]) and [ReminderBootReceiver] both ask
 * for it in the same process: it runs once, and the second waits until it has ended ([RunOnce]).
 * Alarms and WorkManager jobs outlive a process that Android stops. A force-stop cancels the
 * alarms, and the next start sets them.
 *
 * Other changes (a reminder added, a script changed, a new time zone) call [ReminderScheduler]
 * and [com.mtwabpin.kolahal.script.ScriptScheduler] themselves, as often as they happen.
 */
internal object StartScheduling {
    private val gate = RunOnce()

    /** Once in this process. If it is running, waits until it has ended. */
    fun once(context: Context) = gate.once { schedule(context) }

    /** Again, whatever ran before. */
    fun again(context: Context) = gate.again { schedule(context) }

    /**
     * One failure doesn't stop the other, and each is logged once a day ([Quietly]). Returns false
     * when one failed, so the next caller tries again.
     */
    private fun schedule(context: Context): Boolean {
        val reminders = runCatching { ReminderScheduler.rescheduleAll(context) }
            .onFailure { Quietly.report(context, "Setting reminders again", it) }
        // Scripts' daily times are alarms too. They are exact once that is allowed.
        val scripts = runCatching { com.mtwabpin.kolahal.script.ScriptScheduler.syncAll(context) }
            .onFailure { Quietly.report(context, "Scheduling plugins", it) }
        return reminders.isSuccess && scripts.isSuccess
    }
}
