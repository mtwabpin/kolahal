// LAST_UPDATED: [2026-12-25 Fri 00:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.ListedShader
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.SharedShaderLists
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.searchList
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.InstallAsks
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScriptActions
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Get more, from the list kept from the last download and code handed to the screen as if downloaded: plugins and shaders
 * in one list, its filters and its search, their sheets, and installing, updating, replacing and uninstalling one.
 * Nothing goes online.
 */
@RunWith(AndroidJUnit4::class)
class GetMoreScreenTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders(emptyList())

    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    /** Keeps the list that was there, and answers for the network. */
    @get:Rule
    val lists = SharedShaderLists()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val catalog = ScriptCatalog(app)

    private val config = Config.get(app)

    /** Where ScriptCatalog keeps the list it downloaded. */
    private val cacheFile = File(app.filesDir, "script-catalog.json")

    private val tide = Shared(
        "gstide",
        ScriptLang.LUA,
        "Tide times",
        "The next high and low tide",
        "ann",
        "1.0",
        listOf("sea", "weather"),
        code = "-- @command\n-- @desc The next high and low tide\nlog(\"high tide at 14:02\")\n",
        command = true,
    )
    private val tideNext =
        tide.copy(version = "1.1", code = tide.code + "log(\"low tide at 20:15\")\n")
    private val joke = Shared(
        "gsjoke",
        ScriptLang.JS,
        "Joke of the day",
        "A joke each morning",
        "bo",
        "2.1",
        listOf("fun"),
        code = "// @every 1d\nlog('knock knock')\n",
        every = 1440,
        at = listOf("07:00"),
        on = listOf("unlock"),
    )
    private val clip = Shared(
        "gsclip",
        ScriptLang.LUA,
        "Clipboard cleaner",
        "Trims what you copy",
        "cy",
        "0.3",
        listOf("tools"),
        code = "-- @uses clipboard\nlocal s = clipboard.get()\n",
        uses = listOf("clipboard"),
    )

    /** One that reads the clipboard and uses the internet. */
    private val clipWeb = Shared(
        "gsclipweb",
        ScriptLang.LUA,
        "Clipboard to the web",
        "Looks up what you copy",
        "cy",
        "0.1",
        listOf("tools"),
        code = "-- @uses internet, clipboard\nif false then log(http.get('https://example.com').body) end\n",
        uses = listOf("internet", "clipboard"),
    )
    private val newer = Shared(
        "gsnewer",
        ScriptLang.LUA,
        "From the future",
        "Needs a newer Kolahal",
        "di",
        "1.0",
        emptyList(),
        code = "log(1)\n",
        requires = "99.0"
    )
    private val taken = Shared(
        "help",
        ScriptLang.LUA,
        "Help me",
        "Its name is a command's",
        "ed",
        "1.0",
        emptyList(),
        code = "log(2)\n"
    )

    // A source of one's own, as `owner/name`. Its list is kept as if read a moment ago.
    private val other = (ScriptSources.parse("gsowner/gsscripts") as ScriptSources.Parsed.Ok).source
    private val tideOther = tide.copy(
        title = "Tide tables",
        desc = "High and low water, another way",
        author = "gu",
        code = tide.code + "-- tables\n"
    )
    private val moon = Shared(
        "gsmoon",
        ScriptLang.LUA,
        "Moon phase",
        "Tonight's moon",
        "gu",
        "1.0",
        listOf("sky"),
        code = "log('full moon')\n"
    )

    @After
    fun tearDown() {
        InstallAsks.clear()
        // Adding it first makes sure its list is forgotten too, also when the test only kept its list.
        catalog.add(other)
        catalog.remove(other.name)
        listOf(tide, joke, clip, clipWeb, newer, moon).forEach { s ->
            scripts.byName(s.name)?.let { scripts.delete(it.id) }
            catalog.forget(s.name)
        }
        Shaders.remove(app, ownShader.name)
    }

    private val shaderCode = "uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    private val glow = ListedShader(
        "gz-glow", "Soft glow", "A glow around text", "ann", "1.0", shaderCode, listOf("soft", "light")
    )
    private val glowNext = glow.copy(version = "1.1", code = "$shaderCode\n// brighter")
    private val storm = ListedShader(
        "gz-storm", "Night storm", "Drops and thunder", "bo", "2.0", "$shaderCode\n// storm",
        listOf("weather"), animated = true
    )
    private val ownShader = ListedShader("gz-own", "Own", "A name of yours", "ed", "1.0", "$shaderCode\n// theirs")

    /** A script in the shared list, with the code the list's checksum is for. */
    private data class Shared(
        val name: String,
        val lang: ScriptLang,
        val title: String,
        val desc: String,
        val author: String,
        val version: String,
        val tags: List<String>,
        val code: String,
        val command: Boolean = false,
        val every: Int? = null,
        val at: List<String> = emptyList(),
        val on: List<String> = emptyList(),
        val uses: List<String> = emptyList(),
        val requires: String? = null,
    ) {
        val sha: String = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val file = "$name.${lang.ext}"

        fun json() = JSONObject().apply {
            put("name", name); put("lang", lang.ext); put("path", "scripts/$name/$file")
            put("title", title); put("desc", desc); put("author", author); put("version", version)
            put("tags", JSONArray(tags)); put("uses", JSONArray(uses)); put(
            "on",
            JSONArray(on)
        ); put("at", JSONArray(at))
            put("command", command); every?.let {
            put(
                "every",
                it
            )
        }; requires?.let { put("requires", it) }
            put("sha256", sha)
        }

        fun entry() = ScriptCatalog.Entry(
            name,
            lang,
            "scripts/$name/$file",
            title,
            desc,
            author,
            version,
            tags,
            uses,
            on,
            command,
            every,
            at,
            requires,
            sha
        )
    }

    /** The list as last downloaded a moment ago: kept for an hour, so it is read without going online. */
    private fun listed(vararg shared: Shared) {
        catalog.keep(ScriptSources.DEFAULT, json(*shared))
        assertEquals(shared.map { it.name }, catalog.cached()?.map { it.name })
    }

    private fun json(vararg shared: Shared, shaders: List<ListedShader> = emptyList()) =
        JSONObject().put("format", 1).put("scripts", JSONArray(shared.map { it.json() }))
            .put("shaders", JSONArray(shaders.map { it.json() })).toString()

    /** [plugins] and [shaders] in one list, as [listed]. */
    private fun listedBoth(plugins: List<Shared>, shaders: List<ListedShader>) {
        // The shaders' files, and their names to clean up after.
        lists.serve(*shaders.toTypedArray())
        catalog.keep(ScriptSources.DEFAULT, json(*plugins.toTypedArray(), shaders = shaders))
        assertEquals(shaders.map { it.name }, catalog.cachedShaders().map { it.name })
    }

    /** [source]'s list as read a moment ago, and [source] added. */
    private fun listedIn(source: ScriptSources.Source, vararg shared: Shared) {
        catalog.keep(source, json(*shared))
        catalog.add(source)
        assertEquals(shared.map { it.name }, catalog.cached(source)?.map { it.name })
    }

    /** Saves [node] as [file] in the app's external files, under sources-shots, to look at. */
    private fun shot(node: SemanticsNodeInteraction, file: String) {
        val out = checkNotNull(app.getExternalFilesDir("sources-shots")) { "no external files" }
        File(out, file).outputStream().use {
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** The page as Get plugins opens it, or as Get shaders does ([kind]); [downloaded] code is there as if fetched for the sheet. */
    private fun show(
        vararg downloaded: Shared,
        kind: SharedKind = SharedKind.PLUGIN,
        shaders: List<ListedShader> = emptyList(),
        direction: LayoutDirection = LayoutDirection.Ltr,
        restoring: StateRestorationTester? = null,
    ): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            val code = vm.scriptActions.sharedCode
            downloaded.forEach { code[it.sha] = it.code }
            shaders.forEach { code[it.sha] = it.code }
            vm.openScreen(if (kind == SharedKind.PLUGIN) Screen.GET_SCRIPTS else Screen.GET_SHADERS)
        }
        val page: @Composable () -> Unit = {
            CompositionLocalProvider(LocalLayoutDirection provides direction) { GetMoreScreen(vm, kind) }
            // The questions before an install, as the window in front has them.
            WindowQuestions(vm, overHome = false)
        }
        if (restoring == null) compose.setContent(page) else restoring.setContent(page)
        compose.waitUntil(5_000) { vm.scriptActions.sharedScripts.value.let { !it.loading && it.sources.isNotEmpty() } }
        return vm
    }

    private fun row(title: String, vararg texts: String): SemanticsMatcher =
        texts.fold(hasText(title) and hasClickAction()) { m, t -> m and hasText(t) }

    /** What a screen reader says of where a row's script stands: the full sentence, not the short label. */
    private fun fullState(text: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    /** A chip under the search, by its label and count: "Installed · 2". */
    private fun chip(label: String): SemanticsMatcher =
        hasText(label) and hasClickAction() and hasAnyAncestor(hasTestTag(SHARED_CHIPS_TAG))

    /** No chip whose label starts with [label] ("Updates") shows. */
    private fun noChip(label: String) {
        compose.onAllNodes(hasText("$label ·", substring = true) and hasAnyAncestor(hasTestTag(SHARED_CHIPS_TAG)))
            .assertCountEquals(0)
    }

    /**
     * Taps the button [label] on a script's sheet once it can be tapped: a sheet's buttons wait for the script's code,
     * read off the main thread, and in a full run that can take a while.
     */
    private fun tapWhenEnabled(label: String) {
        val button = hasText(label) and hasClickAction() and isEnabled() and hasAnyAncestor(hasTestTag(SHARED_PAGER_TAG))
        compose.waitForNode(button, 15_000)
        compose.onNode(button).performScrollTo().performClick()
    }

    /** Each shared script by its title, with its file, how it runs, what it does and whether it can be installed. */
    @Test
    fun theListShowsEachScriptAndHowItRuns() {
        listed(tide, joke, newer, taken)
        show()
        compose.waitForNode(row("Help me", "help.lua", "Its name is a command's", "Name taken"))
        compose.waitForNode(row("Tide times", "gstide.lua · command", "The next high and low tide"))
        compose.waitForNode(
            row(
                "Joke of the day",
                "gsjoke.js · every 1d · daily 07:00 · on unlock",
                "A joke each morning"
            )
        )
        compose.waitForNode(
            row(
                "From the future",
                "gsnewer.lua",
                "Needs a newer Kolahal",
                "Needs 99.0"
            )
        )
        compose.onNodeWithText("Plugins and shaders, shared in ${ScriptCatalog.SOURCE} on GitHub").assertExists()
    }

    /** Kolahal's own plugins are shared as any other. Its templates are left out, as New plugin has them. */
    @Test
    fun templatesAreLeftOut() {
        fun own(name: String, title: String) =
            Shared(name, ScriptLang.LUA, title, "By Kolahal", "Kolahal", "1.0", emptyList(), "log('$name')")
        catalog.keep(ScriptSources.DEFAULT, json(tide, own("gsown", "The weather here"), own("template-page", "Page template")))
        show()
        compose.waitForNode(row("Tide times", "gstide.lua · command", "The next high and low tide"))
        compose.onNodeWithText("The weather here").performScrollTo().assertExists()
        compose.onNodeWithText("Page template").assertDoesNotExist()
        assertEquals(listOf("gstide", "gsown"), catalog.listings().single().offered.map { it.name })
    }

    /**
     * The search matches names, authors and tags, every word: two words that each match a different
     * script find neither. Nothing found says so.
     */
    @Test
    fun theSearchMatchesNamesAuthorsAndTags() {
        listed(tide, joke)
        show()
        compose.waitForText("Tide times")
        compose.searchList("sea")
        compose.onNodeWithText("Tide times").assertExists()
        compose.onNodeWithText("Joke of the day").assertDoesNotExist()
        compose.searchList("bo fun")
        compose.onNodeWithText("Joke of the day").assertExists()
        compose.onNodeWithText("Tide times").assertDoesNotExist()
        compose.searchList("gstide weather")
        compose.onNodeWithText("Tide times").assertExists()
        compose.searchList("sea fun")
        compose.onNodeWithText("No plugin matches “sea fun”").assertExists()
        compose.onNodeWithText("Tide times").assertDoesNotExist()
        compose.onNodeWithText("Joke of the day").assertDoesNotExist()
        compose.searchList("zzqx")
        compose.onNodeWithText("No plugin matches “zzqx”").assertExists()
    }

    /** An empty list says nothing is shared yet. */
    @Test
    fun anEmptyListSaysSo() {
        catalog.keep(ScriptSources.DEFAULT, json())
        assertEquals(emptyList<ScriptCatalog.Entry>(), catalog.cached())
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread { vm = vms.terminal(app); vm.openScreen(Screen.GET_SCRIPTS) }
        compose.setContent { GetMoreScreen(vm, SharedKind.PLUGIN) }
        compose.waitForText("No plugins shared yet")
    }

    /**
     * A list that couldn't be read again says so in one sentence, still shows the plugins it had, and offers to try
     * again. A site's own answer, as "HTTP 503", isn't about the connection, so it is said as it is.
     */
    @Test
    fun aListThatCantBeReadSaysWhyAndShowsTheLastOne() {
        listed(tide)
        val vm = show()
        compose.waitForText("Tide times")
        fun failed(error: String) = compose.runOnUiThread {
            val shared = vm.scriptActions._shared
            shared.value = ScriptActions.SharedScripts(shared.value.sources.map { it.copy(error = error) })
        }
        failed(ScriptCatalog.UNREACHABLE)
        compose.waitForText("Can't reach GitHub. This is the list from before.")
        compose.onNodeWithText("Try again").assertExists()
        compose.onNodeWithText("Tide times").assertExists()
        failed("HTTP 503 from mtwabpin.github.io")
        compose.waitForText("Can't read ${ScriptCatalog.SOURCE}: HTTP 503 from mtwabpin.github.io")
        compose.onNodeWithText("Tide times").assertExists()
    }

    /** Offline with no list kept: one sentence and Try again, which shows the list once GitHub answers. */
    @Test
    fun offlineWithNoListSaysSoAndTriesAgain() {
        // The time of the last read stays, as when only the file is gone.
        listed(tide)
        cacheFile.delete()
        var offline = true
        val before = ScriptCatalog.reader
        ScriptCatalog.reader = { if (offline) throw java.net.UnknownHostException("no network") else json(tide).toByteArray() }
        try {
            lateinit var vm: TerminalViewModel
            compose.runOnUiThread { vm = vms.terminal(app); vm.openScreen(Screen.GET_SCRIPTS) }
            compose.setContent { GetMoreScreen(vm, SharedKind.PLUGIN) }
            compose.waitForText("Can't reach GitHub. Check your internet connection.")
            compose.onNodeWithText("No plugins shared yet").assertDoesNotExist()
            offline = false
            compose.onNodeWithText("Try again").performClick()
            compose.waitForText("Tide times")
        } finally {
            ScriptCatalog.reader = before
        }
    }

    /** A script's sheet says what it is, how it runs, what it uses and shows its code before Install. */
    @Test
    fun aScriptsSheetShowsItBeforeInstalling() {
        listed(tide)
        show(tide)
        compose.waitForText("Tide times")
        compose.onNodeWithText("Tide times").performClick()
        compose.waitForText("gstide.lua · v1.0 · by ann")
        compose.onNodeWithText("Runs: command").assertExists()
        compose.onNodeWithText("Uses: nothing private").assertExists()
        compose.onNodeWithText("Tags: sea, weather").assertExists()
        // The code is read for the sheet, behind Show code: once it's there, Install can be tapped.
        compose.onNodeWithText("Show code").performScrollTo().performClick()
        compose.waitForText(tide.code)
        compose.onNodeWithText(tide.code).performScrollTo().assertExists()
        compose.waitForNode(inSheet("Install") and isEnabled(), 15_000)
        assertTrue(scripts.byName(tide.name) == null)
    }

    /** [text] on the sheet's page, not on the list behind it. */
    private fun inSheet(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(SHARED_PAGER_TAG))

    /** Swipes the sheet to the left (to the next script) or to the right (to the one before). */
    private fun swipeSheet(left: Boolean) {
        compose.onNode(hasTestTag(SHARED_PAGER_TAG)).performTouchInput { if (left) swipeLeft() else swipeRight() }
        compose.waitForIdle()
    }

    /**
     * On a script's sheet a swipe left shows the next script of the list and where it is in it, a
     * swipe right the one before; the first has none before it. Each page is its script's whole sheet:
     * installing on one leaves the others as they were, and the sheet stays on the one installed.
     * Back closes the sheet from any page.
     */
    @Test
    fun aSwipeOnTheSheetShowsTheNextScript() {
        listed(tide, joke, moon)
        show(tide, joke, moon)
        compose.waitForText("Tide times")
        compose.onNode(hasText("Tide times") and hasClickAction()).performClick()
        compose.waitForNode(inSheet("1 of 3"))
        compose.onNode(inSheet("Tide times")).assertIsDisplayed()
        swipeSheet(left = true)
        compose.waitForNode(inSheet("2 of 3"))
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        compose.onNode(inSheet("gsjoke.js · v2.1 · by bo")).assertIsDisplayed()
        // Installed from the second page: the sheet stays on it, and only it offers Uninstall.
        // The pager keeps the pages beside the one shown: look inside one page.
        fun page(s: Shared) = hasAnyAncestor(hasTestTag(sharedPageTag("${ScriptCatalog.SOURCE}/${s.name}")))
        fun install(s: Shared) = hasText("Install") and hasClickAction() and isEnabled() and page(s)
        compose.waitForNode(install(joke), 15_000)
        compose.onNode(install(joke)).performScrollTo().performClick()
        compose.waitFor("the joke installed") { scripts.byName(joke.name) != null }
        compose.waitForNode(hasText("Uninstall") and hasClickAction() and page(joke))
        compose.onNode(inSheet("2 of 3")).assertIsDisplayed()
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        swipeSheet(left = false)
        compose.waitForNode(inSheet("1 of 3"))
        compose.onNode(inSheet("Tide times")).assertIsDisplayed()
        assertTrue("the tide not installed", scripts.byName(tide.name) == null)
        compose.waitForNode(install(tide), 15_000)
        // Nothing comes before the first.
        swipeSheet(left = false)
        Thread.sleep(500)
        compose.onNode(inSheet("1 of 3")).assertIsDisplayed()
        swipeSheet(left = true)
        compose.waitForNode(inSheet("2 of 3"))
        swipeSheet(left = true)
        compose.waitForNode(inSheet("3 of 3"))
        compose.onNode(inSheet("Moon phase")).assertIsDisplayed()
        androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitFor("the sheet closed") {
            compose.onAllNodes(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(hasText("Moon phase") and hasClickAction()).assertExists()
    }

    /**
     * In a right-to-left layout a swipe left on the sheet still shows the next script and a swipe
     * right the one before: left and right are the screen's, as on a feed item's preview. The page
     * itself is still laid out right to left: its title starts on the right.
     */
    @Test
    fun aSwipeOnTheSheetIsTheSameRightToLeft() {
        listed(tide, joke, moon)
        show(tide, joke, moon, direction = LayoutDirection.Rtl)
        compose.waitForText("Tide times")
        compose.onNode(hasText("Tide times") and hasClickAction()).performClick()
        compose.waitForNode(inSheet("1 of 3"))
        val pager = compose.onNode(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNode().boundsInRoot
        val title = compose.onNode(inSheet("Tide times")).fetchSemanticsNode().boundsInRoot
        assertTrue("the title starts on the right", title.left > pager.center.x)
        swipeSheet(left = true)
        compose.waitForNode(inSheet("2 of 3"))
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        swipeSheet(left = false)
        compose.waitForNode(inSheet("1 of 3"))
        compose.onNode(inSheet("Tide times")).assertIsDisplayed()
    }

    // ---- the button on each row --------------------------------------------------------

    /** The button on the row of [s] from [source]: Install, Update or Uninstall. */
    private fun rowButton(s: Shared, source: String = ScriptCatalog.SOURCE) = hasTestTag(rowButtonTag("$source/${s.name}"))

    private fun tapRow(s: Shared, source: String = ScriptCatalog.SOURCE) {
        compose.waitForNode(rowButton(s, source))
        compose.onNode(rowButton(s, source)).performClick()
    }

    /** [text] on the sheet that asks before an install. */
    private fun asked(text: String) = hasText(text, substring = true) and hasAnyAncestor(hasTestTag(INSTALL_SHEET_TAG))

    private fun noQuestion() {
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(INSTALL_SHEET_TAG)).assertCountEquals(0)
        assertTrue(InstallAsks.ask.value == null)
    }

    /**
     * One that asks for nothing: a tap on its row's Install installs it, on, with the timers it suggests, and opens nothing.
     * Undo on the message takes it off again.
     */
    @Test
    fun installOnARowTakesOneTap() {
        listed(tide, jokeOften)
        show(tide, jokeOften)
        tapRow(jokeOften)
        compose.waitForText("Installed gsjoke.js")
        noQuestion()
        compose.onNode(hasTestTag(SHARED_PAGER_TAG)).assertDoesNotExist()
        val s = scripts.byName(joke.name)!!
        assertTrue(s.enabled)
        assertEquals(360, s.intervalMin)
        assertEquals(listOf("08:00"), s.atTimes)
        compose.waitForNode(row("Joke of the day") and fullState("Installed"))
        compose.waitForNode(rowButton(joke) and hasText("Uninstall"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo takes it off") { scripts.byName(joke.name) == null }
        compose.waitForNode(rowButton(joke) and hasText("Install"))
        assertTrue("its record went too", catalog.installedFrom(joke.name) == null)
    }

    /** The buttons and the words in their place are of one width and end at one edge, each at least 48 dp to touch. */
    @Test
    fun theRowsButtonsLineUp() {
        catalog.install(joke.entry(), joke.code)
        catalog.install(moon.entry(), moon.code)
        listed(tide, jokeNext, moon)
        show()
        compose.waitForNode(rowButton(joke) and hasText("Update"))
        compose.waitForNode(rowButton(moon) and hasText("Uninstall"))
        val install = compose.onNode(rowButton(tide)).assertTouchHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        val update = compose.onNode(rowButton(joke)).fetchSemanticsNode().boundsInRoot
        val uninstall = compose.onNode(rowButton(moon)).assertTouchHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        for (other in listOf(update, uninstall)) {
            assertEquals(install.left, other.left, 1f)
            assertEquals(install.right, other.right, 1f)
        }
    }

    /** With the largest text the button is under the words, and still installs. */
    @Test
    fun withLargeTextTheButtonIsUnderTheWords() {
        listed(tide)
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.scriptActions.sharedCode[tide.sha] = tide.code
            vm.openScreen(Screen.GET_SCRIPTS)
        }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) { GetMoreScreen(vm, SharedKind.PLUGIN) }
        }
        compose.waitForNode(rowButton(tide))
        val desc = compose.onNode(hasText("The next high and low tide"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = compose.onNode(rowButton(tide)).fetchSemanticsNode().boundsInRoot
        assertTrue("$button is under $desc", button.top >= desc.bottom - 1f)
        tapRow(tide)
        compose.waitFor("installed") { scripts.byName(tide.name)?.enabled == true }
    }

    /** One that asks for something: Install opens one sheet that names it. Cancel installs nothing; agreeing installs it, on and allowed. */
    @Test
    fun installOnARowAsksOnceForAccess() {
        listed(clipWeb)
        show(clipWeb)
        tapRow(clipWeb)
        compose.waitForNode(asked("Install Clipboard to the web?"))
        for (item in clipWeb.uses) compose.onNode(hasText(ScriptAccess.label(item)) and hasAnyAncestor(hasTestTag(INSTALL_SHEET_TAG))).assertExists()
        compose.onNode(asked("This plugin can read your clipboard and use the internet.")).assertExists()
        compose.onNode(hasTestTag(INSTALL_CANCEL_TAG)).performClick()
        compose.waitFor("the sheet closed") { InstallAsks.ask.value == null }
        assertTrue(scripts.byName(clipWeb.name) == null)

        tapRow(clipWeb)
        compose.waitForNode(hasTestTag(INSTALL_AGREE_TAG) and hasText("Allow and install"))
        compose.onNode(hasTestTag(INSTALL_AGREE_TAG)).performClick()
        compose.waitForText("Installed gsclipweb.lua")
        noQuestion()
        val s = scripts.byName(clipWeb.name)!!
        assertTrue(s.enabled)
        for (item in clipWeb.uses) assertTrue(item, s.grants.allows(item))
    }

    /** Two that ask, installed one right after the other: the second question comes once the first is answered, and each counts. */
    @Test
    fun twoThatAskWaitInLine() {
        listed(clip, clipWeb)
        val vm = show(clip, clipWeb)
        val entries = vm.scriptActions.sharedScripts.value.entries
        compose.runOnUiThread { vm.scriptActions.getShared(entries.first { it.name == clip.name }) }
        compose.waitForNode(asked("Install Clipboard cleaner?"))
        compose.runOnUiThread { vm.scriptActions.getShared(entries.first { it.name == clipWeb.name }) }
        compose.waitFor("the second is still on its way") { vm.scriptActions.getting.value.isEmpty() }
        compose.onNode(asked("Install Clipboard cleaner?")).assertExists()
        assertTrue(scripts.byName(clip.name) == null && scripts.byName(clipWeb.name) == null)

        compose.onNode(hasTestTag(INSTALL_AGREE_TAG)).performClick()
        compose.waitForNode(asked("Install Clipboard to the web?"))
        compose.waitFor("the first is installed") { scripts.byName(clip.name)?.enabled == true }
        assertTrue(scripts.byName(clipWeb.name) == null)
        compose.onNode(hasTestTag(INSTALL_CANCEL_TAG)).performClick()
        compose.waitFor("the sheet closed") { InstallAsks.ask.value == null }
        noQuestion()
        assertTrue(scripts.byName(clipWeb.name) == null)
    }

    /** About this service is on the same sheet, whole, and agreeing there is the answer to it too: nothing asks again. */
    @Test
    fun aboutThisServiceIsOnTheSameSheet() {
        val code = "-- @uses internet\n-- @connects api.example.com\n-- @service Example\n-- @terms https://example.com/terms\n" +
                "-- @content people\nlocal r = http.get('https://api.example.com/x')\n"
        val moonWeb = moon.copy(code = code, uses = listOf("internet"))
        listed(moonWeb)
        show(moonWeb)
        tapRow(moonWeb)
        val notice = ServiceNotice.of(moonWeb.name, code)!!
        compose.waitForNode(asked(ServiceNotice.TITLE))
        for (text in notice.lines.map { it.text } + notice.subtitle + notice.termsLabel) compose.onNode(asked(text)).assertExists()
        compose.onNode(hasTestTag(INSTALL_AGREE_TAG)).performClick()
        compose.waitForText("Installed gsmoon.lua")
        noQuestion()
        assertTrue(ServiceAsks.ask.value == null)
        val s = scripts.byName(moon.name)!!
        assertTrue(s.enabled && s.grants.allows("internet"))
        assertEquals(notice.fingerprint, s.serviceSeen)
    }

    /** One from a source you added is asked about too, though it uses nothing: the sheet names the source. */
    @Test
    fun aSourceYouAddedIsNamedBeforeAnInstall() {
        listed(tide)
        listedIn(other, moon)
        show(moon)
        tapRow(moon, other.name)
        compose.waitForNode(asked("From gsowner/gsscripts, a source you added."))
        compose.onNode(asked("It uses nothing private.")).assertExists()
        assertTrue(scripts.byName(moon.name) == null)
        compose.onNode(hasTestTag(INSTALL_AGREE_TAG) and hasText("Install")).performClick()
        compose.waitForText("Installed gsmoon.lua")
        assertEquals(other.name, catalog.installedFrom(moon.name))
        assertTrue(scripts.byName(moon.name)!!.enabled)
    }

    /** Update on a row brings the new version at one tap. */
    @Test
    fun updateOnARowTakesOneTap() {
        catalog.install(tide.entry(), tide.code)
        listed(tideNext)
        show(tideNext)
        compose.waitForNode(rowButton(tide) and hasText("Update"))
        compose.onNode(rowButton(tide)).performClick()
        compose.waitForText("Updated gstide.lua to 1.1")
        assertEquals(tideNext.code, scripts.byName(tide.name)!!.code)
        compose.waitForNode(row("Tide times") and fullState("Installed"))
    }

    /** Uninstall on a plugin's row asks as Delete on its sheet does. Undo on the message brings it back as it was. */
    @Test
    fun uninstallOnAPluginsRowAsksFirst() {
        val s = catalog.install(tide.entry(), tide.code)
        scripts.setInterval(s.id, 60)
        listed(tide)
        show()
        compose.waitForNode(rowButton(tide) and hasContentDescription("Uninstall Tide times"))
        tapRow(tide)
        compose.waitForText("Uninstall gstide.lua?")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Uninstall gstide.lua?").assertDoesNotExist()
        assertTrue("Cancel keeps it", scripts.byName(tide.name) != null)
        tapRow(tide)
        compose.waitForText("Uninstall gstide.lua?")
        compose.onNode(hasText("Uninstall") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.waitForText("Uninstalled gstide")
        assertTrue(scripts.byName(tide.name) == null)
        compose.waitForNode(rowButton(tide) and hasText("Install"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitForNode(rowButton(tide) and hasText("Uninstall"))
        val back = scripts.byName(tide.name)!!
        assertEquals(s.id to 60, back.id to back.intervalMin)
        assertEquals("it still gets its updates", ScriptCatalog.SOURCE, catalog.installedFrom(tide.name))
    }

    /** Uninstall on a plugin's sheet closes the sheet and asks the same. */
    @Test
    fun uninstallOnAPluginsSheetAsksToo() {
        catalog.install(tide.entry(), tide.code)
        listed(tide)
        show(tide)
        compose.waitForNode(row("Tide times") and fullState("Installed"))
        compose.onNode(row("Tide times")).performClick()
        tapWhenEnabled("Uninstall")
        compose.waitForText("Uninstall gstide.lua?")
        compose.onNode(hasTestTag(SHARED_PAGER_TAG)).assertDoesNotExist()
        compose.onNode(hasText("Uninstall") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.waitFor("it is gone") { scripts.byName(tide.name) == null }
    }

    /** Offline, Install says so in one message, and the row can be tapped again. */
    @Test
    fun installOfflineSaysSo() {
        listed(tide)
        val before = ScriptCatalog.reader
        ScriptCatalog.reader = { throw java.net.UnknownHostException("no network") }
        try {
            show()
            tapRow(tide)
            compose.waitForText(ScriptCatalog.OFFLINE)
            compose.waitForNode(rowButton(tide) and hasContentDescription("Install Tide times"))
            assertTrue(scripts.byName(tide.name) == null)
        } finally {
            ScriptCatalog.reader = before
        }
    }

    // ---- from a script's sheet ---------------------------------------------------------

    /** One that uses nothing private installs at the tap, says how to run it, and then offers Uninstall. */
    @Test
    fun installingOneThatUsesNothingPrivateTakesOneTap() {
        listed(tide)
        show(tide)
        compose.waitForText("Tide times")
        compose.onNodeWithText("Tide times").performClick()
        tapWhenEnabled("Install")
        // Said once the install is done: the script is made off and switched on after.
        compose.waitForText("Installed gstide.lua\nRun it as 'gstide'")
        val s = scripts.byName(tide.name)!!
        assertEquals(tide.code, s.code)
        assertTrue(s.enabled)
        compose.waitForNode(inSheet("Uninstall") and hasClickAction())
        compose.waitForNode(row("Tide times", "The next high and low tide") and fullState("Installed"))
    }

    /** Installs [clip] from its sheet, switching clipboard off in the dialog when [switchOff]. */
    private fun installClip(switchOff: Boolean) {
        listed(clip)
        show(clip)
        compose.waitForText("Clipboard cleaner")
        compose.onNodeWithText("Clipboard cleaner").performClick()
        compose.waitForText("Uses: clipboard")
        tapWhenEnabled("Install")
        compose.waitForText("Install gsclip.lua?")
        compose.onNodeWithText("It requests:").assertExists()
        if (switchOff) compose.onNode(hasText("Clipboard") and hasClickAction()).performClick()
        val inDialog = hasAnyAncestor(hasAnyDescendant(hasText("It requests:")))
        compose.onNode(hasText("Install") and hasClickAction() and inDialog).performClick()
        // Said once the install is done, with its answers and its switch in.
        compose.waitForText("Installed gsclip.lua")
    }

    /** One that asks for something lists it to switch off before installing; it installs with that answer. */
    @Test
    fun installingOneThatAsksLetsYouChoose() {
        installClip(switchOff = true)
        val s = scripts.byName(clip.name)!!
        assertEquals(clip.code, s.code)
        assertTrue(s.enabled)
        assertFalse("clipboard was switched off before installing", s.grants.allows("clipboard"))
    }

    /**
     * One that reads private data and uses the internet says so on its sheet and in the install
     * dialog. Switching the private item off there takes the dialog's line away; it installs either way.
     */
    @Test
    fun theSheetAndTheDialogWarnOfTheInternetWithPrivateData() {
        listed(clipWeb)
        show(clipWeb)
        compose.waitForText(clipWeb.title)
        compose.onNodeWithText(clipWeb.title).performClick()
        val line =
            "This plugin can read your clipboard and use the internet. Only allow both for a plugin you trust."
        compose.waitForText(line)
        tapWhenEnabled("Install")
        compose.waitForText("Install ${clipWeb.file}?")
        val inDialog = hasAnyAncestor(hasAnyDescendant(hasText("It requests:")))
        compose.onNode(hasText(line) and inDialog).assertExists()
        compose.onNode(hasText("Clipboard") and hasClickAction()).performClick()
        compose.waitFor("the dialog's line is gone") {
            compose.onAllNodes(hasText(line) and inDialog).fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(hasText("Install") and hasClickAction() and inDialog).performClick()
        compose.waitForText("Installed ${clipWeb.file}")
        assertFalse(scripts.byName(clipWeb.name)!!.grants.allows("clipboard"))
    }

    /** Left on in the dialog, what it asks for is allowed. */
    @Test
    fun installingWithItLeftOnAllowsIt() {
        installClip(switchOff = false)
        val s = scripts.byName(clip.name)!!
        assertTrue(s.enabled)
        assertTrue("clipboard was left on", s.grants.allows("clipboard"))
    }

    /** A newer version of one installed from here shows as an update, and Update brings its code. */
    @Test
    fun anUpdateShowsItsVersionAndBringsTheNewCode() {
        catalog.install(tide.entry(), tide.code)
        listed(tideNext)
        show(tideNext)
        compose.waitForNode(row("Tide times", "The next high and low tide") and fullState("Update to 1.1"))
        compose.onNode(rowButton(tide) and hasText("Update")).assertExists()
        compose.onNodeWithText("Tide times").performClick()
        compose.waitForText("gstide.lua · v1.1 · by ann")
        tapWhenEnabled("Update to 1.1")
        compose.waitUntil(5_000) { scripts.byName(tide.name)?.code == tideNext.code }
        compose.waitForText("Updated gstide.lua to 1.1")
        compose.waitForNode(row("Tide times", "The next high and low tide") and fullState("Installed"))
    }

    /** [joke] with other timers: every six hours in place of once a day, and at 08:00. */
    private val jokeOften = joke.copy(version = "2.2", code = "// @every 6h\n// @at 08:00\nlog('knock knock')\n")

    /** An update brings the timers it suggests to a copy whose timers nobody changed. */
    @Test
    fun anUpdateBringsItsTimersWhereNobodyChangedThem() {
        assertEquals(1440, catalog.install(joke.entry(), joke.code).intervalMin)
        listed(jokeOften)
        show(jokeOften)
        compose.waitForText("Joke of the day")
        compose.onNodeWithText("Joke of the day").performClick()
        tapWhenEnabled("Update to 2.2")
        compose.waitForText("Updated gsjoke.js to 2.2")
        val s = scripts.byName(joke.name)!!
        assertEquals(360, s.intervalMin)
        assertEquals(listOf("08:00"), s.atTimes)
    }

    /** A timer switched off or changed by hand stays through an update. The other one, untouched, follows it. */
    @Test
    fun anUpdateLeavesTheTimersYouChanged() {
        val s = catalog.install(joke.entry(), joke.code)
        scripts.setInterval(s.id, 0)
        catalog.install(jokeOften.entry(), jokeOften.code)
        assertEquals(0, scripts.byId(s.id)!!.intervalMin)
        assertEquals(listOf("08:00"), scripts.byId(s.id)!!.atTimes)
        scripts.setAtTimes(s.id, listOf("21:00"))
        catalog.install(joke.copy(version = "2.3", code = joke.code + "// @at 09:00\n").entry(), joke.code + "// @at 09:00\n")
        assertEquals(0, scripts.byId(s.id)!!.intervalMin)
        assertEquals(listOf("21:00"), scripts.byId(s.id)!!.atTimes)
    }

    /** A copy you edited is replaced only after asking: Cancel keeps your edits, Replace brings the shared code. */
    @Test
    fun anEditedCopyIsReplacedOnlyAfterAsking() {
        val installed = catalog.install(tide.entry(), tide.code)
        val mine = tide.code + "-- mine\n"
        scripts.saveCode(installed.id, mine, byUser = true)
        listed(tide)
        show(tide)
        compose.waitForNode(row("Tide times", "The next high and low tide", "Edited") and fullState("Installed, edited"))
        compose.onNodeWithText("Tide times").performClick()
        compose.waitForText("gstide.lua · v1.0 · by ann")
        tapWhenEnabled("Replace your edited copy")
        compose.waitForText("Replace gstide.lua?")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Replace gstide.lua?").assertDoesNotExist()
        assertEquals(mine, scripts.byName(tide.name)!!.code)
        compose.onNodeWithText("Replace your edited copy").performClick()
        compose.onNodeWithText("Replace").performClick()
        compose.waitUntil(5_000) { scripts.byName(tide.name)?.code == tide.code }
        compose.waitForNode(row("Tide times", "The next high and low tide") and fullState("Installed"))
    }

    // ---- labels and chips --------------------------------------------------------------

    private val jokeNext = joke.copy(version = "2.2", code = joke.code + "log('who is there')\n")

    /**
     * One script in each state: Tide times installed, Joke of the day with an update, Clipboard
     * cleaner edited, From the future needing a newer Kolahal, Help me with its name taken, Moon
     * phase not installed.
     */
    private fun eachState() {
        catalog.install(tide.entry(), tide.code)
        catalog.install(joke.entry(), joke.code)
        val mine = catalog.install(clip.entry(), clip.code)
        scripts.saveCode(mine.id, clip.code + "-- mine\n", byUser = true)
        listed(tide, jokeNext, clip, newer, taken, moon)
    }

    /** Scrolls the list to the row [matcher] matches, waiting first for it to be there. */
    private fun seeRow(matcher: SemanticsMatcher) {
        compose.waitFor("no row is ${matcher.description}") {
            runCatching { compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher) }.isSuccess
        }
        compose.onNode(matcher).assertExists()
    }

    /**
     * Where each script stands is a short label at the end of its row, never part of its
     * description: Edited, Needs 99.0, Name taken; one to install, update or uninstall has its button there.
     * A screen reader hears the full sentence.
     */
    @Test
    fun eachStateShowsItsLabelAtTheEndOfItsRow() {
        eachState()
        show()
        seeRow(row("Tide times", "The next high and low tide") and fullState("Installed"))
        compose.onNode(rowButton(tide) and hasText("Uninstall")).assertExists()
        seeRow(row("Joke of the day", "A joke each morning") and fullState("Update to 2.2"))
        compose.onNode(rowButton(joke) and hasText("Update")).assertExists()
        seeRow(row("Clipboard cleaner", "Trims what you copy", "Edited") and fullState("Installed, edited"))
        // The label is in its own column, after the description.
        val label = compose.onNode(hasText("Edited"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val desc = compose.onNode(hasText("Trims what you copy"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the label is after the description", label.left >= desc.right - 1f)
        seeRow(row("From the future", "Needs a newer Kolahal", "Needs 99.0") and fullState("Needs Kolahal 99.0"))
        seeRow(row("Help me", "Its name is a command's", "Name taken") and fullState("Name taken"))
        seeRow(
            row("Moon phase", "Tonight's moon") and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)
        )
        listOf("Installed", "Update", "Edited", "Name taken").forEach {
            compose.onNode(row("Moon phase") and hasText(it)).assertDoesNotExist()
        }
        compose.onNode(rowButton(moon) and hasText("Install")).assertExists()
    }

    /**
     * The chips count what they keep: Installed every plugin with a copy (edited or with an update too), Updates those
     * with an update. Plugins is on at start, as Get plugins opens it. Installed and Updates each keep only theirs, and a
     * tap on the one that is on shows the others again.
     */
    @Test
    fun theChipsCountAndFilterTheList() {
        eachState()
        show()
        compose.waitForNode(chip("Installed · 3"))
        compose.onNode(chip("Plugins · 6")).assertIsSelected()
        compose.onNode(chip("Shaders · 0")).assertIsNotSelected()
        compose.onNode(chip("Updates · 1")).assertExists()

        compose.onNode(chip("Installed · 3")).performClick()
        compose.waitForNode(chip("Installed · 3") and isSelected())
        compose.onNode(chip("Plugins · 3")).assertIsSelected()
        listOf("Tide times", "Joke of the day", "Clipboard cleaner").forEach { seeRow(row(it)) }
        listOf("From the future", "Help me", "Moon phase").forEach { compose.onNode(row(it)).assertDoesNotExist() }

        compose.onNode(chip("Updates · 1")).performClick()
        compose.waitForNode(chip("Updates · 1") and isSelected())
        seeRow(row("Joke of the day") and fullState("Update to 2.2"))
        listOf("Tide times", "Clipboard cleaner", "Moon phase").forEach { compose.onNode(row(it)).assertDoesNotExist() }

        compose.onNode(chip("Updates · 1")).performClick()
        compose.waitForNode(chip("Plugins · 6") and isSelected())
        seeRow(row("Moon phase"))
        seeRow(row("Tide times"))
    }

    /** Installed and Updates show only when they keep one. */
    @Test
    fun aChipThatKeepsNothingIsntShown() {
        catalog.install(tide.entry(), tide.code)
        listed(tide, moon)
        show()
        compose.waitForNode(chip("Installed · 1"))
        compose.onNode(chip("Not installed · 1")).assertExists()
        noChip("Updates")
    }

    /** With nothing installed there is nothing to choose but the kind. */
    @Test
    fun withNothingInstalledOnlyTheKindsShow() {
        listed(tide, moon)
        show()
        compose.waitForNode(row("Moon phase"))
        compose.waitForNode(chip("Plugins · 2"))
        noChip("Not installed")
        noChip("Installed")
        noChip("Updates")
    }

    /**
     * A chip and the search together keep the scripts both keep, and the counts are over what the
     * search finds. A chosen chip stays while a search finds none of its scripts, and says so.
     */
    @Test
    fun theChipCombinesWithTheSearch() {
        catalog.install(tide.entry(), tide.code)
        catalog.install(joke.entry(), joke.code)
        listed(tide, joke, moon)
        show()
        compose.waitForNode(chip("Installed · 2"))
        compose.onNode(chip("Installed · 2")).performClick()
        compose.waitForNode(chip("Installed · 2") and isSelected())
        compose.onNode(row("Moon phase")).assertDoesNotExist()

        compose.searchList("sea")
        compose.waitForNode(chip("Installed · 1") and isSelected())
        compose.onNode(chip("Plugins · 1")).assertExists()
        compose.onNode(row("Tide times")).assertExists()
        compose.onNode(row("Joke of the day")).assertDoesNotExist()

        // Only Moon phase has "sky": none of the installed ones.
        compose.searchList("sky")
        compose.waitForText("No installed plugin matches “sky”")
        compose.onNode(chip("Installed · 0") and isSelected()).assertExists()
        compose.onNode(row("Moon phase")).assertDoesNotExist()
        compose.onNode(chip("Installed · 0")).performClick()
        compose.waitForNode(row("Moon phase"))
        // Not chosen and keeping nothing, Installed is gone.
        noChip("Installed")

        compose.searchList("")
        compose.waitForNode(chip("Installed · 2"))
        compose.onNode(chip("Plugins · 3")).assertIsSelected()
    }

    /** Under a chip, a swipe on the sheet goes only through the scripts the chip keeps. */
    @Test
    fun theSheetPagesThroughTheFilteredList() {
        catalog.install(tide.entry(), tide.code)
        catalog.install(joke.entry(), joke.code)
        // Moon phase, not installed, is between them in the list.
        listed(tide, moon, joke)
        show(tide, moon, joke)
        compose.waitForNode(chip("Installed · 2"))
        compose.onNode(chip("Installed · 2")).performClick()
        compose.waitForNode(chip("Installed · 2") and isSelected())
        compose.onNode(row("Tide times")).performClick()
        compose.waitForNode(inSheet("1 of 2"))
        compose.onNode(inSheet("Tide times")).assertIsDisplayed()
        swipeSheet(left = true)
        compose.waitForNode(inSheet("2 of 2"))
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        // Nothing after the last: Moon phase isn't on the sheet.
        swipeSheet(left = true)
        Thread.sleep(500)
        compose.onNode(inSheet("2 of 2")).assertIsDisplayed()
        compose.onNode(inSheet("Moon phase")).assertDoesNotExist()
    }

    /**
     * Updating one from its sheet under Updates leaves it on the sheet and in the list while the
     * sheet is open. Closed, Updates keeps nothing: it goes, and the whole list shows.
     */
    @Test
    fun updatingTheLastUpdateTurnsTheFilterOff() {
        catalog.install(tide.entry(), tide.code)
        catalog.install(joke.entry(), joke.code)
        listed(tide, jokeNext, moon)
        show(jokeNext)
        compose.waitForNode(chip("Updates · 1"))
        compose.onNode(chip("Updates · 1")).performClick()
        compose.waitForNode(chip("Updates · 1") and isSelected())
        compose.onNode(row("Joke of the day")).performClick()
        compose.waitForNode(inSheet("Joke of the day"))
        // The only one of the list: nothing says where it is in it.
        compose.onNode(inSheet("1 of 1")).assertDoesNotExist()
        tapWhenEnabled("Update to 2.2")
        compose.waitUntil(5_000) { scripts.byName(joke.name)?.code == jokeNext.code }
        compose.waitForNode(row("Joke of the day") and fullState("Installed"))
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitFor("the sheet closed") {
            compose.onAllNodes(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForNode(chip("Plugins · 3") and isSelected())
        noChip("Updates")
        compose.onNode(chip("Installed · 2")).assertExists()
        seeRow(row("Moon phase"))
    }

    // ---- plugins and shaders together ---------------------------------------------------

    /** Get shaders opens the page with Shaders on, Get plugins with Plugins on. One at most is on; with neither, both show and say which they are. */
    @Test
    fun theKindIsAFilter() {
        listedBoth(listOf(tide), listOf(glow, storm))
        show(kind = SharedKind.SHADER)
        compose.waitForNode(chip("Shaders · 2") and isSelected())
        compose.waitForNode(row("Soft glow", "gz-glow.agsl"))
        compose.onNode(row("Tide times")).assertDoesNotExist()

        compose.onNode(chip("Plugins · 1")).performClick()
        compose.waitForNode(row("Tide times", "gstide.lua · command"))
        compose.onNode(chip("Shaders · 2")).assertIsNotSelected()
        compose.onNode(row("Soft glow")).assertDoesNotExist()

        compose.onNode(chip("Plugins · 1") and isSelected()).performClick()
        compose.waitForNode(row("Tide times", "Plugin · gstide.lua · command"))
        compose.waitForNode(row("Soft glow", "Shader · gz-glow.agsl"))
        compose.onNode(chip("Plugins · 1")).assertIsNotSelected()
    }

    /** A search that finds more of the other kind says so under the rows, and a tap shows them. */
    @Test
    fun theSearchPointsToTheOtherKind() {
        listedBoth(listOf(tide, joke), listOf(glow, storm))
        show()
        compose.waitForText("Tide times")
        compose.searchList("weather")
        compose.waitForNode(row("Tide times"))
        compose.waitForText("1 shader matches")
        compose.onNodeWithText("1 shader matches").performClick()
        compose.waitForNode(row("Night storm"))
        compose.waitForNode(chip("Shaders · 1") and isSelected())
        compose.onNode(row("Tide times")).assertDoesNotExist()
        compose.waitForText("1 plugin matches")
        // With none of the kind that shows, the line is still there.
        compose.searchList("fun")
        compose.waitForText("No shader matches “fun”")
        compose.onNodeWithText("1 plugin matches").assertExists()
    }

    /** A rotation keeps the filters, the search and the place in the list. */
    @Test
    fun aRotationKeepsTheFiltersTheSearchAndThePlace() {
        val many = (10..40).map { moon.copy(name = "gsmoon$it", title = "Moon $it") }
        listed(*many.toTypedArray(), tide)
        val restoring = StateRestorationTester(compose)
        show(restoring = restoring)
        compose.waitForNode(chip("Plugins · 32") and isSelected())
        compose.searchList("sky")
        compose.waitForNode(chip("Plugins · 31") and isSelected())
        compose.onNode(chip("Plugins · 31")).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(row("Moon 35"))
        val before = compose.onNode(row("Moon 35")).fetchSemanticsNode().boundsInRoot.top
        restoring.emulateSavedInstanceStateRestore()
        compose.waitForNode(row("Moon 35", "Plugin · gsmoon35.lua"))
        assertEquals(before, compose.onNode(row("Moon 35")).fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.searchList("")
        compose.waitForNode(chip("Plugins · 32"))
        compose.onNode(chip("Plugins · 32")).assertIsNotSelected()
    }

    /** One refresh, one Sources page and one offline line, with both kinds listed. */
    @Test
    fun offlineIsSaidOnceForBoth() {
        listedBoth(listOf(tide), listOf(glow))
        val vm = show()
        compose.runOnUiThread {
            val shared = vm.scriptActions._shared
            shared.value = ScriptActions.SharedScripts(shared.value.sources.map { it.copy(error = ScriptCatalog.UNREACHABLE) })
        }
        compose.waitForText("Can't reach GitHub. This is the list from before.")
        compose.onNodeWithText("Try again").assertExists()
        compose.onNode(chip("Shaders · 1")).performClick()
        compose.waitForNode(row("Soft glow"))
        compose.onNodeWithText("Can't reach GitHub. This is the list from before.").assertExists()
    }

    // ---- shaders -----------------------------------------------------------------------

    private fun showShaders(vararg downloaded: ListedShader) = show(kind = SharedKind.SHADER, shaders = downloaded.toList())

    private fun open(title: String) {
        compose.waitForNode(row(title))
        compose.onNode(row(title)).performClick()
    }

    /** The button on the row of [s], by its word. */
    private fun rowButton(s: ListedShader, word: String) =
        hasTestTag(rowButtonTag("shader ${ScriptCatalog.SOURCE}/${s.name}")) and hasContentDescription("$word ${s.title}")

    /** Each shared shader by its title, with its file, what it looks like and whether it can be installed. */
    @Test
    fun theListShowsEachShader() {
        Shaders.save(app, ownShader.name, "$shaderCode\n// mine")
        lists.listed(glow, storm, glow.copy(name = "gz-newer", title = "From the future", requires = "99.0"), ownShader)
        showShaders()
        compose.waitForNode(row("Soft glow", "gz-glow.agsl", "A glow around text"))
        compose.waitForNode(row("Night storm", "gz-storm.agsl · animated", "Drops and thunder"))
        compose.waitForNode(row("From the future", "Needs 99.0"))
        compose.waitForNode(row("Own", "A name of yours", "Name taken"))
    }

    /** One that follows the phone's lean says so in its row and on its sheet. */
    @Test
    fun oneThatUsesTiltSaysSo() {
        val leaning = glow.copy(code = "uniform float2 tilt;\n$shaderCode", tilt = true)
        lists.listed(leaning)
        showShaders(leaning)
        compose.waitForNode(row("Soft glow", "gz-glow.agsl · uses tilt"))
        open("Soft glow")
        compose.waitForText("Uses tilt: yes")
    }

    /** A list that doesn't say so: the sheet does, once the code is here. */
    @Test
    fun theCodeSaysItUsesTiltToo() {
        val leaning = glow.copy(code = "uniform float2 tilt;\n$shaderCode")
        lists.listed(leaning)
        showShaders(leaning)
        compose.waitForNode(row("Soft glow", "gz-glow.agsl"))
        open("Soft glow")
        compose.waitForText("Uses tilt: yes")
    }

    /** A list without shaders says so: every list was one before. */
    @Test
    fun aListWithoutShadersSaysSo() {
        listed(tide)
        showShaders()
        compose.waitForText("No shaders shared yet")
    }

    /** Offline, the sheet of a shader and of a plugin says why nothing can be installed, and Try again gets it once there is a network. */
    @Test
    fun aSheetOfflineSaysSoAndTriesAgain() {
        listedBoth(listOf(tide), listOf(glow))
        val before = ScriptCatalog.reader
        var offline = true
        ScriptCatalog.reader = { url ->
            when {
                offline -> throw java.net.UnknownHostException("no network")
                url.endsWith("gz-glow.agsl") -> glow.code.toByteArray()
                url.endsWith("gstide.lua") -> tide.code.toByteArray()
                else -> throw java.io.IOException("HTTP 404")
            }
        }
        try {
            show(kind = SharedKind.SHADER)
            open("Soft glow")
            compose.waitForNode(inSheet(UNREACHED))
            offline = false
            compose.onNode(inSheet("Try again")).performClick()
            compose.waitForNode(inSheet("Install") and isEnabled(), 15_000)
            compose.onNode(inSheet(UNREACHED)).assertDoesNotExist()
            androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
            compose.waitFor("the sheet stays") { compose.onAllNodes(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNodes().isEmpty() }
            offline = true
            compose.onNode(chip("Plugins · 1")).performClick()
            open("Tide times")
            compose.waitForNode(inSheet(UNREACHED))
            offline = false
            compose.onNode(inSheet("Try again")).performClick()
            compose.waitForNode(inSheet("Install") and isEnabled(), 15_000)
        } finally {
            ScriptCatalog.reader = before
        }
    }

    /** The sheet shows the code before Install; installing doesn't turn it on, and then offers Use and Uninstall. */
    @Test
    fun installingAShaderThenUsingIt() {
        lists.listed(glow)
        showShaders(glow)
        open("Soft glow")
        compose.waitForText("gz-glow.agsl · v1.0 · by ann")
        compose.onNodeWithText("License: MIT").assertExists()
        compose.onNodeWithText("Tags: soft, light").assertExists()
        compose.onNodeWithText("Show code").performScrollTo().performClick()
        compose.waitForText(shaderCode)
        assertNull(Shaders.source(app, glow.name))
        tapWhenEnabled("Install")
        compose.waitFor("it isn't installed") { Shaders.source(app, glow.name) == shaderCode }
        assertEquals(ScriptCatalog.SOURCE, lists.store.installedFrom(glow.name))
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
        compose.waitForNode(inSheet("Use") and hasClickAction())
        if (Shaders.supported) {
            tapWhenEnabled("Use")
            compose.waitFor("it isn't on") { config[Keys.SCREEN_SHADER] == glow.name }
            compose.waitForNode(inSheet("Turn off") and hasClickAction())
        }
        compose.waitForNode(row("Soft glow", "A glow around text") and fullState("Installed"))
        tapWhenEnabled("Uninstall")
        compose.waitFor("it is still installed") { !Shaders.exists(glow.name) }
        compose.waitForText("Undo")
    }

    /** One tap on a row's button installs or uninstalls it, with no sheet and no question; Undo puts it back. */
    @Test
    fun aShadersRowTakesOneTap() {
        lists.listed(glow)
        showShaders(glow)
        val install = rowButton(glow, "Install")
        compose.waitForNode(install)
        compose.onNode(install).performClick()
        compose.waitFor("it isn't installed") { Shaders.source(app, glow.name) == shaderCode }
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
        val uninstall = rowButton(glow, "Uninstall")
        compose.waitForNode(uninstall)
        compose.onNode(uninstall).performClick()
        compose.waitFor("it is still installed") { !Shaders.exists(glow.name) }
        compose.waitForNode(install)
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("it isn't back") { Shaders.source(app, glow.name) == shaderCode }
        assertEquals(ScriptCatalog.SOURCE, lists.store.installedFrom(glow.name))
        compose.onNode(hasTestTag(SHARED_PAGER_TAG)).assertDoesNotExist()
    }

    @Test
    fun aShadersUpdateTakesOneTap() {
        lists.installed(glow)
        lists.listed(glowNext)
        showShaders(glowNext)
        compose.waitForNode(row("Soft glow", "A glow around text") and fullState("Update to 1.1"))
        compose.onNode(rowButton(glow, "Update")).performClick()
        compose.waitFor("it isn't updated") { Shaders.source(app, glow.name) == glowNext.code }
        compose.waitForNode(rowButton(glow, "Uninstall"))
    }

    /** The tags narrow the list, together with where each stands; a tap on one that is on turns it off. */
    @Test
    fun theTagsNarrowTheList() {
        val mist = storm.copy(name = "gz-mist", title = "Mist", tags = listOf("weather", "soft"))
        lists.installed(storm)
        lists.listed(glow, storm, mist)
        showShaders()
        fun gone(title: String) = compose.waitFor("$title stays") { compose.onAllNodes(row(title)).fetchSemanticsNodes().isEmpty() }
        compose.waitForNode(chip("Installed · 1"))
        compose.onNode(chip("Not installed · 2")).assertExists()
        compose.onNode(chip("Weather · 2")).performScrollTo().performClick()
        gone("Soft glow")
        compose.onNode(row("Mist")).assertExists()
        compose.onNode(chip("Installed · 1")).performScrollTo().performClick()
        gone("Mist")
        compose.onNode(row("Night storm") and fullState("Installed")).assertExists()
        compose.onNode(chip("Installed · 1")).performScrollTo().performClick()
        compose.waitForNode(row("Mist"))
        compose.onNode(chip("Weather · 2")).performScrollTo().performClick()
        compose.waitForNode(row("Soft glow"))
    }

    /** With both kinds in the list, a swipe on the sheet goes from a shader to a plugin, each with its own page. */
    @Test
    fun theSheetGoesThroughBothKinds() {
        listedBoth(listOf(tide), listOf(glow))
        show(tide, shaders = listOf(glow))
        compose.onNode(chip("Plugins · 1") and isSelected()).performClick()
        compose.waitForNode(row("Soft glow"))
        open("Tide times")
        compose.waitForNode(inSheet("1 of 2"))
        compose.waitForNode(inSheet("Uses: nothing private"))
        swipeSheet(left = true)
        compose.waitForNode(inSheet("2 of 2"))
        compose.waitForNode(inSheet("License: MIT"))
    }

    /** A shader you edited is replaced only after asking. */
    @Test
    fun anEditedShaderIsReplacedOnlyAfterAsking() {
        lists.installed(glow)
        val mine = "$shaderCode\n// mine"
        Shaders.save(app, glow.name, mine)
        showShaders(glow)
        compose.waitForNode(row("Soft glow", "A glow around text", "Edited"))
        open("Soft glow")
        tapWhenEnabled("Replace your edited copy")
        compose.waitForText("Replace gz-glow.agsl?")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(mine, Shaders.source(app, glow.name))
        tapWhenEnabled("Replace your edited copy")
        compose.onNodeWithText("Replace").performClick()
        compose.waitFor("it isn't replaced") { Shaders.source(app, glow.name) == shaderCode }
    }

    /** A source the user added: its shaders name it, and a name installed from another source says so. */
    @Test
    fun aShaderFromASourceYouAddedNamesIt() {
        lists.installed(glow)
        lists.listed(glow.copy(title = "Other glow", code = "$shaderCode\n// other"), source = lists.other)
        showShaders()
        compose.waitForNode(row("Soft glow", "A glow around text") and fullState("Installed"))
        compose.waitForNode(row("Other glow", "A glow around text · From ${lists.other.name}", "Name taken"))
        open("Other glow")
        compose.waitForText("You installed gz-glow from ${ScriptCatalog.SOURCE}.")
        compose.onNodeWithText("From: ${lists.other.name}, a source you added").assertExists()
    }

    // ---- sources of one's own ----------------------------------------------------------

    /** The scripts of a source you added show after kolahal-scripts', each saying where it is from. A name in both shows twice. */
    @Test
    fun aSourceYouAddedListsItsScriptsWithItsName() {
        listed(tide, joke)
        listedIn(other, tideOther, moon)
        show()
        compose.waitForNode(row("Tide times", "gstide.lua · command", "The next high and low tide"))
        compose.waitForNode(
            row(
                "Tide tables",
                "High and low water, another way · From gsowner/gsscripts"
            )
        )
        compose.waitForNode(row("Moon phase", "Tonight's moon · From gsowner/gsscripts"))
        compose.onNodeWithText("Plugins and shaders, shared in ${ScriptCatalog.SOURCE} and 1 source you added")
            .assertExists()
        compose.onNodeWithText(
            "Every plugin in ${ScriptCatalog.SOURCE} is reviewed",
            substring = true
        ).assertExists()
        shot(compose.onRoot(), "get-more-scripts-two-sources.png")
    }

    /** A name installed from one source says so in the other, and its sheet says where it came from. */
    @Test
    fun aNameInstalledFromAnotherSourceSaysSo() {
        catalog.install(tide.entry(), tide.code)
        listed(tide)
        listedIn(other, tideOther)
        show()
        compose.waitForNode(row("Tide times", "The next high and low tide") and fullState("Installed"))
        compose.waitForNode(
            row(
                "Tide tables",
                "High and low water, another way · From gsowner/gsscripts",
                "Name taken"
            ) and fullState("Installed from ${ScriptCatalog.SOURCE}")
        )
        // Its name is installed: Installed counts it with the other.
        compose.onNode(chip("Installed · 2")).assertExists()
        compose.onNodeWithText("Tide tables").performClick()
        compose.waitForText("You installed gstide from ${ScriptCatalog.SOURCE}.")
        compose.onNodeWithText("From: gsowner/gsscripts, a source you added").assertExists()
    }

    /** A script from a source you added installs from there, and updates follow that source. */
    @Test
    fun aScriptFromASourceYouAddedRemembersIt() {
        listed(tide)
        listedIn(other, moon)
        show(moon)
        compose.waitForText("Moon phase")
        compose.onNodeWithText("Moon phase").performClick()
        compose.waitForText("From: gsowner/gsscripts, a source you added")
        tapWhenEnabled("Install")
        compose.waitForText("Installed gsmoon.lua")
        assertEquals(other.name, catalog.installedFrom(moon.name))
        compose.waitForNode(row("Moon phase", "Tonight's moon · From gsowner/gsscripts") and fullState("Installed"))
    }

    /**
     * A source's list for this version of Kolahal shows as any other, and its files are read from
     * the version's folder, where the list came from.
     */
    @Test
    fun aVersionsListReadsItsFilesFromItsFolder() {
        val folder = checkNotNull(ScriptSources.folderOf(BuildConfig.VERSION_NAME))
        listed(tide)
        catalog.keep(other, json(moon), folder)
        catalog.add(other)
        val e = checkNotNull(catalog.cached(other)).single()
        assertEquals(folder, e.folder)
        assertEquals("${other.base}$folder/scripts/gsmoon/gsmoon.lua", catalog.address(e, e.path))
        // kolahal-scripts' list, kept alone as a Kolahal up to 0.5.16 kept it, is its general list.
        val general = checkNotNull(catalog.cached()).first { it.name == tide.name }
        assertEquals(null, general.folder)
        assertEquals("${ScriptSources.DEFAULT.base}scripts/gstide/gstide.lua", catalog.address(general, general.path))
        show(moon)
        compose.waitForText("Moon phase")
        compose.onNodeWithText("Moon phase").performClick()
        tapWhenEnabled("Install")
        compose.waitForText("Installed gsmoon.lua")
        assertEquals(other.name, catalog.installedFrom(moon.name))
        compose.waitForNode(row("Moon phase", "Tonight's moon · From gsowner/gsscripts") and fullState("Installed"))
    }

    /** A source that can't be read says why, and the other sources' scripts still show. */
    @Test
    fun aSourceThatCantBeReadDoesntHideTheOthers() {
        listed(tide)
        listedIn(other, moon)
        val vm = show()
        compose.waitForText("Moon phase")
        compose.runOnUiThread {
            val shared = vm.scriptActions._shared
            shared.value = ScriptActions.SharedScripts(
                shared.value.sources.map {
                    if (it.source == other) it.copy(
                        entries = emptyList(),
                        error = "HTTP 404 from gsowner.github.io"
                    ) else it
                },
            )
        }
        compose.waitForText("Can't read gsowner/gsscripts: HTTP 404 from gsowner.github.io")
        compose.onNodeWithText("Tide times").assertExists()
        compose.onNodeWithText("Moon phase").assertDoesNotExist()
    }

    /** Sources, in the top bar, opens the list of sources. */
    @Test
    fun sourcesOpensFromTheTopBar() {
        listed(tide)
        val vm = show()
        compose.onNode(hasText("Sources") and hasClickAction()).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.SCRIPT_SOURCES }
    }

    /** The Sources page, opened as Get plugins opens it. */
    private fun showSources(): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.GET_SCRIPTS)
            vm.openScreen(Screen.SCRIPT_SOURCES)
        }
        compose.setContent { ScriptSourcesScreen(vm) }
        compose.waitUntil(5_000) { vm.scriptActions.sharedScripts.value.let { !it.loading && it.sources.isNotEmpty() } }
        return vm
    }

    /** kolahal-scripts comes first and stays; a source you added shows its address, its scripts and when it was read, and Remove takes it off. */
    @Test
    fun theSourcesPageListsEachAndRemovesOne() {
        listed(tide, joke)
        listedIn(other, tideOther, moon)
        showSources()
        compose.waitForNode(
            hasText(ScriptCatalog.SOURCE) and hasText(ScriptSources.DEFAULT.index) and hasText(
                "Reviewed · 2 plugins · Read just now"
            )
        )
        compose.waitForNode(
            hasText("gsowner/gsscripts") and hasText("https://gsowner.github.io/gsscripts/index.json") and hasText(
                "2 plugins · Read just now"
            )
        )
        // Only the one you added can be removed.
        assertEquals(
            1,
            compose.onAllNodesWithContentDescription("Remove").fetchSemanticsNodes().size
        )
        shot(compose.onRoot(), "sources.png")
        compose.onNodeWithContentDescription("Remove").performClick()
        compose.waitForText("Removed gsowner/gsscripts")
        compose.onNodeWithText("gsowner/gsscripts").assertDoesNotExist()
        assertEquals(emptyList<String>(), catalog.added())
    }

    @Test
    fun theSourcesPageCountsTheShaders() {
        lists.listed(glow, storm)
        showSources()
        compose.waitForNode(hasText(ScriptCatalog.SOURCE) and hasText("Reviewed · 0 plugins · 2 shaders · Read just now"))
    }

    /** Add source shows the address it will read and the warning, then adds the source and reads it. */
    @Test
    fun addingASourceShowsWhatItReadsAndWarns() {
        listed(tide)
        // Its list is kept already, so adding it reads nothing online.
        catalog.keep(other, json(moon))
        showSources()
        compose.onNodeWithText("Add source", useUnmergedTree = true).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("gsowner/gsscripts")
        compose.waitForText("Reads https://gsowner.github.io/gsscripts/index.json")
        compose.onNodeWithText("Kolahal doesn't check what is in it. Only add repositories you trust.")
            .assertExists()
        shot(compose.onNode(isDialog()), "add-source.png")
        compose.onNode(hasText("Add") and hasClickAction()).performClick()
        compose.waitForText("Added gsowner/gsscripts\n1 plugin")
        assertEquals(listOf(other.index), catalog.added())
        compose.waitForNode(hasText("gsowner/gsscripts") and hasText("1 plugin · Read just now"))
    }

    /** What isn't a source says why, and can't be added. */
    @Test
    fun anAddressThatIsntASourceSaysWhy() {
        listed(tide)
        showSources()
        compose.onNodeWithText("Add source", useUnmergedTree = true).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("http://example.com/index.json")
        compose.waitForText("Only https:// links")
        compose.onNode(hasText("Add") and hasClickAction()).assertIsNotEnabled()
    }
}
