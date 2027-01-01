// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.multiprocess.RemoteListenableWorker
import com.google.common.util.concurrent.ListenableFuture
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.widgets.WidgetRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * Runs one script (by id) or an inline REPL snippet. It runs inside the `:script` process through
 * WorkManager's RemoteWorkerService, so a native engine crash can't take down the launcher UI.
 *
 * When Android stops the work (its network went, its time is up), WorkManager runs it again later. So
 * the stopped run must end at once, or what it still does is done twice. WorkManager's own
 * RemoteCoroutineWorker lets the run go on, so this one keeps the run's [job] and cancels it.
 */
class ScriptWorker(context: Context, params: WorkerParameters) :
    RemoteListenableWorker(context, params) {

    /** The run in `:script`. Canceled before it starts, it never does. */
    private val job = SupervisorJob()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun startRemoteWork(): ListenableFuture<Result> {
        val end = RunEnd()
        val place = inputData.getLong(KEY_TICKET, -1L).takeIf { it >= 0 }
            ?.let { RunOrder.Place(inputData.getLong(KEY_SCRIPT_ID, -1L), it, inputData.getString(KEY_BEFORE)) }
        val order = order(applicationContext)
        // At once, not in the coroutine: a run asked for later may look for this one from now on.
        val ended = if (place != null) order.arrived(id.toString()) else null
        val run = CoroutineScope(Dispatchers.Default + job).async {
            if (place != null) order.turn(place)
            work()
        }
        run.invokeOnCompletion { e ->
            ended?.invoke()
            when (e) {
                null -> end.complete(run.getCompleted())
                is CancellationException -> end.cancel(false)
                else -> end.completeExceptionally(e)
            }
        }
        return end
    }

    /** Android stopped the work. */
    override fun onStopped() = job.cancel()

    /**
     * The work's output is a form's run's answer ([FormAnswer]), and empty for any other run. A run
     * that ends in an error is a success of its work, as it always was, but for a form's run: its
     * work fails, with the error's first line.
     */
    private suspend fun work(): Result {
        if (inputData.getString(KEY_SETUP) != null) {
            return if (SetupRun.run(applicationContext, inputData, runAttemptCount)) Result.success() else Result.failure()
        }
        val answer = FormAnswer()
        val ran = ScriptRun.runForWorker(applicationContext, inputData, answer)
        val out = answer.data()
        return if (ran && answer.failed == null) Result.success(out) else Result.failure(out)
    }

    companion object {
        const val KEY_SCRIPT_ID = "script_id"
        const val KEY_LANG = "lang"
        const val KEY_CODE = "code"
        const val KEY_SCHEDULED = "scheduled"
        const val KEY_ARGS = "args"
        const val KEY_NAME = "name"
        const val KEY_INTERACTIVE = "interactive"

        /** Set when another script started this run, by sending a command with launcher.run. */
        const val KEY_BY_SCRIPT = "by_script"

        /** A JSON object for the script's `event` global (only for event, timer and daily-time runs). */
        const val KEY_EVENT = "event"

        /** For an event's run: the scripts whose event runs led to the event ([EventCauses]). Not in `event`, as it is not the script's business. */
        const val KEY_CHAIN = "chain"

        /** The line of the typed command that started this run ([LogContext.FROM]). */
        const val KEY_FROM = "from"

        /** Set for a form's run ([FormRuns]): `form.error` refuses its values, and the work's output is its answer ([FormAnswer]). */
        const val KEY_FORM = "form"

        /** Set for a run that may open the plugin's page ([HostApi.pageShow]): the main process decides it ([ScriptScheduler.runNow]). */
        const val KEY_PAGE = "page"

        /** What the plugin's page that started this run knows it by: the run's end says it ([PluginPages.ended]). */
        const val KEY_PAGE_RUN = "page_run"

        /** Set for a run as the screensaver (`screen.saver`), to a name for the run: home shows the screen only while it waits for it. */
        const val KEY_SAVER = "saver"

        /** Set for a run whose page, widget or lines are pictured ([ScriptScheduler.runForPictures]): its times are on the 24-hour clock. */
        const val KEY_PICTURES = "pictures"

        /** Set for a plugin's setup, to the part of it to do ([SetupRun]). */
        const val KEY_SETUP = "setup"

        /** Set for a run you started that needs the plugin to be on ([ScriptScheduler.runIfOn]). */
        const val KEY_IF_ON = "if_on"

        /** The place of a run you started among those of its plugin ([RunOrder.Place]): its ticket, and the work of the run before it. */
        const val KEY_TICKET = "ticket"
        const val KEY_BEFORE = "before"

        /** Where what you shared with the plugin waits for this run ([PluginShare.open]). */
        const val KEY_SHARE = "share"
        const val TIMEOUT_MS = 60_000L

        /** The longest a run may go on when a request asked to wait longer (`timeout`, [HostApi.stretchedTo]). */
        const val MAX_TIMEOUT_MS = 2 * TIMEOUT_MS

        private var order: RunOrder? = null

        /** The order of this process's runs. */
        @Synchronized
        private fun order(context: Context): RunOrder = order ?: RunOrder(WorkAhead(context)).also { order = it }
    }
}

/** The end of a [ScriptWorker]'s run, as WorkManager waits for it. */
private class RunEnd : CompletableFuture<ListenableWorker.Result>(), ListenableFuture<ListenableWorker.Result> {
    override fun addListener(listener: Runnable, executor: Executor) {
        whenCompleteAsync({ _, _ -> listener.run() }, executor)
    }
}

/**
 * One script run in the `:script` process. [ScriptWorker] (the queue) or [ScriptRunService] (a daily
 * time, in the foreground) starts it.
 */
internal object ScriptRun {
    /**
     * Only one run of a script at a time, however it started (its timer, a daily time, an event, the
     * prompt, a pinned line's refresh). Two runs at once would share its store. The one that ended
     * later would overwrite rss.fresh's seen items from the other, so items would come back as new.
     * Every run is in the :script process, so a lock here covers them all. The next run waits its turn.
     * Those you start come to it in the order you asked for them ([RunOrder]).
     */
    private val running =
        java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.sync.Mutex>()

    /** The runs with a screen of their own, which go on outside their worker. */
    private val screenRuns =
        ScreenRuns(CoroutineScope(SupervisorJob() + Dispatchers.Default)) { e ->
            android.util.Log.w("Kolahal", "a run with a screen failed", e)
        }

    /**
     * [run], for a worker. A run that may open a screen of its own (`tty.screen`) leaves the worker once
     * the screen shows: Android stops a worker after about ten minutes, and the screen may stay open for
     * hours. Until then it is the worker's, like any other run. Every other run is only [run].
     */
    suspend fun runForWorker(ctx: Context, inputData: Data, answer: FormAnswer? = null): Boolean =
        if (mayOpenScreen(ctx, inputData)) screenRuns.run { run(ctx, inputData, it, answer) } else run(ctx, inputData, answer = answer)

    /** Whether this run is of a script that declares `@uses tty`, or of typed code that names `tty.screen`. */
    private fun mayOpenScreen(ctx: Context, inputData: Data): Boolean {
        if (inputData.getBoolean(ScriptWorker.KEY_SCHEDULED, false)) return false
        val id = inputData.getLong(ScriptWorker.KEY_SCRIPT_ID, -1L)
        return if (id >= 0) ScriptRepository.get(ctx).byId(id)?.let { ScriptMeta.isScreen(it.code) } == true
        else ScriptMeta.opensScreen(inputData.getString(ScriptWorker.KEY_CODE).orEmpty())
    }

    /**
     * Runs what [inputData] names ([ScriptWorker]'s keys). Returns false when it names nothing that can run.
     * Only a run with a [handover] may open a screen. A form's run ([ScriptWorker.KEY_FORM]) fills
     * [answer] when it ends.
     */
    suspend fun run(ctx: Context, inputData: Data, handover: ScreenHandover? = null, answer: FormAnswer? = null): Boolean {
        val scriptId = inputData.getLong(ScriptWorker.KEY_SCRIPT_ID, -1L)
        if (scriptId < 0) return runOne(ctx, inputData, scriptId, handover, answer)
        return running.getOrPut(scriptId) { kotlinx.coroutines.sync.Mutex() }
            .withLock { RunMarks.during(ctx, scriptId) { runOne(ctx, inputData, scriptId, handover, answer) } }
    }

    private suspend fun runOne(ctx: Context, inputData: Data, scriptId: Long, handover: ScreenHandover?, answer: FormAnswer?): Boolean {
        val logs = LogRepository.get(ctx)
        val scripts = ScriptRepository.get(ctx)

        val script = if (scriptId >= 0) scripts.forRun(scriptId) ?: return true else null
        val share = inputData.getString(ScriptWorker.KEY_SHARE)
        // Switched off between your tap and now.
        if (script != null && !script.enabled && inputData.getBoolean(ScriptWorker.KEY_IF_ON, false)) {
            share?.let { PluginShare.drop(ctx, it) }
            return true
        }
        if (script != null && !script.enabled && inputData.getBoolean(
                ScriptWorker.KEY_SCHEDULED,
                false
            )
        ) {
            return true
        }
        // Nothing of a plugin runs before it is set up. One that you started says so; timers and events are left out.
        if (script != null && PluginSetups.blocked(ctx, script)) {
            share?.let { PluginShare.drop(ctx, it) }
            if (inputData.getBoolean(ScriptWorker.KEY_INTERACTIVE, false)) notSetUp(ctx, inputData, script, answer)
            return true
        }
        val lang =
            script?.lang ?: ScriptLang.of(inputData.getString(ScriptWorker.KEY_LANG).orEmpty())
            ?: return false
        val code = script?.code ?: inputData.getString(ScriptWorker.KEY_CODE) ?: return false
        val name = script?.name ?: inputData.getString(ScriptWorker.KEY_NAME) ?: lang.ext
        val repl = script == null
        val modules = script?.required.orEmpty()
        val args =
            inputData.getNullableStringArray(ScriptWorker.KEY_ARGS)?.filterNotNull().orEmpty()
        val event = inputData.getString(ScriptWorker.KEY_EVENT)
            ?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() }
        val from = inputData.getLong(ScriptWorker.KEY_FROM, -1L).takeIf { it >= 0 }
        // The screensaver's run logs no line, and asks for nothing: nobody typed it. Its result is kept as any run's.
        val saver = inputData.getString(ScriptWorker.KEY_SAVER)
        // The run was asked for (typed, tapped, or as the screensaver), not a timer's or an event's.
        val interactive = inputData.getBoolean(ScriptWorker.KEY_INTERACTIVE, false)
        // The run may have been queued before a switch went off or the code changed. So the event, the item it needs
        // ([ScriptMeta.EVENT_USES]) and the apps its `@on notification` line names are checked again when the run starts.
        val on = event?.get("name") as? String
        // A sample event run from the editor was asked for, so it always runs.
        if (script != null && on != null && on in ScriptMeta.EVENTS && !interactive &&
            (!script.grants.runsOn(on) || (on == "notification" &&
                    !ScriptMeta.runsFor(ScriptMeta.parse(script.code).notificationApps, event?.get("pkg") as? String)))
        ) return true
        // What an event's run changes runs neither this script nor those that led to the event. A sample's run is yours.
        val chain = EventCauses.chainOf(
            script?.id, on, interactive, inputData.getLongArray(ScriptWorker.KEY_CHAIN)?.toSet().orEmpty()
        )
        // The same for a run the script set for itself: it may have waited in the queue for a network.
        if (script != null && on == PlannedRuns.USES && !interactive && !PlannedRuns.may(script)) return true
        // A pinned status line's refresh runs every few seconds while home shows it, and a widget's run
        // whenever its card is old. So what stays the same isn't reported again: an error shows once until
        // a run works, and a returned result isn't logged.
        val widgetRun = on == ScriptScheduler.WIDGET
        // Which of the script's widgets this run is for, when it is for one ([widgetOf]): the page
        // asked for it, or a tap on that widget's card started it. A tap's run is a run like any other
        // that you start, and its end is noted for the card too. Null: the run is for no widget.
        val forWidget = widgetOf(event)
        // The widget whose options the run reads and which `widget.show` fills. Every run that is
        // not for a further widget fills the first one, with the script's own options. A run that a
        // plugin's page starts is for the widget whose tap opened the page ([pageWidget]).
        val widgetId = (forWidget ?: pageWidget(event)).orEmpty()
        val refresh =
            script != null && (on == ScriptScheduler.REFRESH || widgetRun) && !interactive
        // A run Kolahal started by itself, on a timer, at a time or for an event: its error isn't
        // logged again while it stays the same ([OwnRuns]). All else of the run is reported as usual.
        val own = if (script != null && !interactive) OwnRuns.kind(on) else null
        val errors = KvStore(ctx, Stores.WORKER)
        val errorAt = when {
            refresh -> errorKey(script?.id, widgetId)
            script != null && own != null -> OwnRuns.errorKey(script.id, own)
            else -> null
        }
        val stamp = if (own != null) OwnRuns.stamp(own, script?.changedAt, java.time.LocalDate.now()) else ""
        val kept = errorAt?.let { errors.get(it) }
        val lastError = kept?.takeIf { it.startsWith(stamp) }?.removePrefix(stamp)
        var failed: String? = null
        // A switch that is off for the script stopped the run ([RunOutcome.switchOff]).
        var switchOff = false
        fun fail(text: String, context: LogContext) {
            // A timeout after a timeout is the same error, though the seconds the run had may differ ([limitSeconds]).
            val timedOut = "$name: timed out after "
            val same = text == lastError || (text.startsWith(timedOut) && lastError?.startsWith(timedOut) == true)
            failed = if (same) lastError else text
            if (!same && saver == null) logs.add(LogKind.ERROR, text, name, context)
        }
        // Keeps this run's error for the next run, or after a run that worked, none.
        fun keepError() {
            val now = failed?.let { stamp + it }
            if (errorAt != null && now != kept) errors.set(errorAt, now)
        }
        // A script with a screen of its own is a command only. Something still queued by itself (a timer set
        // before it declared the screen) doesn't run.
        if (script != null && ScriptMeta.isScreen(code) && inputData.getBoolean(
                ScriptWorker.KEY_SCHEDULED,
                false
            )
        ) {
            fail("$name ${ScriptMeta.SCREEN_ONLY}", LogContext.of(LogContext.SCRIPT to name))
            keepError()
            return true
        }

        val shared = share?.let { PluginShare.open(ctx, it) }
        if (share != null && shared == null) {
            fail("$name: what you shared is gone\nShare it again", LogContext.of(LogContext.SCRIPT to name))
            return true
        }

        // What a run left whose process was killed. Each run deletes its own files at its end.
        runCatching { RunFiles.clean(ctx) }
        val host = HostApi(
            ctx, name, script?.id,
            notifyEnabled = script?.notify ?: true,
            interactive = repl || interactive,
            byScript = inputData.getBoolean(ScriptWorker.KEY_BY_SCRIPT, false),
            from = from,
            grants = script?.grants,
            connects = script?.let { ScriptMeta.parse(it.code).connects },
            secrets = script?.let { s ->
                ScriptMeta.secrets(s.code)
                    .let { d -> HostApi.Secrets(d, SecretStore(ctx).usable(s.name, d)) }
            },
            options = script?.let { s ->
                ScriptOptions(ctx).values(
                    s.name,
                    ScriptMeta.options(s.code),
                    widgetId
                )
            }.orEmpty(),
            widget = script?.let { ScriptMeta.widget(it.code) },
            widgetId = widgetId,
            gives = script?.let { ScriptMeta.gives(it.code) }.orEmpty(),
            widgetIssue = script?.let { ScriptCheck.widgetKindIssue(it.code) },
            codeChangedAt = script?.let { it.changedAt ?: 0L },
            eventChain = chain,
            always24 = inputData.getBoolean(ScriptWorker.KEY_PICTURES, false),
            sample = script != null && com.mtwabpin.kolahal.pictures.Left.isSample(ctx, script.id),
            saver = saver,
            dataNames = script?.parsed?.takeIf(PluginSetup::needed)?.data,
        )
        host.job = currentCoroutineContext()[Job]
        host.handover = handover
        host.screens = handover != null
        // A form's run: form.error refuses the values, and the run's answer goes back to the sheet.
        val formRun = script != null && inputData.getBoolean(ScriptWorker.KEY_FORM, false)
        host.formRun = formRun
        val pageRun = script != null && inputData.getBoolean(ScriptWorker.KEY_PAGE, false)
        // With its page switched off ([PluginParts]), page.show returns false and the plugin writes to the log.
        // The run still ends as one that could open its page, so a page left loading shows what it wrote.
        host.pages = pageRun && script?.pageOn == true
        val engine = ScriptEngine.forLang(lang)
        val started = RunClock.now()
        val errorCtx = LogContext(
            (if (script != null) mapOf(LogContext.SCRIPT to script.name) else emptyMap()) +
                    (from?.let { mapOf(LogContext.FROM to it.toString()) } ?: emptyMap())
        )
        // Android stopped the run (the worker was canceled). It did not end by itself, so the card notes no end.
        var stopped = false
        // However the run ends, anything still in flight (a request, a timer) changes nothing after it.
        // This is also true when Android stops the run and this returns at once.
        val status = try {
            val most = ScriptWorker.TIMEOUT_MS + 2_000
            // A request that asked to wait longer moves the end, up to MAX_TIMEOUT_MS.
            val until = { host.stretchedTo + 2_000 }
            val given = if (shared != null) host.shared(shared) else host.withSample(event)
            val result = if (handover == null) ScreenRuns.limited(most, null, until) {
                engine.run(code, name, host, ScriptWorker.TIMEOUT_MS, repl, args, given, modules)
            } else ScreenRuns.limited(most, handover, until) {
                // Only its code has the limit of a run. Its screen goes on for as long as it shows.
                engine.run(code, name, host, ScriptWorker.TIMEOUT_MS, repl, args, given, modules)
            }
            // Stopped just as its code ended: its result and what it kept for its end belong to the run that comes again.
            currentCoroutineContext().ensureActive()
            host.flush()
            if (saver != null) {
                // Nothing to say.
            } else if (result != null && !refresh) {
                val shown = host.result(result)
                logs.add(
                    LogKind.OUTPUT,
                    shown,
                    name,
                    LogContext.of(LogContext.COPY to shown) + errorCtx.values
                )
            } else if (repl && host.effects == 0) {
                logs.add(LogKind.OUTPUT, "nil", name, errorCtx)
            } else if (script != null && host.effects == 0 && on != "action" && on != PluginPages.EVENT &&
                on != PluginShare.EVENT && on != com.mtwabpin.kolahal.notify.NotificationActions.EVENT &&
                on != ScriptScheduler.EVERY && interactive
            ) {
                // A run you started showed nothing (hn with no new stories, say). Say it finished, so
                // "Running hn…" isn't left without an answer. A button's run is left out: its line shows it done,
                // and so are a share's and a notification button's: a notice, or the notification that goes, says so.
                // The run that `follow` starts is one as on the timer, and `follow` says itself what came of it.
                logs.add(LogKind.INFO, "$name ran: nothing to show", name, errorCtx)
            }
            host.commit()
            if (saver != null && !host.screenShown) ScreenSession.NO_SCREEN else "ok in ${RunClock.now() - started}ms"
        } catch (e: CancellationException) {
            host.flush()
            // Only our own timeout is a script failure. WorkManager stopping the worker must propagate.
            if (e !is TimeoutCancellationException || host.canceled) {
                stopped = true
                throw e
            }
            fail("$name: timed out after ${limitSeconds(started, host.stretchedTo)}s", errorCtx)
            "timeout"
        } catch (e: Throwable) {
            host.flush()
            // The error is how a stopped run got out of its code ([HostApi.live], Lua's hook). It is no failure of the script's.
            if (host.canceled) {
                stopped = true
                throw CancellationException("$name was stopped").apply { initCause(e) }
            }
            // What stopped the run is recorded where it happened: Lua's hook or a host call that waits
            // ([HostApi.stoppedBy]), or QuickJS's interrupt. The error's text is the script's own.
            // A host call's timeout counts only when the error is still that one: a script that caught it
            // and then failed otherwise ends in its own error.
            val stop = if (e is com.dokar.quickjs.QuickJsInterruptedException) RunStop.Timeout
            else host.stoppedBy?.takeUnless {
                it == RunStop.Timeout && !e.message.orEmpty().contains("plugin timed out")
            }
            val outcome = runOutcome(
                name,
                e,
                stop,
                repl,
                host::redact,
                errorLine = { errorLine(it, lang, name, host.failedCall) },
                timeoutS = limitSeconds(started, host.stretchedTo),
                modules = modules.keys,
                place = {
                    errorPlace(placed(it.message.orEmpty(), host.failedCall), (it as? com.dokar.quickjs.QuickJsException)?.stack, lang, name, modules.keys)
                },
                ext = lang.ext)
            // An item not decided yet stopped it: the offer to allow it, below, is the only line.
            if (outcome.switchOff && askedInstead(stop, host.undecided, asks = script != null && interactive)) failed = outcome.line
            else fail(outcome.line, if (outcome.extra.isEmpty()) errorCtx else errorCtx + outcome.extra)
            switchOff = outcome.switchOff
            outcome.status
        } finally {
            host.finish()
            // What it set last past a limit still counts. A stopped run comes again and says it then.
            if (!stopped) host.writeLast()
            // A stopped run starts again and takes the share then, unless its picture has gone with this run's files.
            if (!stopped || shared?.picture != null) share?.let { PluginShare.drop(ctx, it) }
            // Here, so it happens however the run ends: with a result, an error, a timeout, or stopped by Android.
            if (script != null) widgetEnd(
                ctx,
                host,
                noteEnd = forWidget != null,
                stopped,
                failed,
                switchOff
            )
            // A run that showed no page hands over what it wrote, so the page that waited for it says so.
            if (pageRun) {
                val json = host.pageJson
                val said = if (json == null) PluginPages.said(host.said(), failed) else emptyList()
                PluginPages.ended(ctx, name, args, json, widgetId, said, inputData.getString(ScriptWorker.KEY_PAGE_RUN), script?.id)
            }
        }
        // The sheet's answer: an error that ended the run, else what form.error said last.
        if (formRun && answer != null) {
            val error = failed
            answer.failed = error?.let { FormRuns.failedLine(it, name) }
            answer.refused = host.refusal.takeIf { error == null }
        }
        // A run you started asked for things nobody has allowed yet, and got empty answers. Offer to allow them.
        if (script != null && host.undecided.isNotEmpty() && interactive && saver == null) {
            ScriptAccess.askToAllow(ctx, name, host.undecided.toList(), "needs permission for")
        }
        keepError()
        script?.let {
            // If a refresh ended the same way as the last one, leave the script's row as it is. Writing it
            // every few seconds would make home read every script again. But a run stopped with its process has
            // left its own result there ([RunMarks.record]), which isn't so any more.
            if (refresh && failed == lastError && scripts.lastStatusOf(it.id) != RunMarks.STOPPED) return@let
            scripts.recordRun(it.id, status)
            // The run's lines went out before its result was stored. Without this, home could show the previous run.
            logs.touch()
        }
        if (host.notifyBlocked && saver == null) reportNotifyBlocked(ctx, logs, name)
        logs.trimIfWritten()
        return true
    }

    /** A run you started of [script], which isn't set up yet: a line in the log says so, and what waits for the run is told. */
    private fun notSetUp(ctx: Context, inputData: Data, script: Script, answer: FormAnswer?) {
        // Home shows no screensaver then, and nobody typed it.
        if (inputData.getString(ScriptWorker.KEY_SAVER) != null) return ScriptRepository.get(ctx).recordRun(script.id, ScreenSession.NO_SCREEN)
        val (line, context) = PluginSetups.line(script)
        val from = inputData.getLong(ScriptWorker.KEY_FROM, -1L).takeIf { it >= 0 }
        LogRepository.get(ctx).add(
            LogKind.INFO, line, script.name,
            context + (from?.let { mapOf(LogContext.FROM to it.toString()) } ?: emptyMap()),
        )
        if (inputData.getBoolean(ScriptWorker.KEY_FORM, false)) answer?.failed = line.substringBefore('\n')
        if (inputData.getBoolean(ScriptWorker.KEY_PAGE, false)) PluginPages.ended(
            ctx, script.name, inputData.getNullableStringArray(ScriptWorker.KEY_ARGS)?.filterNotNull().orEmpty(), null, "",
            listOf(line.substringBefore('\n')), inputData.getString(ScriptWorker.KEY_PAGE_RUN), script.id,
        )
    }

    /**
     * The end of a script's run, for the widget the run filled ([HostApi.widgetKey]).
     * - What the run set last with `widget.show` or `widget.clear` is stored. After a run that [failed]
     *   or that Android [stopped], a step on the way isn't, and the card goes back to what it showed
     *   before the run ([RunWidget.end]).
     * - [noteEnd], after a run for the widget: one the widgets page asked for, or one a tap on the
     *   widget started. The card says when its last such run failed ("Failed 10:42"), and forgets it
     *   after one that works. So the time and [failed] are noted. With [switchOff], a switch that is
     *   off for the script stopped the run, and that is noted too. A switch that waits for its script
     *   stops waiting then, whether or not the run showed anything. A stopped run did not end by
     *   itself, so it is not noted.
     * - Both only while the widget is still placed: one removed during the run keeps nothing.
     * - Then one message goes to that widget's card, if the run stored something here or showed
     *   something on the way. Most runs send this one only.
     * Nothing here throws: it runs while the run's own result or error is on its way out.
     */
    internal fun widgetEnd(
        ctx: Context,
        host: HostApi,
        noteEnd: Boolean,
        stopped: Boolean = false,
        failed: String? = null,
        switchOff: Boolean = false
    ) {
        val states = com.mtwabpin.kolahal.widgets.WidgetStates
        val key = host.widgetKey
        val content = host.runWidget.end(failed != null, stopped)
        val note = noteEnd && !stopped
        val stored = (content != null || note) && runCatching {
            val placed = host.widgetPlacedNow()
            if (placed) {
                val current = host.codeIsCurrent()
                if (content?.json != null) states.putEncoded(ctx, key, content.json, current, content.at)
                else if (content != null) states.clear(ctx, key)
                if (note) states.ran(ctx, key, failed, switchOff, current)
            }
            placed
        }.getOrDefault(false)
        if (stored || host.runWidget.shown) states.ended(ctx, key)
    }

    /**
     * Which of a script's widgets a run with this [event] is for: "" for its first widget, or a
     * further widget's id. Null when the run is for no widget.
     * - A run is for a widget when the widgets page asked for it (`event.name` is "widget"), or when
     *   a tap on a card started it (the card puts `widget = true` in the tap's event).
     * - Only such a run reads [ScriptScheduler.INSTANCE], and only an id of the allowed form counts.
     *   The main process builds these events. A script can't set the field for its own run.
     */
    internal fun widgetOf(event: Map<*, *>?): String? {
        val name = event?.get("name")
        if (name != ScriptScheduler.WIDGET && !(name == "action" && event["widget"] == true)) return null
        return (event[ScriptScheduler.INSTANCE] as? String)?.takeIf(WidgetRef.ID::matches)
            .orEmpty()
    }

    /**
     * The further widget a run that a plugin's page started is for ([PluginPages.event]): the one
     * whose tap opened the page. Null for any other run, and for a page of the first widget or of
     * `gui`. Such a run reads that widget's options and fills it, but is no widget's run: its end
     * isn't noted on the card ([widgetOf]).
     */
    internal fun pageWidget(event: Map<*, *>?): String? {
        if (event == null || event["name"] != PluginPages.EVENT) return null
        return (event[ScriptScheduler.INSTANCE] as? String)?.takeIf(WidgetRef.ID::matches)
    }

    /**
     * The key of the last error of a script's quiet runs, in [Stores.WORKER]: the same error is
     * logged once, until a run works. Each further widget has its own (`refresh-error:12#2`), so
     * one widget's failed run does not hide another's.
     */
    internal fun errorKey(scriptId: Long?, widgetId: String): String =
        "refresh-error:" + WidgetRef(scriptId.toString(), widgetId).key

    /**
     * The source line of a script error. Lua messages carry `name:LINE:`, but for those of Kolahal's calls, whose line
     * is in [failed]; QuickJS exceptions carry a line number.
     */
    internal fun errorLine(e: Throwable, lang: ScriptLang, name: String, failed: FailedCall?): Int? = when (lang) {
        ScriptLang.LUA -> Regex("(?:^|\\s)${Regex.escape(name)}:(\\d+):").find(placed(e.message.orEmpty(), failed))
            ?.groupValues?.get(1)?.toIntOrNull()
        // Saved JS scripts are wrapped in one extra line (the async function header).
        ScriptLang.JS -> (e as? com.dokar.quickjs.QuickJsException)?.lineNumber?.minus(1)
            ?.takeIf { it > 0 }
    }

    /** Logs one "tap to allow" line per day when notifications are blocked, instead of one per blocked call. */
    private fun reportNotifyBlocked(context: Context, logs: LogRepository, name: String) {
        val store = KvStore(context, Stores.WORKER)
        val today = java.time.LocalDate.now().toString()
        if (store.get("notify-blocked") == today) return
        store.set("notify-blocked", today)
        logs.add(
            LogKind.ERROR,
            "$name: notifications are blocked\nTap to allow them",
            name,
            LogContext.of(LogContext.RUN to "allow send-notifications")
        )
    }
}
