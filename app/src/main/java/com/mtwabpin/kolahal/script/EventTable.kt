// LAST_UPDATED: [2026-12-25 Fri 02:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.status.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * The `@on` events that cost nothing until a plugin uses them: [EventWatch] listens for one only while a plugin
 * that is on names it. The older events ([ScriptMeta.EVENTS]) have their receivers in [TriggerDispatcher].
 *
 * One row for each event says what it needs, what to register and what `event` holds. A new event is a row here, and:
 * - its words in [ApiDocs] (`onEvent` and the fields of `event`) and in [ScriptAccess.NOT_PRIVATE],
 * - its icon (`PILL_ICONS`, in ui/),
 * - its name in tools/rules.mjs of kolahal-scripts, which the website copies,
 * - its row in the tables of the site's scripting/overview.md, api.mdx and of assets/skill/scripts.md.
 * EventTableTest and SiteScriptCheckTest check them.
 */
internal object EventTable {
    /** The Kolahal these events came in: a plugin that uses one needs `@requires` with it. */
    const val SINCE = "1.17.0"

    const val TODO = "todo"
    const val REMINDER = "reminder"

    /** Do Not Disturb. Not `dnd`: that is the `@uses` item, and a plugin's switches go by one name each. */
    const val DND = "do-not-disturb"
    const val RINGER = "ringer"

    /** Android says that the battery is low before it says at which level: looked at right away, that is the one before. */
    private const val BATTERY_SETTLES_MS = 1_000L

    class Row(
        val name: String,
        /** When it happens, after "Runs when": the plugin's sheet says it. */
        val happens: String,
        /** The `@uses` item without which it runs nothing, as it tells about your data. */
        val uses: String? = null,
        /** How Kolahal hears of it. Null for what happens in Kolahal, which tells [TriggerDispatcher] itself. */
        val follow: Follow? = null,
        /** What `event` holds besides its name, with made-up values. */
        val sample: () -> Map<String, Any?> = { emptyMap() },
    )

    class Follow(
        /** The field of [now] that says how the thing is: only a change of it is an event. Null: each time is one. */
        val state: String?,
        /** Listens, calls `heard` each time something may have changed, and returns what ends it. */
        val listen: (context: Context, heard: (Intent?) -> Unit) -> (() -> Unit),
        /** What `event` holds for how the thing is now, null when Android doesn't say. With the broadcast that told of it, if one did. */
        val now: (context: Context, heard: Intent?) -> Map<String, Any?>?,
    )

    val ROWS: List<Row> = listOf(
        Row(
            "battery", "the battery gets low or is fine again",
            follow = Follow("low", broadcasts(Intent.ACTION_BATTERY_LOW, Intent.ACTION_BATTERY_OKAY, after = BATTERY_SETTLES_MS), ::battery),
            sample = { mapOf("low" to true, "level" to 15) },
        ),
        Row(
            "screen-off", "the screen goes off",
            follow = Follow(null, broadcasts(Intent.ACTION_SCREEN_OFF)) { _, _ -> emptyMap() },
        ),
        Row(
            DND, "Do Not Disturb goes on or off",
            follow = Follow("on", broadcasts(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)) { context, _ ->
                dndOn(context)?.let { mapOf("on" to it) }
            },
            sample = { mapOf("on" to true) },
        ),
        Row(
            RINGER, "the ringer changes to normal, vibrate or silent",
            follow = Follow("mode", broadcasts(AudioManager.RINGER_MODE_CHANGED_ACTION)) { context, _ ->
                ringerWord(context.getSystemService(AudioManager::class.java).ringerMode)?.let { mapOf("mode" to it) }
            },
            sample = { mapOf("mode" to "vibrate") },
        ),
        Row(
            "power-saver", "power saving goes on or off",
            follow = Follow("on", broadcasts(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) { context, _ ->
                mapOf("on" to context.getSystemService(PowerManager::class.java).isPowerSaveMode)
            },
            sample = { mapOf("on" to true) },
        ),
        Row(
            "airplane", "airplane mode goes on or off",
            // Some phones send this one from the system's UI, not from the system's own uid, so it must be exported to
            // come. Only the system can send it: it is a protected broadcast.
            follow = Follow("on", broadcasts(Intent.ACTION_AIRPLANE_MODE_CHANGED, flags = ContextCompat.RECEIVER_EXPORTED)) { context, _ ->
                mapOf("on" to (Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0))
            },
            sample = { mapOf("on" to true) },
        ),
        Row(
            "theme", "the phone's dark theme goes on or off",
            follow = Follow("dark", ::configuration) { context, _ -> dark(context.resources.configuration.uiMode)?.let { mapOf("dark" to it) } },
            sample = { mapOf("dark" to true) },
        ),
        Row(
            "alarm", "the time of the next alarm changes",
            follow = Follow("at", ::nextAlarm) { context, _ ->
                mapOf("at" to context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let { it.triggerTime / 1000 })
            },
            sample = { mapOf("at" to seconds(LocalDate.now().plusDays(1), 7)) },
        ),
        Row(
            TODO, "a todo is done",
            uses = HostData.TODOS,
            sample = { todoRow(Todo(12, "Call the plumber", done = true, dueDay = LocalDate.now(), tags = listOf("home"))) },
        ),
        Row(
            REMINDER, "a reminder is due",
            uses = HostData.REMINDERS,
            sample = { reminderRow(Reminder(7, System.currentTimeMillis(), "Take a break")) },
        ),
    )

    val NAMES: List<String> = ROWS.map { it.name }

    fun row(event: String): Row? = ROWS.firstOrNull { it.name == event }

    /** What [EventWatch] follows, by event, on this phone. */
    fun sources(context: Context): Map<String, EventWatch.Source> = ROWS.mapNotNull { row ->
        row.follow?.let { f ->
            row.name to EventWatch.Source(f.state, { heard -> f.listen(context, heard) }, { heard -> f.now(context, heard) })
        }
    }.toMap()

    // ---- how each is heard ----------------------------------------------------------------------

    /** Listens for the broadcasts [actions], which only the system sends, and tells of each [after] so many milliseconds. */
    private fun broadcasts(
        vararg actions: String,
        flags: Int = ContextCompat.RECEIVER_NOT_EXPORTED,
        after: Long = 0,
    ): (Context, (Intent?) -> Unit) -> (() -> Unit) = { context, heard ->
        val later = Handler(Looper.getMainLooper())
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (after == 0L) heard(intent) else later.postDelayed({ heard(intent) }, after)
            }
        }
        val filter = IntentFilter()
        for (action in actions) filter.addAction(action)
        ContextCompat.registerReceiver(context, receiver, filter, flags)
        val stop: () -> Unit = {
            context.unregisterReceiver(receiver)
            later.removeCallbacksAndMessages(null)
        }
        stop
    }

    /** Each change of the phone's configuration, the dark theme among them. Not its broadcast: that may come before the app has the change. */
    private fun configuration(context: Context, heard: (Intent?) -> Unit): () -> Unit {
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = heard(null)

            override fun onTrimMemory(level: Int) = Unit

            @Deprecated("Called on old Android versions only", ReplaceWith("onTrimMemory"))
            override fun onLowMemory() = Unit
        }
        context.registerComponentCallbacks(callbacks)
        return { context.unregisterComponentCallbacks(callbacks) }
    }

    /** [DeviceStatus] follows the next alarm for the header anyway, so nothing more is registered. */
    private fun nextAlarm(context: Context, heard: (Intent?) -> Unit): () -> Unit {
        val job = CoroutineScope(Dispatchers.Default).launch {
            DeviceStatus.get(context).status.map { it.nextAlarm }.distinctUntilChanged().collect { heard(null) }
        }
        return { job.cancel() }
    }

    // ---- how each is now ------------------------------------------------------------------------

    /**
     * Whether Android calls the battery low (15% on most phones; fine again some percent higher), and its level.
     * A broadcast says itself whether it is low: the battery's own state, with the level, follows a moment later
     * ([BATTERY_SETTLES_MS]).
     */
    private fun battery(context: Context, heard: Intent?): Map<String, Any?>? {
        val state = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val low = when (heard?.action) {
            Intent.ACTION_BATTERY_LOW -> true
            Intent.ACTION_BATTERY_OKAY -> false
            else -> state?.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false) ?: return null
        }
        val level = state?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = state?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return mapOf("low" to low, "level" to if (level >= 0 && scale > 0) level * 100 / scale else null)
    }

    /** Whether Do Not Disturb is on, whatever it lets through. Null when Android doesn't say. */
    fun dndOn(context: Context): Boolean? =
        dndOn(context.getSystemService(NotificationManager::class.java).currentInterruptionFilter)

    /** The same for Android's [filter]. */
    internal fun dndOn(filter: Int): Boolean? = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> null
        NotificationManager.INTERRUPTION_FILTER_ALL -> false
        else -> true
    }

    /** The ringer's mode in the words of the `ring` command. */
    internal fun ringerWord(mode: Int): String? = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> "normal"
        AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
        AudioManager.RINGER_MODE_SILENT -> "silent"
        else -> null
    }

    /** Whether [uiMode] is the dark theme's. */
    internal fun dark(uiMode: Int): Boolean? = when (uiMode and Configuration.UI_MODE_NIGHT_MASK) {
        Configuration.UI_MODE_NIGHT_YES -> true
        Configuration.UI_MODE_NIGHT_NO -> false
        else -> null
    }

    private fun seconds(day: LocalDate, hour: Int): Long = day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
}
