// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.os.Debug
import android.os.Process
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.script.RunWatchdog.Companion.GRACE_MS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

/**
 * The last guard on a run. It handles what an engine can't stop by itself:
 * - a long C function in Lua (a pathological `string.find`),
 * - a QuickJS built-in that never checks the interrupt (`Array.prototype.includes` over 2^53 slots),
 * - promise jobs that keep queuing one another (QuickJS stops these itself since quickjs-kt 1.0.17),
 * - memory that grows faster than the engine checks it.
 * It acts after the timeout plus [GRACE_MS], or when native memory has grown more than
 * [nativeLimitMb] (null means memory is not watched), or [SETUP_LIMIT_MB] while a statement of a setup goes on: Android's
 * SQLite sorts in memory, and `CREATE INDEX` sorts the whole table. Then it logs why and kills the isolated
 * :script process. In other places (code typed at the prompt in tests, the main process) it only
 * logs, because it must never kill the launcher. Close it when the run ends.
 *
 * Other runs in the process die with it, and their waiting lines are written first.
 * - After a timeout it is clear which run is stuck, and each other run logs that it was stopped because of it
 *   ([stopOthers]).
 * - The native memory is the whole process's, so with several runs nobody can tell whose it is. One line
 *   says what happened and which plugins ran ([stopTogether]).
 *
 * It also ends a JavaScript run at its time ([interrupt]): QuickJS takes its limit once, when the code starts, and a request
 * may move the run's end after that ([HostApi.stretchedTo]). Lua's own hook looks at that end itself.
 *
 * The time ([now], as on [RunClock]) and the reading of the native memory ([heap]) are a test's to choose.
 */
internal class RunWatchdog(
    private val host: HostApi,
    timeoutMs: Long,
    private val nativeLimitMb: Long?,
    private val now: () -> Long = RunClock::now,
    private val heap: () -> Long = Debug::getNativeHeapAllocatedSize,
    private val interrupt: (() -> Unit)? = null,
) : AutoCloseable {
    init {
        running += host
    }

    /** The native memory the run started from; for a screen's call, what that call started from ([call]). */
    @Volatile
    private var baseline = heap()

    /** When the run is past its time, on [RunClock], for the thread below. [call] and [rest] move it. */
    @Volatile
    private var killAt = now() + timeoutMs + GRACE_MS

    /** [killAt], or later if a request that asked to wait longer moved the run's end ([HostApi.stretchedTo]). */
    private fun endsAt() = maxOf(killAt, host.stretchedTo + GRACE_MS)

    /** A screen waits for home: nothing of the script runs, so nothing is watched but the clock ([rest]). */
    @Volatile
    private var resting = false

    @Volatile
    private var closed = false

    /** The run's code has ended and its screen shows ([call], [rest]): the engine limits each call itself. */
    @Volatile
    private var screen = false

    /**
     * Stops the run's code with [interrupt] once its time is up. Returns whether it is, so that the thread below does it again
     * until the run ends: a stop that comes between two evaluations is forgotten. Never during a call of its screen.
     */
    @Synchronized
    private fun interruptIfDue(): Boolean {
        if (interrupt == null || screen || closed || now() < endsAt() - GRACE_MS) return false
        runCatching { interrupt() }
        return true
    }

    private val thread = thread(isDaemon = true, name = "script-watchdog") {
        // While memory stays put (a run waiting on the network), the checks slow down to every
        // [IDLE_EVERY_MS]. As soon as it grows, they are every [WATCH_EVERY_MS] again.
        var every = WATCH_EVERY_MS
        var last = baseline
        while (!closed) {
            // With no memory to watch (JavaScript has its own limit, but not for the statements of a setup, and a screen
            // between its calls runs nothing), only the clock matters. Its end time is known, so one sleep is enough instead of a
            // hundred wake-ups a second. A call of a screen's ends that sleep.
            val idle = nativeLimitMb == null && !host.isSetup || resting
            if (idle) every = WATCH_EVERY_MS
            val wait = when {
                interruptIfDue() -> WATCH_EVERY_MS
                !idle -> every
                // The run's end comes first, and then its grace.
                else -> maxOf(WATCH_EVERY_MS, endsAt() - now() - (if (interrupt != null && !screen) GRACE_MS else 0))
            }
            LockSupport.parkNanos(wait * 1_000_000L)
            if (closed) return@thread
            val used = heap()
            every = if (used - last > GROWING_BYTES) WATCH_EVERY_MS else minOf(
                IDLE_EVERY_MS,
                every * 2
            )
            last = used
            val mostMb = limitMb(nativeLimitMb, own = host.fillsData, any = running.any { it.fillsData })
            val tooMuch = mostMb != null && !resting && used - baseline > mostMb * 1024L * 1024
            if (!tooMuch && now() <= endsAt()) continue
            // Several runs may see the same memory at once. The first says it; the others only make sure that the process ends.
            if (Singleton.inScriptProcess && !stopping.compareAndSet(false, true)) {
                Thread.sleep(STOPPING_MS)
                Process.killProcess(Process.myPid())
            }
            val open = running.toList()
            if (tooMuch && open.size > 1) runCatching { stopTogether(open) }
            else {
                val reason = if (tooMuch) "used over $mostMb MB" else "still running after timeout"
                runCatching { host.logStopped("${host.scriptName}: $reason, killed plugin process") }
                if (Singleton.inScriptProcess) stopOthers(host)
            }
            if (Singleton.inScriptProcess) Process.killProcess(Process.myPid())
            return@thread
        }
    }

    /**
     * A call of a script's screen (`tty.screen`) starts, and has [ms]: a run with a screen goes on for as
     * long as its screen is open, so its time and its memory are watched call by call. Over hours, the
     * process's memory may grow with other runs, which is none of this one's.
     */
    fun call(ms: Long) {
        synchronized(this) { screen = true }
        if (nativeLimitMb != null) baseline = heap()
        killAt = now() + ms + GRACE_MS
        resting = false
        LockSupport.unpark(thread)
    }

    /** The screen waits for home now, up to [ms]. The thread sleeps until then, or until the next [call]. */
    fun rest(ms: Long) {
        synchronized(this) { screen = true }
        killAt = now() + ms + GRACE_MS
        resting = true
    }

    override fun close() {
        running -= host
        closed = true
        LockSupport.unpark(thread)
    }

    companion object {
        /** The runs in this process now, each while its watchdog is open. */
        private val running: MutableSet<HostApi> =
            java.util.concurrent.ConcurrentHashMap.newKeySet()

        /**
         * Before the process is killed for [culprit]: every other run logs what it had waiting and a line
         * saying it was stopped too. At most a second, as one of them may be stuck as well.
         */
        internal fun stopOthers(culprit: HostApi) {
            val others = running.filter { it !== culprit }
            if (others.isEmpty()) return
            val logging = thread(isDaemon = true, name = "script-watchdog-others") {
                for (other in others) runCatching {
                    other.logStopped("${other.scriptName}: stopped, because ${culprit.scriptName} had to be stopped (plugins run in one process)")
                }
            }
            logging.join(1_000)
        }

        /** Set by the first watchdog that stops the process. */
        private val stopping = AtomicBoolean(false)

        /** How long a second watchdog leaves the first to write the lines: longer than [stopOthers] waits. */
        private const val STOPPING_MS = 3_000L

        /**
         * Before the process is killed for its memory with several [runs] in it: each writes the lines it had
         * waiting, a second in all, and then one line that belongs to no plugin says why ([stoppedTogether]).
         */
        private fun stopTogether(runs: List<HostApi>) {
            thread(isDaemon = true, name = "script-watchdog-others") {
                for (run in runs) runCatching { run.flush() }
            }.join(1_000)
            runs.first().logForAll(stoppedTogether(runs.map { it.scriptName }))
        }

        /** The line of [stopTogether] for the plugins [names]. */
        internal fun stoppedTogether(names: List<String>): String =
            "Plugins stopped: they used too much memory\nRunning: ${named(names)}"

        /** [names], each once, by the alphabet: "aqi, hn", and for many the first [NAMED] "and 3 more". */
        internal fun named(names: List<String>): String {
            val each = names.distinct().sorted()
            val more = each.size - NAMED
            return each.take(NAMED).joinToString() + if (more > 0) " and $more more" else ""
        }

        /** The names of what runs in this process now, for the report of its crash. */
        internal fun runningNow(): List<String> = running.map { it.scriptName }

        /** How many plugins [named] names. */
        private const val NAMED = 5

        private const val GRACE_MS = 5_000L

        /** Native memory that may be added while a statement of a setup goes on. The plugin's code waits for it. */
        const val SETUP_LIMIT_MB = 512L

        /**
         * How much native memory a run may add now, in MB, or null for any. [limitMb]: what its engine asks for. While a statement
         * of a setup goes on, in this run ([own]) or in [any], it is more: the memory is the whole process's, and SQLite's sorting
         * must not end another plugin's run, nor that one the setup.
         */
        internal fun limitMb(limitMb: Long?, own: Boolean, any: Boolean): Long? = when {
            limitMb != null -> if (own || any) maxOf(limitMb, SETUP_LIMIT_MB) else limitMb
            else -> SETUP_LIMIT_MB.takeIf { own }
        }

        /** Often enough that, if memory doubles every few instructions, it overshoots by about one doubling only. */
        private const val WATCH_EVERY_MS = 10L

        /** How often while memory doesn't grow: 20 checks a second instead of 100. */
        private const val IDLE_EVERY_MS = 50L

        /** Growth between two checks that counts as growing (native memory moves a little on its own). */
        private const val GROWING_BYTES = 256L * 1024
    }
}
