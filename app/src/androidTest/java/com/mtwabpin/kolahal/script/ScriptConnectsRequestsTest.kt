// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.ui.home.LogImages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A script's requests go only to the hosts its `@connects` lines list: one to another host, a
 * redirect to one, or a picture on a line stops the run, with the line that says so. The pictures
 * that home fetches later for a saved script's line go only to those hosts too, each hop of them.
 */
@RunWith(AndroidJUnit4::class)
class ScriptConnectsRequestsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun host(vararg hosts: String) = HostApi(
        context,
        "conntest",
        scriptId = null,
        notifyEnabled = false,
        connects = ScriptMeta.Connects(hosts.toList(), true),
    )

    private fun lua(code: String, host: HostApi): Throwable? =
        runCatching { runBlocking { LuaEngine().run(code, "t", host, 10_000, true) } }.exceptionOrNull()

    private fun js(code: String, host: HostApi): Throwable? =
        runCatching { runBlocking { JsEngine().run(code, "t", host, 10_000, true) } }.exceptionOrNull()

    /** A web server on this phone that answers each connection with [answer] (its port in the text as `PORT`). */
    private class TinyServer(answer: String = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok") : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val accepted = AtomicInteger()
        val port = socket.localPort
        val url = "http://127.0.0.1:$port/"

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    accepted.incrementAndGet()
                    client.use { c ->
                        val reader = c.getInputStream().bufferedReader()
                        generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                        c.getOutputStream().write(answer.replace("PORT", port.toString()).toByteArray())
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    @Test
    fun aListedHostIsReached() {
        TinyServer().use { server ->
            assertNull(lua("http.get('${server.url}')", host("127.0.0.1")))
            assertNull(js("await http.get('${server.url}')", host("*")))
            assertEquals(2, server.accepted.get())
        }
    }

    @Test
    fun anUnlistedHostStopsTheRunBeforeAnythingIsSent() {
        TinyServer().use { server ->
            val runs = listOf<Pair<(String, HostApi) -> Throwable?, String>>(
                ::lua to "http.get('${server.url}')",
                ::js to "await http.get('${server.url}')",
            )
            for ((run, call) in runs) {
                val h = host("api.example.com", "*.example.org")
                val error = run(call, h)
                assertTrue("$error", error?.message.orEmpty().contains("conntest can't reach 127.0.0.1"))
                val stop = h.stoppedBy as RunStop.Unlisted
                assertEquals("127.0.0.1", stop.host)
                assertEquals(
                    "conntest can't reach 127.0.0.1\nIts @connects lists: api.example.com, *.example.org\nAdd the host to @connects to allow it",
                    runOutcome("conntest", error!!, stop, repl = false, redact = { it }, errorLine = { null }).line,
                )
            }
            assertEquals(0, server.accepted.get())
        }
    }

    @Test
    fun aRedirectToAnUnlistedHostStopsTheRun() {
        TinyServer("HTTP/1.1 302 Found\r\nLocation: http://localhost:PORT/x\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").use { server ->
            val h = host("127.0.0.1")
            val error = lua("http.get('${server.url}')", h)
            assertTrue("$error", error?.message.orEmpty().contains("conntest can't reach localhost"))
            assertEquals(1, server.accepted.get())
        }
    }

    /** An upload that a sign-in page answers with a redirect gets that redirect, not the page's 200, in both languages. */
    @Test
    fun aRedirectedUploadIsNotTakenForOneThatWorked() {
        TinyServer("HTTP/1.1 302 Found\r\nLocation: http://localhost:PORT/x\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").use { server ->
            assertNull(lua("local r = http.request{ url = '${server.url}', method = 'PUT' }\nassert(r.status == 302 and not r.ok)", host("*")))
            assertNull(js("const r = await http.request({ url: '${server.url}', method: 'PUT' });\nif (r.status !== 302 || r.ok) throw new Error('' + r.status);", host("*")))
            // One connection for each run: the page was never asked for.
            assertEquals(2, server.accepted.get())
        }
    }

    @Test
    fun aPictureOnALineIsARequest() {
        val h = host("api.example.com")
        val error = lua("log('x', nil, { image = 'https://pics.example.org/a.png' })", h)
        assertTrue("$error", error?.message.orEmpty().contains("conntest can't reach pics.example.org"))
        // A link that a person taps isn't.
        assertNull(lua("log('x', nil, { url = 'https://pics.example.org/' })", host("api.example.com")))
    }

    /**
     * Runs [block] with a saved script named [name] whose code is [code], and deletes it after. It is
     * on, as its pictures are fetched only then, unless [enabled] is false.
     */
    private fun withScript(name: String, code: String, enabled: Boolean = true, block: () -> Unit) {
        val scripts = ScriptRepository.get(context)
        scripts.byName(name)?.let { scripts.delete(it.id) }
        val script = scripts.create(name, ScriptLang.LUA, code, enabled = enabled)
        try {
            block()
        } finally {
            scripts.delete(script.id)
        }
    }

    @Test
    fun aLinesPictureRedirectedToAnUnlistedHostIsNotFetchedFromIt() {
        TinyServer("HTTP/1.1 302 Found\r\nLocation: http://localhost:PORT/x\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").use { server ->
            withScript("connpics", "-- @uses internet\n-- @connects 127.0.0.1\nlog('x', nil, { image = 'p' })") {
                val url = server.url + "a.png"
                assertNull(LogImages.load(context, url, 100, script = "connpics"))
                // Only the first hop, to 127.0.0.1: localhost, on the same port, got no connection.
                assertEquals(1, server.accepted.get())
                // The link is not tried again for a while.
                assertNull(LogImages.load(context, url, 100, script = "connpics"))
                assertEquals(1, server.accepted.get())
            }
        }
    }

    @Test
    fun aPictureFromAListedHostIsFetched() {
        TinyServer().use { server ->
            withScript("connpics", "-- @uses internet\n-- @connects 127.0.0.1\nlog('x', nil, { image = 'p' })") {
                // "ok" is no picture, but it was fetched.
                assertNull(LogImages.load(context, server.url + "b.png", 100, script = "connpics"))
                assertEquals(1, server.accepted.get())
            }
        }
    }

    /** Not while the script is off; switched on again, at once. */
    @Test
    fun aPictureOfAScriptThatIsOffIsNotFetched() {
        TinyServer().use { server ->
            withScript("connpicsoff", "-- @uses internet\n-- @connects 127.0.0.1\nlog('x', nil, { image = 'p' })", enabled = false) {
                val url = server.url + "d.png"
                assertNull(LogImages.load(context, url, 100, script = "connpicsoff"))
                assertEquals(0, server.accepted.get())
                val scripts = ScriptRepository.get(context)
                scripts.setEnabled(scripts.byName("connpicsoff")!!.id, true, grant = true)
                // "ok" is no picture, but it was fetched.
                assertNull(LogImages.load(context, url, 100, script = "connpicsoff"))
                assertEquals(1, server.accepted.get())
            }
        }
    }

    @Test
    fun aPictureOfAScriptThatIsGoneIsNotFetched() {
        TinyServer().use { server ->
            ScriptRepository.get(context).byName("connpicsgone")?.let { ScriptRepository.get(context).delete(it.id) }
            assertNull(LogImages.load(context, server.url + "c.png", 100, script = "connpicsgone"))
            assertEquals(0, server.accepted.get())
        }
    }
}
