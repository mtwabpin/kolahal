// REVIEWED: no
package com.mtwabpin.kolahal.web

import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.WidgetParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

/** What a web card's page is given, what is read of what it says, and how often it may ask for something. */
class WebPageTest {
    // ---- the page ------------------------------------------------------------------------------

    @Test
    fun onlyItsOwnAddressIsAFile() {
        assertEquals("", WebPage.fileOf("http://plugin.invalid/"))
        assertEquals("", WebPage.fileOf("http://plugin.invalid/#step-2"))
        assertEquals("quiz.js", WebPage.fileOf("http://plugin.invalid/quiz.js?v=1"))
        for (url in listOf(
            "https://plugin.invalid/", "http://plugin.invalid.example/", "http://plugin.invalid:80/a.js", "http://a@plugin.invalid/",
            "http://example.com/http://plugin.invalid/", "file:///data/a.html", "content://a/b", "about:blank", "",
        )) assertNull(url, WebPage.fileOf(url))
        // What is asked for by a path is no name of a plugin's file.
        for (path in listOf("../a.js", "a/b.js", "%2e%2e/a.js", "a.js/", "A.js")) {
            assertFalse(path, PluginPack.isWeb(WebPage.fileOf(WebPage.ROOT + path)!!))
        }
    }

    /** Nothing but the page's own files, and no directive that would let something else in. */
    @Test
    fun thePolicyNamesNoOtherPlace() {
        val policy = WebPage.HEADERS.getValue("Content-Security-Policy").split("; ").associate { it.substringBefore(' ') to it.substringAfter(' ') }
        assertEquals("'none'", policy["default-src"])
        assertEquals("'none'", policy["form-action"])
        assertEquals("'none'", policy["base-uri"])
        assertEquals("allow-scripts", policy["sandbox"])
        // What isn't here has default-src's nothing: connections, frames, workers, media, objects and manifests.
        assertEquals(setOf("default-src", "script-src", "style-src", "img-src", "font-src", "form-action", "base-uri", "sandbox"), policy.keys)
        for ((name, places) in policy - "sandbox") for (place in places.split(' ')) {
            assertTrue("$name $place", place in setOf("'none'", "'unsafe-inline'", "http://plugin.invalid", "data:"))
        }
    }

    /** Data is a string in a script: nothing in it ends the script or the string. */
    @Test
    fun dataCantLeaveItsString() {
        val data = """{"a":"</script><script>x()</script><!--","b":"\"\\ '`${'$'}{x} ${"\u2028"}"}"""
        val quoted = WebPage.quoted(data)
        assertFalse('<' in quoted)
        assertFalse('\u2028' in quoted)
        assertEquals(data, Json.decode(quoted))
        val page = WebPage.of("<p>Hi</p>", "", data)
        assertEquals("only Kolahal's own script ends", 1, Regex("</script>").findAll(page).count())
        assertTrue(page.startsWith("<!doctype html>"))
        assertTrue(page.endsWith("\n<p>Hi</p>"))
        assertTrue("data:read(\"null\")" in WebPage.of("", "", null))
    }

    @Test
    fun theThemeIsVariables() {
        val css = WebPage.css(mapOf("text" to "#112233ff", "card" to "#000000ff"), dark = true)
        assertTrue(css, css.startsWith(":root{--text:#112233ff;--card:#000000ff;"))
        assertTrue("color-scheme:dark" in css)
        assertTrue("color-scheme:light" in WebPage.css(emptyMap(), dark = false))
    }

    @Test
    fun aFilesTypeIsItsEndings() {
        assertEquals("text/html", WebPage.type(""))
        assertEquals("text/html", WebPage.type("lesson.html"))
        assertEquals("text/css", WebPage.type("lesson.css"))
        assertEquals("text/javascript", WebPage.type("quiz.js"))
        assertEquals("image/svg+xml", WebPage.type("circle.svg"))
    }

    @Test
    fun theVersionIsTheUserAgents() {
        val agent = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"
        assertEquals(131, WebPage.chrome(agent))
        assertEquals(0, WebPage.chrome("Mozilla/5.0"))
        assertEquals(0, WebPage.chrome(""))
    }

    // ---- what it says --------------------------------------------------------------------------

    @Test
    fun whatItSaysIsRead() {
        assertEquals(WebSaid.Run("answer 80"), WebSaid.read("""{"run":"answer 80"}"""))
        assertEquals(WebSaid.Run(""), WebSaid.read("""{"run":""}"""))
        assertEquals(WebSaid.Height(312), WebSaid.read("""{"height":312}"""))
        assertEquals(WebSaid.Height(1_000_000), WebSaid.read("""{"height":1e300}"""))
        assertEquals(WebSaid.Height(0), WebSaid.read("""{"height":-5}"""))
        assertEquals(WebSaid.Hush, WebSaid.read("""{"hush":true}"""))
        assertEquals(WebSaid.Hold(sideways = true, upDown = null), WebSaid.read("""{"hold":[1,100000,0]}"""))
        assertEquals(WebSaid.Hold(sideways = true, upDown = 40..240), WebSaid.read("""{"hold":[3,40,240]}"""))
        // The longest args, each character as JSON's longest escape.
        val longest = "\\u0001".repeat(WidgetParser.MAX_ARGS)
        assertEquals(WidgetParser.MAX_ARGS, (WebSaid.read("""{"run":"$longest"}""") as WebSaid.Run).args.length)
    }

    @Test
    fun anythingElseIsNothing() {
        for (text in listOf(
            null, "", "run", "[]", "1", "null", "{}", "{", """{"run":1}""", """{"run":null}""", """{"run":["a"]}""", """{"run":"a","height":1}""",
            """{"url":"https://example.com"}""", """{"height":"9"}""", """{"height":null}""", """{"hold":[4,0,9]}""", """{"hold":3}""", """{"hold":[3]}""",
            """{"hold":[3,"0",9]}""", """{"hold":[3,0,null]}""", """{"hold":true}""",
            """{"run":"${"a".repeat(WidgetParser.MAX_ARGS + 1)}"}""", " ".repeat(WebSaid.MAX_LENGTH) + """{"run":"a"}""",
        )) assertNull(text?.take(60), WebSaid.read(text))
    }

    // ---- its drags up and down -----------------------------------------------------------------

    @Test
    fun aTallPageKeepsTheDragsOfWhatIsSmall() {
        val drags = WebDrags()
        assertTrue("a card with room beside it keeps all", drags.keeps(at = 300, thing = 0..600, tall = 600, top = 100, window = 800))
        assertTrue("a graph in a long lesson", drags.keeps(at = 300, thing = 200..500, tall = 1_500, top = 0, window = 800))
        assertTrue("and again", drags.keeps(at = 400, thing = 200..500, tall = 1_500, top = 0, window = 800))
        assertTrue("the next one, further down", drags.keeps(at = 1_100, thing = 1_000..1_300, tall = 1_500, top = -800, window = 800))
        assertFalse("nearly the whole page", WebDrags().keeps(at = 300, thing = 0..1_500, tall = 1_500, top = 0, window = 800))
        assertFalse("something that isn't under the finger", WebDrags().keeps(at = 700, thing = 200..500, tall = 1_500, top = 0, window = 800))
    }

    /** A page that names something small under every touch, wherever it is, soon gets no more: the list scrolls again. */
    @Test
    fun aPageThatLiesAboutItKeepsAPartAlone() {
        for (reach in listOf(1, 100, 199)) {
            val drags = WebDrags()
            val kept = (0 until 800 step 40).count { drags.keeps(at = it, thing = it - reach..it + reach, tall = 1_600, top = 0, window = 800) }
            assertTrue("$reach: $kept of 20 places", kept in 1..15)
        }
    }

    // ---- how often -----------------------------------------------------------------------------

    @Test
    fun aTouchPaysForOneThingSoonAfterIt() {
        val gate = WebGate()
        assertFalse("no touch yet", gate.spend(5_000))
        gate.touched(10_000)
        assertTrue(gate.spend(10_400))
        assertFalse("spent", gate.spend(10_401))
        gate.touched(20_000)
        assertFalse("too late", gate.spend(20_000 + WebGate.CREDIT_MS + 1))
        assertFalse(gate.spend(20_001))
    }

    /** To speak, one touch counts until the page loads again, whatever else it paid for. */
    @Test
    fun aTouchIsRememberedUntilThePageLoadsAgain() {
        val gate = WebGate()
        assertFalse(gate.touched)
        gate.touched(1_000)
        assertTrue(gate.spend(1_001))
        assertTrue(gate.touched)
        gate.loads()
        assertFalse(gate.touched)
    }

    @Test
    fun aFloodIsCounted() {
        val gate = WebGate()
        repeat(WebGate.MAX_SECOND) { assertFalse(gate.floods(1_000L + it)) }
        assertTrue(gate.floods(1_999))
        assertFalse("another second", gate.floods(2_000))
    }

    @Test
    fun itsHeightHasLimitsAndComesToRest() {
        val gate = WebGate()
        assertEquals(WebGate.MIN_HEIGHT, gate.height(0))
        assertEquals(WebGate.MAX_HEIGHT, gate.height(90_000))
        repeat(WebGate.MAX_HEIGHTS - 2) { assertEquals(300, gate.height(300)) }
        assertNull(gate.height(301))
        gate.touched(1)
        assertEquals(301, gate.height(301))
        repeat(WebGate.MAX_HEIGHTS) { gate.height(300) }
        gate.fresh()
        assertEquals(302, gate.height(302))
    }

    @Test
    fun onlyAnHttpsLinkOpens() {
        assertTrue(WebGate.opens("https://example.com/a"))
        for (url in listOf("http://example.com", "intent://a#Intent;end", "tel:1", "market://a", "javascript:x()", "file:///a", "data:text/html,a", "")) {
            assertFalse(url, WebGate.opens(url))
        }
        assertFalse(WebGate.opens("https://example.com/" + "a".repeat(2_000)))
    }

    // ---- the process ---------------------------------------------------------------------------

    private val android = "http://schemas.android.com/apk/res/android"
    private val manifest by lazy {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(sourceFile("src/main/AndroidManifest.xml"))
    }

    private fun all(tag: String) = manifest.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } }

    /** The web cards' process alone has no internet, and every process a component names is listed: one that isn't stops the install. */
    @Test
    fun onlyItsProcessIsWithoutInternet() {
        val processes = all("process").associate { p ->
            val denied = p.getElementsByTagName("deny-permission")
            p.getAttributeNS(android, "process") to (0 until denied.length).map { (denied.item(it) as org.w3c.dom.Element).getAttributeNS(android, "name") }
        }
        assertEquals(mapOf(":web" to listOf("android.permission.INTERNET")), processes.filterValues { it.isNotEmpty() })
        assertTrue("\${applicationId}" in processes)
        val named = listOf("activity", "activity-alias", "service", "receiver", "provider").flatMap(::all)
            .map { it.getAttributeNS(android, "process") }.filter { it.isNotEmpty() }.toSet()
        assertEquals(emptySet<String>(), named - processes.keys)
        val service = all("service").single { it.getAttributeNS(android, "name") == ".web.WebCardService" }
        assertEquals(":web", service.getAttributeNS(android, "process"))
        assertEquals("false", service.getAttributeNS(android, "exported"))
    }

    /** No code hands the page an object, reads files for it or lets it be debugged in a release. And no other file makes a WebView. */
    @Test
    fun theWebViewKeepsItsLimits() {
        val service = sourceFile("src/main/java/com/mtwabpin/kolahal/web/WebCardService.kt").readText()
        for (line in listOf(
            "blockNetworkLoads = true", "allowFileAccess = false", "allowContentAccess = false", "domStorageEnabled = false", "safeBrowsingEnabled = false",
            "setAcceptCookie(false)", "setGeolocationEnabled(false)", "setWebContentsDebuggingEnabled(BuildConfig.DEBUG)", "if (!offline()) service.never = true", "if (service.never) return false",
        )) assertTrue(line, line in service)
        val others = sourceFile("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .filter { f -> f.readLines().any { !it.trimStart().startsWith("*") && ("addJavascriptInterface" in it || "android.webkit.WebView" in it) } }
            .map { it.name }.toList()
        assertEquals(listOf("WebCardService.kt"), others)
        assertFalse("addJavascriptInterface" in service)
    }
}
