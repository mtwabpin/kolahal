// REVIEWED: no
package com.mtwabpin.kolahal.web

import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetParser
import java.util.BitSet

/**
 * A web card's page as text: what Kolahal puts before the plugin's HTML, the headers it is served with, and the types
 * of its files. Pure, so JVM tests cover it.
 * - The page has an address of its own, [ROOT], which no network has: the service answers for it itself
 *   ([WebCardService]). It is http and not https, as a page that isn't secure has no service workers, clipboard,
 *   camera, microphone, location, sensors or notifications to ask for.
 * - [HEADERS] let it load its own files alone. `sandbox` gives it an origin of its own that nothing shares, so it has no
 *   storage and no cookies, and opens no window, form, dialog or download. So two plugins' pages can't reach each other either.
 */
internal object WebPage {
    private const val HOST = "plugin.invalid"
    const val ROOT = "http://$HOST/"

    /** The first Chrome that draws MathML and has all that [head] uses. An older WebView shows the card's words. */
    const val MIN_CHROME = 109

    private val POLICY = listOf(
        "default-src 'none'",
        "script-src 'unsafe-inline' http://$HOST",
        "style-src 'unsafe-inline' http://$HOST",
        "img-src http://$HOST data:",
        "font-src data:",
        "form-action 'none'",
        "base-uri 'none'",
        "sandbox allow-scripts",
    ).joinToString("; ")

    val HEADERS: Map<String, String> = mapOf(
        "Content-Security-Policy" to POLICY,
        "Permissions-Policy" to "camera=(), microphone=(), geolocation=(), fullscreen=(), autoplay=(), usb=(), accelerometer=(), gyroscope=()",
        "Referrer-Policy" to "no-referrer",
        "X-Content-Type-Options" to "nosniff",
        "X-DNS-Prefetch-Control" to "off",
        "Cache-Control" to "no-store",
        // The page's origin is none's, so a module script of its own is from another one.
        "Access-Control-Allow-Origin" to "*",
    )

    /** The file of the page's that [url] names: "" for the page itself, null for an address that isn't its own. */
    fun fileOf(url: String): String? =
        if (url.startsWith(ROOT)) url.removePrefix(ROOT).substringBefore('#').substringBefore('?') else null

    /** The type a web file is served with, by the ending of its [name]. */
    fun type(name: String): String = when (name.substringAfterLast('.')) {
        "css" -> "text/css"
        "js" -> "text/javascript"
        "svg" -> "image/svg+xml"
        else -> "text/html"
    }

    /** The version of Chrome that [agent], a WebView's user agent, names; 0 for none. */
    fun chrome(agent: String): Int = Regex("Chrome/(\\d{1,4})").find(agent)?.groupValues?.get(1)?.toInt() ?: 0

    /** The whole page: Kolahal's [head] with the theme's [css] and the [data] (JSON, or null), then the plugin's [html]. */
    fun of(html: String, css: String, data: String?): String =
        "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<style id=\"kolahal\">$css</style><script>${script(data)}</script>\n$html"

    /**
     * The theme as the page has it: CSS variables, and a small style of elements for a page without one of its own.
     * [colors] are by the variable's name, each a CSS color. The text's size follows the phone's font size, by the
     * WebView's own zoom of text.
     */
    fun css(colors: Map<String, String>, dark: Boolean): String {
        val vars = colors.entries.joinToString("") { "--${it.key}:${it.value};" }
        return ":root{$vars--font:system-ui,sans-serif;--mono:monospace;--text-size:16px;color-scheme:${if (dark) "dark" else "light"}}$STYLE"
    }

    private val STYLE = """
        html{background:var(--card);color:var(--text);accent-color:var(--accent);font:var(--text-size)/1.5 var(--font);overflow:hidden}
        body{margin:0;padding:16px;overflow-wrap:break-word}
        h1,h2,h3{font-weight:500;line-height:1.25;margin:1em 0 .5em}
        body>:first-child{margin-top:0}
        body>:last-child{margin-bottom:0}
        a{color:var(--accent)}
        img,svg,canvas{max-width:100%}
        table{border-collapse:collapse}
        td,th{border-bottom:1px solid var(--line);padding:8px;text-align:start}
        pre,code{font-family:var(--mono)}
        pre{overflow-x:auto}
        button{background:var(--accent);color:var(--on-accent);border:0;border-radius:24px;font:inherit;min-height:48px;padding:0 20px}
        input[type=range]{width:100%;min-height:48px;margin:0}
    """.trimIndent().replace("\n", "")

    /**
     * The code before the page's own: `kolahal`, the page's height as it changes, and which way a drag under the finger is
     * the page's ([WebSaid.Hold]). What it sends is checked as it comes ([WebSaid.read]), as the page can send the same.
     * Each `get`, `set`, `query` and `speak` is a promise that its answer keeps ([WebAnswer]). One that home would never read, or that is
     * one too many, breaks at once. `hush` is sent only while a `speak` waits, as it has nothing to stop otherwise.
     * The rest is for a page that means well: its sound stops while it is hidden, a link opens outside
     * whatever its target, and a field that needs a keyboard or a list to pick from, which a card doesn't have, does nothing.
     */
    private fun script(data: String?): String = """
        (()=>{
        let port,waiting=[],last=0;
        const asks=new Map();let asked=0,speaks=0;
        const send=m=>{const s=JSON.stringify(m);if(m.ask&&s.length>${WebAsk.MAX_LENGTH})return false;
        if(port)port.postMessage(s);else if(m.ask||waiting.length-asks.size<20)waiting.push(s);return true};
        const ask=(name,...a)=>new Promise((given,refused)=>{
        if(asks.size>=${WebLimits.MAX_WAITING})throw new Error('kolahal.'+name+': over ${WebLimits.MAX_WAITING} calls are waiting for their answer');
        if(!send({ask:[++asked,name,...a]}))throw new Error('kolahal.'+name+': too much for one call');
        asks.set(asked,[given,refused])});
        const read=s=>{try{return JSON.parse(s)}catch(e){return null}};
        const k={data:read(${quoted(data ?: "null")}),ondata:null,run(args){
        const s=String(args??'');
        if(s.length>${WidgetParser.MAX_ARGS})throw new RangeError('kolahal.run: args is over ${WidgetParser.MAX_ARGS} characters');
        send({run:s})},
        async get(key){return ask('get',String(key))},
        async set(key,value){
        if(typeof value==='object'&&value!==null)throw new TypeError('kolahal.set: the value is not a text\nUse JSON.stringify');
        return ask('set',String(key),value==null?null:String(value))},
        async query(sql,values){
        if(values!=null&&!Array.isArray(values))throw new TypeError('kolahal.query: the values are not a list');
        return ask('query',String(sql),values??[])},
        async speak(text,language){
        speaks++;
        try{return await ask('speak',String(text??''),language==null?null:String(language))}finally{speaks--}},
        hush(){if(speaks)send({hush:true})}};
        Object.defineProperty(window,'kolahal',{value:k});
        addEventListener('message',e=>{
        if(port||!e.ports[0])return;
        port=e.ports[0];
        port.onmessage=e=>{const m=read(e.data)||{};
        if(m.answer){const [id,ok,value]=m.answer,a=asks.get(id);asks.delete(id);if(a)ok?a[0](value):a[1](new Error(value))}
        if(m.css)document.getElementById('kolahal').textContent=m.css;
        if('data' in m){k.data=read(m.data);if(typeof k.ondata==='function')k.ondata(k.data)}};
        waiting.forEach(s=>port.postMessage(s));waiting=[]});
        const root=document.documentElement;
        new ResizeObserver(()=>{const h=Math.ceil(root.getBoundingClientRect().height);if(h!==last){last=h;send({height:h})}}).observe(root);
        addEventListener('touchstart',e=>{
        let hold=0,top=1e5,bottom=0;
        for(let n=e.target;n instanceof Element;n=n.parentElement){
        const s=getComputedStyle(n),t=s.touchAction;
        if(t==='none'||t==='pan-x'){const b=n.getBoundingClientRect();hold|=2;top=Math.min(top,b.top);bottom=Math.max(bottom,b.bottom)}
        if(t==='none')hold|=1;
        if(t==='pan-y'||n.matches('input[type=range]')||n.scrollWidth>n.clientWidth&&/auto|scroll/.test(s.overflowX))hold|=1}
        send({hold:[hold,Math.floor(top),Math.ceil(bottom)]})},{capture:true,passive:true});
        const near=(e,s)=>e.target instanceof Element?e.target.closest(s):null;
        for(const on of ['mousedown','click'])addEventListener(on,e=>{
        near(e,'a[target]')?.removeAttribute('target');
        if(near(e,'select,textarea,input:not([type=range],[type=checkbox],[type=radio],[type=button])'))e.preventDefault()},true);
        document.execCommand=()=>false;
        const sounds=new Set(),held=new Set();
        for(const n of ['AudioContext','webkitAudioContext']){const A=window[n];
        if(A)window[n]=class extends A{constructor(...a){super(...a);sounds.add(this)}}}
        document.addEventListener('visibilitychange',()=>{
        if(document.hidden)sounds.forEach(s=>{if(s.state==='running'){held.add(s);s.suspend()}else if(s.state==='closed')sounds.delete(s)});
        else{held.forEach(s=>{if(s.state!=='closed')s.resume()});held.clear()}});
        })()
    """.trimIndent()

    /** [text] as a JavaScript string in a page's script: with no `<`, so nothing in it ends the script. */
    internal fun quoted(text: String): String = buildString(text.length + 2) {
        append('"')
        for (c in text) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' || c == '<' || c == '\u2028' || c == '\u2029' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}

/** What a page said through its port. Anyone's code can send it, so [read] checks its shape and its size. */
internal sealed interface WebSaid {
    /** `kolahal.run(args)`. */
    data class Run(val args: String) : WebSaid

    /** How tall the page is, in dp. */
    data class Height(val dp: Int) : WebSaid

    /**
     * The touch that began is on something that takes a drag of its own: [sideways], or up and down, which [upDown] then
     * says where: from its top to its bottom in the page, in dp ([WebDrags]).
     */
    data class Hold(val sideways: Boolean, val upDown: IntRange?) : WebSaid

    /** `kolahal.hush()`. */
    data object Hush : WebSaid

    /** `kolahal.get`, `set`, `query` or `speak`. The page knows it by [id]. */
    data class Ask(val id: Int, val ask: WebAsk) : WebSaid

    companion object {
        /** The longest message read: the longest args, each character as an escape of six, and the words around them. */
        const val MAX_LENGTH = WidgetParser.MAX_ARGS * 6 + 50

        /** Whether [text] is an [Ask], by how the page's own `kolahal` writes one. It may be longer, and is counted apart ([WebGate.floods]). */
        fun asks(text: String?): Boolean = text != null && text.startsWith("{\"ask\":")

        /** [text] as one of these, or null for anything else. */
        fun read(text: String?): WebSaid? {
            if (text == null || text.length > if (asks(text)) WebAsk.MAX_LENGTH else MAX_LENGTH) return null
            val said = runCatching { Json.decode(text) as? Map<*, *> }.getOrNull()?.entries?.singleOrNull() ?: return null
            val value = said.value
            return when (said.key) {
                "run" -> (value as? String)?.takeIf { it.length <= WidgetParser.MAX_ARGS }?.let(::Run)
                "height" -> (value as? Number)?.toDouble()?.takeIf { it.isFinite() }?.let { Height(it.coerceIn(0.0, 1e6).toInt()) }
                "hold" -> (value as? List<*>)?.map { (it as? Number)?.toDouble()?.coerceIn(0.0, 1e6)?.toInt() ?: return null }
                    ?.takeIf { it.size == 3 && it[0] in 0..3 }?.let { (way, top, bottom) -> Hold(way and 1 != 0, (top..bottom).takeIf { way and 2 != 0 }) }
                "hush" -> Hush.takeIf { value == true }
                "ask" -> (value as? List<*>)?.takeIf { it.size > 1 }?.let { of ->
                    val id = of[0] as? Int ?: return null
                    WebAsk.read(of.drop(1))?.let { Ask(id, it) }
                }
                else -> null
            }
        }
    }
}

/**
 * Which drags up and down a tall page may keep from the list around it. A card of up to three quarters of the window
 * keeps all it asks for: there is room beside it. In a taller one only what is itself small does, at most half the
 * window. A page can say what it likes about that, so what it was given is remembered: never more than three quarters
 * of what is in view, and a drag anywhere else scrolls. All in dp, from the card's top.
 */
internal class WebDrags {
    private var given = BitSet()

    /** Whether the page [tall] dp tall keeps the drag that began [at], on [thing]. The card's top is at [top] in the window, [window] tall. */
    fun keeps(at: Int, thing: IntRange, tall: Int, top: Int, window: Int): Boolean {
        val most = window * 3 / 4
        if (tall <= most) return true
        if (at !in thing || thing.last - thing.first > window / 2) return false
        // Something tiny counts as a finger's width: a page that names a dot under each touch runs out of them soon.
        val next = (given.clone() as BitSet).apply { set(minOf(thing.first, at - FINGER).coerceAtLeast(0), maxOf(thing.last, at + FINGER) + 1) }
        val from = (-top).coerceAtLeast(0)
        if (next.get(from, maxOf(from, window - top)).cardinality() > most) return false
        given = next
        return true
    }

    private companion object {
        const val FINGER = 48
    }
}

/**
 * What one page may do, and how often. The times are in milliseconds of one clock.
 * - A run or a link needs a touch in the page just before it. One touch pays for one of them ([spend]).
 * - To speak it needs one touch since it loaded ([touched]), so one that merely opened says nothing.
 * - A page that sends more than [MAX_SECOND] messages in a second is stopped ([floods]). Of asks ([WebAsk]) it is
 *   [MAX_ASKS]: home answers fewer ([WebLimits]), and a page that hears so has time to stop.
 * - Its height changes up to [MAX_HEIGHTS] times after a touch or new data ([height]): one that grows with its own
 *   room (`height: 110vh`) comes to rest.
 */
internal class WebGate {
    private var touchedAt: Long? = null
    private var second = 0L
    private var messages = 0
    private var asks = 0
    private var heights = 0

    /** The page was touched since it loaded. */
    var touched = false
        private set

    /** A finger lifted in the page, or a screen reader's click on something in it. */
    fun touched(now: Long) {
        touchedAt = now
        touched = true
        heights = 0
    }

    /** The page loads, also when it does so itself. */
    fun loads() {
        touched = false
    }

    /** New data came: the page may take its height again. */
    fun fresh() {
        heights = 0
    }

    fun spend(now: Long): Boolean {
        val at = touchedAt ?: return false
        touchedAt = null
        return now - at in 0..CREDIT_MS
    }

    fun floods(now: Long, ask: Boolean = false): Boolean {
        if (now / 1000 != second) {
            second = now / 1000
            messages = 0
            asks = 0
        }
        return if (ask) ++asks > MAX_ASKS else ++messages > MAX_SECOND
    }

    /** The height the card takes for a page [dp] tall. Null when it has changed too often. */
    fun height(dp: Int): Int? = if (++heights > MAX_HEIGHTS) null else dp.coerceIn(MIN_HEIGHT, MAX_HEIGHT)

    companion object {
        const val CREDIT_MS = 1_000L
        const val MAX_SECOND = 100
        const val MAX_ASKS = 1_000
        const val MAX_HEIGHTS = 60
        const val MIN_HEIGHT = 48

        /** The tallest a web card gets, in dp. What is under that isn't shown. */
        const val MAX_HEIGHT = 1_200

        /** Whether a page's link [url] may open: https, and no longer than a tap's link. */
        fun opens(url: String): Boolean = WidgetJson.isHttps(url) && url.length <= WidgetJson.MAX_LINK
    }
}
