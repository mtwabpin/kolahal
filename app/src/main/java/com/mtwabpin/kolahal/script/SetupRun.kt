// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.os.SystemClock
import androidx.work.Data
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

/**
 * The setup of a plugin, in the `:script` process ([PluginSetups] starts it from home). It has two parts, each a work of its
 * own, as Android ends a work after about ten minutes:
 * - [FILES]: the data files that aren't on the phone are downloaded. One that is there already isn't downloaded again, so a
 *   part that was stopped goes on where it was.
 * - [CODE]: the plugin runs with `event.name` "setup", for up to [LIMIT_MS]. It fills a data database beside the one in use,
 *   which takes its place when the run ended well ([PluginDataFiles.finish]). A plugin without an `@setup` line has no such run.
 *
 * The plugin's other runs go on meanwhile with the data they have, so a setup doesn't wait for them, nor they for it.
 * What fails is kept for the plugin's page ([SetupState.failed]) and goes to the log. A run of the plugin's code whose process
 * ends in the middle counts as failed too ([PluginDataFiles.began]).
 */
internal object SetupRun {
    /** `event.name` of a setup run. */
    const val EVENT = "setup"

    const val FILES = "files"
    const val CODE = "code"

    /** The longest a setup's code may take. */
    const val LIMIT_MS = 10 * 60_000L

    /** How often Android may stop a part before it counts as failed. A download is stopped whenever the network goes. */
    private const val FILES_TRIES = 10
    private const val CODE_TRIES = 3

    /** The least time between two writes of how far a download is. */
    private const val STEP_MS = 250L

    /** How often a setup that was canceled stops the statement it is at. */
    private const val STOP_MS = 100L

    private val running = ConcurrentHashMap<Long, Mutex>()

    /** Does the part that [inputData] names, the [attempt]th time from 0 on. Returns false when it failed: no other part follows. */
    suspend fun run(ctx: Context, inputData: Data, attempt: Int): Boolean {
        val id = inputData.getLong(ScriptWorker.KEY_SCRIPT_ID, -1L)
        val part = inputData.getString(ScriptWorker.KEY_SETUP)
        return running.getOrPut(id) { Mutex() }.withLock {
            RunMarks.during(ctx, id) { work(ctx, id, part == FILES, inputData.getBoolean(ScriptWorker.KEY_INTERACTIVE, false), attempt) }
        }
    }

    private suspend fun work(ctx: Context, id: Long, download: Boolean, asked: Boolean, attempt: Int): Boolean {
        val scripts = ScriptRepository.get(ctx)
        val script = scripts.forRun(id)?.takeIf { it.enabled } ?: return false
        val p = script.parsed
        if (asked && attempt == 0) PluginDataFiles.anew(ctx, id)
        val state = PluginDataFiles.state(ctx, id)
        if (!PluginSetup.due(p, state)) return true
        val stamp = PluginSetup.stamp(p, state)
        val files = state.wanted.filter { it.name in p.data }
        val started = RunClock.now()
        var setup: String? = null
        // What a run of the plugin's code says of its error itself ([Failed]) is logged there.
        fun fail(e: Throwable): Boolean {
            val failed = e as? Failed ?: Failed(words(e), "error: ${words(e).substringBefore('\n')}")
            // A download that fails says nothing of the plugin's code: what is known of that stays.
            val deaths = state.failed?.takeIf { download && it.stamp == stamp }?.deaths ?: 0
            if (!PluginDataFiles.failed(ctx, id, setup, stamp, failed.text, deaths)) return false
            if (failed.text != state.failed?.text || asked) LogRepository.get(ctx).add(
                LogKind.ERROR,
                failed.line ?: "${script.parsed.title ?: script.name} couldn't be set up\n${failed.text}",
                script.name,
                failed.context ?: LogContext.of(LogContext.SCRIPT to script.name),
            )
            recorded(ctx, id, failed.status)
            return false
        }
        var stopped = {}
        try {
            if (attempt >= if (download) FILES_TRIES else CODE_TRIES) throw IllegalStateException("Android stopped it each time")
            PluginSetup.unknown(p, state).firstOrNull()?.let { throw IllegalStateException("$it isn't on this phone") }
            val name = PluginDataFiles.begin(ctx, id).also { setup = it }
            val missing = PluginDataFiles.missing(ctx, id, files)
            if (download) {
                fetch(ctx, id, missing)
                return true
            }
            val before = PluginDataFiles.began(ctx, id, stamp)
            stopped = { PluginDataFiles.stopped(ctx, id, name, before) }
            missing.firstOrNull()?.let { throw IllegalStateException("${it.name} isn't on this phone") }
            if (p.setup != null) code(ctx, script, first = state.done == null, asked)
            PluginDataFiles.finish(ctx, id, name, stamp, files)
        } catch (e: Exception) {
            // Stopped by you or by Android: that is no failure, and what was built so far is of no use.
            if (e is CancellationException || currentCoroutineContext()[Job]?.isCancelled == true) {
                PluginDataFiles.dropBuilding(ctx, id)
                stopped()
                throw e as? CancellationException ?: CancellationException("the setup was stopped").apply { initCause(e) }
            }
            return fail(e)
        }
        recorded(ctx, id, "ok in ${RunClock.now() - started}ms")
        return true
    }

    /** Stores how the setup ended as the plugin's last run, and lets home draw again. */
    private fun recorded(ctx: Context, id: Long, status: String) {
        ScriptRepository.get(ctx).recordRun(id, status)
        LogRepository.get(ctx).touch()
    }

    private suspend fun fetch(ctx: Context, id: Long, files: List<DataFile>) {
        val total = files.sumOf { it.size }.toDouble()
        val job = currentCoroutineContext()[Job]
        var got = 0L
        var said = 0L
        for (f in files) PluginDataFiles.download(ctx, id, f) { bytes ->
            job?.ensureActive()
            got += bytes
            val now = SystemClock.elapsedRealtime()
            if (now - said >= STEP_MS) {
                said = now
                PluginDataFiles.setStep(ctx, id, SetupStep(SetupStep.DOWNLOADING, got.toDouble().coerceAtMost(total), total, bytes = true))
            }
        }
    }

    /** Why a setup failed: [text] for the plugin's page, [line] for the log with its [context], and the [status] of the run. */
    private class Failed(val text: String, val status: String, val line: String? = null, val context: LogContext? = null) : Exception(text)

    /** Runs the plugin's code as its setup. Throws [Failed] when that ends in an error. */
    private suspend fun code(ctx: Context, script: Script, first: Boolean, asked: Boolean) {
        val name = script.name
        val p = script.parsed
        val modules = script.required
        PluginDataFiles.setStep(ctx, script.id, SetupStep(SetupStep.PREPARING))
        val host = HostApi(
            ctx, name, script.id,
            notifyEnabled = script.notify,
            interactive = asked,
            grants = script.grants,
            connects = p.connects,
            secrets = ScriptMeta.secrets(script.code).let { HostApi.Secrets(it, SecretStore(ctx).usable(name, it)) },
            options = ScriptOptions(ctx).values(name, ScriptMeta.options(script.code), ""),
            widget = ScriptMeta.widget(script.code),
            gives = ScriptMeta.gives(script.code),
            widgetIssue = ScriptCheck.widgetKindIssue(script.code),
            codeChangedAt = script.changedAt ?: 0L,
            dataNames = p.data,
            setup = SetupSteps { PluginDataFiles.setStep(ctx, script.id, it) },
        )
        host.job = currentCoroutineContext()[Job]
        // A statement goes on for as long as it takes, and the engine waits for it: Cancel and Clear data stop it here.
        val ended = AtomicBoolean()
        val stopper = CoroutineScope(currentCoroutineContext() + Dispatchers.Default).launch {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    while (!ended.get()) {
                        host.stopStatement()
                        delay(STOP_MS.milliseconds)
                    }
                }
            }
        }
        val context = LogContext.of(LogContext.SCRIPT to name)
        var stopped = false
        var failed: String? = null
        var switchOff = false
        val started = RunClock.now()
        try {
            ScreenRuns.limited(LIMIT_MS + 2_000, null) {
                ScriptEngine.forLang(script.lang).run(
                    script.code, name, host, LIMIT_MS, false, emptyList(), mapOf("name" to EVENT, "first" to first), modules,
                )
            }
            currentCoroutineContext().ensureActive()
            host.flush()
            host.commit()
        } catch (e: Throwable) {
            host.flush()
            if (host.canceled || e is CancellationException && e !is TimeoutCancellationException) {
                stopped = true
                throw e as? CancellationException ?: CancellationException("$name was stopped").apply { initCause(e) }
            }
            val stop = if (e is TimeoutCancellationException || e is com.dokar.quickjs.QuickJsInterruptedException) RunStop.Timeout
            else host.stoppedBy?.takeUnless { it == RunStop.Timeout && !e.message.orEmpty().contains("plugin timed out") }
            val outcome = runOutcome(
                name, e, stop, repl = false, host::redact,
                errorLine = { ScriptRun.errorLine(it, script.lang, name, host.failedCall) },
                timeoutS = (RunClock.now() - started) / 1000,
                modules = modules.keys,
                place = {
                    errorPlace(placed(it.message.orEmpty(), host.failedCall), (it as? com.dokar.quickjs.QuickJsException)?.stack, script.lang, name, modules.keys)
                },
                ext = script.lang.ext,
            )
            failed = outcome.line
            switchOff = outcome.switchOff
            // The page has no line to tap: only what went wrong.
            val text = outcome.line.lines().filterNot { it.startsWith("Tap to ") }.joinToString("\n").removePrefix("$name: ")
            // A file's name stays as it is.
            val said = if ('.' in text.substringBefore(' ')) text else text.replaceFirstChar { it.uppercase() }
            throw Failed(said, outcome.status, outcome.line, context + outcome.extra)
        } finally {
            ended.set(true)
            stopper.cancel()
            host.finish()
            if (!stopped) host.writeLast()
            ScriptRun.widgetEnd(ctx, host, noteEnd = false, stopped, failed, switchOff)
            if (!stopped && asked && host.undecided.isNotEmpty()) ScriptAccess.askToAllow(ctx, name, host.undecided.toList(), "needs permission for")
        }
    }

    /** What went wrong, in words for the plugin's page. */
    private fun words(e: Throwable): String =
        if (ScriptCatalog.unreachable(e)) "The data can't be downloaded\nCheck your internet connection"
        else e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
}

/**
 * What `setup.step` says, on its way to [write]. A setup may say a step for each of a million rows: after [AT_ONCE] of them
 * one goes out every [EVERY_MS] at most.
 */
class SetupSteps internal constructor(private val now: () -> Long = { SystemClock.elapsedRealtime() }, private val write: (SetupStep) -> Unit) {
    private var count = 0
    private var last = 0L

    internal fun say(step: SetupStep) {
        val at = now()
        if (++count > AT_ONCE && at - last < EVERY_MS) return
        last = at
        write(step)
    }

    private companion object {
        const val AT_ONCE = 1_000
        const val EVERY_MS = 100L
    }
}
