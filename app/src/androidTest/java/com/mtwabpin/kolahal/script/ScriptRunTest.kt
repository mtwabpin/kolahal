// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** How runs of a script go, whichever way they start. */
@RunWith(AndroidJUnit4::class)
class ScriptRunTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val before = logs.maxId()

    @After
    fun tearDown() {
        scripts.byName("srtest")?.let { scripts.delete(it.id) }
        logs.recent(100).filter { it.id > before }.forEach { logs.delete(it.id) }
    }

    /**
     * Two runs of one script started together (its timer while you run it, a daily time meeting an
     * interval) go one after the other: each sees its store as the other left it.
     */
    @Test
    fun twoRunsOfOneScriptGoOneAfterTheOther() {
        val code = """
            local was = store.get("busy")
            store.set("busy", "1")
            sleep(0.4)
            store.set("busy", nil)
            store.set("runs", tostring((tonumber(store.get("runs")) or 0) + 1))
            if was then log("srtest overlapped") end
        """.trimIndent()
        val s = scripts.create("srtest", ScriptLang.LUA, code)
        val data =
            workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true)
        runBlocking(Dispatchers.IO) {
            (1..3).map { async { ScriptRun.run(context, data) } }.awaitAll()
        }
        val store = KvStore(context, ScriptRepository.scopeOf(s.id))
        assertEquals("3", store.get("runs"))
        assertEquals(
            emptyList<String>(),
            logs.recent(100).filter { it.id > before && it.text == "srtest overlapped" }
                .map { it.text })
    }

    /** Runs asked for in a burst go in that order, though WorkManager hands them to `:script` on several threads. */
    @Test
    fun runsGoInTheOrderTheyWereAskedFor() {
        val code = "store.set('seen', (store.get('seen') or '') .. args[1] .. ' ')"
        val s = scripts.create("srtest", ScriptLang.LUA, code)
        val store = KvStore(context, ScriptRepository.scopeOf(s.id))
        val asked = (1..12).map { "$it" }
        for (n in asked) ScriptScheduler.runNow(context, s, listOf(n))
        fun seen() = store.get("seen").orEmpty().trim().split(' ')
        waitUntil("not all ran: ${seen()}", 60_000) { seen().size == asked.size }
        assertEquals(asked, seen())
    }

    private fun failing() =
        scripts.create("srtest", ScriptLang.LUA, "-- @uses schedule\nif not store.get('ok') then error(store.get('why') or 'offline', 0) end")

    /** A run Kolahal starts by itself, for [event]. */
    private fun ownRun(id: Long, event: String) = runBlocking {
        ScriptRun.run(
            context,
            workDataOf(ScriptWorker.KEY_SCRIPT_ID to id, ScriptWorker.KEY_SCHEDULED to true, ScriptWorker.KEY_EVENT to event)
        )
    }

    private fun errors(text: String) = logs.recent(100).count { it.id > before && it.text.contains("srtest: $text") }

    /** What each start by Kolahal sends: a timer, a daily time, a planned run and an event. */
    private val starts = mapOf(
        "every" to ScriptScheduler.everyEvent(),
        "at" to ScriptScheduler.atEvent("07:00", listOf("07:00")),
        "schedule" to PlannedRuns.event(PlannedRun("next", 1_000L)),
        "unlock" to "{\"name\":\"unlock\"}",
    )

    /** The same error is logged once for each kind of start, until such a run works. The script's row has it all along. */
    @Test
    fun theSameErrorOfItsOwnRunsIsLoggedOnce() {
        for ((kind, event) in starts) {
            val s = failing()
            val store = KvStore(context, ScriptRepository.scopeOf(s.id))
            val start = errors("offline")
            fun said() = errors("offline") - start
            repeat(3) { ownRun(s.id, event) }
            assertEquals(kind, 1, said())
            assertTrue(kind, scripts.byId(s.id)!!.lastStatus.orEmpty().startsWith("error: offline"))

            // Another error is said, and so is the first one after it.
            store.set("why", "no answer $kind")
            repeat(2) { ownRun(s.id, event) }
            assertEquals(kind, 1, errors("no answer $kind"))
            store.set("why", null)
            ownRun(s.id, event)
            assertEquals(kind, 2, said())

            // After a run that works, it is said again.
            store.set("ok", "1")
            ownRun(s.id, event)
            assertTrue(kind, scripts.byId(s.id)!!.lastStatus.orEmpty().startsWith("ok"))
            store.set("ok", null)
            repeat(2) { ownRun(s.id, event) }
            assertEquals(kind, 3, said())
            scripts.delete(s.id)
            assertNull(kind, KvStore(context, Stores.WORKER).get(OwnRuns.errorKey(s.id, kind)))
        }
    }

    /** Each kind of start says it for itself, and a run you start always does. */
    @Test
    fun aRunYouStartAlwaysSaysItsError() {
        val s = failing()
        for (event in listOf(starts.getValue("every"), starts.getValue("unlock"))) repeat(2) { ownRun(s.id, event) }
        assertEquals(2, errors("offline"))
        val yours = workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true)
        repeat(2) { runBlocking { ScriptRun.run(context, yours) } }
        assertEquals(4, errors("offline"))
        ownRun(s.id, starts.getValue("every"))
        assertEquals(4, errors("offline"))
    }

    /** The error line of a run of [code] that you start. */
    private fun errorOf(code: String): LogEntry {
        scripts.byName("srtest")?.let { scripts.delete(it.id) }
        val s = scripts.create("srtest", ScriptLang.LUA, code)
        val from = logs.maxId()
        runBlocking {
            ScriptRun.run(context, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true))
        }
        return logs.recent(20, afterId = from).single { it.kind == LogKind.ERROR }
    }

    /** An error of one of Kolahal's calls has the line that made the call, as Lua's own errors have. */
    @Test
    fun aCallThatFailsSaysItsLine() {
        val get = errorOf("-- @uses internet\nlocal x = 1\nlocal r = http.get(nil)")
        assertEquals("srtest: http.get: argument #1 must be a string\nTap to edit line 3", get.text)
        assertEquals("3", get.ctx.values[LogContext.LINE])
        val show = errorOf("-- @widget stat\nlocal x = 1\nwidget.show{ lable = 1 }").text
        assertTrue(show, show.startsWith("srtest: widget: a stat widget has no field 'lable'") && show.endsWith("\nTap to edit line 3"))
        // In a function, the line in it. A function of Kolahal's around the call, such as db.transaction, is passed over.
        val inside = errorOf("local function read()\n  local t = json.decode(nil)\n  return t\nend\nread()").text
        assertEquals("srtest: json.decode: argument #1 must be a string\nTap to edit line 2", inside)
        val around = errorOf("db.transaction(function()\n  db.exec(nil)\nend)").text
        assertEquals("srtest: db.exec: argument #1 must be a string\nTap to edit line 2", around)
    }

    /** What `pcall` gives has no place in it, and a caught error's line isn't given to the next one. */
    @Test
    fun aCaughtErrorKeepsItsText() {
        val from = logs.maxId()
        assertEquals("srtest: other", errorOf("local ok, e = pcall(http.get)\nlog('srtest said ' .. e)\nerror('other', 0)").text)
        assertTrue(logs.recent(20, afterId = from).any { it.text == "srtest said http.get: argument #1 must be a string" })
        // Thrown again as it was, it is still the call's.
        val again = errorOf("local ok, e = pcall(http.get)\nlocal x = 1\nerror(e, 0)").text
        assertEquals("srtest: http.get: argument #1 must be a string\nTap to edit line 1", again)
    }

    /** Code that was changed and still fails says so. */
    @Test
    fun changedCodeSaysTheSameErrorAgain() {
        val s = failing()
        repeat(2) { ownRun(s.id, starts.getValue("every")) }
        assertEquals(1, errors("offline"))
        scripts.saveCode(s.id, s.code + "\n-- changed")
        repeat(2) { ownRun(s.id, starts.getValue("every")) }
        assertEquals(2, errors("offline"))
    }
}
