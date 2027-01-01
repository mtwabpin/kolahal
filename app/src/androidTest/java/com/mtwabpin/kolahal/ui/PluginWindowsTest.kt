// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.resumedNow
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.forms.FORM_SAVE_TAG
import com.mtwabpin.kolahal.ui.widgets.pageButtonTag
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Each plugin's page has a window of its own ([PluginPageActivity]) with its own card in Recents: two are open
 * side by side, each with its page, its runs and its form. What a page shows is [PluginPageTest]'s.
 */
@RunWith(AndroidJUnit4::class)
class PluginWindowsTest {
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

    @Before
    fun setUp() = notFirstStart(context)

    @After
    fun tearDown() = made.forEach {
        ScriptScheduler.cancel(context, it)
        scripts.delete(it)
    }

    /** A plugin of [name] whose page says how it was run, in [seconds]; Again runs it with "again". Deleted after the test. */
    private fun plugin(name: String, title: String = name, seconds: Int = 0): Script {
        scripts.byName(name)?.let { scripts.delete(it.id) }
        val code = """
            -- @command
            -- @title $title
            -- @page
            local t = os.time()
            while os.time() < t + $seconds do end
            local words = args[1] or "opened"
            if event and event.values then words = event.values.what end
            page.show{
              title = "$title",
              subtitle = words,
              cards = { { kind = "stat", value = 1 } },
              buttons = {
                { label = "Again", args = "again" },
                { label = "Add", args = "add", form = { title = "Add", fields = { { name = "what", kind = "text", label = "What", value = "typed" } } } },
              },
            }
        """.trimIndent()
        return scripts.create(name, ScriptLang.LUA, code).also { made += it.id }
    }

    private fun home(block: (TerminalViewModel) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            block(vm)
        }

    /** [name]'s window, once it is in front. */
    private fun window(name: String): PluginPageActivity =
        resumed(PluginPageActivity::class.java) { it.intent.data == PluginPageActivity.address(name) }

    private fun subtitle(vm: TerminalViewModel, name: String): String? {
        var s: String? = null
        instrumentation.runOnMainSync { s = vm.pluginPage(name).value?.page?.subtitle }
        return s
    }

    /** Opens [name]'s page with `gui`, and waits for it. */
    private fun open(vm: TerminalViewModel, name: String): PluginPageActivity {
        vm.runCommand("gui $name")
        val window = window(name)
        waitUntil("$name fills its page", 30_000) { subtitle(vm, name) == "opened" }
        compose.waitForIdle()
        return window
    }

    private fun back(window: PluginPageActivity) = instrumentation.runOnMainSync { window.onBackPressedDispatcher.onBackPressed() }

    /** The names on the cards in Recents, the window in front first. */
    private fun cards() = tasksOf(PluginPageActivity::class.java).map { it.taskInfo?.taskDescription?.label }

    /** Two plugins' pages: a card each, named after the plugin. Each keeps its page; opened again, a window comes back; Back closes one alone. */
    @Test
    fun twoPluginsPagesAreOpenSideBySide() {
        plugin("ppone", "Page one")
        plugin("pptwo", "Page two")
        home { vm ->
            val one = open(vm, "ppone")
            val two = open(vm, "pptwo")
            assertNotEquals("a task each", one.taskId, two.taskId)
            waitUntil("a card each, named after the plugin") { cards().toSet() == setOf("Page one", "Page two") }
            assertEquals("the first one's page stays", "opened", subtitle(vm, "ppone"))
            assertEquals(Navigation.Window.Plugin("pptwo"), vm.front.value)
            assertNull("no page of the pages' window", vm.page.value)

            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("a button runs its own plugin", 30_000) { subtitle(vm, "pptwo") == "again" }
            assertEquals("opened", subtitle(vm, "ppone"))

            vm.runCommand("gui ppone")
            assertSame("its own window comes back", one, window("ppone"))
            assertEquals(2, tasksOf(PluginPageActivity::class.java).size)
            waitUntil("it runs again", 30_000) { subtitle(vm, "ppone") == "opened" }
            compose.waitForIdle()
            back(one)
            waitUntil("Back closes its window") { one.isDestroyed }
            waitUntil("and its card alone") { cards() == listOf<String?>("Page two") }
            assertNull(vm.pluginPage("ppone").value)
            assertEquals("again", subtitle(vm, "pptwo"))
        }
    }

    /**
     * `gui ppone && gui pptwo` opens both: a card each, and each page is filled. Android builds the window behind the
     * other only once you go to it, and it has its page then, with no run.
     */
    @Test
    fun twoAskedForAtOnceBothOpen() {
        plugin("ppone")
        plugin("pptwo")
        home { vm ->
            vm.runCommand("gui ppone && gui pptwo")
            fun card(name: String) = tasksOf(PluginPageActivity::class.java)
                .find { it.taskInfo?.baseIntent?.data == PluginPageActivity.address(name) }
            waitUntil("a card each") { card("ppone") != null && card("pptwo") != null }
            for (name in listOf("ppone", "pptwo")) waitUntil("$name fills its page", 30_000) { subtitle(vm, name) == "opened" }
            window("pptwo")
            card("ppone")!!.moveToFront()
            window("ppone")
            assertEquals("no run on it", false, vm.pluginPage("ppone").value?.busy)
            waitUntil("its card has its name now") { cards().toSet() == setOf("ppone", "pptwo") }
        }
    }

    /** A run that ends while another plugin's window is in front changes its own page behind it, and a line says so: nothing comes up. */
    @Test
    fun aRunBehindAnotherWindowFillsItsPageThere() {
        plugin("ppslow", "Slow page", seconds = 5)
        plugin("ppfront")
        home { vm ->
            vm.runCommand("gui ppslow")
            window("ppslow")
            val front = open(vm, "ppfront")
            assertNull("still loading", subtitle(vm, "ppslow"))
            waitUntil("the slow one fills its page", 30_000) { subtitle(vm, "ppslow") == "opened" }
            waitUntil("a line says it is ready") {
                LogRepository.get(context).recent(20, afterId = logLines.start).any { StyledText.plain(it.text).startsWith("Slow page is ready") }
            }
            stays("the other window stays in front") { resumedNow(PluginPageActivity::class.java) === front }

            // Seen from Recents and closed, it isn't ready any more: opened again, it runs.
            tasksOf(PluginPageActivity::class.java).first { it.taskInfo?.baseIntent?.data == PluginPageActivity.address("ppslow") }.moveToFront()
            val slow = window("ppslow")
            compose.waitForIdle()
            back(slow)
            waitUntil("its window closes") { slow.isDestroyed }
            vm.runCommand("gui ppslow")
            window("ppslow")
            assertNull("it loads", subtitle(vm, "ppslow"))
            waitUntil("and runs", 30_000) { subtitle(vm, "ppslow") == "opened" }
        }
    }

    /** A plugin that is renamed while its page is open: the page's window closes, and the page opens under the new name. */
    @Test
    fun aRenamedPluginsWindowCloses() {
        plugin("ppone", "Page one")
        scripts.byName("ppnamed")?.let { scripts.delete(it.id) }
        home { vm ->
            val one = open(vm, "ppone")
            vm.runCommand("plugin rename ppone ppnamed")
            waitUntil("its window closes") { one.isDestroyed }
            assertNull(vm.pluginPage("ppone").value)
            val named = open(vm, "ppnamed")
            stays("the one of the new name stays") { resumedNow(PluginPageActivity::class.java) === named }
        }
    }

    /** A form left open on one page stays, while another page opens one of its own, and each is its own plugin's. */
    @Test
    fun aFormStaysOpenBehindAnotherWindow() {
        plugin("ppone")
        plugin("pptwo")
        home { vm ->
            fun form(name: String) = vm.form(Navigation.Window.Plugin(name)).value
            fun ask(name: String) {
                compose.onNodeWithTag(pageButtonTag(1)).performClick()
                waitUntil("the form of $name opens") { compose.onAllNodesWithTag(FORM_SAVE_TAG).fetchSemanticsNodes().isNotEmpty() }
                assertNotNull(form(name))
            }
            open(vm, "ppone")
            ask("ppone")
            val one = form("ppone")
            val two = open(vm, "pptwo")
            ask("pptwo")
            assertSame("the first one's stays", one, form("ppone"))
            assertNull("none over home", vm.form().value)
            compose.onNodeWithTag(FORM_SAVE_TAG).performClick()
            waitUntil("Save runs its own plugin", 30_000) { subtitle(vm, "pptwo") == "typed" }
            waitUntil("and closes its form") { form("pptwo") == null }
            assertEquals("opened", subtitle(vm, "ppone"))
            compose.waitForIdle()
            back(two)
            window("ppone")
            assertSame("still open", one, form("ppone"))
        }
    }

    /** Settings over a plugin's page is another window: Back there returns to the page, and Home leaves both. */
    @Test
    fun aPageOfSettingsOpensOverAPluginsWindow() {
        plugin("ppone")
        home { vm ->
            val one = open(vm, "ppone")
            instrumentation.runOnMainSync { vm.openScreen(Screen.SETTINGS) }
            val settings = resumed(PagesActivity::class.java)
            compose.waitForIdle()
            instrumentation.runOnMainSync { settings.onBackPressedDispatcher.onBackPressed() }
            assertSame(one, window("ppone"))
            waitUntil("the plugin's window is in front") { vm.front.value == Navigation.Window.Plugin("ppone") }
            assertEquals(Screen.PLUGIN_PAGE, vm.screen.value)
        }
    }

    /**
     * Built again in a new process (from its card, after Android stopped Kolahal), a window shows the page it had. One
     * whose page was still loading runs its plugin again. Here the process lives on, so once the window has saved, its
     * page is forgotten, as a new process starts without it. Android 10 and later tell when a window has saved.
     */
    @Test
    fun builtAgainInANewProcessAWindowHasItsPage() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        plugin("ppone")
        plugin("pploads", seconds = 4)
        home { vm ->
            open(vm, "ppone")
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("the page changes", 30_000) { subtitle(vm, "ppone") == "again" }
            compose.waitForIdle()
            builtAgain(vm, "ppone")
            assertEquals("the page it had, with no run", "again", subtitle(vm, "ppone"))
            assertEquals(false, vm.pluginPage("ppone").value?.busy)

            vm.runCommand("gui pploads")
            window("pploads")
            builtAgain(vm, "pploads")
            assertEquals("it loads again", true, vm.pluginPage("pploads").value?.busy)
            waitUntil("and its run fills it", 30_000) { subtitle(vm, "pploads") == "opened" }
        }
    }

    /** Builds [name]'s window again, as in a new process: its page is forgotten once the window has saved. */
    private fun builtAgain(vm: TerminalViewModel, name: String) {
        val before = window(name)
        val forget = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPostSaveInstanceState(activity: Activity, outState: Bundle) {
                if (activity === before) vm.pluginPage(name).value = null
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        val app = context.applicationContext as Application
        app.registerActivityLifecycleCallbacks(forget)
        try {
            instrumentation.runOnMainSync { before.recreate() }
            waitForValue("a window built again") {
                resumedNow(PluginPageActivity::class.java) { it !== before && it.intent.data == before.intent.data }
            }
        } finally {
            app.unregisterActivityLifecycleCallbacks(forget)
        }
    }
}
