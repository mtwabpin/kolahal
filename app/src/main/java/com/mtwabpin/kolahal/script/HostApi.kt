// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.os.Build
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.notify.NotificationActions
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PageText
import com.mtwabpin.kolahal.widgets.PlacedIds
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.ShaderCard
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Headers.Companion.toHeaders
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

/**
 * The launcher-side API exposed to scripts. It doesn't depend on the engine: the Lua and JS bindings
 * both turn their arguments into these calls, so scripts behave the same in either language.
 *
 *   log(title, body, ctx)       -> add a line to the terminal: a bold title, a muted body (ctx sets tap / long-press actions)
 *   logs(titles)                -> one title line per item
 *   notify(title, body, ctx)    -> post a notification (if enabled for the script)
 *   http.get(url, headers)      -> { status, ok, body, headers }
 *   http.request(opts)          -> same, opts = { url, method, body, headers, contentType, timeout, auth, save, file };
 *                                  a saved answer has { file, size } too ([Sending], [RunFiles])
 *   rss.fetch(url) / rss.parse(xml) -> { title, link, icon, items = [{ title, link, id, date, summary,
 *                                    image, author, duration, comments, time }] }
 *   rss.fresh(url)              -> like fetch, but only items that no earlier call returned
 *   store.get(key) / store.set(key, value) -> persistent strings, per script
 *   device.dnd() / device.setDnd(mode), device.work() / device.setWork(on) -> Do Not Disturb, the work profile
 *   shader.play(name, seconds?) -> a one-off shader over home
 *   shader.give(name, value) -> a value that shaders' parameters can follow
 *   shader.redraw()          -> home's shader and the live wallpaper show another moment, while they are kept still
 *   shader.picture(opts)     -> { file, size }: a picture of a shader with a few words ([shaderPicture])
 *   widget.show(desc) / widget.clear() -> this script's widget on the widgets page
 *   web.open(url)               -> open a web link, in a run you started ([WebOpen])
 *   termux.run(line, opts)      -> { stdout, stderr, code }: a command line run in Termux ([termuxRun])
 *   http.base64(file)           -> a mark for a request's body, where the file goes as Base64 ([httpBase64])
 *   db.query(sql, params) / db.exec(sql, params) / db.batch(sql, rows) / db.transaction(fn) / db.size() / db.export(save)
 *   db.load(file, sql, fields) / setup.step(text, done, total) — in a setup (@setup); db.read(file) — a data file (@data)
 *                               -> this script's own SQLite database ([RunDb])
 *   backup.text()               -> the whole backup as JSON text, once a run ([backupText])
 *   backup.zip() / backup.files() -> the backup with the plugins' databases, as a zip or as its files ([backupZip])
 *   schedule.at(t, opts) / schedule.list() / schedule.cancel(id) -> this script's own next runs ([scheduleAt])
 *   files.list() / files.read(name) / files.write(name, text) / files.delete(name) -> this script's own folder ([filesList])
 *   files.zip(save, entries)    -> a zip of files and texts, in its folder or for this run ([filesZip])
 *   wallpaper.set(file, opts)   -> a picture as the wallpaper ([wallpaperSet])
 *   todos.add(text, opts) / notes.add(text, opts) / reminders.add(text, time, opts) -> the new one's id ([PluginItems])
 *   json.encode(v) / json.decode(s)
 */
class HostApi(
    internal val context: Context,
    val scriptName: String,
    private val scriptId: Long?,
    private val notifyEnabled: Boolean,
    /** The run isn't a timer's, an event's or a refresh's: it was typed, tapped, sent ([byScript]) or run as the screensaver ([saver]). [started] says whether a person did. */
    private val interactive: Boolean = false,
    /** Another script's launcher.run, or a rule, started this run. It may not send commands itself, so scripts can't start each other without end. */
    private val byScript: Boolean = false,
    /** What the script declares and the user allows ([ScriptAccess]). Null for code typed at the prompt, which may use anything. */
    private val grants: ScriptAccess.Grants? = null,
    /** The hosts its requests may go to, from its `@connects` lines ([ScriptMeta.connects]). Null for code typed at the prompt, which may reach any. */
    private val connects: ScriptMeta.Connects? = null,
    /** The script's `@secret` names and the values you set for them ([SecretStore]). Null for code typed at the prompt. */
    secrets: Secrets? = null,
    /** The line of the typed command that started this run. The run's lines are that command's output. */
    from: Long? = null,
    /** Its `@option`s with your values or their defaults ([ScriptOptions]). This is the `options` table. */
    val options: Map<String, String> = emptyMap(),
    /** Its `@widget` line ([ScriptMeta.widget]). Null when it has none: then `widget.show` is an error. */
    private val widget: ScriptMeta.Widget? = null,
    /**
     * Which of the script's widgets this run fills ([WidgetRef.id]): "" for its first widget, which
     * every run fills that is not for a further one. [options] are that widget's.
     */
    private val widgetId: String = "",
    /** The names on its `@gives` line ([ScriptMeta.gives]): what `shader.give` takes. */
    private val gives: List<String> = emptyList(),
    /**
     * What the editor says about its `@widget` line when the line is there and its kind isn't one
     * ([ScriptCheck.widgetKindIssue]). [widget] is null then, and `widget.show` says this.
     */
    private val widgetIssue: String? = null,
    /** When the code this run has was last changed, 0 for never ([ScriptRepository.changedAtOf]). Null: not known, and it counts as current. */
    private val codeChangedAt: Long? = null,
    /** In a run that an event started: the ids of its script, and of those whose event runs led to the event ([EventCauses]). Empty in any other run. */
    internal val eventChain: Set<Long> = emptySet(),
    /** Times are written on the 24-hour clock whatever `clock.24h` says: a run whose page or widget is pictured ([ScriptScheduler.runForPictures]). */
    private val always24: Boolean = false,
    /**
     * A run of a plugin that is here only for its pictures ([com.mtwabpin.kolahal.pictures.Left.isSample]). It may read what it was allowed,
     * and changes nothing that stays when it is gone: `todos.setDone`, `web.open` and `shader.redraw` do nothing.
     */
    internal val sample: Boolean = false,
    /** Set for a run as the screensaver ([ScriptWorker.KEY_SAVER]): home knows its screen by this, and the run logs nothing. */
    private val saver: String? = null,
    /** The names on its `@data` line, for a plugin that is set up ([PluginSetup]): it has the `data` database then. Null for any other. */
    private val dataNames: List<String>? = null,
    /** Set for a setup run ([SetupRun]), to what `setup.step` says: only such a run writes to `data`. */
    private val setup: SetupSteps? = null,
) {
    class Secrets(val declared: List<ScriptMeta.Secret>, val values: Map<String, String>)

    /**
     * A person started this run ([startedByPerson]). `launcher.run` and `web.open` work only then, and only then
     * `wallpaper.set` and `shader.redraw` may be used as often as the run asks.
     */
    private val started = startedByPerson(interactive, byScript, saver)

    /** When the run must end ([startClock]), on [RunClock] as every time here. Host calls that wait stop by then. */
    @Volatile
    private var deadline = Long.MAX_VALUE
    private var timeoutS = 0L

    /** When the run started ([startClock]); a stretched run ends by [MAX_RUN_MS] after it. */
    private var startedAt = 0L

    /** Whether a request may stretch the run ([stretchFor]): in the run's code, not in a call of its screen. */
    private var mayStretch = false

    /**
     * Where a request that asked to wait longer (`timeout`) moved the end of the run, or 0 while none
     * has. The other guards of the run (Lua's hook, [RunWatchdog], the worker) end it no earlier than this.
     */
    @Volatile
    var stretchedTo = 0L
        private set

    /**
     * The engine calls this when the run starts, and before each call of its screen ([screenCall]
     * true). A screen's call keeps its own limit: a request there can't stretch it.
     */
    fun startClock(timeoutMs: Long, screenCall: Boolean = false) {
        timeoutS = timeoutMs / 1000
        val now = RunClock.now()
        deadline = now + timeoutMs
        stretchedTo = 0L
        mayStretch = !screenCall
        if (!screenCall) startedAt = now
    }

    /**
     * A request is about to wait up to [waitMs]: if the run ends sooner, it ends later, enough for the
     * wait and [STRETCH_AFTER_MS] of the script's own work after it, at most [MAX_RUN_MS] from its start.
     */
    @Synchronized
    private fun stretchFor(waitMs: Long) {
        if (!mayStretch) return
        val to = stretchedEnd(RunClock.now(), waitMs, deadline, startedAt)
        if (to > deadline) {
            deadline = to
            stretchedTo = to
            timeoutS = (to - startedAt) / 1000
        }
    }

    /** Stops the run as its timeout would. Lua's guards don't let a script catch this message. */
    private fun timedOut(): Nothing {
        stopForTimeout()
        throw IllegalStateException("plugin timed out after ${timeoutS}s")
    }

    /**
     * What stopped this run, recorded where it happened: its time was up, or a switch was off. Null
     * while nothing has. The worker reports the run's end from this, not from the error's text.
     */
    @Volatile
    var stoppedBy: RunStop? = null
        private set

    /**
     * The call of this API that failed last in Lua code, with its place: the error's text has none ([LuaEngine]). It stays
     * after the plugin caught the error, so it counts only for an error with the same text ([placed]).
     */
    @Volatile
    internal var failedCall: FailedCall? = null

    /** Records that the run's time was up. Lua's hook calls this as it stops the run, and so do host calls that wait. */
    fun stopForTimeout() {
        stoppedBy = RunStop.Timeout
    }

    /** The time left in the run, for host calls that wait (sleep, a request). If no time is left, the run stops. */
    private fun remainingMs(): Long =
        (deadline - RunClock.now()).takeIf { it > 0 } ?: timedOut()

    /** `sleep(seconds)`, for the [ms] that [sleepMs] makes of them: never past the end of the run. */
    fun sleep(ms: Long) {
        runWidget.goesOn()
        val wait = ms.coerceIn(0, SLEEP_MAX_MS)
        val left = remainingMs()
        Thread.sleep(minOf(wait, left))
        // Android may have stopped the run meanwhile.
        live()
        if (wait >= left) timedOut()
    }

    /** JavaScript's `await sleep(seconds)`. The same, but it doesn't hold a thread. */
    suspend fun sleepAsync(ms: Long) {
        runWidget.goesOn()
        val wait = ms.coerceIn(0, SLEEP_MAX_MS)
        val left = remainingMs()
        kotlinx.coroutines.delay(minOf(wait, left).milliseconds)
        if (wait >= left) timedOut()
    }

    /** The coroutine this run is in. The worker sets it; null for a run without one. */
    @Volatile
    internal var job: Job? = null

    /**
     * Android stopped the run. WorkManager starts it again later, so from here on it may change
     * nothing: that would be done twice. Its code can't always be stopped at once (Lua's hook looks every
     * ten thousand instructions, and a `sleep` or a request holds its thread), so [live] refuses its calls.
     */
    internal val canceled: Boolean get() = job?.isCancelled == true

    /** Set when the run has ended (by the worker, whatever the outcome). */
    @Volatile
    private var finished = false

    /**
     * The run has ended or was stopped ([canceled]). After that, a request or a timer still in
     * flight changes nothing: no store write, status, notification or line.
     */
    val over: Boolean get() = finished || canceled

    /** The run is over. Its files go, a request that saves or sends one ends, and a transaction still open is undone. Called more than once: the engine may call it before the worker. */
    fun finish() {
        finished = true
        fileCalls.forEach { it.cancel() }
        runDb.close()
        runFiles.close()
    }

    /** Throws when the run is over or its time is up: what copies a file asks between its parts. */
    private fun goesOn() {
        live()
        remainingMs()
    }

    /** What this run saved for itself, and files on their way to or from its folder ([RunFiles]). */
    private val runFiles = RunFiles.of(context)

    /** The files that stand in for `http.base64`'s marks. */
    private val fileMarks = FileMarks()

    /** This run's use of its plugin's own database ([RunDb]). Code typed at the prompt has one for all of it, as it has a store. */
    private val dbId = scriptId ?: PluginDb.PROMPT
    private val runDb = RunDb(
        context, dbId, exists = { ScriptRepository.get(context).accessOf(dbId) != null }, remaining = ::remainingMs,
        data = dataNames?.let {
            if (setup != null) RunData(PluginDataFiles.building(context, dbId), writes = true) else RunData(PluginDataFiles.database(context, dbId), writes = false)
        },
    )

    /** Whether a statement of a setup goes on, which may sort all the rows of a table in memory: the watch on that allows more then ([RunWatchdog]). */
    internal val fillsData: Boolean get() = isSetup && runDb.busy

    /** Whether this run is the plugin's setup. */
    internal val isSetup: Boolean get() = setup != null

    /** Stops the statement that goes on, if there is one: the setup was canceled ([SetupRun]). */
    internal fun stopStatement() = runDb.stop()

    /** The requests under way that save or send a file. They may take as long as the run, so its end stops them. */
    private val fileCalls: MutableSet<okhttp3.Call> = ConcurrentHashMap.newKeySet()

    /** Throws once the run is [over]. Every call that changes or sends something asks first. */
    internal fun live() {
        if (finished) throw IllegalStateException("$scriptName has finished running")
        // Lua's guards don't let a script catch an error with these words, as at a timeout.
        if (canceled) throw IllegalStateException("plugin timed out: Android stopped it")
    }

    /** This run's secrets: their marks, where a mark becomes its value, and the masking ([RunSecrets]). */
    private val runSecrets = RunSecrets(secrets)

    /** `secrets.get(name)`: a mark that stands for the value of a declared `@secret` name, never the value itself ([RunSecrets.mark]). */
    fun secretGet(name: String): String? = runSecrets.mark(name)

    /** [text] with this run's marks replaced by their values, for a request to [url]'s host, where that is allowed ([RunSecrets.fill]). */
    internal fun fillSecrets(text: String, url: okhttp3.HttpUrl): String =
        runSecrets.fill(text, url)

    /** [text] with this script's secrets masked, both values and marks. So nothing a run shows ever shows a key. */
    fun redact(text: String): String = runSecrets.redact(text)

    /** [e] as the script may see it: with this script's secrets masked in its message ([RunSecrets.masked]). */
    fun masked(e: Throwable): Throwable = runSecrets.masked(e)

    /**
     * Private data is only for scripts that declare it. If the script didn't declare it, that is a
     * mistake in the script, and this throws. If the user switched it off, this returns false: the
     * caller answers with an empty result, or stops the run where an empty answer would mislead ([deny]).
     */
    internal fun may(what: String, call: String): Boolean {
        val g = grants ?: return true
        if (what !in g.declared) throw undeclared(call, what)
        // Its files are left out: their error has the tap to allow them, and allowing takes a folder too ([folder]).
        if (!g.allows(what) && what in g.undecided && !ScriptAccess.needsFolder(what)) undecided += what
        return allowsNow(what)
    }

    /**
     * Whether the run may use [item] at this moment: it could when it started, and its switch is still on. You may turn one
     * off while the run waits for the web, or while its screen is open. So the switch is read from the database at each call
     * ([ScriptRepository.accessOf]), as home changes it in another process. A plugin that was deleted may use nothing.
     * Whatever depends on a switch asks here, and not [grants], which are those of the run's start.
     */
    private fun allowsNow(item: String): Boolean {
        val g = grants ?: return true
        if (!g.allows(item)) return false
        if (scriptId == null) return true
        return ScriptRepository.get(context).accessOf(scriptId)?.let { g.with(it).allows(item) } ?: false
    }

    /** The language of the code this run has. The engine sets it, and an error that names a line to add writes it that way. */
    internal var lang = ScriptLang.LUA

    /** The error of [call] without the `@uses` line it needs, with that line. */
    private fun undeclared(call: String, what: String) =
        IllegalStateException("$call needs a `${ScriptCheck.usesLine(lang, what)}` line\nAdd it at the top of the plugin")

    /**
     * `allowed(what)` for scripts: whether the user lets this script use [what]. For "widget" it says what `widget.show`
     * returns: whether the widget this run fills is placed, which isn't so when only another of the script's widgets is.
     */
    fun allowed(what: String): Boolean {
        if (grants == null) return true
        val item = what.trim().lowercase()
        return if (item == ScriptAccess.WIDGET) widgetPlacedNow() else allowsNow(item)
    }

    /** Items that are declared, not yet decided, and asked for in this run. The worker offers to allow them. */
    val undecided = LinkedHashSet<String>()

    /** Stops the run at [call] when it has no internet: it doesn't declare it, or its switch is off. */
    private fun needInternet(call: String) {
        if (!may(ScriptAccess.INTERNET, call)) deny(ScriptAccess.INTERNET, "internet is off for this plugin")
    }

    /** Whether this run said that a link was left out ([linkLeftOut]). */
    private var saidLeftOut = false

    /**
     * Whether this run made a link with `fmt.link`: only then is a link left out of a text worth a line, as Markdown
     * may come from anywhere.
     */
    internal var madeLink = false

    /**
     * [link] was left out, as this run may not use it. Without the `@uses` line for the internet, says so once a run,
     * with the line. With one that nobody decided on yet, the worker offers to allow it ([undecided]).
     */
    private fun linkLeftOut(link: String) {
        val g = grants ?: return
        if (Net.webUrl(link) == null) return
        if (ScriptAccess.INTERNET in g.undecided) undecided += ScriptAccess.INTERNET
        if (ScriptAccess.INTERNET in g.declared || saidLeftOut) return
        saidLeftOut = true
        logError("Left a link out\nLinks need a `${ScriptCheck.usesLine(lang, ScriptAccess.INTERNET)}` line")
    }

    /** Stops the run because [item] is switched off. The worker says so, with a tap to allow it. */
    private fun deny(item: String, message: String): Nothing {
        stoppedBy = RunStop.Denied(item, message)
        throw java.io.IOException(message)
    }

    /**
     * Stops the run when [host] isn't one that its `@connects` lines list ([connects]). Every request
     * the script makes is checked here: `http`, `rss`, each redirect of one, and a picture that a
     * line or its widget asks home to fetch. A link that a person taps, and `web.open`, send nothing
     * of the script's, so they aren't.
     */
    private fun reach(host: String) {
        val allowed = connects ?: return
        if (allowed.allows(host)) return
        val message = "$scriptName can't reach $host"
        stoppedBy = RunStop.Unlisted(host, allowed.hosts, message)
        throw java.io.IOException(message)
    }

    /** [link]'s host, when it is a web address, checked as a request's ([reach]). */
    private fun reachLink(link: String) {
        link.toHttpUrlOrNull()?.let { reach(it.host) }
    }

    private val logs = LogRepository.get(context)
    private val store = KvStore(context, scriptId?.let(ScriptRepository::scopeOf) ?: Stores.PROMPT)

    /** Visible side effects (log lines, status, notifications). A REPL run with none prints "nil". */
    var effects = 0
        private set

    /** A notify() call was dropped because notifications are blocked. The worker reports this once. */
    var notifyBlocked = false
        private set

    private val baseCtx: Map<String, String> =
        (if (scriptId != null) mapOf(LogContext.SCRIPT to scriptName) else emptyMap()) +
                (from?.let { mapOf(LogContext.FROM to it.toString()) } ?: emptyMap())

    /**
     * The run's lines on their way to the log ([RunLog]): batched, held to the run's limits
     * ([MAX_LINES_PER_RUN], [MAX_CHARS_PER_RUN]), and open to `line.set` ([setLine]).
     */
    private val runLog = RunLog(
        scriptName,
        baseCtx,
        over = { over },
        // The lines of a stopped run for pictures would come after the plugin and its lines were taken away.
        // The screensaver's run writes none.
        write = { lines -> if (saver != null || (sample && canceled)) null else logs.addAll(lines) },
        change = { logs.updateAll(it) })

    /** Writes buffered lines, and the changes to lines already written. The worker calls this when the run ends (success or failure). */
    fun flush() = runLog.flush()

    /**
     * What the run set last past a limit of its own goes out: its status line and its shader values ([RunWrites]), and its
     * lines ([RunLog.end]). The worker calls this once at the end of the run, after [finish], but not for a run that
     * Android stopped, which comes again. It never throws: the run's own end is on its way out.
     */
    internal fun writeLast() {
        for (write in listOf(statusWrites::end, gaveValues::end, runLog::end)) {
            runCatching { write() }.onFailure { android.util.Log.w("Kolahal", "a run's last write failed", it) }
        }
    }

    /** The words of this run's first lines ([RunLog.said]), for a page the run was to fill and didn't. */
    internal fun said(): List<String> = runLog.said()

    /**
     * `log(title, body?, ctx?)`: a bold title line, with [body] (any number of lines) muted under it.
     * Returns the line's number for `line.set` ([setLine]), or 0 when it isn't logged (past the run's limits).
     */
    fun log(raw: String, body: String? = null, ctx: Map<*, *>? = null): Int {
        effects++
        val (text, lineCtx) = lineOf(raw, body, ctx)
        return runLog.add(LogKind.SCRIPT, text, lineCtx)
    }

    /** A script line's text and context, as [log] stores them: links checked ([safeLinks]), secrets masked, only the context a script may set. */
    private fun lineOf(raw: String, body: String?, ctx: Map<*, *>?): Pair<String, LogContext> {
        val text = redact(safeLinks(raw))
        val under = body?.let { redact(safeLinks(it)) }?.takeIf { it.isNotEmpty() }
        val title = mapOf(LogContext.TITLE to "1") + (under?.let { mapOf(LogContext.BODY to it) }
            ?: emptyMap())
        val values = baseCtx + title + safeCtx(
            ctx,
            listOfNotNull(text, under).joinToString("\n")
        ).entries.associate { (k, v) -> redact(k) to redact(v) }
        // Kept only as long as the log keeps them, cut after secrets are masked. The log cuts them the same way
        // (one character over is enough for its "…"). The line is kept for line.set, and a run could otherwise
        // hold 500 lines of megabytes each.
        return text.take(LogRepository.MAX_FIELD + 1) to LogContext(values.mapValues { (_, v) ->
            v.take(
                LogRepository.MAX_FIELD / 4 + 1
            )
        })
    }

    /**
     * `line.set(title, body?, ctx?)` on line [number] of this run (what `log` returned): the line
     * changes in place, where it is in the log. [markdown]: it was logged with `md.log`, so the new
     * text is Markdown too.
     * - It works only during the run. After the run, the line stays as it was last set.
     * - A run can change its lines [MAX_SETS_PER_RUN] times. After that, each line gets its last change
     *   when the run ends ([writeLast]). Changes after the run's limits were reached are ignored.
     * - Changes are written together with new lines, at most about every 300 ms, and before a request.
     */
    fun setLine(
        number: Int,
        markdown: Boolean,
        raw: String,
        body: String? = null,
        ctx: Map<*, *>? = null
    ) {
        live()
        // The line is found first, then its new text is checked (links, secrets), then it is changed ([RunLog.set]).
        runLog.set(number) {
            if (markdown) lineOf(
                Markdown.inline(redact(raw)),
                body?.let { Markdown.block(redact(it)) },
                ctx
            ) else lineOf(raw, body, ctx)
        }
    }

    /**
     * [text] with each link (`fmt.link`, `[text](url)` in `md.log`) checked as a line's `url` is
     * ([safeCtx]): only web links, none with internet switched off for the script, and none that
     * carries a secret anywhere but the sites its `@secret` line names. A link that fails keeps its
     * text, as plain text. One made with `fmt.link` may say why ([linkLeftOut]).
     */
    private fun safeLinks(text: String): String = StyledText.mapLinks(text) { link ->
        safeWebUrl(link).also { if (it == null && madeLink) linkLeftOut(link) }
    }

    /**
     * [link], if a link from this script may leave the phone: a tap opens it in another app, and home
     * fetches a picture as soon as its line shows. So:
     * - only web links (http and https), not upi:, tel:, intent: …;
     * - none with internet switched off for this script;
     * - like a request, none that carries a secret to a site other than those its `@secret` line
     *   names, or over plain http. That stops the run ([RunSecrets.check]).
     * Null when the link may not be used. Used for links in text, a line's `url` and `image`, and a notification's link.
     */
    private fun safeWebUrl(link: String): String? {
        val web =
            Net.webUrl(link)?.takeIf { allowsNow(ScriptAccess.INTERNET) }
                ?: return null
        web.toHttpUrlOrNull()?.let { runSecrets.check(it.host, listOf(web), it.isHttps) }
        return web
    }

    /**
     * What the run returned, as its line in the log may show it: links checked as in any of its lines
     * ([safeLinks]), then secrets masked. A link that carries a secret to a wrong site stops the run.
     */
    fun result(text: String): String = redact(safeLinks(text))

    /** `logs(titles)`: one title line for each, with no bodies. */
    fun logs(titles: List<String>) = titles.forEach { log(it) }

    /**
     * `md.log(title, body?, ctx?)`: [log], with Markdown read in the title (styles) and the body
     * (styles and list items). Secrets are hidden first, so Markdown can't split one apart.
     */
    fun logMarkdown(title: String, body: String? = null, ctx: Map<*, *>? = null): Int =
        log(Markdown.inline(redact(title)), body?.let { Markdown.block(redact(it)) }, ctx)

    /** The 24-hour setting (`clock.24h`), read once a run, when a time is first written. */
    private val clock24: Boolean by lazy {
        always24 || com.mtwabpin.kolahal.data.SharedSettings.get(
            context,
            com.mtwabpin.kolahal.data.Keys.CLOCK_24H
        )
    }

    /**
     * This moment on this phone, with its time zone, its language and the 24-hour setting: what the
     * time words of `fmt` (`fmt.clock`, `fmt.day`, `fmt.ago`) are seen from, so they match the
     * app's own screens.
     */
    fun now(): TimeFormats.Now = TimeFormats.Now.system(clock24)

    /**
     * `ctx.actions`, as stored ([LogContext.ACTIONS]), for a saved script's line only: code typed at
     * the prompt has no script for a tap to run. [lineActions] reads them.
     */
    private fun actionsJson(raw: Any?): String? {
        if (raw == null || scriptId == null) return null
        return lineActions(raw, ::redact)
    }

    /**
     * The context a script may attach to its lines. Launcher-internal keys (tap-to-run commands,
     * script identity, app grids, error lines) are dropped, so a script can't plant a one-tap `clear all`.
     */
    private fun safeCtx(ctx: Map<*, *>?, text: String): Map<String, String> {
        // Keep only what a script's line may carry, so a key added to the launcher later stays out of reach.
        val m = Json.toStringMap(ctx).filterKeys { it in SCRIPT_CTX }.toMutableMap()
        // An item of a list (ctx.gap): true or 1 asks for the gap above the line; anything else is dropped.
        m[LogContext.GAP]?.let {
            if (it == "true" || it == "1") m[LogContext.GAP] = "1" else m.remove(LogContext.GAP)
        }
        // Buttons: only on a saved script's line, since a tap runs that script again.
        actionsJson(ctx?.get("actions"))?.let { m[LogContext.ACTIONS] = it }
        // Home opens the link on a tap, and fetches the picture as soon as the line shows: so the
        // picture's host must be one the script may reach.
        for (key in listOf(LogContext.URL, LogContext.IMAGE)) {
            val link = m[key] ?: continue
            safeWebUrl(link)?.let {
                if (key == LogContext.IMAGE) reachLink(it)
                m[key] = it
            } ?: run {
                m.remove(key)
                linkLeftOut(link)
            }
        }
        m[LogContext.COPY]?.let {
            if (!honestCopy(
                    it,
                    text,
                    m[LogContext.URL]
                )
            ) m.remove(LogContext.COPY)
        }
        return m
    }

    /**
     * "Copy text" must copy what the line shows: all or part of it, the whole text of a line cut
     * short with "…", or its link. Otherwise a line could show one address and copy another.
     */
    private fun honestCopy(copy: String, text: String, url: String?): Boolean {
        // The link as given, or as it was normalized (with a trailing / added). webUrl is null for
        // anything that isn't a link, so on a line with no link it must not count as a match.
        if (url != null && (copy == url || Net.webUrl(copy) == url)) return true
        // Compare the texts as they read, ignoring styles and list marks.
        fun bare(s: String) = StyledText.plain(s).filterNot { it.isWhitespace() || it == ',' }
        val c = bare(copy)
        if (c.isEmpty()) return false
        if (bare(text).contains(c)) return true
        return text.trimEnd().endsWith("…") && c.startsWith(bare(text.trimEnd().removeSuffix("…")))
    }

    /** `console.error`, and calls the launcher refuses. They count with the run's other lines. */
    fun logError(text: String) {
        runLog.add(LogKind.ERROR, redact(text), LogContext(baseCtx))
    }

    /** This run is a form's ([FormRuns]): `form.error` refuses its values ([refusal]). The worker sets it. */
    internal var formRun = false

    /** What the run's last `form.error` said, in a form's run: the open sheet shows it ([FormRuns.Outcome.Refused]). */
    @Volatile
    internal var refusal: FormRuns.Outcome.Refused? = null
        private set

    /**
     * `form.error(message, field?)`. In a form's run ([formRun]) it refuses the values: the sheet
     * stays open with [message] under the field named [field] (or under its title). The last call
     * wins, and the script goes on unless it returns. In any other run it adds [message] to the log
     * as an error line, so code that a typed command shares with a form says the same thing.
     * A [field] that is no field's name ([FormField.NAME]) counts as none.
     */
    fun formError(message: String, field: String?) {
        live()
        val text = redact(message.trim()).ifEmpty { FORM_REFUSED }
        if (formRun) {
            refusal = FormRuns.Outcome.Refused(
                text.takeWhole(MAX_REFUSAL),
                field?.trim()?.takeIf { FormField.NAME.matches(it) },
            )
            return
        }
        effects++
        logError(text)
    }

    /** The watchdog's last line before it stops the process. It is written at once, whatever the run logged. */
    fun logStopped(text: String) {
        flush()
        if (saver == null) logs.add(LogKind.ERROR, redact(text), scriptName, LogContext(baseCtx))
    }

    /** The watchdog's line about several runs, which is no single plugin's ([RunWatchdog]). */
    internal fun logForAll(text: String) {
        logs.add(LogKind.ERROR, redact(text))
    }

    /** The notifications this run has posted (or tried to post). */
    private var notifications = 0

    fun notify(title: String, body: String, ctx: Map<*, *>? = null): Boolean {
        live()
        effects++
        flush() // earlier log lines appear before the notification
        val values = Json.toStringMap(ctx)
        // Read before anything returns, so a mistake in them shows also while notifications are off.
        val buttons = notifyButtons(ctx?.get("actions"), saved = scriptId != null)
        // With notifications off for this script, the script's own log lines already show the content.
        if (!notifyEnabled) return false
        // Android keeps about 50 notifications per app. A loop must not crowd out Kolahal's own reminders.
        if (++notifications > MAX_NOTIFY_PER_RUN) {
            if (notifications == MAX_NOTIFY_PER_RUN + 1) logError("notify: more than $MAX_NOTIFY_PER_RUN notifications in one run\nThe rest aren't posted")
            return false
        }
        // Opening the link sends what it holds to its site.
        val url = values[LogContext.URL]?.let { link -> safeWebUrl(link).also { if (it == null) linkLeftOut(link) } }
        val posted = Notifier.post(
            context,
            scriptName,
            StyledText.plain(redact(title)),
            StyledText.plain(redact(body)),
            url,
            plugin = scriptId?.let { NotificationActions.Plugin(it, scriptName) },
            // A link that may not be used leaves its button out, as a line's link is left out.
            buttons = buttons.mapNotNull { b ->
                if (b.url == null) b.copy(label = redact(b.label), args = redact(b.args.orEmpty()))
                else safeWebUrl(b.url)?.let { b.copy(label = redact(b.label), url = it) }
            },
        )
        if (!posted) notifyBlocked = true
        return posted
    }

    fun httpRequest(
        url: String,
        method: String = "GET",
        body: String? = null,
        /** [body] is a table or object that the binding wrote as JSON. It is sent as JSON unless told otherwise. */
        bodyIsJson: Boolean = false,
        contentType: String? = null,
        headers: Map<*, *>? = null,
        /** How long the request may wait, from `timeout` ([requestTimeoutMs]). Null: as long as any request. */
        timeoutMs: Long? = null,
        /** `auth`'s user and password ([basicAuth]), still with their secrets' marks. Null: no HTTP Basic auth. */
        auth: Pair<String, String>? = null,
        /** `save` ([saveOf]): where the answer goes. Null: it is the answer's `body`. */
        save: Save? = null,
        /** `file`: what to send as the body, a saved answer's `file` or a name in its folder. */
        file: String? = null,
        /** The call the plugin made, for the error that it needs the internet. */
        call: String = "http.request",
    ): Map<String, Any?> {
        live()
        runWidget.goesOn()
        flush() // show what was logged before a slow request
        // Don't return a made-up empty response: a script would take it for real data.
        needInternet(call)
        // A script names the site, not the server it lives on. A Host header of its own could send a request
        // (and a secret meant for the site) to another site behind the same address.
        if (Json.toStringMap(headers).keys.any { it.equals("Host", ignoreCase = true) }) {
            throw IllegalArgumentException("http: a request can't set its own Host header")
        }
        val target = url.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("not a web address: ${redact(url)}")
        reach(target.host)
        val m = method.uppercase()
        if (file != null && body != null) throw IllegalArgumentException("http.request takes body or file, not both")
        if (file != null && (m == "GET" || m == "HEAD")) throw IllegalArgumentException("http.request: a $m sends no file\nSet method, such as \"POST\" or \"PUT\"")
        if (save != null && m == "HEAD") throw IllegalArgumentException("http.request: a HEAD has nothing to save")
        // What the answer needs is checked before the request goes out: it may change something at its site.
        if (save is Save.Named) {
            PluginFiles.nameProblem(save.name)?.let { throw IllegalArgumentException(it) }
            val folder = folder("http.request's save with a name")
            opened { folder.clearParts() }
        }
        if ((listOf(url, contentType.orEmpty()) + listOfNotNull(auth?.first, auth?.second) + Json.toStringMap(headers).flatMap { listOf(it.key, it.value) }).any(fileMarks::isIn)) {
            throw IllegalArgumentException(ONLY_IN_BODY)
        }
        val sending = file?.let { sendingOf(it) }
        // From here on, the request holds the values, so anything it throws is masked.
        try {
            return sendFilled(url, target, method, body, bodyIsJson, contentType, headers, timeoutMs, auth, save, sending)
        } catch (e: Exception) {
            throw masked(e)
        } finally {
            if (sending?.copied == true) sending.file.delete()
        }
    }

    /** [httpRequest] after its address is read: the secrets go in, and the request goes out. */
    private fun sendFilled(
        url: String,
        target: okhttp3.HttpUrl,
        method: String,
        body: String?,
        bodyIsJson: Boolean,
        contentType: String?,
        headers: Map<*, *>?,
        timeoutMs: Long?,
        auth: Pair<String, String>?,
        save: Save?,
        sending: Sending?,
    ): Map<String, Any?> {
        // The secrets' values go in now, where the script put their marks, and only for their sites.
        val realUrl = fillSecrets(url, target)
        val realBody = body?.let { fillSecrets(it, target) }
        val given = Json.toStringMap(headers)
        val h = given.mapValues { fillSecrets(it.value, target) }.toMutableMap()
        // Its body then goes to no other host on a redirect ([Net.redirect]).
        val holdsSecret = realUrl != url || realBody != body || h != given
        // HTTP Basic auth from `auth`: its marks are filled as a header's are, under the same rules, before they are
        // joined and encoded ([RunSecrets.basicHeader]). A script can't encode a secret itself, as it only ever
        // holds the mark ([basicAuth]).
        auth?.let { (user, password) -> h["Authorization"] = runSecrets.basicHeader(user, password, target) }
        if (h.keys.none { it.equals("User-Agent", ignoreCase = true) }) h["User-Agent"] =
            Net.USER_AGENT
        val m = method.uppercase()
        // The body's type is, in order: `contentType`; else a Content-Type header (OkHttp replaces that
        // header with the body's type, so it must become the body's type); else JSON for a table; else text.
        // With no body, nothing replaces the header, so it is sent as it is.
        val typeHeader = h.keys.firstOrNull { it.equals("Content-Type", ignoreCase = true) }
            ?.takeIf { realBody != null || sending != null }
        val type = contentType ?: typeHeader?.let { h.remove(it) } ?: sending?.type
        ?: if (bodyIsJson) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
        // The files of `http.base64` go in where the script put their marks.
        val marked = realBody?.let { fileMarks.body(it, type.toMediaTypeOrNull()) }
        val reqBody = marked ?: realBody?.toRequestBody(type.toMediaTypeOrNull())
            ?: sending?.file?.asRequestBody(type.toMediaTypeOrNull())
            ?: if (m in METHODS_REQUIRING_BODY) ByteArray(0).toRequestBody() else null
        val request = Request.Builder()
            .url(realUrl)
            .headers(h.toHeaders())
            .method(m, if (m != "GET" && m != "HEAD") reqBody else null)
            .build()
        // What the body carries of its secrets: the text itself, or those found in the file.
        val inBody = listOf(realBody.orEmpty()) + (listOfNotNull(sending?.file) + marked?.files.orEmpty()).flatMap(runSecrets::carriedIn)
        runSecrets.check(
            request.url.host,
            listOf(request.url.toString()) + inBody + h.values,
            request.url.isHttps
        )
        // A request that asked for its own time waits that long, for the first byte too (the client waits
        // 20 s for it), and the run makes room for it. A screen's call keeps its limit, so there it is cut short.
        if (timeoutMs != null) stretchFor(timeoutMs)
        val hopClient = if (timeoutMs == null) client else client.newBuilder()
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        // No longer than the time the run has left (the client's own limit is 30 s), redirects included.
        // One that saves or sends a file may take all of that, as its size is what takes the time.
        val files = save != null || sending != null || marked != null
        val ends = RunClock.now() + minOf(remainingMs(), timeoutMs ?: if (files) MAX_RUN_MS else Net.CALL_TIMEOUT_MS)
        val calls = ArrayList<okhttp3.Call>()
        // Redirects too: every hop is checked, with what it carries, before its host is looked up.
        // So a host that `@connects` doesn't list is never connected to.
        fun send() = Net.follow(request, check = { hop ->
            reach(hop.url.host)
            runSecrets.check(
                hop.url.host,
                listOf(hop.url.toString()) + hop.headers.map { it.second } + if (hop.body != null) inBody else emptyList(),
                hop.url.isHttps)
        }, credentials = holdsSecret) { hop ->
            // The run may have been stopped since the last hop.
            live()
            val left = ends - RunClock.now()
            if (left <= 0) throw java.io.InterruptedIOException("timeout")
            hopClient.newCall(hop).apply {
                timeout().timeout(left, TimeUnit.MILLISECONDS)
                if (files) {
                    calls += this
                    fileCalls += this
                    // The run may have ended just before this call was known to [finish].
                    if (over) cancel()
                }
            }
        }
        try {
            return send().use { resp ->
                val saved = if (save != null && resp.isSuccessful) saveBody(resp, save) else null
                buildMap<String, Any?> {
                    put("status", resp.code)
                    put("ok", resp.isSuccessful)
                    put("body", if (saved == null) resp.peekBody(MAX_BODY).string() else "")
                    put("headers", resp.headers.associate { (k, v) -> k.lowercase() to v })
                    saved?.let { (name, size) ->
                        put("file", name)
                        put("size", size)
                    }
                }
            }
        } finally {
            fileCalls -= calls.toSet()
        }
    }

    /** `save` of `http.request`: a file for this run only, or one in its folder. */
    sealed interface Save {
        data object ForTheRun : Save
        data class Named(val name: String) : Save
    }

    /** A file that a request sends: its [type] by its name or from the site it came from, and whether it is a copy made for this request. */
    private class Sending(val file: File, val type: String, val copied: Boolean)

    /** What `file` of `http.request` names. A file of the folder is copied first, so its length is known and a redirect can send it again. */
    private fun sendingOf(name: String): Sending {
        if (RunFiles.isKept(name)) return keptFile(name).let { Sending(it.file, it.type ?: BYTES, copied = false) }
        return Sending(fromFolder("http.request's file with a name", name), PluginFiles.typeOf(name), copied = true)
    }

    /** Saves the body of [resp] as [save] says, as it arrives. Returns what the script calls it, and its size in bytes. */
    private fun saveBody(resp: okhttp3.Response, save: Save): Pair<String, Long> {
        val body = resp.body
        val file = runFiles.receive(body.byteStream(), body.contentLength(), keep = save == Save.ForTheRun, going = ::goesOn)
        val size = file.length()
        if (save !is Save.Named) return runFiles.keep(file, body.contentType()?.toString()) to size
        try {
            // The permission and the folder as they are now: the download may have taken a while.
            putInFolder("http.request's save with a name", save.name, file)
        } finally {
            file.delete()
        }
        return save.name to size
    }

    // ---- its folder ----------------------------------------------------------------------

    /**
     * This script's folder ([PluginFolders]), for [call]. Where it can't have it, the run stops with an error that says
     * why, unless the script catches that and goes on: the permission is off, there is no folder, or it can't be used.
     * Each call asks again, as any of them may change while the run waits.
     */
    private fun folder(call: String): PluginFiles {
        live()
        val off = PluginFolders.OFF + "\nAllow them to run it"
        if (!may(PluginFolders.USES, call)) deny(PluginFolders.USES, off)
        if (scriptId == null) throw IllegalStateException("$call only works in saved plugins\nThe folder is the plugin's")
        val tree = PluginFolders.of(context, scriptId) ?: deny(PluginFolders.USES, PluginFolders.NONE + "\nPick one on its page")
        val files = PluginFiles(context, tree)
        PluginFolders.refusal(context, tree, files)?.let { deny(PluginFolders.USES, PluginFolders.UNUSABLE + "\n" + it) }
        return files
    }

    /** [block], with a folder that can't be opened any more as the error that says to pick it again. */
    private inline fun <T> opened(block: () -> T): T = try {
        block()
    } catch (_: PluginFiles.Gone) {
        deny(PluginFolders.USES, PluginFolders.LOST + "\nPick it again on its page")
    }

    /** `files.list()`: the files in its folder, by name, with their size in bytes and when they last changed, in seconds. */
    fun filesList(): List<Map<String, Any?>> {
        val files = folder("files.list")
        return opened {
            files.list().map { f ->
                buildMap<String, Any?> {
                    put("name", f.name)
                    f.size?.let { put("size", it) }
                    f.changed?.let { put("changed", it / 1000) }
                }
            }
        }
    }

    /** `files.read(name)`: the text of a file in its folder, up to [PluginFiles.MAX_TEXT]. */
    fun filesRead(name: String): String {
        val files = folder("files.read")
        val bytes = opened {
            // One byte more than the most, to tell a longer file.
            files.open(found(files, name)).use { it.readAtMost(PluginFiles.MAX_TEXT.toInt() + 1) }
        }
        if (bytes.size > PluginFiles.MAX_TEXT) throw IllegalStateException("$name is over 4 MB\nfiles.read gives at most 4 MB of text")
        return PluginFiles.textOf(bytes) ?: throw IllegalStateException("$name isn't text\nfiles.read only reads text")
    }

    /** `files.write(name, text)`: makes a file in its folder with [text] in it, in place of one of that name. */
    fun filesWrite(name: String, text: String?) {
        val folder = folder("files.write")
        if (text == null) throw IllegalArgumentException("files.write expects a name and the text to write")
        // The folder is yours, and other apps read it, so it must never hold a secret.
        require(redact(text) == text && redact(name) == name) { "files.write refused the text\nIt contains one of this plugin's secrets" }
        PluginFiles.nameProblem(name)?.let { throw IllegalArgumentException(it) }
        val bytes = text.toByteArray()
        require(bytes.size <= RunFiles.MAX_FILE) { "The file is over 64 MB\nThat is the most a plugin can save or send at once" }
        effects++
        opened { plainly { folder.put(name, ::goesOn) { it.write(bytes) } } }
    }

    /** `files.delete(name)`: deletes a file in its folder. Whether there was one. */
    fun filesDelete(name: String): Boolean {
        val files = folder("files.delete")
        PluginFiles.nameProblem(name)?.let { throw IllegalArgumentException(it) }
        effects++
        return opened { files.delete(name) }
    }

    private fun found(files: PluginFiles, name: String): PluginFiles.Entry {
        PluginFiles.nameProblem(name)?.let { throw IllegalArgumentException(it) }
        return files.find(name) ?: throw IllegalStateException("There is no file $name")
    }

    /** A copy of the file [name] in its folder, for [call], in the run's own files. */
    private fun fromFolder(call: String, name: String): File {
        val files = folder(call)
        return opened { files.open(found(files, name)).use { runFiles.receive(it, going = ::goesOn) } }
    }

    private fun putInFolder(call: String, name: String, file: File) {
        val folder = folder(call)
        effects++
        opened { plainly { folder.put(name, ::goesOn) { out -> file.inputStream().use { it.copyTo(out) } } } }
    }

    private inline fun <T> plainly(block: () -> T): T = try {
        block()
    } catch (e: PluginFiles.Gone) {
        throw e
    } catch (e: java.io.IOException) {
        throw RunFiles.plain(e)
    }

    /** The file this run saved with `save = true` and calls [name]. */
    private fun keptFile(name: String): RunFiles.Saved =
        runFiles.saved(name) ?: throw IllegalStateException("There is no file $name\nWhat save = true saved is there only in the run that saved it")

    /**
     * Where `files.zip` and `db.export` put what they make, from their `save`: a name in its folder, or true for this run
     * only. A name and the folder are checked first, before the work.
     */
    private fun saveOfCall(call: String, value: Any?): Save {
        val save = when (value) {
            true -> Save.ForTheRun
            is String -> Save.Named(value)
            else -> throw IllegalArgumentException("$call expects a file name, or true\nWith true, the file is there for this run only")
        }
        if (save is Save.Named) {
            PluginFiles.nameProblem(save.name)?.let { throw IllegalArgumentException(it) }
            val folder = folder("$call with a name")
            opened { folder.clearParts() }
        }
        return save
    }

    /** Puts [file], which this run made, where [save] says. Returns what the script calls it. [name] is what it is called in a zip. */
    private fun saveMade(call: String, save: Save, file: File, type: String, name: String?): String {
        if (save !is Save.Named) {
            runFiles.count(file)
            return runFiles.keep(file, type, name)
        }
        try {
            putInFolder("$call with a name", save.name, file)
        } finally {
            file.delete()
        }
        return save.name
    }

    /**
     * `files.zip(save, entries)`: makes a zip of files and texts ([PluginZip.Entry]), in its folder or for this run only.
     * Returns the file, as `http.request` and `wallpaper.set` take one. Only names need the folder.
     */
    fun filesZip(save: Any?, entries: Any?): String {
        live()
        val list = PluginZip.entries(entries)
        val to = saveOfCall("files.zip", save)
        runWidget.goesOn()
        flush() // show what was logged before the wait
        val copies = ArrayList<File>()
        try {
            val parts = list.map { entry ->
                val file = entry.file
                val kept = file?.takeIf(RunFiles::isKept)?.let(::keptFile)
                val name = entry.name ?: (if (kept != null) kept.name else file)
                    ?: throw IllegalArgumentException("files.zip: a file of this run needs a name\nWrite { name = \"report.pdf\", file = … }")
                PluginZip.nameProblem(name)?.let { throw IllegalArgumentException(it) }
                // The zip may go to your folder, or to a site.
                require(redact(name) == name && (entry.text == null || redact(entry.text) == entry.text)) { "files.zip refused $name\nIt contains one of this plugin's secrets" }
                val content = kept?.file ?: file?.let { fromFolder("files.zip with a file's name", it).also(copies::add) }
                // Packed, it couldn't be found any more when the zip is sent ([httpRequest]).
                require(content == null || runSecrets.carriedIn(content).isEmpty()) { "files.zip refused $name\nIt contains one of this plugin's secrets" }
                PluginZip.Part(name, entry.text, content)
            }
            PluginZip.distinct(parts.map { it.name })
            val zip = runFiles.write(::goesOn) { PluginZip.write(parts, it, ::goesOn) }
            return saveMade("files.zip", to, zip, ZIP, null)
        } finally {
            copies.forEach { it.delete() }
        }
    }

    /**
     * `http.base64(file)`: a mark for a request's body, where [file] goes as Base64 ([FileMarks]). [file] is a file of
     * this run, or a name in its folder: then it is the file as it is now.
     */
    fun httpBase64(file: Any?): String {
        live()
        val name = file as? String ?: throw IllegalArgumentException("http.base64 expects a file\nA saved answer's file, or a name in the plugin's folder")
        if (RunFiles.isKept(name)) return fileMarks.mark(keptFile(name).file)
        val copy = fromFolder("http.base64 with a name", name)
        runFiles.count(copy)
        return fileMarks.mark(copy)
    }

    // ---- its database --------------------------------------------------------------------

    /** Throws when a secret is in [sql] or in what goes with it: the database goes into backups, as a store does. */
    private fun noSecrets(call: String, sql: String, values: Any?) {
        fun holds(v: Any?): Boolean = when (v) {
            is String -> redact(v) != v
            is List<*> -> v.any(::holds)
            else -> false
        }
        require(!holds(sql) && !holds(values)) { "$call refused the SQL or a value\nIt contains one of this plugin's secrets" }
    }

    /**
     * `db.query(sql, params?)`: the rows, each by column name. [params] is null when the script gave none. [pad]: a list
     * may be shorter than the statement's `?`, as a Lua list ends before a nil at its end.
     */
    fun dbQuery(sql: String, params: List<Any?>?, pad: Boolean = false): List<Map<String, Any?>> {
        live()
        noSecrets("db.query", sql, params)
        return runDb.query(sql, params.orEmpty(), pad && params != null)
    }

    /** `db.exec(sql, params?)`: `{ changes, id }`, where id is the last row's that it added, and nothing without one. */
    fun dbExec(sql: String, params: List<Any?>?, pad: Boolean = false): Map<String, Any?> {
        live()
        noSecrets("db.exec", sql, params)
        val done = runDb.exec(sql, params.orEmpty(), pad && params != null)
        return buildMap {
            put("changes", done.changes)
            done.id?.let { put("id", it) }
        }
    }

    /** `db.batch(sql, rows)`: one statement for each list of values, all or none. How many rows changed. */
    fun dbBatch(sql: String, rows: List<List<Any?>>, pad: Boolean = false): Long {
        live()
        noSecrets("db.batch", sql, rows)
        return runDb.batch(sql, rows, pad)
    }

    /** The steps of `db.transaction`, which the bindings put around the script's function: begin, commit or rollback. */
    fun dbTransaction(step: String) = when (step) {
        "begin" -> {
            live()
            runDb.begin()
        }
        "commit" -> {
            live()
            runDb.commit()
        }
        else -> runDb.rollback()
    }

    /**
     * `db.load(file, sql, fields)`: runs [sql], one INSERT, for each item of the data file [name], with the values of its
     * [fields]. Only in a setup. Returns how many items there were. The file is read bit by bit ([DataItems]).
     */
    fun dbLoad(name: String, sql: String, fields: List<*>?): Long {
        live()
        if (setup == null) throw IllegalStateException("db.load only works in a setup\nThe plugin needs a line @setup, and event.name is \"setup\" then")
        val names = fields?.map { (it as? String)?.takeIf(String::isNotBlank) }
        require(!names.isNullOrEmpty() && null !in names) { "db.load takes the names of the fields as its third argument, a list" }
        noSecrets("db.load", sql, null)
        val file = PluginDataFiles.find(context, dbId, dataName("db.load", name), setup = true) ?: throw IllegalStateException("$name isn't on this phone")
        flush() // show what was logged before the wait
        var count = 0
        return runDb.load(sql, names.size) { take ->
            DataItems.read(name, PluginDataFiles.file(context, dbId, file).inputStream(), names.filterNotNull()) { item ->
                if (++count % 256 == 0) goesOn()
                take(item)
            }
        }
    }

    /** `db.read(file)`: the text of the data file [name], in any run ([PluginDataFiles.read]). */
    fun dbRead(name: String): String {
        live()
        return PluginDataFiles.read(context, dbId, dataName("db.read", name), setup = setup != null)
    }

    /** [name] when it is on the plugin's `@data` line. */
    private fun dataName(call: String, name: String): String {
        require(dataNames?.contains(name) == true) {
            "$call: '$name' isn't on the @data line" + (dataNames?.takeIf { it.isNotEmpty() }?.let { "\nIt has: ${it.joinToString(", ")}" } ?: "")
        }
        return name
    }

    /** `setup.step(text, done?, total?)`: what the setup is at, for the plugin's page. [text] is one short line, as a status is. */
    fun setupStep(text: String?, done: Any?, total: Any?) {
        live()
        val to = setup ?: throw IllegalStateException("setup.step only works in a setup\nThe plugin needs a line @setup, and event.name is \"setup\" then")
        val line = text?.let { StyledText.plain(redact(it)).lines().firstOrNull(String::isNotBlank) }?.trim()?.takeWhole(ScriptRepository.STATUS_MAX)
        require(!line.isNullOrEmpty()) { "setup.step needs a text, such as setup.step(\"Reading words\", 3, 10)" }
        to.say(SetupStep.of(line, done, total))
    }

    /** `db.size()`: what its database takes on the phone, in bytes. */
    fun dbSize(): Long {
        live()
        return runDb.size()
    }

    /** `db.export(save)`: its database as one whole file, in its folder or for this run only. Returns the file. */
    fun dbExport(save: Any?): String {
        live()
        runDb.release("db.export")
        val to = saveOfCall("db.export", save)
        if (!PluginDb.file(context, dbId).exists()) throw IllegalStateException("There is no database yet\ndb.exec makes it")
        runWidget.goesOn()
        flush() // show what was logged before the wait
        val copy = runFiles.create()
        PluginDb.copy(context, dbId, copy)
        val name = "$scriptName.db".takeIf { scriptId != null && PluginZip.nameProblem(it) == null } ?: "database.db"
        return saveMade("db.export", to, copy, SQLITE, name)
    }

    /**
     * `wallpaper.set(file, opts?)`: sets a picture as the wallpaper ([PluginWallpaper]). [file] is a saved answer's
     * `file`, or a name in its folder, and so is `opts.home`. With its switch off, the run stops with an error that names it.
     */
    fun wallpaperSet(file: Any?, opts: Any?) {
        live()
        if (!may(PluginWallpaper.USES, "wallpaper.set")) deny(PluginWallpaper.USES, PluginWallpaper.OFF)
        val asked = PluginWallpaper.asked(opts)
        val name = file as? String
            ?: throw IllegalArgumentException("wallpaper.set expects a file\nA saved answer's file, or a name in the plugin's folder")
        runWidget.goesOn()
        flush() // show what was logged before the wait
        // The files taken from its folder are copies.
        val copies = ArrayList<File>()
        fun picture(name: String): File =
            if (RunFiles.isKept(name)) keptFile(name).file else fromFolder("wallpaper.set with a name", name).also { copies += it }
        try {
            val picture = picture(name)
            val home = asked.home?.let(::picture)
            live()
            PluginWallpaper.set(context, scriptId, picture, asked.where, home, started = started, now = TimeFormats.Now.system(clock24))
            effects++
        } finally {
            copies.forEach { it.delete() }
        }
    }

    /** How many todos, notes and reminders this run has added, all together. */
    private var added = 0

    /** `todos.add(text, opts?)`: adds a todo ([PluginItems.todo]) and returns its id. */
    fun todosAdd(text: Any?, opts: Any?): Long = adding("todos.add") { PluginItems.addTodo(context, text, opts, ::redact) }

    /** `notes.add(text, opts?)`: adds a note ([PluginItems.note]) and returns its id. */
    fun notesAdd(text: Any?, opts: Any?): Long = adding("notes.add") { PluginItems.addNote(context, text, opts, ::redact) }

    /** `reminders.add(text, time, opts?)`: sets a reminder ([PluginItems.reminder]) and returns its id. */
    fun remindersAdd(text: Any?, time: Any?, opts: Any?): Long =
        adding("reminders.add") {
            PluginItems.addReminder(context, text, time, opts, ::redact).also { id ->
                runCatching { EventCauses.addedReminder(context, id, eventChain) }
            }
        }

    /**
     * Runs [add] for [call], when `@uses add` is allowed and the run has added fewer than [PluginItems.MAX]. With its
     * switch off, the run stops with an error that names it: there is no id to give, and a plugin that went on would
     * believe that the item is there.
     */
    private fun adding(call: String, add: () -> Long): Long {
        live()
        if (!may(PluginItems.USES, call)) deny(PluginItems.USES, PluginItems.OFF)
        check(added < PluginItems.MAX) { "$call: this run has added ${PluginItems.MAX} already\nThat is the most, todos, notes and reminders together" }
        val id = add()
        added++
        effects++
        return id
    }

    fun httpGet(url: String, headers: Map<*, *>? = null, call: String = "http.get") = httpRequest(url, headers = headers, call = call)

    /**
     * `http.request(opts)`: `{ url, method, body, headers, contentType, timeout, auth, save, file }`. A body that isn't
     * text is sent as JSON. `auth = { user, password }` sends HTTP Basic auth ([basicAuth]). `save` puts a good answer
     * in a file ([Save]), and `file` sends one.
     */
    fun httpRequest(opts: Map<*, *>): Map<String, Any?> = httpRequest(
        url = opts["url"]?.toString() ?: throw IllegalArgumentException("http.request: url is required"),
        method = opts["method"]?.toString() ?: "GET",
        body = opts["body"]?.let { it as? String ?: Json.stringify(it) },
        bodyIsJson = opts["body"].let { it != null && it !is String },
        contentType = opts["contentType"]?.toString(),
        headers = opts["headers"] as? Map<*, *>,
        timeoutMs = requestTimeoutMs(opts["timeout"]),
        auth = basicAuth(opts["auth"], opts["headers"] as? Map<*, *>),
        save = saveOf(opts["save"]),
        file = opts["file"]?.let {
            it as? String ?: throw IllegalArgumentException("http.request: file is a saved answer's file, or a name in the plugin's folder")
        },
    )

    fun rssParse(xml: String): Map<String, Any?> = RssParser.parse(xml).toMap()

    fun rssFetch(url: String): Map<String, Any?> = fetchFeed(url, "rss.fetch").toMap()

    /** Seen-id updates from `rss.fresh`. [commit] applies them only if the script finishes successfully. */
    private val pendingSeen = LinkedHashMap<String, List<String>>()

    fun rssFresh(url: String): Map<String, Any?> {
        val feed = fetchFeed(url, "rss.fresh")
        val key = runSecrets.urlKey("rss.seen:", url)
        // JavaScript runs host calls side by side, so two rss.fresh calls that finish together must not lose ids.
        val fresh = synchronized(pendingSeen) {
            // Ids are stored, and a store goes into backups. So a key in an item's link is masked, the same way in each run.
            val seen = (pendingSeen[key] ?: readSeen(key)).map(::redact)
            val seenSet = seen.toHashSet()
            feed.items.filter { redact(it.id) !in seenSet }.also { fresh ->
                // MAX_SEEN is well over the most items a feed is read to (RssParser.MAX_ITEMS), so a feed's own old
                // items aren't pushed out and reported as new on the next run.
                pendingSeen[key] = (fresh.map { redact(it.id) } + seen).take(MAX_SEEN)
            }
        }
        return feed.copy(items = fresh).toMap()
    }

    private fun readSeen(key: String): List<String> {
        val raw = store.get(key) ?: return emptyList()
        return runCatching { (Json.parse(raw) as? List<*>)?.map { it.toString() } }.getOrNull()
            ?: raw.split('\n') // format used before ids were stored as JSON
    }

    /** Saves deferred state after a successful run, so a failing script sees its items again next time. */
    fun commit() = synchronized(pendingSeen) {
        pendingSeen.forEach { (key, ids) ->
            val value = Json.stringify(ids)
            keep(key, value)
        }
        pendingSeen.clear()
    }

    private fun fetchFeed(url: String, call: String): RssParser.Feed {
        val resp = httpGet(url, call = call)
        if (resp["ok"] != true) throw IllegalStateException("rss: HTTP ${resp["status"]} for $url")
        return RssParser.parse(resp["body"] as String)
    }

    /**
     * This script's status line. It shows in its card and in `status`, and at the top of home after you
     * pin the script. Null or empty clears it. [opts]:
     * - `progress` (0 to 1) draws a bar under it at the top of home.
     * - `refresh` (seconds, 10 at the fastest) runs the script again that often while the line shows.
     */
    fun status(text: String?, opts: Map<*, *>? = null) {
        live()
        effects++
        flush()
        if (scriptId == null) {
            log("status() only works in saved plugins", "It is keyed by the plugin's name")
            return
        }
        val unknown = opts?.keys?.map { it.toString() }?.filter { it !in STATUS_OPTIONS }.orEmpty()
        require(unknown.isEmpty()) { "status: no option ${unknown.joinToString(", ")}\nOptions: ${STATUS_OPTIONS.joinToString()}" }
        val progress = opts?.get("progress")?.let {
            val p = (it as? Number)?.toDouble()?.takeIf(Double::isFinite)
                ?: throw IllegalArgumentException("status: progress is a number from 0 to 1")
            p.coerceIn(0.0, 1.0).toFloat()
        }
        val refresh = opts?.get("refresh")?.let {
            val s = (it as? Number)?.toDouble()?.takeIf(Double::isFinite)
                ?: throw IllegalArgumentException("status: refresh is a number of seconds")
            if (s <= 0) null else s.coerceIn(
                StatusLines.MIN_REFRESH.toDouble(),
                StatusLines.MAX_REFRESH.toDouble()
            ).toInt()
        }
        // The bar's color, by role, as fmt.color takes it: the theme picks the color itself.
        val color = opts?.get("color")?.let {
            StyledText.ColorRole.named(it.toString())
                ?: throw IllegalArgumentException("status: color is one of ${StyledText.ColorRole.entries.joinToString { c -> c.role }}")
        }
        // A status line is plain text. Styles only show in the log.
        val value =
            text?.let(::redact)?.let(StyledText::plain)?.lines()?.firstOrNull()?.takeWhole(STATUS_MAX)
                ?.takeIf { it.isNotBlank() }
        val extras = value?.let { StatusLines.encodeExtras(progress, refresh, color) }
        // Each write tells home to redraw. So unchanged writes are skipped, and a loop stops after a few ([RunWrites]).
        statusWrites.write("") {
            val changes = !StatusLines.isSet(context, scriptName, value, extras)
            if (changes) StatusLines.set(context, scriptName, value, extras)
            changes
        }
    }

    /** Status line writes in this run. */
    private val statusWrites = RunWrites(MAX_STATUS_PER_RUN)

    /**
     * `shader.give(name, value)`: a value that shaders' parameters can follow ([ShaderValues]). [name] is one
     * of its `@gives` line, in any case: names are kept in small letters, as that line reads them.
     * The same value again changes nothing, and a run can change [MAX_GIVES_PER_RUN]; past that, the last of each
     * name is given when the run ends ([RunWrites]).
     */
    fun shaderGive(name: String, value: Any?) {
        live()
        effects++
        if (scriptId == null) {
            log("shader.give() only works in saved plugins (it is keyed by plugin name)")
            return
        }
        val key = name.trim().lowercase()
        check(key in gives) { "shader.give needs `@gives $key`\nAdd it at the top of the plugin" }
        val text = ShaderValues.clean(value)
        // Home shows it in a shader's details, so it must never hold a secret.
        require(text == null || redact(text) == text) { "shader.give refused the value\nIt contains one of this plugin's secrets" }
        gaveValues.write(key) { ShaderValues.give(context, scriptName, key, text) }
    }

    /** The values this run changed. */
    private val gaveValues = RunWrites(MAX_GIVES_PER_RUN)

    /**
     * `shader.play(name, seconds?)`: a one-off shader over home, for [seconds] or its own time ([ShaderPlay]).
     * Home plays one at a time; a run can ask once.
     */
    fun shaderPlay(name: String, seconds: Any?) {
        live()
        effects++
        val time = when (seconds) {
            null -> null
            is Number -> seconds.toFloat().takeIf { it.isFinite() && it > 0f }
                ?: throw IllegalArgumentException("shader.play: seconds is a number above 0")

            else -> throw IllegalArgumentException("shader.play: seconds is a number above 0")
        }
        val shader = name.trim().lowercase()
        require(ShaderCatalog.valid(shader)) { "shader.play: '$name' can't be a shader's name" }
        if (!may("effects", "shader.play") || played) return
        played = true
        ShaderPlay.request(context, shader, time)
    }

    /** This run asked for a one-off shader. */
    private var played = false

    /**
     * `shader.redraw()`: while shaders are kept still (`screen.shader-still`), home's and the live wallpaper's are drawn
     * again, at another moment ([ShaderStill]). No plugin can animate with it: a run can ask once, and runs the user
     * didn't start get it at most once a minute. A call too many does nothing.
     */
    fun shaderRedraw() {
        live()
        effects++
        if (scriptId == null) {
            log("shader.redraw() only works in saved plugins")
            return
        }
        if (redrawn || sample) return
        redrawn = true
        ShaderStill.request(context, started)
    }

    /** This run asked for the shader to be drawn again. */
    private var redrawn = false

    /**
     * `shader.picture(opts)`: one frame of a shader at the size of the phone's screen, with a few words over its lower
     * part ([ShaderPictures]), as a PNG for this run only: `{ file, size }`, as a request with `save = true` gives. Null and
     * the reason on Android 12 and older. A shader that isn't there or can't be drawn stops the run, as a wrong value does.
     */
    fun shaderPicture(opts: Map<*, *>?): Pair<Map<String, Any?>?, String?> {
        live()
        val asked = WidgetParser.picture(
            opts ?: throw IllegalArgumentException("shader.picture expects a table or object\nSuch as { shader = \"pond\", value = \"Fe\" }"), ::redact,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null to ShaderPictures.NEEDS
        val code = PluginPack.shader(context, scriptName, asked.shader)
            ?: throw IllegalArgumentException("shader.picture: there is no shader ${asked.shader}")
        runWidget.goesOn()
        flush() // show what was logged before the wait
        goesOn()
        val drawer = checkNotNull(ShaderPictures.drawer) { "shader.picture can't draw here" }
        val picture = when (val drawn = drawer.draw(context, scriptName, asked, code) { runCatching(::goesOn).isFailure }) {
            is ShaderPictures.Result.Drawn -> drawn.bitmap
            is ShaderPictures.Result.Refused -> {
                goesOn()
                throw IllegalStateException("shader.picture: ${drawn.why}")
            }
        }
        val file = try {
            runFiles.write(::goesOn) { out -> check(picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) { "shader.picture: the picture can't be saved" } }
        } finally {
            picture.recycle()
        }
        runFiles.count(file)
        return mapOf("file" to runFiles.keep(file, "image/png", "picture.png"), "size" to file.length()) to null
    }

    /**
     * Stops a run that gives a shader on a card what its header doesn't take ([ShaderCard.refused]): [specs] are the cards.
     */
    private fun checkShaders(call: String, specs: List<WidgetSpec>) {
        ShaderCard.refused(specs) { name -> PluginPack.shader(context, scriptName, name)?.let(ShaderMeta::parse) }
            ?.let { throw IllegalArgumentException("$call: $it") }
    }

    // ---- its widget ----------------------------------------------------------------------

    /**
     * `widget.show(desc)`: checks [desc] ([WidgetParser]) and sets it as the content of the widget this
     * run fills ([widgetKey]): the script's first widget, or the further one the run is for. The card
     * shows it while the run goes on, and it is stored when the run ends ([runWidget]).
     * - Every text has its secrets masked. The parser takes the styles out first, so a style can't hide a secret from the mask.
     * - Every link is checked ([widgetLink]). A link that is refused is an error.
     * - It is set only for a widget you placed. Returns true when it is placed. A widget that
     *   isn't placed still has its description checked, so a mistake shows either way.
     * - A run may call it [MAX_WIDGET_PER_RUN] times. Later calls change nothing.
     *
     * This runs in the `:script` process, which can't see the widgets page. So "placed" comes only
     * from the database's copies of the placed list ([widgetPlacedNow]): the main process writes
     * them when you place or remove a widget.
     */
    fun widgetShow(desc: Map<*, *>?): Boolean {
        live()
        effects++
        flush()
        val line = widgetLine("widget.show") ?: return false
        val placed = widgetPlacedNow()
        if (!widgetCall("widget.show")) return placed
        val raw = desc
            ?: throw IllegalArgumentException("widget.show expects a description\nA table or object such as { value, label }")
        val spec = WidgetParser.parse(raw, line.kind, text = ::redact, link = ::widgetLink, picture = { it.also(::reachLink) })
        checkShaders("widget", listOf(spec))
        // The texts have limits of their own. A link has none, so this is what stops a huge one.
        val json = WidgetJson.encode(spec)
        require(json.toByteArray().size <= MAX_WIDGET_BYTES) { "widget: the description is over ${MAX_WIDGET_BYTES / 1024} KB" }
        if (placed) runWidget.set(json)
        return placed
    }

    /**
     * The key of the widget this run fills ([WidgetRef.key]): the script's name for its first
     * widget, `name#2` for a further one. What `widget.show` and `widget.clear` set is kept under it,
     * and the run's end is noted under it.
     */
    internal val widgetKey: String = WidgetRef(scriptName, widgetId).key

    /**
     * What this run sets with `widget.show` and `widget.clear`. The card is told of a content that
     * stands while the run goes on, as long as the widget is placed. The run's end stores the last
     * one ([ScriptRun.widgetEnd]).
     */
    internal val runWidget = RunWidget(
        tell = { content ->
            widgetPlacedNow().also { placed ->
                if (placed) WidgetStates.step(context, widgetKey, content.json, content.at)
            }
        },
        later = { ms, action ->
            widgetTimer.launch {
                kotlinx.coroutines.delay(ms)
                runCatching(action)
            }
        },
    )

    /**
     * Whether the widget this run fills is on the widgets page now. Two things must say so:
     * - the script's `widget` access is on: one of its widgets is placed;
     * - the row of its name has this widget's id ([PlacedIds.holds]). A name with no row was placed
     *   before rows were kept, and has its first widget only.
     *
     * Both are read from the database at each call, not from what the run started with: a widget
     * removed while the run sleeps or waits for the web must not get content back, and one placed
     * meanwhile gets it. Only the access is read, not the code: the run's code has its `@widget`
     * line ([widget]), which the access needs too.
     */
    internal fun widgetPlacedNow(): Boolean {
        if (widget == null) return false
        val access = scriptId?.let { ScriptRepository.get(context).accessOf(it) } ?: return false
        return access[ScriptAccess.WIDGET] == true && PlacedIds.holds(
            WidgetStates.placedIds(
                context,
                scriptName
            ), widgetId
        )
    }

    /** Whether the script's code is still what this run started with: an update may come while it waits for the web. */
    internal fun codeIsCurrent(): Boolean =
        scriptId == null || codeChangedAt == null || ScriptRepository.get(context).changedAtOf(scriptId) == codeChangedAt

    /** `widget.clear()`: removes the content of the widget this run fills. Its card then says that there is nothing to show. */
    fun widgetClear() {
        live()
        effects++
        flush()
        widgetLine("widget.clear") ?: return
        if (widgetPlacedNow() && widgetCall("widget.clear")) {
            runWidget.set(null)
        }
    }

    /**
     * The script's `@widget` line, for [call].
     * - Code typed at the prompt has no script to key a widget by: it gets a line that says so, and null.
     * - A saved script without the line gets an error that says to add it, as a call without its `@uses` line does.
     * - A saved script whose line has a kind Kolahal doesn't draw gets the editor's words for it ([widgetIssue]).
     */
    private fun widgetLine(call: String): ScriptMeta.Widget? {
        if (scriptId == null) {
            log("$call() only works in saved plugins", "It is keyed by the plugin's name")
            return null
        }
        return widget
            ?: throw IllegalStateException(
                widgetIssue ?: "$call needs `@widget <kind>`\nAdd it at the top of the plugin"
            )
    }

    /** Counts a widget call. False past the run's limit; the first call past it says so. */
    private fun widgetCall(call: String): Boolean {
        if (++widgetCalls <= MAX_WIDGET_PER_RUN) return true
        if (widgetCalls == MAX_WIDGET_PER_RUN + 1) logError("$call: more than $MAX_WIDGET_PER_RUN widget calls in one run\nThe rest change nothing")
        return false
    }

    /** `widget.show` and `widget.clear` calls in this run. */
    private var widgetCalls = 0

    /**
     * A widget's link as it may be stored: checked as a line's `url` is ([safeWebUrl]), then with
     * secrets masked. A link that fails stops the run with an error that says why, as a refused
     * request does. A card with a dead tap would be worse.
     */
    private fun widgetLink(link: String): String {
        if (Net.webUrl(link) == null) throw IllegalArgumentException(
            "widget: a link must be a web address\nUse http or https, not '${
                redact(
                    link
                ).take(80)
            }'"
        )
        needInternet("a widget's link")
        // This throws for a link that carries a secret to a site its @secret line doesn't name.
        val web =
            safeWebUrl(link) ?: throw IllegalArgumentException("widget: this link can't be used")
        return redact(web)
    }

    // ---- its own screen ------------------------------------------------------------------

    /** The screen the run opened with `tty.screen` ([screenOpen]). It runs once the code has run ([runScreen]). */
    @Volatile
    private var screen: ScreenSession? = null

    /** Where screens open, for tests; null means home ([ScriptScreens.home]). */
    internal var screenHome: ScreenSession.Home? = null

    /** Whether the run opened a screen of its own. */
    internal val hasScreen: Boolean get() = screen != null

    /**
     * How the run leaves its worker when its screen shows ([ScreenRuns]), or null for a run that stays
     * where it is. A run in a worker that can't leave it ([screens] is false) opens no screen: Android
     * stops a worker after about ten minutes.
     */
    internal var handover: ScreenHandover? = null

    /** Whether a screen can open from where this run is. */
    internal var screens = true

    /** Whether home showed the run's screen. */
    internal var screenShown = false
        private set

    /**
     * `tty.screen(spec)`: the script opens a full-screen screen of its own over home. The engine passes
     * the fields of the spec ([ScreenSession.Spec.of]) but keeps the functions, and [runScreen] then
     * calls them.
     * - It is for a run you started, as a screen that takes home unasked would be in the way. So not for
     *   a timer, an event or a refresh, and not for a run another script started with launcher.run.
     * - A run opens one screen. It shows once the script's code has run to its end.
     */
    fun screenOpen(spec: Map<*, *>?) {
        live()
        effects++
        val wanted = ScreenSession.Spec.of(spec, scriptName)
        if (!may(ScreenSession.USES, "tty.screen")) {
            // Not decided yet: the run goes on without its screen, and the worker asks to allow it.
            if (ScreenSession.USES in undecided) return
            deny(ScreenSession.USES, "tty.screen: full screen is off for this plugin")
        }
        check(interactive) { "tty.screen only opens when you start the plugin\nNot on a timer or an event" }
        check(!byScript) { "tty.screen only opens when you start the plugin\nNot when another plugin starts it" }
        check(screens) { "tty.screen needs a `${ScriptCheck.usesLine(lang, "tty")}` line\nTyped code that says tty.screen can open it too" }
        check(screen == null) { "tty.screen: a run opens one screen" }
        screen = ScreenSession(
            scriptName,
            ScreenSession.Spec(wanted.fps, redact(wanted.title), wanted.keys, wanted.taps),
            screenHome ?: ScriptScreens.home(context),
            android.os.SystemClock::uptimeMillis,
            ::redact,
            from = baseCtx[LogContext.FROM]?.toLongOrNull(),
            saver = saver,
        )
    }

    /**
     * Whether this run may open the plugin's page ([pageShow]): the main process said so when it
     * queued the run (a run you started from a widget, a page or `gui <plugin>`; never a typed
     * command).
     */
    internal var pages = false

    /** The page the run showed last ([pageShow]), as [PageJson] writes it: the main process gets it when the run ends. */
    @Volatile
    var pageJson: String? = null
        private set

    /**
     * `page.show{ title, subtitle, cards, buttons }`: the plugin's page, in its own window
     * ([PageParser]). The run hands it over when it ends; a later call takes the place of an earlier.
     * - It is for a run you started, as [screenOpen] is: on a timer, an event or a refresh it is an
     *   error. The plugin sees those in its `event`.
     * - The page is checked either way, so a mistake shows. It returns false, and opens nothing,
     *   where no page can open ([pages]): its page is switched off
     *   ([PluginParts]), the command was typed or a line's button tapped, the code is not a saved plugin's,
     *   or another plugin started the run with launcher.run. That run looks to the plugin like a
     *   command you typed, so it gets false and not an error. The plugin then writes to the log.
     */
    fun pageShow(desc: Map<*, *>?): Boolean {
        live()
        effects++
        flush()
        check(interactive) { "page.show only opens when you start the plugin\nNot on a timer or an event" }
        val json = readPage("page.show", desc).second
        if (!pages || byScript || scriptId == null) return false
        pageJson = json
        return true
    }

    /**
     * `page.log(page)`: the page [pageShow] takes, written to the log as one line ([PageText]), for a
     * run where no page opens: `if not page.show(p) then page.log(p) end`. It reads and checks the
     * page as [pageShow] does ([readPage]), so the two take the same pages. It never opens a page,
     * and works in any run. Its times are written as at [now]. The page's buttons that run the
     * plugin are the line's buttons, on a saved plugin's line, as `ctx.actions` are ([storedActions]).
     */
    fun pageLog(desc: Map<*, *>?) {
        live()
        val line = PageText.of(readPage("page.log", desc).first, now())
        effects++
        val (text, ctx) = lineOf(line.title, line.body, null)
        val actions = if (scriptId == null) null else storedActions(
            line.buttons.map { storedAction(it.label, it.tap.args.orEmpty(), it.tap.form, it.tap.danger) },
            "page.log",
        )
        runLog.add(LogKind.SCRIPT, text, actions?.let { LogContext(ctx.values + (LogContext.ACTIONS to redact(it))) } ?: ctx)
    }

    /**
     * [desc] as a page for [call] (`page.show`, `page.log`), read by [PageParser] with secrets masked
     * and links and pictures checked as a widget's are, and its stored form ([PageJson]). A page over
     * [PageParser.MAX_BYTES] is an error.
     */
    private fun readPage(call: String, desc: Map<*, *>?): Pair<PluginPage, String> {
        val raw = desc ?: throw IllegalArgumentException("$call expects a page\nA table or object such as { title, cards }")
        val page = PageParser.parse(raw, text = ::redact, link = ::widgetLink, picture = { it.also(::reachLink) })
        checkShaders("page", page.cards.map { it.spec })
        for (web in page.cards.mapNotNull { it.spec as? WidgetSpec.Web }) {
            if (web.file != null && !PluginPack.has(context, scriptName, web.file)) throw IllegalArgumentException(
                "page: $scriptName brings no web file ${web.file}\nFiles come with a shared plugin, on its @web line. In a plugin of your own, give the page in html"
            )
        }
        val json = PageJson.encode(page)
        require(json.toByteArray().size <= PageParser.MAX_BYTES) { "page: the page is over ${PageParser.MAX_BYTES / 1024} KB" }
        return page to json
    }

    /** A drawing call of the screen's grid (`g.put`…), for the engines ([ScreenDrawing]). */
    fun screenDraw(op: String, args: List<Any?>) {
        val open = screen ?: throw IllegalStateException("g.$op works only inside the functions of tty.screen")
        open.draw(op, args)
    }

    /** Runs the screen the run opened, until it closes. [script] calls the script's functions. */
    internal suspend fun runScreen(script: ScreenSession.Script) {
        val open = screen ?: return
        // Lines the code logged show before the screen does.
        flush()
        handover?.codeDone?.complete(Unit)
        // A line a function logs is written as the function ends, not with the next lines: the screen may
        // stay open for hours. A run logs at most 500 lines, so this is never many writes.
        val prompt = object : ScreenSession.Script {
            override suspend fun call(callback: String, cols: Int, rows: Int, args: List<Any?>, limitMs: Long): Boolean =
                try {
                    script.call(callback, cols, rows, args, limitMs)
                } finally {
                    runLog.flushWaiting()
                }

            override fun waiting(ms: Long) = script.waiting(ms)
        }
        val end = open.run(prompt) {
            screenShown = true
            handover?.shown?.complete(Unit)
        }
        when (end) {
            ScreenSession.End.CLOSED -> Unit
            ScreenSession.End.ABSENT ->
                runLog.add(LogKind.INFO, "$scriptName: its screen didn't open\nHome wasn't shown", LogContext(baseCtx))
        }
    }

    // ---- device, apps, launcher ----------------------------------------------------------

    fun clipboardSet(text: String) {
        live()
        if (!may("clipboard", "clipboard.set")) return
        // A clip goes to Android in one transaction. A huge clip would make it fail, and the process with it.
        require(text.length <= MAX_CLIP) { "clipboard.set: text over ${MAX_CLIP / 1000}K characters" }
        // Keyboards keep clipboard history, and Android shows a preview, so never copy a secret.
        require(redact(text) == text) { "clipboard.set refused the text\nIt contains one of this plugin's secrets" }
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(scriptName, text))
            }
        }
    }

    /**
     * The clipboard's text, or null. Android only lets the focused app read the clipboard, so this is
     * usually null in timers. A clip marked sensitive ([isSensitive]), such as a copied 2FA code or a
     * password manager's copy, is null too: a script never reads it.
     */
    fun clipboardGet(): String? {
        if (!may("clipboard", "clipboard.get")) return null
        return runCatching {
            val clip = context.getSystemService(android.content.ClipboardManager::class.java).primaryClip
            if (clip == null || isSensitive(clip.description)) null
            else clip.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull()
    }

    fun battery(): Map<String, Any?> {
        val intent = context.registerReceiver(
            null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        )
        val level = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        return mapOf(
            "level" to if (level >= 0 && scale > 0) level * 100 / scale else null,
            "charging" to ((intent?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
                ?: 0) != 0),
        )
    }

    /** The active network's kind, as the header names it ([com.mtwabpin.kolahal.status.NetworkKind]). */
    fun network(): String = com.mtwabpin.kolahal.status.NetworkKind.now(context)

    /** `device.vpn()`: whether a VPN is on, whatever is under it. */
    fun vpn(): Boolean = com.mtwabpin.kolahal.status.NetworkKind.vpn(context)

    fun unlocksToday(): Int =
        com.mtwabpin.kolahal.unlock.UnlockCounter.get(context).countFor(java.time.LocalDate.now())

    /**
     * `device.unlocks(days?)`:
     * - Without [days]: today's count, as a number.
     * - With [days]: a list with one count for each of the last [days] days ([unlockDays]), the
     *   oldest first. So today's count is the last one. The days before the first with a count are
     *   left out, and a day after it with none is 0 ([com.mtwabpin.kolahal.unlock.UnlockCounter.history]):
     *   the days have no gap, and a plugin names each by counting back from the last.
     *
     * It needs no `@uses` item. Today's count never needed one, and the days before are the same
     * kind of data: one number a day, which says nothing about what you did. The `unlocks` command
     * shows the same numbers.
     */
    fun unlocks(days: Any?): Any {
        val n = unlockDays(days) ?: return unlocksToday()
        return com.mtwabpin.kolahal.unlock.UnlockCounter.get(context).history(n).map { it.second }
    }

    /**
     * `device.unlockLimit()`: your daily unlock limit (`usage.unlock-limit`), nil without one
     * ([unlockLimitOf]). Like `device.unlocks`, it needs no `@uses` item: a number you set yourself.
     */
    fun unlockLimit(): Int? = unlockLimitOf(
        com.mtwabpin.kolahal.data.SharedSettings.get(
            context,
            com.mtwabpin.kolahal.data.Keys.USAGE_UNLOCK_LIMIT
        )
    )

    /** Do Not Disturb now: `off`, `priority`, `alarms` or `none`. Nil when it is switched off for the script. */
    fun dnd(): String? {
        if (!may("dnd", "device.dnd")) return null
        val filter =
            context.getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter
        return com.mtwabpin.kolahal.control.Dnd.wordOf(filter)
    }

    /**
     * Sets Do Not Disturb to [mode] (`off`, `on` or `priority`, `alarms`, `none`). Returns false when
     * Kolahal has no Do Not Disturb access (`allow dnd`), or when it's switched off for the script.
     */
    fun setDnd(mode: String): Boolean {
        // The same words and the same check as the `dnd` command: "off" is true only once it is off.
        val filter = com.mtwabpin.kolahal.control.Dnd.filterOf(mode)
            ?: throw IllegalArgumentException("device.setDnd: mode must be off, on, priority, alarms or none")
        live()
        if (!may("dnd", "device.setDnd")) return false
        // Before the change: Android's word of it may come at once.
        val noted = runCatching { EventCauses.settingDnd(context, filter, eventChain) }.getOrDefault(emptyList())
        val done = com.mtwabpin.kolahal.control.Dnd.set(context, filter) == com.mtwabpin.kolahal.control.Dnd.Result.DONE
        if (!done) runCatching { EventCauses.dndNotSet(context, noted) }
        return done
    }

    /** The work profile: `on` or `paused`. Nil when there is none, or when it's switched off for the script. */
    fun work(): String? {
        if (!may("work", "device.work")) return null
        val user = workProfile() ?: return null
        val um = context.getSystemService(android.os.UserManager::class.java)
        return if (runCatching { um.isQuietModeEnabled(user) }.getOrDefault(false)) "paused" else "on"
    }

    /** The argument of setWork: true or false, or "on" or "off". The same in Lua and JavaScript. */
    fun onOff(value: Any?, call: String): Boolean = when (value) {
        is Boolean -> value
        "on" -> true
        "off" -> false
        else -> throw IllegalArgumentException("$call takes true or false\nOr \"on\" or \"off\"")
    }

    /**
     * Resumes ([on]) or pauses the work profile. Returns false when Android won't let Kolahal do it:
     * - Kolahal must be the default launcher and in front (a daily time runs in the foreground, which
     *   counts), on Android 10 or newer,
     * - resuming needs your work PIN, or
     * - there's no work profile.
     */
    fun setWork(on: Boolean): Boolean {
        live()
        if (!may("work", "device.setWork")) return false
        val user = workProfile() ?: return false
        return com.mtwabpin.kolahal.apps.ProfileQuiet.set(
            context,
            user,
            quiet = !on
        ) == com.mtwabpin.kolahal.apps.ProfileQuiet.Result.DONE
    }

    /** The work profile's user, if there is one. Not this user, a private space or a clone. */
    private fun workProfile(): android.os.UserHandle? {
        val la = context.getSystemService(android.content.pm.LauncherApps::class.java)
        val me = android.os.Process.myUserHandle()
        return la.profiles.firstOrNull {
            AppRepository.kindOf(
                context,
                la,
                it,
                me
            ) == ProfileKind.WORK
        }
    }

    /** Launchable apps across profiles: [{label, pkg, profile}]. */
    fun appsList(): List<Map<String, Any?>> {
        if (!may("apps", "apps.list")) return emptyList()
        val la = context.getSystemService(android.content.pm.LauncherApps::class.java)
        val me = android.os.Process.myUserHandle()
        val um = context.getSystemService(android.os.UserManager::class.java)
        // Private space (and any paused profile) stays invisible to scripts.
        return la.profiles.filter { user ->
            !runCatching { um.isQuietModeEnabled(user) }.getOrDefault(false) && AppRepository.kindOf(
                context,
                la,
                user,
                me
            ) != ProfileKind.PRIVATE
        }.flatMap { user ->
            runCatching { la.getActivityList(null, user) }.getOrDefault(emptyList()).map {
                mapOf(
                    "label" to it.label.toString(),
                    "pkg" to it.componentName.packageName,
                    "profile" to if (user == me) "personal" else "other"
                )
            }
        }.sortedBy { (it["label"] as String).lowercase() }
    }

    /**
     * Recent notifications (needs notification access): [{pkg, app, title, text, time}], newest first, with
     * `time` in seconds ([notificationRows]).
     * [n] is how many, read as every list call reads its count ([listCount]): none is [DEFAULT_NOTIFICATIONS],
     * a number is held from 1 to [MAX_NOTIFICATIONS], anything else is an error that says so.
     */
    fun notificationsRecent(n: Any?): List<Any?> {
        if (!may("notifications", "notifications.recent")) return emptyList()
        val limit = listCount("notifications.recent", "n", n, MAX_NOTIFICATIONS, DEFAULT_NOTIFICATIONS)
        val listener = com.mtwabpin.kolahal.notifications.KolahalNotificationListener
        // If access was revoked while the listener wasn't bound, the copy stays behind. Drop it and share nothing.
        if (!com.mtwabpin.kolahal.notifications.NotificationActions.isEnabled(context)) {
            runCatching { listener.clearMirror(context) }
            return emptyList()
        }
        val raw = KvStore(context, Stores.NOTIFICATIONS_MIRROR).get(listener.MIRROR_KEY)
            ?: return emptyList()
        return notificationRows(raw, limit)
    }

    /** The commands this run has sent with launcher.run. */
    private var commands = 0

    /** Runs a terminal command in the launcher. Only in a run that a person started ([started]). */
    fun runCommand(sent: String): Boolean {
        // Split and checked the same way home will run it ([com.mtwabpin.kolahal.terminal.commands.CommandProcessor.run]).
        val command = com.mtwabpin.kolahal.commands.CommandParsing.spaces(sent)
        live()
        // Commands (and through them, other scripts) are only for scripts that declare them and are allowed them.
        if (!may("commands", "launcher.run")) return false
        if (byScript) {
            logError("launcher.run didn't run the command\nIt doesn't work in a plugin another plugin started")
            return false
        }
        if (!started) {
            logError("launcher.run didn't run the command\nIt works only when you start the plugin")
            return false
        }
        // Each command of a `&&` line counts, and each is checked below as if sent alone.
        val parts = com.mtwabpin.kolahal.commands.Chains.split(command)
        val before = commands
        commands += parts.size
        if (commands > MAX_COMMANDS_PER_RUN) {
            if (before <= MAX_COMMANDS_PER_RUN) logError("launcher.run: more than $MAX_COMMANDS_PER_RUN commands in one run\nThe rest don't run")
            return false
        }
        // A command goes to the terminal, its log and its history, and on to apps and sites. So it must never hold a secret.
        if (redact(command) != command) {
            logError("launcher.run refused a command\nIt contains one of this plugin's secrets")
            return false
        }
        // State-changing commands (clear, uninstall, notifs clear, config, …) stay with the user. Home checks
        // again with your aliases and the home style: this process can't see them change (an alias such as
        // `c = clear`). So a screen's name (`top`) passes here, as in the gui style it is your app, alias or
        // script; in the tty style, where it opens the screen, home refuses it.
        parts.firstOrNull { com.mtwabpin.kolahal.commands.InstantRun.isSensitive(it, tty = false) }?.let {
            logError("launcher.run refused '${it.substringBefore(' ')}'\nSensitive commands must be typed")
            return false
        }
        if (!allowsNow(ScriptAccess.INTERNET)) for (part in parts.filter { ' ' in it }) {
            val verb =
                com.mtwabpin.kolahal.commands.InstantRun.canonical(part.substringBefore(' '))
            // A search or a place sends its words to a site through another app, so it needs the internet.
            if (verb in WEB_COMMANDS) {
                logError("launcher.run refused '$verb'\nIt sends text to a website\nThis plugin has no internet access")
                return false
            }
            // A `@command` script runs with its own switches, so it could pass them on itself: with a
            // request, with a picture that home fetches for its line or widget, or in a command line it
            // runs in Termux, which reaches any site.
            val other = ScriptRepository.get(context).byName(verb)
            if (other != null && ScriptMeta.isCommand(other.code) && ScriptMeta.sendsOut(other.code, other.keepsInternet)) {
                logError("launcher.run refused '$verb'\nIt goes online\nThis plugin has no internet access")
                return false
            }
        }
        flush()
        context.sendBroadcast(
            android.content.Intent(ACTION_RUN_COMMAND).setPackage(context.packageName)
                .putExtra(EXTRA_COMMAND, command)
        )
        return true
    }

    /**
     * `termux.run(line, opts?)`: runs [line] in Termux's shell, in the background, and waits for it:
     * `{ stdout, stderr, code }`, with `code` nil/null when Termux gives no exit code. It needs `@uses termux`
     * and its switch, and the internet, as a command in Termux reaches any site. A plugin can't open a
     * Termux session. `opts.timeout` is the seconds to wait (1 to 60, 30 by default), and the run makes
     * room for it as a request's does. When Termux can't run it (not installed, no permission,
     * `allow-external-apps` off, no answer), the run stops with the words `t` uses.
     */
    fun termuxRun(line: String, opts: Map<*, *>? = null): Map<String, Any?> {
        live()
        runWidget.goesOn()
        if (!may(TERMUX, "termux.run")) deny(TERMUX, "Running commands in Termux is off for this plugin")
        // A command in Termux reaches any site, so it needs the internet, as a request does.
        needInternet("termux.run")
        if (line.isBlank()) throw IllegalArgumentException("termux.run expects a command line")
        // The line goes to Termux's shell, and from there anywhere: it must never hold a secret.
        if (redact(line) != line) throw IllegalArgumentException("termux.run refused the line\nIt contains one of this plugin's secrets")
        val wait = termuxTimeoutMs(opts?.get("timeout"))
        flush() // show what was logged before a slow command
        stretchFor(wait)
        val waitMs = minOf(remainingMs(), wait)
        val outcome = com.mtwabpin.kolahal.termux.TermuxRunner.run(
            context, com.mtwabpin.kolahal.termux.Termux.request(line), waitMs,
        )
        return when (outcome) {
            is com.mtwabpin.kolahal.termux.Termux.Outcome.Done ->
                mapOf("stdout" to outcome.stdout, "stderr" to outcome.stderr, "code" to outcome.code)
            // The run's own time was up first: it stops as at its timeout.
            is com.mtwabpin.kolahal.termux.Termux.Outcome.NoAnswer -> if (waitMs < wait) timedOut()
            else throw java.io.IOException(com.mtwabpin.kolahal.termux.TermuxMessages.of(outcome, plugin = true))
            else -> throw IllegalStateException(com.mtwabpin.kolahal.termux.TermuxMessages.of(outcome, plugin = true))
        }
    }

    /** Whether this run had its backup already: `backup.text`, `backup.zip` and `backup.files` give it once a run ([backup]). */
    private var backupTaken = false

    /**
     * `backup.text()`: the whole backup as JSON text, as Settings → Backup → Export everything writes it, made now
     * ([com.mtwabpin.kolahal.data.PluginBackup]), so that a plugin can upload it. It needs `@uses backup`.
     * - Its switch off, the run stops with an error that names it: an empty text would look like an empty backup.
     * - A backup too big to import again stops the run with what [com.mtwabpin.kolahal.data.Backup.TooBig] says.
     * - Once a run, with the calls below. A second one is an error: it takes home's time, and the plugin keeps the first.
     * - It has no databases: those are in the zip ([backupZip]).
     * The run makes room for the wait as for a request's ([BACKUP_WAIT_MS]).
     */
    fun backupText(): String {
        return backup("backup.text", BACKUP_WAIT_MS) { com.mtwabpin.kolahal.data.PluginBackup.text(context) }
    }

    /**
     * `backup.zip()`: the backup as Export everything writes it, with the plugins' databases, in a file for this run only:
     * `{ file, size, left }`. It may be as large as all of a run's files together. `left` names the plugins whose database
     * couldn't be read, so that a plugin which keeps its own copies doesn't take one for deleted.
     */
    fun backupZip(): Map<String, Any?> = backup("backup.zip", BACKUP_FILES_WAIT_MS) {
        val file = runFiles.create()
        val left = com.mtwabpin.kolahal.data.PluginBackup.zip(context, file)
        val size = file.length()
        runFiles.count(file)
        mapOf("file" to runFiles.keep(file, ZIP, com.mtwabpin.kolahal.data.BackupZip.FILE_NAME), "size" to size, "left" to left)
    }

    /** `backup.files()`: what `backup.zip` has in it, one file each: `{ files = { { name, file, size }, … }, left }`. */
    fun backupFiles(): Map<String, Any?> = backup("backup.files", BACKUP_FILES_WAIT_MS) {
        val made = com.mtwabpin.kolahal.data.PluginBackup.files(context, runFiles::create)
        val files = made.parts.map { part ->
            val size = part.file.length()
            runFiles.count(part.file)
            val type = if (part.name.endsWith(".json")) "application/json" else SQLITE
            mapOf("name" to part.name, "file" to runFiles.keep(part.file, type, part.name.substringAfterLast('/')), "size" to size)
        }
        mapOf("files" to files, "left" to made.leftOut)
    }

    /**
     * One of the calls that give the backup, [call], around [make]. A backup copies the plugin's own database too, which
     * waits for the run's transaction: inside one it is an error at once.
     */
    private fun <T> backup(call: String, waitMs: Long, make: () -> T): T {
        live()
        runWidget.goesOn()
        if (!may(BACKUP, call)) deny(BACKUP, "Your full backup is off for this plugin")
        runDb.release(call)
        synchronized(this) {
            if (backupTaken) throw IllegalStateException("$call works once a run\nbackup.text, backup.zip and backup.files count together")
            backupTaken = true
        }
        flush() // show what was logged before the wait
        stretchFor(waitMs)
        return try {
            make().also {
                // The plugin may keep it in place of a good one, so the person must know.
                if (com.mtwabpin.kolahal.data.DamagedDb.held(context)) logError("$scriptName: its backup is without what was in the damaged database")
            }
        } catch (e: com.mtwabpin.kolahal.data.Backup.TooBig) {
            // Its own words, which say what to make smaller ("the backup would be 70 MB, more than …").
            throw IllegalStateException(e.message.orEmpty().replaceFirstChar { it.uppercase() })
        }
    }

    /**
     * `schedule.at(time, opts?)`: runs this script once at [time], in seconds ([PlannedRuns.set]). It needs
     * `@uses schedule`. With its switch off, the run stops with an error that names it: a script that
     * went on would believe that its next run is set.
     */
    fun scheduleAt(time: Any?, opts: Any?) {
        live()
        if (!may(PlannedRuns.USES, "schedule.at")) deny(PlannedRuns.USES, PlannedRuns.OFF)
        if (scriptId == null) throw IllegalStateException("schedule.at() only works in saved plugins\nThe run it sets is the plugin's")
        val run = PlannedRuns.read(time, opts, ::redact)
        val script = ScriptRepository.get(context).byId(scriptId)
            ?: throw IllegalStateException("schedule.at: this plugin was deleted")
        PlannedRuns.set(context, script, run)
    }

    /** `schedule.list()`: this script's waiting runs, the earliest first, with `at` in seconds. Empty with its switch off. */
    fun scheduleList(): List<Map<String, Any?>> {
        live()
        if (!may(PlannedRuns.USES, "schedule.list") || scriptId == null) return emptyList()
        return PlannedRuns.of(context, scriptId).map { run ->
            buildMap<String, Any?> {
                put("id", run.id)
                put("at", run.at / 1000)
                run.args?.let { put("args", it) }
            }
        }
    }

    /**
     * `schedule.cancel(id?)`: cancels the waiting run with the id in [args], or all of them when it was called
     * with nothing. Whether there was one; false with its switch off. An id that is nil is an error: a script
     * that lost its id meant one run, not all.
     */
    fun scheduleCancel(args: List<Any?>): Boolean {
        live()
        if (!may(PlannedRuns.USES, "schedule.cancel") || scriptId == null) return false
        val id = if (args.isEmpty()) null else PlannedRuns.readId("schedule.cancel", args[0])
        return PlannedRuns.cancel(context, scriptId, id) > 0
    }

    /** This run's links for `web.open`: when it may open one, and how many it has ([WebOpen.Turns]). */
    private val webOpens = WebOpen.Turns(started = started, byScript = byScript)

    /**
     * `web.open(url)`: opens a web link as a tap on a line's link does. Home opens it ([ACTION_OPEN_URL]),
     * with the address alone. True when the link went to home to open.
     * - A link that isn't an http or https address of at most [WebOpen.MAX_LENGTH] characters is an error.
     * - Like every link, it needs the internet: without it, the run stops as at a request.
     * - Only in a run that a person started ([started]), at most [WebOpen.MAX_PER_RUN] a run, and
     *   never with a secret in it. Otherwise it logs why (once a run, but a secret each time) and returns false.
     */
    fun webOpen(url: String): Boolean {
        live()
        val link = WebOpen.address(url, ::redact)
        needInternet("web.open")
        if (sample) return false
        when (val turn = webOpens.next(holdsSecret = redact(link) != link)) {
            is WebOpen.Turn.Refused -> {
                turn.line?.let(::logError)
                return false
            }

            WebOpen.Turn.Open -> Unit
        }
        effects++
        flush()
        context.sendBroadcast(
            android.content.Intent(ACTION_OPEN_URL).setPackage(context.packageName)
                .putExtra(EXTRA_URL, link)
        )
        return true
    }

    /** GET with a per-script cache. Returns the stored response if it is younger than [maxAgeSeconds]. */
    fun httpCached(url: String, maxAgeSeconds: Int): Map<String, Any?> {
        val key = runSecrets.urlKey(HTTP_CACHE, url)
        val cached =
            store.get(key)?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() }
        val at = (cached?.get("at") as? Number)?.toLong() ?: 0L
        // A response cached before bodies holding a key were excluded is removed now, and not returned.
        val kept = cached?.get("body") as? String
        if (kept != null && redact(kept) != kept) {
            store.set(key, null)
        } else if (cached != null && KvStore.isFresh(at, System.currentTimeMillis(), maxAgeSeconds * 1000L)) {
            return mapOf(
                "status" to 200,
                "ok" to true,
                "body" to cached["body"],
                "headers" to emptyMap<String, String>(),
                "cached" to true
            )
        }
        val resp = httpGet(url, call = "http.cached")
        // A body near the store's value cap isn't cached, because the store would refuse it anyway.
        val body = resp["body"] as? String
        // A site can send a key back, and a store goes into backups, so a body that holds a key isn't kept.
        // An answer that came after the run ended (a JavaScript call not awaited) isn't kept, because the run changes nothing then.
        if (!over && resp["ok"] == true && (body?.length
                ?: 0) < KvStore.MAX_VALUE / 2 && (body == null || redact(body) == body)
        ) {
            val entry = Json.stringify(mapOf("at" to System.currentTimeMillis(), "body" to body))
            runCatching { keep(key, entry) }
        }
        return resp + ("cached" to false)
    }

    /** The `event` of a run for what you shared ([PluginShare]): its picture becomes a file of this run, as `save = true` gives. */
    internal fun shared(from: PluginShare.Handed): Map<*, *> {
        val picture = from.picture ?: return from.event
        return from.event + ("file" to keptPicture(runFiles.adopt(picture), from.type))
    }

    /** [event], with a picture made up for a sample share of one, from Run with… ([ScriptMeta.sampleEvent]). */
    internal fun withSample(event: Map<*, *>?): Map<*, *>? {
        if (event == null || event["name"] != PluginShare.EVENT || event["kind"] != "image") return event
        val file = runFiles.create()
        val picture = android.graphics.Bitmap.createBitmap(SAMPLE_PX, SAMPLE_PX, android.graphics.Bitmap.Config.ARGB_8888)
        picture.eraseColor(android.graphics.Color.GRAY)
        file.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        runFiles.count(file)
        return event + ("file" to keptPicture(file, "image/png"))
    }

    private fun keptPicture(file: File, type: String?): String {
        val ending = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
        return runFiles.keep(file, type, "picture" + ending?.let { ".$it" }.orEmpty())
    }

    fun storeGet(key: String): String? = store.get(key)

    fun storeSet(key: String, value: String?) {
        live()
        // A store goes into backups, so it must never hold a secret.
        require(redact(key) == key && (value == null || redact(value) == value)) { "store.set refused the key or value\nIt contains one of this plugin's secrets" }
        keep(key, value)
    }

    private fun keep(key: String, value: String?) = keep(store, key, value)

    companion object {
        /**
         * Sets [key] in [store], a plugin's. Cached responses count toward the store's limits. When it is full, the other ones
         * make room: they are only a cache, and must not keep out what the plugin itself stores.
         */
        internal fun keep(store: KvStore, key: String, value: String?) = try {
            store.set(key, value)
        } catch (_: KvStore.Full) {
            store.deleteStartingWith(HTTP_CACHE, except = key)
            store.set(key, value)
        }

        /**
         * `ctx.actions`, as stored ([LogContext.ACTIONS]): up to [MAX_ACTIONS] buttons, each
         * `{ label, args }`, or with names, `{ label = …, args = …, form = …, danger = …, style = … }`.
         * A tap runs the script again with the args (and `event.name` "action"); with a form, a sheet
         * asks for its values first, read as a widget's form is ([WidgetParser.lineForm]), with
         * [redact] masking secrets in it. The style "link" draws the button as a link in the log's
         * own font ([ACTION_STYLES]). Anything else is an error that says what to pass.
         */
        internal fun lineActions(raw: Any?, redact: (String) -> String): String? {
            if (raw == null) return null
            val bad = "ctx.actions expects a list of buttons, each { label, args }"
            val list = Json.listOrNull(raw) ?: throw IllegalArgumentException(bad)
            if (list.size > MAX_ACTIONS) throw IllegalArgumentException("ctx.actions: at most $MAX_ACTIONS buttons")
            fun text(v: Any?) = when (v) {
                null -> ""
                is Double -> Json.numberText(v)
                else -> v.toString()
            }.replace('\n', ' ').trim()

            val buttons = list.mapIndexed { i, b ->
                // A pair, { "Snooze", "snooze 30" }, or a table with names.
                val named = b as? Map<*, *>
                val pair = if (named == null) b as? List<*> ?: throw IllegalArgumentException(bad) else null
                val at = "button ${i + 1}: "
                if (named != null) {
                    val unknown = named.keys.map { it.toString() }.filter { it !in ACTION_FIELDS }
                    if (unknown.isNotEmpty()) throw IllegalArgumentException(
                        "ctx.actions: ${at}no field ${unknown.joinToString { "'${it.takeWhole(24)}'" }}; use ${ACTION_FIELDS.joinToString()}"
                    )
                }
                val label = StyledText.strip(text(named?.get("label") ?: pair?.getOrNull(0))).takeIf { it.isNotEmpty() }
                    ?: throw IllegalArgumentException("ctx.actions: each button needs a label")
                // Never cut, as a widget's tap isn't: a cut "open <link>" would run with other args.
                val args = text(named?.get("args") ?: pair?.getOrNull(1))
                if (args.length > MAX_ACTION_ARGS) throw IllegalArgumentException(
                    "ctx.actions: ${at}args is over $MAX_ACTION_ARGS characters: keep the long part in store and pass its key"
                )
                val form = named?.let { WidgetParser.lineForm(it["form"], at, redact) }
                if (form != null && named?.get("args") == null) throw IllegalArgumentException("ctx.actions: ${at}form goes with args")
                val danger = named?.get("danger")?.let {
                    it as? Boolean ?: throw IllegalArgumentException("ctx.actions: ${at}danger must be true or false")
                } ?: false
                val link = when (val style = named?.get("style")) {
                    null, "button" -> false
                    LINK_STYLE -> true
                    else -> throw IllegalArgumentException(
                        "ctx.actions: ${at}style must be ${ACTION_STYLES.joinToString(" or ") { "\"$it\"" }}, not '${style.toString().takeWhole(24)}'"
                    )
                }
                storedAction(label, args, form, danger, link)
            }
            return storedActions(buttons, "ctx.actions")
        }

        /**
         * `notify`'s `ctx.actions`: up to [MAX_ACTIONS] buttons, each `{ label, args }` to run the script
         * again or `{ label, url }` to open a link, with the names a widget's buttons have. The links aren't
         * checked yet. [saved]: false for code typed at the prompt, which a tap couldn't run again:
         * its buttons with args are left out, as under a line. Anything else is an error that says what to pass.
         */
        internal fun notifyButtons(raw: Any?, saved: Boolean): List<NotificationActions.Button> {
            if (raw == null) return emptyList()
            val bad = "notify: actions expects a list of buttons, each { label, args } or { label, url }"
            val list = Json.listOrNull(raw) ?: throw IllegalArgumentException(bad)
            if (list.size > MAX_ACTIONS) throw IllegalArgumentException("notify: at most $MAX_ACTIONS buttons")
            fun text(v: Any?): String? = when (v) {
                null -> null
                is String -> v
                is Double -> Json.numberText(v)
                is Number -> v.toString()
                else -> throw IllegalArgumentException(bad)
            }?.replace('\n', ' ')?.trim()
            return list.mapIndexedNotNull { i, b ->
                val at = "notify: button ${i + 1}"
                // A pair, { "Done", "done 12" }, is read as under a line.
                val fields = (b as? List<*>)?.takeIf { it.size == 2 }?.let { (label, args) -> mapOf("label" to label, "args" to args) }
                    ?: b as? Map<*, *> ?: throw IllegalArgumentException(bad)
                fields.keys.map { it.toString() }.firstOrNull { it !in NOTIFY_ACTION_FIELDS }?.let {
                    throw IllegalArgumentException("$at has no field '${it.takeWhole(24)}'\nUse ${NOTIFY_ACTION_FIELDS.joinToString()}")
                }
                val label = StyledText.strip(text(fields["label"]).orEmpty()).takeWhole(MAX_ACTION_LABEL).ifEmpty {
                    throw IllegalArgumentException("$at needs a label")
                }
                val args = text(fields["args"])
                val url = text(fields["url"])
                if ((args == null) == (url == null)) throw IllegalArgumentException("$at needs args or url, not both")
                if (args != null && args.length > MAX_ACTION_ARGS) throw IllegalArgumentException(
                    "$at: args is over $MAX_ACTION_ARGS characters\nKeep the long part in store and pass its key"
                )
                if (url != null && Net.webUrl(url) == null) throw IllegalArgumentException("$at: url isn't a web link")
                NotificationActions.Button(label, args, url).takeIf { saved || url != null }
            }
        }

        /**
         * One button under a line as [LogContext.ACTIONS] keeps it. A plain button is a pair, label and
         * args; a form or danger adds two; a link adds a fifth, "link", after those two.
         */
        internal fun storedAction(label: String, args: String, form: WidgetForm?, danger: Boolean, link: Boolean = false): List<Any?> =
            listOf<Any?>(label.takeWhole(MAX_ACTION_LABEL), args) +
                    (if (form != null || danger || link) listOf(form?.let(WidgetJson::formMap), danger) else emptyList()) +
                    (if (link) listOf(LINK_STYLE) else emptyList())

        /** [buttons], each a [storedAction], as [LogContext.ACTIONS] keeps them; null for none. Too long is an error that names [call]. */
        internal fun storedActions(buttons: List<List<Any?>>, call: String): String? {
            if (buttons.isEmpty()) return null
            val json = Json.stringify(buttons)
            // A line's context keeps a quarter of a field ([lineOf]): past that, a form would be cut and lost.
            if (json.length > LogRepository.MAX_FIELD / 4) throw IllegalArgumentException(
                "$call: the buttons and their forms are over ${LogRepository.MAX_FIELD / 4} characters\nKeep notIn lists short"
            )
            return json
        }

        /** The longest a request may ask to wait (`timeout`), in seconds. */
        const val MAX_REQUEST_TIMEOUT_S = 60L

        /** The longest a run may go on once a request stretched it ([stretchFor]). */
        const val MAX_RUN_MS = ScriptWorker.MAX_TIMEOUT_MS

        /** The time a stretched run keeps after its request's wait, for the script's own work. */
        const val STRETCH_AFTER_MS = 10_000L

        /**
         * A request's `timeout`, in seconds, as milliseconds: from 1 to [MAX_REQUEST_TIMEOUT_S] (120 is 60).
         * Null when it is missing, and the request waits as any other.
         */
        fun requestTimeoutMs(value: Any?): Long? = timeoutMs("http.request", value)

        /** The `@uses` item of `termux.run`. */
        const val TERMUX = "termux"

        /**
         * `termux.run`'s `timeout`, in seconds, as milliseconds: from 1 to [MAX_REQUEST_TIMEOUT_S].
         * Missing, it is [com.mtwabpin.kolahal.termux.Termux.PLUGIN_WAIT_MS].
         */
        fun termuxTimeoutMs(value: Any?): Long =
            timeoutMs("termux.run", value) ?: com.mtwabpin.kolahal.termux.Termux.PLUGIN_WAIT_MS

        /** The type of a file whose own isn't known. */
        private const val BYTES = "application/octet-stream"
        private const val ZIP = "application/zip"
        private const val SQLITE = "application/vnd.sqlite3"
        private const val ONLY_IN_BODY = "http.base64 goes in a request's body only\nNot in its address, headers or auth"

        /** `http.request`'s `save`: true for this run only, or a name in its folder. Null without one, or with false. */
        internal fun saveOf(value: Any?): Save? = when (value) {
            null, false -> null
            true -> Save.ForTheRun
            is String -> Save.Named(value)
            else -> throw IllegalArgumentException("http.request: save is true, or a file name\nWith true, the file is there for this run only")
        }

        /** Up to [most] bytes of the stream. */
        private fun java.io.InputStream.readAtMost(most: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (out.size() < most) {
                val n = read(buffer, 0, minOf(buffer.size, most - out.size()))
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }

        /** The `@uses` item of `backup.text`, `backup.zip` and `backup.files`. */
        const val BACKUP = "backup"

        /**
         * How long `backup.text` may wait for home to make the backup. The run makes room for it as for a
         * request's wait ([stretchFor]): the time goes to Kolahal's work, not the plugin's.
         */
        const val BACKUP_WAIT_MS = 30_000L

        /** The same for `backup.zip` and `backup.files`, which copy the databases too. */
        const val BACKUP_FILES_WAIT_MS = 90_000L

        /**
         * `http.request`'s `auth` as its user and password, still with their secrets' marks: null without one.
         * HTTP Basic is the only kind, so `auth` takes `user` and `password`, both text, and nothing else.
         * What can't be sent as asked is an error, not a quiet choice: an `auth` of another shape, a user with
         * a colon (Basic joins the two with one, so the server would split them elsewhere), and `auth` beside
         * an Authorization header of the script's own.
         */
        fun basicAuth(auth: Any?, headers: Map<*, *>?): Pair<String, String>? {
            if (auth == null) return null
            val bad = "http.request: auth is { user, password }, both text"
            val m = auth as? Map<*, *> ?: throw IllegalArgumentException(bad)
            if (m.keys.any { it != "user" && it != "password" }) {
                throw IllegalArgumentException("http.request: auth takes only user and password\nIt sends HTTP Basic auth, no other kind")
            }
            val user = m["user"] as? String ?: throw IllegalArgumentException(bad)
            val password = m["password"] as? String ?: throw IllegalArgumentException(bad)
            if (':' in user) throw IllegalArgumentException(USER_COLON)
            if (headers?.keys?.any { it.toString().equals("Authorization", ignoreCase = true) } == true) {
                throw IllegalArgumentException("http.request: auth and an Authorization header can't go together\nRemove one of them")
            }
            return user to password
        }

        /**
         * The Authorization header of HTTP Basic auth: `Basic ` and base64 of `user:password` in UTF-8. [user] and
         * [password] are the values, after their marks were filled; a user that its secret filled with a colon is an
         * error, as one written so is ([basicAuth]).
         */
        fun basicHeader(user: String, password: String): String {
            if (':' in user) throw IllegalArgumentException(USER_COLON)
            return okhttp3.Credentials.basic(user, password, Charsets.UTF_8)
        }

        private const val USER_COLON = "http.request: auth's user can't have a colon (:)"

        /**
         * The `timeout` of [call], in seconds, as milliseconds: from 1 to [MAX_REQUEST_TIMEOUT_S]. Null
         * when it is missing. Anything but a number is an error.
         */
        private fun timeoutMs(call: String, value: Any?): Long? {
            if (value == null) return null
            val s = (value as? Number)?.toDouble()?.takeIf { !it.isNaN() }
                ?: throw IllegalArgumentException("$call: timeout is a number of seconds")
            return (s.coerceIn(1.0, MAX_REQUEST_TIMEOUT_S.toDouble()) * 1000).toLong()
        }

        /**
         * Where a run that ends at [deadline] ends once a request at [now] asks to wait [waitMs]: the
         * later of its end and the wait plus [STRETCH_AFTER_MS], but no later than [MAX_RUN_MS] after [startedAt].
         */
        fun stretchedEnd(now: Long, waitMs: Long, deadline: Long, startedAt: Long): Long =
            maxOf(deadline, minOf(now + waitMs + STRETCH_AFTER_MS, startedAt + MAX_RUN_MS))

        /** The most of a response's body that is read (bytes). */
        internal const val MAX_BODY = 4L * 1024 * 1024
        private const val MAX_SEEN = 500

        /** The longest status line (characters): the first line of its text, cut. */
        internal const val STATUS_MAX = 80

        /**
         * [v], a number given to `sleep` or `http.cached`, or null when it is none.
         * A number written as text counts, as a run's arguments are texts. Both languages read it here:
         * Lua's own reading as a whole number gives 0 for one with a fraction, such as 1000 / 3.
         */
        private fun numeric(v: Any?): Double? = when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }

        /**
         * The milliseconds `sleep([v])` waits: [v] is in seconds, and may have a fraction. Anything but a number is no
         * wait, and so is one below 0. More than [SLEEP_MAX_MS] is an error: it was most likely meant as milliseconds.
         */
        internal fun sleepMs(v: Any?): Long {
            val ms = (numeric(v)?.takeIf { !it.isNaN() } ?: return 0L) * 1000
            require(ms <= SLEEP_MAX_MS) { SLEEP_TOO_LONG }
            return Math.round(ms.coerceAtLeast(0.0))
        }

        /** For how many seconds `http.cached(url, [v])` keeps a response: [CACHED_S] without a number. */
        internal fun cachedSeconds(v: Any?): Int =
            numeric(v)?.toLong()?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: CACHED_S

        private const val CACHED_S = 600

        /** The longest pause `sleep` takes (milliseconds). */
        const val SLEEP_MAX_MS = 5_000L

        /** What `sleep` says of a longer one, and the editor of a call that asks for it ([ScriptCheck]). */
        const val SLEEP_TOO_LONG = "sleep takes seconds, up to ${SLEEP_MAX_MS / 1_000}: sleep(0.3) waits 300 ms"

        /** How often one run can change a value it gives shaders, before the last ones wait for its end. */
        const val MAX_GIVES_PER_RUN = 40

        /** What `status(text, opts)` takes in opts. */
        private val STATUS_OPTIONS = listOf("progress", "refresh", "color")
        const val ACTION_RUN_COMMAND = "com.mtwabpin.kolahal.RUN_COMMAND"

        const val EXTRA_COMMAND = "command"

        /** `web.open`'s link, on its way to home, which opens it ([HostApi.webOpen]). */
        const val ACTION_OPEN_URL = "com.mtwabpin.kolahal.OPEN_URL"

        /**
         * The end of a run that could open the plugin's page ([pageShow]), to the main process: the
         * plugin's name ([EXTRA_SCRIPT]), the run's arguments ([EXTRA_ARGS]) and the page it showed
         * ([EXTRA_PAGE]), which is missing when it showed none.
         */
        const val ACTION_PAGE = "com.mtwabpin.kolahal.PLUGIN_PAGE"
        const val EXTRA_SCRIPT = "script"
        const val EXTRA_ARGS = "args"
        const val EXTRA_PAGE = "page"
        const val EXTRA_URL = "url"

        /** The context keys a script's line may carry. Anything else is dropped. */
        private val SCRIPT_CTX = setOf(
            LogContext.URL,
            LogContext.IMAGE,
            LogContext.COPY,
            LogContext.MONO,
            LogContext.GAP
        )

        /** The prefix of the store key for a response that `http.cached` keeps. */
        const val HTTP_CACHE = "http.cache:"

        /** Commands that send their words to a site (through the browser or another app). */
        private val WEB_COMMANDS = setOf("search", "yt", "wiki", "maps", "play")
        private val METHODS_REQUIRING_BODY = setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")

        /** A script's requests follow their redirects themselves ([Net.follow]). */
        private val client get() = Net.oneHop

        /** The most lines one run may log. A runaway loop stops filling the log here. */
        const val MAX_LINES_PER_RUN = 500

        /** The most characters one run may log, including its lines' links and other context. */
        const val MAX_CHARS_PER_RUN = 256 * 1024

        /** The most commands one run may send with launcher.run. Home logs the output of each one. */
        const val MAX_COMMANDS_PER_RUN = 10

        /** The most notifications one run may post. */
        const val MAX_NOTIFY_PER_RUN = 10

        /** The most status line writes one run may make, before the last one waits for its end. */
        const val MAX_STATUS_PER_RUN = 20

        /** Where the runs' timers wait until a card hears of a new content ([runWidget]). */
        private val widgetTimer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** The most `widget.show` and `widget.clear` calls that count in one run. */
        const val MAX_WIDGET_PER_RUN = 20

        /** The largest description `widget.show` stores, as JSON (bytes). */
        const val MAX_WIDGET_BYTES = 32 * 1024

        /** How many times a run can change its lines with `line.set`, before the last ones wait for its end. */
        const val MAX_SETS_PER_RUN = 300

        /** At most this many buttons on a line (`ctx.actions`), each label at most [MAX_ACTION_LABEL] characters, its arguments [MAX_ACTION_ARGS]. */
        const val MAX_ACTIONS = 3
        const val MAX_ACTION_LABEL = 24
        const val MAX_ACTION_ARGS = 200

        /** The fields of a button on a notification. */
        val NOTIFY_ACTION_FIELDS = listOf("label", "args", "url")

        /** The side of the sample picture ([withSample]), in pixels. */
        private const val SAMPLE_PX = 64

        /** The fields of a button written with names, in `ctx.actions`. */
        val ACTION_FIELDS = listOf("label", "args", "form", "danger", "style")

        /** How many notifications `notifications.recent` gives at most, and when the script names no number. */
        const val MAX_NOTIFICATIONS = 50
        const val DEFAULT_NOTIFICATIONS = 20

        /** The styles of a button under a line: "button", a tonal pill (the default), or "link", text like the log's links. */
        val ACTION_STYLES = listOf("button", LINK_STYLE)
        const val LINK_STYLE = "link"

        /** The longest message `form.error` hands to the sheet; the rest is cut. */
        const val MAX_REFUSAL = 200

        /** What the sheet says for `form.error` with no message. */
        const val FORM_REFUSED = "Not saved"

        /** The longest text clipboard.set accepts (characters). */
        const val MAX_CLIP = 100_000

        /**
         * The mark of a sensitive clip, ClipDescription.EXTRA_IS_SENSITIVE. Android 13 named it, and
         * apps set it before that too, so it is read on every version.
         */
        const val CLIP_SENSITIVE = "android.content.extra.IS_SENSITIVE"

        /** Whether a clip with [description] is marked sensitive ([CLIP_SENSITIVE]). */
        fun isSensitive(description: android.content.ClipDescription?): Boolean =
            description?.extras?.getBoolean(CLIP_SENSITIVE, false) == true
    }
}

/**
 * Whether a person started a run: they typed the plugin's name, or tapped its widget, page, line or button. Not a
 * timer or an event ([interactive] is false), not another plugin or a rule ([byScript]), and not home itself, which
 * runs the screensaver ([saver]) while nobody is there.
 * It is outside [HostApi] so a JVM test can call it without Android.
 */
internal fun startedByPerson(interactive: Boolean, byScript: Boolean, saver: String?): Boolean =
    interactive && !byScript && saver == null

/**
 * What `device.unlockLimit()` gives for the setting's [value]: the limit, or null for 0 (none).
 * It is outside [HostApi] so a JVM test can call it without Android.
 */
internal fun unlockLimitOf(value: Int): Int? = value.takeIf { it > 0 }

/** The most days `device.unlocks(days)` returns: as many as the `unlocks` command shows. */
internal const val MAX_UNLOCK_DAYS = 30

/**
 * How many days `device.unlocks(days)` returns, for the argument [days] a script passed:
 * - nothing (`nil`, `null`, no argument): null. The call then returns today's count as a number.
 * - a number: that many days, from 1 to [MAX_UNLOCK_DAYS]. A fraction is dropped, and a number
 *   out of that range is held at its nearest end.
 * - anything else: an error that says what to pass.
 *
 * It is outside [HostApi] so a JVM test can call it without Android.
 */
internal fun unlockDays(days: Any?): Int? = when (days) {
    null -> null
    is Number -> days.toDouble()
        .let { if (it.isNaN()) 1 else it.coerceIn(1.0, MAX_UNLOCK_DAYS.toDouble()).toInt() }

    else -> throw IllegalArgumentException("device.unlocks: days must be a number from 1 to $MAX_UNLOCK_DAYS")
}
