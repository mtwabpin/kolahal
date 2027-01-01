// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.os.Build
import android.webkit.WebView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.sheetAction
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.widgets.PAGE_BUTTON_RUN_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_CARDS_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_FAILURE_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_LINK_MARK_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_LOADING_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_SAID_TAG
import com.mtwabpin.kolahal.ui.widgets.PAGE_TOGGLE_TAG
import com.mtwabpin.kolahal.ui.widgets.PageSaid
import com.mtwabpin.kolahal.ui.widgets.PAGE_VIEW_TAG
import com.mtwabpin.kolahal.ui.widgets.ROW_ARROW_TAG
import com.mtwabpin.kolahal.ui.widgets.SETTLE_MS
import com.mtwabpin.kolahal.ui.widgets.WEB_TAG
import com.mtwabpin.kolahal.ui.widgets.WidgetMenus
import com.mtwabpin.kolahal.ui.widgets.pageButtonTag
import com.mtwabpin.kolahal.ui.widgets.pageCardTag
import com.mtwabpin.kolahal.ui.widgets.pageSectionRowTag
import com.mtwabpin.kolahal.ui.widgets.pageSectionTag
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.web.WebData
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A plugin's page (`page.show`) in its window, with Lab off (two of them side by side: [PluginWindowsTest]). `gui <plugin>` opens it; a
 * button on it runs the plugin again, which changes the page in place; Back closes it. A typed command
 * writes to the log, and a run on a timer opens none. `gui` and a typed command run the plugin in the
 * `:script` process; the other tests start the run themselves, as the scheduler would.
 */
@RunWith(AndroidJUnit4::class)
class PluginPageTest {
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val pagesClosed = PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scripts = ScriptRepository.get(context)
    private val made = mutableListOf<Long>()

    /** The plugin whose page the test looks at: the one it made last. */
    private var open = ""

    /** A page with a count, and a button that runs the plugin with the next one. */
    private val counter = """
        -- @command
        -- @page 1
        local n = tonumber(args[1]) or 1
        page.show{
          title = "Counter",
          subtitle = "Count " .. n,
          cards = { { kind = "stat", value = n, label = "Count" } },
          buttons = { { label = "Next", icon = "chevron_right", args = tostring(n + 1) } },
        }
    """.trimIndent()

    @Before
    fun setUp() = notFirstStart(context)

    @After
    fun tearDown() = made.forEach {
        ScriptScheduler.cancel(context, it)
        scripts.delete(it)
    }

    /**
     * A plugin of [name], deleted after the test. One a killed run left in the shared database goes
     * first, as a name is unique there.
     */
    private fun script(name: String, code: String): Script {
        scripts.byName(name)?.let { scripts.delete(it.id) }
        open = name
        return scripts.create(name, ScriptLang.LUA, code).also { made += it.id }
    }

    /** Whether a line in the log since the test began holds [text]. */
    private fun logged(text: String) =
        LogRepository.get(context).recent(50, afterId = logLines.start).any { StyledText.plain(it.text).contains(text) }

    /** Home, as Android shows it, with its view model, for [block]. */
    private fun home(block: (TerminalViewModel) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            block(vm)
        }

    private fun subtitle(vm: TerminalViewModel): String? {
        var s: String? = null
        instrumentation.runOnMainSync { s = vm.pluginPage(open).value?.page?.subtitle }
        return s
    }

    /** The title of the plugin page on top, and how many of the plugin's pages are under it. */
    private fun shown(vm: TerminalViewModel): Pair<String?, Int> {
        var s: Pair<String?, Int> = null to 0
        instrumentation.runOnMainSync { s = vm.pluginPage(open).value?.let { it.page?.title to it.under.size } ?: (null to 0) }
        return s
    }

    @Test
    fun guiOpensThePageAButtonChangesItInPlaceAndBackClosesIt() {
        script("pptest", counter)
        home { vm ->
            vm.runCommand("gui pptest")
            val pages = resumed(PluginPageActivity::class.java)
            assertEquals(Screen.PLUGIN_PAGE, vm.screen.value)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Count 1" }
            waitUntil("the page shows it, under the plugin's name") { compose.onAllNodesWithText("pptest · Count 1").fetchSemanticsNodes().isNotEmpty() }

            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("the button's run changes the page", 30_000) { subtitle(vm) == "Count 2" }
            waitUntil("the page shows it") { compose.onAllNodesWithText("pptest · Count 2").fetchSemanticsNodes().isNotEmpty() }
            // In place: still the one page, not a second one over it.
            assertEquals("Counter" to 0, shown(vm))

            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back closes the window") { pages.isDestroyed }
            assertNull(vm.pluginPage(open).value)
            waitUntil("and its card") { tasksOf(PluginPageActivity::class.java).isEmpty() }
        }
    }

    /** A tap in a web card runs the plugin as any tap on the page does, and what the run gives goes to the page that is open. */
    @Test
    fun aTapInAWebCardRunsThePlugin() {
        val chrome = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        assumeTrue("web cards need Android 11 and a WebView of 109", Build.VERSION.SDK_INT >= 30 && chrome >= 109)
        script(
            "ppweb",
            """
            -- @command
            -- @page
            local n = tonumber(args[1]) or 0
            page.show{ title = "Web", subtitle = "Count " .. n, cards = { {
              kind = "web",
              html = [[<button style="width:100%;height:300px" onclick="kolahal.run(String(kolahal.data + 1))">Next</button>]],
              data = n,
              alt = "A button",
            } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppweb")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Count 0" }
            val card = compose.onNodeWithTag(WEB_TAG, useUnmergedTree = true)
            // The page is loading for a moment, and takes no tap until its button is there.
            for (n in 1..2) waitUntil("tap $n changes the page", 60_000) {
                if (subtitle(vm) != "Count $n") {
                    runCatching { card.performTouchInput { click() } }
                    eventually(3_000) { subtitle(vm) == "Count $n" }
                } else true
            }
        }
    }

    /** Two plugins with the same page at the same place: the second one's card shows its own, and a tap there runs it. */
    @Test
    fun anotherPluginsWebCardIsItsOwn() {
        val chrome = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        assumeTrue("web cards need Android 11 and a WebView of 109", Build.VERSION.SDK_INT >= 30 && chrome >= 109)
        for (name in listOf("ppweba", "ppwebb")) script(
            name,
            """
            -- @command
            -- @page
            page.show{ title = "Web", subtitle = "$name " .. (args[1] or "opened"), cards = { {
              kind = "web",
              html = [[<button style="width:100%;height:300px" onclick="kolahal.run(kolahal.data)">Go</button>]],
              data = "to-$name",
              alt = "A button",
            } } }
            """.trimIndent(),
        )
        home { vm ->
            for (name in listOf("ppweba", "ppwebb")) {
                open = name
                vm.runCommand("gui $name")
                resumed(PluginPageActivity::class.java) { it.intent.data == PluginPageActivity.address(name) }
                waitUntil("$name fills the page", 30_000) { subtitle(vm) == "$name opened" }
                waitUntil("a tap runs $name", 60_000) {
                    runCatching { compose.onNodeWithTag(WEB_TAG, useUnmergedTree = true).performTouchInput { click() } }
                    eventually(3_000) { subtitle(vm) == "$name to-$name" }
                }
            }
        }
    }

    /** A plugin without the `@uses` line for the internet may show a web card, but no link of its page opens. */
    @Test
    fun aLinkNeedsInternetAccess() {
        val chrome = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        assumeTrue("web cards need Android 11 and a WebView of 109", Build.VERSION.SDK_INT >= 30 && chrome >= 109)
        val s = script(
            "pphidden",
            """
            -- @command
            -- @page
            page.show{ title = "Link", subtitle = "Hidden", cards = { {
              kind = "we" .. "b",
              ["ht" .. "ml"] = "<a style='display:block;height:300px' href='ht" .. "tps://example.com/'>Open</a>",
              alt = "A link",
            } } }
            """.trimIndent(),
        )
        assertFalse(ScriptAccess.grants(s.code, s.access).allows(ScriptAccess.INTERNET))
        home { vm ->
            vm.runCommand("gui pphidden")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Hidden" }
            waitUntil("the tap says why nothing opens", 60_000) {
                runCatching { compose.onNodeWithTag(WEB_TAG, useUnmergedTree = true).performTouchInput { click() } }
                eventually(3_000) { compose.onAllNodesWithText("no internet access", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
        }
    }

    /** While its first run is on, the page shows a loading indicator, which gives way to the cards. */
    @Test
    fun aPageLoadsThenShowsItsCards() {
        // Two seconds of work before the page, so the loading indicator is there to see.
        script(
            "ppslow",
            "-- @command\n-- @page\nlocal t = os.time()\nwhile os.time() < t + 2 do end\npage.show{ title = 'Slow', cards = { { kind = 'stat', value = 1 } } }",
        )
        home { vm ->
            vm.runCommand("gui ppslow")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page loads") { compose.onAllNodesWithTag(PAGE_LOADING_TAG).fetchSemanticsNodes().isNotEmpty() }
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(0)).fetchSemanticsNodes().isNotEmpty()
            }
            waitUntil("the loading indicator goes") { compose.onAllNodesWithTag(PAGE_LOADING_TAG).fetchSemanticsNodes().isEmpty() }
        }
    }

    /**
     * The line under a page's title starts with the plugin's `@title`, which the page can't set: a
     * page that calls itself "Settings" still says whose it is.
     */
    @Test
    fun aPageSaysWhosePageItIs() {
        script(
            "ppowner",
            "-- @command\n-- @title Owner plugin\n-- @page\npage.show{ title = 'Settings', subtitle = 'Keys', cards = { { kind = 'stat', title = 'Saved', value = 1 } } }",
        )
        home { vm ->
            vm.runCommand("gui ppowner")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page names its plugin", 30_000) {
                compose.onAllNodesWithText("Owner plugin · Keys").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue("the page keeps its own title", compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty())
        }
    }

    /**
     * A plugin whose `@title` is "Settings", on a page titled "Settings" with no subtitle, is named
     * under the title by its file name, which the plugin can't make one of Kolahal's.
     */
    @Test
    fun aPageTitledAsItsPluginSaysItsFile() {
        script(
            "ppsettings",
            "-- @command\n-- @title Settings\n-- @page\npage.show{ title = 'Settings', cards = { { kind = 'stat', title = 'Saved', value = 1 } } }",
        )
        home { vm ->
            vm.runCommand("gui ppsettings")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page names its plugin's file", 30_000) {
                compose.onAllNodesWithText("ppsettings").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /**
     * The line under a page's title takes two lines in the open top bar where one is too short: the
     * whole of it shows, with no "…".
     */
    @Test
    fun aLongSubtitleTakesTwoLines() {
        val subtitle = "December 2026: 21 of 31 days set, 5 in a row, the longest 9 days so far"
        script("pplong", "-- @command\n-- @page\npage.show{ title = 'Mood', subtitle = '$subtitle', cards = { { kind = 'stat', value = 1 } } }")
        home { vm ->
            vm.runCommand("gui pplong")
            resumed(PluginPageActivity::class.java)
            val line = "pplong · $subtitle"
            waitUntil("the page shows its subtitle", 30_000) {
                compose.onAllNodesWithText(line, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            val layouts = compose.onAllNodesWithText(line, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                results.firstOrNull()
            }
            assertTrue(
                "the open bar's line takes two lines, whole: ${layouts.map { it.lineCount to it.hasVisualOverflow }}",
                layouts.any { it.lineCount == 2 && !it.hasVisualOverflow },
            )
        }
    }

    /**
     * A page with a `refresh`: its words and `event.label` "Refresh" show in the subtitle. Each test
     * refreshes once: a page's taps with the same args count once in 2 seconds, so a drag down right
     * after Refresh does nothing, as a second quick tap on a button doesn't.
     */
    private val refreshing = """
        -- @command
        -- @page
        page.show{
          title = "Fresh",
          subtitle = ((event and event.label) or "opened") .. " " .. (args[1] or ""),
          refresh = { args = "again" },
          cards = { { kind = "stat", value = 1, label = "Count" } },
        }
    """.trimIndent()

    /** Refresh in the title row of a page with a `refresh` runs the plugin with its args and `event.label` "Refresh". */
    @Test
    fun refreshRunsThePageAgain() {
        script("pprefresh", refreshing)
        home { vm ->
            vm.runCommand("gui pprefresh")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "opened" }
            compose.onNodeWithContentDescription(PluginPage.REFRESH).performClick()
            waitUntil("Refresh runs the page's refresh", 30_000) { subtitle(vm) == "Refresh again" }
        }
    }

    /** A drag down at the top of a page with a `refresh` runs it, as Refresh does. */
    @Test
    fun aDragDownRunsThePageAgain() {
        script("ppdrag", refreshing)
        home { vm ->
            vm.runCommand("gui ppdrag")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "opened" }
            compose.waitForIdle()
            // Far enough for the bar to be open and the pull to pass its threshold.
            compose.onNodeWithTag(pageCardTag(0)).performTouchInput {
                swipeDown(startY = top, endY = top + 480.dp.toPx(), durationMillis = 600)
            }
            waitUntil("a drag down runs the page's refresh", 30_000) { subtitle(vm) == "Refresh again" }
        }
    }

    /** A page shown longer ago than its staleAfter, an hour without one, says its age under its title. */
    @Test
    fun anOldPageSaysItsAge() {
        script("ppage", counter)
        home { vm ->
            vm.runCommand("gui ppage")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Count 1" }
            instrumentation.runOnMainSync {
                vm.pluginPage(open).value = vm.pluginPage(open).value?.let { it.copy(shownAt = it.shownAt - 2 * HOUR_MS) }
            }
            waitUntil("the page says its age") {
                compose.onAllNodesWithText("ppage · Count 1 · Updated 2 h ago").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /**
     * An old page with a refresh runs it once by itself as it comes back to the front, here as Back
     * closes Settings' window over it: it shows as it was until the run ends.
     */
    @Test
    fun anOldPageRunsItsRefreshAsItComesBack() {
        script(
            "ppstale",
            "-- @command\n-- @page\npage.show{ title = 'Stale', subtitle = (event and event.label) or 'opened', refresh = { args = '' }, cards = { { kind = 'stat', value = 1 } } }",
        )
        home { vm ->
            vm.runCommand("gui ppstale")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "opened" }
            stays("a page just shown doesn't run again") { subtitle(vm) == "opened" }

            instrumentation.runOnMainSync { vm.openScreen(Screen.SETTINGS) }
            val settings = resumed(PagesActivity::class.java)
            assertEquals("Settings shows over the page", Screen.SETTINGS, vm.screen.value)
            compose.waitForIdle()
            // Meanwhile the page grows two hours old.
            instrumentation.runOnMainSync {
                vm.pluginPage(open).value = vm.pluginPage(open).value?.let { it.copy(shownAt = it.shownAt - 2 * HOUR_MS) }
            }
            instrumentation.runOnMainSync { settings.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back returns to the page") { vm.screen.value == Screen.PLUGIN_PAGE }
            // The test's compose rule draws a frame only when the test asks: let the window draw the
            // page again, which is what starts the run, as a frame on the phone does.
            compose.waitForIdle()
            waitUntil("the old page runs its refresh", 30_000) { subtitle(vm) == "Refresh" }
        }
    }

    /**
     * A page's previous and next take the ends of its row, its own button between them. A tap on next
     * turns the page; at the end next stays in its place, disabled, and the button between doesn't
     * move; a swipe to the right shows the previous page.
     */
    @Test
    fun previousAndNextTurnThePage() {
        script(
            "ppturn",
            """
            -- @command
            -- @page 2
            local n = tonumber(args[1]) or 2
            page.show{
              title = "Turns",
              subtitle = "Page " .. n,
              cards = { { kind = "stat", value = n, label = "Page" } },
              previous = n > 1 and { label = "Page " .. (n - 1), args = tostring(n - 1) } or nil,
              next = n < 3 and { label = "Page " .. (n + 1), args = tostring(n + 1) } or nil,
              buttons = { { label = "Same", args = "same " .. n } },
            }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppturn")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Page 2" }
            compose.onNodeWithTag(pageButtonTag(0)).assertContentDescriptionEquals("Previous, Page 1")
            compose.onNodeWithTag(pageButtonTag(1)).assert(hasText("Same"))
            compose.onNodeWithTag(pageButtonTag(2)).assertContentDescriptionEquals("Next, Page 3").performClick()
            waitUntil("next turns the page", 30_000) { subtitle(vm) == "Page 3" }

            waitUntil("at the end next stays, disabled") {
                runCatching { compose.onNodeWithTag(pageButtonTag(2)).assertIsNotEnabled() }.isSuccess
            }
            compose.onNodeWithTag(pageButtonTag(1)).assert(hasText("Same"))
            compose.onNodeWithTag(pageCardTag(0)).performTouchInput { swipeRight() }
            waitUntil("a swipe to the right shows the previous page", 30_000) { subtitle(vm) == "Page 2" }
        }
    }

    /**
     * A page's views show under its title, the one on checked. A tap on another runs the plugin with
     * its args, and the page it shows has that one on.
     */
    @Test
    fun aPagesViewsSwitchWhatItShows() {
        script(
            "ppviews",
            """
            -- @command
            -- @page today
            local view = args[1] or "today"
            page.show{
              title = "Views",
              subtitle = view .. " " .. ((event and event.label) or ""),
              views = {
                { label = "Today", args = "today", on = view == "today" },
                { label = "Weeks", args = "weeks", on = view == "weeks" },
              },
              cards = { { kind = "stat", value = 1 } },
            }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppviews")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "today" }
            compose.onNodeWithTag(PAGE_VIEW_TAG + 0).assertIsOn()
            compose.onNodeWithTag(PAGE_VIEW_TAG + 1).assertIsOff().performClick()
            waitUntil("the other view runs, with its label", 30_000) { subtitle(vm) == "weeks Weeks" }
            waitUntil("it is the one on") { runCatching { compose.onNodeWithTag(PAGE_VIEW_TAG + 1).assertIsOn() }.isSuccess }
            compose.onNodeWithTag(PAGE_VIEW_TAG + 0).assertIsOff()
        }
    }

    /** A page's switch moves with the tap: it stays when the run says so, and goes back after a run that fails. */
    @Test
    fun aPagesSwitchMovesWithTheTap() {
        script(
            "ppswitch",
            """
            -- @command
            -- @page
            local t = os.time()
            if args[1] then while os.time() < t + 2 do end end
            if args[1] == "off" then error("no") end
            page.show{ title = "Switch", subtitle = args[1] or "opened", cards = { { kind = "toggles", items = {
              { label = "Daily", on = args[1] == "on", tap = { args = args[1] == "on" and "off" or "on" } },
            } } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppswitch")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "opened" }
            val switch = compose.onNodeWithTag(PAGE_TOGGLE_TAG + 0)
            fun busy() = vm.pluginPage(open).value?.busy == true
            waitUntil("the switch shows") { runCatching { switch.assertIsOff() }.isSuccess }
            switch.performClick()
            waitUntil("the switch moves with the tap") { runCatching { switch.assertIsOn() }.isSuccess }
            assertTrue("the run is still on", busy())
            waitUntil("the run says so", 30_000) { subtitle(vm) == "on" }
            switch.assertIsOn()

            switch.performClick()
            waitUntil("it moves back with the tap") { runCatching { switch.assertIsOff() }.isSuccess }
            assertTrue("the run is still on", busy())
            waitUntil("the run fails", 30_000) { !busy() }
            waitUntil("the switch goes back") { runCatching { switch.assertIsOn() }.isSuccess }
        }
    }

    /** A switch whose run can't start, as its plugin was switched off meanwhile, goes back at once. */
    @Test
    fun aSwitchOfAPluginSwitchedOffGoesBackAtOnce() {
        val s = script(
            "ppoff",
            """
            -- @command
            -- @page
            page.show{ title = "Off", cards = { { kind = "toggles", items = { { label = "Daily", on = false, tap = { args = "on" } } } } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppoff")
            resumed(PluginPageActivity::class.java)
            val switch = compose.onNodeWithTag(PAGE_TOGGLE_TAG + 0)
            waitUntil("the switch shows", 30_000) { runCatching { switch.assertIsOff() }.isSuccess }
            scripts.setEnabled(s.id, false)
            switch.performClick()
            val at = System.currentTimeMillis()
            waitUntil("the run is refused", 5_000) { vm.pluginPage(open).value?.let { it.answered >= 2 && !it.busy } == true }
            waitUntil("the switch goes back", 3_000) { runCatching { switch.assertIsOff() }.isSuccess }
            assertTrue("not after its ten seconds", System.currentTimeMillis() - at < 8_000)
        }
    }

    /** A plugin of three days, whose run takes [seconds] and keeps what a counter on a day was set to. */
    private fun days(name: String, seconds: Int) = script(
        name,
        """
        -- @command
        -- @page 1
        local t = os.clock()
        while os.clock() < t + $seconds do end
        local n = tonumber(args[1]) or 1
        if args[1] == "set" then
          n = tonumber(args[2])
          store.set("day" .. n, args[3])
          log("$name: day " .. n .. " is " .. args[3])
        end
        page.show{
          title = "Days",
          subtitle = "Day " .. n,
          cards = { { kind = "counter", value = tonumber(store.get("day" .. n) or "0"), tap = { args = "set " .. n } } },
          previous = n > 1 and { label = "Day " .. (n - 1), args = tostring(n - 1) } or nil,
          next = n < 3 and { label = "Day " .. (n + 1), args = tostring(n + 1) } or nil,
        }
        """.trimIndent(),
    )

    /** Next tapped twice, then next on the page it shows: the second tap doesn't bring that page back over the third. */
    @Test
    fun aSecondTapOnNextBringsNoPageBack() {
        days("ppdays", seconds = 1)
        home { vm ->
            vm.runCommand("gui ppdays")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Day 1" }
            val next = compose.onNodeWithTag(pageButtonTag(1))
            next.performClick()
            next.performClick()
            waitUntil("next shows its page", 30_000) { subtitle(vm) == "Day 2" }
            waitUntil("its next leads on") { runCatching { next.assert(hasText("Day 3")) }.isSuccess }
            next.performClick()
            waitUntil("and the one after", 30_000) { subtitle(vm) == "Day 3" }
            holdsFor(4_000) { assertEquals("Day 3", subtitle(vm)) }
        }
    }

    /** + and then next at once: the number is kept, and the run that keeps it doesn't bring its page back. */
    private fun plusThenNext(name: String, seconds: Int) {
        days(name, seconds)
        home { vm ->
            vm.runCommand("gui $name")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Day 1" }
            waitUntil("the counter shows") { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("More").performClick()
            compose.onNodeWithTag(pageButtonTag(1)).performClick()
            if (seconds > 0) {
                compose.mainClock.advanceTimeBy(SETTLE_MS + 100)
                assertEquals("the counter ran before the next page came", "Day 1", subtitle(vm))
            }
            waitUntil("next shows its page", 30_000) { subtitle(vm) == "Day 2" }
            // The test's clock moves only here: the card with the number goes, or has sent it already.
            compose.waitForIdle()
            waitUntil("the number is kept", 30_000) { logged("$name: day 1 is 1") }
            waitUntil("no run is on", 30_000) { vm.pluginPage(open).value?.busy == false }
            compose.waitForIdle()
            holdsFor(1_000) { assertEquals("Day 2", subtitle(vm)) }
        }
    }

    /** The next page is there before the counter runs by itself: its number is sent as its card goes. */
    @Test
    fun plusAndThenAQuickNextStaysOnTheNextPage() = plusThenNext("ppplusa", seconds = 0)

    /** The counter runs while the next page is on its way. */
    @Test
    fun plusAndThenASlowNextStaysOnTheNextPage() = plusThenNext("ppplusb", seconds = 2)

    /**
     * A page's button that opens a link shows the mark for a link out, in its icon's place; a button
     * that runs the plugin doesn't. The page here is set as a run that showed it would set it.
     */
    @Test
    fun aButtonThatOpensALinkHasTheLinkMark() {
        script("pplink", counter)
        home { vm ->
            vm.runCommand("gui pplink")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Count 1" }
            assertTrue(
                "a button that runs the plugin has no link mark",
                compose.onAllNodesWithTag(PAGE_LINK_MARK_TAG, useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
            )
            val site = WidgetSpec.Button("Open site", WidgetTap(url = "https://example.com", label = "Open site"), icon = "star")
            instrumentation.runOnMainSync {
                vm.pluginPage(open).value = vm.pluginPage(open).value?.let { s -> s.copy(page = s.page?.copy(buttons = listOf(site))) }
            }
            waitUntil("the link's button shows its mark") {
                compose.onAllNodesWithTag(PAGE_LINK_MARK_TAG, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithTag(pageButtonTag(0)).assert(hasText("Open site"))
        }
    }

    /**
     * A page still loading whose run ends without a page shows what the run wrote to the log, and
     * stays open. Try again runs the plugin again, as a tap on the page does, and that run fills it.
     */
    @Test
    fun aRunWithoutAPageSaysWhatItWroteAndTryAgainRunsIt() {
        script(
            "ppfail",
            """
            -- @command
            -- @page
            if event and event.name == "page" then
              page.show{ title = "News", cards = { { kind = "stat", title = "Stories", value = 3 } } }
            else
              log("Couldn't fetch the news", "HTTP 503")
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppfail")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page says what the run wrote", 30_000) {
                compose.onAllNodesWithText("Couldn't fetch the news", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(PAGE_FAILURE_TAG).assertIsDisplayed()
            compose.onNodeWithText("HTTP 503", useUnmergedTree = true).assertIsDisplayed()
            stays("the page stays open") { vm.screen.value == Screen.PLUGIN_PAGE }

            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("Try again fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(0)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /** A run that ends in an error shows the error's line on the page still loading. */
    @Test
    fun aRunThatFailsShowsItsErrorOnThePage() {
        script("ppboom", "-- @command\n-- @page\nerror('the feed has moved')")
        home { vm ->
            vm.runCommand("gui ppboom")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page shows the error", 30_000) {
                compose.onAllNodesWithText("ppboom: the feed has moved", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(Screen.PLUGIN_PAGE, vm.screen.value)
        }
    }

    /**
     * A long-press on a row with a menu opens it on the page, without Arrange widgets, and an entry
     * runs as a tap on the page does: `event.name` "page", with the entry's label and args.
     */
    @Test
    fun aRowsMenuOpensOnThePage() {
        script(
            "ppmenu",
            """
            -- @command
            -- @page
            local said = "none"
            if event and event.name == "page" then said = (event.label or "") .. " " .. (args[1] or "") end
            page.show{
              title = "Menu",
              subtitle = said,
              cards = { { kind = "list", items = { { title = "Haircut", menu = { { label = "Remove", args = "remove" } } } } } },
            }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppmenu")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "none" }
            waitUntil("the row shows") {
                compose.onAllNodesWithText("Haircut", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasText("Haircut"), useUnmergedTree = true).performTouchInput { longClick() }
            waitUntil("the row's menu opens") { runCatching { compose.sheetAction("Remove").fetchSemanticsNode() }.isSuccess }
            assertTrue(
                "a page's menu has no Arrange widgets",
                compose.onAllNodesWithText(WidgetMenus.ARRANGE).fetchSemanticsNodes().isEmpty(),
            )
            compose.sheetAction("Remove").performClick()
            waitUntil("the entry runs as a tap on the page", 30_000) { subtitle(vm) == "Remove remove" }
        }
    }

    /**
     * A row's tap with `page = "plugin"` opens its run's page over the list, loading at once. Back
     * returns to the list as it was, scrolled where it was, without running the plugin again; Back on
     * the list closes the page.
     */
    @Test
    fun aRowOpensItsOwnPageAndBackReturnsToTheList() {
        script(
            "pprows",
            """
            -- @command
            -- @page
            if args[1] == "row" then
              local t = os.time()
              while os.time() < t + 2 do end
              page.show{ title = "Item " .. args[2], cards = { { kind = "stat", value = tonumber(args[2]) } } }
            else
              log("pprows listed")
              local items = {}
              for i = 1, 40 do items[i] = { title = "Row " .. i, tap = { args = "row " .. i, page = "plugin" } } end
              page.show{ title = "Rows", cards = { { kind = "list", items = items } } }
            end
            """.trimIndent(),
        )
        val logs = LogRepository.get(context)
        fun listed() = logs.recent(50, afterId = logLines.start).count { StyledText.plain(it.text).contains("pprows listed") }
        home { vm ->
            vm.runCommand("gui pprows")
            val pages = resumed(PluginPageActivity::class.java)
            waitUntil("the list shows", 30_000) { compose.onAllNodesWithText("Row 1").fetchSemanticsNodes().isNotEmpty() }
            // Only the rows in view are made.
            compose.onNodeWithText("Row 30").assertDoesNotExist()
            compose.onNodeWithTag(PAGE_CARDS_TAG).performScrollToNode(hasText("Row 30"))
            compose.onNodeWithText("Row 30").performClick()
            waitUntil("the row's page opens over the list, loading") {
                compose.onAllNodesWithTag(PAGE_LOADING_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(null to 1, shown(vm))
            waitUntil("its run fills it", 30_000) { shown(vm) == ("Item 30" to 1) }

            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back returns to the list") { shown(vm) == ("Rows" to 0) }
            waitUntil("scrolled where it was") { runCatching { compose.onNodeWithText("Row 30").assertIsDisplayed() }.isSuccess }
            stays("the list doesn't run again") { listed() == 1 }
            assertEquals(Screen.PLUGIN_PAGE, vm.screen.value)

            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back on the list closes the window") { pages.isDestroyed }
        }
    }

    /**
     * `gui <plugin> <words>` while the plugin's window is there opens the page anew, at its top: also when its run ends before the
     * page of before has faded, whose list the new one then takes over.
     */
    @Test
    fun aPageOpenedAnewStartsAtItsTop() {
        script(
            "ppanew",
            """
            -- @command
            -- @page
            local items = {}
            for i = 1, 40 do items[i] = { title = "Row " .. i } end
            page.show{ title = "Page " .. (args[1] or ""), cards = { { kind = "list", items = items } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppanew one")
            resumed(PluginPageActivity::class.java)
            waitUntil("the list shows", 30_000) { compose.onAllNodesWithText("Row 1").fetchSemanticsNodes().isNotEmpty() }
            for (next in listOf("two", "three")) {
                compose.onNodeWithTag(PAGE_CARDS_TAG).performScrollToNode(hasText("Row 30"))
                compose.onNodeWithText("Row 1").assertDoesNotExist()
                vm.runCommand("gui ppanew $next")
                waitUntil("page $next shows", 30_000) { shown(vm) == ("Page $next" to 0) }
                waitUntil("page $next starts at its top") { runCatching { compose.onNodeWithText("Row 1").assertIsDisplayed() }.isSuccess }
            }
        }
    }

    /**
     * With a page opened from it on top, a page opened anew starts at its top as well, while Back to it finds it where it was
     * scrolled to.
     */
    @Test
    fun aPageOpenedAnewFromUnderAnotherStartsAtItsTop() {
        script(
            "ppunder",
            """
            -- @command
            -- @page
            if args[1] == "row" then
              page.show{ title = "One row", cards = { { kind = "text", text = "Alone" } } }
            else
              local items = {}
              for i = 1, 40 do items[i] = { title = "Row " .. i, tap = { args = "row", page = "plugin" } } end
              page.show{ title = "Page " .. (args[1] or ""), cards = { { kind = "list", items = items } } }
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppunder one")
            val window = resumed(PluginPageActivity::class.java)
            waitUntil("the list shows", 30_000) { compose.onAllNodesWithText("Row 1").fetchSemanticsNodes().isNotEmpty() }
            fun openRow() {
                compose.onNodeWithTag(PAGE_CARDS_TAG).performScrollToNode(hasText("Row 30"))
                compose.onNodeWithText("Row 30").performClick()
                waitUntil("the row's page shows", 30_000) { shown(vm) == ("One row" to 1) }
                compose.waitForIdle()
            }
            openRow()
            instrumentation.runOnMainSync { window.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back leads to the list") { shown(vm) == ("Page one" to 0) }
            compose.waitForIdle()
            compose.onNodeWithText("Row 30").assertIsDisplayed()
            openRow()
            vm.runCommand("gui ppunder two")
            waitUntil("page two shows", 30_000) { shown(vm) == ("Page two" to 0) }
            waitUntil("page two starts at its top") { runCatching { compose.onNodeWithText("Row 1").assertIsDisplayed() }.isSuccess }
        }
    }

    /**
     * A page with a `back` runs it as Back takes away the page over it, however new it is: what was changed there shows at once. The
     * run's label is "Back".
     */
    @Test
    fun aPageWithABackRunsItAsBackLeadsToIt() {
        script(
            "ppback",
            """
            -- @command
            -- @page
            if args[1] == "add" then
              store.set("n", tostring(tonumber(store.get("n") or "0") + 1))
              page.show{ title = "Added", cards = { { kind = "text", text = "One more" } } }
            else
              local n = store.get("n") or "0"
              page.show{
                title = "Count " .. n .. (event and event.label and " " .. event.label or ""), back = { args = "list" },
                cards = { { kind = "list", items = { { title = "Add one", tap = { args = "add", page = "plugin" } } } } },
              }
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppback")
            val pages = resumed(PluginPageActivity::class.java)
            waitUntil("the page shows", 30_000) { shown(vm) == ("Count 0" to 0) }
            compose.onNodeWithText("Add one").performClick()
            waitUntil("the page over it shows", 30_000) { shown(vm) == ("Added" to 1) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back leads to it, and it runs", 30_000) { shown(vm) == ("Count 1 Back" to 0) }
            // What a web card of the page's is still saving as Back comes is there for the run.
            compose.onNodeWithText("Add one").performClick()
            waitUntil("the page over it shows again", 30_000) { shown(vm) == ("Added" to 1) }
            compose.waitForIdle()
            val script = scripts.byName("ppback")!!
            instrumentation.runOnMainSync {
                WebData.order.work("ppback", { Thread.sleep(500); KvStore(context, ScriptRepository.scopeOf(script.id)).set("n", "9") }) {}
                pages.onBackPressedDispatcher.onBackPressed()
            }
            waitUntil("the run waits for it", 30_000) { shown(vm) == ("Count 9 Back" to 0) }
        }
    }

    /**
     * A contents card (`kind = "contents"`): an item's tap opens its page over it, and Back returns to the sections as they
     * were folded. A run that shows the page again leaves them so, and says what is done now.
     */
    @Test
    fun aContentsCardKeepsItsFoldsAsRunsShowItAgain() {
        script(
            "ppcontents",
            """
            -- @command
            -- @page
            if args[1] == "lesson" then
              page.show{ title = "Lesson", cards = { { kind = "text", text = "What atoms are made of" } } }
            else
              page.show{
                title = "Course",
                subtitle = args[1] or "begun",
                cards = { { kind = "contents", sections = {
                  { title = "Molecules", items = { { title = "Atoms", done = args[1] and 1 or 0.4, now = true } } },
                  { title = "Reactions", items = { { title = "Rust", tap = { args = "lesson", page = "plugin" } } } },
                } } },
                buttons = { { label = "Finish", args = "finished" } },
              }
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppcontents")
            val pages = resumed(PluginPageActivity::class.java)
            waitUntil("the first section shows its item", 30_000) { compose.onAllNodesWithTag(pageSectionRowTag(0, 0, 0)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(pageSectionTag(0, 1)).performClick()
            compose.onNodeWithTag(pageSectionTag(0, 0)).performClick()
            waitUntil("the first is folded") { compose.onAllNodesWithTag(pageSectionRowTag(0, 0, 0)).fetchSemanticsNodes().isEmpty() }

            compose.onNodeWithTag(pageSectionRowTag(0, 1, 0)).performClick()
            waitUntil("the item's page opens over it", 30_000) { shown(vm) == ("Lesson" to 1) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back returns to the sections") { shown(vm) == ("Course" to 0) }
            waitUntil("the second is open") { compose.onAllNodesWithTag(pageSectionRowTag(0, 1, 0)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(pageSectionRowTag(0, 0, 0)).assertDoesNotExist()

            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("a run shows it again", 30_000) { subtitle(vm) == "finished" }
            waitUntil("with what is done now") { compose.onAllNodesWithText("1 of 1 done").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(pageSectionRowTag(0, 0, 0)).assertDoesNotExist()
            compose.onNodeWithTag(pageSectionRowTag(0, 1, 0)).assertExists()
        }
    }

    /** + and then Back at once, on a page over another: the number is kept, and the page under stays. */
    @Test
    fun plusAndThenBackKeepsTheNumber() {
        script(
            "ppplusc",
            """
            -- @command
            -- @page
            if args[1] == "set" then log("ppplusc: set to " .. args[2]) end
            if args[1] then
              page.show{ title = "Water", cards = { { kind = "counter", value = 5, tap = { args = "set" } } } }
            else
              page.show{ title = "Days", cards = { { kind = "list", items = { { title = "Today", tap = { args = "open", page = "plugin" } } } } } }
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppplusc")
            resumed(PluginPageActivity::class.java)
            waitUntil("the list shows", 30_000) { compose.onAllNodesWithText("Today").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Today").performClick()
            waitUntil("the row's page opens over it", 30_000) { shown(vm) == ("Water" to 1) }
            waitUntil("the counter shows") { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            // The test's clock stands still, so the counter hasn't sent its number as Back takes its page.
            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("More").performClick()
            instrumentation.runOnMainSync { vm.leavePluginPage(vm.pluginPage(open).value) }
            assertEquals("Days" to 0, shown(vm))
            assertFalse("the number was sent before Back", logged("ppplusc: set to 6"))
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            waitUntil("the number is kept", 30_000) { logged("ppplusc: set to 6") }
            waitUntil("no run is on", 30_000) { vm.pluginPage(open).value?.busy == false }
            assertEquals("Days" to 0, shown(vm))
        }
    }

    /**
     * A button with a form and `page = "plugin"`: Save opens its run's page over the page, as a tap
     * without a form does, and the run gets the form's values. Back returns to the page it was asked from.
     */
    @Test
    fun aButtonsFormOpensItsPageOverThePage() {
        script(
            "ppform",
            """
            -- @command
            -- @page
            local picked = event and event.values and event.values.fruit
            if picked then
              page.show{ title = "Picked " .. picked, cards = { { kind = "stat", value = 1, label = picked } } }
            else
              page.show{
                title = "Fruit",
                cards = { { kind = "stat", value = 0, label = "None yet" } },
                buttons = { {
                  label = "Pick", icon = "chevron_right", args = "pick", page = "plugin",
                  form = { title = "Pick a fruit", fields = { { name = "fruit", kind = "choice", label = "Fruit", choices = { "pear", "plum" } } } },
                } },
              }
            end
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppform")
            val pages = resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { shown(vm) == ("Fruit" to 0) }
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("the form opens over the page") { compose.onAllNodesWithText("Pear").fetchSemanticsNodes().isNotEmpty() }
            // A form of one choice saves on a tap; the chip shows the word capitalized.
            compose.onNodeWithText("Pear").performClick()
            waitUntil("its run's page opens over the page", 30_000) { shown(vm) == ("Picked pear" to 1) }

            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back returns to the page it was asked from") { shown(vm) == ("Fruit" to 0) }
        }
    }

    /**
     * A list on a page shows every row it was given, more than its size holds on the widgets page
     * (a 4x2 list shows two or three there): each is a row of the page's own list, which scrolls.
     */
    @Test
    fun aListOnAPageShowsEveryRow() {
        script(
            "pplist",
            """
            -- @command
            -- @page
            local items = {}
            for i = 1, 12 do items[i] = { title = "Row " .. i, tap = { args = "row " .. i } } end
            page.show{ title = "Rows", cards = { { kind = "list", size = "4x2", items = items } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui pplist")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(0)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(PAGE_CARDS_TAG).performScrollToNode(hasText("Row 12"))
            compose.onNodeWithText("Row 12").assertIsDisplayed()
            // Its tap runs the plugin in place: no arrow.
            compose.onAllNodesWithTag(ROW_ARROW_TAG, useUnmergedTree = true).assertCountEquals(0)
        }
    }

    /**
     * A list on a page keeps 60 rows, where a widget's keeps 12: the 60th can be scrolled to, and a
     * 61st is left out. An empty list is one row tall, whatever its size.
     */
    @Test
    fun aListOnAPageKeepsSixtyRowsAndAnEmptyOneIsOneLineTall() {
        script(
            "pp60",
            """
            -- @command
            -- @page
            local items = {}
            for i = 1, 61 do items[i] = { title = "Story " .. i } end
            page.show{ title = "Stories", cards = {
              { kind = "list", size = "4x4", items = {}, empty = "No stories" },
              { kind = "list", items = items },
            } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui pp60")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(1)).fetchSemanticsNodes().isNotEmpty()
            }
            val empty = compose.onNodeWithTag(pageCardTag(0)).getUnclippedBoundsInRoot().height
            assertTrue("an empty 4x4 list is one row tall, not $empty", empty < 100.dp)
            compose.onNodeWithTag(PAGE_CARDS_TAG).performScrollToNode(hasText("Story 60"))
            compose.onNodeWithText("Story 60").assertIsDisplayed()
            assertTrue(
                "a 61st row is left out",
                compose.onAllNodesWithText("Story 61", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
            )
        }
    }

    /**
     * On a page a card's own title names it, with its badge, over a list's rows, and a card without one has no name
     * line: the page's title is in the top bar alone, not over each card.
     */
    @Test
    fun anUntitledCardHasNoNameLine() {
        script(
            "ppnames",
            """
            -- @command
            -- @page
            page.show{ title = "Screen time", cards = {
              { kind = "list", items = { { title = "Maps" }, { title = "Mail" } } },
              { kind = "list", title = "Weeks", badge = "4", items = { { title = "5 Dec" } } },
              { kind = "text", size = "4x2", text = "Android keeps about four weeks." },
            } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppnames")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(2)).fetchSemanticsNodes().isNotEmpty()
            }
            fun inCard(i: Int, text: String) =
                compose.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(pageCardTag(i))), useUnmergedTree = true)
            assertTrue("a text has no name line", inCard(2, "Screen time").fetchSemanticsNodes().isEmpty())
            // An untitled list starts with its first row: the page's title is in the top bar.
            compose.onNodeWithTag(pageCardTag(0)).assert(hasText("Maps"))
            inCard(1, "Weeks").onFirst().assertIsDisplayed()
            inCard(1, "4").onFirst().assertIsDisplayed()
        }
    }

    /**
     * On a page a row's title too long for one line takes more, beside its trailing text, and shows
     * whole: no "…", where a widget's row keeps one line.
     */
    @Test
    fun aLongRowTitleShowsWhole() {
        val title = "Show HN: A terminal launcher for Android that runs Lua plugins"
        script(
            "pplong",
            """
            -- @command
            -- @page
            page.show{ title = "Stories", cards = { { kind = "list", items = {
              { title = "$title", detail = "312 points", trailing = "4 h", tap = { args = "open" } },
            } } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui pplong")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val layouts = ArrayList<TextLayoutResult>()
            compose.onNodeWithText(title, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertTrue("the title takes more than a line", layout.lineCount > 1)
            assertFalse("the title ends in …", layout.isLineEllipsized(layout.lineCount - 1))
            assertFalse("the title is cut", layout.hasVisualOverflow)
        }
    }

    /**
     * On a page a text, a stat and an agenda show every word, value and event, and each card is as
     * tall as what it holds: no line is cut, and no room is left under the last one.
     * - A 400-character text in a 4x1 card shows its last word.
     * - A 4x1 stat with a target and three smaller values, which the wide layout on a phone has no
     *   room for whole, keeps all three: the card takes the large layout.
     * - An agenda shows every event of its days, where a 4x2 card shows three and "+3 more".
     */
    @Test
    fun aLongTextShowsItsLastWordAndAStatEveryValue() {
        // 400 characters.
        val text = "Every second counts toward your life total. ".repeat(8) + "And so does reading this reminder, word by word."
        script(
            "pptext",
            """
            -- @command
            -- @page
            local day = 86400
            local at = os.time() + 3600
            page.show{ title = "Comic", cards = {
              { kind = "text", size = "4x1", text = "$text" },
              { kind = "stat", value = "4,210", label = "Steps today", target = "8,000", more = {
                { value = "3,800", label = "A day this week" }, { value = "12,400", label = "Most in a day" }, { value = "1,250", label = "Least in a day" },
              } },
              { kind = "agenda", days = 5, events = {
                { title = "Music", starts = at }, { title = "Video", starts = at + day },
                { title = "Cloud storage", starts = at + day + 600 }, { title = "Password manager", starts = at + day + 1200 },
                { title = "News", starts = at + 2 * day }, { title = "Phone", starts = at + 3 * day },
              } },
            } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui pptext")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(2)).fetchSemanticsNodes().isNotEmpty()
            }
            val layouts = ArrayList<TextLayoutResult>()
            val words = compose.onNodeWithText(text, useUnmergedTree = true)
            words.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse("the text ends in …", layout.isLineEllipsized(layout.lineCount - 1))
            assertFalse("the text is cut", layout.hasVisualOverflow)
            // The text's place is the card less its edges: its lines fill it, less a few dp.
            val room = layout.size.height - layout.getLineBottom(layout.lineCount - 1)
            val density = context.resources.displayMetrics.density
            assertTrue("the text card leaves ${room / density} dp under its last line", room / density in 0f..12f)

            // In the large layout each smaller value is its own value over its label.
            for (label in listOf("A day this week", "Most in a day", "Least in a day")) {
                compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(pageCardTag(1))), useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed()
            }
            // The values end at the card's edge: 14 dp, nothing cut.
            val stat = compose.onNodeWithTag(pageCardTag(1)).getUnclippedBoundsInRoot()
            val least = compose.onNode(hasText("Least in a day") and hasAnyAncestor(hasTestTag(pageCardTag(1))), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue("the stat leaves ${stat.bottom - least.bottom} under its values", stat.bottom - least.bottom in 0.dp..24.dp)

            val agenda = compose.onNodeWithTag(pageCardTag(2)).performScrollTo().getUnclippedBoundsInRoot()
            for (event in listOf("Music", "Video", "Cloud storage", "Password manager", "News", "Phone")) {
                compose.onNode(hasText(event) and hasAnyAncestor(hasTestTag(pageCardTag(2))), useUnmergedTree = true).assertExists()
            }
            assertTrue("no \"more\" line", compose.onAllNodesWithText("more", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            // The last event's row ends where the card's content ends: 14 dp of edge, a few spare.
            val last = compose.onNode(hasText("Phone") and hasAnyAncestor(hasTestTag(pageCardTag(2))), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val under = agenda.bottom - last.bottom
            assertTrue("the agenda leaves $under under its last event", under >= 0.dp && under <= 32.dp)
        }
    }

    /**
     * For a screen reader a page's list with its own title is a heading that says how many rows it
     * has, and each row is an item of its own, also one without a tap: not one long sentence.
     */
    @Test
    fun aListsRowsAreItemsUnderItsHeading() {
        script(
            "ppitems",
            """
            -- @command
            -- @page
            page.show{ title = "News", cards = { { kind = "list", title = "Front page", items = {
              { title = "Story 1" }, { title = "Story 2", detail = "12 points" }, { title = "Story 3" },
            } } } }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppitems")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) {
                compose.onAllNodesWithTag(pageCardTag(0)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(isHeading() and hasContentDescription("Front page: 3 items")).assertExists()
            // Its own item: the card's says the heading alone.
            val row = compose.onNode(hasText("Story 2")).fetchSemanticsNode()
            assertNull("the row is no part of the card's item", row.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals(listOf("Story 2", "12 points"), row.config[SemanticsProperties.Text].map { it.text })
        }
    }

    /**
     * For a screen reader the loading indicator says "Loading", the page's title is its heading, and a
     * card without a title doesn't repeat it. Once a run that a tap started shows its page, the title
     * and subtitle are said, the first page too.
     */
    @Test
    fun aScreenReaderHearsThePageOnceAndWhatARunChanged() {
        script(
            "ppsaid",
            """
            -- @command
            -- @page 1
            local n = tonumber(args[1]) or 1
            if n == 1 then
              local t = os.time()
              while os.time() < t + 2 do end
            end
            page.show{
              title = "Said",
              subtitle = "Page " .. n,
              cards = { { kind = "text", text = "Plain words " .. n } },
              buttons = { { label = "Next", icon = "chevron_right", args = tostring(n + 1) } },
            }
            """.trimIndent(),
        )
        fun said() = compose.onNodeWithTag(PAGE_SAID_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        home { vm ->
            vm.runCommand("gui ppsaid")
            resumed(PluginPageActivity::class.java)
            waitUntil("the loading page says so") {
                compose.onAllNodes(hasTestTag(PAGE_LOADING_TAG) and hasContentDescription(PageSaid.LOADING)).fetchSemanticsNodes().isNotEmpty()
            }
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Page 1" }
            assertTrue("the title is a heading", compose.onAllNodes(isHeading() and hasText("Said")).fetchSemanticsNodes().isNotEmpty())
            compose.onNode(hasContentDescription("Plain words 1")).assertExists()
            assertTrue(
                "no card repeats the page's title",
                compose.onAllNodes(hasContentDescription("Said:", substring = true)).fetchSemanticsNodes().isEmpty(),
            )
            waitUntil("the page a tap opened is said") { said() == listOf("Said, Page 1") }
            assertNotNull("it is a live region", compose.onNodeWithTag(PAGE_SAID_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))

            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("the button's run changes the page", 30_000) { subtitle(vm) == "Page 2" }
            waitUntil("and that is said") { said() == listOf("Said, Page 2") }
        }
    }

    /**
     * A command typed at the prompt writes to the log, in the GUI style too: page.show returns false,
     * and `gui <plugin>` is what opens the page.
     */
    @Test
    fun aTypedCommandWritesToTheLog() {
        script(
            "pptyped",
            "-- @command\n-- @page\nif not page.show{ title = 'Typed', cards = { { kind = 'stat', value = 1 } } } then log('pptyped: ' .. (args[1] or 'bare')) end",
        )
        home { vm ->
            vm.runCommand("pptyped")
            waitUntil("the plugin writes to the log", 30_000) { logged("pptyped: bare") }
            vm.runCommand("pptyped month")
            waitUntil("a subcommand writes to the log too", 30_000) { logged("pptyped: month") }
            stays("no page opens") { vm.page.value == null && vm.pluginPage(open).value == null }
        }
    }

    @Test
    fun aRunOnATimerOpensNoPage() {
        val s = script("pptimer", counter)
        home { vm ->
            // As the timer starts it: not a run you started, though the run may open a page.
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_EVENT to """{"name":"every"}""",
                        ScriptWorker.KEY_PAGE to true,
                    )
                )
            }
            val logs = LogRepository.get(context)
            waitUntil("the run says why") {
                logs.recent(50, afterId = logLines.start).any {
                    StyledText.plain(it.text).contains("page.show only opens when you start the plugin")
                }
            }
            stays("no page opens") { vm.page.value == null && vm.pluginPage(open).value == null }
        }
    }

    /**
     * A page whose run ends while another window is in front, Settings here, doesn't come
     * up over it: a line says the page is ready, and Settings stays.
     */
    @Test
    fun aPageThatEndsOverSettingsWaitsInTheLog() {
        val s = script("ppover", counter)
        val logs = LogRepository.get(context)
        home { vm ->
            instrumentation.runOnMainSync { vm.openScreen(Screen.SETTINGS) }
            resumed(PagesActivity::class.java)
            // As a widget's tap starts it: a run you started, that may open its page.
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_PAGE to true,
                    )
                )
            }
            waitUntil("a line says the page is ready") {
                logs.recent(50, afterId = logLines.start).any { StyledText.plain(it.text).contains("Counter is ready") }
            }
            stays("Settings stays") { vm.screen.value == Screen.SETTINGS && vm.pluginPage(open).value == null }
        }
    }

    /**
     * Two quick taps on a page's button run it twice, as on a card: the second waits, then runs (a
     * counter's Add one adds two). The button shows its run in its icon's place while it is on.
     */
    @Test
    fun quickTapsOnAButtonCountAndTheButtonShowsItsRun() {
        script(
            "ppquick",
            """
            -- @command
            -- @page
            local n = tonumber(store.get("n") or "0") or 0
            if args[1] == "add" then
              local t = os.time()
              while os.time() < t + 2 do end
              n = n + 1
            else
              n = 0
            end
            store.set("n", tostring(n))
            page.show{
              title = "Quick",
              subtitle = "Count " .. n,
              cards = { { kind = "stat", value = n } },
              buttons = { { label = "Add one", icon = "add", args = "add" } },
            }
            """.trimIndent(),
        )
        home { vm ->
            vm.runCommand("gui ppquick")
            resumed(PluginPageActivity::class.java)
            waitUntil("the run fills the page", 30_000) { subtitle(vm) == "Count 0" }
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("the button shows its run") {
                compose.onAllNodesWithTag(PAGE_BUTTON_RUN_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            waitUntil("both taps run", 30_000) { subtitle(vm) == "Count 2" }
            waitUntil("the button's icon comes back") {
                compose.onAllNodesWithTag(PAGE_BUTTON_RUN_TAG, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
        }
    }

    /**
     * A widget's menu entry with `page = "plugin"`, as the parser reads it, opens the plugin's page at
     * once, loading, as a tap with it does, and its run fills the page.
     */
    @Test
    fun aMenuEntryOpensThePageAtOnce() {
        script(
            "ppmenupage",
            "-- @command\n-- @page\nlocal t = os.time()\nwhile os.time() < t + 2 do end\n" +
                "page.show{ title = 'Month', subtitle = (event and event.label) or 'none', cards = { { kind = 'stat', value = 1 } } }",
        )
        val spec = WidgetParser.parse(
            mapOf("value" to 1, "menu" to listOf(mapOf("label" to "Month", "args" to "month", "page" to "plugin"))),
            WidgetKind.STAT, { it }, { it },
        )
        home { vm ->
            waitUntil("the view model reads the plugin") { vm.widgetScripts.value?.get("ppmenupage") != null }
            instrumentation.runOnMainSync { vm.widgetActions.tap("ppmenupage", spec.base.menu.single()) }
            resumed(PluginPageActivity::class.java)
            waitUntil("the page opens at once, loading") { compose.onAllNodesWithTag(PAGE_LOADING_TAG).fetchSemanticsNodes().isNotEmpty() }
            waitUntil("the run fills it", 30_000) { subtitle(vm) == "Month" }
        }
    }

    /**
     * The plugins' process stops while a card's tap loads the plugin's page (`restart plugins`, or a plugin that took
     * too much memory). Back, and the same tap again: its run fills the page, and the page waits for nothing more.
     */
    @Test
    fun aTapAfterAStoppedRunFillsThePage() {
        val s = script(
            "ppstopped",
            "-- @command\n-- @page\nif not store.get('ran') then store.set('ran', '1'); while true do sleep(0.1) end end\n" +
                "page.show{ title = 'Second', cards = { { kind = 'stat', value = 1 } } }",
        )
        val tap = WidgetTap(args = "", toPage = true)
        home { vm ->
            waitUntil("the view model reads the plugin") { vm.widgetScripts.value?.get(s.name) != null }
            instrumentation.runOnMainSync { vm.widgetActions.tap(s.name, tap) }
            val pages = resumed(PluginPageActivity::class.java)
            waitUntil("the first run is on", 30_000) { com.mtwabpin.kolahal.data.KvStore(context, ScriptRepository.scopeOf(s.id)).get("ran") != null }
            vm.runCommand("restart plugins")
            waitUntil("the plugins' process stopped", 10_000) { logged("Plugin process stopped") }
            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("Back closes the page") { pages.isDestroyed }
            // Past the 2 seconds in which a second tap waits.
            Thread.sleep(2_500)
            instrumentation.runOnMainSync { vm.widgetActions.tap(s.name, tap) }
            waitUntil("its run fills the page", 60_000) { shown(vm).first == "Second" }
            waitUntil("no run is on") { vm.pluginPage(open).value?.busy == false }
        }
    }

    /**
     * A card's tap with a form and `page = "plugin"`: Save opens the plugin's page, loading, as the
     * tap without a form opens it at once, and the run with the form's values fills it.
     */
    @Test
    fun aCardsFormOpensThePageOnSave() {
        script(
            "ppcardform",
            "-- @command\n-- @page\nlocal t = os.time()\nwhile os.time() < t + 2 do end\n" +
                "local picked = event and event.values and event.values.fruit\n" +
                "page.show{ title = 'Picked ' .. (picked or 'none'), cards = { { kind = 'stat', value = 1 } } }",
        )
        val fruit = mapOf("name" to "fruit", "kind" to "choice", "label" to "Fruit", "choices" to listOf("pear", "plum"))
        val spec = WidgetParser.parse(
            mapOf(
                "value" to 1,
                "tap" to mapOf("args" to "pick", "page" to "plugin", "form" to mapOf("title" to "Pick a fruit", "fields" to listOf(fruit))),
            ),
            WidgetKind.STAT, { it }, { it },
        )
        home { vm ->
            waitUntil("the view model reads the plugin") { vm.widgetScripts.value?.get("ppcardform") != null }
            instrumentation.runOnMainSync { vm.widgetActions.tap("ppcardform", spec.base.tap!!) }
            waitUntil("the form opens over home") { compose.onAllNodesWithText("Pear").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Pear").performClick()
            resumed(PluginPageActivity::class.java)
            waitUntil("the page opens on Save, loading") { compose.onAllNodesWithTag(PAGE_LOADING_TAG).fetchSemanticsNodes().isNotEmpty() }
            waitUntil("the run fills it", 30_000) { shown(vm).first == "Picked pear" }
        }
    }

    /**
     * With its page switched off on its sheet ([PluginParts]), a widget's tap with `page = "plugin"`
     * opens no page: it runs the plugin, and home turns to the log, where the run writes, as
     * `page = "log"` does.
     */
    @Test
    fun aPageTapWithItsPageOffTurnsHomeToTheLog() {
        val s = script("pptapoff", "-- @command\n-- @page\nif not page.show{ title = 'Tap', cards = { { kind = 'stat', value = 1 } } } then log('pptapoff: no page') end")
        scripts.setPart(s.id, PluginParts.PAGE, false)
        val logs = LogRepository.get(context)
        home { vm ->
            waitUntil("the view model reads the switch") { vm.widgetScripts.value?.get(s.name)?.pageOn == false }
            runBlocking {
                val turned = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(10_000) { vm.logTurns.first() } }
                instrumentation.runOnMainSync { vm.widgetActions.tap("pptapoff", WidgetTap(args = "", toPage = true)) }
                assertNotNull("home turns to the log", turned.await())
            }
            waitUntil("the plugin writes to the log", 30_000) {
                logs.recent(50, afterId = logLines.start).any { StyledText.plain(it.text).contains("pptapoff: no page") }
            }
            stays("no page opens") { vm.page.value == null && vm.pluginPage(open).value == null }
        }
    }

    /**
     * With its page switched off on its sheet ([PluginParts]), `gui <plugin>` runs the plugin as its
     * typed command does, with its `@page` line's words, and a run that could open the page gets false
     * from page.show: either way the plugin writes to the log.
     */
    @Test
    fun aPageSwitchedOffDoesNotOpen() {
        val s = script(
            "ppoff",
            "-- @command\n-- @page month\nif not page.show{ title = 'Off', cards = { { kind = 'stat', value = 1 } } } then log('ppoff: ' .. (args[1] or 'no page')) end",
        )
        scripts.setPart(s.id, PluginParts.PAGE, false)
        home { vm ->
            vm.runCommand("gui ppoff")
            waitUntil("gui runs it, and it writes to the log", 30_000) { logged("ppoff: month") }
            assertFalse(logged("No GUI screen called ppoff"))

            // As `gui` or a widget's tap starts it: a run you started, that may open its page.
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_PAGE to true,
                    )
                )
            }
            waitUntil("the plugin writes to the log") { logged("ppoff: no page") }
            stays("no page opens") { vm.page.value == null && vm.pluginPage(open).value == null }
        }
    }

    /**
     * A run that ends while Kolahal isn't on screen opens nothing: a line says the page is ready. Its
     * tap runs `gui <plugin>` alone, never the run's words, and shows the page that is ready without
     * running the plugin again.
     */
    @Test
    fun aPageReadyAfterYouLeftShowsWithoutARun() {
        val s = script(
            "ppready",
            "-- @command\n-- @page\nlog('ppready ran')\npage.show{ title = 'Kept', subtitle = 'Args ' .. (args[1] or 'none'), cards = { { kind = 'stat', value = 1 } } }",
        )
        val logs = LogRepository.get(context)
        fun lines(text: String) = logs.recent(50, afterId = logLines.start).filter { StyledText.plain(it.text).contains(text) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            // Home goes behind: no window of Kolahal's is on screen when the run ends.
            scenario.moveToState(Lifecycle.State.CREATED)
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_PAGE to true,
                        ScriptWorker.KEY_ARGS to arrayOf("x", "&&", "clear"),
                    )
                )
            }
            waitUntil("a line says the page is ready") { lines("Kept is ready").isNotEmpty() }
            assertEquals("gui ppready", lines("Kept is ready").single().ctx.values[LogContext.RUN])
            assertNull(vm.page.value)

            scenario.moveToState(Lifecycle.State.RESUMED)
            vm.runCommand("gui ppready")
            resumed(PluginPageActivity::class.java)
            waitUntil("the page that is ready shows") { subtitle(vm) == "Args x" }
            stays("the plugin doesn't run again") { lines("ppready ran").size == 1 }
        }
    }

    /**
     * A run another plugin started with launcher.run looks to the plugin like a command you typed
     * (no event), so page.show returns false there, and the plugin writes to the log as it does where
     * no page can open. An error would stop a plugin that opens its page on its bare command.
     */
    @Test
    fun aRunAnotherPluginStartedGetsFalse() {
        val s = script(
            "ppsent",
            "-- @command\n-- @page\nif not page.show{ title = 'Sent', cards = { { kind = 'stat', value = 1 } } } then log('ppsent: no page') end",
        )
        home { vm ->
            // As launcher.run queues it: a run started from the prompt, marked as sent by a plugin.
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_BY_SCRIPT to true,
                        ScriptWorker.KEY_PAGE to true,
                    )
                )
            }
            waitUntil("the plugin writes to the log") { logged("ppsent: no page") }
            stays("no page opens") { vm.page.value == null && vm.pluginPage(open).value == null }
        }
    }
}

/** An hour, in milliseconds: an old page is older than this without a staleAfter of its own. */
private const val HOUR_MS = 3_600_000L
