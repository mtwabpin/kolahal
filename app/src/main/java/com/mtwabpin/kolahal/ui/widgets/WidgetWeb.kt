// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.web.WebCardService
import com.mtwabpin.kolahal.web.WebDrags
import com.mtwabpin.kolahal.web.WebGate
import com.mtwabpin.kolahal.web.WebPage
import com.mtwabpin.kolahal.web.WebProtocol
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlin.concurrent.thread
import kotlin.math.abs

/** The tags of a web card's page once it shows, and of the button of one that stopped, for tests. */
internal const val WEB_TAG = "web-page"
internal const val WEB_AGAIN_TAG = "web-again"

/**
 * Home's side of a web card on a plugin's page: the page itself runs in the `:web` process ([WebCardService]), which this
 * binds while the card's surface is there.
 * - [heightDp] is as tall as the page says it is, within the limits of [WebGate].
 * - With its surface gone (another app in front, the screen off) the page rests, and after [AWAY_MS] it is closed. It
 *   loads again as the card comes back.
 * - Scrolled off the screen it rests, and goes on as it was when it comes back ([seen]).
 * - One that crashed never loads again by itself: it could do the same each time. The card waits for Load again.
 * - The page ends as its card goes. Its process stays a few seconds for the next page, but only after one that was well ([WebLinger]).
 */
internal class WebArea(
    private val context: Context,
    private val plugin: String,
    private val spec: WidgetSpec.Web,
) {
    enum class State { LOADING, SHOWN, STOPPED, ABSENT }

    var state by mutableStateOf(if (absent) State.ABSENT else State.LOADING)
        private set
    var heightDp by mutableIntStateOf(START_DP)
        private set

    /** What the page asks for after a tap in it. The one of this page's own card, and never of the one after it. */
    var onTap: (WidgetTap) -> Unit = {}

    /** Its card is gone for good ([end]): a surface that still comes gets no page. */
    private var ended = false
    private val main = Handler(Looper.getMainLooper())
    private val home = Messenger(Handler(Looper.getMainLooper()) { msg -> if (Build.VERSION.SDK_INT >= 30) heard(msg); true })
    private var service: Messenger? = null
    private var bound = false
    private var view: SurfaceView? = null
    private var data = spec.data
    private var css = ""
    private var dark = false
    private var sideways = false
    private var upDown = false
    private val drags = WebDrags()

    /** The card's top in the window, in pixels. */
    var cardTop = 0f

    /** Where in the card the last touch began, where the card's top was in the window then, and the window's height, in dp. */
    private var at = 0
    private var top = 0
    private var window = 0

    /** Some of the card is on the screen. */
    private var seen = false
    private val away = Runnable { close() }

    /**
     * The page never showed. The WebView itself can hang as it starts (a graphics driver that doesn't answer), and its
     * process with it, which then can't end by itself either: Android would call it not responding, and Load again would
     * wait for the same one. So it is ended from here.
     */
    private val late = Runnable {
        stopped()
        context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
            .firstOrNull { it.processName.endsWith(":web") }?.let { Process.killProcess(it.pid) }
    }

    private val link = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = Messenger(binder ?: return)
            if (Build.VERSION.SDK_INT >= 30) open()
        }

        override fun onServiceDisconnected(name: ComponentName?) = stopped(crashed = true)
        override fun onBindingDied(name: ComponentName?) = stopped(crashed = true)
    }

    /** The card's surface is there: the page comes into it. */
    @RequiresApi(30)
    fun show(surface: SurfaceView) {
        if (ended) return
        main.removeCallbacks(away)
        view = surface
        if (state == State.LOADING) main.postDelayed(late, LATE_MS)
        if (service != null) return open()
        if (bound) return
        bound = runCatching { context.bindService(Intent(context, WebCardService::class.java), link, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!bound) stopped()
    }

    @RequiresApi(30)
    private fun open() {
        val surface = view ?: return
        val display = surface.display ?: return stopped()
        val sent = send(WebProtocol.OPEN) {
            putString(WebProtocol.PLUGIN, plugin)
            putString(WebProtocol.FILE, spec.file)
            putString(WebProtocol.HTML, spec.html)
            putString(WebProtocol.DATA, data)
            putString(WebProtocol.CSS, css)
            putBoolean(WebProtocol.DARK, dark)
            putInt(WebProtocol.WIDTH, surface.width)
            putInt(WebProtocol.HEIGHT, surface.height)
            putInt(WebProtocol.DISPLAY, display.displayId)
            putFloat(WebProtocol.FONT_SCALE, surface.resources.configuration.fontScale)
            @Suppress("DEPRECATION")
            putBinder(WebProtocol.TOKEN, surface.hostToken)
        }
        if (!sent) return stopped()
        // A page that is still loading isn't put to rest, or it would never say its height.
        if (state == State.SHOWN && !seen) send(WebProtocol.REST)
    }

    fun seen(now: Boolean) {
        if (now == seen) return
        seen = now
        if (state == State.SHOWN && view != null) send(if (now) WebProtocol.WAKE else WebProtocol.REST)
    }

    /** A touch begins [at] pixels down the card, in a window [window] pixels tall. */
    fun begins(at: Float, window: Int, density: Float) {
        this.at = (at / density).toInt()
        this.top = (cardTop / density).toInt()
        this.window = (window / density).toInt()
    }

    fun size(width: Int, height: Int) {
        send(WebProtocol.SIZE) {
            putInt(WebProtocol.WIDTH, width)
            putInt(WebProtocol.HEIGHT, height)
        }
    }

    fun hide() {
        if (ended) return
        view = null
        main.removeCallbacks(late)
        send(WebProtocol.HIDE)
        main.removeCallbacks(away)
        main.postDelayed(away, AWAY_MS)
    }

    /** The card's data as the last run gave it. The same data again changes nothing. */
    fun give(json: String?) {
        if (json == data) return
        data = json
        send(WebProtocol.GIVE) { putString(WebProtocol.DATA, json) }
    }

    fun theme(css: String, dark: Boolean) {
        if (css == this.css) return
        this.css = css
        this.dark = dark
        send(WebProtocol.THEME) { putString(WebProtocol.CSS, css) }
    }

    /**
     * Hands [fingers] over as one touch of [action], for the gesture that began at [downTime]. [of] is the finger that
     * came or left, by its place among them.
     */
    fun touch(action: Int, fingers: List<WebFinger>, downTime: Long, of: Int = 0) {
        if (action == MotionEvent.ACTION_DOWN) {
            sideways = false
            upDown = false
        }
        // As fingers: the page asks for it as `pointerType`.
        val ids = fingers.map { f -> MotionEvent.PointerProperties().apply { id = f.number; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val places = fingers.map { f ->
            MotionEvent.PointerCoords().apply {
                x = f.change.position.x
                y = f.change.position.y
                pressure = 1f
                size = 1f
            }
        }
        val event = MotionEvent.obtain(
            downTime, fingers.maxOf { it.change.uptimeMillis }, action or (of shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), fingers.size,
            ids.toTypedArray(), places.toTypedArray(), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        send(WebProtocol.TOUCH) { putParcelable(WebProtocol.EVENT, event) }
        event.recycle()
    }

    /** Whether what is under the first finger takes every drag, so a second finger is the page's too ([WebProtocol.HOLD]). */
    val holdsAll: Boolean get() = sideways && upDown

    /**
     * Whether a drag that went [so] far is the page's: what is under the finger there takes drags of that way
     * ([WebProtocol.HOLD]), and in a tall card those up and down only as far as [WebDrags] lets it.
     */
    fun holds(so: Offset, slop: Float): Boolean {
        val (x, y) = abs(so.x) to abs(so.y)
        return maxOf(x, y) >= slop && if (x > y) sideways else upDown
    }

    /** Load again, on a page that stopped. */
    fun again() {
        state = State.LOADING
    }

    /** The card is gone, or shows another page. */
    fun end() {
        ended = true
        view = null
        close()
    }

    /** The page ends at once. With the last one its process ends too, a little later when the page was well ([WebLinger]). */
    private fun close() {
        main.removeCallbacks(away)
        val sent = send(WebProtocol.CLOSE)
        unbind(well = sent && state == State.SHOWN)
        if (state == State.SHOWN) state = State.LOADING
    }

    /** Lets go of the process, which ends at once with the last card unless this one's page was [well]. */
    private fun unbind(well: Boolean = false) {
        main.removeCallbacks(late)
        service = null
        if (!bound) return
        bound = false
        // Before this card lets go, or the process would end in between.
        if (well) WebLinger.hold(context) else WebLinger.drop()
        runCatching { context.unbindService(link) }
    }

    /** The page ended by itself, or its process did ([crashed]). One that was only closed as nobody looked at it loads again as it comes back. */
    private fun stopped(crashed: Boolean = false) {
        unbind()
        state = if (crashed || view != null) State.STOPPED else State.LOADING
    }

    /** False when it can't be sent. */
    private fun send(what: Int, fill: Bundle.() -> Unit = {}): Boolean = service?.let { WebProtocol.send(it, what, home, fill) } ?: false

    /** What the service says. The page's own words in it were checked there, and what they do is checked here again. */
    @RequiresApi(30)
    private fun heard(msg: Message) {
        if (service == null) return
        val said = msg.data
        when (msg.what) {
            WebProtocol.SHOWN -> {
                @Suppress("DEPRECATION")
                val surface = said.getParcelable<SurfaceControlViewHost.SurfacePackage>(WebProtocol.SURFACE) ?: return
                view?.setChildSurfacePackage(surface) ?: surface.release()
            }

            WebProtocol.TALL -> {
                heightDp = said.getInt(WebProtocol.HEIGHT).coerceIn(WebGate.MIN_HEIGHT, WebGate.MAX_HEIGHT)
                main.removeCallbacks(late)
                if (state == State.LOADING) {
                    state = State.SHOWN
                    if (!seen) send(WebProtocol.REST)
                }
            }

            WebProtocol.HOLD -> {
                sideways = said.getBoolean(WebProtocol.SIDEWAYS)
                upDown = said.getBoolean(WebProtocol.UP_DOWN) &&
                        drags.keeps(at, said.getInt(WebProtocol.TOP)..said.getInt(WebProtocol.BOTTOM), heightDp, top, window)
            }

            WebProtocol.RUN -> said.getString(WebProtocol.ARGS)?.takeIf { it.length <= WidgetParser.MAX_ARGS && view != null }
                ?.let { onTap(WidgetTap(args = it)) }

            WebProtocol.LINK -> said.getString(WebProtocol.URL)?.takeIf { WebGate.opens(it) && view != null }?.let { onTap(WidgetTap(url = it)) }
            WebProtocol.ERROR -> report(StyledText.strip(said.getString(WebProtocol.TEXT).orEmpty()))
            WebProtocol.STOPPED -> stopped()
            WebProtocol.ABSENT -> {
                absent = said.getBoolean(WebProtocol.LASTS)
                unbind()
                state = State.ABSENT
            }
        }
    }

    /** Logs the page's first error, once while Kolahal runs. A tap on the line opens the plugin's code. */
    private fun report(text: String) {
        if (text.isBlank() || reported.size >= MAX_REPORTS || !reported.add("$plugin $text")) return
        thread {
            runCatching {
                LogRepository.get(context).add(
                    LogKind.ERROR, "A web card of $plugin has an error\n$text", ctx = LogContext.of(LogContext.RUN to "plugin edit $plugin"),
                )
            }
        }
    }

    companion object {
        /** The card's height until the page says its own. */
        const val START_DP = 160

        /** How long a page that isn't in front stays in memory. */
        private const val AWAY_MS = 3_000L

        /** A page that doesn't show within this long has stopped. */
        private const val LATE_MS = 20_000L
        private const val MAX_REPORTS = 50
        private val reported = HashSet<String>()

        /** This phone can't show web cards: Android 10 and older, or an old WebView. The cards have their `alt`. */
        private var absent = Build.VERSION.SDK_INT < 30
    }
}

/**
 * Keeps the `:web` process for [LINGER_MS] after a page that was well ended ([WebArea]), with no page in it. The next
 * page, or the same one as home comes back, then needn't start a process and load WebView again. It lets go at once when
 * a page stopped or never showed, so nothing goes on in a process that isn't well. Main thread.
 */
private object WebLinger : ServiceConnection {
    /** Longer than the way from one page to the next. */
    private const val LINGER_MS = 3_000L
    private val main = Handler(Looper.getMainLooper())
    private val end = Runnable { drop() }

    /** Lets go of the process. Null while it isn't held. */
    private var release: (() -> Unit)? = null

    fun hold(context: Context) {
        main.removeCallbacks(end)
        if (release == null) {
            val bound = runCatching { context.bindService(Intent(context, WebCardService::class.java), this, Context.BIND_AUTO_CREATE) }
            if (bound.getOrDefault(false) != true) return
            release = { runCatching { context.unbindService(this) } }
        }
        main.postDelayed(end, LINGER_MS)
    }

    fun drop() {
        main.removeCallbacks(end)
        release?.invoke()
        release = null
    }

    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) = Unit

    // Or Android would start the process again for this.
    override fun onServiceDisconnected(name: ComponentName?) = drop()
    override fun onBindingDied(name: ComponentName?) = drop()
}

/** The page of the web card this is in ([WidgetCard]), on a plugin's page. */
internal val LocalWebArea = compositionLocalOf<WebArea?> { null }

/** [spec]'s page, kept while its card shows the same one: new data goes to it ([WebArea.give]). It stays while the card is scrolled away. */
@Composable
internal fun rememberWebArea(spec: WidgetSpec.Web, plugin: String, onTap: (WidgetTap) -> Unit): WebArea {
    val context = LocalContext.current.applicationContext
    // The plugin's files changed (an update, an Undo): a page made of one loads again.
    val packs by PluginPack.versions.collectAsStateWithLifecycle()
    val pack = if (spec.file != null) packs[plugin] else null
    val area = remember(plugin, spec.file, spec.html, pack) { WebArea(context, plugin, spec) }
    SideEffect {
        area.onTap = onTap
        area.give(spec.data)
    }
    val pins = LocalPinnableContainer.current
    DisposableEffect(area, pins) {
        val pin = pins?.pin()
        onDispose {
            pin?.release()
            area.end()
        }
    }
    return area
}

/**
 * `web`: the plugin's own page over the whole card, drawn by the `:web` process in a surface under home's window. So
 * home gets every touch first: a drag the page's content takes ([WebArea.holds]) is the page's, and any other scrolls
 * the page or turns to the next one, as on every card. A tap goes to the page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WebCardBody(colors: LookColors) {
    val area = LocalWebArea.current ?: return
    if (Build.VERSION.SDK_INT < 30) return
    val css = webCss(colors)
    val dark = colors.card.luminance() < 0.5f
    SideEffect { area.theme(css, dark) }
    if (area.state == WebArea.State.STOPPED) {
        Stopped(area, colors)
        return
    }
    // Another page has a surface of its own, and is told anew whether it is in view.
    key(area) {
        Box(
            Modifier
                .fillMaxSize()
                .onVisibilityChanged(minFractionVisible = 0f) { area.seen(it) }
                .onGloballyPositioned { area.cardTop = it.positionInWindow().y }
        ) {
            AndroidView(
                factory = { context ->
                    SurfaceView(context).also { view ->
                        view.holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) = area.show(view)
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = area.size(width, height)
                            override fun surfaceDestroyed(holder: SurfaceHolder) = area.hide()
                        })
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // A page gets no touch before it is seen.
            val window = LocalWindowInfo.current.containerSize.height
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag(WEB_TAG)
                    .then(if (area.state == WebArea.State.SHOWN) Modifier.handsTouches(area, window) else Modifier)
            )
            AnimatedVisibility(
                area.state == WebArea.State.LOADING,
                enter = EnterTransition.None,
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(colors.card),
                    contentAlignment = Alignment.Center,
                ) { LoadingIndicator() }
            }
        }
    }
}

/** In place of a page that crashed, hung or used too much memory. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Stopped(area: WebArea, colors: LookColors) = Column(
    Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text("The page stopped", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = area::again, modifier = Modifier.testTag(WEB_AGAIN_TAG)) { Text("Load again") }
}

/** A finger on a web card: the [number] its page knows it by, and its last [change]. */
internal class WebFinger(val number: Int, var change: PointerInputChange)

/**
 * Hands the first finger's touch to [area], and a second one's where the page takes every drag ([WebArea.holdsAll]), so
 * it can zoom with two. The card hears a moment after the touch began whether the page does, so the second finger
 * waits for that. A drag that something else took (the list's scroll, a swipe to the next page) is cancelled
 * there, so the page never takes it for a tap. [window] is the window's height in pixels.
 */
private fun Modifier.handsTouches(area: WebArea, window: Int): Modifier = pointerInput(area, window) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        area.begins(down.position.y, window, density)
        val fingers = mutableListOf(WebFinger(0, down))
        area.touch(MotionEvent.ACTION_DOWN, fingers, down.uptimeMillis)
        var held = false
        while (true) {
            val changes = awaitPointerEvent().changes
            var gone = false
            for (f in fingers) changes.firstOrNull { it.id == f.change.id }?.let { f.change = it } ?: run { gone = true }
            val first = fingers.first().change
            if (!held && first.pressed) held = area.holds(first.position - down.position, viewConfiguration.touchSlop)
            val second = changes.firstOrNull { c -> c.pressed && fingers.none { it.change.id == c.id } }
                ?.takeIf { fingers.size == 1 && area.holdsAll }
            if (second != null) held = true
            if (held) changes.forEach { it.consume() }
            // By now the list and the swipe around it have seen this move too.
            awaitPointerEvent(PointerEventPass.Final)
            if (gone || !held && first.isConsumed) {
                area.touch(MotionEvent.ACTION_CANCEL, fingers, down.uptimeMillis)
                break
            }
            if (fingers.any { it.change.pressed }) area.touch(MotionEvent.ACTION_MOVE, fingers, down.uptimeMillis)
            for (f in fingers.filterNot { it.change.pressed }) {
                val last = fingers.size == 1
                area.touch(if (last) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, fingers, down.uptimeMillis, of = fingers.indexOf(f))
                fingers -= f
            }
            if (fingers.isEmpty()) break
            if (second != null) {
                fingers += WebFinger(1 - fingers.first().number, second)
                area.touch(MotionEvent.ACTION_POINTER_DOWN, fingers, down.uptimeMillis, of = fingers.lastIndex)
            }
        }
    }
}

/** The theme for a page ([WebPage.css]): the card's colors, and the color roles by their names. */
@Composable
private fun webCss(colors: LookColors): String {
    val line = MaterialTheme.colorScheme.outlineVariant
    val roles = listOf(StyledText.ColorRole.GOOD, StyledText.ColorRole.WARN, StyledText.ColorRole.BAD, StyledText.ColorRole.INFO, StyledText.ColorRole.LINK)
        .associate { it.role to colorOf(it) }
    return remember(colors, line, roles) {
        val all = linkedMapOf(
            "card" to colors.card, "text" to colors.content, "muted" to colors.muted, "accent" to colors.accent,
            "on-accent" to colors.onAccent, "tile" to colors.tile, "line" to line,
        ) + roles
        WebPage.css(all.mapValues { (_, c) -> cssColor(c) }, dark = colors.card.luminance() < 0.5f)
    }
}

/** [color] as CSS writes it: #rrggbbaa. */
internal fun cssColor(color: Color): String = color.toArgb().let { "#%06x%02x".format(it and 0xffffff, it ushr 24) }
