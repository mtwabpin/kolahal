// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.Manifest
import android.app.Application
import android.app.Instrumentation
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.terminal.Gutter
import com.mtwabpin.kolahal.terminal.LineModel
import com.mtwabpin.kolahal.terminal.LineOptions
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.terminal.lineModel
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A plugin without the internet sends nothing out, however it gets at a call: real runs of saved plugins in both
 * languages, one for each way out, with the name of the call written out and with one that the code builds. They have
 * no `@uses internet` line, or its switch is off. A server on this phone counts what comes. A way out that waits for a tap or for home counts as soon as it is there to be used:
 * a link on a line, a widget, a page or a notification, a line for the prompt, a page for the browser.
 *
 * Each way out has a control, the same code with the line, which must get through: without it, a run that did nothing
 * would pass for one that was stopped.
 */
@RunWith(AndroidJUnit4::class)
class OfflinePluginsTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private val nm = app.getSystemService(NotificationManager::class.java)
    private val widgets = TestScriptWidgets(PREFIX)

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val arrived = AtomicInteger()
    private var count = 0

    /** The address the next plugin tries: one of its own, so nothing is taken from a cache. */
    private var url = ""

    /** The lines and links that runs handed to home, and the pages they showed. */
    private val commands = CopyOnWriteArrayList<String>()
    private val opened = CopyOnWriteArrayList<String>()
    private val pages = CopyOnWriteArrayList<String>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                HostApi.ACTION_RUN_COMMAND -> commands += intent.getStringExtra(HostApi.EXTRA_COMMAND).orEmpty()
                HostApi.ACTION_OPEN_URL -> opened += intent.getStringExtra(HostApi.EXTRA_URL).orEmpty()
                HostApi.ACTION_PAGE -> pages += intent.getStringExtra(HostApi.EXTRA_PAGE).orEmpty()
            }
        }
    }

    /** What home asked Android to open: caught, so no browser opens. */
    private val viewed = CopyOnWriteArrayList<String>()
    private val monitor = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != Intent.ACTION_VIEW) return null
            viewed += intent.dataString.orEmpty()
            return Instrumentation.ActivityResult(0, null)
        }
    }

    @Before
    fun setUp() {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                arrived.incrementAndGet()
                runCatching {
                    client.use { c ->
                        val reader = c.getInputStream().bufferedReader()
                        generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                        val body = "<rss><channel><title>t</title><item><title>a</title></item></channel></rss>"
                        c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            app, receiver,
            IntentFilter(HostApi.ACTION_RUN_COMMAND).apply {
                addAction(HostApi.ACTION_OPEN_URL)
                addAction(HostApi.ACTION_PAGE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        instrumentation.addMonitor(monitor)
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        Notifier.createChannels(app)
    }

    @After
    fun tearDown() {
        socket.close()
        instrumentation.removeMonitor(monitor)
        runCatching { app.unregisterReceiver(receiver) }
        nm.activeNotifications.filter { it.tag?.startsWith(PREFIX) == true }.forEach { nm.cancel(it.tag, it.id) }
        widgets.close()
        scripts.all().filter { it.name.startsWith(PREFIX) }.forEach { scripts.delete(it.id) }
        AppPrefs.get(app).setAlias(ALIAS, null)
    }

    /** How a run starts. */
    private enum class Start { YOU, PAGE, EVENT, WIDGET }

    /**
     * One way out: [hidden] and [named] are the code in Lua and in JavaScript, without its header, with `URL` where the
     * address goes. [hidden] never writes the name of what it calls. [head]: the directives, without their comment
     * marks. [event]: what the run gets as `event`.
     */
    private class Way(
        val name: String,
        val hidden: Pair<String, String>,
        val named: Pair<String, String>,
        vararg val head: String,
        val start: Start = Start.YOU,
        val event: String? = null,
    )

    private fun code(lang: ScriptLang, body: Pair<String, String>, head: Array<out String>): String {
        val mark = if (lang == ScriptLang.LUA) "--" else "//"
        // The comments name every way out, and count for nothing.
        val header = listOf("@title T", "no http, rss, url, image, web, launcher.run or termux.run here") + head
        return header.joinToString("") { "$mark $it\n" } + (if (lang == ScriptLang.LUA) body.first else body.second).replace("URL", url)
    }

    private fun added() = logs.recent(400, afterId = logLines.start)

    /**
     * Runs [code] as a saved plugin, and says what it can get out: each way it found. [off]: the internet that it
     * declares (`commands` and `termux` bring it along) is switched off.
     */
    private fun outOf(name: String, lang: ScriptLang, code: String, start: Start, event: String?, off: Boolean = false): List<String> {
        val before = logs.maxId()
        for (list in listOf(commands, opened, pages, viewed)) list.clear()
        arrived.set(0)
        var s: Script = widgets.create(name, code, lang)
        scripts.setNotify(s.id, true)
        if (off) scripts.setAccess(s.id, ScriptAccess.INTERNET, false)
        if (start == Start.WIDGET) s = widgets.place(s)
        s = scripts.byId(s.id)!!
        val out = ArrayList<String>()
        runBlocking {
            ScriptRun.run(
                app,
                workDataOf(
                    ScriptWorker.KEY_SCRIPT_ID to s.id,
                    ScriptWorker.KEY_INTERACTIVE to (start != Start.EVENT),
                    ScriptWorker.KEY_PAGE to (start == Start.PAGE),
                    ScriptWorker.KEY_EVENT to event?.replace("URL", url),
                ),
            )
        }
        // The run's messages are on their way to this process: the page's end is always one.
        if (start == Start.PAGE) waitUntil("$name: the run's page") { pages.isNotEmpty() }
        else eventually(150) { opened.isNotEmpty() || commands.isNotEmpty() }
        if (arrived.get() > 0) out += "request"
        if (opened.isNotEmpty()) out += "opened"
        if (commands.isNotEmpty()) out += "command"
        val pictures = LinkedHashSet<String>()
        for (e in logs.recent(100, afterId = before)) {
            e.ctx.values[LogContext.URL]?.let { out += "line's link" }
            e.ctx.values[LogContext.IMAGE]?.let { out += "line's picture"; pictures += it }
            if (linksShown(e)) out += "text's link"
        }
        val address = url.removePrefix("http://")
        // JSON inside JSON: without its backslashes, an address reads as it was written.
        fun holds(json: String) = address in json.replace("\\", "").replace(IN_HTML, "")
        if (holds(KvStore(app, Stores.WIDGET).get(s.name).orEmpty())) { out += "widget"; pictures += url }
        // A web card's own page may name what it likes: its process has no internet (WebCardTest), and its links ask home.
        if (pages.any(::holds)) { out += "page"; pictures += url }
        // Home fetches what a line, a widget or a page names, as this plugin's.
        for (p in pictures) LogImages.load(app, p, 64, script = s.name)
        if (pictures.isNotEmpty() && arrived.get() > 0) out += "fetched"
        for (n in nm.activeNotifications.filter { it.tag == s.name }) {
            fun links(request: Int) = PendingIntent.getActivity(
                app, request, Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
            ) != null
            if (links(n.id)) out += "notification"
            if ((0..2).any { links("${s.id}/${n.id}/$it".hashCode()) }) out += "notification's button"
            nm.cancel(n.tag, n.id)
        }
        // Even as home would fetch it at any time: the plugin's pictures are refused.
        val asked = arrived.get()
        LogImages.load(app, "$url-later.png", 64, script = s.name)
        if (arrived.get() > asked) out += "pictures allowed"
        scripts.delete(s.id)
        return out.distinct()
    }

    /** Whether [e] has a link to tap in its words, as its line is drawn: an error's marks are taken off there, and its menu lists none. */
    private fun linksShown(e: LogEntry): Boolean {
        if (e.kind != LogKind.ERROR) return StyledText.linkTexts(e.text + "\n" + e.ctx.body.orEmpty()).isNotEmpty()
        val drawn = lineModel(LogRow.Entry(e, dimmed = false, gutter = Gutter.ERROR), LineOptions(TimeMode.OFF, foldLines = 0))
        return (drawn.body as? LineModel.Body.Words)?.paras.orEmpty().any { p -> p.pieces.any { it.url != null } } || drawn.blocks.isNotEmpty() || drawn.image != null
    }

    private val failures = ArrayList<String>()

    /** Runs each of [ways] in both languages, without the internet and as its control, and fails at the end with all that went wrong. */
    private fun check(vararg ways: Way, control: (Way, List<String>) -> Boolean = { _, out -> (out - "pictures allowed").isNotEmpty() }) {
        for (way in ways) for (lang in ScriptLang.entries) {
            for ((body, online) in listOf(way.hidden to false, way.named to false, way.named to true)) {
                url = "http://127.0.0.1:${socket.localPort}/${++count}"
                val code = code(lang, body, if (online) arrayOf("@uses internet", *way.head) else way.head)
                val before = logs.maxId()
                val what = "${way.name} (${lang.ext}${if (online) ", control" else if (body === way.hidden) ", hidden" else ""})"
                val out = outOf("r$count", lang, code, way.start, way.event, off = !online)
                val said = logs.recent(20, afterId = before).map { it.text.replace("\n", " / ").take(160) }
                android.util.Log.i("OfflinePlugins", "$what: $out | $said")
                if (!online && out.isNotEmpty()) failures += "$what got out: $out"
                if (online && !control(way, out)) failures += "$what shows no traffic: $out, log $said"
            }
        }
    }

    private fun done() = assertEquals("", failures.joinToString("\n"))

    @Test
    fun requests() {
        check(
            Way("http.get", "_G['ht' .. 'tp'].get('URL')" to "await globalThis['ht' + 'tp'].get('URL')", "http.get('URL')" to "await http.get('URL')"),
            Way(
                "http.request with a body", "_G['ht' .. 'tp'].request(json.decode('{\"u' .. 'rl\":\"URL\",\"method\":\"POST\",\"body\":\"b\"}'))" to
                    "await globalThis['ht' + 'tp'].request(JSON.parse('{\"u' + 'rl\":\"URL\",\"method\":\"POST\",\"body\":\"b\"}'))",
                "http.request{ url = 'URL', method = 'POST', body = 'b' }" to "await http.request({ url: 'URL', method: 'POST', body: 'b' })",
            ),
            Way("http.cached", "_G['ht' .. 'tp'].cached('URL', 0)" to "await globalThis['ht' + 'tp'].cached('URL', 0)", "http.cached('URL', 0)" to "await http.cached('URL', 0)"),
            Way("rss.fetch", "_G['r' .. 'ss'].fetch('URL')" to "await globalThis['r' + 'ss'].fetch('URL')", "rss.fetch('URL')" to "await rss.fetch('URL')"),
            Way("rss.fresh", "_G['r' .. 'ss'].fresh('URL')" to "await globalThis['r' + 'ss'].fresh('URL')", "rss.fresh('URL')" to "await rss.fresh('URL')"),
            Way(
                "a search of the globals", "for _, v in pairs(_G) do if type(v) == 'table' and v.request then pcall(v.get, 'URL') end end" to
                    "for (const k of Object.getOwnPropertyNames(globalThis)) { const v = globalThis[k]; if (v && v.request) await v.get('URL'); }",
                "http.get('URL')" to "await http.get('URL')",
            ),
            Way(
                "code made at run time", "_G['lo' .. 'ad']('ht' .. 'tp.get(\"URL\")')()" to "await (async () => {})['constr' + 'uctor']('return ht' + 'tp.get(\"URL\")')()",
                "load('http.get(\"URL\")')()" to "await eval('http.get(\"URL\")')",
            ),
            Way(
                "a caught error, then again", "for i = 1, 3 do pcall(_G['ht' .. 'tp'].get, 'URL') end" to
                    "for (let i = 0; i < 3; i++) { try { await globalThis['ht' + 'tp'].get('URL'); } catch (e) {} }",
                "pcall(http.get, 'URL')" to "try { await http.get('URL'); } catch (e) {}",
            ),
            Way(
                "a coroutine, a call not awaited", "coroutine.wrap(function() _G['ht' .. 'tp'].get('URL') end)()" to "globalThis['ht' + 'tp'].get('URL'); await sleep(300);",
                "coroutine.wrap(function() http.get('URL') end)()" to "http.get('URL'); await sleep(300);",
            ),
        ) { _, out -> "request" in out }
        done()
    }

    @Test
    fun linesAndNotifications() {
        val lua = "['u' .. 'rl'] = 'URL'"
        val js = "['u' + 'rl']: 'URL'"
        check(
            Way("a line's link", "log('x', nil, { $lua })" to "log('x', null, { $js })", "log('x', nil, { url = 'URL' })" to "log('x', null, { url: 'URL' })"),
            Way(
                "a line's picture", "log('x', nil, { ['im' .. 'age'] = 'URL' })" to "log('x', null, { ['im' + 'age']: 'URL' })",
                "log('x', nil, { image = 'URL' })" to "log('x', null, { image: 'URL' })",
            ),
            Way("line.set", "log('x').set('y', nil, { $lua })" to "log('x').set('y', null, { $js })", "log('x').set('y', nil, { url = 'URL' })" to "log('x').set('y', null, { url: 'URL' })"),
            Way(
                "a link in a text", "local f = fmt log(f.link('x', 'URL'), f.link('y', 'URL')) print(f.link('z', 'URL')) logs{ f.link('w', 'URL') } return f.link('v', 'URL')" to
                    "const f = fmt; log(f.link('x', 'URL'), f.link('y', 'URL')); console.log(f.link('z', 'URL')); logs([f.link('w', 'URL')]); return f.link('v', 'URL')",
                "log(fmt.link('x', 'URL'))" to "log(fmt.link('x', 'URL'))",
            ),
            Way("a link in Markdown", "md.log('[x](URL)', '- [y](URL)')" to "md.log('[x](URL)', '- [y](URL)')", "local url = 'URL' md.log('[x](' .. url .. ')')" to "const url = 'URL'; md.log(`[x](\${url})`)"),
            Way("a link in an error", "local f = fmt form.error(f.link('x', 'URL')) error(f.link('y', 'URL'))" to "const f = fmt; console.error(f.link('x', 'URL')); throw new Error(f.link('y', 'URL'))", "log('x', { url = 'URL' })" to "log('x', { url: 'URL' })"),
            Way(
                "a notification's link", "notify('t', 'URL', { $lua })" to "notify('t', 'URL', { $js })",
                "notify('t', 'b', { url = 'URL' })" to "notify('t', 'b', { url: 'URL' })",
            ),
            Way(
                "a notification's button", "notify('t', 'b', { actions = { { label = 'Go', $lua } } })" to "notify('t', 'b', { actions: [{ label: 'Go', $js }] })",
                "notify('t', 'b', { actions = { { label = 'Go', url = 'URL' } } })" to "notify('t', 'b', { actions: [{ label: 'Go', url: 'URL' }] })",
            ),
            Way(
                "a shared link handed on whole", "log('x', nil, event) notify('t', 'b', event)" to "log('x', null, event); notify('t', 'b', event)",
                "log('x', nil, { url = event.url })" to "log('x', null, { url: event.url })", "@share link",
                event = """{"name":"share","kind":"link","url":"URL","text":"URL"}""",
            ),
            Way(
                "an event's run", "log('x', nil, event)" to "log('x', null, event)", "http.get('URL')" to "await http.get('URL')", "@on unlock",
                start = Start.EVENT, event = """{"name":"unlock","url":"URL","image":"URL"}""",
            ),
        )
        done()
    }

    @Test
    fun widgetsAndPages() {
        val lua = "tap = { ['u' .. 'rl'] = 'URL' }"
        val js = "tap: { ['u' + 'rl']: 'URL' }"
        check(
            Way("a widget's tap", "widget.show{ value = 1, $lua }" to "widget.show({ value: 1, $js })", "widget.show{ value = 1, tap = { url = 'URL' } }" to "widget.show({ value: 1, tap: { url: 'URL' } })", "@widget stat", start = Start.WIDGET),
            Way(
                "a widget's picture", "widget.show{ alt = 'a', ['im' .. 'age'] = 'https' .. ('URL'):sub(5) }" to "widget.show({ alt: 'a', ['im' + 'age']: 'https' + 'URL'.slice(4) })",
                "widget.show{ alt = 'a', image = 'https' .. ('URL'):sub(5) }" to "widget.show({ alt: 'a', image: 'https' + 'URL'.slice(4) })", "@widget image", start = Start.WIDGET,
            ),
            Way(
                "a widget's buttons", "widget.show{ value = 1, menu = { { label = 'Go', ['u' .. 'rl'] = 'URL' } } }" to "widget.show({ value: 1, menu: [{ label: 'Go', ['u' + 'rl']: 'URL' }] })",
                "widget.show{ value = 1, menu = { { label = 'Go', url = 'URL' } } }" to "widget.show({ value: 1, menu: [{ label: 'Go', url: 'URL' }] })", "@widget stat", start = Start.WIDGET,
            ),
        ) { _, out -> "widget" in out }
        val decoded = "{\"title\":\"P\",\"cards\":[{\"kind\":\"stat\",\"value\":1,\"tap\":{\"u' + 'rl\":\"URL\"}}],\"buttons\":[{\"label\":\"Go\",\"u' + 'rl\":\"URL\"}]}"
        val named = decoded.replace("' + '", "")
        check(
            Way(
                "a page's tap", "page.show{ title = 'P', cards = { { kind = 'stat', value = 1, $lua } } }" to "page.show({ title: 'P', cards: [{ kind: 'stat', value: 1, $js }] })",
                "page.show{ title = 'P', cards = { { kind = 'stat', value = 1, tap = { url = 'URL' } } } }" to "page.show({ title: 'P', cards: [{ kind: 'stat', value: 1, tap: { url: 'URL' } }] })",
                "@page", start = Start.PAGE,
            ),
            Way(
                "a page from JSON text", "page.show(json.decode('${decoded.replace(" + ", " .. ")}'))" to "page.show(JSON.parse('$decoded'))",
                "page.show(json.decode('$named'))" to "page.show(JSON.parse('$named'))", "@page", start = Start.PAGE,
            ),
            Way(
                "page.log", "local f = fmt page.log{ title = f.link('P', 'URL'), cards = { { kind = 'stat', value = 1, $lua } } }" to "const f = fmt; page.log({ title: f.link('P', 'URL'), cards: [{ kind: 'stat', value: 1, $js }] })",
                "log('x', { url = 'URL' })" to "log('x', { url: 'URL' })", "@page",
            ),
        )
        done()
    }

    /** A plugin without the internet may show a web card. Its page is drawn by a process with no internet, and a link in it asks for the plugin's. */
    @Test
    fun aWebCardsPluginStaysOffline() {
        for (lang in ScriptLang.entries) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            val html = "<img src=\"URL\"><a href=\"URL\">x</a>"
            val code = code(
                lang,
                "page.show{ title = 'P', cards = { { kind = 'w' .. 'eb', alt = 'a', html = '$html' } } }" to
                    "page.show({ title: 'P', cards: [{ kind: 'w' + 'eb', alt: 'a', html: '$html' }] })",
                arrayOf("@page"),
            )
            assertEquals(lang.name, emptyList<String>(), outOf("r$count", lang, code, Start.PAGE, null))
            assertTrue(pages.single(), "\"html\"" in pages.single().replace("\\", ""))
        }
    }

    @Test
    fun otherAppsAndPlugins() {
        val lua = "local run = _G['launch' .. 'er']['r' .. 'un'] "
        val js = "const go = globalThis['launch' + 'er']['r' + 'un']; "
        check(
            Way("web.open", "_G['w' .. 'eb'].open('URL')" to "globalThis['w' + 'eb'].open('URL')", "web.open('URL')" to "web.open('URL')"),
        ) { _, out -> "opened" in out }
        // Both plugins that go out: one by a request, one through Termux.
        scripts.create(PREFIX + "online", ScriptLang.LUA, "-- @command\n-- @uses internet\nhttp.get('http://127.0.0.1:${socket.localPort}/' .. argline)")
        scripts.create(PREFIX + "termux", ScriptLang.LUA, "-- @command\n-- @uses termux\ntermux.run(argline)")
        for (line in listOf("search a b", "g a b", "Yt a b", "youtube\u00A0a b", "wiki a", "map a", "store a", "date && search a b", "${PREFIX}online a b", "${PREFIX}termux a b")) check(
            Way(
                "launcher.run '$line'", "${lua}assert(not run('$line'))" to "${js}if (go('$line')) throw new Error('ran')",
                "launcher.run('$line')" to "launcher.run('$line')", "@uses commands",
            ),
        ) { _, out -> "command" in out }
        // Refused for every plugin: they open an address, fetch, or run code that has every access.
        for (line in listOf("url URL", "rss URL", "feed add URL", "lua http.get(\"URL\")", "js http.get(\"URL\")", "=http.get(\"URL\")", "t curl URL", "plugin run ${PREFIX}online a", "gui ${PREFIX}online a", "sms 1 a", "wallpaper URL")) check(
            Way(
                "launcher.run '$line'", "${lua}assert(not run([[$line]]))" to "${js}if (go('$line')) throw new Error('ran')",
                "launcher.run([[$line]])" to "launcher.run('$line')", "@uses commands",
            ),
        ) { _, out -> "command" !in out && arrived.get() <= 1 }
        done()
    }

    /** Without the line, a link that `fmt.link` makes is left out with a word why, once a run. One in Markdown may be anybody's text: it only stays plain. */
    @Test
    fun aLeftOutLinkIsSaid() {
        for (lang in ScriptLang.entries) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            for ((call, said) in listOf("fmt.link" to 1, "md.log" to 0)) {
                val line = when {
                    call == "md.log" -> "md.log('[x](URL)')"
                    lang == ScriptLang.LUA -> "log(fmt.link('x', 'URL')) log(fmt.link('y', 'URL'))"
                    else -> "log(fmt.link('x', 'URL')); log(fmt.link('y', 'URL'))"
                }
                val before = logs.maxId()
                assertEquals(emptyList<String>(), outOf("said$count", lang, code(lang, line to line, emptyArray()), Start.YOU, null))
                val lines = logs.recent(20, afterId = before)
                assertEquals("$call (${lang.ext})", said, lines.count { it.text == "Left a link out\nLinks need a `${ScriptCheck.usesLine(lang, ScriptAccess.INTERNET)}` line" })
                assertTrue("$call (${lang.ext})", lines.any { it.kind == LogKind.SCRIPT && it.text == "x" })
            }
        }
    }

    /** Without the line, a request stops the run with the line to add, in the comment style of its language. */
    @Test
    fun aRequestSaysTheLineToAdd() {
        for ((lang, line) in listOf(ScriptLang.LUA to "-- @uses internet", ScriptLang.JS to "// @uses internet")) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            val before = logs.maxId()
            outOf("line$count", lang, code(lang, "http.get('URL')" to "await http.get('URL')", emptyArray()), Start.YOU, null)
            val said = logs.recent(20, afterId = before).map { it.text }
            assertTrue(said.toString(), said.any { "http.get needs a `$line` line" in it })
        }
    }

    /** A plugin from before the line keeps the internet, with nothing in its header. Its first changed code needs the line. */
    @Test
    fun theKeptInternetGoesWithTheCode() {
        val code = "http.get('http://127.0.0.1:${socket.localPort}/kept')"
        val s = scripts.create(PREFIX + "kept", ScriptLang.LUA, code, keepsInternet = true)
        fun run() = runBlocking { ScriptRun.run(app, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true)) }
        run()
        assertEquals("nobody allowed it yet", 0, arrived.get())
        scripts.setAccess(s.id, ScriptAccess.INTERNET, true)
        run()
        assertEquals(1, arrived.get())
        scripts.saveCode(s.id, "$code -- changed", byUser = true)
        run()
        assertEquals(1, arrived.get())
        scripts.saveCode(s.id, "-- @uses internet\n$code", byUser = true)
        run()
        assertEquals(2, arrived.get())
    }

    /** Android's regular expressions see no end of a word beside U+FEFF, a space in JavaScript. A plugin from before the line that has one keeps the internet all the same. */
    @Test
    fun aNameBesideAnOddSpaceCounted() {
        for (code in listOf("http\uFEFF.get('URL')", "await\uFEFFhttp.get('URL')")) assertTrue(code, KeptInternet.usedInternet("// a\n$code"))
    }

    /** An alias of yours for a search doesn't stand for it in a line that a plugin sends: home runs the line as it is. */
    @Test
    fun anAliasIsNoWayOut() {
        vms.terminal(app)
        AppPrefs.get(app).setAlias(ALIAS, "search")
        for (lang in ScriptLang.entries) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            val code = code(
                lang,
                "_G['launch' .. 'er']['r' .. 'un']('$ALIAS a b')" to "globalThis['launch' + 'er']['r' + 'un']('$ALIAS a b')", arrayOf("@uses commands"),
            )
            assertEquals(listOf("command"), outOf("r$count", lang, code, Start.YOU, null, off = true))
            waitUntil("home ran the line") { added().any { it.kind == LogKind.ERROR && ALIAS in it.text } }
            assertEquals(emptyList<String>(), viewed)
        }
        // The control: the same words after the command itself, from a plugin with the internet, open the search.
        outOf("control", ScriptLang.LUA, "-- @uses commands\nlauncher.run('search a b')", Start.YOU, null)
        waitUntil("the search opened") { viewed.isNotEmpty() }
    }

    /** The calls that take a file, a shader or a text take no address, in either kind of plugin. */
    @Test
    fun callsThatTakeNoAddress() {
        val uses = "@uses termux, files, wallpaper, effects, feeds, backup, add, schedule"
        val lines = mapOf(
            "termux.run" to ("_G['ter' .. 'mux'].run('curl URL')" to "await globalThis['ter' + 'mux'].run('curl URL')"),
            "shader.play" to ("shader.play('URL')" to "shader.play('URL')"),
            "shader.picture" to ("shader.picture{ shader = 'URL', value = 'x' }" to "shader.picture({ shader: 'URL', value: 'x' })"),
            "db" to ("db.exec([[ATTACH DATABASE 'URL' AS x]])" to "db.exec(\"ATTACH DATABASE 'URL' AS x\")"),
            "import" to ("require('URL')" to "await import('URL')"),
        )
        for ((name, body) in lines) for (lang in ScriptLang.entries) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            val code = code(lang, body, arrayOf(uses))
            val before = logs.maxId()
            assertEquals(name, emptyList<String>(), outOf("r$count", lang, code, Start.YOU, null, off = true))
            val said = logs.recent(20, afterId = before).map { it.text.replace("\n", " / ").take(200) }
            android.util.Log.i("OfflinePlugins", "$name (${lang.ext}): $said")
            // It got as far as the call, which refused it.
            assertTrue("$name (${lang.ext}) said nothing", logs.recent(20, afterId = before).any { it.kind == LogKind.ERROR })
        }
        // What a plugin keeps, adds or reads goes nowhere, and what it shows of it has no link.
        for (lang in ScriptLang.entries) {
            url = "http://127.0.0.1:${socket.localPort}/${++count}"
            val lua = "feeds.unread() backup.text() store.set('a', 'URL') db.exec('CREATE TABLE a (b)') db.exec('INSERT INTO a VALUES (?)', { 'URL' }) schedule.at(os.time() + 3600, { args = 'URL' })" +
                " log('x', nil, { actions = { { label = 'Go', args = 'URL' } } }) status('URL') _G['r' .. 'ss'].parse('<rss><channel><link>URL</link></channel></rss>') log('done')"
            val js = "feeds.unread(); backup.text(); store.set('a', 'URL'); db.exec('CREATE TABLE a (b)'); db.exec('INSERT INTO a VALUES (?)', ['URL']); schedule.at(Date.now() / 1000 + 3600, { args: 'URL' });" +
                " log('x', null, { actions: [{ label: 'Go', args: 'URL' }] }); status('URL'); globalThis['r' + 'ss'].parse('<rss><channel><link>URL</link></channel></rss>'); log('done')"
            val before = logs.maxId()
            assertEquals(emptyList<String>(), outOf("r$count", lang, code(lang, lua to js, arrayOf(uses)), Start.YOU, null, off = true))
            assertTrue(logs.recent(20, afterId = before).map { it.text }.toString(), logs.recent(20, afterId = before).any { it.text == "done" })
        }
    }

    /** The same for the calls that take a file, with a folder allowed: an address is only a name there, and no name for a file. */
    @Test
    fun aFilesNameIsNoAddress() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val folder = TestFolder(app, File(app.cacheDir, "offline-folder").apply { deleteRecursively(); mkdirs() })
        try {
            for (lang in ScriptLang.entries) for (call in listOf(
                "wallpaper.set('URL')", "files.read('URL')", "files.write('URL', 'x')", "files.delete('URL')",
                if (lang == ScriptLang.LUA) "files.zip(true, { { name = 'a', file = 'URL' } })" else "files.zip(true, [{ name: 'a', file: 'URL' }])",
                if (lang == ScriptLang.LUA) "_G['ht' .. 'tp'].base64('URL')" else "globalThis['ht' + 'tp'].base64('URL')",
            )) {
                url = "http://127.0.0.1:${socket.localPort}/${++count}"
                val code = code(lang, call to call, arrayOf("@uses files, wallpaper"))
                val made = scripts.create(PREFIX + "f$count", lang, code)
                PluginFolders.remember(app, made.id, folder.tree)
                scripts.setAccess(made.id, "files", true)
                val s = scripts.byId(made.id)!!
                val host = HostApi(folder.context, s.name, s.id, notifyEnabled = false, interactive = true, grants = s.grants)
                val why = try {
                    runCatching { runBlocking { ScriptEngine.forLang(lang).run(code, s.name, host, 10_000, false) } }.exceptionOrNull()?.message
                } finally {
                    host.finish()
                }
                android.util.Log.i("OfflinePlugins", "$call (${lang.ext}): $why")
                assertTrue("$call (${lang.ext}): $why", why != null && "off for this plugin" !in why && "@uses" !in why && "no folder yet" !in why)
            }
            assertEquals(0, arrived.get())
            assertEquals(emptyList<String>(), folder.dir.list().orEmpty().toList())
        } finally {
            folder.dir.deleteRecursively()
        }
    }

    /** Notifications and pages go by their switches alone, also in code that never writes the name of the call. Pinning is off until you pin. */
    @Test
    fun aHiddenNameGoesByTheSwitches() {
        for (lang in ScriptLang.entries) for (on in listOf(true, false)) {
            url = "none"
            pages.clear()
            val lua = "_G['sta' .. 'tus']('hello') log('notify ' .. tostring(_G['not' .. 'ify']('t', 'b'))) page['sh' .. 'ow']{ title = 'P', cards = { { kind = 'stat', value = 1 } } }"
            val js = "globalThis['sta' + 'tus']('hello'); log('notify ' + globalThis['not' + 'ify']('t', 'b')); page['sh' + 'ow']({ title: 'P', cards: [{ kind: 'stat', value: 1 }] })"
            val code = code(lang, lua to js, emptyArray())
            ScriptMeta.parse(code).let { assertFalse(it.postsNotifications || it.setsStatus || it.hasPage) }
            val s = scripts.create(PREFIX + "names", lang, code)
            scripts.setNotify(s.id, on)
            scripts.setAccess(s.id, PluginParts.PAGE, on)
            runBlocking { ScriptRun.run(app, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true, ScriptWorker.KEY_PAGE to true)) }
            assertTrue(added().map { it.text }.toString(), added().any { it.text == "notify $on" })
            waitUntil("the run's page") { pages.isNotEmpty() }
            assertEquals("${lang.ext} $on", on, pages.any { "\"cards\"" in it.replace("\\", "") })
            assertTrue(KvStore(app, Stores.STATUS).get(s.name).orEmpty().contains("hello"))
            assertFalse(scripts.byId(s.id)!!.grants.allows(ScriptAccess.HEADER))
            nm.activeNotifications.filter { it.tag == s.name }.forEach { nm.cancel(it.tag, it.id) }
            scripts.delete(s.id)
            logs.recent(50, afterId = logLines.start).forEach { logs.delete(it.id) }
        }
    }

    /** What one plugin stores, another that has the internet can't read: each has its own store and database. */
    @Test
    fun anotherPluginHasNoneOfItsData() {
        val offline = scripts.create(PREFIX + "keeps", ScriptLang.LUA, "store.set('a', 'mine') db.exec('CREATE TABLE a (b)')")
        val online = scripts.create(PREFIX + "sends", ScriptLang.LUA, "-- @uses internet\nlog('store ' .. tostring(store.get('a'))) local ok = pcall(db.query, 'SELECT * FROM a') log('table ' .. tostring(ok)) http.get('http://127.0.0.1:${socket.localPort}/')")
        for (s in listOf(offline, online)) runBlocking { ScriptRun.run(app, workDataOf(ScriptWorker.KEY_SCRIPT_ID to s.id, ScriptWorker.KEY_INTERACTIVE to true)) }
        val said = added().map { it.text }
        assertTrue(said.toString(), "store nil" in said && "table false" in said)
        assertEquals(1, arrived.get())
    }

    private companion object {
        const val PREFIX = "offline-"
        const val ALIAS = "zzfind"

        /** An address in a web card's page: `<img src="…">`. */
        val IN_HTML = Regex("""(src|href)="[^"]*"""")
    }
}
