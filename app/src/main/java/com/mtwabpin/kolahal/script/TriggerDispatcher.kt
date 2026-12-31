// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Operation
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleEvents
import com.mtwabpin.kolahal.rules.RuleHost
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.status.NetworkKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Runs scripts subscribed with `@on <event>` when the event happens. It lives in the UI process,
 * because on Android 8+ only runtime receivers can receive charger and headset broadcasts. The
 * network callback, unlock receiver and notification listener also live here.
 *
 * Each matching, enabled script gets a one-time, non-interactive [ScriptWorker] run. Its `event`
 * global is the payload. A script whose `@on notification` names apps gets runs only for their
 * notifications: the others queue no run at all ([targets]). The same script + event fires at most once per [DEBOUNCE_MS] (for
 * notifications: once per app). So a flapping charger or a chatty app can't start a storm of runs. A charger or a network
 * that changes back within that time runs the script when it is over, so the script ends with what is true ([EventLimit]).
 * `vpn` has a settling time instead ([vpnChanges]).
 *
 * The events of [EventTable] are listened for only while a script that is on uses them ([EventWatch]): the plugins are
 * looked at once a start has read them ([scriptsRead]) and after each change of them. `todo` and `reminder` come from
 * the one place where a todo is done and a reminder is due. No event runs a script whose own event run led to it
 * ([EventCauses]).
 *
 * The rules of `when` that are on ([RuleStore]) get the events too, after the plugins. [RuleEvents] says which of them one
 * starts, and [RuleHost] runs them, in this process.
 */
class TriggerDispatcher private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val main = Handler(Looper.getMainLooper())

    /** Enabled scripts with `@on`. Reloaded when [ScriptRepository.version] changes. */
    @Volatile
    private var subscriptions: List<Subscription> = emptyList()

    /** The version [subscriptions] are of. Used under [loading] only, as is the read of them. */
    private var loadedVersion = -1L
    private val loading = Any()

    /** Which events run a script now, and which wait. Used on [scope] only. */
    private val limit = EventLimit<Told>(DEBOUNCE_MS)

    /** What a run gets: its `event`, and the plugins whose event runs led to that event ([EventCauses]). */
    private class Told(val event: Map<String, Any?>, val chain: Set<Long>)

    /** Your rules. Asked for off the main thread first: it reads their file. */
    private val rules by lazy { RuleStore.get(context) }

    /** Which rules an event starts. Used on [scope] only, but for [RuleEvents.busy]. */
    private val ruleEvents = RuleEvents(DEBOUNCE_MS, SystemClock::elapsedRealtime)

    /** Rules run here: a command may take long, and [scope] is one thread for all events. */
    private val ruleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Listens for the events of [EventTable] that a plugin or a rule uses. Used on [scope] only. */
    private val watch = EventWatch(EventTable.sources(context), post = { scope.launch { it() } }) { event, state, payload ->
        val chain = runCatching { EventCauses.of(context, event, state) }.getOrDefault(emptySet())
        deliver(event, SystemClock.elapsedRealtime(), state = state, chain = chain) { payload }
        setTimer()
    }

    @Volatile
    private var started = false

    /** The last default-network kind ("wifi", "other", "offline"), so events fire only on changes. */
    @Volatile
    private var netState: String? = null

    fun start() {
        if (started) return
        started = true
        registerPower()
        Headsets(context, main) { type, device, mic -> fire("headset", mapOf("type" to type, "device" to device, "mic" to mic)) }.register()
        registerNetwork()
        watchVpn()
        followChanges()
        // This reads its prefs from disk, so it must not run on the main thread at start-up.
        Thread { runCatching { checkBoot() } }.start()
    }

    /** Fires [event] for every subscribed script. Safe to call from any thread. */
    fun fire(event: String, payload: Map<String, Any?> = emptyMap()) {
        val now = SystemClock.elapsedRealtime()
        scope.launch {
            val part = if (event == "notification") payload["pkg"].toString() else ""
            deliver(event, now, pkg = payload["pkg"] as? String, part = part) { payload }
            setTimer()
        }
    }

    /**
     * Starts a run of every script and rule that [event], which happened at [now], is for, and returns them. On [scope] only.
     * - [payload] is asked for only when there may be one. Null: it is over already, and nothing runs.
     * - [part] and [state] are [EventLimit.happened]'s; [pkg] is a notification's app.
     * - The scripts of [chain] get none, as their own event runs led to it ([EventCauses]). A rule gets it all the same, unless
     *   a rule is in the chain ([EventCauses.A_RULE]).
     */
    private fun deliver(
        event: String,
        now: Long,
        pkg: String? = null,
        part: String = "",
        state: String? = null,
        chain: Set<Long> = emptySet(),
        payload: () -> Map<String, Any?>?,
    ): Started {
        val queued = ArrayList<Operation>()
        val said by lazy(LazyThreadSafetyMode.NONE, payload)
        runCatching { runScripts(event, now, pkg, part, state, chain, queued) { said } }
        // Whatever went wrong for the plugins, the rules get the event.
        val ran = if (EventCauses.A_RULE in chain) null else runCatching { runRules(event, now, part) { said } }.getOrNull()
        return Started(queued, ran)
    }

    /** What an event started: the runs of plugins it [queued], and the run of its [rules], if it has any. */
    private class Started(val queued: List<Operation>, val rules: Job?)

    /** [deliver] for the scripts. What is queued is added to [queued]. */
    private fun runScripts(
        event: String,
        now: Long,
        pkg: String?,
        part: String,
        state: String?,
        chain: Set<Long>,
        queued: MutableList<Operation>,
        payload: () -> Map<String, Any?>?,
    ) {
        refresh()
        // A script whose `@on notification` names other apps is not started at all.
        val targets = targets(subscriptions, event, pkg)
        if (targets.isEmpty()) return
        val data = mapOf("name" to event) + (payload() ?: return).filterValues { it != null }
            .mapValues { (_, v) -> clip(v) }
        val plugins = chain - EventCauses.A_RULE
        if (state != null) EventCauses.maker(plugins)?.let { limit.made(it, targets, event, state) }
        for (id in EventCauses.others(targets, plugins)) {
            // A VPN's off soon after its on must still run: without it the plugin would take the VPN to be on.
            if (event != "vpn" && !limit.happened(id, event, Told(data, chain), now, part, state)) continue
            // If one script's run can't be queued, the other scripts must still get the event.
            runCatching { ScriptScheduler.runForEvent(context, id, data, chain) }.getOrNull()?.let { queued += it }
        }
        limit.trim(now)
    }

    /**
     * [deliver] for the rules: they run one after the other, in the job it returns. Null: no rule is started. A rule sees the
     * whole text of a notification, which is only compared ([com.mtwabpin.kolahal.rules.RuleEvent.fits]), and goes no further.
     */
    private fun runRules(event: String, now: Long, part: String, payload: () -> Map<String, Any?>?): Job? {
        ruleEvents.happened(event)
        val waiting = rules.all().filter { RuleEvents.waitsFor(it, event) }
        if (waiting.isEmpty()) return null
        val data = payload() ?: return null
        return launchRules(ruleEvents.starts(waiting, event, data, now, LocalTime.now(), part).map { it to data })
    }

    /** Runs [start], each rule because of the event with that payload, one after the other. The phone stays awake for it, as it does for a plugin's run. */
    private fun launchRules(start: List<Pair<Rule, Map<String, Any?>>>): Job? {
        if (start.isEmpty()) return null
        val wake = runCatching {
            context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kolahal:rule").apply { acquire(AWAKE_MS) }
        }.getOrNull()
        return ruleScope.launch {
            for ((rule, data) in start) runCatching { RuleHost.here.run(context, rule, RuleEvents.said(rule, data), ruleEvents::busy) }
                .onFailure { Quietly.report(context, "Running a rule", it) }
        }.apply { invokeOnCompletion { runCatching { wake?.takeIf { it.isHeld }?.release() } } }
    }

    /**
     * A notification that shows already has other words now, and its app told of it quietly: no line in the log and no run of a
     * plugin. A rule may wait for words that it has only now ("Your driver is arriving"). [before] is the payload it had. Any thread.
     */
    fun notificationChanged(before: Map<String, Any?>, payload: Map<String, Any?>) {
        val now = SystemClock.elapsedRealtime()
        scope.launch {
            runCatching {
                val gained = rules.all().filter { RuleEvents.gained(it, before) }
                if (gained.isNotEmpty()) launchRules(
                    ruleEvents.starts(gained, "notification", payload, now, LocalTime.now(), payload["pkg"].toString()).map { it to payload }
                )
            }
        }
    }

    /** Runs [rule] now, whatever happened and also when it is off: `when run`, and Run now on the Rules page. Any thread. */
    fun runNow(rule: Rule) {
        ruleScope.launch {
            runCatching { RuleHost.here.run(context, rule, null, ruleEvents::busy) }
                .onFailure { Quietly.report(context, "Running a rule", it) }
        }
    }

    /** The todo [id] is done ([TodoStore.mark]). Safe to call from any thread, in the main process. */
    fun todoDone(id: Long, chain: Set<Long> = emptySet()) {
        todoRuns(id, chain)
    }

    /** [todoDone], for a receiver: returns once the runs are in the queue. Not on the main thread. */
    fun todoDoneNow(id: Long, chain: Set<Long>) {
        if (used(EventTable.TODO)) untilQueued(todoRuns(id, chain))
    }

    /** Whether a script or a rule that is on runs on [event]. Without one, a receiver has nothing to wait for. */
    private fun used(event: String): Boolean {
        refresh()
        return targets(subscriptions, event, null).isNotEmpty() || rules.all().any { RuleEvents.waitsFor(it, event) }
    }

    private fun todoRuns(id: Long, chain: Set<Long>): Deferred<Started> {
        val now = SystemClock.elapsedRealtime()
        return scope.async {
            deliver(EventTable.TODO, now, part = "$id", chain = chain) {
                // Opened again or deleted since: it isn't done.
                TodoStore.get(context).byId(id)?.takeIf { it.done }?.let { todoRow(it) }
            }
        }
    }

    /**
     * The reminder [r] is due, whatever set it. [r] is as it was then: one that repeats has its next time by now. Returns
     * once the runs are in the queue and the rules have run: Android may have started Kolahal for the reminder, and may stop it right after.
     * Not on the main thread. [chain]: [EventCauses.ofReminder], read before [r] left the reminders.
     */
    fun reminderDue(r: Reminder, chain: Set<Long>) {
        if (!used(EventTable.REMINDER)) return
        val now = SystemClock.elapsedRealtime()
        untilQueued(scope.async {
            deliver(EventTable.REMINDER, now, part = "${r.id}", chain = chain) { reminderRow(r) }
        })
    }

    /**
     * Waits for [runs] to be stored by WorkManager, which starts them also when this process is stopped. At most [QUEUE_MS].
     * Rules run in this process, so it waits until they have, at most [RULES_MS]: most commands take some milliseconds.
     */
    private fun untilQueued(runs: Deferred<Started>) {
        val end = SystemClock.elapsedRealtime() + QUEUE_MS
        val started = runBlocking { withTimeoutOrNull(QUEUE_MS) { runs.await() } } ?: return
        for (operation in started.queued) runCatching {
            operation.result.get((end - SystemClock.elapsedRealtime()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
        }
        started.rules?.let { runBlocking { withTimeoutOrNull(RULES_MS) { it.join() } } }
    }

    private val alarms by lazy { context.getSystemService(AlarmManager::class.java) }

    /** The time of an event that waits is up. */
    private val timer = AlarmManager.OnAlarmListener { scope.launch { runWaiting() } }

    /** When [timer] is set for. */
    private var timerAt: Long? = null

    /**
     * Sets the timer for the next event that waits. It is an alarm that wakes the phone, as the phone may sleep
     * a moment after it was plugged in: a delay in this process would stand still until the next time you use it.
     * An alarm for a listener in the process needs no permission to be exact.
     */
    private fun setTimer() {
        val at = listOfNotNull(limit.next(), ruleEvents.next()).minOrNull()
        if (at == timerAt) return
        timerAt = at
        runCatching {
            if (at == null) alarms.cancel(timer)
            else alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, "kolahal:event", timer, main)
        }
    }

    /** Runs the scripts and the rules whose event waited, if they still run on it. */
    private fun runWaiting() {
        timerAt = null
        runCatching { launchRules(ruleEvents.due(rules.all(), SystemClock.elapsedRealtime(), LocalTime.now())) }
        runCatching {
            val due = limit.due(SystemClock.elapsedRealtime())
            if (due.isNotEmpty()) refresh()
            for (w in due) if (w.id in targets(subscriptions, w.event, null)) {
                runCatching { ScriptScheduler.runForEvent(context, w.id, w.what.event, w.what.chain) }
            }
        }
        setTimer()
    }

    private fun clip(v: Any?): Any? =
        if (v is String && v.length > MAX_TEXT) v.takeWhole(MAX_TEXT) + "…" else v

    /** True when a switched-on script declares `@uses notifications`. Otherwise nothing keeps a copy of notifications for scripts. */
    fun wantsNotifications(): Boolean {
        refresh()
        return notificationReaders
    }

    @Volatile
    private var notificationReaders = false

    private fun refresh() = synchronized(loading) {
        val v = ScriptRepository.version.get()
        if (v != loadedVersion) load(ScriptRepository.get(context).all(), v)
    }

    /**
     * [all] the scripts, as they were at [version] or later. A start reads them for their timers anyway
     * ([ScriptScheduler.syncAll]), so which events to listen for costs it no read of its own.
     */
    fun scriptsRead(all: List<Script>, version: Long) = synchronized(loading) {
        if (version > loadedVersion) load(all, version)
    }

    /** Under [loading] only. */
    private fun load(all: List<Script>, version: Long) {
        val enabled = all.filter { it.enabled }
        subscriptions = enabled.map { Subscription.of(it.id, it.code, it.grants) }
            .filter { it.events.isNotEmpty() }
        notificationReaders = enabled.any { it.grants.allows("notifications") }
        loadedVersion = version
        if (started) scope.launch { followWanted() }
    }

    /** Listens for what the scripts and the rules that are on use now, and for nothing else of [EventTable]. On [scope] only. */
    private fun followWanted() = watch.follow(subscriptions.flatMapTo(HashSet<String>()) { it.events } + RuleEvents.wanted(rules.all()))

    /**
     * Follows the scripts: one that is added, changed, switched, deleted or allowed something may start or end the
     * listening for an event. Changes that come together, as those of an install, are one look. The rules likewise.
     */
    @OptIn(FlowPreview::class)
    private fun followChanges() {
        // Those a start has read by now.
        scope.launch { followWanted() }
        scope.launch {
            // 0: nothing has changed since the start, whose own read is on its way.
            ScriptRepository.changes.debounce(TOGETHER_MS).collect { if (it > 0) runCatching { refresh() } }
        }
        // The first is what they are now.
        scope.launch { rules.rules.map { RuleEvents.wanted(it) }.distinctUntilChanged().collect { followWanted() } }
    }

    /** The events of [EventTable] it listens for now. */
    internal val followed: Set<String> get() = watch.followed

    private fun registerPower() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val battery = battery()
                when (intent.action) {
                    Intent.ACTION_POWER_CONNECTED -> fire("charger", battery)
                    Intent.ACTION_POWER_DISCONNECTED -> fire("unplug", battery)
                }
            }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun battery(): Map<String, Any?> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return emptyMap()
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val plug = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "ac"
            BatteryManager.BATTERY_PLUGGED_USB -> "usb"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
            0 -> null
            else -> "other"
        }
        return mapOf(
            "level" to if (level >= 0 && scale > 0) level * 100 / scale else null,
            "plug" to plug
        )
    }

    private fun registerNetwork() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        // When Android doesn't say, as if Kolahal started under a VPN: the Wi-Fi it reports next may not be new ([netEvent]).
        netState = netKind(NetworkKind.now(context, unknown = "vpn"))
        val recheckOffline = Runnable {
            if (cm.activeNetwork == null) transition("offline")
        }
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    main.removeCallbacks(recheckOffline)
                    transition(kindOf(caps))
                }

                override fun onLost(network: Network) {
                    // A switch between networks can briefly report "lost", so confirm before firing.
                    main.removeCallbacks(recheckOffline)
                    main.postDelayed(recheckOffline, OFFLINE_CONFIRM_MS)
                }
            })
        }
    }

    /** [DeviceStatus] watches the VPNs for the header anyway, so nothing more is registered here. */
    private fun watchVpn() {
        val status = DeviceStatus.get(context).status
        scope.launch {
            vpnChanges(status.map { it.vpn }, VPN_SETTLE_MS) {
                NetworkKind.vpn(context, unknown = status.value.vpn)
            }.collect { on -> fire("vpn", mapOf("on" to on)) }
        }
    }

    private fun kindOf(caps: NetworkCapabilities?): String = netKind(NetworkKind.of(caps))

    @Synchronized
    private fun transition(kind: String) {
        val previous = netState
        netState = netAfter(previous, kind)
        when (netEvent(previous, kind)) {
            "wifi" -> fire("wifi", mapOf("network" to "wifi"))
            "offline" -> fire("offline")
            // On mobile data now, say. No event says so, but a Wi-Fi or an offline that waits isn't true any more.
            else -> if (netState != previous) scope.launch {
                limit.changed(EventLimit.NETWORK)
                ruleEvents.happened("wifi")
                setTimer()
            }
        }
    }

    /** `boot` fires on the first launcher start after each device boot. The launcher starts at boot. */
    private fun checkBoot() {
        val prefs = Stores.TRIGGERS.open(context)
        val bootId = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT).toLong()
        }.getOrNull()
        // Fallback: the boot time on the wall clock, rounded to minutes to absorb clock jitter.
        val id = bootId?.let { "count:$it" }
            ?: "time:${(System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000}"
        if (prefs.getString("boot", null) == id) return
        prefs.edit { putString("boot", id) }
        fire("boot", mapOf("uptime" to SystemClock.elapsedRealtime() / 1000))
    }

    /**
     * What runs a script: its [id], the [events] it runs on, and for a notification, the [apps] whose
     * notifications do (null: every app's, [ScriptMeta.notificationApps]).
     */
    internal class Subscription(val id: Long, val events: List<String>, val apps: Set<String>?) {
        companion object {
            /**
             * The script's subscription from its [code] and its [grants]. Events the user switched off
             * don't run the script. A notification's text only goes to scripts that declare
             * `@uses notifications` and are allowed it, and a todo and a reminder likewise ([ScriptMeta.EVENT_USES]).
             */
            fun of(id: Long, code: String, grants: ScriptAccess.Grants): Subscription {
                val parsed = ScriptMeta.parse(code)
                return Subscription(
                    id,
                    parsed.events.filter(grants::runsOn),
                    parsed.notificationApps?.toSet(),
                )
            }
        }
    }

    companion object : Singleton<TriggerDispatcher>(::TriggerDispatcher) {
        const val DEBOUNCE_MS = 30_000L
        private const val OFFLINE_CONFIRM_MS = 3_000L
        private const val VPN_SETTLE_MS = 3_000L
        private const val MAX_TEXT = 2_000
        private const val TOGETHER_MS = 300L

        /**
         * The longest a receiver waits for its runs to be queued, which takes some milliseconds. Android hands it the next
         * reminder only once it is done with this one, so reminders due together wait for each other.
         */
        private const val QUEUE_MS = 1_500L

        /** The longest that rules keep the phone awake. What takes longer goes on as the phone allows. */
        private const val AWAKE_MS = 10_000L

        /** The longest a receiver waits for rules to run. Android gives a receiver ten seconds. */
        private const val RULES_MS = 4_000L

        /** The ids of the scripts that [event] runs. A notification from [pkg] runs only those for its app ([ScriptMeta.runsFor]). */
        internal fun targets(subscriptions: List<Subscription>, event: String, pkg: String?): List<Long> =
            subscriptions.filter {
                event in it.events && (event != "notification" || ScriptMeta.runsFor(it.apps, pkg))
            }.map { it.id }

        /**
         * Each time a VPN went on (true) or off (false). [seen] says that something changed; once it has
         * been still for [settleMs], [ask] says what is true, as `device.vpn()` does. So a VPN that
         * reconnects within that time is no change, and neither is the state at the start.
         */
        @OptIn(FlowPreview::class)
        internal fun vpnChanges(seen: Flow<Boolean>, settleMs: Long, ask: () -> Boolean): Flow<Boolean> = flow {
            var was = ask()
            seen.distinctUntilChanged().debounce(settleMs).collect {
                val now = ask()
                if (now != was) {
                    was = now
                    emit(now)
                }
            }
        }

        /** What the network events tell apart of a [NetworkKind]: "wifi", "offline", "vpn" (a VPN over an unnamed connection) or "other". */
        internal fun netKind(kind: String): String = if (kind == "wifi" || kind == "offline" || kind == "vpn") kind else "other"

        /**
         * The state after [previous] when the network is now [kind]. A "vpn" doesn't say what is under
         * it, so the connection counts as unchanged: turning one on and off on Wi-Fi is no new Wi-Fi.
         */
        internal fun netAfter(previous: String?, kind: String): String? = when {
            kind != "vpn" -> kind
            previous == "offline" -> "other"
            else -> previous
        }

        /** The event of going from [previous] to [kind], or null. After a "vpn" Kolahal started under, Wi-Fi may not be new. */
        internal fun netEvent(previous: String?, kind: String): String? = when {
            kind == previous -> null
            kind == "offline" -> "offline"
            kind == "wifi" && previous != "vpn" -> "wifi"
            else -> null
        }
    }
}
