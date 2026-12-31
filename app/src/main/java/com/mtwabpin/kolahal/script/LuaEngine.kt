// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StyledText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import party.iroiro.luajava.JFunction
import party.iroiro.luajava.Lua
import party.iroiro.luajava.LuaException
import party.iroiro.luajava.lua54.Lua54

/**
 * Native Lua 5.4 through LuaJava. Each run gets a fresh, sandboxed state with no `java` bridge,
 * `io`, `package`, `debug`, or process-level `os` functions. Lua's own `require` is gone too: a script with an
 * `@modules` line gets one that knows its modules and nothing else.
 * An instruction-count hook enforces the timeout and coroutine cancellation.
 */
class LuaEngine : ScriptEngine {

    override suspend fun run(
        code: String,
        chunkName: String,
        host: HostApi,
        timeoutMs: Long,
        repl: Boolean,
        args: List<String>,
        event: Map<*, *>?,
        modules: Map<String, String?>,
    ): String? = withContext(Dispatchers.IO) {
        val ctx = coroutineContext
        // When the script is stopped. A screen of its own moves it on, for each call of the script's.
        var deadline = RunClock.now() + timeoutMs
        val lua = Lua54()
        host.lang = ScriptLang.LUA
        host.startClock(timeoutMs)
        // The hook cannot interrupt long-running C functions (e.g. pathological string.find patterns), and
        // withContext cannot cancel blocking JNI. As a last resort, the watchdog kills the isolated :script process.
        // The hook checks memory every thousand instructions. But a few huge allocations outrun any count
        // (`s = s .. s` in a loop doubles a string every few instructions). So the watchdog also stops a
        // run whose native memory grows past NATIVE_LIMIT_MB. It checks often enough to overshoot by about
        // one doubling. LuaJava gives no control over Lua's allocator itself.
        val watchdog = RunWatchdog(host, timeoutMs, NATIVE_LIMIT_MB)
        try {
            lua.openLibraries()
            lua.push(guarded("plugin stopped") { l ->
                // A request that asked to wait longer may have moved the end ([HostApi.stretchedTo]).
                if (!ctx.isActive || RunClock.now() > maxOf(deadline, host.stretchedTo)) {
                    host.stopForTimeout()
                    l.push("plugin timed out after ${timeoutMs / 1000}s")
                    -1
                } else 0
            })
            lua.setGlobal("__kolahal_check")
            lua.push(lockedDate())
            lua.setGlobal("__kolahal_date")
            bindHost(lua, host)
            lua.push(code)
            lua.setGlobal("__kolahal_src")
            lua.push(chunkName)
            lua.setGlobal("__kolahal_name")
            lua.push(args)
            lua.setGlobal("args")
            lua.push(args.joinToString(" "))
            lua.setGlobal("argline")
            lua.pushValue(event)
            lua.setGlobal("event")
            lua.pushValue(host.options)
            lua.setGlobal("options")
            if (modules.isNotEmpty()) {
                // A missing file is false: nil would leave its name out, and `require` tells the two apart.
                lua.pushValue(modules.mapValues { it.value ?: false })
                lua.setGlobal("__kolahal_modules")
            }
            lua.run(PRELUDE)

            lua.getGlobal("__kolahal_main")
            lua.push(repl)
            lua.pCall(1, 1)
            val result = lua.toString(-1)
            if (host.hasScreen) host.runScreen(object : ScreenSession.Script {
                /** Calls the script's function through the prelude's `__kolahal_screen`. Everything here is on this run's thread. */
                override suspend fun call(callback: String, cols: Int, rows: Int, args: List<Any?>, limitMs: Long): Boolean {
                    watchdog.call(limitMs)
                    host.startClock(limitMs, screenCall = true)
                    deadline = RunClock.now() + limitMs
                    val top = lua.top
                    lua.getGlobal("__kolahal_screen")
                    lua.push(callback)
                    lua.push(cols.toLong())
                    lua.push(rows.toLong())
                    args.forEach { lua.pushValue(it) }
                    try {
                        lua.pCall(3 + args.size, 1)
                    } catch (e: LuaException) {
                        // The hook stops a canceled run in the same words: that is no slow call.
                        ctx.ensureActive()
                        // The hook's word, or a host call's, that the time was up.
                        if (host.stoppedBy == RunStop.Timeout || "plugin timed out" in e.message.orEmpty()) throw ScreenSession.TimedOut()
                        throw e
                    }
                    val closed = lua.isBoolean(-1) && !lua.toBoolean(-1)
                    lua.top = top
                    return !closed
                }

                override fun waiting(ms: Long) = watchdog.rest(ms)
            })
            result
        } finally {
            // Close while the watchdog still runs. lua_close runs pending __gc finalizers, where the
            // instruction hook is off, so only the watchdog can stop a looping finalizer. Finalizers
            // can't call the host, because LuaJava releases the state before closing it.
            watchdog.use { lua.close() }
        }
    }

    /**
     * [fn] as a Lua function that never throws. An exception that left it would reach the script as a
     * Java object (LuaJava keeps it in `__jthrowable__`), with Java's reflection behind it. So an error
     * becomes a Lua error: the text [message] gives, or [fallback] when even that fails. [failed] gets that
     * text first, and leaves the stack as it is.
     */
    private fun guarded(
        fallback: String,
        message: (Throwable) -> String = { fallback },
        failed: (Lua, String) -> Unit = { _, _ -> },
        fn: (Lua) -> Int
    ) = JFunction { l ->
        try {
            fn(l)
        } catch (e: Throwable) {
            val text = try {
                message(e)
            } catch (_: Throwable) {
                fallback
            }
            try {
                failed(l, text)
            } catch (_: Throwable) {
                // The error goes without its place.
            }
            try {
                l.push(text)
            } catch (_: Throwable) {
                // No room for the message: the error carries whatever is on top, never a Java object.
            }
            -1
        }
    }

    /**
     * The sandbox's `os.date`. This Lua is built without localtime_r: the real os.date fills the C
     * library's one `struct tm`, which every plugin running at the same time in the process shares. Another
     * plugin's os.date could change it half-way through, so one call gave part of another time (on an
     * unlock, unlock-times got two days for one). So the real os.date, which the prelude keeps in the
     * registry, runs under [DATE_LOCK]. No Lua code runs under it.
     *
     * Called from here, os.date knows neither the line that called it nor the name it was called by. On an
     * error the prelude's `dateerror` puts them back, so the error reads as os.date's own.
     */
    private fun lockedDate() = guarded("os.date failed", { e -> (e as? LuaException)?.message ?: "os.date failed" }) { l ->
        val registry = l.luaNatives.registryIndex
        val args = l.top
        l.getField(registry, "kolahal.date")
        l.insert(1)
        val error = try {
            synchronized(DATE_LOCK) { l.pCall(args, 1) }
            null
        } catch (e: LuaException) {
            e.message.orEmpty()
        }
        if (error == null) 1 else {
            l.getField(registry, "kolahal.dateerror")
            l.push(error)
            // The hook may stop the run in there: that error leaves through guarded, as it is.
            l.pCall(1, 1)
            -1
        }
    }

    /**
     * Where the plugin's code called the function that runs now, as Lua's own errors start with it (`hn:12:`), from
     * the prelude's `where`. Null when none of its code is on the stack.
     */
    private fun Lua.caller(): String? {
        checkStack(1)
        getField(luaNatives.registryIndex, "kolahal.where")
        pCall(0, 1)
        return toString(-1).also { pop(1) }
    }

    private fun bindHost(lua: Lua, host: HostApi) {
        /**
         * Turns Kotlin exceptions into Lua errors instead of letting them cross JNI. They are masked, as the script may see them.
         * Such an error has no place in its text, so the host keeps the place beside it ([HostApi.failedCall]).
         */
        fun safe(fn: (Lua) -> Int) = guarded(
            "host error",
            { e -> host.redact(e.message ?: e.javaClass.simpleName) },
            { l, text ->
                host.failedCall = null
                host.failedCall = l.caller()?.let { FailedCall(text, it) }
            },
            fn,
        )

        fun Lua.global(name: String, fn: (Lua) -> Int) {
            push(safe(fn))
            setGlobal(name)
        }

        fun Lua.table(name: String, vararg fns: Pair<String, (Lua) -> Int>) {
            newTable()
            for ((key, fn) in fns) {
                push(safe(fn))
                setField(-2, key)
            }
            setGlobal(name)
        }

        // log and md.log return the line's number; the prelude turns it into the line's handle (line.set).
        lua.global("log") { l ->
            val (title, body, ctx) = l.logArgs()
            l.pushLine(host.log(title, body, ctx))
            1
        }
        lua.global("__kolahal_set") { l ->
            val number = if (l.isNumber(1)) l.toInteger(1).toInt() else 0
            val (title, body, ctx) = l.logArgs(from = 3)
            host.setLine(number, markdown = l.toBoolean(2), title, body, ctx)
            0
        }
        lua.global("logs") { l ->
            // logs({ "a", "b" }) or logs("a", "b"): one title line for each.
            val titles = if (l.isTable(1)) {
                l.listArg(1)?.map { it.toString() }
                    ?: throw IllegalArgumentException("logs expects a list of titles")
            } else (1..l.top).map { l.str(it) ?: "nil" }
            host.logs(titles)
            0
        }
        lua.global("status") { l ->
            host.status(l.str(1), l.mapArg(2))
            0
        }
        lua.global("allowed") { l ->
            l.push(host.allowed(l.str(1).orEmpty()))
            1
        }
        lua.global("notify") { l ->
            l.push(host.notify(l.str(1) ?: "", l.str(2) ?: "", l.mapArg(3)))
            1
        }
        lua.table(
            "http",
            "get" to { l: Lua -> l.pushValue(host.httpGet(l.checkString("http.get"), l.mapArg(2))); 1 },
            // Reading nil as a number would give 0: never cached.
            "cached" to { l: Lua ->
                l.pushValue(
                    host.httpCached(
                        l.checkString("http.cached"),
                        HostApi.cachedSeconds(if (l.isNumber(2)) l.toNumber(2) else null)
                    )
                ); 1
            },
            "request" to { l: Lua ->
                l.pushValue(
                    host.httpRequest(
                        l.mapArg(1)
                            ?: throw IllegalArgumentException("http.request expects a table")
                    )
                )
                1
            },
            // A mark for a request's body: the file goes there as Base64 when the request is sent.
            "base64" to { l: Lua -> l.push(host.httpBase64(l.args().firstOrNull())); 1 },
        )
        lua.table(
            "clipboard",
            "get" to { l: Lua -> l.pushValue(host.clipboardGet()); 1 },
            "set" to { l: Lua -> host.clipboardSet(l.checkString("clipboard.set")); 0 },
        )
        lua.table(
            "device",
            "battery" to { l: Lua -> l.pushValue(host.battery()); 1 },
            "network" to { l: Lua -> l.push(host.network()); 1 },
            "vpn" to { l: Lua -> l.push(host.vpn()); 1 },
            "unlocks" to { l: Lua -> l.pushValue(host.unlocks(l.args().firstOrNull())); 1 },
            "unlockLimit" to { l: Lua -> l.pushValue(host.unlockLimit()); 1 },
            "dnd" to { l: Lua -> l.pushValue(host.dnd()); 1 },
            "setDnd" to { l: Lua -> l.push(host.setDnd(l.checkString("device.setDnd"))); 1 },
            "work" to { l: Lua -> l.pushValue(host.work()); 1 },
            "setWork" to { l: Lua ->
                val on = when (l.type(1)) {
                    Lua.LuaType.BOOLEAN -> l.toBoolean(1)
                    Lua.LuaType.STRING -> l.toString(1)
                    else -> null
                }
                l.push(host.setWork(host.onOff(on, "device.setWork")))
                1
            },
        )
        // widget.show{ … }: the description is its one argument. Anything but a table is no description, which is an error.
        lua.table(
            "widget",
            "show" to { l: Lua -> l.push(host.widgetShow(l.mapArg(1))); 1 },
            "clear" to { l: Lua -> host.widgetClear(); 0 },
        )
        // page.show{ … }: the page is its one argument, as widget.show's description is. page.log takes the same.
        lua.table(
            "page",
            "show" to { l: Lua -> l.push(host.pageShow(l.mapArg(1))); 1 },
            "log" to { l: Lua -> host.pageLog(l.mapArg(1)); 0 },
        )
        lua.table(
            "shader",
            "give" to { l: Lua -> host.shaderGive(l.str(1).orEmpty(), l.args().getOrNull(1)); 0 },
            "play" to { l: Lua -> host.shaderPlay(l.checkString("shader.play"), l.args().getOrNull(1)); 0 },
            "redraw" to { l: Lua -> host.shaderRedraw(); 0 },
            // { file, size }, or nil and the reason.
            "picture" to { l: Lua -> host.shaderPicture(l.mapArg(1)).let { (made, why) -> l.pushValue(made); l.pushValue(why) }; 2 },
        )
        // tty.screen's functions stay in Lua: the prelude passes what is data, and calls them when the screen runs.
        lua.table("tty", "screen" to { l: Lua -> host.screenOpen(l.mapArg(1)); 0 })
        // The drawing calls of a screen's grid. The prelude hands them to the script as `g`.
        lua.table(
            "__kolahal_grid",
            *ScreenDrawing.CALLS.map { op -> op to { l: Lua -> host.screenDraw(op, l.args()); 0 } }.toTypedArray()
        )
        lua.table("apps", "list" to { l: Lua -> l.pushValue(host.appsList()); 1 })
        lua.table(
            "notifications",
            "recent" to { l: Lua -> l.pushValue(host.notificationsRecent(l.args().firstOrNull())); 1 })
        lua.table("launcher", "run" to { l: Lua -> l.push(host.runCommand(l.checkString("launcher.run"))); 1 })
        // termux.run(line, { timeout = 30 }): it waits for Termux, and gives { stdout, stderr, code }.
        lua.table("termux", "run" to { l: Lua -> l.pushValue(host.termuxRun(l.checkString("termux.run"), l.mapArg(2))); 1 })
        // The whole backup, once a run: as one string, as a zip, or as the files of the zip. It waits for home to make it.
        lua.table(
            "backup",
            "text" to { l: Lua -> l.push(host.backupText()); 1 },
            "zip" to { l: Lua -> l.pushValue(host.backupZip()); 1 },
            "files" to { l: Lua -> l.pushValue(host.backupFiles()); 1 },
        )
        // The plugin's own SQLite database (RunDb). A list of values goes with its numbers as they are, and with its nils.
        lua.table(
            "db",
            "query" to { l: Lua -> l.pushValue(host.dbQuery(l.checkString("db.query"), l.values(2, "db.query"), pad = true)); 1 },
            "exec" to { l: Lua -> l.pushValue(host.dbExec(l.checkString("db.exec"), l.values(2, "db.exec"), pad = true)); 1 },
            "batch" to { l: Lua -> l.push(host.dbBatch(l.checkString("db.batch"), l.rows(2), pad = true)); 1 },
            // The prelude puts these steps around the script's function: db.transaction(fn).
            "transaction" to { l: Lua -> host.dbTransaction(l.checkString("db.transaction")); 0 },
            // The plugin's data files (PluginDataFiles): into a table in its setup, or one as text.
            "load" to { l: Lua -> l.push(host.dbLoad(l.checkString("db.load"), l.str(2).orEmpty(), l.listArg(3))); 1 },
            "read" to { l: Lua -> l.push(host.dbRead(l.checkString("db.read"))); 1 },
            "size" to { l: Lua -> l.push(host.dbSize()); 1 },
            "export" to { l: Lua -> l.push(host.dbExport(l.args().firstOrNull())); 1 },
        )
        lua.table("setup", "step" to { l: Lua -> l.args().let { a -> host.setupStep(l.str(1), a.getOrNull(1), a.getOrNull(2)) }; 0 })
        // The plugin's own next runs (PlannedRuns). at takes the time and { id, args }: the arguments go as they are, and what is wrong with them is said there.
        lua.table(
            "schedule",
            "at" to { l: Lua -> l.args().let { a -> host.scheduleAt(a.getOrNull(0), a.getOrNull(1)) }; 0 },
            "list" to { l: Lua -> l.pushValue(host.scheduleList()); 1 },
            "cancel" to { l: Lua -> l.push(host.scheduleCancel(l.args())); 1 },
        )
        // The plugin's own folder (PluginFolders), and the wallpaper (PluginWallpaper).
        lua.table(
            "files",
            "list" to { l: Lua -> l.pushValue(host.filesList()); 1 },
            "read" to { l: Lua -> l.push(host.filesRead(l.checkString("files.read"))); 1 },
            "write" to { l: Lua -> host.filesWrite(l.checkString("files.write"), l.str(2)); 0 },
            "delete" to { l: Lua -> l.push(host.filesDelete(l.checkString("files.delete"))); 1 },
            "zip" to { l: Lua -> l.args().let { a -> l.push(host.filesZip(a.getOrNull(0), a.getOrNull(1))) }; 1 },
        )
        lua.table(
            "wallpaper",
            "set" to { l: Lua -> l.args().let { a -> host.wallpaperSet(a.getOrNull(0), a.getOrNull(1)) }; 0 },
        )
        // form.error(message, field?): in a form's run it refuses the values, elsewhere it logs an error line. It returns nothing.
        lua.table("form", "error" to { l: Lua -> host.formError(l.str(1).orEmpty(), l.str(2)); 0 })
        lua.table("web", "open" to { l: Lua -> l.push(host.webOpen(l.checkString("web.open"))); 1 })
        // Your own lists, each behind the `@uses` item of its name ([HostData]). One HostData for the run: it counts the todos the run changes.
        val data = HostData(host.context, host::may, host::live, host::logError, host.eventChain, host.sample)
        lua.table(
            "todos",
            "list" to { l: Lua -> l.pushValue(data.todosList()); 1 },
            // The id and done go as they are: HostData says what is wrong with them.
            "setDone" to { l: Lua ->
                l.args().let { a -> l.push(data.todosSetDone(a.getOrNull(0), a.getOrNull(1))) }; 1
            },
            // The three add calls are PluginItems', behind `@uses add`.
            "add" to { l: Lua -> l.args().let { a -> l.push(host.todosAdd(a.getOrNull(0), a.getOrNull(1))) }; 1 },
        )
        lua.table(
            "notes",
            "list" to { l: Lua -> l.pushValue(data.notesList(l.args().firstOrNull())); 1 },
            "add" to { l: Lua -> l.args().let { a -> l.push(host.notesAdd(a.getOrNull(0), a.getOrNull(1))) }; 1 },
        )
        lua.table(
            "reminders",
            "list" to { l: Lua -> l.pushValue(data.remindersList()); 1 },
            "add" to { l: Lua -> l.args().let { a -> l.push(host.remindersAdd(a.getOrNull(0), a.getOrNull(1), a.getOrNull(2))) }; 1 },
        )
        lua.table(
            "calendar",
            "events" to { l: Lua -> l.pushValue(data.calendarEvents(l.args().firstOrNull())); 1 })
        lua.table(
            "feeds",
            "unread" to { l: Lua -> l.pushValue(data.feedsUnread(l.args().firstOrNull())); 1 })
        lua.table(
            "usage",
            "today" to { l: Lua -> l.pushValue(data.usageToday(l.args().firstOrNull())); 1 },
            "days" to { l: Lua -> l.pushValue(data.usageDays(l.args().firstOrNull())); 1 },
            "data" to { l: Lua -> l.pushValue(data.usageData(l.args().firstOrNull())); 1 },
            "unused" to { l: Lua -> l.pushValue(data.usageUnused(l.args().firstOrNull())); 1 },
            "summary" to { l: Lua ->
                l.args()
                    .let { a -> l.pushValue(data.usageSummary(a.getOrNull(0), a.getOrNull(1))) }; 1
            },
        )
        lua.global("sleep") { l ->
            host.sleep(HostApi.sleepMs(if (l.isNumber(1)) l.toNumber(1) else null))
            0
        }
        lua.table(
            "rss",
            "fetch" to { l: Lua -> l.pushValue(host.rssFetch(l.checkString("rss.fetch"))); 1 },
            "fresh" to { l: Lua -> l.pushValue(host.rssFresh(l.checkString("rss.fresh"))); 1 },
            "parse" to { l: Lua -> l.pushValue(host.rssParse(l.checkString("rss.parse"))); 1 },
        )
        lua.table(
            "store",
            "get" to { l: Lua -> l.pushValue(host.storeGet(l.checkString("store.get"))); 1 },
            // A boolean or a table is stored as text (true, JSON), not dropped as nil.
            "set" to { l: Lua -> host.storeSet(l.checkString("store.set"), l.str(2)); 0 },
        )
        lua.table(
            "md",
            "log" to { l: Lua ->
                l.logArgs()
                    .let { (title, body, ctx) -> l.pushLine(host.logMarkdown(title, body, ctx)) }; 1
            },
            "escape" to { l: Lua -> l.pushValue(Markdown.escape(l.str(1) ?: "")); 1 },
        )
        val fmt = Fmt(now = host::now, text = ::cellText)
        lua.table(
            "fmt",
            "bold" to { l: Lua -> l.styled(StyledText.Style.BOLD); 1 },
            "italic" to { l: Lua -> l.styled(StyledText.Style.ITALIC); 1 },
            "underline" to { l: Lua -> l.styled(StyledText.Style.UNDERLINE); 1 },
            "strike" to { l: Lua -> l.styled(StyledText.Style.STRIKE); 1 },
            "mono" to { l: Lua -> l.styled(StyledText.Style.MONO); 1 },
            "code" to { l: Lua -> l.styled(StyledText.Style.CODE); 1 },
            "color" to { l: Lua ->
                l.pushValue(
                    StyledText.color(
                        Fmt.color(
                            "fmt.color",
                            l.toString(1)
                        ), l.str(2) ?: "nil"
                    )
                ); 1
            },
            "list" to { l: Lua ->
                val items = l.listArg(1)?.map { it.toString() }
                    ?: throw IllegalArgumentException("fmt.list expects a list of items")
                l.pushValue(StyledText.list(items, numbered = l.top >= 2 && l.toBoolean(2)))
                1
            },
            "table" to { l: Lua ->
                val bad = "fmt.table expects a list of rows, each a list of cells"
                val rows = l.listArg(1)?.map { r ->
                    Json.rowOrNull(r, StyledText.TABLE_COLUMNS)?.map(::cellText) ?: throw IllegalArgumentException(bad)
                }
                    ?: throw IllegalArgumentException(bad)
                val opts =
                    if (l.top >= 2 && l.isTable(2)) Json.normalizeLua(l.mapAt(2)) as? Map<*, *> else null
                l.pushValue(
                    StyledText.table(
                        rows,
                        header = opts?.get("header") == true,
                        align = opts?.get("align")?.toString().orEmpty()
                    )
                )
                1
            },
            "tag" to { l: Lua -> l.pushValue(fmt.tag(l.args())); 1 },
            "link" to { l: Lua -> l.pushValue(fmt.link(l.args())); host.madeLink = true; 1 },
            "bar" to { l: Lua -> l.pushValue(fmt.bar(l.args())); 1 },
            "bars" to { l: Lua -> l.pushValue(fmt.bars(l.args())); 1 },
            "ranges" to { l: Lua -> l.pushValue(fmt.ranges(l.args())); 1 },
            "stats" to { l: Lua -> l.pushValue(fmt.stats(l.args())); 1 },
            // Times in Kolahal's words. A time is in seconds, as os.time() gives it.
            "clock" to { l: Lua -> l.pushValue(fmt.clock(l.args())); 1 },
            "day" to { l: Lua -> l.pushValue(fmt.day(l.args())); 1 },
            "ago" to { l: Lua -> l.pushValue(fmt.ago(l.args())); 1 },
            "duration" to { l: Lua -> l.pushValue(fmt.duration(l.args())); 1 },
            "plain" to { l: Lua -> l.pushValue(StyledText.plain(l.str(1) ?: "")); 1 },
        )
        lua.table(
            "secrets",
            "get" to { l: Lua -> l.pushValue(host.secretGet(l.checkString("secrets.get"))); 1 },
        )
        lua.table(
            "json",
            "decode" to { l: Lua -> l.pushValue(Json.decode(l.checkString("json.decode"))); 1 },
            "encode" to { l: Lua -> l.push(Json.stringify(Json.normalizeLua(l.valueAt(1)))); 1 },
        )
    }

    /** A table cell from Lua: text as it is, a whole number without ".0", nothing as an empty cell. */
    private fun cellText(v: Any?): String = when (v) {
        null -> ""
        is Double -> Json.numberText(v)
        else -> v.toString()
    }

    /**
     * Argument [index] as text, as `tostring` shows it. Null for nil or none.
     * - A boolean becomes true/false and a table becomes JSON (lua_tostring gives nil for both).
     * - A number is written as Lua writes it.
     */
    private fun Lua.str(index: Int): String? = when {
        top < index || isNil(index) -> null
        isBoolean(index) -> toBoolean(index).toString()
        isTable(index) -> Json.stringify(Json.normalizeLua(mapAt(index)))
        else -> toString(index)
    }

    /** The first argument of [call] as text. A number counts as text, as in Lua. */
    private fun Lua.checkString(call: String): String =
        toString(1) ?: throw IllegalArgumentException("$call: argument #1 must be a string")

    /** `fmt.<style>(text)`: the text with [style] applied. */
    private fun Lua.styled(style: StyledText.Style) {
        pushValue(StyledText.wrap(style, str(1) ?: "nil"))
    }

    /**
     * `(title, body?, ctx?)` from argument [from] on, as log, md.log and line.set take them. If the
     * second is a table, it is the ctx: log(title, ctx).
     */
    private fun Lua.logArgs(from: Int = 1): Triple<String, String?, Map<*, *>?> {
        val tableSecond = top >= from + 1 && isTable(from + 1)
        val body = if (top >= from + 1 && !tableSecond) str(from + 1) else null
        return Triple(str(from) ?: "nil", body, mapArg(if (tableSecond) from + 1 else from + 2))
    }

    /** The line's number that log returned, for the prelude to make a handle of; nil when nothing was logged. */
    private fun Lua.pushLine(number: Int) = if (number > 0) push(number.toLong()) else pushNil()

    /** Every argument as a Kotlin value (nil, a number, text, true/false, or a table as a list or a map), for [Fmt]. */
    private fun Lua.args(): List<Any?> = (1..top).map { i ->
        when (type(i)) {
            Lua.LuaType.NUMBER -> toNumber(i)
            Lua.LuaType.STRING -> toString(i)
            Lua.LuaType.BOOLEAN -> toBoolean(i)
            Lua.LuaType.TABLE -> Json.normalizeLua(mapAt(i))
            else -> null
        }
    }

    /**
     * Argument [index] as the values of an SQL statement, or null without one. Not as [args] reads a list:
     * - A whole number stays whole. As a double, one over 2^53 would be another number.
     * - A nil in the list stays, as NULL. Lua keeps no nil at the end of a list, so [RunDb] adds those.
     */
    private fun Lua.values(index: Int, call: String): List<Any?>? {
        if (top < index || isNil(index)) return null
        if (!isTable(index)) throw IllegalArgumentException("$call takes its values as a list: { \"2026-12-22\", 71.4 }")
        return items(index, call) { i ->
            when (type(i)) {
                Lua.LuaType.NUMBER -> if (isInteger(i)) toInteger(i) else toNumber(i)
                Lua.LuaType.STRING -> toString(i)
                Lua.LuaType.BOOLEAN -> toBoolean(i)
                Lua.LuaType.NIL -> null
                // Its own error says what to do with a table.
                else -> emptyMap<String, Any?>()
            }
        }
    }

    /** Argument [index] as the rows of `db.batch`: a list of lists. */
    private fun Lua.rows(index: Int): List<List<Any?>> {
        val bad = "db.batch takes a list of rows, each a list of values"
        if (top < index || !isTable(index)) throw IllegalArgumentException(bad)
        return items(index, "db.batch") { i ->
            if (!isTable(i)) throw IllegalArgumentException(bad)
            values(i, "db.batch").orEmpty()
        }
    }

    /** What [read] makes of each item of the list at [index], up to its last one, with the gaps between them. */
    private fun <T> Lua.items(index: Int, call: String, read: (Int) -> T): List<T> {
        var last = 0L
        pushNil()
        while (next(index) != 0) {
            pop(1)
            // The key stays on the stack for next, so it is read as it is: toString would change it.
            val key = if (type(-1) == Lua.LuaType.NUMBER && isInteger(-1)) toInteger(-1) else 0
            if (key < 1 || key > MAX_ITEMS) throw IllegalArgumentException(
                if (key < 1) "$call takes a list, not a table with names" else "$call takes at most $MAX_ITEMS items at once"
            )
            if (key > last) last = key
        }
        return (1..last.toInt()).map { n ->
            rawGetI(index, n)
            val item = read(top)
            pop(1)
            item
        }
    }

    /**
     * The table at [index], and those inside it, for [Json.normalizeLua]. Not LuaJava's own `toMap`: that
     * reads every number as a double, and a whole one over 2^53, such as a post's id, came out as another.
     */
    private fun Lua.mapAt(index: Int): Map<Any?, Any?> {
        checkStack(2)
        val at = if (index > 0) index else top + index + 1
        val map = HashMap<Any?, Any?>()
        pushNil()
        while (next(at) != 0) {
            map[valueAt(-2)] = valueAt(-1)
            pop(1)
        }
        return map
    }

    /** The value at [index] as a Kotlin value: a whole number as a Long, a table as [mapAt] reads it. */
    private fun Lua.valueAt(index: Int): Any? = when (type(index)) {
        Lua.LuaType.NUMBER -> if (isInteger(index)) toInteger(index) else toNumber(index)
        Lua.LuaType.TABLE -> mapAt(index)
        else -> toObject(index)
    }

    private fun Lua.mapArg(index: Int): Map<*, *>? =
        if (top >= index && isTable(index)) Json.normalizeLua(mapAt(index)) as? Map<*, *> else null

    /** Argument [index] as a list, or null when it isn't a list. An empty table counts as an empty list, because it has no keys to tell. */
    private fun Lua.listArg(index: Int): List<*>? =
        if (isTable(index)) Json.listOrNull(Json.normalizeLua(mapAt(index))) else null

    private fun Lua.pushValue(value: Any?) {
        if (value == null) pushNil() else push(value, Lua.Conversion.FULL)
    }


    private companion object {
        /** Native memory a run may add before the watchdog stops it: twice the Lua cap (64 MB). */
        const val NATIVE_LIMIT_MB = 128L

        /** The most values or rows of a list for `db`, as in JavaScript. */
        const val MAX_ITEMS = 100_000

        /** Held around every plugin's call of the real os.date, in every Lua state of the process ([lockedDate]). */
        val DATE_LOCK = Any()

        val PRELUDE = """
            local check = __kolahal_check
            local sethook = debug.sethook
            local gc = collectgarbage
            -- Everything the guards below call, kept now: the script can replace the globals and the
            -- string and table libraries, which would otherwise switch the guards off.
            local error, type, tostring, select = error, type, tostring, select
            local pack, unpack, concat = table.pack, table.unpack, table.concat
            local sfind, slower = string.find, string.lower
            -- Memory every thousand instructions; the clock and cancellation, a call into Kotlin, every
            -- ten thousand.
            local HOOK_EVERY = 1000
            local CHECK_EVERY = 10
            local MEMORY_LIMIT_KB = 64 * 1024
            local hooks = 0
            local function hook()
              hooks = hooks + 1
              if hooks % CHECK_EVERY == 0 then check() end
              if gc("count") > MEMORY_LIMIT_KB then error("Memory limit exceeded (64 MB)", 0) end
            end
            sethook(hook, "", HOOK_EVERY)

            -- Timeouts and the memory cap must not be swallowed by pcall / xpcall / resume.
            local function fatal(e)
              -- Lowercased: the hook raises "Memory limit exceeded (64 MB)".
              local s = type(e) == "string" and slower(e)
              return s and (sfind(s, "plugin timed out", 1, true) or sfind(s, "memory limit exceeded", 1, true)) ~= nil
            end
            local function rethrow(res)
              if not res[1] and fatal(res[2]) then error(res[2], 0) end
              return unpack(res, 1, res.n)
            end
            local rawpcall, rawxpcall = pcall, xpcall
            pcall = function(f, ...) return rethrow(pack(rawpcall(f, ...))) end
            xpcall = function(f, handler, ...)
              return rethrow(pack(rawxpcall(f, function(e)
                if fatal(e) then return e end
                return handler(e)
              end, ...)))
            end

            -- Coroutines get their own hook so they cannot dodge the timeout.
            local running, costatus = coroutine.running, coroutine.status
            local cocreate, coresume = coroutine.create, coroutine.resume
            local function hooked(f)
              local co = cocreate(f)
              sethook(co, hook, "", HOOK_EVERY)
              return co
            end
            coroutine.create = hooked
            coroutine.resume = function(co, ...) return rethrow(pack(coresume(co, ...))) end
            coroutine.wrap = function(f)
              local co = hooked(f)
              return function(...)
                local res = pack(coresume(co, ...))
                if not res[1] then error(res[2], fatal(res[2]) and 0 or 2) end
                return unpack(res, 2, res.n)
              end
            end

            -- string.rep can ask for gigabytes in one call, before the hook gets to check memory.
            local rawrep, tointeger = string.rep, math.tointeger
            local REP_LIMIT = 16 * 1024 * 1024
            string.rep = function(s, n, sep)
              local each, count = #tostring(s) + (sep ~= nil and #tostring(sep) or 0), tointeger(n) or 0
              -- Divided, not multiplied: a huge count would wrap the product around to a small number.
              if count > 0 and each > 0 and each > REP_LIMIT // count then error("string.rep: result too large (over 16 MB)", 2) end
              return rawrep(s, n, sep)
            end

            -- os.date's error, raised again as os.date raises it ([LuaEngine.lockedDate]). Levels: 1 is this
            -- function, 2 os.date as the plugin called it, 3 the caller, whose line the error starts with.
            local getinfo, smatch, sformat, tonumber = debug.getinfo, string.match, string.format, tonumber
            local function dateerror(e)
              local called, caller = getinfo(2, "n"), getinfo(3, "Sl")
              local arg, why = smatch(e, "^bad argument #(%d+) to 'os%.date' (%(.*%))$")
              if arg and called.name then
                arg = tonumber(arg)
                if called.namewhat == "method" then arg = arg - 1 end
                if arg == 0 then e = sformat("calling '%s' on bad self %s", called.name, why)
                else e = sformat("bad argument #%d to '%s' %s", arg, called.name, why) end
              end
              if caller and caller.currentline > 0 then e = sformat("%s:%d: ", caller.short_src, caller.currentline) .. e end
              return e
            end

            -- Where the plugin's code called the host function that fails, for [LuaEngine.caller]. Levels: 1 is this function,
            -- 2 the host function, 3 what called it: the plugin, or code of Kolahal's that it called, such as log's. files has
            -- the name of each of the plugin's own files by its source; it is filled below.
            local files = {}
            local function where()
              local level = 3
              while true do
                local at = getinfo(level, "Sl")
                if not at then return nil end
                local file = files[at.source]
                if file and at.currentline > 0 then return sformat("%s:%d:", file, at.currentline) end
                level = level + 1
              end
            end

            -- Sandbox
            -- A Java object that ever reached the script (none should) can do nothing: its metatables
            -- keep only what frees it (__gc), and can't be read. The host functions are C closures
            -- and don't use them.
            do
              local registry = debug.getregistry()
              registry["kolahal.date"], registry["kolahal.dateerror"] = os.date, dateerror
              registry["kolahal.where"] = where
              for _, kind in ipairs({ "__jobject__", "__jclass__", "__jarray__" }) do
                local mt = registry[kind]
                if type(mt) == "table" then
                  for k in pairs(mt) do if k ~= "__gc" then mt[k] = nil end end
                  mt.__metatable = false
                end
              end
            end
            local realload = load
            java, debug, io, package, require, dofile, loadfile = nil, nil, nil, nil, nil, nil, nil
            -- LuaJava keeps a thrown Java exception (a reflective object) here; none should get this far.
            __jthrowable__ = nil
            os = { time = os.time, date = __kolahal_date, clock = os.clock, difftime = os.difftime }
            __kolahal_date = nil
            -- Text chunks only. Passing env explicitly (even nil) would replace _ENV, so forward it only if given.
            load = function(chunk, name, _, ...)
              if select("#", ...) > 0 then return realload(chunk, name, "t", ...) end
              return realload(chunk, name, "t")
            end

            -- log and md.log return the line they logged, as a handle: line.set(title, body?, ctx?) or
            -- line:set(…) changes it in place. A script's result that is a handle isn't logged.
            local rawlog, rawmdlog, setline = log, md.log, __kolahal_set
            __kolahal_set = nil
            local handles = setmetatable({}, { __mode = "k" })
            local function handle(n, ismd)
              if n == nil then return nil end
              local h = {}
              h.set = function(a, ...)
                if a == h then setline(n, ismd, ...) else setline(n, ismd, a, ...) end
                return h
              end
              handles[h] = true
              return h
            end
            log = function(...) return handle(rawlog(...), false) end
            md.log = function(...) return handle(rawmdlog(...), true) end

            print = function(...)
              local t = table.pack(...)
              for i = 1, t.n do t[i] = tostring(t[i]) end
              log(table.concat(t, "\t"))
            end

            -- db.transaction(fn): what fn does is done when it returns, and undone when it raises. The error goes on as
            -- it was, one that stops the run included. rawpcall, so the undoing comes first.
            local step = db.transaction
            db.transaction = function(fn)
              if type(fn) ~= "function" then error("db.transaction expects a function\nSuch as db.transaction(function() … end)", 2) end
              step("begin")
              local res = pack(rawpcall(fn))
              if not res[1] then
                step("rollback")
                error(res[2], 0)
              end
              step("commit")
              return unpack(res, 2, res.n)
            end

            -- tty.screen: the script's functions stay here, and what is data goes to the host, which checks
            -- it. Once the script's code has run, the host calls __kolahal_screen for each event of the
            -- screen. g is the grid; its functions work as g.put(…) and g:put(…).
            local rawscreen, rawgrid = tty.screen, __kolahal_grid
            __kolahal_grid = nil
            local next, rawget, rawset = next, rawget, rawset
            local screenspec
            local grid = { cols = 0, rows = 0 }
            for k, draw in next, rawgrid do
              grid[k] = function(a, ...)
                if a == grid then return draw(...) end
                return draw(a, ...)
              end
            end
            tty.screen = function(spec)
              if type(spec) ~= "table" then error("tty.screen expects a table\nSuch as tty.screen{ start = …, frame = … }", 2) end
              local names, functions = {}, {}
              for k, v in next, spec do
                names[#names + 1] = tostring(k)
                if type(v) == "function" then functions[#functions + 1] = tostring(k) end
              end
              rawscreen({ fps = rawget(spec, "fps"), title = rawget(spec, "title"), names = names, functions = functions })
              screenspec = spec
            end
            function __kolahal_screen(event, cols, rows, a, b)
              rawset(grid, "cols", cols)
              rawset(grid, "rows", rows)
              local f = screenspec and rawget(screenspec, event)
              if type(f) ~= "function" then return true end
              if event == "frame" then return f(grid, a, b) end
              if event == "key" then return f(a) end
              if event == "tap" then return f(a, b) end
              return f(grid)
            end

            local src, name = __kolahal_src, __kolahal_name
            __kolahal_check, __kolahal_src, __kolahal_name = nil, nil, nil
            files["=" .. name] = name

            -- require("forecast"), for a script with an `@modules` line: runs the module's code in this same sandbox, once,
            -- and returns its value each time. It only looks its name up in the texts the run was given: there is no path,
            -- no file and nothing of Lua's own package library behind it.
            local modules = __kolahal_modules
            __kolahal_modules = nil
            if modules then
              -- What an error calls a module: its name, or modules/ and its name when it has the plugin's.
              local function label(module) return module == name and "modules/" .. module or module end
              for module in next, modules do files["=" .. label(module)] = label(module) end
              local done, opening, chain = {}, {}, {}
              -- Raises [text] with the place of the require. `return require("x")` is a tail call, which leaves no place: the
              -- next one is in this code, and says nothing.
              local function fail(text)
                error(text, getinfo(2, "t").istailcall and 0 or 3)
              end
              -- opening has the coroutine each open module runs in. One that yielded isn't part of a circle: it waits to be resumed.
              local function waits(co)
                local status = costatus(co)
                return status == "suspended" or status == "dead"
              end
              require = function(module)
                if type(module) ~= "string" then fail('require expects the name of a module\nSuch as require("forecast")') end
                local kept = done[module]
                if kept then
                  if kept.failed then error(kept.value, 0) end
                  return kept.value
                end
                local code = modules[module]
                if code == nil then fail("no module named '" .. module .. "'\nName it on the @modules line") end
                if code == false then fail("the module '" .. module .. "' is missing\nIts file isn't with this plugin") end
                if opening[module] then
                  if waits(opening[module]) then fail("the module '" .. module .. "' isn't finished\nIt called coroutine.yield before its return") end
                  local names = {}
                  for i = 1, #chain do
                    if not waits(opening[chain[i]]) then names[#names + 1] = chain[i] end
                  end
                  fail("modules require each other in a circle: " .. concat(names, ", ") .. ", " .. module)
                end
                opening[module], chain[#chain + 1] = running(), module
                local fn, err = realload(code, "=" .. label(module), "t")
                local res = fn and pack(rawpcall(fn)) or { false, err }
                opening[module] = nil
                for i = #chain, 1, -1 do
                  if chain[i] == module then
                    for j = i, #chain do chain[j] = chain[j + 1] end
                    break
                  end
                end
                done[module] = { failed = not res[1], value = res[2] }
                if not res[1] then error(res[2], 0) end
                return res[2]
              end
            end

            local function render(v)
              if type(v) == "table" then
                local ok, s = pcall(json.encode, v)
                if ok then return s end
              end
              return tostring(v)
            end

            function __kolahal_main(repl)
              local fn, err
              if repl then fn = realload("return " .. src, "=" .. name, "t") end
              if not fn then fn, err = realload(src, "=" .. name, "t") end
              if not fn then error(err, 0) end
              local res = pack(fn())
              -- A line's handle (a REPL line `log("x")`, or `return log(…)`) is no result.
              if res.n == 1 and handles[res[1]] then return nil end
              if res.n == 0 or (res.n == 1 and res[1] == nil) then return nil end
              local out = {}
              for i = 1, res.n do out[i] = render(res[i]) end
              return concat(out, "\t")
            end
        """.trimIndent()
    }
}
