// LAST_UPDATED: [2026-12-23 Wed 19:23]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogMarks
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.readOrNull
import com.mtwabpin.kolahal.widgets.DrawnCard
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A plain start: home with only the log, the header and the prompt, after home crashed soon after its start
 * twice in a few minutes ([StartGuard]). Something stored (a log line, a pinned line, a widget, a shader) may
 * stop home each time it is drawn, and then there would be no home screen at all.
 * - Left out: home's other pages with their widgets, `screen.shader` and one-off shaders, the pinned lines, and the
 *   log's lines so far with its `log only …` filter ([setAside]). Typing, opening apps and every page work.
 * - A line in the log says so ([say]). A tap on it runs `restart`, which brings everything back ([leave]); one more
 *   crash then is enough for another plain start.
 * - It ends by itself: once home has stayed up for [StartGuard.STEADY_MS], the crashes are forgotten, and the next
 *   start is a normal one. The earlier lines stay behind the log's "▴ N earlier lines".
 *
 * The crashes are still reported, and nothing is caught that would hide one ([CrashReports]). Only a crash of the main
 * process that its handler sees counts: not a freeze, a forced stop, an update, a lack of memory or the plugins' process.
 */
object PlainStart {
    /** Whether this start of the main process is a plain one. It stays so until the process ends. */
    @Volatile
    var on = false
        @VisibleForTesting internal set

    /** When the crashes that count happened ([StartGuard.parse]). */
    private const val CRASHES = "start.crashes"

    /** What was being drawn at the last one ([DrawnCard]). */
    private const val DRAWN = "start.drawn"

    /** The lines that were hidden before a plain start hid the rest, and the log's filter then. */
    private const val HIDDEN_BEFORE = "start.hidden"
    private const val FILTER_BEFORE = "start.filter"

    /** Set by [leave]: the next start shows the lines again. */
    private const val SHOW_AGAIN = "start.show"

    /** When home's window was first made in this process ([SystemClock.elapsedRealtime]); null before it. */
    @Volatile
    private var homeAt: Long? = null

    /** Whether the window that opened or resumed last is home's; null before the first window. */
    @Volatile
    private var homeInFront: Boolean? = null

    private val counted = AtomicBoolean()

    /** Call this in the main process before anything reads the log or draws: decides whether this start is plain. */
    fun begin(app: Application) {
        app.registerActivityLifecycleCallbacks(windows)
        decide(app)
    }

    @VisibleForTesting
    internal fun decide(context: Context) {
        val prefs = Stores.CRASH.open(context)
        on = StartGuard.plain(crashes(prefs))
        // Neither may stop home: a failure is one line in the log.
        if (on) Quietly.run(context, "Hiding the earlier lines") { setAside(context, prefs) }
        else if (prefs.contains(HIDDEN_BEFORE)) Quietly.run(context, "Showing the earlier lines") { showAgain(context, prefs) }
    }

    /**
     * Hides the log's lines so far, and ends its filter, which would show hidden ones. What was hidden before is kept
     * for [showAgain]: the first of several plain starts in a row knows it.
     */
    private fun setAside(context: Context, prefs: SharedPreferences) {
        val logs = LogRepository.get(context)
        if (!prefs.contains(HIDDEN_BEFORE)) prefs.edit(commit = true) {
            putLong(HIDDEN_BEFORE, logs.marks.long(LogMarks.HIDDEN_UP_TO))
            putString(FILTER_BEFORE, logs.filter)
        }
        logs.hideScreen()
        logs.filter = null
    }

    /** The first normal start after a plain one: the lines and the filter come back if [leave] asked for them. */
    private fun showAgain(context: Context, prefs: SharedPreferences) {
        if (prefs.getBoolean(SHOW_AGAIN, false)) {
            val logs = LogRepository.get(context)
            val before = prefs.getLong(HIDDEN_BEFORE, 0L)
            logs.unhide()
            if (before > 0L) logs.hideScreen(before)
            if (logs.filter == null) logs.filter = prefs.getString(FILTER_BEFORE, null)
        }
        prefs.edit {
            remove(HIDDEN_BEFORE)
            remove(FILTER_BEFORE)
            remove(SHOW_AGAIN)
        }
    }

    /**
     * `restart` in a plain start: the next start is a normal one, with everything back. The lines come back then, not
     * here, where home would draw them before it ends. This moment stands for one crash, so one more is enough
     * for a plain start.
     */
    fun leave(context: Context) {
        if (!on) return
        Stores.CRASH.open(context).edit(commit = true) {
            putString(CRASHES, StartGuard.text(listOf(System.currentTimeMillis())))
            putBoolean(SHOW_AGAIN, true)
        }
    }

    /** Says in the log what a plain start left out and why. Call it once per start, after the crash reports' own lines. */
    fun say(context: Context) {
        if (!on) return
        val drawn = Stores.CRASH.open(context).readOrNull { getString(DRAWN, null) }
        LogRepository.get(context).add(
            LogKind.INFO,
            StartGuard.line(drawn),
            ctx = LogContext.of(LogContext.RUN to "restart"),
        )
    }

    /** The main process crashes on [thread]. Called from the crash handler: it only notes when, and never throws. */
    fun crashed(context: Context, thread: Thread) {
        runCatching {
            if (!Singleton.inMainProcess || !counted.compareAndSet(false, true)) return
            val now = SystemClock.elapsedRealtime()
            val soon = StartGuard.soon(
                sinceStart = now - Process.getStartElapsedRealtime(),
                sinceHome = homeAt?.let { now - it },
                homeInFront = homeInFront,
            )
            if (!soon) return
            val prefs = Stores.CRASH.open(context)
            prefs.edit(commit = true) {
                putString(CRASHES, StartGuard.text(StartGuard.after(crashes(prefs), System.currentTimeMillis(), on)))
                putString(DRAWN, drawnOn(thread))
            }
        }
    }

    /** The card being drawn when [thread] crashed: only the main thread draws. */
    fun drawnOn(thread: Thread): String? =
        if (thread === Looper.getMainLooper().thread) DrawnCard.now else null

    /**
     * Runs [block], a step of the start that reads what is stored. In a plain start its failure is a line in the log, so
     * that home comes up without it. In any other start it crashes as it always would, and is reported.
     */
    fun step(context: Context, what: String, block: () -> Unit) =
        if (on) Quietly.run(context, what, block) else block()

    private fun crashes(prefs: SharedPreferences): List<Long> =
        StartGuard.parse(prefs.readOrNull { getString(CRASHES, null) })

    /** Home stayed up: the crashes are forgotten, so the next start is a normal one. */
    private fun steady(context: Context) {
        val prefs = Stores.CRASH.open(context)
        if (prefs.contains(CRASHES)) prefs.edit { remove(CRASHES) }
    }

    /** Follows which window is in front, and when home's was made. */
    private val windows = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) = seen(activity)
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = seen(activity)
        override fun onActivityResumed(activity: Activity) = seen(activity)
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit

        private fun seen(activity: Activity) {
            homeInFront = activity is MainActivity
            if (activity !is MainActivity || homeAt != null) return
            homeAt = SystemClock.elapsedRealtime()
            val app = activity.applicationContext
            Handler(Looper.getMainLooper()).postDelayed({ steady(app) }, StartGuard.STEADY_MS)
        }
    }
}

/** When crashes make the next start a plain one ([PlainStart]). It uses no Android APIs, so it can be unit-tested. */
internal object StartGuard {
    /** A crash later than this after home came up isn't about starting; home that stayed up this long works. */
    const val STEADY_MS = 60_000L

    /** Crashes further apart than this have nothing to do with each other. */
    const val TOGETHER_MS = 5 * 60_000L

    /** How many crashes in a row it takes: with one, the next start is still a normal one. */
    const val LIMIT = 2

    /**
     * Whether a crash is one of home starting. Counted from home's window ([sinceHome]), as the process may have run for
     * hours before it, for a reminder; or from the process's start while there is no window. A crash with another
     * window in front (Notes, an editor) is that window's.
     */
    fun soon(sinceStart: Long, sinceHome: Long?, homeInFront: Boolean?): Boolean = when (homeInFront) {
        null -> sinceStart < STEADY_MS
        true -> (sinceHome ?: sinceStart) < STEADY_MS
        false -> false
    }

    /**
     * The crashes to keep after one more at [now]: only those just before it, unless the start was [plain] already. Then
     * the earlier ones stay, and the next start is plain too.
     */
    fun after(crashes: List<Long>, now: Long, plain: Boolean): List<Long> =
        (crashes.filter { plain || now - it in 0..TOGETHER_MS } + now).takeLast(LIMIT)

    /** Whether the next start is plain. */
    fun plain(crashes: List<Long>): Boolean = crashes.size >= LIMIT

    fun text(crashes: List<Long>): String = crashes.joinToString(",")

    /** The times [text] wrote. Anything else that is stored there counts as no crash. */
    fun parse(stored: String?): List<Long> = stored.orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    /** What the log says in a plain start. [drawn]: what was being drawn at the last crash ([DrawnCard]). */
    fun line(drawn: String?): String = listOfNotNull(
        "Kolahal kept stopping as it started",
        "Left out: widgets and home's other pages, shaders, pinned lines and earlier lines",
        drawn?.let { "It stopped while drawing $it" },
        "Tap to restart with everything",
    ).joinToString("\n")
}
