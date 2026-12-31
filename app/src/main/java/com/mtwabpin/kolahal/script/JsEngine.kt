// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.JsObject
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.binding.toJsObject
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StyledText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * QuickJS through quickjs-kt. Network helpers are `async`, so scripts can `await` them (and use
 * `Promise.all` for parallel fetches). Only the bindings below are exposed. QuickJS has no file,
 * process or network access of its own.
 */
class JsEngine : ScriptEngine {

    override suspend fun run(
        code: String,
        chunkName: String,
        host: HostApi,
        timeoutMs: Long,
        repl: Boolean,
        args: List<String>,
        event: Map<*, *>?,
        modules: Map<String, String?>,
    ): String? {
        val js = synchronized(lifecycle) { QuickJs.create(Dispatchers.IO) }
        host.lang = ScriptLang.JS
        host.startClock(timeoutMs)
        // The watchdog interrupts the run at its end. QuickJS then stops, but only at points where the bytecode
        // checks. Some built-ins never check (Array.prototype.includes over 2^53 slots). Promise jobs that queue
        // one another do stop. If the run goes on all the same, the watchdog ends the process.
        val watchdog = RunWatchdog(host, timeoutMs, nativeLimitMb = null, interrupt = js::interruptEvaluation)
        try {
            js.memoryLimit = MEMORY_LIMIT
            js.maxStackSize = MAX_STACK
            // QuickJS's own limit is set once for an evaluation, and the time the script waits for a request counts too.
            // So it is the longest a run may take: a request may move the end while the script runs ([HostApi.stretchedTo]).
            js.evaluationTimeoutMillis = maxOf(timeoutMs, HostApi.MAX_RUN_MS)
            bindHost(js, host)
            // Scripts may `return` (see below). The value comes back through a binding, because evaluate
            // does not unwrap returned promises.
            var result: Any? = null
            js.function("__kolahal_done") { args -> result = args.getOrNull(0) }
            js.function("__kolahal_screen_done") { args -> screenResult = args.getOrNull(0) }
            js.evaluate<Any?>(
                "globalThis.args = ${Json.stringify(args)}; globalThis.argline = ${
                    Json.stringify(
                        args.joinToString(" ")
                    )
                };" +
                        " globalThis.event = ${Json.stringify(event)}; globalThis.options = ${
                            Json.stringify(
                                host.options
                            )
                        };",
                filename = "kolahal/args.js",
            )
            // Kolahal's own files have a folder in their names, for an error's place: no module of a plugin can be called that.
            js.evaluate<Any?>(GUARD, filename = "kolahal/guard.js")
            js.evaluate<Any?>(TRANSACTION, filename = "kolahal/transaction.js")
            js.evaluate<Any?>(SCREEN, filename = "kolahal/screen.js")
            if (modules.isNotEmpty()) addModules(js, modules, chunkName)
            // A REPL line that ends with log(…) has its line's handle as its value, which reads as {}: it prints nothing.
            if (repl) {
                val value = js.evaluate<Any?>(code, filename = "$chunkName.js")
                    ?.takeUnless { it is Map<*, *> && it.isEmpty() && host.effects > 0 }?.let(::render)
                runScreen(js, host, watchdog)
                return value
            }
            // Wrapped so that scripts may `return`. Top-level await makes evaluate() wait until the script completes.
            js.evaluate<Any?>(
                "__kolahal_done(__kolahal_out(await (async () => {\n$code\n})()));",
                filename = "$chunkName.js"
            )
            runScreen(js, host, watchdog)
            return result?.let(::render)
        } finally {
            // Finish first. Closing cancels the jobs still waiting, but a request that one of them made
            // (a call not awaited) answers later on its own thread, and must change nothing then.
            host.finish()
            // Closing waits for the engine. A run stuck in a job loop never gets past it, so the
            // watchdog, still running, stops it.
            watchdog.use { synchronized(lifecycle) { js.close() } }
        }
    }

    /**
     * Gives the script its `require` ([REQUIRE]). Each of [modules] is read here as a function that `require` calls the first
     * time, so a module's code runs then. (Text that closes that function runs its rest here already. It is the plugin's own code
     * all the same, with the same access and limits.) Its file name is its own, for the line of an error, one line down as
     * the script's is. A module that can't be read throws at its `require`, as in Lua, and says its line itself.
     */
    private suspend fun addModules(js: QuickJs, modules: Map<String, String?>, script: String) {
        js.evaluate<Any?>("($REQUIRE)(${Json.stringify(modules.mapValues { it.value != null })});", filename = "kolahal/require.js")
        for ((name, code) in modules) {
            if (code == null) continue
            val label = ScriptEngine.moduleLabel(name, script)
            try {
                js.evaluate<Any?>("__kolahal_module(\"$name\", function (module, exports) {\n$code\n});", filename = "$label.js")
            } catch (e: QuickJsInterruptedException) {
                throw e
            } catch (e: QuickJsException) {
                val line = e.lineNumber?.minus(1)?.takeIf { it > 0 }
                val why = e.message.orEmpty().lineSequence().first().removePrefix("SyntaxError: ")
                val text = if (line == null) "$label: $why" else "$label:$line: $why"
                js.evaluate<Any?>("__kolahal_module(\"$name\", null, ${Json.stringify(text)});", filename = "kolahal/require.js")
            }
        }
        js.evaluate<Any?>("delete globalThis.__kolahal_module;", filename = "kolahal/require.js")
    }

    /** What the script's screen function that ran last returned, for [runScreen]. */
    private var screenResult: Any? = null

    /**
     * Runs the screen the script opened with `tty.screen`, if it opened one. Its functions stay in
     * JavaScript: each call is an evaluation of its own, so each has a timeout of its own, which
     * QuickJS starts over at each evaluation ([ScreenSession]).
     */
    private suspend fun runScreen(js: QuickJs, host: HostApi, watchdog: RunWatchdog) {
        if (!host.hasScreen) return
        host.runScreen(object : ScreenSession.Script {
            override suspend fun call(callback: String, cols: Int, rows: Int, args: List<Any?>, limitMs: Long): Boolean {
                watchdog.call(limitMs)
                host.startClock(limitMs, screenCall = true)
                js.evaluationTimeoutMillis = limitMs
                screenResult = null
                val values = (listOf(callback, cols, rows) + args).joinToString { Json.stringify(it) }
                try {
                    js.evaluate<Any?>("__kolahal_screen_done(await __kolahal_screen($values));", filename = "kolahal/screen.js")
                } catch (_: QuickJsInterruptedException) {
                    throw ScreenSession.TimedOut()
                }
                return screenResult != false
            }

            override fun waiting(ms: Long) = watchdog.rest(ms)
        })
    }

    private fun bindHost(js: QuickJs, host: HostApi) {
        /** A call that waits, in one of [httpSlots]. What it throws is masked, as the script may see it. */
        suspend fun <T> io(block: () -> T): T = httpSlots.withPermit {
            withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (e: Exception) {
                    throw host.masked(e)
                } finally {
                    // Calls run side by side: a `widget.show` may have come while this one waited.
                    host.runWidget.goesOn()
                }
            }
        }

        // log and md.log return the line's number; guard.js turns it into the line's handle (line.set).
        js.function("log") { args ->
            val (title, body, ctx) = logArgs(args)
            host.log(title, body, ctx).takeIf { it > 0 }
        }
        js.function("__kolahal_set") { args ->
            val number = (args.getOrNull(0) as? Number)?.toInt() ?: 0
            val (title, body, ctx) = logArgs(args.drop(2).toTypedArray())
            host.setLine(number, markdown = args.getOrNull(1) == true, title, body, ctx)
        }
        js.function("logs") { args ->
            // logs(["a", "b"]) or logs("a", "b"): one title line for each.
            val list = args.singleOrNull() as? List<*> ?: args.toList()
            host.logs(list.map(::render))
        }
        js.function("status") { args -> host.status(args.str(0), args.getOrNull(1) as? Map<*, *>) }
        js.function("allowed") { args -> host.allowed(args.str(0).orEmpty()) }
        js.function("notify") { args ->
            host.notify(args.str(0) ?: "", args.str(1) ?: "", args.getOrNull(2) as? Map<*, *>)
        }
        js.define("console") {
            function("log") { args -> host.log(args.joinToString(" ") { render(it) }); Unit }
            function("error") { args -> host.logError(args.joinToString(" ") { render(it) }) }
        }
        js.define("http") {
            asyncFunction("get") { args ->
                io { toJs(host.httpGet(args.req("http.get"), args.getOrNull(1) as? Map<*, *>)) }
            }
            asyncFunction("cached") { args ->
                io {
                    toJs(
                        host.httpCached(
                            args.req("http.cached"),
                            HostApi.cachedSeconds(args.getOrNull(1))
                        )
                    )
                }
            }
            asyncFunction("request") { args ->
                val opts = args.getOrNull(0) as? Map<*, *>
                    ?: throw IllegalArgumentException("http.request expects an options object")
                io { toJs(host.httpRequest(opts)) }
            }
            // A mark for a request's body: the file goes there as Base64 when the request is sent. No await.
            function("base64") { args -> host.httpBase64(args.getOrNull(0)) }
        }
        js.define("clipboard") {
            function("get") { host.clipboardGet() }
            function("set") { args -> host.clipboardSet(args.req("clipboard.set")) }
        }
        js.define("device") {
            function("battery") { toJs(host.battery()) }
            function("network") { host.network() }
            function("vpn") { host.vpn() }
            function("unlocks") { args -> toJs(host.unlocks(args.getOrNull(0))) }
            function("unlockLimit") { host.unlockLimit() }
            function("dnd") { host.dnd() }
            function("setDnd") { args -> host.setDnd(args.req("device.setDnd")) }
            function("work") { host.work() }
            function("setWork") { args ->
                host.setWork(
                    host.onOff(
                        args.getOrNull(0),
                        "device.setWork"
                    )
                )
            }
        }
        js.define("widget") {
            function("show") { args -> host.widgetShow(args.getOrNull(0) as? Map<*, *>) }
            function("clear") { host.widgetClear() }
        }
        js.define("page") {
            function("show") { args -> host.pageShow(args.getOrNull(0) as? Map<*, *>) }
            function("log") { args -> host.pageLog(args.getOrNull(0) as? Map<*, *>) }
        }
        // tty.screen's functions stay in JavaScript: screen.js passes what is data, and calls them.
        js.define("tty") {
            function("screen") { args -> host.screenOpen(args.getOrNull(0) as? Map<*, *>) }
        }
        // The drawing calls of a screen's grid. screen.js hands them to the script as `g`.
        js.define("__kolahal_grid") {
            for (op in ScreenDrawing.CALLS) function(op) { args -> host.screenDraw(op, args.toList()) }
        }
        js.define("apps") { function("list") { toJs(host.appsList()) } }
        js.define("notifications") {
            function("recent") { args -> toJs(host.notificationsRecent(args.getOrNull(0))) }
        }
        js.define("shader") {
            function("give") { args -> host.shaderGive(args.req("shader.give"), args.getOrNull(1)) }
            function("play") { args -> host.shaderPlay(args.req("shader.play"), args.getOrNull(1)) }
            function("redraw") { host.shaderRedraw() }
            // One value, so what Lua gets as its second goes to the log.
            function("picture") { args ->
                val (made, why) = host.shaderPicture(args.getOrNull(0) as? Map<*, *>)
                if (made == null && why != null) host.log(why)
                made?.let { toJs(it) }
            }
        }
        js.define("launcher") { function("run") { args -> host.runCommand(args.req("launcher.run")) } }
        // await termux.run(line, { timeout: 30 }): it waits for Termux, as a request waits, and gives { stdout, stderr, code }.
        js.define("termux") {
            asyncFunction("run") { args -> io { toJs(host.termuxRun(args.req("termux.run"), args.getOrNull(1) as? Map<*, *>)) } }
        }
        // The whole backup, once a run: as one string, as a zip, or as the files of the zip. No await: like notes.list, it gives it at once.
        js.define("backup") {
            function("text") { host.backupText() }
            function("zip") { toJs(host.backupZip()) }
            function("files") { toJs(host.backupFiles()) }
        }
        // The plugin's own SQLite database (RunDb). No await, so nothing else of the plugin runs in the middle of a transaction.
        js.define("db") {
            function("query") { args -> toJs(host.dbQuery(args.req("db.query"), args.values("db.query")).also(::exact)) }
            function("exec") { args -> toJs(host.dbExec(args.req("db.exec"), args.values("db.exec")).filterValues { it !is Long || isExact(it) }) }
            function("batch") { args ->
                val bad = "db.batch takes a list of rows, each a list of values"
                val rows = (args.getOrNull(1) as? List<*>)?.map { it as? List<*> ?: throw IllegalArgumentException(bad) }
                host.dbBatch(args.req("db.batch"), rows ?: throw IllegalArgumentException(bad))
            }
            // transaction.js puts these steps around the script's function: db.transaction(fn).
            function("transaction") { args -> host.dbTransaction(args.req("db.transaction")) }
            // The plugin's data files (PluginDataFiles): into a table in its setup, or one as text.
            function("load") { args -> host.dbLoad(args.req("db.load"), args.str(1).orEmpty(), args.getOrNull(2) as? List<*>) }
            function("read") { args -> host.dbRead(args.req("db.read")) }
            function("size") { host.dbSize() }
            function("export") { args -> host.dbExport(args.getOrNull(0)) }
        }
        js.define("setup") { function("step") { args -> host.setupStep(args.str(0), args.getOrNull(1), args.getOrNull(2)) } }
        // The plugin's own next runs (PlannedRuns). No await: they only write to the database.
        js.define("schedule") {
            function("at") { args -> host.scheduleAt(args.getOrNull(0), args.getOrNull(1)) }
            function("list") { toJs(host.scheduleList()) }
            function("cancel") { args -> host.scheduleCancel(args.toList()) }
        }
        // The plugin's own folder (PluginFolders), and the wallpaper (PluginWallpaper). No await, as for backup.text.
        js.define("files") {
            function("list") { toJs(host.filesList()) }
            function("read") { args -> host.filesRead(args.req("files.read")) }
            function("write") { args -> host.filesWrite(args.req("files.write"), args.str(1)) }
            function("delete") { args -> host.filesDelete(args.req("files.delete")) }
            function("zip") { args -> host.filesZip(args.getOrNull(0), args.getOrNull(1)) }
        }
        js.define("wallpaper") { function("set") { args -> host.wallpaperSet(args.getOrNull(0), args.getOrNull(1)) } }
        // form.error(message, field?): in a form's run it refuses the values, elsewhere it logs an error line. It returns nothing.
        js.define("form") { function("error") { args -> host.formError(args.str(0).orEmpty(), args.str(1)) } }
        js.define("web") { function("open") { args -> host.webOpen(args.req("web.open")) } }
        // Your own lists, each behind the `@uses` item of its name ([HostData]). They read what is on the
        // phone and wait for nothing, so they are plain functions: no await. One HostData for the run: it
        // counts the todos the run changes. Each namespace must also be in guard.js `spaces`, below.
        val data = HostData(host.context, host::may, host::live, host::logError, host.eventChain, host.sample)
        js.define("todos") {
            function("list") { toJs(data.todosList()) }
            function("setDone") { args -> data.todosSetDone(args.getOrNull(0), args.getOrNull(1)) }
            // The three add calls are PluginItems', behind `@uses add`.
            function("add") { args -> host.todosAdd(args.getOrNull(0), args.getOrNull(1)) }
        }
        js.define("notes") {
            function("list") { args -> toJs(data.notesList(args.getOrNull(0))) }
            function("add") { args -> host.notesAdd(args.getOrNull(0), args.getOrNull(1)) }
        }
        js.define("reminders") {
            function("list") { toJs(data.remindersList()) }
            function("add") { args -> host.remindersAdd(args.getOrNull(0), args.getOrNull(1), args.getOrNull(2)) }
        }
        js.define("calendar") {
            function("events") { args ->
                toJs(
                    data.calendarEvents(
                        args.getOrNull(
                            0
                        )
                    )
                )
            }
        }
        js.define("feeds") { function("unread") { args -> toJs(data.feedsUnread(args.getOrNull(0))) } }
        js.define("usage") {
            function("today") { args -> toJs(data.usageToday(args.getOrNull(0))) }
            function("days") { args -> toJs(data.usageDays(args.getOrNull(0))) }
            function("data") { args -> toJs(data.usageData(args.getOrNull(0))) }
            function("unused") { args -> toJs(data.usageUnused(args.getOrNull(0))) }
            function("summary") { args ->
                toJs(
                    data.usageSummary(
                        args.getOrNull(0),
                        args.getOrNull(1)
                    )
                )
            }
        }
        js.asyncFunction("sleep") { args ->
            host.sleepAsync(
                HostApi.sleepMs(args.getOrNull(0))
            )
        }
        js.define("rss") {
            asyncFunction("fetch") { args -> io { toJs(host.rssFetch(args.req("rss.fetch"))) } }
            asyncFunction("fresh") { args -> io { toJs(host.rssFresh(args.req("rss.fresh"))) } }
            function("parse") { args -> toJs(host.rssParse(args.req("rss.parse"))) }
        }
        js.define("store") {
            function("get") { args -> host.storeGet(args.req("store.get")) }
            function("set") { args -> host.storeSet(args.req("store.set"), args.str(1)) }
        }
        js.define("md") {
            function("log") { args ->
                logArgs(args).let { (title, body, ctx) ->
                    host.logMarkdown(
                        title,
                        body,
                        ctx
                    ).takeIf { it > 0 }
                }
            }
            function("escape") { args -> Markdown.escape(args.str(0).orEmpty()) }
        }
        js.define("fmt") {
            function("bold") { args ->
                StyledText.wrap(
                    StyledText.Style.BOLD,
                    args.str(0) ?: "undefined"
                )
            }
            function("italic") { args ->
                StyledText.wrap(
                    StyledText.Style.ITALIC,
                    args.str(0) ?: "undefined"
                )
            }
            function("underline") { args ->
                StyledText.wrap(
                    StyledText.Style.UNDERLINE,
                    args.str(0) ?: "undefined"
                )
            }
            function("strike") { args ->
                StyledText.wrap(
                    StyledText.Style.STRIKE,
                    args.str(0) ?: "undefined"
                )
            }
            function("mono") { args ->
                StyledText.wrap(
                    StyledText.Style.MONO,
                    args.str(0) ?: "undefined"
                )
            }
            function("code") { args ->
                StyledText.wrap(
                    StyledText.Style.CODE,
                    args.str(0) ?: "undefined"
                )
            }
            function("color") { args ->
                StyledText.color(
                    Fmt.color("fmt.color", args.str(0)),
                    args.str(1) ?: "undefined"
                )
            }
            function("list") { args ->
                val items = args.getOrNull(0) as? List<*>
                    ?: throw IllegalArgumentException("fmt.list expects an array of items")
                StyledText.list(items.map(::render), numbered = args.getOrNull(1) == true)
            }
            function("table") { args ->
                val bad = "fmt.table expects an array of rows, each an array of cells"
                val rows = (args.getOrNull(0) as? List<*>)?.map { r ->
                    (r as? List<*>)?.map { c ->
                        if (c == null) "" else render(c)
                    } ?: throw IllegalArgumentException(bad)
                }
                    ?: throw IllegalArgumentException(bad)
                val opts = args.getOrNull(1) as? Map<*, *>
                StyledText.table(
                    rows,
                    header = opts?.get("header") == true,
                    align = opts?.get("align")?.toString().orEmpty()
                )
            }
            val fmt = Fmt(now = host::now, text = ::render)
            function("tag") { args -> fmt.tag(args.toList()) }
            function("link") { args -> fmt.link(args.toList()).also { host.madeLink = true } }
            function("bar") { args -> fmt.bar(args.toList()) }
            function("bars") { args -> fmt.bars(args.toList()) }
            function("ranges") { args -> fmt.ranges(args.toList()) }
            function("stats") { args -> fmt.stats(args.toList()) }
            // Times in Kolahal's words. A time is in seconds: Date.now() / 1000.
            function("clock") { args -> fmt.clock(args.toList()) }
            function("day") { args -> fmt.day(args.toList()) }
            function("ago") { args -> fmt.ago(args.toList()) }
            function("duration") { args -> fmt.duration(args.toList()) }
            function("plain") { args -> StyledText.plain(args.str(0).orEmpty()) }
        }
        js.define("secrets") {
            function("get") { args -> host.secretGet(args.req("secrets.get")) }
        }
    }

    /**
     * Calls that wait (requests, `termux.run`) in flight for this run, four at a time: four Termux
     * commands hold every request of the run. With `Promise.all` over hundreds of them, each waits its turn.
     */
    private val httpSlots = Semaphore(4)


    /** `(title, body?, ctx?)`, as log and md.log take them. If the second argument is an object, it is the ctx: log(title, ctx). */
    private fun logArgs(args: Array<Any?>): Triple<String, String?, Map<*, *>?> {
        val second = args.getOrNull(1)
        return if (second is Map<*, *>) Triple(args.str(0) ?: "undefined", null, second)
        else Triple(
            args.str(0) ?: "undefined",
            second?.let(::render),
            args.getOrNull(2) as? Map<*, *>
        )
    }

    private fun Array<Any?>.str(i: Int): String? = getOrNull(i)?.let { it as? String ?: render(it) }

    /** The second argument as the values of an SQL statement for [call], or null without one. */
    private fun Array<Any?>.values(call: String): List<Any?>? = getOrNull(1)?.let {
        it as? List<*> ?: throw IllegalArgumentException("$call takes its values as a list: [\"2026-12-22\", 71.4]")
    }

    /** Whether JavaScript has the whole number [n] exactly: its numbers are doubles. */
    private fun isExact(n: Long) = n in -RunDb.MAX_WHOLE..RunDb.MAX_WHOLE

    /** Throws for a whole number that JavaScript would change without a word. */
    private fun exact(rows: List<Map<String, Any?>>) {
        for (row in rows) for ((name, value) in row) {
            if (value is Long && !isExact(value)) throw IllegalStateException("$name has a number too large for JavaScript\nSelect CAST($name AS TEXT)")
        }
    }

    /** The first argument of [call] as text. */
    private fun Array<Any?>.req(call: String): String =
        str(0) ?: throw IllegalArgumentException("$call: argument 1 is required")

    /** Kotlin maps must be wrapped as [JsObject] to arrive as plain JS objects (not `Map`). */
    private fun toJs(v: Any?): Any? = when (v) {
        is JsObject -> v
        is Map<*, *> -> v.entries.associate { (k, value) -> k.toString() to toJs(value) }
            .toJsObject()

        is Collection<*> -> v.map(::toJs)
        else -> v
    }

    private fun render(v: Any?): String = when (v) {
        null -> "null"
        is String -> v
        is Map<*, *>, is Collection<*> -> Json.stringify(v)
        is Double -> Json.numberText(v)
        else -> v.toString()
    }

    private companion object {
        const val MEMORY_LIMIT = 64L * 1024 * 1024

        /**
         * How much stack a run may use. A thread has about 1 MB, which is also the engine's own limit: with that one, a
         * function that calls itself without end met the end of the thread first, and ended the process. With this one it
         * gets an error, and what the engine calls in Kolahal has room.
         */
        const val MAX_STACK = 512L * 1024

        /**
         * Held while an engine is made or closed, so that these go one at a time. quickjs-kt keeps class
         * references for the whole process in native statics. Up to 1.1.0 each engine made replaced two
         * of them (deleting the old ones) and the last engine closed deleted them all, with no lock: two
         * at once deleted one reference twice, and ART aborted the process ("attempt to remove stale
         * Global"). From 1.1.1 the library sets each reference once and keeps it. Scripts run at once in
         * the script process (widgets refreshing together), so the lock stays as a guard against that
         * crash coming back with a library update. Nothing of a script runs under it.
         * A plain monitor: both calls block and are short (a close stuck on a run is the watchdog's, which
         * kills the process), and close() runs in a `finally`, where a cancelled coroutine can't take a Mutex.
         */
        val lifecycle = Any()

        /**
         * Runs before the script. Every host function takes a plain copy of its arguments. The copy is
         * made here in JavaScript, where QuickJS watches the stack and the clock. The copy:
         * - is at most 64 levels deep. The native conversion has no depth check, so a value nested
         *   10^5 deep would overflow the thread's stack and crash the :script process.
         * - has no string over 4 MB, and no array or object over 100,000 entries. Copies on the Kotlin
         *   side don't count toward the memory cap.
         * - holds no getter or proxy that could change between the check and the conversion.
         * Calls that wait (requests, sleep) are capped at 64 in flight. Everything the guard uses is
         * taken now, so a script that later replaces Array.prototype or Function.prototype.apply
         * can't switch the guard off.
         */
        val GUARD = """
            (() => {
              const MAX_DEPTH = 64, MAX_STRING = 4 * 1024 * 1024, MAX_ENTRIES = 100000, MAX_WAITING = 64;
              const keys = Object.keys, names = Object.getOwnPropertyNames, describe = Object.getOwnPropertyDescriptor;
              const define = Object.defineProperty, isArray = Array.isArray;
              const apply = Reflect.apply, RangeErr = RangeError;
              const put = (o, k, value) => define(o, k, { value, writable: true, enumerable: true, configurable: true });
              const copy = (v, depth) => {
                if (typeof v === "string") {
                  if (v.length > MAX_STRING) throw new RangeErr("a string over 4 MB");
                  return v;
                }
                if (v === null || typeof v !== "object") return v;
                if (depth > MAX_DEPTH) throw new RangeErr("a value nested over 64 levels deep, or one that holds itself");
                if (isArray(v)) {
                  const n = v.length;
                  if (n > MAX_ENTRIES) throw new RangeErr("an array over 100,000 items");
                  const out = [];
                  for (let i = 0; i < n; i++) put(out, i, copy(v[i], depth + 1));
                  return out;
                }
                const ks = keys(v);
                if (ks.length > MAX_ENTRIES) throw new RangeErr("an object over 100,000 keys");
                const out = {};
                for (let i = 0; i < ks.length; i++) put(out, ks[i], copy(v[ks[i]], depth + 1));
                return out;
              };
              const copyAll = (a) => {
                const out = [];
                for (let i = 0; i < a.length; i++) put(out, i, copy(a[i], 1));
                return out;
              };
              let waiting = 0;
              const guard = (f, waits) => {
                if (typeof f !== "function") return f;
                if (!waits) return (...a) => apply(f, undefined, copyAll(a));
                return async (...a) => {
                  const args = copyAll(a);
                  if (waiting >= MAX_WAITING) throw new RangeErr("more than 64 requests or sleeps at once");
                  waiting++;
                  try { return await apply(f, undefined, args); } finally { waiting--; }
                };
              };
              // Bindings come read-only (and a namespace's not enumerable): each is defined over, keeping
              // its flags, and checked, so a guard that didn't take fails loudly instead of quietly.
              const install = (o, k, waits) => {
                const d = describe(o, k);
                if (!d || typeof d.value !== "function") return;
                const wrapped = guard(d.value, waits);
                define(o, k, { value: wrapped, writable: d.writable, enumerable: d.enumerable, configurable: d.configurable });
                if (o[k] !== wrapped) throw new Error("guard.js: could not wrap " + k);
              };
              const g = globalThis;
              for (const name of ["log", "logs", "status", "allowed", "notify", "__kolahal_done", "__kolahal_set", "__kolahal_screen_done"]) install(g, name, false);
              install(g, "sleep", true);
              const spaces = ["console", "http", "clipboard", "device", "apps", "notifications", "launcher", "termux", "backup", "db", "setup", "schedule", "files", "wallpaper", "web", "form", "rss", "store", "md", "fmt", "secrets", "widget", "page", "todos", "notes", "reminders", "calendar", "feeds", "usage", "shader", "tty", "__kolahal_grid"];
              for (const ns of spaces) {
                const o = g[ns];
                const ks = names(o);
                for (let i = 0; i < ks.length; i++) install(o, ks[i], (ns === "http" && ks[i] !== "base64") || ns === "termux" || (ns === "rss" && ks[i] !== "parse"));
              }
              // log and md.log return the line they logged, as a handle: line.set(title, body?, ctx?)
              // changes it in place. A handle has no properties of its own (set is on its prototype,
              // its line in a WeakMap), so a REPL line `log("x")` reads it as {} and prints nothing,
              // and a script's result that is a handle isn't logged.
              const setLine = g.__kolahal_set, lines = new WeakMap(), freeze = Object.freeze, create = Object.create, TypeErr = TypeError;
              const proto = freeze({
                set(...a) {
                  const line = lines.get(this);
                  if (!line) throw new TypeErr("set changes a line that log returned: line.set(title, body)");
                  setLine(line[0], line[1], ...a);
                  return this;
                },
              });
              const handle = (n, md) => {
                if (typeof n !== "number") return undefined;
                const h = freeze(create(proto));
                lines.set(h, [n, md]);
                return h;
              };
              const wrap = (o, k, md) => {
                const d = describe(o, k), raw = d.value;
                define(o, k, { value: (...a) => handle(raw(...a), md), writable: d.writable, enumerable: d.enumerable, configurable: d.configurable });
              };
              wrap(g, "log", false);
              wrap(g.md, "log", true);
              define(g, "__kolahal_out", { value: (v) => (v !== null && typeof v === "object" && lines.has(v) ? undefined : v) });
            })();
        """.trimIndent()

        /**
         * Runs after [GUARD]. It makes `db.transaction(fn)` of the steps the host has ([HostApi.dbTransaction]): what fn does is
         * done when it returns, and undone when it throws. An async function would go on after the transaction's end, so
         * it is an error. What is used here is taken now.
         */
        val TRANSACTION = """
            (() => {
              "use strict";
              const o = globalThis.db, TypeErr = TypeError, define = Object.defineProperty;
              const d = Object.getOwnPropertyDescriptor(o, "transaction"), step = d.value;
              const ignore = () => {};
              const transaction = (fn) => {
                if (typeof fn !== "function") throw new TypeErr("db.transaction expects a function\nSuch as db.transaction(() => { … })");
                step("begin");
                let out;
                try {
                  out = fn();
                  if (out !== null && typeof out === "object" && typeof out.then === "function") {
                    out.then(ignore, ignore);
                    throw new TypeErr("db.transaction takes a plain function, not an async one\nMake requests before it");
                  }
                } catch (e) {
                  step("rollback");
                  throw e;
                }
                step("commit");
                return out;
              };
              define(o, "transaction", { value: transaction, writable: d.writable, enumerable: d.enumerable, configurable: d.configurable });
              if (o.transaction !== transaction) throw new Error("transaction.js: could not wrap db.transaction");
            })();
        """.trimIndent()

        /**
         * Runs after [GUARD]. It wraps `tty.screen` so that the script's functions stay here and the
         * host gets only data, through the guarded call: which fields the script gave, and which of
         * them are functions. It makes the grid the functions get, and the function the host calls for
         * each event of the screen (`__kolahal_screen`). Whatever is used here is taken now.
         */
        val SCREEN = """
            (() => {
              "use strict";
              const g = globalThis, define = Object.defineProperty, freeze = Object.freeze, names = Object.getOwnPropertyNames;
              const describe = Object.getOwnPropertyDescriptor;
              const keys = Object.keys, isArray = Array.isArray, apply = Reflect.apply, TypeErr = TypeError;
              const open = g.tty.screen, raw = g.__kolahal_grid;
              let spec, cols = 0, rows = 0;
              const grid = {};
              define(grid, "cols", { get: () => cols, enumerable: true });
              define(grid, "rows", { get: () => rows, enumerable: true });
              for (const k of names(raw)) {
                const draw = raw[k];
                if (typeof draw === "function") define(grid, k, { value: (...a) => draw(...a), enumerable: true });
              }
              freeze(grid);
              // Keeps the binding's own flags, as guard.js does.
              const screen = describe(g.tty, "screen");
              define(g.tty, "screen", {
                value: (s) => {
                  if (s === null || typeof s !== "object" || isArray(s)) throw new TypeErr("tty.screen expects an object: tty.screen({ start, frame })");
                  const all = keys(s), fields = [], functions = [];
                  for (let i = 0; i < all.length; i++) {
                    fields[fields.length] = all[i];
                    if (typeof s[all[i]] === "function") functions[functions.length] = all[i];
                  }
                  open({ fps: s.fps, title: s.title, names: fields, functions });
                  spec = s;
                },
                writable: screen.writable, enumerable: screen.enumerable, configurable: screen.configurable,
              });
              define(g, "__kolahal_screen", {
                value: async (event, c, r, a, b) => {
                  cols = c;
                  rows = r;
                  const f = spec === undefined ? undefined : spec[event];
                  if (typeof f !== "function") return true;
                  const out = event === "frame" ? apply(f, spec, [grid, a, b])
                    : event === "key" ? apply(f, spec, [a])
                    : event === "tap" ? apply(f, spec, [a, b])
                    : apply(f, spec, [grid]);
                  return (await out) !== false;
                },
              });
            })();
        """.trimIndent()

        /**
         * Runs after [GUARD], for a script with an `@modules` line ([addModules]), with each module's name and whether its
         * file is there. It makes `require(name)`, which runs the module once and gives its `module.exports` each time, and
         * `__kolahal_module`, which takes the modules' functions in and is gone before the script's code runs. `require`
         * only looks a name up: there is no path and no file behind it. What is used here is taken now.
         */
        val REQUIRE = """
            (listed) => {
              "use strict";
              const g = globalThis, define = Object.defineProperty, create = Object.create, apply = Reflect.apply;
              const Err = Error, TypeErr = TypeError, SyntaxErr = SyntaxError;
              // Without a prototype: a name such as constructor finds nothing.
              const files = create(null), done = create(null), opening = create(null), chain = create(null);
              let depth = 0;
              for (const name of Object.keys(listed)) files[name] = { there: listed[name], run: null, broken: "" };
              define(g, "__kolahal_module", {
                value: (name, run, broken) => { files[name].run = run; files[name].broken = broken; },
                configurable: true,
              });
              define(g, "require", {
                value: (name) => {
                  if (typeof name !== "string") throw new TypeErr('require expects the name of a module\nSuch as require("forecast")');
                  const kept = done[name];
                  if (kept !== undefined) {
                    if (kept.failed) throw kept.value;
                    return kept.value;
                  }
                  const file = files[name];
                  if (file === undefined) throw new Err("no module named '" + name + "'\nName it on the @modules line");
                  if (!file.there) throw new Err("the module '" + name + "' is missing\nIts file isn't with this plugin");
                  if (file.run === null) throw new SyntaxErr(file.broken);
                  if (opening[name]) {
                    let circle = "";
                    for (let i = 0; i < depth; i++) circle += chain[i] + ", ";
                    throw new Err("modules require each other in a circle: " + circle + name);
                  }
                  opening[name] = true;
                  chain[depth++] = name;
                  const module = { exports: {} };
                  let failed = true, value;
                  try {
                    apply(file.run, module.exports, [module, module.exports]);
                    value = module.exports;
                    failed = false;
                  } catch (e) {
                    value = e;
                  }
                  opening[name] = false;
                  depth--;
                  done[name] = { failed, value };
                  if (failed) throw value;
                  return value;
                },
                writable: true, configurable: true,
              });
            }
        """.trimIndent()
    }
}
