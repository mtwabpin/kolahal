// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.PluginPack
import java.io.ByteArrayInputStream

/**
 * The web cards of a plugin's page (`kind = "web"`), in the `:web` process. The page's code is a stranger's, so:
 * - The process has no internet. The manifest takes the permission from it (`<deny-permission>`), and Android then
 *   refuses it every internet socket and every DNS lookup, whatever asks for them: a request, a WebSocket, WebRTC, a
 *   prefetch. [offline] tries one before the first WebView is made. Android before 11 can't take it from one process
 *   alone, so web cards aren't shown there.
 * - The WebView answers each request itself: the page, the plugin's own web files, and nothing for anything else
 *   ([PageClient.shouldInterceptRequest]). [WebPage.HEADERS] keep the page to them.
 * - There is no JavaScript interface. The page has one message port, and what comes through it is checked ([WebSaid]) and
 *   counted ([WebGate]).
 * - The process has no clipboard ([com.mtwabpin.kolahal.LauncherApp.getSystemService]).
 * - Home draws the page's surface in its card, and hands the touches in it over ([WebProtocol]). A crash here takes a card
 *   along, not home. A page can bring one about at will: a text of hundreds of MB in its console is one before any code
 *   here sees it. So the process ends without a word ([com.mtwabpin.kolahal.CrashReports.install]).
 * The process starts with the first web card that shows and ends with the last ([onDestroy]), or a few seconds after it, as
 * home lets go of it: WebView never leaves the memory of a process it was in. A page's own process, the renderer, never
 * outlives the last page ([Page.close]).
 */
class WebCardService : Service() {
    private val main = Handler(Looper.getMainLooper())

    /** The open pages, by the binder of home's card. */
    private val pages = HashMap<IBinder, Page>()

    /** This phone can never show a page. */
    private var never = false

    private val messenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { msg -> if (Build.VERSION.SDK_INT >= 30) heard(msg); true })
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 30) pages.values.toList().forEach { it.close() }
        super.onDestroy()
        // Nothing else runs in this process.
        Process.killProcess(Process.myPid())
    }

    @RequiresApi(30)
    private fun heard(msg: Message) {
        val home = msg.replyTo ?: return
        val data = msg.data
        val page = pages[home.binder]
        when (msg.what) {
            WebProtocol.OPEN -> open(home, data, page)
            WebProtocol.SIZE -> page?.size(data.getInt(WebProtocol.WIDTH), data.getInt(WebProtocol.HEIGHT))
            WebProtocol.TOUCH -> {
                @Suppress("DEPRECATION")
                data.getParcelable<MotionEvent>(WebProtocol.EVENT)?.let { page?.touch(it) }
            }

            WebProtocol.GIVE -> page?.give(data.getString(WebProtocol.DATA))
            WebProtocol.THEME -> page?.theme(data.getString(WebProtocol.CSS).orEmpty())
            WebProtocol.HIDE -> page?.hide()
            WebProtocol.REST -> page?.rest()
            WebProtocol.WAKE -> page?.wake()
            WebProtocol.CLOSE -> page?.close()
        }
    }

    @RequiresApi(30)
    private fun open(home: Messenger, ask: Bundle, open: Page?) {
        val page = open ?: run {
            val plugin = ask.getString(WebProtocol.PLUGIN).orEmpty()
            // One plugin's pages at a time: two never share a renderer while both run.
            pages.values.filter { it.plugin != plugin }.forEach { it.stopped() }
            val new = Page.make(this, home, plugin, ask)
            if (new == null) {
                WebProtocol.send(home, WebProtocol.ABSENT) { putBoolean(WebProtocol.LASTS, never) }
                return
            }
            new.also { pages[home.binder] = it }
        }
        page.show(ask)
    }

    /** One open page, for one card of home's. */
    @RequiresApi(30)
    private class Page(
        private val service: WebCardService,
        private val home: Messenger,
        val plugin: String,
        private val ask: Bundle,
        private val web: TouchedWebView,
    ) {
        private val main = service.main
        private val gate = WebGate()

        // Read by the thread that answers the page's requests too ([answer]).
        @Volatile
        private var css = ask.getString(WebProtocol.CSS).orEmpty()

        @Volatile
        private var data = ask.getString(WebProtocol.DATA)
        private var host: SurfaceControlViewHost? = null
        private var port: WebMessagePort? = null
        private var shown = false
        private var closed = false
        private var erred = false

        /** The page began to load, and has no port yet. */
        private var loading = false

        /** The height to tell home, not sent yet. */
        private var tall: Int? = null
        private val tell = Runnable {
            tall?.let { dp -> gate.height(dp)?.let { WebProtocol.send(home, WebProtocol.TALL) { putInt(WebProtocol.HEIGHT, it) } } }
            tall = null
        }

        /** A question to the page is out: a page that is busy for [HANG_MS] doesn't answer, and is stopped. */
        private var asked = false
        private val watch: Runnable = object : Runnable {
            override fun run() {
                if (asked) {
                    // Every page here shares the renderer, so they all stop ([PageClient.onRenderProcessGone]).
                    web.webViewRenderProcess?.terminate()
                    return
                }
                asked = true
                web.evaluateJavascript("0") {
                    asked = false
                    if (!shown && !closed) sleep()
                }
                main.postDelayed(this, HANG_MS)
            }
        }

        fun show(ask: Bundle) {
            val display = service.getSystemService(DisplayManager::class.java).getDisplay(ask.getInt(WebProtocol.DISPLAY)) ?: return stopped()
            host?.release()
            // A WebView can go to another window: the page is as it was.
            (web.parent as? ViewGroup)?.removeView(web)
            val frame = FrameLayout(web.context).apply { addView(web) }
            val made = SurfaceControlViewHost(service.createDisplayContext(display), display, ask.getBinder(WebProtocol.TOKEN))
            made.setView(frame, ask.getInt(WebProtocol.WIDTH).coerceAtLeast(1), ask.getInt(WebProtocol.HEIGHT).coerceAtLeast(1))
            host = made
            wake()
            if (!WebProtocol.send(home, WebProtocol.SHOWN) { putParcelable(WebProtocol.SURFACE, made.surfacePackage) }) close()
        }

        fun size(width: Int, height: Int) {
            host?.relayout(width.coerceAtLeast(1), height.coerceAtLeast(1))
        }

        fun touch(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_UP) gate.touched(SystemClock.uptimeMillis())
            web.dispatchTouchEvent(event)
            event.recycle()
        }

        fun give(json: String?) {
            data = json
            gate.fresh()
            port?.postMessage(WebMessage("{\"data\":${WebPage.quoted(json ?: "null")}}"))
        }

        fun theme(css: String) {
            this.css = css
            port?.postMessage(WebMessage("{\"css\":${WebPage.quoted(css)}}"))
        }

        /** Its card's surface is gone. */
        fun hide() {
            host?.release()
            host = null
            rest()
        }

        /** Its card is in view. */
        fun wake() {
            if (host == null) return
            shown = true
            web.resumeTimers()
            web.onResume()
            again()
        }

        /** Its card isn't in view: the page is hidden to its own code, which stops once it answers that it isn't busy ([sleep]). */
        fun rest() {
            shown = false
            main.removeCallbacks(watch)
            asked = false
            watch.run()
        }

        private fun sleep() {
            main.removeCallbacks(watch)
            web.onPause()
            // For every WebView of the process.
            if (service.pages.values.none { it.shown }) web.pauseTimers()
        }

        /** Watches the page from now on. */
        private fun again() {
            asked = false
            main.removeCallbacks(watch)
            main.postDelayed(watch, HANG_MS)
        }

        fun close() {
            if (closed) return
            closed = true
            main.removeCallbacks(watch)
            main.removeCallbacks(tell)
            service.pages.remove(home.binder)
            port?.close()
            host?.release()
            (web.parent as? ViewGroup)?.removeView(web)
            val renderer = web.webViewRenderProcess
            web.destroy()
            // This process can stay for the next page. Code of this one's that is still busy, in a loop say, ends here.
            main.postDelayed({ if (service.pages.isEmpty()) renderer?.terminate() }, LEFT_MS)
        }

        fun stopped() {
            if (closed) return
            close()
            WebProtocol.send(home, WebProtocol.STOPPED)
        }

        fun load() = web.loadUrl(WebPage.ROOT)

        /** The page [name] of the plugin's, "" for the card's own. Null for none. Called on a thread of the WebView's. */
        private fun answer(name: String): WebResourceResponse? {
            val first = ask.getString(WebProtocol.FILE)
            val text = if (name.isEmpty()) {
                val html = if (first != null) PluginPack.web(service, plugin, first) else ask.getString(WebProtocol.HTML)
                html?.let { WebPage.of(it, css, data) }
            } else PluginPack.web(service, plugin, name)
            return text?.let { WebResourceResponse(WebPage.type(name), "utf-8", 200, "OK", WebPage.HEADERS, ByteArrayInputStream(it.toByteArray())) }
        }

        /** The page is there: it gets its port. A page that loads itself again gets another. */
        private fun connect() {
            port?.close()
            val (ours, its) = web.createWebMessageChannel()
            port = ours
            ours.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort?, message: WebMessage?) = said(message)
            }, main)
            // To the page's own frame alone. Its origin has no name to give here.
            web.postWebMessage(WebMessage("", arrayOf(its)), Uri.parse("*"))
        }

        private fun said(message: WebMessage?) {
            if (closed) return
            val now = SystemClock.uptimeMillis()
            if (gate.floods(now)) return stopped()
            when (val said = WebSaid.read(runCatching { message?.data }.getOrNull())) {
                is WebSaid.Run -> if (gate.spend(now)) WebProtocol.send(home, WebProtocol.RUN) { putString(WebProtocol.ARGS, said.args) }
                is WebSaid.Height -> {
                    if (tall == null) main.postDelayed(tell, HEIGHT_MS)
                    tall = said.dp
                    if (said.dp > WebGate.MAX_HEIGHT) error("It is ${said.dp} dp tall, and a card shows ${WebGate.MAX_HEIGHT}")
                }

                is WebSaid.Hold -> WebProtocol.send(home, WebProtocol.HOLD) {
                    putBoolean(WebProtocol.SIDEWAYS, said.sideways)
                    putBoolean(WebProtocol.UP_DOWN, said.upDown != null)
                    putInt(WebProtocol.TOP, said.upDown?.first ?: 0)
                    putInt(WebProtocol.BOTTOM, said.upDown?.last ?: 0)
                }

                null -> Unit
            }
        }

        /** The first error of the page's, for the log. */
        private fun error(text: String) {
            if (erred) return
            erred = true
            WebProtocol.send(home, WebProtocol.ERROR) { putString(WebProtocol.TEXT, text.takeWhole(MAX_ERROR)) }
        }

        private inner class PageClient : WebViewClient() {
            /** Everything the page asks for: its own files, or an empty answer. Never null, which would ask the network. */
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse {
                val name = WebPage.fileOf(request.url.toString())
                return name?.let(::answer)
                    ?: WebResourceResponse("text/plain", "utf-8", 403, "Not here", WebPage.HEADERS, ByteArrayInputStream(ByteArray(0)))
            }

            /** No link and no code goes to another page here. An https link that was tapped opens as other links do. */
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (request.isForMainFrame && url == WebPage.ROOT) return false
                if (request.isForMainFrame && WebGate.opens(url) && gate.spend(SystemClock.uptimeMillis())) {
                    WebProtocol.send(home, WebProtocol.LINK) { putString(WebProtocol.URL, url) }
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                // What isn't the page's own address was refused above. One that came all the same is stopped.
                if (url?.substringBefore('#') != WebPage.ROOT) {
                    main.post { stopped() }
                    return
                }
                loading = true
                if (!closed && shown) again()
            }

            /** Also called for a jump inside the page, which keeps its port. */
            override fun onPageFinished(view: WebView?, url: String?) {
                if (!closed && loading) connect()
                loading = false
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                stopped()
                return true
            }
        }

        private inner class Chrome : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean = refuse(result)
            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean = refuse(result)
            override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult): Boolean = refuse(result)
            override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
                refuse(result)

            private fun refuse(result: JsResult): Boolean {
                result.cancel()
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    val file = WebPage.fileOf(message.sourceId().orEmpty())?.ifEmpty { ask.getString(WebProtocol.FILE) }
                    error(message.message().orEmpty() + if (file != null) " ($file)" else "")
                }
                return true
            }
        }

        companion object {
            /** A page for [ask], loading; null where this phone can't show one safely, now or ever ([never]). */
            fun make(service: WebCardService, home: Messenger, plugin: String, ask: Bundle): Page? {
                if (!offline()) service.never = true
                if (service.never) return null
                return try {
                    // Its own folder: no other process of Kolahal's has a WebView, and this keeps it so.
                    runCatching { WebView.setDataDirectorySuffix("plugin") }
                    if (WebView.getCurrentWebViewPackage() == null) return null
                    val theme =
                        if (ask.getBoolean(WebProtocol.DARK)) android.R.style.Theme_DeviceDefault else android.R.style.Theme_DeviceDefault_Light
                    // On the display it is shown on: a plugin's pictures are drawn on one with another density than the phone's.
                    val display = service.getSystemService(DisplayManager::class.java).getDisplay(ask.getInt(WebProtocol.DISPLAY))
                    val web = TouchedWebView(ContextThemeWrapper(if (display == null) service else service.createDisplayContext(display), theme))
                    // Without a renderer process of its own, a page's crash would be this process's.
                    if (WebPage.chrome(web.settings.userAgentString.orEmpty()) < WebPage.MIN_CHROME || web.webViewRenderProcess == null) {
                        web.destroy()
                        service.never = true
                        return null
                    }
                    setUp(web, ask.getFloat(WebProtocol.FONT_SCALE, service.resources.configuration.fontScale))
                    Page(service, home, plugin, ask, web).apply {
                        web.webViewClient = PageClient()
                        web.webChromeClient = Chrome()
                        web.clicked = { gate.touched(SystemClock.uptimeMillis()) }
                        load()
                    }
                } catch (_: Throwable) {
                    // No WebView on the phone, or one that is being updated.
                    null
                }
            }

            @SuppressLint("SetJavaScriptEnabled")
            private fun setUp(web: WebView, fontScale: Float) {
                WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
                CookieManager.getInstance().setAcceptCookie(false)
                web.settings.apply {
                    javaScriptEnabled = true
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    blockNetworkLoads = true
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    setGeolocationEnabled(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    mediaPlaybackRequiresUserGesture = true
                    safeBrowsingEnabled = false
                    setSupportZoom(false)
                    // The phone's font size, on every text of the page. The pictures of a plugin have their own.
                    textZoom = (fontScale * 100).toInt()
                }
                web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                web.setBackgroundColor(Color.TRANSPARENT)
                web.isVerticalScrollBarEnabled = false
                web.isHorizontalScrollBarEnabled = false
                web.overScrollMode = View.OVER_SCROLL_NEVER
                web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                // No selection, which would bring a menu that copies and searches the web.
                web.isLongClickable = false
                web.setOnLongClickListener { true }
                web.isHapticFeedbackEnabled = false
            }
        }
    }

    /** A WebView that says when a screen reader clicks something in its page, which is no touch ([WebGate.touched]). */
    private class TouchedWebView(context: Context) : WebView(context) {
        var clicked: () -> Unit = {}
        private var wrapped: AccessibilityNodeProvider? = null
        private var around: AccessibilityNodeProvider? = null

        override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
            val inner = super.getAccessibilityNodeProvider() ?: return null
            if (wrapped !== inner) {
                wrapped = inner
                around = object : AccessibilityNodeProvider() {
                    override fun createAccessibilityNodeInfo(id: Int) = inner.createAccessibilityNodeInfo(id)
                    override fun findAccessibilityNodeInfosByText(text: String?, id: Int) = inner.findAccessibilityNodeInfosByText(text, id)
                    override fun findFocus(focus: Int) = inner.findFocus(focus)
                    override fun addExtraDataToAccessibilityNodeInfo(id: Int, info: AccessibilityNodeInfo?, key: String?, arguments: Bundle?) =
                        inner.addExtraDataToAccessibilityNodeInfo(id, info, key, arguments)

                    override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
                        if (action == AccessibilityNodeInfo.ACTION_CLICK) clicked()
                        return inner.performAction(id, action, arguments)
                    }
                }
            }
            return around
        }
    }

    companion object {
        /** A page that doesn't answer for this long is stopped, while it shows and as it goes off the screen. */
        private const val HANG_MS = 5_000L

        /** How long after the last page closed its renderer is ended, when it didn't end with the page. */
        private const val LEFT_MS = 100L

        /** A page that changes its height says so to home at most this often. */
        private const val HEIGHT_MS = 60L
        private const val MAX_ERROR = 300

        /** Whether Android refuses this process the internet, as the manifest says: a socket is asked for, and must not open. */
        fun offline(): Boolean = try {
            Os.close(Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, 0))
            false
        } catch (e: ErrnoException) {
            e.errno == OsConstants.EPERM || e.errno == OsConstants.EACCES
        }
    }
}
