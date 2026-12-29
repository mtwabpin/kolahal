// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.notify.FollowedNotification
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The plugin that is followed: its status line shows as a notification ([FollowedNotification]).
 * - [id]: the plugin's, so a new name keeps it. [name] is its name now.
 * - [since]: when `follow` was run, in [SystemClock.elapsedRealtime] time.
 * - [asked]: its line has asked for refreshes since then.
 * - [text]: its last line, for the log when it ends.
 */
data class Followed(val id: Long, val name: String, val since: Long, val asked: Boolean, val text: String) {
    /** When `follow` was run, by the clock as it is now. */
    val sinceClock: Long get() = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - since)
}

/**
 * `follow`: keeps one plugin's status line in a notification, until it ends ([FollowRules.ended]) or you stop it.
 * - The notification follows each change of the line, once a second at most ([POST_MS]).
 * - While the screen is on, the plugin runs again when its line asks for that ([FollowRules.every]), with the same quiet run as a
 *   pinned line's ([ScriptScheduler.refreshPinned]). Home runs a pinned line itself while it shows it ([homeRuns]).
 * - Nothing here wakes the phone: there is no alarm. With the screen off, nothing runs.
 *
 * What is followed is stored ([Stores.FOLLOW]), so a stopped process goes on with it, until the phone restarts.
 */
class LineFollower private constructor(private val context: Context) {
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val power = context.getSystemService(PowerManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _followed = MutableStateFlow<Followed?>(null)

    /** The followed plugin, or null. */
    val followed: StateFlow<Followed?> = _followed.asStateFlow()

    /** Something changed that [look] should see. */
    private val signals = Channel<Unit>(Channel.CONFLATED)

    /** Counts each `follow` and `unfollow`: one that waited for a plugin's run sees by it that you meant something else meanwhile. */
    internal val wishes = AtomicInteger()

    /** Held while what is followed changes and while its notification is posted or taken away, so that none is left behind. */
    private val lock = Any()
    private var started = false

    /** When the plugin last ran for this, or home ran it; null: not yet, so it is due. */
    @Volatile
    private var lastRun: Long? = null

    /** When home last said that it runs the followed line itself ([homeRuns]). */
    @Volatile
    private var homeAt: Long? = null

    /** What the notification shows, and since when. Null: post it again. */
    private var posted: Pair<String, StatusLine>? = null
    private var postedAt = 0L

    /** Since when there is a reason to end: a plugin may clear its line, or say "Checking…", and set it again in one run. */
    private var endingSince: Long? = null

    /** Reads what was followed before the process stopped, and goes on with it. The second call does nothing. */
    fun start() {
        synchronized(lock) {
            if (started) return
            started = true
            _followed.value = read()
        }
        scope.launch {
            _followed.map { it != null }.distinctUntilChanged().collectLatest { if (it) watch() }
        }
    }

    /**
     * Follows [script], whose line is [line], in place of another. [ran]: the plugin has just run, so it isn't due yet.
     * Returns the name of the plugin that was followed until now, if another was.
     */
    fun follow(script: Script, line: StatusLine, ran: Boolean): String? = synchronized(lock) {
        start()
        val before = _followed.value
        val now = SystemClock.elapsedRealtime()
        lastRun = now.takeIf { ran }
        posted = null
        endingSince = null
        keep(Followed(script.id, script.name, now, line.refresh != null, line.text))
        post(script.name, line, now)
        signals.trySend(Unit)
        before?.takeIf { it.id != script.id }?.name
    }

    /** Stops, without a line in the log. Returns what was followed. */
    fun stop(): Followed? = synchronized(lock) {
        start()
        val f = _followed.value
        forget()
        f
    }

    /** The notification's Refresh: runs the plugin now, as when it is due. Reads the database: not on the main thread. */
    fun refreshNow() {
        start()
        val f = _followed.value ?: return
        val script = scripts.byId(f.id)?.takeIf { it.enabled } ?: return
        lastRun = SystemClock.elapsedRealtime()
        ScriptScheduler.refreshPinned(context, script)
    }

    /**
     * Home shows the pinned lines [names] and runs those that ask for it; it has just run [ran]. It says so every second
     * while they are on screen, so the followed one doesn't run twice.
     */
    fun homeRuns(names: List<String>, ran: List<String>, now: Long) {
        val name = _followed.value?.name ?: return
        if (name in names) homeAt = now
        if (name in ran) lastRun = now
    }

    /** Looks at the line now and at each change, while something is followed. */
    private suspend fun watch(): Unit = coroutineScope {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                signals.trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            launch {
                // The log's version moves for each line in the log too: only the status lines and the plugins matter here.
                combine(logs.version, ScriptRepository.changes) { _, plugins -> logs.statusVersion to plugins }
                    .distinctUntilChanged().collect { signals.trySend(Unit) }
            }
            while (true) {
                val wait = try {
                    look()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The phone's storage is full or busy, say. The notification stays as it is until the next look.
                    Quietly.report(context, "Following a plugin's line", e)
                    RETRY_MS
                }
                if (wait == null) signals.receive() else withTimeoutOrNull(wait) { signals.receive() }
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    /**
     * Ends the following, or shows the line as it is now and runs the plugin if it is due. Returns how long until the next
     * look in ms, null: at the next change.
     */
    private fun look(): Long? {
        val f = _followed.value ?: return null
        val script = scripts.byId(f.id)
        val line = script?.let { StatusLines.of(context, it.name) }
        val plugin = script?.let { FollowRules.Plugin(it.enabled, it.parsed.setsStatus) }
        return synchronized(lock) {
            // Stopped or replaced while the line was read: the change has signalled the next look.
            if (_followed.value !== f) return null
            val now = SystemClock.elapsedRealtime()
            val end = FollowRules.ended(plugin, line, f.asked, now - f.since)
            if (end != null) {
                val since = endingSince ?: now.also { endingSince = it }
                val left = SETTLE_MS - (now - since)
                if (end != FollowRules.End.TIME && left > 0) return left
                // The run that did it goes on: what it says at its end counts.
                if (end in INTERIM && now - since < RUN_MS && RunMarks.of(context).goesOn(f.id)) return SETTLE_MS
                val name = script?.name ?: f.name
                forget()
                logs.add(
                    LogKind.INFO, FollowRules.endText(end, name, line?.text ?: f.text),
                    ctx = if (script == null) LogContext.EMPTY else LogContext.of(LogContext.SCRIPT to name),
                )
                return null
            }
            endingSince = null
            if (script == null || line == null) return null
            // Its notifications were turned off in Android's settings: there is nothing to show it in.
            if (!FollowedNotification.canPost(context)) {
                forget()
                return null
            }
            keep(f.copy(name = script.name, asked = f.asked || line.refresh != null, text = line.text))
            val waits = listOfNotNull(show(script.name, line, now), refresh(script, line, now), untilLongest(f, now))
            waits.minOrNull()
        }
    }

    /** Posts [line] of the plugin [name] if the notification shows another. Returns how long to wait when one was posted just now. */
    private fun show(name: String, line: StatusLine, now: Long): Long? {
        if (posted == name to line) return null
        val left = postedAt + POST_MS - now
        if (left > 0) return left
        post(name, line, now)
        return null
    }

    private fun post(name: String, line: StatusLine, now: Long) {
        posted = name to line
        postedAt = now
        FollowedNotification.post(context, name, line)
    }

    /** Runs [script] if its line asks for refreshes and one is due. Returns how long until the next, null: not before the next change. */
    private fun refresh(script: Script, line: StatusLine, now: Long): Long? {
        val asks = line.refresh ?: return null
        if (!power.isInteractive) return null
        val every = FollowRules.every(asks, power.isPowerSaveMode)
        val left = FollowRules.wait(lastRun, every, now)
        if (left > 0) return left
        // Home shows it and runs it: this looks again soon, for when home is left.
        if (homeAt?.let { now - it < HOME_MS } == true) return HOME_MS
        lastRun = now
        ScriptScheduler.refreshPinned(context, script)
        return every * 1000L
    }

    /** With the screen off nothing waits for the end of the 8 hours: the next look comes with the screen. */
    private fun untilLongest(f: Followed, now: Long): Long? =
        if (power.isInteractive) (f.since + FollowRules.LONGEST_MS - now).coerceAtLeast(1) else null

    private fun forget() {
        keep(null)
        posted = null
        endingSince = null
        FollowedNotification.cancel(context)
    }

    private fun keep(f: Followed?) {
        if (f == _followed.value) return
        _followed.value = f
        Stores.FOLLOW.open(context).edit {
            if (f == null) clear() else {
                putLong(ID, f.id)
                putString(NAME, f.name)
                putLong(SINCE, f.since)
                putBoolean(ASKED, f.asked)
                putString(TEXT, f.text)
                putInt(BOOT, boot())
            }
        }
    }

    /** What was followed when the process stopped. After a restart of the phone, none: its notification is gone too. */
    private fun read(): Followed? {
        val prefs = Stores.FOLLOW.open(context)
        val id = prefs.getLong(ID, -1)
        if (id < 0) return null
        if (prefs.getInt(BOOT, -1) != boot()) {
            prefs.edit { clear() }
            return null
        }
        return Followed(
            id, prefs.getString(NAME, null).orEmpty(), prefs.getLong(SINCE, 0), prefs.getBoolean(ASKED, false), prefs.getString(TEXT, null).orEmpty(),
        )
    }

    /** Android's count of the phone's starts. */
    private fun boot(): Int = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(0)

    companion object : Singleton<LineFollower>(::LineFollower, mainOnly = true) {
        /** The notification changes once in this time at most. */
        internal const val POST_MS = 1000L

        /** A reason to end must hold for this long. */
        internal const val SETTLE_MS = 1000L

        /** The ends that a run may take back, and how long one is waited for: a run takes no longer. */
        private val INTERIM = setOf(FollowRules.End.CLEARED, FollowRules.End.DONE)
        private const val RUN_MS = ScriptWorker.MAX_TIMEOUT_MS + 30_000L

        /** Home says every second what it runs ([homeRuns]): after this long without a word it doesn't. */
        private const val HOME_MS = 3000L
        private const val RETRY_MS = 60_000L

        private const val ID = "id"
        private const val NAME = "name"
        private const val SINCE = "since"
        private const val ASKED = "asked"
        private const val TEXT = "text"
        private const val BOOT = "boot"
    }
}
