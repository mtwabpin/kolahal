// LAST_UPDATED: [2026-12-25 Fri 00:20]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sets alarms for a script's daily times (`@at`), and one for the next run it set for itself
 * ([PlannedRuns]).
 * The alarms are exact when Kolahal may set exact alarms (Alarms & reminders, as `allow alarms`
 * asks). Otherwise they can be up to an hour late. Each alarm runs what is due of the script
 * ([ScriptAlarmReceiver], [DueTimes]) and sets the alarm for the next day.
 */
object ScriptAlarms {
    const val ACTION = "com.mtwabpin.kolahal.SCRIPT_AT"
    const val EXTRA_ID = "script_id"
    const val EXTRA_TIME = "time"

    /** The alarm for a script's next run of its own ([PlannedRuns]): one for each script. */
    const val ACTION_PLANNED = "com.mtwabpin.kolahal.SCRIPT_PLANNED"

    /** The alarm of [time], or with null the one for the script's next run of its own. */
    private fun pending(context: Context, id: Long, time: String?, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ScriptAlarmReceiver::class.java)
                // One alarm per script and time. The action tells them apart, and names the alarm in dumpsys alarm.
                .setAction(if (time == null) "$ACTION_PLANNED/$id" else "$ACTION/$id/$time")
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_TIME, time)
                .setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or flags,
        )

    /**
     * Sets the alarm for [time] ("HH:mm"), whose next run is due [at] (in milliseconds). It replaces an alarm
     * already set. When [at] has passed, Android sends the alarm at once.
     */
    fun set(context: Context, id: Long, time: String, at: Long) {
        val pi = pending(context, id, time, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        // Android refuses an app's 500th alarm. A failure here must not stop the other alarms, but it is logged (once a day).
        Quietly.run(
            context,
            "Setting a plugin's daily time"
        ) { ReminderScheduler.setAlarm(context, at, pi) }
    }

    /** Sets the alarm for the script's next run of its own, [at] in milliseconds. It replaces the one already set. */
    internal fun setPlanned(context: Context, id: Long, at: Long) {
        val pi = pending(context, id, null, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        Quietly.run(
            context,
            "Setting a plugin's next run"
        ) { ReminderScheduler.setAlarm(context, at, pi) }
    }

    internal fun cancelPlanned(context: Context, id: Long) = cancelAlarm(context, id, null)

    fun cancel(context: Context, id: Long, time: String) = cancelAlarm(context, id, time)

    private fun cancelAlarm(context: Context, id: Long, time: String?) {
        val pi = pending(context, id, time, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }
}

/**
 * Handles a script's daily time. It marks the time as done and sets tomorrow's alarm, then runs the script. For a run the script
 * set for itself, [PlannedRuns.startDue] does both.
 * The run is in the foreground ([ScriptRunService]) when Android allows it (after an exact alarm).
 * Otherwise it goes in the queue like other runs.
 */
class ScriptAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ScriptAlarms.EXTRA_ID, -1L)
        val planned = intent.action.orEmpty().startsWith(ScriptAlarms.ACTION_PLANNED)
        val time = intent.getStringExtra(ScriptAlarms.EXTRA_TIME)
        if (id < 0 || (time == null && !planned)) return
        val result = goAsync()
        Thread {
            try {
                // A failure is logged, and doesn't end Kolahal.
                if (time == null) Quietly.run(context, "Starting a plugin's next run") { PlannedRuns.startDue(context, id) }
                else Quietly.run(context, "Starting a plugin's daily run") { startDaily(context, id) }
            } finally {
                result.finish()
            }
        }.start()
    }

    /**
     * Runs the script [id] for each of its daily times that is due. That is usually the alarm's own. It may be
     * none, when another alarm was first, or several, when the phone was off.
     * - A single one runs in the foreground when Android allows it ([ScriptRunService]).
     * - Several go in one queue, so they run in the order they were due.
     * - The run of an earlier day may still wait for a network: this one takes its place ([ScriptScheduler.dailyQueue]).
     */
    private fun startDaily(context: Context, id: Long) {
        val script = ScriptRepository.get(context).byId(id) ?: return
        val due = ScriptScheduler.claimDaily(context, script)
        val times = ScriptScheduler.dailyTimes(script)
        for (time in due) {
            val event = ScriptScheduler.atEvent(time, times)
            val own = ScriptScheduler.dailyQueue(id, time)
            WorkManager.getInstance(context).cancelUniqueWork(own)
            if (due.size > 1) ScriptScheduler.runScheduled(context, script, event, queue = "script-$id-daily")
            else if (!ScriptRunService.start(context, script, event)) ScriptScheduler.runScheduled(context, script, event, queue = own)
        }
    }
}

/**
 * Runs a script at its daily time, or at one it set for itself, in the foreground, for as long as the run takes.
 * In the foreground, Android lets it:
 * - do what Kolahal may only do in front (pause or resume the work profile),
 * - reach the network while the phone dozes.
 * It runs in the `:script` process, like the queue's runs. Its notification shows only if a run
 * takes more than about ten seconds.
 */
class ScriptRunService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runs = 0
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        // Do this at once: Android stops an app that starts a foreground service and doesn't go to the foreground.
        goForeground(intent?.getStringExtra(EXTRA_NAME).orEmpty())
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        if (id < 0) {
            if (runs == 0) stop()
            return START_NOT_STICKY
        }
        runs++
        // The screen may be off, so the run keeps the phone awake for as long as a run may take.
        val wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kolahal:script-at")
            .apply { acquire(ScriptWorker.MAX_TIMEOUT_MS + 15_000) }
        scope.launch {
            try {
                runCatching {
                    ScriptRun.run(
                        applicationContext,
                        workDataOf(
                            ScriptWorker.KEY_SCRIPT_ID to id,
                            ScriptWorker.KEY_SCHEDULED to true,
                            ScriptWorker.KEY_EVENT to intent?.getStringExtra(EXTRA_EVENT),
                            ScriptWorker.KEY_ARGS to intent?.getStringArrayExtra(EXTRA_ARGS).orEmpty(),
                        ),
                    )
                }
            } finally {
                if (wake.isHeld) wake.release()
                withContext(NonCancellable + Dispatchers.Main) { if (--runs == 0) stop() }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(name: String) {
        val notification = NotificationCompat.Builder(this, Notifier.CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_stat_terminal)
            .setContentTitle(if (name.isEmpty()) "Running a plugin" else "Running $name")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * Stops, unless another start is on its way. A plain stopSelf() would cancel that start too.
     * That start would then never go to the foreground, and Android would stop the app for it.
     * This happens when scripts share a daily time.
     */
    private fun stop() {
        stopSelf(lastStart)
    }

    // A short service gets about three minutes. A run never takes that long, but if one does, it stops.
    override fun onTimeout(startId: Int) = stop()

    override fun onTimeout(startId: Int, fgsType: Int) = stop()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ID = "script_id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_EVENT = "event"
        private const val EXTRA_ARGS = "args"
        private const val NOTIFICATION_ID = 7_301

        /**
         * Starts a scheduled run of [script] in the foreground, with its [event] (JSON) and [args]. Returns false when:
         * - Android won't let Kolahal start a foreground service now (from the background without an
         *   exact alarm), or
         * - the script goes online and there's no network. The queue then waits for one.
         */
        fun start(context: Context, script: Script, event: String, args: List<String> = emptyList()): Boolean {
            if (script.parsed.goesOnline && !online(context)) return false
            val intent = Intent(context, ScriptRunService::class.java)
                .putExtra(EXTRA_ID, script.id)
                .putExtra(EXTRA_NAME, script.name)
                .putExtra(EXTRA_EVENT, event)
                .putExtra(EXTRA_ARGS, args.toTypedArray())
            return runCatching { ContextCompat.startForegroundService(context, intent) }.isSuccess
        }

        private fun online(context: Context): Boolean {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
            return cm.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }
}
