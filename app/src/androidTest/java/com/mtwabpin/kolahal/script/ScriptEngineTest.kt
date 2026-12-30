// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScriptEngineTest {
    // The runs in the :script process log lines; a later class reads the log.
    @get:Rule
    val logLines = LogLinesSince()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun host() = HostApi(context, "test", scriptId = null, notifyEnabled = false)

    /** What the store tests set, in the store typed lines use: gone again after. */
    @org.junit.After
    fun tearDown() {
        val repl = com.mtwabpin.kolahal.data.KvStore(context, "repl")
        repl.set("k", null)
        repl.set("x", null)
    }

    private fun lua(code: String, repl: Boolean = true, timeout: Long = 5_000) =
        runBlocking { LuaEngine().run(code, "t", host(), timeout, repl) }

    private fun js(code: String, repl: Boolean = true, timeout: Long = 5_000) =
        runBlocking { JsEngine().run(code, "t", host(), timeout, repl) }

    @Test
    fun luaIsVersion54() = assertEquals("Lua 5.4", lua("_VERSION"))

    /** `device.unlockLimit()`: the daily unlock limit as a whole number, nil/null without one (0). */
    @Test
    fun unlockLimitInBothLanguages() {
        val key = com.mtwabpin.kolahal.data.Keys.USAGE_UNLOCK_LIMIT
        val before = com.mtwabpin.kolahal.data.SharedSettings.get(context, key)
        try {
            com.mtwabpin.kolahal.data.SharedSettings.set(context, key, 40)
            assertEquals("40", lua("tostring(device.unlockLimit())"))
            assertEquals("40", js("String(device.unlockLimit())"))
            com.mtwabpin.kolahal.data.SharedSettings.set(context, key, 0)
            assertEquals("true", lua("tostring(device.unlockLimit() == nil)"))
            assertEquals("true", js("String(device.unlockLimit() === null)"))
        } finally {
            com.mtwabpin.kolahal.data.SharedSettings.set(context, key, before)
        }
    }

    /** `device.vpn()`: a boolean, false where no VPN is on, as on the emulator. */
    @Test
    fun vpnInBothLanguages() {
        val on = com.mtwabpin.kolahal.status.NetworkKind.vpn(context).toString()
        assertEquals(on, lua("tostring(device.vpn())"))
        assertEquals(on, js("String(device.vpn())"))
    }

    @Test
    fun luaExpressionAndTables() {
        assertEquals("3", lua("1 + 2"))
        val out = lua("json.decode('{\"a\":1,\"b\":[1,2,3]}')")!!
        assertEquals(mapOf("a" to 1, "b" to listOf(1, 2, 3)), Json.parse(out))
    }

    /**
     * A host function's error reaches the script as text, never as a Java object (`__jthrowable__`).
     * And the host functions still work with the Java metatables emptied.
     */
    @Test
    fun luaHostErrorsAreTextOnly() {
        assertEquals(
            "false\tstring\tnil\ttrue",
            lua("local ok, err = pcall(json.decode, '{nope'); return tostring(ok) .. '\\t' .. type(err) .. '\\t' .. tostring(__jthrowable__) .. '\\t' .. tostring(json.decode('[1]')[1] == 1)"),
        )
    }

    /**
     * A value that is in what a plugin gets more than once is there each time, and each is its own table: an empty list
     * is one object in Kotlin. (LuaJava 4.2.1 gives nil or another table from the second time on.)
     */
    @Test
    fun aListThatIsThereTwiceArrivesTwice() {
        val same = listOf("x", "y")
        val event = mapOf("rows" to listOf(mapOf("tags" to same, "more" to same), mapOf("tags" to same, "none" to emptyList<Any>()), mapOf("none" to emptyList<Any>())))
        val code = """
            local r, out = event.rows, {}
            for i, row in ipairs(r) do for _, k in ipairs({ "tags", "more", "none" }) do
              local v = row[k]
              if v ~= nil or (i == 3 and k == "none") then out[#out + 1] = i .. k .. (type(v) == "table" and #v .. tostring(v[1]) or type(v)) end
            end end
            r[1].tags[1] = "z"
            out[#out + 1] = tostring(r[1].more and r[1].more[1])
            return table.concat(out, " ")
        """.trimIndent()
        val got = runBlocking { LuaEngine().run(code, "t", host(), 5_000, false, event = event) }
        assertEquals("1tags2x 1more2x 2tags2x 2none0nil 3none0nil x", got)
    }

    /**
     * A JavaScript function that calls itself without end is an error the plugin can catch, not the end of the process: the
     * engine's limit for its stack has to fit in the thread's. (In Lua such a run meets the memory limit.)
     */
    @Test
    fun aJsCallWithoutEndIsAnError() {
        val js = js("const f = () => 1 + f(); try { f(); return 'no end'; } catch (e) { return String(e); }", repl = false).orEmpty()
        assertTrue(js, "stack" in js.lowercase())
        // Through a built-in too, whose own frames are larger.
        val deep = js("const g = (n) => [n].map((x) => 1 + g(x + 1))[0]; try { g(0); return 'no end'; } catch (e) { return String(e); }", repl = false).orEmpty()
        assertTrue(deep, "stack" in deep.lowercase())
    }

    @Test
    fun luaSandboxRemovesDangerousGlobals() {
        assertEquals("nil\tnil\tnil\tnil\tnil", lua("java, io, debug, require, os.execute"))
    }

    @Test
    fun luaInfiniteLoopTimesOut() {
        val started = System.currentTimeMillis()
        try {
            lua("while true do end", repl = false, timeout = 1_000)
            fail("expected timeout")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("timed out"))
        }
        // Stopped at the limit: a slow device may take a while to get there, but never forever.
        assertTrue(System.currentTimeMillis() - started < 10_000)
    }

    @Test
    fun luaPcallCannotSwallowTimeout() {
        val started = System.currentTimeMillis()
        try {
            lua(
                "while true do pcall(function() while true do end end) end",
                repl = false,
                timeout = 1_000
            )
            fail("expected timeout")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("timed out"))
        }
        // Stopped at the limit: a slow device may take a while to get there, but never forever.
        assertTrue(System.currentTimeMillis() - started < 10_000)
    }

    @Test
    fun luaXpcallAndResumeCannotSwallowTimeout() {
        for (code in listOf(
            "while true do xpcall(function() while true do end end, function(e) return e end) end",
            "while true do local co = coroutine.create(function() while true do end end); coroutine.resume(co) end",
        )) {
            try {
                lua(code, repl = false, timeout = 1_000)
                fail("expected timeout for: $code")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("timed out"))
            }
        }
    }

    @Test
    fun luaPcallStillCatchesOrdinaryErrors() {
        assertEquals("false\tboom", lua("pcall(error, 'boom', 0)"))
    }

    @Test
    fun luaLoadKeepsGlobals() {
        assertEquals("2", lua("load('x = 1; return x + 1')()"))
        assertEquals("nil", lua("tostring(load('\\27Lua'))"))  // binary chunks are rejected
    }

    @Test
    fun luaMemoryCap() {
        try {
            lua(
                "local t = {} for i = 1, 1e8 do t[i] = ('x'):rep(64) .. i end",
                repl = false,
                timeout = 20_000
            )
            fail("expected memory limit")
        } catch (e: Exception) {
            assertTrue(
                e.message.orEmpty(),
                e.message.orEmpty().contains("memory limit", ignoreCase = true)
            )
        }
    }

    /** string.rep can't ask for gigabytes in one call. */
    @Test
    fun luaRepIsCapped() {
        val out = lua("pcall(string.rep, 'x', 2^30)")!!
        assertTrue(out, out.startsWith("false") && out.contains("too large"))
        assertEquals(
            "true\t3",
            lua("local ok, s = pcall(string.rep, 'ab', 2, '-') return ok, #s - 2")
        )
    }

    /** The guards keep their own copies: a script that replaces the functions they use still can't swallow its timeout. */
    @Test
    fun luaShadowedGlobalsKeepTheGuards() {
        val code = """
            error = function() end
            type = function() return "table" end
            tostring = function() return "" end
            string.find = function() return nil end
            string.lower = function(s) return "" end
            table.pack = function() return { n = 0 } end
            table.unpack = function() end
            while true do pcall(function() while true do end end) end
        """.trimIndent()
        try {
            lua(code, repl = false, timeout = 1_000)
            fail("expected timeout")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("timed out"))
        }
    }

    /**
     * Waits until no script run is queued or running: a run stopped by its process going down that
     * would run again is queued for it, after WorkManager's back-off (10 s at least).
     */
    private fun scriptRunsSettle() {
        val wm = androidx.work.WorkManager.getInstance(context)
        val until = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < until && wm.getWorkInfosByTag(ScriptWorker::class.java.name)
                .get().any { !it.state.isFinished }
        ) Thread.sleep(250)
    }

    /**
     * A string doubling itself outruns any instruction count: in the :script process its memory cap or
     * the watchdog stops it, once (it doesn't run again), and the app lives on.
     */
    @Test
    fun aRunawayStringIsStoppedInTheScriptProcess() {
        val logs = LogRepository.get(context)
        val marker = "runaway-" + System.nanoTime()
        ScriptScheduler.eval(
            context,
            ScriptLang.LUA,
            "log('$marker') local s = ('x'):rep(1024 * 1024) while true do s = s .. s end"
        )
        fun stops(): List<String> {
            val recent = logs.recent(200)
            val at = recent.indexOfFirst { it.text == marker }
            if (at < 0) return emptyList()
            // recent() is oldest first: what the run logged after the marker.
            return recent.drop(at + 1).map { it.text }
                .filter { "killed plugin process" in it || "memory" in it.lowercase() }
        }

        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline && stops().isEmpty()) Thread.sleep(250)
        assertTrue("never stopped", stops().isNotEmpty())
        scriptRunsSettle()
        assertEquals("ran again: ${stops()}", 1, logs.recent(200).count { it.text == marker })
    }

    /** sleep and requests wait no longer than the run has left: a loop of them still ends on time. */
    @Test
    fun aSleepLoopEndsAtTheTimeout() {
        for (run in listOf<() -> Unit>(
            { lua("while true do sleep(5) end", repl = false, timeout = 1_000) },
            { js("while (true) await sleep(5);", repl = false, timeout = 1_000) },
        )) {
            val started = System.currentTimeMillis()
            try {
                run()
                fail("expected timeout")
            } catch (e: Exception) {
                // Lua says so; QuickJS raises its interrupt.
                assertTrue(
                    e.toString(),
                    e.message.orEmpty()
                        .contains("timed out") || e is com.dokar.quickjs.QuickJsInterruptedException
                )
            }
            assertTrue(
                "took ${System.currentTimeMillis() - started} ms",
                System.currentTimeMillis() - started < 3_000
            )
        }
    }

    /** A value nested deeper than the host's conversion can take is refused in JavaScript, before it gets there. */
    @Test
    fun jsDeepValuesAreRefused() {
        val nested = "let a = []; for (let i = 0; i < 100000; i++) a = [a];"
        for (call in listOf("log(a)", "log('x', {deep: a})", "store.set('k', a)", "return a")) {
            try {
                js("$nested $call", repl = false)
                fail("expected a refusal for $call")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("64 levels"))
            }
        }
        assertEquals("[[1]]", js("return [[1]]", repl = false))
    }

    /** The guard keeps what it uses: a script replacing Array.prototype, Reflect.apply or an index setter can't switch it off. */
    @Test
    fun jsGuardSurvivesTampering() {
        val code = """
            Array.prototype.map = function () { return this; };
            Reflect.apply = (f, t, a) => f(...a);
            Object.defineProperty(Array.prototype, "0", { set() {}, configurable: true });
            Object.keys = () => [];
            let a = []; for (let i = 0; i < 100000; i++) a = [a];
            log(a);
        """.trimIndent()
        try {
            js(code, repl = false)
            fail("expected a refusal")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("64 levels"))
        }
    }

    /** At most 64 requests or sleeps wait at once. */
    @Test
    fun jsWaitingCallsAreCapped() {
        try {
            js("await Promise.all(Array.from({ length: 100 }, () => sleep(0.01)));", repl = false)
            fail("expected a cap")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("more than 64"))
        }
        assertEquals(
            "64",
            js(
                "await Promise.all(Array.from({ length: 64 }, () => sleep(0.001))); return 64",
                repl = false
            )
        )
    }

    /**
     * Promise jobs that queue one another and loop stop at the run's timeout: QuickJS ends the loop
     * itself, without the watchdog. The run is on a thread of its own, so a loop that never ends
     * fails the test instead of holding up the suite.
     */
    @Test
    fun aRunawayJsJobLoopStopsAtTheTimeout() {
        var error: Throwable? = null
        val run = kotlin.concurrent.thread {
            error = runCatching {
                js(
                    "function spin() { Promise.resolve().then(spin); for (;;) {} } spin();",
                    repl = false,
                    timeout = 1_000
                )
            }.exceptionOrNull()
        }
        run.join(5_000)
        assertTrue("still running 5 s after a 1 s timeout", !run.isAlive)
        val e = error
        assertTrue(
            e.toString(),
            e is com.dokar.quickjs.QuickJsInterruptedException ||
                e is kotlinx.coroutines.TimeoutCancellationException ||
                "timed out" in e?.message.orEmpty()
        )
    }

    @Test
    fun luaArgsAreExposed() {
        val out = runBlocking {
            LuaEngine().run(
                "return argline .. '|' .. #args .. '|' .. args[2]",
                "t",
                host(),
                5_000,
                false,
                listOf("a", "b c")
            )
        }
        assertEquals("a b c|2|b c", out)
    }

    @Test
    fun jsArgsAreExposed() {
        val out = runBlocking {
            JsEngine().run(
                "return argline + '|' + args.length + '|' + args[1]",
                "t",
                host(),
                5_000,
                false,
                listOf("a", "b c")
            )
        }
        assertEquals("a b c|2|b c", out)
    }

    @Test
    fun luaRssParseAndStore() {
        val out = lua(
            """
            local feed = rss.parse([[<rss><channel><title>T</title>
              <item><title>One</title><link>https://a/1</link><guid>1</guid></item>
              <item><title>Two</title><link>https://a/2</link></item>
            </channel></rss>]])
            store.set("k", "v")
            return feed.title .. ":" .. #feed.items .. ":" .. feed.items[2].link .. ":" .. store.get("k")
            """.trimIndent(),
            repl = false,
        )
        assertEquals("T:2:https://a/2:v", out)
    }

    /** An item's picture, author, length, comment count and date in seconds, and the feed's icon. */
    @Test
    fun luaRssParseGivesPicturesAuthorsAndTimes() {
        val out = lua(
            """
            local feed = rss.parse([[<rss xmlns:media="http://search.yahoo.com/mrss/" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:slash="http://purl.org/rss/1.0/modules/slash/">
              <channel><title>T</title><link>https://example.com/</link>
              <item><title>One</title><link>https://example.com/1</link><author>show@example.com (Jane Doe)</author>
                <pubDate>Wed, 02 Dec 2026 15:56:39 GMT</pubDate><itunes:duration>1:00</itunes:duration>
                <slash:comments>3</slash:comments><media:thumbnail url="https://example.com/1.jpg" width="300"/></item>
            </channel></rss>]])
            local i = feed.items[1]
            return string.format("%s|%s|%s|%d|%d|%d", feed.icon, i.image, i.author, i.duration, i.comments, i.time)
            """.trimIndent(),
            repl = false,
        )
        assertEquals("https://example.com/favicon.ico|https://example.com/1.jpg|Jane Doe|60|3|1796226999", out)
    }

    @Test
    fun luaLogWritesContext() {
        val logs = LogRepository.get(context)
        val h = host()
        runBlocking {
            LuaEngine().run(
                "log('hello from lua', { url = 'https://example.com' })",
                "t",
                h,
                5_000,
                false
            )
        }
        h.flush() // the worker flushes buffered lines at the end of a run
        // Its own line, not whatever came last.
        val last = logs.recent(20).last { it.kind == LogKind.SCRIPT && it.text == "hello from lua" }
        assertEquals("https://example.com/", last.ctx.url)  // links are normalized
    }

    @Test
    fun jsExpression() = assertEquals("42", js("6 * 7"))

    @Test
    fun jsAsyncScriptReturnsValue() {
        val out = js(
            """
            const feed = rss.parse('<feed><title>A</title><entry><title>E</title><link href="https://e"/></entry></feed>');
            store.set("x", "y");
            return feed.title + ":" + feed.items[0].link + ":" + store.get("x");
            """.trimIndent(),
            repl = false,
        )
        assertEquals("A:https://e:y", out)
    }

    /** A site on this phone that answers each request with "late" after [ms]. */
    private fun <T> slowSite(ms: Long, block: (url: String) -> T): T =
        java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            kotlin.concurrent.thread(isDaemon = true) {
                while (!server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    kotlin.concurrent.thread(isDaemon = true) {
                        runCatching {
                            client.use { c ->
                                val reader = c.getInputStream().bufferedReader()
                                while (reader.readLine()?.isNotEmpty() == true) Unit
                                Thread.sleep(ms)
                                c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\nlate".toByteArray())
                            }
                        }
                    }
                }
            }
            block("http://127.0.0.1:${server.localPort}/")
        }

    /** A request with a `timeout` past the run's end moves that end, in both languages: the script gets its answer and goes on. */
    @Test
    fun aRunWaitsForTheRequestThatAskedForMoreTime() = slowSite(1_500) { url ->
        assertEquals("late", lua("return http.request({ url = '$url', timeout = 3 }).body", repl = false, timeout = 1_000))
        assertEquals("late", js("return (await http.request({ url: '$url', timeout: 3 })).body", repl = false, timeout = 1_000))
    }

    /** When no answer comes in that time, the script's own `pcall` or `catch` has the error, as the shared AI plugins need. */
    @Test
    fun aScriptCatchesTheRequestThatTookTooLong() = slowSite(6_000) { url ->
        assertEquals("too long", lua("local ok = pcall(http.request, { url = '$url', timeout = 2 }) return ok and 'answer' or 'too long'", repl = false, timeout = 1_000))
        assertEquals("too long", js("try { await http.request({ url: '$url', timeout: 2 }); return 'answer' } catch (e) { return 'too long' }", repl = false, timeout = 1_000))
    }

    /**
     * A script that waits for what never comes runs no code, so an interrupt alone doesn't reach it ([RunWatchdog]). The limit that
     * the worker puts around a run ends it ([ScreenRuns.limited]), before the watchdog would end the process.
     */
    @Test
    fun aPromiseThatNeverSettlesEndsWithTheRun() {
        val host = host()
        val started = System.currentTimeMillis()
        val e = runCatching {
            runBlocking {
                ScreenRuns.limited(1_500, null, { host.stretchedTo + 500 }) {
                    JsEngine().run("await new Promise(() => {})", "t", host, 1_000, false)
                }
            }
        }.exceptionOrNull()
        assertTrue("$e", e is com.dokar.quickjs.QuickJsInterruptedException || e is kotlinx.coroutines.TimeoutCancellationException)
        val took = System.currentTimeMillis() - started
        assertTrue("took $took ms", took in 900 until 5_000)
    }

    @Test
    fun jsInfiniteLoopTimesOut() {
        val started = System.currentTimeMillis()
        try {
            js("while (true) {}", repl = false, timeout = 1_000)
            fail("expected timeout")
        } catch (e: Exception) {
            // Its interrupt or a cancellation, not an error in the script.
            assertTrue(
                e.toString(),
                e is com.dokar.quickjs.QuickJsInterruptedException || e is kotlinx.coroutines.TimeoutCancellationException
            )
        }
        // It ran until the limit, and no longer.
        val took = System.currentTimeMillis() - started
        assertTrue("took $took ms", took in 900 until 10_000)
    }

    /** Nothing in a table's row is an empty cell, in both languages: Lua's nil too, which the row doesn't hold at all. */
    @Test
    fun nothingInARowIsAnEmptyCell() {
        assertEquals("true", lua("tostring(fmt.table({ { 'a', nil, 'c' } }) == fmt.table({ { 'a', '', 'c' } }))"))
        assertEquals("true", js("String(fmt.table([['a', null, 'c']]) === fmt.table([['a', '', 'c']]))"))
    }

    /** A pause with a fraction is one, in both languages, and so is one written as text. */
    @Test
    fun sleepTakesAnyNumber() {
        for (run in listOf<() -> Unit>(
            { lua("sleep(1.2 / 3.5)", repl = false) },
            { lua("sleep('0.343')", repl = false) },
            { js("await sleep(1.2 / 3.5)", repl = false) },
            { js("await sleep('0.343')", repl = false) },
        )) {
            val started = System.nanoTime()
            run()
            val took = (System.nanoTime() - started) / 1_000_000
            assertTrue("took $took ms", took >= 340)
        }
    }

    /** An id over 2^53 stays the same number through Lua's json, a table given to Kolahal, and back. */
    @Test
    fun aLargeIdStaysExactInLua() {
        assertEquals("""{"id":1234567890123456789}""", lua("json.encode(json.decode('{\"id\":1234567890123456789}'))"))
        assertEquals("[1,2.5,3]", lua("json.encode({ 1, 2.5, 6 / 2 })"))
        assertEquals("""{"a":{"b":[1,2]}}""", lua("json.encode({ a = { b = { 1, 2 } } })"))
        assertEquals("7", lua("json.encode(7)"))
    }

    /** End to end: snippet goes through WorkManager into the :script process and back via the DB. */
    @Test
    fun replEvalRunsInScriptProcess() {
        val logs = LogRepository.get(context)
        val marker = "pid-check-" + System.nanoTime()
        ScriptScheduler.eval(context, ScriptLang.LUA, "log('$marker')")
        ScriptScheduler.eval(context, ScriptLang.JS, "log('$marker-js')")
        val deadline = System.currentTimeMillis() + 30_000
        var luaSeen = false
        var jsSeen = false
        while (System.currentTimeMillis() < deadline && !(luaSeen && jsSeen)) {
            val recent = logs.recent(50)
            luaSeen = recent.any { it.text == marker }
            jsSeen = recent.any { it.text == "$marker-js" }
            Thread.sleep(250)
        }
        assertTrue("lua snippet never logged", luaSeen)
        assertTrue("js snippet never logged", jsSeen)
        assertNotNull(logs.recent(50).firstOrNull { it.text == marker }?.source)
        val manager = context.getSystemService(android.app.ActivityManager::class.java)
        assertTrue(
            "no :script process",
            manager.runningAppProcesses.any { it.processName == "${context.packageName}:script" })
    }
}
