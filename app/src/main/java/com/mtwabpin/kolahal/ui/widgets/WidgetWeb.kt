// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.SharedMemory
import android.os.SystemClock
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
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.web.WebCardService
import com.mtwabpin.kolahal.web.WebData
import com.mtwabpin.kolahal.web.WebDrags
import com.mtwabpin.kolahal.web.WebGate
import com.mtwabpin.kolahal.web.WebHold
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
 * holds while the card is there ([WebHold]).
 * - [heightDp] is as tall as the page says it is, within the limits of [WebGate].
 * - With its surface gone (another app or plugin in front, the screen off) the page rests, and comes back as it was. After
 *   [AWAY_MS] it counts as away ([WebHold.away]): it is sent nothing any more, and data and colors that change meanwhile go
 *   with the next [open]. One that is closed while it is away, or whose process ended, loads again as the card comes back.
 *   So does one that never showed before its card went.
 * - Scrolled off the screen it rests, and goes on as it was when it comes back ([seen]).
 * - One that stops while its card is on the screen doesn't load again by itself: it could do the same each time. The card
 *   waits for Load again. Only one that another page took along does ([WebProtocol.AGAIN]).
 * - The page ends as its card goes.
 * - It speaks only while it is in view ([WebData.hush]).
 * - What it asks of its plugin's data is answered by [WebData], for [plugin] alone. A query of its that nothing stops ends the
 *   process ([WebHold.watch]), and the card then says that the page stopped.
 */
internal class WebArea(
    private val context: Context,
    private val plugin: String,
    private val spec: WidgetSpec.Web,
    /** [PluginData.replaced] as the page was made. */
    private val replaced: Int,
    /** The id of the plugin that showed the page ([com.mtwabpin.kolahal.terminal.PluginPageState.id]). Null when that isn't known. */
    private val id: Long?,
) : WebHold.Card {
    enum class State { LOADING, SHOWN, STOPPED, ABSENT }

    var state by mutableStateOf(if (WebHold.absent) State.ABSENT else State.LOADING)
        private set
    var heightDp by mutableIntStateOf(START_DP)
        private set

    /** The page's surface is in the card. Until then there is nothing under the card's window. */
    var placed by mutableStateOf(false)
        private set

    /** What the page asks for after a tap in it. The one of this page's own card, and never of the one after it. */
    var onTap: (WidgetTap) -> Unit = {}

    /** Its card is gone for good ([end]): a surface that still comes gets no page. */
    private var ended = false
    private val main = Handler(Looper.getMainLooper())
    private val home = Messenger(Handler(Looper.getMainLooper()) { msg -> if (Build.VERSION.SDK_INT >= 30) heard(msg); true })
    private var view: SurfaceView? = null

    /** The page is to open once the process is there. */
    private var waits = false

    /**
     * The page may load again by itself if it stops now, once. Its process or its renderer can have ended before the card came
     * back, and be heard of only after. So this holds until a new page has its surface, and for [SETTLE_MS] after one came back.
     */
    private var spare = false
    private val settled = Runnable { spare = false }
    private var data = spec.data

    /** What answers the open page, once it asks for something. */
    private var asks: WebData? = null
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
    private val away = Runnable { if (state == State.SHOWN) WebHold.away(this) else close() }

    /**
     * The page never showed, or never came back. The WebView itself can hang as it starts (a graphics driver that doesn't
     * answer), and its process with it, which then can't end by itself either: Android would call it not responding, and
     * Load again would wait for the same one. So it is ended from here. One that did give the page a surface isn't hung:
     * the page alone never said its height, and it alone is closed.
     */
    private val late = Runnable {
        spare = false
        val answered = placed
        if (answered) send(WebProtocol.CLOSE)
        stopped()
        if (!answered) WebHold.kill(context)
    }

    /** The card's surface is there: the page comes into it. */
    @RequiresApi(30)
    fun show(surface: SurfaceView) {
        if (ended) return
        if (WebHold.old(this)) close()
        view = surface
        main.removeCallbacks(settled)
        spare = true
        load()
    }

    /** Opens the page in [view], at once or when the process is there ([connected]). */
    @RequiresApi(30)
    private fun load() {
        main.removeCallbacks(away)
        main.removeCallbacks(late)
        main.postDelayed(late, LATE_MS)
        // Before the page is sent anything: it may be in a process Android left aside.
        if (!WebHold.front(context, this)) return stopped()
        waits = !WebHold.ready
        if (!waits) open()
    }

    override fun connected() {
        if (Build.VERSION.SDK_INT < 30 || !waits || !WebHold.ready) return
        waits = false
        open()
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
        // The process ended a moment ago.
        if (!sent) return WebHold.lost()
        // After the page is there to get them.
        asks?.back()
        // A page that is still loading isn't put to rest, or it would never say its height.
        if (state == State.SHOWN && !seen) send(WebProtocol.REST)
    }

    fun seen(now: Boolean) {
        if (now == seen) return
        seen = now
        if (!now) asks?.hush()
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
        placed = false
        asks?.hush()
        main.removeCallbacks(late)
        send(WebProtocol.HIDE)
        main.removeCallbacks(away)
        main.postDelayed(away, AWAY_MS)
    }

    /**
     * The card's data as the last run gave it. The same data again changes nothing. A page that is away gets it as it comes
     * back ([open]), and the [theme] too.
     */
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

    /**
     * The page ends at once: its card went, or it was away too long. The process stays for other pages, and a moment for the
     * next one ([WebHold.leave]).
     */
    override fun close() {
        // One that is away comes to the front to be told.
        val well = state == State.SHOWN && WebHold.front(context, this)
        send(WebProtocol.CLOSE)
        letGo(well)
        if (state == State.SHOWN) state = State.LOADING
    }

    private fun letGo(well: Boolean = false) {
        endAsks()
        for (r in listOf(away, late, settled)) main.removeCallbacks(r)
        waits = false
        placed = false
        WebHold.leave(this, well)
    }

    /** What the page asked is nobody's any more: the next one counts its own. */
    private fun endAsks() {
        asks?.close()
        asks = null
    }

    /** The page ended by itself, or its process did. One that nobody looked at loads again as it comes back. */
    override fun stopped(again: Boolean) {
        if (again) spare = true
        endAsks()
        if (Build.VERSION.SDK_INT >= 30 && view != null && spare) {
            spare = false
            placed = false
            state = State.LOADING
            return load()
        }
        letGo()
        state = if (view != null) State.STOPPED else State.LOADING
    }

    /** It could ask the same again each time it loads. */
    override fun tooLong() {
        spare = false
        report("kolahal.query took too long and couldn't be stopped")
    }

    /** False when it can't be sent, as to a page that is away. */
    private fun send(what: Int, fill: Bundle.() -> Unit = {}): Boolean =
        WebHold.serviceFor(this)?.let { WebProtocol.send(it, what, home, fill) } ?: false

    /** False while the page is away. */
    private fun answer(number: Int, ok: Boolean, json: SharedMemory?): Boolean = send(WebProtocol.ANSWER) {
        putInt(WebProtocol.NUMBER, number)
        putBoolean(WebProtocol.OK, ok)
        putParcelable(WebProtocol.MEMORY, json)
    }

    /** Lets the page's query [number] run on the database of the plugin [id]. False while the page is away. */
    private fun query(number: Int, id: Long): Boolean {
        val until = SystemClock.uptimeMillis() + WebData.QUERY_MS
        val sent = send(WebProtocol.QUERY) {
            putInt(WebProtocol.NUMBER, number)
            putLong(WebProtocol.ID, id)
            putLong(WebProtocol.UNTIL, until)
        }
        if (sent) WebHold.watch(context, this, number, until + WebData.STOP_MS)
        return sent
    }

    /** What the service says. The page's own words in it were checked there, and what they do is checked here again. */
    @RequiresApi(30)
    private fun heard(msg: Message) {
        val said = msg.data
        // Also of a page that is gone.
        if (msg.what == WebProtocol.ENDED) WebHold.ended(said.getInt(WebProtocol.NUMBER))
        if (!WebHold.has(this)) return
        when (msg.what) {
            WebProtocol.SHOWN -> {
                @Suppress("DEPRECATION")
                val surface = said.getParcelable<SurfaceControlViewHost.SurfacePackage>(WebProtocol.SURFACE) ?: return
                val card = view ?: return surface.release()
                card.setChildSurfacePackage(surface)
                placed = true
                if (state == State.SHOWN) {
                    main.removeCallbacks(late)
                    main.removeCallbacks(settled)
                    main.postDelayed(settled, SETTLE_MS)
                } else spare = false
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
                // What the page saved before it is there for the run.
                ?.let { args -> WebData.order.after(plugin) { onTap(WidgetTap(args = args)) } }

            WebProtocol.LINK -> said.getString(WebProtocol.URL)?.takeIf { WebGate.opens(it) && view != null }?.let { onTap(WidgetTap(url = it)) }
            WebProtocol.ASK -> {
                @Suppress("DEPRECATION")
                val ask = said.getParcelable<SharedMemory>(WebProtocol.MEMORY) ?: return
                // In view as the page's own rest has it.
                (asks ?: WebData(context, plugin, id, replaced, ::answer, ::query, inView = { seen && view != null }).also { asks = it })
                    .ask(said.getInt(WebProtocol.NUMBER), ask, touched = said.getBoolean(WebProtocol.TOUCHED))
            }

            WebProtocol.HUSH -> asks?.hush()

            WebProtocol.ENDED -> asks?.ended(said.getInt(WebProtocol.NUMBER))
            WebProtocol.ERROR -> report(StyledText.strip(said.getString(WebProtocol.TEXT).orEmpty()))
            WebProtocol.STOPPED -> stopped(again = said.getBoolean(WebProtocol.AGAIN))
            WebProtocol.ABSENT -> {
                WebHold.absent = said.getBoolean(WebProtocol.LASTS)
                letGo()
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

        /** How long after its card left the screen a page counts as away. */
        private const val AWAY_MS = 3_000L

        /** A page that doesn't show within this long has stopped. */
        private const val LATE_MS = 20_000L

        /**
         * A page that came back and stops within this long had likely ended before. It is a little more than the service takes
         * to find that a page doesn't answer.
         */
        private const val SETTLE_MS = 6_000L
        private const val MAX_REPORTS = 50
        private val reported = HashSet<String>()
    }
}

/** The page of the web card this is in ([WidgetCard]), on a plugin's page. */
internal val LocalWebArea = compositionLocalOf<WebArea?> { null }

/**
 * [spec]'s page, kept while its card shows the same one: new data goes to it ([WebArea.give]). It stays while the card is scrolled away.
 * [id]: of the plugin that showed it.
 */
@Composable
internal fun rememberWebArea(spec: WidgetSpec.Web, plugin: String, id: Long? = null, onTap: (WidgetTap) -> Unit): WebArea {
    val context = LocalContext.current.applicationContext
    // The plugin's files changed (an update, an Undo): a page made of one loads again.
    val packs by PluginPack.versions.collectAsStateWithLifecycle()
    val pack = if (spec.file != null) packs[plugin] else null
    // What the plugin keeps was cleared or put back: a page from before would show the old, and save it again.
    val counts by PluginData.replaced.collectAsStateWithLifecycle()
    val replaced = counts[plugin] ?: 0
    val area = remember(plugin, id, spec.file, spec.html, pack, replaced) { WebArea(context, plugin, spec, replaced, id) }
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
            // A page that comes back is there in a moment, and until then the card is empty rather than black.
            Cover(!area.placed, colors) {}
            Cover(area.state == WebArea.State.LOADING, colors) { LoadingIndicator() }
        }
    }
}

/** Over a page that isn't there yet. It fades out. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Cover(there: Boolean, colors: LookColors, content: @Composable () -> Unit) = AnimatedVisibility(
    there,
    enter = EnterTransition.None,
    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.card),
        contentAlignment = Alignment.Center,
    ) { content() }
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
