// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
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
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.InstallAsks
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScriptActions
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.searchList
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * Plugins → Get plugins, from the list kept from the last download and code handed to the
 * screen as if downloaded: the list, its search, a script's sheet, and installing, updating and
 * replacing one. Nothing goes online.
 */
@RunWith(AndroidJUnit4::class)
class GetScriptsScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val catalog = ScriptCatalog(app)

    // Where ScriptCatalog keeps the list it downloaded, and when it did.
    private val cacheFile = File(app.filesDir, "script-catalog.json")
    private val prefs = app.getSharedPreferences("script_catalog", Context.MODE_PRIVATE)
    private val hadCache = cacheFile.takeIf { it.exists() }?.readBytes()
    private val hadFetched = prefs.getLong("fetched", -1).takeIf { it >= 0 }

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
        InstallAsks.ask.value?.let { InstallAsks.answer(it, agreed = false) }
        // Adding it first makes sure its list is forgotten too, also when the test only kept its list.
        catalog.add(other)
        catalog.remove(other.name)
        listOf(tide, joke, clip, clipWeb, newer, moon).forEach { s ->
            scripts.byName(s.name)?.let { scripts.delete(it.id) }
            catalog.forget(s.name)
        }
        if (hadCache != null) cacheFile.writeBytes(hadCache) else cacheFile.delete()
        prefs.edit { if (hadFetched != null) putLong("fetched", hadFetched) else remove("fetched") }
    }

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

    private fun json(vararg shared: Shared) =
        JSONObject().put("format", 1).put("scripts", JSONArray(shared.map { it.json() })).toString()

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

    /** The screen, opened as Scripts opens it; [downloaded] code is there as if fetched for the sheet. */
    private fun show(vararg downloaded: Shared, direction: LayoutDirection? = null): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            val code = vm.scriptActions.sharedCode
            downloaded.forEach { code[it.sha] = it.code }
            vm.openScreen(Screen.GET_SCRIPTS)
        }
        compose.setContent {
            if (direction == null) GetScriptsScreen(vm)
            else CompositionLocalProvider(LocalLayoutDirection provides direction) { GetScriptsScreen(vm) }
            // The questions before an install, as the window in front has them.
            WindowQuestions(vm, overHome = false)
        }
        compose.waitUntil(5_000) { vm.scriptActions.sharedScripts.value.let { !it.loading && it.entries.isNotEmpty() } }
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
        compose.onNodeWithText("Shared in ${ScriptCatalog.SOURCE} on GitHub").assertExists()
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
        compose.setContent { GetScriptsScreen(vm) }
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
        cacheFile.delete()
        var offline = true
        ScriptCatalog.reader = { if (offline) throw java.net.UnknownHostException("no network") else json(tide).toByteArray() }
        try {
            lateinit var vm: TerminalViewModel
            compose.runOnUiThread { vm = vms.terminal(app); vm.openScreen(Screen.GET_SCRIPTS) }
            compose.setContent { GetScriptsScreen(vm) }
            compose.waitForText("Can't reach GitHub. Check your internet connection.")
            compose.onNodeWithText("No plugins shared yet").assertDoesNotExist()
            offline = false
            compose.onNodeWithText("Try again").performClick()
            compose.waitForText("Tide times")
        } finally {
            ScriptCatalog.reader = null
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
        // Installed from the second page: the sheet stays on it, and only it says Installed.
        // The pager keeps the pages beside the one shown: look inside one page.
        fun page(s: Shared) = hasAnyAncestor(hasTestTag(sharedPageTag(ScriptCatalog.SOURCE, s.name)))
        fun install(s: Shared) = hasText("Install") and hasClickAction() and isEnabled() and page(s)
        compose.waitForNode(install(joke), 15_000)
        compose.onNode(install(joke)).performScrollTo().performClick()
        compose.waitFor("the joke installed") { scripts.byName(joke.name) != null }
        compose.waitForNode(hasText("Installed") and hasClickAction() and page(joke))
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

    /** The Install or Update button on the row of [s] from [source]. */
    private fun rowButton(s: Shared, source: String = ScriptCatalog.SOURCE) = hasTestTag(rowButtonTag(source, s.name))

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
        compose.waitForNode(row("Joke of the day", "Installed"))
        compose.onNode(rowButton(joke)).assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo takes it off") { scripts.byName(joke.name) == null }
        compose.waitForNode(rowButton(joke) and hasText("Install"))
        assertTrue("its record went too", catalog.installedFrom(joke.name) == null)
    }

    /** The buttons and the words in their place are of one width and end at one edge, each at least 48 dp to touch. */
    @Test
    fun theRowsButtonsLineUp() {
        catalog.install(joke.entry(), joke.code)
        listed(tide, jokeNext)
        show()
        compose.waitForNode(rowButton(joke) and hasText("Update"))
        val install = compose.onNode(rowButton(tide)).assertTouchHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        val update = compose.onNode(rowButton(joke)).fetchSemanticsNode().boundsInRoot
        assertEquals(install.left, update.left, 1f)
        assertEquals(install.right, update.right, 1f)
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
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) { GetScriptsScreen(vm) }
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
        compose.waitForNode(row("Tide times", "Installed"))
    }

    /** Offline, Install says so in one message, and the row can be tapped again. */
    @Test
    fun installOfflineSaysSo() {
        listed(tide)
        ScriptCatalog.reader = { throw java.net.UnknownHostException("no network") }
        try {
            show()
            tapRow(tide)
            compose.waitForText(ScriptCatalog.OFFLINE)
            compose.waitForNode(rowButton(tide) and hasContentDescription("Install Tide times"))
            assertTrue(scripts.byName(tide.name) == null)
        } finally {
            ScriptCatalog.reader = null
        }
    }

    // ---- from a script's sheet ---------------------------------------------------------

    /** One that uses nothing private installs at the tap, says how to run it, and shows as Installed. */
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
        // The sheet's Installed, not the row's label behind it.
        val button = hasText("Installed") and hasClickAction() and hasAnyAncestor(hasTestTag(SHARED_PAGER_TAG))
        compose.waitForNode(button)
        compose.onNode(button).assertIsNotEnabled()
        compose.waitForNode(row("Tide times", "The next high and low tide", "Installed"))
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
        compose.waitForNode(row("Tide times", "The next high and low tide", "Installed"))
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
        compose.waitForNode(row("Tide times", "The next high and low tide", "Installed"))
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
     * description: Installed, Edited, Needs 99.0, Name taken; one to install or update has its button there.
     * A screen reader hears the full sentence.
     */
    @Test
    fun eachStateShowsItsLabelAtTheEndOfItsRow() {
        eachState()
        show()
        seeRow(row("Tide times", "The next high and low tide", "Installed") and fullState("Installed"))
        // The label is in its own column, after the description.
        val label = compose.onNode(hasText("Installed"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val desc = compose.onNode(hasText("The next high and low tide"), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("the label is after the description", label.left >= desc.right - 1f)
        seeRow(row("Joke of the day", "A joke each morning") and fullState("Update to 2.2"))
        compose.onNode(rowButton(joke) and hasText("Update")).assertExists()
        seeRow(row("Clipboard cleaner", "Trims what you copy", "Edited") and fullState("Installed, edited"))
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
     * The chips count what they keep: All everything, Installed every script with a copy (edited or
     * with an update too), Updates those with an update. All is chosen at start; Installed and
     * Updates each keep only theirs, and All shows everything again.
     */
    @Test
    fun theChipsCountAndFilterTheList() {
        eachState()
        show()
        compose.waitForNode(chip("Installed · 3"))
        compose.onNode(chip("All · 6")).assertIsSelected()
        compose.onNode(chip("Updates · 1")).assertExists()

        compose.onNode(chip("Installed · 3")).performClick()
        compose.waitForNode(chip("Installed · 3") and isSelected())
        compose.onNode(chip("All · 6")).assertIsNotSelected()
        listOf("Tide times", "Joke of the day", "Clipboard cleaner").forEach { seeRow(row(it)) }
        listOf("From the future", "Help me", "Moon phase").forEach { compose.onNode(row(it)).assertDoesNotExist() }

        compose.onNode(chip("Updates · 1")).performClick()
        compose.waitForNode(chip("Updates · 1") and isSelected())
        seeRow(row("Joke of the day") and fullState("Update to 2.2"))
        listOf("Tide times", "Clipboard cleaner", "Moon phase").forEach { compose.onNode(row(it)).assertDoesNotExist() }

        compose.onNode(chip("All · 6")).performClick()
        compose.waitForNode(chip("All · 6") and isSelected())
        seeRow(row("Moon phase"))
        seeRow(row("Tide times"))
    }

    /** Installed and Updates show only when they keep a script; All always shows. */
    @Test
    fun aChipThatKeepsNothingIsntShown() {
        catalog.install(tide.entry(), tide.code)
        listed(tide, moon)
        show()
        compose.waitForNode(chip("Installed · 1"))
        compose.onNode(chip("All · 2")).assertIsSelected()
        noChip("Updates")
    }

    /** With nothing installed, All is the only chip. */
    @Test
    fun withNothingInstalledAllIsTheOnlyChip() {
        listed(tide, moon)
        show()
        compose.waitForNode(row("Moon phase"))
        compose.waitForNode(chip("All · 2"))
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
        compose.onNode(chip("All · 1")).assertExists()
        compose.onNode(row("Tide times")).assertExists()
        compose.onNode(row("Joke of the day")).assertDoesNotExist()

        // Only Moon phase has "sky": none of the installed ones.
        compose.searchList("sky")
        compose.waitForText("No installed plugin matches “sky”")
        compose.onNode(chip("Installed · 0") and isSelected()).assertExists()
        compose.onNode(row("Moon phase")).assertDoesNotExist()
        compose.onNode(chip("All · 1")).performClick()
        compose.waitForNode(row("Moon phase"))
        // Not chosen and keeping nothing, Installed is gone.
        noChip("Installed")

        compose.searchList("")
        compose.waitForNode(chip("Installed · 2"))
        compose.onNode(chip("All · 3")).assertIsSelected()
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
     * sheet is open. Closed, Updates keeps nothing: it goes, and All is chosen.
     */
    @Test
    fun updatingTheLastUpdateGoesBackToAll() {
        catalog.install(tide.entry(), tide.code)
        catalog.install(joke.entry(), joke.code)
        listed(tide, jokeNext, moon)
        show(jokeNext)
        compose.waitForNode(chip("Updates · 1"))
        compose.onNode(chip("Updates · 1")).performClick()
        compose.waitForNode(chip("Updates · 1") and isSelected())
        compose.onNode(row("Joke of the day")).performClick()
        compose.waitForNode(inSheet("1 of 1"))
        tapWhenEnabled("Update to 2.2")
        compose.waitUntil(5_000) { scripts.byName(joke.name)?.code == jokeNext.code }
        compose.waitForNode(row("Joke of the day", "Installed"))
        compose.onNode(inSheet("Joke of the day")).assertIsDisplayed()
        compose.onNode(inSheet("1 of 1")).assertIsDisplayed()
        androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitFor("the sheet closed") {
            compose.onAllNodes(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForNode(chip("All · 3") and isSelected())
        noChip("Updates")
        compose.onNode(chip("Installed · 2")).assertExists()
        seeRow(row("Moon phase"))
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
        compose.onNodeWithText("Shared in ${ScriptCatalog.SOURCE} and 1 source you added")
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
        compose.waitForNode(row("Tide times", "The next high and low tide", "Installed"))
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
        compose.waitForNode(row("Moon phase", "Tonight's moon · From gsowner/gsscripts", "Installed"))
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
        compose.waitForNode(row("Moon phase", "Tonight's moon · From gsowner/gsscripts", "Installed"))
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
        compose.onNodeWithText("Kolahal doesn't check plugins from it. Only add repositories you trust.")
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
