// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TableRows
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.widgets.WidgetHost
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/*
 * What the night's tests share. They try to break Kolahal, and take from minutes to hours, so the whole suite leaves
 * them out ([NightTest]). Each goes on after a failure and lists all of them at its end ([Findings]).
 *
 *     tools/device-tests.sh --emulators 1 --class com.mtwabpin.kolahal.night.CommandsOddInputTest
 */

/** A test for a night's run. The whole suite leaves these out (tools/device-tests.sh, `notAnnotation`); a run that names the class runs it. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class NightTest

private const val TAG = "KolahalNight"

private val target: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

/** An argument of the run, `--arg name=value`. */
internal fun argument(name: String): String? = InstrumentationRegistry.getArguments().getString(name)

/** The first lines of [e] and of what caused it. */
internal fun stack(e: Throwable): String = generateSequence(e) { it.cause }.take(3).joinToString("\n") { c ->
    (listOf(c.toString().take(600)) + c.stackTrace.take(7).map { "    at $it" }).joinToString("\n")
}

/**
 * All that went wrong in one test. The same fault in many places is one entry, with the places. [assertNone] fails with the
 * list; the whole of it is also in logcat (tag KolahalNight) and in the app's external `files/night/<name>.txt`.
 */
class Findings(private val name: String) {
    private val found = LinkedHashMap<String, MutableList<String>>()

    /** [wrong] went wrong when [done] was done. */
    @Synchronized
    fun add(done: String, wrong: String, error: Throwable? = null) {
        val fault = if (error == null) wrong else "$wrong\n${stack(error)}"
        found.getOrPut(fault) { ArrayList() } += done
        Log.w(TAG, "$name: $done: $fault")
    }

    /** Does [block]; what it throws is a finding. */
    fun <T> watch(done: String, block: () -> T): T? {
        Log.i(TAG, "$name: $done")
        return try {
            block()
        } catch (e: Throwable) {
            add(done, "it threw", e)
            null
        }
    }

    @Synchronized
    fun assertNone() {
        if (found.isEmpty()) return
        val entries = found.entries.mapIndexed { i, (fault, done) ->
            val places = done.distinct()
            val more = if (places.size > PLACES) "\n   and ${places.size - PLACES} more" else ""
            "${i + 1}. ${places.take(PLACES).joinToString("\n   ")}$more\n   -> ${fault.replace("\n", "\n      ")}"
        }
        val all = "$name: ${entries.size} faults\n\n" + entries.joinToString("\n\n")
        runCatching {
            val dir = checkNotNull(target.getExternalFilesDir("night"))
            File(dir, "$name.txt").writeText(all)
        }
        // A failure's text goes through a pipe that takes about a megabyte.
        throw AssertionError(if (all.length <= MOST) all else all.take(MOST) + "\n… the rest is in files/night/$name.txt")
    }

    private companion object {
        const val PLACES = 8
        const val MOST = 120_000
    }
}

/** What no one should read in a line Kolahal prints: a stack trace, an exception's name or its bare words. Null when [text] has none. */
internal fun badWords(text: String): String? = BAD.firstNotNullOfOrNull { it.find(text)?.value }

private val BAD = listOf(
    Regex("""\bat [\w.$]+\([\w.]+(:\d+)?\)"""),
    Regex("""\b\w*(Exception|Throwable)\b"""),
    Regex("""(?<![\w.])(java|kotlin|kotlinx|androidx)\.[a-z]+\.[\w.]+"""),
    Regex("""For input string|out of bounds|Failed requirement|Required value was null|Check failed|SQLITE_\w+|\(code \d+"""),
    Regex("""(?<!\w)null(?!\w)"""),
)

/**
 * Holds what would end the process: throws on any thread, the main one too, are kept in [take] and the test goes on. Also
 * finds other processes of the app that died or stopped answering meanwhile. Its order puts it around the other rules.
 */
class CrashNet : ExternalResource() {
    private class Release : RuntimeException()

    private val thrown = ConcurrentLinkedQueue<Pair<String, Throwable>>()
    private val exitsSaid = HashSet<Long>()
    private var usual: Thread.UncaughtExceptionHandler? = null
    private var since = 0L

    override fun before() {
        since = System.currentTimeMillis()
        usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            Log.e(TAG, "uncaught on ${t.name}", e)
            thrown += t.name to e
        }
        // The main thread's messages run in here from now on, so one that throws doesn't end the thread.
        Handler(Looper.getMainLooper()).post { hold() }
    }

    private fun hold() {
        while (true) {
            try {
                Looper.loop()
                return
            } catch (_: Release) {
                return
            } catch (e: Throwable) {
                Log.e(TAG, "uncaught on the main thread", e)
                thrown += "the main thread" to e
            }
        }
    }

    override fun after() {
        Handler(Looper.getMainLooper()).post { throw Release() }
        Thread.setDefaultUncaughtExceptionHandler(usual)
    }

    fun any(): Boolean = thrown.isNotEmpty()

    /** What was thrown since the last call. */
    fun take(): List<Pair<String, Throwable>> = generateSequence { thrown.poll() }.toList()

    /** Adds to [findings] what was thrown since the last call, and the app's processes that died since: it happened at [done], or a little before. */
    fun into(findings: Findings, done: String) {
        take().forEach { (thread, e) -> findings.add(done, "it crashed on $thread", e) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val exits = target.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(target.packageName, 0, 30)
        for (x in exits) {
            val why = when (x.reason) {
                ApplicationExitInfo.REASON_CRASH -> "crashed"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed in native code"
                ApplicationExitInfo.REASON_ANR -> "stopped answering"
                else -> continue
            }
            if (x.timestamp >= since && exitsSaid.add(x.timestamp)) findings.add(done, "the process ${x.processName} $why: ${x.description}")
        }
    }
}

/**
 * No internet for Kolahal, all its processes included, and for nothing else: Android's firewall for one package, which the
 * shell may set from Android 14 on. Get more's list isn't read either ([ScriptCatalog.reader]). The test doesn't run where
 * a connection still gets out.
 */
class Offline : ExternalResource() {
    private val pkg = target.packageName

    override fun before() {
        assumeTrue("cutting one app off needs Android 14", Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        shell("cmd connectivity set-chain3-enabled true", errors = true)
        shell("cmd connectivity set-package-networking-enabled false $pkg", errors = true)
        ScriptCatalog.reader = { throw UnknownHostException("no network") }
        val out = runCatching { Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 4_000) } }
        if (out.isSuccess) {
            after()
            throw AssertionError("Kolahal still reaches the internet: cmd connectivity didn't cut it off")
        }
    }

    override fun after() {
        ScriptCatalog.reader = null
        shell("cmd connectivity set-package-networking-enabled true $pkg", errors = true)
        shell("cmd connectivity set-chain3-enabled false", errors = true)
    }
}

/** No other app opens from Kolahal's own intents: they are kept in [asked]. With [own] false, none of Kolahal's windows either. */
class NoOtherApps(private val own: Boolean = true) : ExternalResource() {
    val asked = CopyOnWriteArrayList<Intent>()
    private val pkg = target.packageName
    private val monitor = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            // The test's own package begins with the app's: ActivityScenario starts windows of both.
            if (own && intent.component?.packageName?.startsWith(pkg) == true) return null
            asked += intent
            return Instrumentation.ActivityResult(0, null)
        }
    }

    override fun before() = InstrumentationRegistry.getInstrumentation().addMonitor(monitor)
    override fun after() = InstrumentationRegistry.getInstrumentation().removeMonitor(monitor)
}

/** The phone's settings that commands, plugins and the random walk may change, put back after the test. */
class PhoneKept : ExternalResource() {
    private val audio get() = target.getSystemService(AudioManager::class.java)
    private val streams = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM)
    private val settings = listOf(
        "font_scale", "accelerometer_rotation", "user_rotation", "screen_brightness", "screen_brightness_mode", "screen_off_timeout",
    )
    private var saved = emptyMap<String, String>()
    private var volumes = emptyMap<Int, Int>()
    private var ringer = AudioManager.RINGER_MODE_NORMAL
    private var quiet = "0"

    override fun before() {
        saved = settings.associateWith { shell("settings get system $it").trim() }
        volumes = streams.associateWith { audio.getStreamVolume(it) }
        ringer = audio.ringerMode
        quiet = shell("settings get global zen_mode").trim()
    }

    override fun after() {
        for ((name, value) in saved) shell(if (value == "null") "settings delete system $name" else "settings put system $name $value")
        // Only when it was off: which of its kinds was on isn't known by name.
        if (quiet == "0" || quiet == "null") shell("cmd notification set_dnd off", errors = true)
        runCatching { audio.ringerMode = ringer }
        volumes.forEach { (stream, volume) -> runCatching { audio.setStreamVolume(stream, volume, 0) } }
    }
}

/** Todos, notes, reminders and aliases as they were before the test; the plugins, feeds, widgets and rules added since are gone. */
class DataKept : ExternalResource() {
    private val tables = listOf("todos", "notes", "reminders", ReminderStore.PAST)
    private var rows = emptyList<Pair<String, TableRows>>()
    private var aliases = emptyMap<String, String>()
    private var rules = emptySet<Long>()
    private var plugins = emptySet<Long>()
    private var feeds = emptySet<Long>()
    private var widgets = emptySet<String>()

    override fun before() {
        val db = Db.get(target).writableDatabase
        rows = tables.map { it to TableRows.take(db, it) }
        aliases = AppPrefs.get(target).aliases()
        rules = RuleStore.get(target).all().map { it.id }.toSet()
        plugins = ScriptRepository.get(target).all().map { it.id }.toSet()
        feeds = FeedRepository.get(target).all().map { it.id }.toSet()
        widgets = WidgetHost.get(target).widgets.value.map { it.key }.toSet()
    }

    override fun after() {
        val host = WidgetHost.get(target)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            host.widgets.value.filter { it.key !in widgets }.forEach { host.remove(it.key) }
        }
        host.settle()
        val scripts = ScriptRepository.get(target)
        scripts.all().filter { it.id !in plugins }.forEach {
            ScriptScheduler.cancel(target, it.id)
            scripts.delete(it.id)
        }
        val feedsNow = FeedRepository.get(target)
        feedsNow.all().filter { it.id !in feeds }.forEach { feedsNow.remove(it.id) }
        val prefs = AppPrefs.get(target)
        (prefs.aliases().keys - aliases.keys).forEach { prefs.setAlias(it, null) }
        aliases.forEach { (name, line) -> if (prefs.aliases()[name] != line) prefs.setAlias(name, line) }
        val rulesNow = RuleStore.get(target)
        rulesNow.all().filter { it.id !in rules }.forEach { rulesNow.delete(it.id) }
        val db = Db.get(target).writableDatabase
        for ((table, before) in rows) {
            db.delete(table, null, null)
            before.putBack()
        }
    }
}
