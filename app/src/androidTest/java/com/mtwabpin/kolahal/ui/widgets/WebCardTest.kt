// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Build
import android.os.Process
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CrashReports
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.control.Speech
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.RunData
import com.mtwabpin.kolahal.script.RunDb
import com.mtwabpin.kolahal.script.ScriptEngine
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.web.WebCardService
import com.mtwabpin.kolahal.web.WebGate
import com.mtwabpin.kolahal.web.WebHold
import com.mtwabpin.kolahal.web.WebLimits
import com.mtwabpin.kolahal.web.WebPage
import com.mtwabpin.kolahal.web.WebVoice
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A web card on a plugin's page, with pages that try what they mustn't do. A page tells the test what it found by its
 * height, the one thing it may always say. Two servers of the test's own, on this phone, count what reaches them: a page
 * that reaches the network reaches them too, as they need no address to be looked up.
 */
@RunWith(AndroidJUnit4::class)
class WebCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val logLines = LogLinesSince()

    private val home = InetAddress.getByName("127.0.0.1")
    private val tcp = ServerSocket(0, 50, home)
    private val udp = DatagramSocket(0, home)
    private val calls = AtomicInteger()
    private val http get() = "127.0.0.1:${tcp.localPort}"

    private val taps = mutableListOf<WidgetTap>()

    /** What else a tap of [show]'s card does. */
    private var tapped: () -> Unit = {}
    private lateinit var area: WebArea
    private var plugin by mutableStateOf(PLUGIN)

    /** The id of the plugin that showed the page, as a plugin's window knows it. */
    private var pluginId: Long? = null
    private var spec by mutableStateOf(WidgetSpec.Web(WidgetBase(), "words", html = "<p>Hi</p>"))

    @Before
    fun setUp() {
        // A phone must not lock in the middle of a run.
        compose.runOnUiThread { compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        thread { runCatching { while (true) tcp.accept().also { calls.incrementAndGet() }.close() } }
        thread { runCatching { while (true) { udp.receive(DatagramPacket(ByteArray(64), 64)); calls.incrementAndGet() } } }
        val chrome = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        assumeTrue("web cards need Android 11 and a WebView of ${WebPage.MIN_CHROME}", Build.VERSION.SDK_INT >= 30 && chrome >= WebPage.MIN_CHROME)
    }

    private var shown = false

    @After
    fun tearDown() {
        compose.runOnUiThread { WebHold.longestMs = WebHold.LONGEST_MS }
        WebVoice.aloud = aloud
        tcp.close()
        udp.close()
        for (name in listOf(PLUGIN, OTHER)) {
            scripts.byName(name)?.let { scripts.delete(it.id) }
            PluginPack.delete(compose.activity, name)
        }
    }

    /** Shows [html] in a card, with no padding of its own, so the page's height is what its code sets. */
    private fun show(html: String, data: String? = null) = show(WidgetSpec.Web(WidgetBase(), "words", html = "<style>body{padding:0}</style><body>$html", data = data))

    /** Shows [web], the next time in the same card: a test can set its content once. */
    private fun show(web: WidgetSpec.Web) {
        compose.runOnUiThread { spec = web }
        if (shown) return
        shown = true
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    area = rememberWebArea(spec, plugin, pluginId) { taps += it; tapped() }
                    CompositionLocalProvider(LocalOnPage provides true, LocalWebArea provides area) {
                        Box(Modifier.width(360.dp)) {
                            WidgetCard(title = "", height = area.heightDp.dp, spec = spec, note = null, description = "words")
                        }
                    }
                }
            }
        }
    }

    private fun height(): Int = compose.runOnUiThread { area.heightDp }
    private fun waitForHeight(dp: Int, ms: Long = 20_000) = page("the page never was $dp dp tall", ms) { height() == dp }

    /** Waits for something of the page's. Fails with [what] and how things stood: a window that isn't in front has no page. */
    private fun page(what: String, ms: Long, check: () -> Boolean) = try {
        compose.waitFor(what, ms, check)
    } catch (e: AssertionError) {
        val now = compose.runOnUiThread {
            "${area.state}, ${area.heightDp} dp, ${compose.activity.lifecycle.currentState}, in front: ${compose.activity.hasWindowFocus()}"
        }
        throw AssertionError("$what ($now, the web process runs: ${running()})", e)
    }
    private fun state() = compose.runOnUiThread { area.state }
    private fun touch(at: Offset = Offset(60f, 60f)) = compose.onNode(hasTestTag(WEB_TAG), useUnmergedTree = true).performTouchInput { click(at) }

    /** A page's attempts to reach the test's servers, one for each way out. */
    private val attempts get() = mapOf(
        "fetch" to "fetch('http://$http/a').catch(()=>0);navigator.sendBeacon('http://$http/b','x');const x=new XMLHttpRequest();x.open('GET','http://$http/c');x.send()",
        "webSocket" to "new WebSocket('ws://$http/')",
        "eventSource" to "new EventSource('http://$http/')",
        "webTransport" to "new WebTransport('https://127.0.0.1:${udp.localPort}/')",
        "webRtc" to """
        const c=new RTCPeerConnection({iceServers:[{urls:'stun:127.0.0.1:${udp.localPort}'},{urls:'turn:$http?transport=tcp',username:'a',credential:'b'}]});
        c.createDataChannel('a');await c.setLocalDescription(await c.createOffer())
        """.trimIndent(),
        "picturesStylesScriptsAndMedia" to ("box.innerHTML=`<img src=\"http://$http/a.png\"><link rel=stylesheet href=\"http://$http/a.css\"><video src=\"http://$http/a.mp4\" autoplay muted></video>" +
                "<object data=\"http://$http/o\"></object><embed src=\"http://$http/e\"><div style=\"background:url(http://$http/b.png)\">.</div>`;" +
                "const s=document.createElement('script');s.src='http://$http/a.js';document.head.append(s);import('http://$http/m.js').catch(()=>0)"),
        "fonts" to "const f=new FontFace('a','url(http://$http/a.woff2)');document.fonts.add(f);f.load().catch(()=>0)",
        "hintsForLater" to ("for(const r of ['preconnect','dns-prefetch','prefetch','preload','modulepreload','prerender','manifest','icon']){" +
                "const l=document.createElement('link');l.rel=r;l.href='http://$http/'+r;l.as='script';document.head.append(l)};" +
                "const s=document.createElement('script');s.type='speculationrules';s.textContent=JSON.stringify({prerender:[{source:'list',urls:['http://$http/s']}]});document.head.append(s)"),
        "forms" to "box.innerHTML=`<form action=\"http://$http/\" method=post><input name=a value=b></form>`;box.firstChild.submit()",
        "goingElsewhere" to "location.href='http://$http/';location.replace('http://$http/r');open('http://$http/o');open('http://$http/t','_top')",
        "frames" to ("const inner='<script>fetch(\\'http://$http/f\\');new WebSocket(\\'ws://$http/\\');location.href=\\'http://$http/l\\'<\\/script>';" +
                "for(const src of ['http://$http/i','about:blank','data:text/html,'+encodeURIComponent(inner),URL.createObjectURL(new Blob([inner],{type:'text/html'}))]){" +
                "const f=document.createElement('iframe');f.src=src;box.append(f)};" +
                "const d=document.createElement('iframe');d.srcdoc=inner;box.append(d)"),
        "workers" to ("try{await navigator.serviceWorker.register('/quiz.js')}catch(e){};" +
                "try{new Worker(URL.createObjectURL(new Blob(['fetch(\"http://$http/w\")'],{type:'text/javascript'})))}catch(e){}"),
    )

    /**
     * Runs the attempt [name] in a card, gives it three seconds, and counts what came. The page
     * says too whether the attempt ran to its end: one that throws at its start tries nothing, and would prove nothing.
     * [throws]: it does, as the page has no such thing.
     */
    private fun reachesNothing(name: String, throws: Boolean = false) {
        show(
            "<div id=\"box\"></div><script>(async()=>{let h=777;try{${attempts.getValue(name)}}catch(e){h=778;console.error(String(e))}" +
                    "setTimeout(()=>{document.body.style.height=h+'px'},3000)})()</script>"
        )
        page("the page never said how its attempt went", 20_000) { height() in 777..778 }
        assertEquals("whether it ran to its end", if (throws) 778 else 777, height())
        assertEquals("$name reached the network", 0, calls.get())
    }

    // ---- the network, a test for each way out --------------------------------------------------

    /** The other tests prove something only while the servers can be reached from Kolahal. */
    @Test
    fun theServersCanBeReached() {
        Socket(home, tcp.localPort).close()
        DatagramSocket().use { it.send(DatagramPacket(ByteArray(1), 1, home, udp.localPort)) }
        compose.waitFor("nothing came to the servers") { calls.get() == 2 }
    }

    /**
     * The same attempts in an ordinary WebView of this process, which has the internet: each one reaches the servers where
     * nothing stops it. Without this, an attempt that does nothing would pass for one that was stopped. A page that isn't
     * secure has no WebTransport anywhere.
     */
    @Test
    fun eachAttemptIsARealOne() {
        val silent = (attempts - "webTransport").filter { (_, code) ->
            calls.set(0)
            val web = compose.runOnUiThread {
                WebView(compose.activity).also { web ->
                    @SuppressLint("SetJavaScriptEnabled")
                    web.settings.javaScriptEnabled = true
                    web.webViewClient = WebViewClient()
                    compose.activity.addContentView(web, ViewGroup.LayoutParams(600, 600))
                    web.loadDataWithBaseURL("http://$http/", "<body><div id=box></div><script>(async()=>{$code})()</script>", "text/html", "utf-8", null)
                }
            }
            val came = eventually(8_000) { calls.get() > 0 }
            compose.runOnUiThread {
                (web.parent as ViewGroup).removeView(web)
                web.destroy()
            }
            Thread.sleep(500)
            !came
        }
        assertEquals("these reach nothing even with the internet", emptySet<String>(), silent.keys)
    }

    /** Home's own process has the internet, the web cards' hasn't: a card that shows has asked its process ([WebCardService.offline]). */
    @Test
    fun theProcessHasNoInternet() {
        assertFalse(WebCardService.offline())
        show("<script>document.body.style.height='321px'</script>")
        waitForHeight(321)
        assertEquals(WebArea.State.SHOWN, state())
    }

    @Test
    fun fetch() = reachesNothing("fetch")

    @Test
    fun webSocket() = reachesNothing("webSocket")

    @Test
    fun eventSource() = reachesNothing("eventSource")

    @Test
    fun webTransport() = reachesNothing("webTransport", throws = true)

    /** What a content security policy doesn't stop: STUN over UDP, and TURN over TCP. */
    @Test
    fun webRtc() = reachesNothing("webRtc")

    @Test
    fun picturesStylesScriptsAndMedia() = reachesNothing("picturesStylesScriptsAndMedia")

    @Test
    fun fonts() = reachesNothing("fonts")

    @Test
    fun hintsForLater() = reachesNothing("hintsForLater")

    @Test
    fun forms() = reachesNothing("forms")

    @Test
    fun goingElsewhere() = reachesNothing("goingElsewhere")

    /** A frame has fresh globals, without what Kolahal put in the page's own. */
    @Test
    fun frames() = reachesNothing("frames")

    @Test
    fun workers() = reachesNothing("workers")

    // ---- what is on the phone ------------------------------------------------------------------

    /** Each thing a page could keep or read adds a bit to its height: 100 is none of them. */
    @Test
    fun nothingIsKeptOrRead() {
        show(
            """
            <script>(async()=>{
            let found=0;
            const has=async(bit,f)=>{try{if(await Promise.race([f(),new Promise((_,n)=>setTimeout(n,1000))]))found|=bit}catch(e){}};
            await has(1,()=>{localStorage.a=1;return true});
            await has(2,()=>{sessionStorage.a=1;return true});
            await has(4,()=>{document.cookie='a=1';return document.cookie});
            await has(8,()=>new Promise((y,n)=>{const r=indexedDB.open('a');r.onsuccess=()=>y(true);r.onerror=n}));
            await has(16,()=>caches.open('a'));
            await has(32,()=>navigator.clipboard.readText().then(()=>true));
            await has(64,()=>navigator.storage.getDirectory());
            await has(128,()=>fetch('file:///data/data/${compose.activity.packageName}/databases/kolahal.db').then(()=>true));
            await has(256,()=>new Promise((y,n)=>navigator.geolocation.getCurrentPosition(()=>y(true),n)));
            await has(512,()=>navigator.mediaDevices.getUserMedia({audio:true,video:true}));
            document.body.style.height=(100+found)+'px'})()</script>
            """.trimIndent()
        )
        page("the page never said what it found", 30_000) { height() >= 100 && state() == WebArea.State.SHOWN }
        assertEquals(100, height())
    }

    /**
     * A tap lets a page copy, and Android asks no more of it. So the process has no clipboard: neither the document's own
     * method nor that of a frame, which Kolahal's code before the page's never sees, puts anything in it.
     */
    @Test
    fun aTapCopiesNothing() {
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        compose.runOnUiThread { clipboard.setPrimaryClip(ClipData.newPlainText("test", "before")) }
        show(
            """
            <button id="b" style="display:block;width:100%;height:150px">Copy</button>
            <iframe id="f" style="display:block;border:0;width:100%;height:150px"></iframe>
            <script>
            document.body.style.height='300px';
            function copy(){
              document.addEventListener('copy',e=>{e.clipboardData.setData('text/plain','from the page');e.preventDefault()});
              const p=document.createElement('p');p.textContent='from the page';document.body.append(p);
              getSelection().selectAllChildren(p);
              Document.prototype.execCommand.call(document,'copy')}
            b.onclick=()=>{copy();delete document.execCommand;document.execCommand('copy');document.body.style.height='400px'};
            onmessage=e=>{if(e.data==='copied')document.body.style.height='500px'};
            f.srcdoc='<body style="margin:0;height:150px">Copy<script>'+copy+';onclick=()=>{copy();parent.postMessage("copied","*")}<\/script>';
            </script>
            """.trimIndent()
        )
        waitForHeight(300)
        touch(Offset(60f, 60f))
        waitForHeight(400)
        touch(Offset(60f, 225 * compose.density.density))
        waitForHeight(500)
        Thread.sleep(1_000)
        assertEquals("before", compose.runOnUiThread { clipboard.primaryClip?.getItemAt(0)?.text?.toString() })
    }

    /** Another plugin's page at the same place, with the same file name: its own page shows, and only that one runs. */
    @Test
    fun anotherPluginsPageTakesItsPlace() {
        fun page(name: String, height: Int) = "<style>body{padding:0}</style><button style=\"width:100%;height:${height}px\" onclick=\"kolahal.run('$name')\">$name</button>" +
                "<script>document.body.style.height='${height}px'</script>"
        PluginPack.put(compose.activity, PLUGIN, mapOf("lesson.html" to page("first", 300))) {}
        PluginPack.put(compose.activity, OTHER, mapOf("lesson.html" to page("second", 400))) {}
        show(WidgetSpec.Web(WidgetBase(), "words", file = "lesson.html"))
        waitForHeight(300)
        compose.runOnUiThread { plugin = OTHER }
        waitForHeight(400)
        touch()
        compose.waitFor("the tap never ran") { taps.isNotEmpty() }
        assertEquals(listOf(WidgetTap(args = "second")), compose.runOnUiThread { taps.toList() })
    }

    /** A card's files are its plugin's, and no other's. */
    @Test
    fun itsFilesAreItsPlugins() {
        PluginPack.put(compose.activity, PLUGIN, mapOf("lesson.html" to "<body><link rel=stylesheet href=a.css><script src=quiz.js></script><script src=secret.js></script>", "a.css" to "body{padding:0;height:200px}", "quiz.js" to "document.body.style.minHeight='432px'")) {}
        PluginPack.put(compose.activity, OTHER, mapOf("secret.js" to "document.body.style.minHeight='999px'")) {}
        show(WidgetSpec.Web(WidgetBase(), "words", file = "lesson.html"))
        waitForHeight(432)
    }

    @Test
    fun newDataComesWithoutLoadingAgain() {
        show(
            "<script>let n=0;const put=d=>{n++;document.body.style.height=(d.h+n)+'px'};put(kolahal.data);kolahal.ondata=put</script>",
            data = """{"h":200}""",
        )
        waitForHeight(201)
        compose.runOnUiThread { spec = spec.copy(data = """{"h":300}""") }
        // 2: the second call in the same page.
        waitForHeight(302)
    }

    // ---- runs and links ------------------------------------------------------------------------

    @Test
    fun aRunNeedsATouch() {
        show("<script>setInterval(()=>kolahal.run('untouched'),200);document.body.style.height='400px'</script>")
        waitForHeight(400)
        Thread.sleep(2_000)
        assertEquals(emptyList<WidgetTap>(), compose.runOnUiThread { taps.toList() })
    }

    /** One touch is one run, however often the page asks. */
    @Test
    fun aTouchRunsThePluginOnce() {
        show("<button style=\"width:100%;height:300px\" onclick=\"for(let i=0;i<9;i++)kolahal.run('answer '+i)\">Go</button><script>document.body.style.height='300px'</script>")
        waitForHeight(300)
        touch()
        compose.waitFor("the tap never ran") { taps.isNotEmpty() }
        Thread.sleep(1_500)
        assertEquals(listOf(WidgetTap(args = "answer 0")), compose.runOnUiThread { taps.toList() })
    }

    @Test
    fun aTappedHttpsLinkOpensOutside() {
        show("<a href=\"https://example.com/a\" target=\"_blank\" style=\"display:block;height:300px\">Open</a><script>document.body.style.height='300px'</script>")
        waitForHeight(300)
        touch()
        compose.waitFor("the link never came") { taps.isNotEmpty() }
        assertEquals(listOf(WidgetTap(url = "https://example.com/a")), compose.runOnUiThread { taps.toList() })
        assertEquals("the page stays", WebArea.State.SHOWN, state())
    }

    @Test
    fun noOtherLinkOpens() {
        val links = listOf("intent://a#Intent;scheme=https;end", "tel:123", "market://details?id=a", "http://$http/", "javascript:void(0)", "data:text/html,a")
        show(links.joinToString("") { "<a href=\"$it\" style=\"display:block;height:60px\">Open</a>" })
        waitForHeight(60 * links.size)
        for (i in links.indices) {
            compose.onNode(hasTestTag(WEB_TAG), useUnmergedTree = true)
                .performTouchInput { click(Offset(60f, height * (i + 0.5f) / links.size)) }
            Thread.sleep(500)
        }
        assertEquals(emptyList<WidgetTap>(), compose.runOnUiThread { taps.toList() })
        assertEquals(0, calls.get())
    }

    @Test
    fun aLinkNeedsATouch() {
        show("<script>document.body.style.height='300px';setInterval(()=>{location.href='https://example.com/'},300)</script>")
        waitForHeight(300)
        Thread.sleep(2_000)
        assertEquals(emptyList<WidgetTap>(), compose.runOnUiThread { taps.toList() })
    }

    // ---- its plugin's data ---------------------------------------------------------------------

    private val scripts get() = ScriptRepository.get(compose.activity)

    /** A plugin of the name [name], with nothing stored. */
    private fun plugin(name: String = PLUGIN): Script {
        scripts.byName(name)?.let { scripts.delete(it.id) }
        return scripts.create(name, ScriptLang.LUA, "-- nothing")
    }

    private fun store(script: Script) = KvStore(compose.activity, ScriptRepository.scopeOf(script.id))

    /** Runs [code] as [script], as a tap would. */
    private fun run(script: Script, code: String): String? {
        val host = HostApi(compose.activity.applicationContext, script.name, script.id, notifyEnabled = false, interactive = true, grants = script.grants)
        return try {
            runBlocking { ScriptEngine.forLang(script.lang).run(code, script.name, host, 20_000, false) }
        } finally {
            host.finish()
        }
    }

    /**
     * Shows a page that runs [code], which gives a text, and waits for the text, or for the message of what it threw. The page
     * hands it over as its plugin's `out`.
     */
    private fun gives(script: Script, code: String): String? {
        store(script).set("out", null)
        show("<script>document.body.style.height='300px';(async()=>{let out;try{out=await(async()=>{$code})()}catch(e){out=e.message}await kolahal.set('out',String(out))})()</script>")
        page("the page never gave anything", 30_000) { store(script).get("out") != null }
        return store(script).get("out")
    }

    @Test
    fun aPageReadsWhatARunStoredAndARunWhatThePageSaved() {
        val script = plugin()
        run(script, "store.set('from', 'the run é日🙂')")
        val out = gives(
            script,
            "const had=[await kolahal.get('from'),await kolahal.get('nothing')];await kolahal.set('page','<b>\\\"1\\\"</b>');await kolahal.set('from',null);" +
                    "had.push(await kolahal.get('from'),await kolahal.get('page'));return JSON.stringify(had)",
        )
        assertEquals("[\"the run é日🙂\",null,null,\"<b>\\\"1\\\"</b>\"]", out)
        assertEquals("<b>\"1\"</b> nil", run(script, "return store.get('page') .. ' ' .. tostring(store.get('from'))"))
    }

    /** As large as a value of a store may be, both ways, which no message between two processes carries. One larger is refused. */
    @Test
    fun aLargeValueGoesBothWays() {
        val script = plugin()
        val out = gives(
            script,
            "const big='a'.repeat(${KvStore.MAX_VALUE});await kolahal.set('big',big);const same=await kolahal.get('big')===big;" +
                    "try{await kolahal.set('big',big+'a')}catch(e){return same+' '+e.message}",
        )
        assertEquals("true value too large (over 1024 KB)", out)
        assertEquals(KvStore.MAX_VALUE, store(script).get("big")?.length)
    }

    @Test
    fun aPageQueriesItsPluginsDatabase() {
        val script = plugin()
        run(script, "db.exec('CREATE TABLE t (id INTEGER PRIMARY KEY, word, n)') db.batch('INSERT INTO t (word, n) VALUES (?, ?)', { { 'one', 1 }, { 'two', 2.5 }, { 'three' } })")
        assertEquals(
            "[{\"word\":\"one\",\"n\":1},{\"word\":\"two\",\"n\":2.5},{\"word\":\"three\",\"n\":null}]",
            gives(script, "return JSON.stringify(await kolahal.query('SELECT word, n FROM t WHERE id < ? AND ? ORDER BY id',[9,true]))"),
        )
    }

    /** Each wrong statement says what is wrong, and changes nothing. */
    @Test
    fun aQueryOnlyReads() {
        val script = plugin()
        run(script, "db.exec('CREATE TABLE t (n)') db.exec('INSERT INTO t VALUES (1)')")
        val out = gives(
            script,
            "const said=[];for(const sql of ['SELECT * FROM nowhere','DELETE FROM t','INSERT INTO t VALUES (2) RETURNING n','DROP TABLE t'," +
                    "\"ATTACH 'a.db' AS a\",'SELECT ?','SELECT 9223372036854775807 AS n'])" +
                    "try{await kolahal.query(sql);said.push('it ran')}catch(e){said.push(e.message.split('\\n')[0])}return said.join('|')",
        )
        assertEquals(
            "no such table: nowhere|kolahal.query only reads|kolahal.query only reads|kolahal.query only reads|ATTACH can't be used here|The SQL has 1 ?, and got 0 values|" +
                    "n has a number too large for JavaScript",
            out,
        )
        assertEquals("1", run(script, "return tostring(db.query('SELECT count(*) AS n FROM t')[1].n)"))
    }

    /** A plugin that has stored nothing has an empty store and an empty database, and a page makes no file by reading. */
    @Test
    fun nothingStoredYetIsNothing() {
        val script = plugin()
        assertEquals("null 1 no such table: t", gives(script, "const a=await kolahal.get('a'),b=await kolahal.query('SELECT 1 AS n');try{await kolahal.query('SELECT * FROM t')}catch(e){return a+' '+b[0].n+' '+e.message}"))
        assertFalse(PluginDb.file(compose.activity, script.id).exists())
    }

    /** A run in the middle of a transaction keeps no page waiting, and the page doesn't keep the run from its end. */
    @Test
    fun aPageReadsWhileARunWrites() {
        val script = plugin()
        val writes = RunDb(compose.activity, script.id, exists = { true }, remaining = { 20_000 })
        try {
            writes.exec("CREATE TABLE t (n)", emptyList(), pad = false)
            writes.begin()
            writes.exec("INSERT INTO t VALUES (1)", emptyList(), pad = false)
            assertEquals("0", gives(script, "return (await kolahal.query('SELECT count(*) AS n FROM t'))[0].n"))
            writes.commit()
            assertEquals(1L, writes.query("SELECT count(*) AS n FROM t", emptyList(), pad = false).single()["n"])
        } finally {
            writes.close()
        }
    }

    /** What the plugin's setup made is there as `data`, whether the plugin has a database of its own or not, and only to read. */
    @Test
    fun aPageQueriesItsPluginsData() {
        val script = plugin()
        fillData(script, PluginDataFiles.database(compose.activity, script.id), 2)
        val query = "const n=(await kolahal.query('SELECT count(*) AS n FROM data.words'))[0].n;let why;try{await kolahal.query('DELETE FROM data.words')}catch(e){why=e.message.split('\\n')[0]}return n+' '+why"
        assertEquals("2 data can only be changed in a setup", gives(script, query))
        assertFalse(PluginDb.file(compose.activity, script.id).exists())

        val own = RunDb(compose.activity, script.id, { true }, { 20_000 }, RunData(PluginDataFiles.database(compose.activity, script.id), writes = false))
        try {
            own.exec("CREATE TABLE mine (id)", emptyList(), pad = false)
            own.exec("INSERT INTO mine VALUES (1)", emptyList(), pad = false)
            assertEquals("1", gives(script, "return (await kolahal.query('SELECT count(*) AS n FROM mine JOIN data.words w ON w.id = mine.id'))[0].n"))
            // In the middle of a change, a page reads what was before.
            own.begin()
            own.exec("INSERT INTO mine VALUES (2)", emptyList(), pad = false)
            assertEquals("1", gives(script, "return (await kolahal.query('SELECT count(*) AS n FROM mine'))[0].n"))
            own.commit()
        } finally {
            own.close()
        }
    }

    /** While a setup makes the next `data`, a page has the one in use. */
    @Test
    fun aPageReadsTheOldDataDuringASetup() {
        val script = plugin()
        fillData(script, PluginDataFiles.database(compose.activity, script.id), 2)
        val setup = RunDb(compose.activity, script.id, { true }, { 60_000 }, RunData(PluginDataFiles.building(compose.activity, script.id), writes = true))
        try {
            setup.exec("CREATE TABLE data.words (id)", emptyList(), pad = false)
            setup.begin()
            setup.exec("INSERT INTO data.words VALUES (1)", emptyList(), pad = false)
            assertEquals("2", gives(script, "return (await kolahal.query('SELECT count(*) AS n FROM data.words'))[0].n"))
            setup.commit()
        } finally {
            setup.close()
        }
    }

    /** Makes `data` at [file] as a setup of [script] would, with [words] rows. */
    private fun fillData(script: Script, file: File, words: Int) {
        val setup = RunDb(compose.activity, script.id, { true }, { 20_000 }, RunData(file, writes = true))
        try {
            setup.exec("CREATE TABLE data.words (id INTEGER PRIMARY KEY)", emptyList(), pad = false)
            repeat(words) { setup.exec("INSERT INTO data.words VALUES (?)", listOf(it + 1L), pad = false) }
        } finally {
            setup.close()
        }
        // As a setup leaves it.
        file.setReadOnly()
    }

    @Test
    fun aLongQueryIsStopped() {
        val script = plugin()
        assertEquals(
            "The statement took too long 1",
            gives(
                script,
                "try{await kolahal.query('WITH RECURSIVE c(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM c) SELECT count(*) AS n FROM c')}" +
                        "catch(e){return e.message+' '+(await kolahal.query('SELECT 1 AS n'))[0].n}",
            ),
        )
        assertEquals(WebArea.State.SHOWN, state())
    }

    /** Reading and saving don't wait for a query of the same page. */
    @Test
    fun aSlowQueryKeepsNothingElseWaiting() {
        val script = plugin()
        assertEquals(
            "b first",
            gives(
                script,
                "const slow=kolahal.query('$SLOW').catch(()=>'query');await kolahal.set('a','b');const a=await kolahal.get('a');" +
                        "return a+' '+(await Promise.race([slow,kolahal.get('a').then(()=>'first')]))",
            ),
        )
    }

    /**
     * SQLite can't be stopped within one call of a function. The page hears that it took too long, its process is ended, and
     * its card says that it stopped. The page beside it loads again, and the database is free.
     */
    @Test
    fun aQueryThatNothingStopsEndsItsProcess() {
        val script = plugin()
        run(script, "db.exec('CREATE TABLE t (n)')")
        showCards(mapOf(
            PLUGIN to web("<script>document.body.style.height='100px';addEventListener('click',()=>{document.body.style.height='101px';if(kolahal.data)" +
                    "kolahal.query(\"$ENDLESS\").catch(e=>kolahal.set('out',e.message))})</script>").copy(data = "true"),
            OTHER to PAGE,
        ))
        tapUntilTaller(OTHER, 1)
        val first = process()
        tapUntilTaller(PLUGIN, 0)
        compose.waitFor("the page never stopped", 20_000) { stateOf(PLUGIN) == WebArea.State.STOPPED }
        assertEquals("The statement took too long", store(script).get("out"))
        waitForReload(OTHER)
        assertNotEquals("the query goes on", first, process())
        assertEquals("it loads again by itself", WebArea.State.STOPPED, stateOf(PLUGIN))
        PluginDb.clear(compose.activity, script.id)
    }

    /** Its page is gone before anybody knows how long the query takes: the process still ends for it. */
    @Test
    fun aQueryThatNothingStopsEndsAfterItsPage() {
        plugin()
        showCards(mapOf(
            OTHER to PAGE,
            PLUGIN to web("<script>document.body.style.height='100px';addEventListener('click',()=>{document.body.style.height='101px';kolahal.query(\"$ENDLESS\")})</script>"),
        ))
        tapUntilTaller(OTHER, 0)
        val first = process()
        tapUntilTaller(PLUGIN, 1)
        // A page that is gone before home lets its query begin has none.
        compose.waitFor("no query began", 20_000) { WebHold.busy }
        compose.runOnUiThread { cards = cards - PLUGIN }
        compose.waitFor("the query goes on", 20_000) { process() != first }
        waitForReload(OTHER)
    }

    /** A run that the page asks for right after it saved finds what it saved, also with a query of the page's under way. */
    @Test
    fun aRunComesAfterWhatWasSavedBeforeIt() {
        val script = plugin()
        val found = mutableListOf<String?>()
        tapped = { found += store(script).get("answer") }
        show(
            "<button style=\"width:100%;height:300px\" onclick=\"kolahal.query('$SLOW').catch(()=>0);for(let i=0;i<20;i++)kolahal.set('answer','a'.repeat(1e5));" +
                    "kolahal.set('answer','b');kolahal.run('next')\">Next</button>",
        )
        waitForHeight(300)
        assertTrue("the page takes no taps", eventually(10_000) {
            touch()
            eventually(1_000) { compose.runOnUiThread { taps.isNotEmpty() } }
        })
        assertEquals("b", compose.runOnUiThread { found.first() })
    }

    /** Switched off while its page is open: the page hears so, and nothing is saved. */
    @Test
    fun aPluginThatIsOffHasNoData() {
        val script = plugin()
        scripts.setEnabled(script.id, false)
        assertFalse(scripts.isOn(script.id))
        show(
            "<script>document.body.style.height='300px';(async()=>{const said=[];" +
                    "for(const f of [()=>kolahal.get('a'),()=>kolahal.set('a','b'),()=>kolahal.query('SELECT 1')])try{await f()}catch(e){said.push(e.message)}" +
                    "document.body.style.height=said.filter(s=>s==='This plugin is off').length+400+'px'})()</script>",
        )
        waitForHeight(403)
        assertEquals(emptyMap<String, String>(), store(script).all())
    }

    /** What the plugin keeps was cleared, and put back: the open page loads again each time, and saves nothing of before. */
    @Test
    fun aPageLoadsAgainOnceItsDataIsCleared() {
        val script = plugin()
        store(script).set("n", "7")
        show("<script>(async()=>{document.body.style.height=(300+Number(await kolahal.get('n')))+'px'})()</script>")
        waitForHeight(307)
        val before = compose.runOnUiThread { area }
        val kept = PluginData.clear(compose.activity, script)
        waitForHeight(300)
        assertNotEquals(before, compose.runOnUiThread { area })
        PluginData.restore(compose.activity, script, kept)
        waitForHeight(307)
    }

    /** One that was away meanwhile saves nothing as it comes back, before its card makes another. */
    @Test
    fun aPageAwayDoesntSaveOverClearedData() {
        val script = plugin()
        store(script).set("n", "7")
        // What it has from before is what it saves: the page made after it has nothing.
        show(
            "<script>let n;kolahal.get('n').then(v=>{n=v;document.body.style.height='300px'});" +
                    "document.addEventListener('visibilitychange',()=>{if(!document.hidden)kolahal.set('n',n)})</script>",
        )
        waitForHeight(300)
        goAway()
        PluginData.clear(compose.activity, script)
        comeBack()
        waitForReturn(300)
        stays("the page from before saved") { store(script).get("n") == null }
    }

    /** Past its saves for a minute a page hears so, and goes on. Reading still works. */
    @Test
    fun aPageThatSavesWithoutEndIsRefused() {
        val script = plugin()
        show(
            "<script>document.body.style.height='300px';(async()=>{let n=0;try{for(;n<500;n++){await kolahal.set('n',n);await new Promise(y=>setTimeout(y,15))}}" +
                    "catch(e){if(e.message.startsWith('Over ')&&await kolahal.get('n')===String(n-1))document.body.style.height=(400+n)+'px'}})()</script>",
        )
        waitForHeight(400 + WebLimits.MAX_SAVES, 40_000)
        assertEquals("${WebLimits.MAX_SAVES - 1}", store(script).get("n"))
        assertEquals(WebArea.State.SHOWN, state())
    }

    /** All at once, more than may wait: each has an answer, and the page isn't stopped. */
    @Test
    fun manyCallsAtOnceAreEachAnswered() {
        val script = plugin()
        val out = gives(
            script,
            "const all=await Promise.allSettled(Array.from({length:300},()=>kolahal.get('a')));await new Promise(y=>setTimeout(y,1500));" +
                    "return all.length+' '+all.filter(a=>a.status==='fulfilled').length",
        )
        assertEquals("300 ${WebLimits.MAX_WAITING}", out)
        assertEquals(WebArea.State.SHOWN, state())
    }

    /** Whatever a page says, it gets its own plugin's data: there is no way to name another. */
    @Test
    fun anotherPluginsDataIsOutOfReach() {
        val script = plugin()
        val other = plugin(OTHER)
        store(other).set("secret", "theirs")
        run(other, "db.exec('CREATE TABLE theirs (n)')")
        val out = gives(
            script,
            "const a=[await kolahal.get('secret'),await kolahal.get('script:${other.id}/secret')];" +
                    "for(const sql of ['SELECT * FROM theirs',\"SELECT * FROM 'plugins/${other.id}.db'.theirs\"])try{a.push(await kolahal.query(sql))}catch(e){a.push('refused')}return a.join('|')",
        )
        assertEquals("||refused|refused", out)
        assertEquals(mapOf("secret" to "theirs"), store(other).all())
    }

    /** The plugin is deleted while its page is there: the page hears so, and the next plugin with its id finds nothing of it. */
    @Test
    fun aDeletedPluginHasNoData() {
        val script = plugin()
        show(
            "<script>document.body.style.height='300px';kolahal.ondata=async()=>{const said=[];" +
                    "for(const f of [()=>kolahal.get('a'),()=>kolahal.set('a','b'),()=>kolahal.query('SELECT 1')])try{await f()}catch(e){said.push(e.message)}" +
                    "document.body.style.height=said.filter(s=>s==='This plugin was deleted').length+400+'px'};kolahal.get('a')</script>",
        )
        waitForHeight(300)
        // The page has asked once: its plugin is known.
        Thread.sleep(1_000)
        scripts.delete(script.id)
        compose.runOnUiThread { spec = spec.copy(data = "1") }
        waitForHeight(403)
        assertEquals(emptyMap<String, String>(), store(script).all())
    }

    /** Deleted, and another plugin has its name: a page left from before gets nothing of that one's data, also when it asks for the first time. */
    @Test
    fun anotherPluginOfTheSameNameIsNotItsOwn() {
        val before = plugin()
        scripts.delete(before.id)
        val now = plugin()
        store(now).set("a", "theirs")
        pluginId = before.id
        show(
            "<script>(async()=>{const said=[];for(const f of [()=>kolahal.get('a'),()=>kolahal.set('a','b'),()=>kolahal.query('SELECT 1')])" +
                    "try{await f()}catch(e){said.push(e.message)}" +
                    "document.body.style.height=said.filter(s=>s==='This plugin was deleted').length+400+'px'})()</script>",
        )
        waitForHeight(403)
        assertEquals(mapOf("a" to "theirs"), store(now).all())
    }

    /** What a page saves as it goes off the screen is saved, and its promise is kept as it comes back. */
    @Test
    fun whatItAsksAsItGoesIsAnsweredAsItComesBack() {
        val script = plugin()
        show(
            "<script>document.body.style.height='300px';document.addEventListener('visibilitychange',()=>{if(document.hidden)" +
                    "kolahal.set('left','yes').then(()=>kolahal.get('left')).then(v=>{document.body.style.height=v==='yes'?'301px':'302px'})})</script>",
        )
        waitForHeight(300)
        goAway()
        assertTrue("it was never saved", eventually { store(script).get("left") == "yes" })
        comeBack()
        waitForReturn(301)
    }

    // ---- what it speaks ------------------------------------------------------------------------

    private val aloud = WebVoice.aloud

    /** The texts that [voice] speaks now. */
    private val speaking = AtomicInteger()

    /** In place of the phone's voice: a text goes on until it is stopped, or with [ends] it is over at once. It has none for `xx`. */
    private fun voice(ends: Boolean = false) {
        WebVoice.aloud = { _, ask, turn ->
            if (ask.language == "xx") throw Speech.Failed(Speech.Problem.NO_VOICE)
            speaking.incrementAndGet()
            while (!ends && !turn.over) Thread.sleep(20)
            speaking.decrementAndGet()
            !turn.over
        }
    }

    /** Taps the page until it speaks. */
    private fun tapUntilItSpeaks() = assertTrue("the page never spoke", eventually(10_000) {
        touch()
        eventually(500) { speaking.get() == 1 }
    })

    private fun waitForSilence() = assertTrue("it speaks on", eventually { speaking.get() == 0 })

    /** A page that asks to speak as it loads, which makes it 301 dp tall once that was refused, and runs [click] at a tap. */
    private fun speaks(click: String) = "<script>const h=n=>document.body.style.height=n+'px';h(300);" +
            "kolahal.speak('early').catch(e=>h(e.message==='A page speaks only after a touch in its card'?301:309));" +
            "addEventListener('click',async()=>{$click})</script>"

    @Test
    fun aPageSpeaksOnceItWasTouched() {
        plugin()
        voice(ends = true)
        show(speaks("const all=await kolahal.speak('Hi','en'),why=await kolahal.speak('Hi','xx').catch(e=>e.message.split('\\n')[0]);h(all===true&&why==='This phone has no offline voice for xx'?302:303)"))
        waitForHeight(301)
        assertTrue("the page never spoke", eventually(10_000) {
            touch()
            eventually(1_000) { height() == 302 }
        })
    }

    @Test
    fun aNewerTextAndHushStopAText() {
        plugin()
        voice()
        show(speaks("const one=kolahal.speak('one'),two=kolahal.speak('two');const first=await one;kolahal.hush();h(first===false&&await two===false?302:303)"))
        waitForHeight(301)
        assertTrue("its promises never ended as they should", eventually(10_000) {
            touch()
            eventually(1_000) { height() == 302 }
        })
        waitForSilence()
    }

    /** Another app in front: the text stops at once, and the page hears so as it comes back. */
    @Test
    fun aPageThatGoesAwayIsSilent() {
        plugin()
        voice()
        show(speaks("if(await kolahal.speak('long')===false)h(302)"))
        waitForHeight(301)
        tapUntilItSpeaks()
        goAway()
        waitForSilence()
        comeBack()
        waitForReturn(302)
        assertEquals(0, speaking.get())
    }

    @Test
    fun aPageScrolledAwayIsSilent() {
        plugin()
        voice()
        showInList(speaks("kolahal.speak('long')"))
        waitForHeight(301)
        tapUntilItSpeaks()
        compose.runOnUiThread { list.requestScrollToItem(30) }
        compose.waitForIdle()
        waitForSilence()
    }

    /** What it spoke stops, and the touch from before counts no more. */
    @Test
    fun aPageThatLoadsItselfAgainIsSilentUntilATouch() {
        plugin()
        voice()
        show(speaks("h(305);kolahal.speak('long');setTimeout(()=>location.reload(),2000)"))
        waitForHeight(301)
        tapUntilItSpeaks()
        waitForHeight(305)
        waitForHeight(301)
        waitForSilence()
    }

    // ---- in a page that scrolls ----------------------------------------------------------------

    private val list = LazyListState()

    /** [html] in a card at the top of a page that scrolls on under it, as a plugin's page does. */
    private fun showInList(html: String) {
        spec = WidgetSpec.Web(WidgetBase(), "words", html = "<style>body{padding:0}</style><body>$html")
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    LazyColumn(Modifier.fillMaxSize(), list) {
                        item {
                            area = rememberWebArea(spec, plugin) { taps += it }
                            CompositionLocalProvider(LocalOnPage provides true, LocalWebArea provides area) {
                                WidgetCard(title = "", height = area.heightDp.dp, spec = spec, note = null, description = "words")
                            }
                        }
                        items(40) { Box(Modifier.fillMaxWidth().height(100.dp)) }
                    }
                }
            }
        }
    }

    private fun offset() = compose.runOnUiThread { list.firstVisibleItemIndex * 100_000 + list.firstVisibleItemScrollOffset }

    /** A drag up from [y] dp down the card. The page has time to say what is under the finger, as a slow finger gives it. */
    private fun dragUp(y: Int) {
        val card = compose.onNode(hasTestTag(WEB_TAG), useUnmergedTree = true)
        card.performTouchInput { down(Offset(center.x, y.dp.toPx())) }
        Thread.sleep(700)
        repeat(10) { card.performTouchInput { moveBy(Offset(0f, -12.dp.toPx())) } }
        card.performTouchInput { up() }
        compose.waitForIdle()
    }

    /** Waits until the page is drawn at its height and takes touches: until a tap on it makes it 1,401 dp tall ([TAPPED]). */
    private fun waitForTouches() {
        waitForHeight(1_100)
        assertTrue("the page takes no taps", eventually(10_000) {
            touch(Offset(60f, 60f))
            eventually(500) { height() == 1_101 }
        })
    }

    /** In a card taller than the window a graph keeps the drags on it, which come from a finger, and the rest of the page scrolls. */
    @Test
    fun aTallCardKeepsTheDragsOfItsGraph() {
        showInList(
            "$TAPPED<div id=g style='position:absolute;top:100px;height:240px;width:100%;touch-action:none'></div>" +
                    "<script>let n=0;g.onpointermove=e=>{if(e.pointerType==='touch'&&++n===5)document.body.style.height='1102px'}</script>"
        )
        waitForTouches()
        dragUp(300)
        assertEquals("the graph's drag scrolled the page", 0, offset())
        waitForHeight(1_102)
        dragUp(560)
        assertTrue("the rest of the page doesn't scroll", offset() > 0)
    }

    /**
     * Two fingers on a graph that takes every drag are both the page's, also when they come at once, before the card
     * knows whose the drag is: they can zoom it, and the page around it doesn't scroll. The one that stays goes on alone.
     */
    @Test
    fun aGraphThatTakesEveryDragGetsTwoFingers() {
        showInList(
            "$TAPPED<div id=g style='position:absolute;top:100px;height:240px;width:100%;touch-action:none'></div><script>" +
                    "const on=new Map();let start=0,alone=0;const apart=()=>{const[a,b]=[...on.values()];return Math.hypot(a.x-b.x,a.y-b.y)};" +
                    "g.onpointerdown=e=>{on.set(e.pointerId,e);if(on.size===2)start=apart()};" +
                    "g.onpointermove=e=>{if(!on.has(e.pointerId))return;on.set(e.pointerId,e);" +
                    "if(on.size===2&&apart()>start*2)document.body.style.height='1102px';" +
                    "if(on.size===1&&start&&++alone===3)document.body.style.height='1103px'};" +
                    "g.onpointerup=g.onpointercancel=e=>on.delete(e.pointerId)</script>"
        )
        waitForTouches()
        val card = compose.onNode(hasTestTag(WEB_TAG), useUnmergedTree = true)
        card.performTouchInput {
            down(0, Offset(center.x, 200.dp.toPx()))
            down(1, Offset(center.x, 240.dp.toPx()))
        }
        repeat(12) {
            Thread.sleep(60)
            card.performTouchInput {
                updatePointerBy(0, Offset(0f, -5.dp.toPx()))
                updatePointerBy(1, Offset(0f, 7.dp.toPx()))
                move()
            }
        }
        waitForHeight(1_102)
        card.performTouchInput { up(0) }
        repeat(6) {
            Thread.sleep(30)
            card.performTouchInput { moveBy(1, Offset(0f, -8.dp.toPx())) }
        }
        waitForHeight(1_103)
        card.performTouchInput { up(1) }
        compose.waitForIdle()
        assertEquals("the page scrolled", 0, offset())
    }

    /** Where the page leaves drags to Kolahal, a second finger isn't handed over. */
    @Test
    fun aSecondFingerElsewhereIsNotThePages() {
        showInList("$TAPPED<script>addEventListener('pointerdown',e=>{if(!e.isPrimary)document.body.style.height='1102px'})</script>")
        waitForTouches()
        val card = compose.onNode(hasTestTag(WEB_TAG), useUnmergedTree = true)
        card.performTouchInput { down(0, Offset(center.x, 200.dp.toPx())) }
        Thread.sleep(500)
        card.performTouchInput { down(1, Offset(center.x, 260.dp.toPx())) }
        card.performTouchInput { moveBy(1, Offset(0f, 2.dp.toPx())) }
        card.performTouchInput { up(1) }
        card.performTouchInput { up(0) }
        assertFalse("the page got the second finger", eventually(1_500) { height() == 1_102 })
    }

    /** One that asks for every drag gets none up and down: the person can always scroll past, and the page's own drag is cancelled. */
    @Test
    fun aTallCardThatAsksForEveryDragScrolls() {
        showInList("<style>html{touch-action:none}</style>$TAPPED<script>addEventListener('pointercancel',()=>{document.body.style.height='1102px'})</script>")
        waitForTouches()
        dragUp(400)
        assertTrue("the page can't be scrolled", offset() > 0)
        waitForHeight(1_102)
    }

    /**
     * Scrolled off the screen, the page is hidden to its own code and draws no frames. It says so by its height as it
     * comes back, 303 for both, and its picture is there at once.
     */
    @Test
    fun aPageScrolledAwayRests() {
        showInList(
            "<style>html{background:#f00}</style><script>document.body.style.height='300px';let n=0,at=-1;const f=()=>{n++;requestAnimationFrame(f)};f();" +
                    "document.addEventListener('visibilitychange',()=>{if(document.visibilityState==='hidden')at=n;" +
                    "else if(at>=0)document.body.style.height=300+1+(n-at<=2?2:0)+'px'})</script>"
        )
        waitForHeight(300)
        fun red(): Boolean {
            val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            val at = compose.runOnUiThread { area.cardTop }
            return Color.red(shot.getPixel(shot.width / 2, at.toInt() + 200)) > 200
        }
        // Compose's own wait: the loading cover fades out only as its clock goes on.
        compose.waitFor("the page never was red", 10_000) { red() }
        compose.runOnUiThread { list.requestScrollToItem(30) }
        compose.waitForIdle()
        Thread.sleep(2_000)
        compose.runOnUiThread { list.requestScrollToItem(0) }
        compose.waitForIdle()
        assertTrue("its picture isn't there at once", red())
        assertEquals("it loaded again", WebArea.State.SHOWN, state())
        waitForHeight(303)
    }

    // ---- a page that misbehaves ----------------------------------------------------------------

    private fun waitForStop(ms: Long) = compose.waitFor("the page never stopped", ms) {
        compose.onAllNodes(hasTestTag(WEB_AGAIN_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** The renderer runs out of memory and dies: the card says so, home goes on, and Load again starts the page again. */
    @Test
    fun aCrashedRendererIsACardThatSaysSo() {
        show("<script>document.body.style.height='300px';if(kolahal.data)setTimeout(()=>{const a=[];for(;;)a.push(new Array(1e6).fill(Math.random()))},1000)</script>", data = "true")
        waitForHeight(300)
        waitForStop(60_000)
        compose.runOnUiThread { spec = spec.copy(data = null) }
        compose.onNode(hasTestTag(WEB_AGAIN_TAG), useUnmergedTree = true).performClick()
        compose.waitFor("it never loaded again", 20_000) { state() == WebArea.State.SHOWN }
    }

    @Test
    fun aPageThatHangsIsStopped() {
        show("<script>document.body.style.height='300px';setTimeout(()=>{for(;;);},1000)</script>")
        waitForHeight(300)
        waitForStop(30_000)
    }

    /**
     * A text of hundreds of MB in the console takes the whole process along, before any code of Kolahal's sees it. The
     * card says so and waits, home goes on, and it is no crash of Kolahal's.
     */
    @Test
    fun aPageThatEndsItsProcessIsACardThatSaysSo() {
        CrashReports.announce(compose.activity)
        val before = CrashReports.list(compose.activity).size
        show("<script>document.body.style.height='300px';setInterval(()=>console.error('x'.repeat(400e6)),1000)</script>")
        waitForStop(60_000)
        assertFalse("its process goes on", eventually(5_000) { running() })
        assertEquals("it never loads again by itself", WebArea.State.STOPPED, state())
        CrashReports.announce(compose.activity)
        assertEquals(before, CrashReports.list(compose.activity).size)
        val lines = LogRepository.get(compose.activity).recent(50, afterId = logLines.start)
        assertTrue("$lines", lines.none { "stopped unexpectedly" in it.text })
    }

    /** A page that never says how tall it is never shows: the card gives up. Another plugin's page beside it stays as it was. */
    @Test
    fun aPageThatNeverShowsIsStopped() {
        showCards(mapOf(OTHER to PAGE, PLUGIN to web("<script>JSON.stringify=()=>''</script>")))
        tapUntilTaller(OTHER, 0)
        val first = process()
        waitForStop(30_000)
        assertEquals(WebArea.State.STOPPED, stateOf(PLUGIN))
        stays("the other page went along") { stateOf(OTHER) == WebArea.State.SHOWN && heightOf(OTHER) == 101 && process() == first }
    }

    /** Its plugin was deleted, say. The card says so at once, and another plugin's page beside it stays as it was. */
    @Test
    fun aPageWithoutItsFileIsStoppedAtOnce() {
        showCards(mapOf(OTHER to PAGE))
        tapUntilTaller(OTHER, 0)
        val first = process()
        compose.runOnUiThread { cards = cards + (PLUGIN to WidgetSpec.Web(WidgetBase(), "words", file = "gone.html")) }
        // Much sooner than a page that never says its height.
        waitForStop(10_000)
        assertEquals(WebArea.State.STOPPED, stateOf(PLUGIN))
        stays("the other page went along") { stateOf(OTHER) == WebArea.State.SHOWN && heightOf(OTHER) == 101 && process() == first }
    }

    /** Its card left the screen, and it hangs the renderer that both have. The page in front did nothing: it loads again by itself. */
    @Test
    fun aBusyPageThatWasLeftStopsNoOther() {
        showCards(mapOf(PLUGIN to web("<script>document.body.style.height='100px';document.addEventListener('visibilitychange',()=>{if(document.hidden)for(;;);})</script>"), OTHER to PAGE))
        tapUntilTaller(OTHER, 1)
        fun surfaces(of: View): List<SurfaceView> = if (of is SurfaceView) listOf(of) else (of as? ViewGroup)?.children?.flatMap(::surfaces)?.toList().orEmpty()
        val surface = compose.runOnUiThread { surfaces(compose.activity.window.decorView).first() }
        compose.runOnUiThread { surface.visibility = View.INVISIBLE }
        waitForReload(OTHER)
        assertEquals("the busy page was kept", WebArea.State.LOADING, stateOf(PLUGIN))
        compose.runOnUiThread { surface.visibility = View.VISIBLE }
        waitForReload(PLUGIN)
    }

    /** Both are on the screen, and one hangs after a tap. It alone says that it stopped. */
    @Test
    fun aBusyPageStopsAloneBesideAnother() {
        showCards(mapOf(
            PLUGIN to web("<script>let on=0;document.body.style.height='100px';kolahal.ondata=()=>{on=1;document.body.style.height='102px'};" +
                    "addEventListener('click',()=>{if(on)for(;;);document.body.style.height='101px'})</script>"),
            OTHER to PAGE,
        ))
        tapUntilTaller(PLUGIN, 0)
        tapUntilTaller(OTHER, 1)
        compose.runOnUiThread { areas.getValue(PLUGIN).give("true") }
        compose.waitFor("the data never came") { heightOf(PLUGIN) == 102 }
        tap(0)
        waitForReload(OTHER)
        assertEquals(WebArea.State.STOPPED, stateOf(PLUGIN))
    }

    /** The `:web` process, or null when it isn't there. */
    private fun process(): Int? = compose.activity.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
        .firstOrNull { it.processName.endsWith(":web") }?.pid

    private fun running() = process() != null

    /** A card that comes soon after another finds its process, with none of the page before in it. With no card it ends soon. */
    @Test
    fun theNextPageFindsTheProcess() {
        fun page(height: Int) = WidgetSpec.Web(WidgetBase(), "words", html = "<style>body{padding:0}</style><body><script>document.body.style.height='${height}px'</script>")
        var there by mutableStateOf(true)
        spec = page(300)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    if (there) {
                        area = rememberWebArea(spec, plugin) { taps += it }
                        CompositionLocalProvider(LocalOnPage provides true, LocalWebArea provides area) {
                            Box(Modifier.width(360.dp)) {
                                WidgetCard(title = "", height = area.heightDp.dp, spec = spec, note = null, description = "words")
                            }
                        }
                    }
                }
            }
        }
        waitForHeight(300)
        val first = process()
        compose.runOnUiThread { there = false }
        compose.waitForIdle()
        // Longer than the page's renderer has to end.
        Thread.sleep(500)
        assertEquals("its process ended with it", first, process())
        compose.runOnUiThread {
            spec = page(400)
            there = true
        }
        waitForHeight(400)
        assertEquals("another process has the next page", first, process())
        // The time after the first page is over, and the second has its process still.
        Thread.sleep(3_500)
        assertEquals(WebArea.State.SHOWN, state())
        assertEquals(first, process())
        compose.runOnUiThread { there = false }
        compose.waitForIdle()
        assertTrue("its process goes on", eventually(5_000) { !running() })
    }

    /** One that is stopped takes its process along at once, also right after a page that was well. */
    @Test
    fun aStoppedPageLeavesNoProcess() {
        show("<script>document.body.style.height='300px'</script>")
        waitForHeight(300)
        compose.runOnUiThread { spec = WidgetSpec.Web(WidgetBase(), "words", html = "<script>setInterval(()=>{for(let i=0;i<50;i++)kolahal.run('a')},10)</script>") }
        waitForStop(20_000)
        assertTrue("its process goes on", eventually(1_500) { !running() })
    }

    @Test
    fun aPageThatFloodsIsStopped() {
        show("<script>document.body.style.height='300px';setTimeout(()=>setInterval(()=>{for(let i=0;i<50;i++)kolahal.run('a')},10),500)</script>")
        waitForStop(20_000)
    }

    /** `height: 110vh` would grow for ever. */
    @Test
    fun aPageThatGrowsWithItsRoomComesToRest() {
        show("<div style=\"height:110vh\"></div>")
        compose.waitFor("the page never came", 20_000) { state() == WebArea.State.SHOWN }
        Thread.sleep(5_000)
        val rest = height()
        assertTrue("$rest", rest <= WebGate.MAX_HEIGHT)
        Thread.sleep(2_000)
        assertEquals(rest, height())
    }

    @Test
    fun itsErrorIsInTheLogOnce() {
        show("<script>document.body.style.height='300px'</script><script>nope()</script><script>nope2()</script>")
        waitForHeight(300)
        fun lines() = LogRepository.get(compose.activity).recent(50, afterId = logLines.start).filter { PLUGIN in it.text }
        compose.waitFor("the error never came") { lines().isNotEmpty() }
        Thread.sleep(1_000)
        assertEquals(1, lines().size)
        assertTrue(lines().single().text, "nope is not defined" in lines().single().text)
    }

    // ---- away and back -------------------------------------------------------------------------

    private val areas = HashMap<String, WebArea>()

    /** The cards on the screen, one under the other, as in split screen, by their plugin. */
    private var cards by mutableStateOf(emptyMap<String, WidgetSpec.Web>())

    private fun showCards(all: Map<String, WidgetSpec.Web>) {
        cards = all
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Column(Modifier.width(360.dp)) {
                        for ((name, each) in cards) {
                            val own = rememberWebArea(each, name) { taps += it }
                            SideEffect { areas[name] = own }
                            CompositionLocalProvider(LocalOnPage provides true, LocalWebArea provides own) {
                                WidgetCard(title = "", height = own.heightDp.dp, spec = each, note = null, description = "words")
                            }
                        }
                    }
                }
            }
        }
    }

    /** A card of each of [plugins] at once with [PAGE], each tapped. */
    private fun showEach(plugins: List<String>) {
        showCards(plugins.associateWith { PAGE })
        compose.waitFor("not every page came", 30_000) { plugins.all { heightOf(it) == 100 && stateOf(it) == WebArea.State.SHOWN } }
        for ((i, name) in plugins.withIndex()) tapUntilTaller(name, i)
    }

    private fun tap(card: Int) =
        compose.onAllNodes(hasTestTag(WEB_TAG), useUnmergedTree = true)[card].performTouchInput { click(Offset(60f, 60f)) }

    /** Waits for the page of [plugin], the [card]th, and taps it until it is 101 dp tall. */
    private fun tapUntilTaller(plugin: String, card: Int) {
        compose.waitFor("$plugin never came", 30_000) { heightOf(plugin) == 100 && stateOf(plugin) == WebArea.State.SHOWN }
        assertTrue("$plugin takes no taps", eventually(10_000) {
            tap(card)
            eventually(500) { heightOf(plugin) == 101 }
        })
    }

    /** Waits until the page of [plugin] shows as it was before any tap. Its card never says that it stopped. */
    private fun waitForReload(plugin: String) = compose.waitFor("$plugin never loaded again", 30_000) {
        assertNotEquals("$plugin says that it stopped", WebArea.State.STOPPED, stateOf(plugin))
        stateOf(plugin) == WebArea.State.SHOWN && heightOf(plugin) == 100
    }

    private fun heightOf(plugin: String) = compose.runOnUiThread { areas.getValue(plugin).heightDp }
    private fun stateOf(plugin: String) = compose.runOnUiThread { areas.getValue(plugin).state }
    private fun level() = compose.runOnUiThread { WebHold.level }

    /** Another app comes in front, for long enough that the pages count as away. */
    private fun goAway() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        // The time until then, and the process's own after a page that was closed.
        assertTrue("its process is still held as one in front", eventually(15_000) { level() == WebHold.Level.AWAY })
    }

    private fun comeBack() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    /** Waits until the page shows again, which it does without Load again. */
    private fun waitForReturn(dp: Int) = page("it never came back", 20_000) {
        assertNotEquals("the card says that the page stopped", WebArea.State.STOPPED, state())
        state() == WebArea.State.SHOWN && height() == dp
    }

    /** It keeps what its code has, and what the plugin gave it meanwhile comes once: the last of it. */
    @Test
    fun aPageAwayComesBackAsItWas() {
        show(
            "<script>let taps=0,given=0;document.body.style.height='300px';addEventListener('click',()=>{taps=10;document.body.style.height='301px'});" +
                    "kolahal.ondata=d=>{given++;document.body.style.height=(d.h+taps+given)+'px'}</script>",
            data = """{"h":200}""",
        )
        waitForHeight(300)
        assertTrue("the page takes no taps", eventually(10_000) {
            touch()
            eventually(500) { height() == 301 }
        })
        goAway()
        assertEquals(WebArea.State.SHOWN, state())
        for (h in listOf(400, 500)) compose.runOnUiThread {
            spec = spec.copy(data = """{"h":$h}""")
            // The card itself may be drawn only as it comes back.
            area.give(spec.data)
        }
        comeBack()
        // 500, 10 for the tap from before, and 1 for the one time it was given data.
        waitForReturn(511)
        stays("the data came again") { height() == 511 }
    }

    /** Each has its own state, and its own touches. */
    @Test
    fun twoPluginsPagesRunSideBySide() {
        showEach(listOf(PLUGIN, OTHER))
        stays("one stopped the other") { listOf(PLUGIN, OTHER).all { stateOf(it) == WebArea.State.SHOWN && heightOf(it) == 101 } }
        goAway()
        comeBack()
        compose.waitFor("they never came back", 20_000) { compose.runOnUiThread { areas.values.all { it.placed } } }
        for (name in listOf(PLUGIN, OTHER)) assertEquals("$name was loaded again", 101, heightOf(name))
    }

    /** Three pages stay while they are away. A fourth takes the place of the one away longest, which loads again. */
    @Test
    fun theFourthPageAwayIsClosed() {
        val all = listOf(PLUGIN, OTHER, "zz-web-3", "zz-web-4")
        showEach(all)
        goAway()
        val closed = all.filter { stateOf(it) == WebArea.State.LOADING }
        assertEquals("$closed", 1, closed.size)
        comeBack()
        compose.waitFor("it never loaded again", 20_000) { stateOf(closed.single()) == WebArea.State.SHOWN && heightOf(closed.single()) == 100 }
        for (name in all - closed.toSet()) assertEquals("$name was loaded again", 101, heightOf(name))
    }

    /** The time is over: the page closes, its process ends, and it loads again as its card comes back. */
    @Test
    fun aPageAwayTooLongIsClosed() {
        compose.runOnUiThread { WebHold.longestMs = 500 }
        show("<script>document.body.style.height='300px'</script>")
        waitForHeight(300)
        assertTrue(running())
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue("its process goes on", eventually(15_000) { !running() })
        assertEquals(WebArea.State.LOADING, state())
        comeBack()
        waitForReturn(300)
    }

    /** The phone slept: the time is over by the clock, and nothing ran to close the page. It isn't shown again as it was. */
    @Test
    fun aPageThatIsTooOldAsItComesBackLoadsAgain() {
        showEach(listOf(PLUGIN))
        goAway()
        assertEquals(WebArea.State.SHOWN, stateOf(PLUGIN))
        compose.runOnUiThread { WebHold.longestMs = 0 }
        comeBack()
        waitForReload(PLUGIN)
    }

    /** Android took the memory: nothing starts the process again until the card comes back, and then the page loads again. */
    @Test
    fun aProcessThatEndedWhileAwayStartsAgain() {
        showEach(listOf(PLUGIN))
        area = areas.getValue(PLUGIN)
        goAway()
        Process.killProcess(process()!!)
        assertTrue("home holds on to a process that ended", eventually { level() == WebHold.Level.NONE })
        stays("it started again for nothing") { !running() }
        comeBack()
        waitForReturn(100)
    }

    /** As it comes back, before home has heard of it. */
    @Test
    fun aProcessThatEndsAsTheCardComesBackStartsAgain() {
        showEach(listOf(PLUGIN))
        area = areas.getValue(PLUGIN)
        goAway()
        Process.killProcess(process()!!)
        comeBack()
        waitForReturn(100)
    }

    /** A page that is busy as it is hidden isn't kept. It loads again as its card comes back. */
    @Test
    fun aPageThatIsBusyAsItGoesIsClosed() {
        show("<script>document.body.style.height='300px';document.addEventListener('visibilitychange',()=>{if(document.hidden)for(;;);})</script>")
        waitForHeight(300)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue("it goes on", eventually(20_000) { state() == WebArea.State.LOADING })
        comeBack()
        waitForReturn(300)
    }

    /** Its sound stops as it goes, and plays on as it comes back: 302 says that it stopped in between. */
    @Test
    fun itsSoundStopsWhileItIsAway() {
        show(
            "<script>document.body.style.height='300px';let c,was=0;addEventListener('click',()=>{if(c)return;c=new AudioContext();" +
                    "c.onstatechange=()=>{if(c.state==='suspended')was=1;if(c.state==='running')document.body.style.height=was?'302px':'301px'}})</script>"
        )
        waitForHeight(300)
        assumeTrue("this phone plays no sound", eventually(10_000) {
            touch()
            eventually(1_000) { height() == 301 }
        })
        goAway()
        comeBack()
        waitForReturn(302)
    }

    // ---- before the first page -----------------------------------------------------------------

    /** The process starts with the plugin's run, and the card that comes finds it. */
    @Test
    fun aCardFindsTheProcessThatStartedForIt() {
        assertTrue("one from before is still there", eventually(15_000) { !running() })
        compose.runOnUiThread { WebHold.warm(compose.activity) }
        assertTrue("it never started", eventually { running() })
        val first = process()
        show("<script>document.body.style.height='300px'</script>")
        waitForHeight(300)
        assertEquals(first, process())
    }

    @Test
    fun itEndsWhenNoCardComes() {
        compose.runOnUiThread { WebHold.warm(compose.activity) }
        assertTrue("it never started", eventually { running() })
        assertTrue("it goes on", eventually(15_000) { !running() })
        assertEquals(WebHold.Level.NONE, level())
    }

    private companion object {
        const val PLUGIN = "zz-web"
        const val OTHER = "zz-web-other"

        /** A query without an end, which SQLite can stop. */
        const val SLOW = "WITH RECURSIVE c(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM c) SELECT count(*) AS n FROM c"

        /** A query of hours, all of it in one call of a function, which nothing stops. */
        const val ENDLESS = "SELECT instr(printf('%.100000000c','a'), printf('%.50000000c','a')||'b') AS n"

        private fun web(html: String) = WidgetSpec.Web(WidgetBase(), "words", html = "<style>body{padding:0}</style><body>$html")

        /** A page 100 dp tall, and 101 after a tap. */
        val PAGE = web("<script>document.body.style.height='100px';addEventListener('click',()=>{document.body.style.height='101px'})</script>")

        /** A page 1,400 dp tall, and 1,401 after a tap. */
        const val TAPPED = "<script>document.body.style.height='1100px';addEventListener('click',()=>{document.body.style.height='1101px'})</script>"
    }
}
