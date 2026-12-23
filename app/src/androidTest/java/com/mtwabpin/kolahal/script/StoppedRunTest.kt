// LAST_UPDATED: [2026-12-23 Wed 20:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A run that Android stops changes nothing after that moment, as WorkManager starts it again later:
 * a todo it still added would be there twice. In both languages, while it sleeps and while it waits for a request.
 */
@RunWith(AndroidJUnit4::class)
class StoppedRunTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val todos = TodoStore.get(context)
    private val before = logs.maxId()
    private val name = "stopped${System.nanoTime() % 1_000_000}"

    private fun lines() = logs.recent(200).filter { it.id > before && it.source == name }.map { StyledText.plain(it.text) }
    private fun isGoing(id: Long) = KvStore(context, ScriptRepository.scopeOf(id)).get("going") != null
    private fun added() = todos.all().filter { name in it.text }

    @After
    fun tearDown() {
        scripts.byName(name)?.let {
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
        added().forEach { todos.remove(it.id) }
        logs.recent(200).filter { it.id > before && it.source == name }.forEach { logs.delete(it.id) }
    }

    /**
     * A plugin that keeps "going", does [wait], and then tries to add, save and log, each apart, as a
     * plugin that catches its errors does. Run with "after", it only says so.
     * What it keeps is there at once. A run's first lines wait for more, so one could come when the run is over.
     */
    private fun lua(wait: String) = """
        -- @uses add, internet
        if argline == "after" then log("after") return end
        store.set("going", "1")
        $wait
        pcall(todos.add, "$name")
        pcall(store.set, "wrote", "1")
        pcall(log, "went on")
    """.trimIndent()

    private fun js(wait: String) = """
        // @uses add, internet
        if (argline === "after") { log("after"); return }
        store.set("going", "1");
        try { $wait } catch (e) {}
        try { todos.add("$name") } catch (e) {}
        try { store.set("wrote", "1") } catch (e) {}
        try { log("went on") } catch (e) {}
    """.trimIndent()

    /** Runs [code] through WorkManager in `:script`, stops its work while it waits, and says what it did after that. */
    private fun stopWhileItWaits(lang: ScriptLang, code: String) {
        val s = scripts.create(name, lang, code)
        val work = ScriptScheduler.runNow(context, s)
        waitUntil("it didn't start", 30_000) { isGoing(s.id) }
        // It is in its wait by then.
        Thread.sleep(500)
        WorkManager.getInstance(context).cancelWorkById(work)
        // A plugin's runs go one after the other, so once this one has run, the stopped one has ended.
        ScriptScheduler.runNow(context, s, listOf("after"))
        waitUntil("the next run didn't come", 30_000) { "after" in lines() }
        assertEquals(emptyList<String>(), added().map { it.text })
        assertNull(KvStore(context, ScriptRepository.scopeOf(s.id)).get("wrote"))
        assertEquals(listOf("after"), lines())
    }

    @Test
    fun asleepInLua() = stopWhileItWaits(ScriptLang.LUA, lua("pcall(sleep, 4000)"))

    @Test
    fun asleepInJavaScript() = stopWhileItWaits(ScriptLang.JS, js("await sleep(4000)"))

    /** A site that answers after a while. The run is stopped before that, and its next request never comes. */
    private fun whileItWaitsForASite(block: (url: String) -> Unit) {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val asked = AtomicInteger()
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                asked.incrementAndGet()
                runCatching {
                    client.use { c ->
                        val reader = c.getInputStream().bufferedReader()
                        while (reader.readLine()?.isNotEmpty() == true) Unit
                        Thread.sleep(4_000)
                        // The redirect is a second request, which a stopped run doesn't send.
                        c.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: /next\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}/")
            Thread.sleep(5_000)
            assertEquals("requests", 1, asked.get())
        } finally {
            server.close()
        }
    }

    @Test
    fun waitingForASiteInLua() = whileItWaitsForASite { url -> stopWhileItWaits(ScriptLang.LUA, lua("pcall(http.get, \"$url\")")) }

    @Test
    fun waitingForASiteInJavaScript() = whileItWaitsForASite { url -> stopWhileItWaits(ScriptLang.JS, js("await http.get(\"$url\")")) }

    /** A stopped run has no result: no line says that it failed or took too long, and its card keeps the run before. */
    @Test
    fun aStoppedRunIsNoFailure() {
        for ((lang, code) in listOf(ScriptLang.LUA to lua("sleep(1500)"), ScriptLang.JS to js("await sleep(1500)"))) {
            val s = scripts.create(name, lang, code)
            runBlocking(Dispatchers.IO) {
                val run = launch { ScriptRun.run(context, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id)) }
                waitUntil("it didn't start") { isGoing(s.id) }
                run.cancelAndJoin()
                assertTrue(run.isCancelled)
            }
            assertEquals("$lang", emptyList<String>(), lines())
            assertEquals("$lang", null, scripts.byId(s.id)!!.lastStatus)
            assertFalse("$lang", added().isNotEmpty())
            scripts.delete(s.id)
            logs.recent(200).filter { it.id > before && it.source == name }.forEach { logs.delete(it.id) }
        }
    }
}
