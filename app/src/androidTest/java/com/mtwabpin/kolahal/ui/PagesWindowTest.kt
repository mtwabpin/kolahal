// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetHostView
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.resumedNow
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ShaderSheetRequest
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.TestWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The pages have a window of their own ([PagesActivity]), as Android's Settings: a page opened from home
 * comes up in a task that isn't home's, with one card in Recents; Back on its first page closes it, card
 * and all, and home is in front; Home leaves it on its page, and its card brings it back there; a page
 * asked for from home brings the same window up on that page; Settings' eye draws home in it; and it
 * keeps its page when it is built again.
 */
@RunWith(AndroidJUnit4::class)
class PagesWindowTest {
    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val pagesClosed = PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() = notFirstStart(context)

    /** Home, as Android shows it, with its view model, for [block]. */
    private fun home(block: (ActivityScenario<MainActivity>, TerminalViewModel, homeTask: Int) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            var task = -1
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                task = it.taskId
            }
            block(scenario, vm, task)
        }

    /** Brings home to the front again, as the Home button does: its task, which is singleTask. */
    private fun backHome(scenario: ActivityScenario<MainActivity>) {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitUntil("home is in front") { scenario.state == Lifecycle.State.RESUMED }
    }

    @Test
    fun settingsOpensAWindowOfItsOwn() {
        home { scenario, vm, homeTask ->
            vm.runCommand("settings")
            val pages = resumed(PagesActivity::class.java)
            assertNotEquals("not home's task", homeTask, pages.taskId)
            assertEquals(1, tasksOf(PagesActivity::class.java).size)
            assertEquals(Screen.SETTINGS, vm.screen.value)
            waitUntil("home is behind it") { scenario.state == Lifecycle.State.CREATED }
            // Opened again from home: the same window, not a second one.
            backHome(scenario)
            vm.runCommand("settings")
            assertSame(pages, resumed(PagesActivity::class.java))
            assertEquals(1, tasksOf(PagesActivity::class.java).size)
        }
    }

    /** Back on the first page is Android's: the window closes, its card goes, and home is in front. */
    @Test
    fun backOnTheFirstPageClosesTheWindow() {
        home { scenario, vm, _ ->
            vm.runCommand("settings")
            val pages = resumed(PagesActivity::class.java)
            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("the window is closed") { pages.isDestroyed }
            waitUntil("and gone from Recents") { tasksOf(PagesActivity::class.java).isEmpty() }
            waitUntil("home is in front") { scenario.state == Lifecycle.State.RESUMED }
            assertNull(vm.page.value)
            assertEquals(Screen.TERMINAL, vm.screen.value)
        }
    }

    /** Back on a page opened from another returns to it in the same window. */
    @Test
    fun backOnALaterPageReturnsInTheWindow() {
        home { _, vm, _ ->
            vm.runCommand("plugins")
            val pages = resumed(PagesActivity::class.java)
            instrumentation.runOnMainSync { vm.openScreen(Screen.SCRIPT_SOURCES) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            waitUntil("back on Plugins") { vm.screen.value == Screen.SCRIPTS }
            assertFalse(pages.isFinishing)
        }
    }

    /**
     * The tour's `plugins` button goes to the log, which closes the tour's window, and opens Plugins at
     * once, in the next window. Once the tour's window is gone, Plugins is still the open page, in front,
     * and Back from a page opened from it returns to it.
     */
    @Test
    fun aPageOpenedAsTheWindowClosesKeepsItsWay() {
        home { _, vm, _ ->
            vm.runCommand("tour")
            val tour = resumed(PagesActivity::class.java)
            waitUntil("on the tour") { vm.screen.value == Screen.ONBOARDING }
            // What the button does.
            instrumentation.runOnMainSync {
                vm.openScreen(Screen.TERMINAL)
                vm.runCommand("plugins")
            }
            waitUntil("the tour's window is gone") { tour.isDestroyed }
            val plugins = waitForValue("Plugins in a window") {
                resumedNow(PagesActivity::class.java)?.takeIf { it !== tour }
            }
            assertEquals(Screen.SCRIPTS, vm.page.value?.screen)
            assertEquals(Navigation.Window.PAGES, vm.front.value)
            assertEquals(Screen.SCRIPTS, vm.screen.value)
            instrumentation.runOnMainSync { vm.openScreen(Screen.SCRIPT_SOURCES) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { plugins.onBackPressedDispatcher.onBackPressed() }
            waitUntil("back on Plugins") { vm.screen.value == Screen.SCRIPTS }
            assertFalse(plugins.isFinishing)
        }
    }

    /** Home leaves the window on its page; its card brings it back there; a page asked for from home shows alone. */
    @Test
    fun homeLeavesTheWindowOnItsPage() {
        home { scenario, vm, _ ->
            vm.runCommand("plugins")
            val pages = resumed(PagesActivity::class.java)
            instrumentation.runOnMainSync { vm.openScreen(Screen.SCRIPT_SOURCES) }
            backHome(scenario)
            assertFalse("hidden, not closed", pages.isFinishing || pages.isDestroyed)
            assertEquals(1, tasksOf(PagesActivity::class.java).size)
            assertEquals(Screen.TERMINAL, vm.screen.value)
            assertEquals(Screen.SCRIPT_SOURCES, vm.page.value?.screen)
            // Its card in Recents.
            tasksOf(PagesActivity::class.java).single().moveToFront()
            assertSame(pages, resumed(PagesActivity::class.java))
            waitUntil("on the same page") { vm.screen.value == Screen.SCRIPT_SOURCES }
            // `gui config` from home: the same window, on Config alone.
            backHome(scenario)
            vm.runCommand("gui config")
            assertSame(pages, resumed(PagesActivity::class.java))
            waitUntil("on Config") { vm.screen.value == Screen.CONFIG }
            assertEquals(listOf("CONFIG"), vm.savedPages())
        }
    }

    /**
     * Arrange widgets' Add widget, with the window behind on Settings: the picker is a stack the window
     * hadn't drawn, and the window comes up and draws it. That Android doesn't show its last picture of
     * Settings first (the mark [PagesActivity.open] adds) can't be seen from a test: it was checked by hand.
     */
    @Test
    fun aPageFromHomeComesUpOnThatPage() {
        home { scenario, vm, _ ->
            vm.runCommand("settings")
            resumed(PagesActivity::class.java)
            compose.waitUntil(10_000) { PagesActivity.drawnStack != null && PagesActivity.drawnStack == vm.page.value?.stack }
            val settings = PagesActivity.drawnStack
            backHome(scenario)
            instrumentation.runOnMainSync {
                vm.openScreen(Screen.WIDGETS)
                vm.openScreen(Screen.WIDGET_PICKER)
            }
            assertNotEquals("a page the window hasn't drawn", settings, vm.page.value?.stack)
            resumed(PagesActivity::class.java)
            compose.waitUntil(10_000) { PagesActivity.drawnStack == vm.page.value?.stack }
            assertEquals(Screen.WIDGET_PICKER, vm.screen.value)
        }
    }

    /** Settings' eye draws home in the window while it is held, and only then. */
    @Test
    fun theEyeShowsHomeInTheWindow() {
        home { _, vm, _ ->
            vm.runCommand("settings")
            resumed(PagesActivity::class.java)
            compose.waitForIdle()
            assertFalse("home isn't drawn at rest", homeDrawn())
            instrumentation.runOnMainSync { vm.peek(TerminalViewModel.Peek(null, typing = false)) }
            compose.waitUntil(5_000) { homeDrawn() }
            instrumentation.runOnMainSync { vm.peek(null) }
            compose.waitUntil(5_000) { !homeDrawn() }
        }
    }

    /**
     * A shader's sheet has home as its picture for as long as it is open, with nothing turned on. The phone's wallpaper is
     * behind the window for one that works on text, where home shows it, and not for a scene, which has a ground of its own.
     */
    @Test
    fun aShadersSheetHasHomeAsItsPicture() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val fine = "// @text\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
        val scene = "uniform float2 resolution;\nhalf4 main(float2 p) { return half4(half2(p / resolution), 0.0, 1.0); }"
        val config = Config.get(context)
        config.set(Keys.LOG_WALLPAPER, "40")
        Shaders.save(context, "zz-text", fine)
        Shaders.save(context, "zz-scene", scene)
        try {
            home { _, vm, _ ->
                fun picture() = runCatching { compose.onAllNodesWithTag("home-picture").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
                fun wallpaper(pages: Activity) = pages.window.attributes.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER != 0
                vm.runCommand("gui shaders zz-text")
                val pages = resumed(PagesActivity::class.java)
                compose.waitUntil(10_000) { picture() && wallpaper(pages) }
                instrumentation.runOnMainSync { ShaderSheetRequest.ask("zz-scene") }
                compose.waitUntil(10_000) { picture() && !wallpaper(pages) }
                assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
                instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(10_000) { !picture() }
                assertEquals("the tab stays", Screen.SHADERS, vm.screen.value)
            }
        } finally {
            for (name in listOf("zz-text", "zz-scene")) Shaders.remove(context, name)
        }
    }

    /**
     * The `widgets.wallpaper` slider's look at home draws the widgets page, an app's widget with it, in
     * this window. The widget then sends its updates there; once the look ends, home makes its own view
     * of it again, so the widget on home keeps updating.
     */
    @Test
    fun aLookAtTheWidgetsPageLeavesHomeItsWidgets() {
        val t = TestWidgets()
        try {
            val clock = t.clocks().first()
            t.allowBinding(clock)
            val id = t.place(clock).id!!
            val config = Config.get(context)
            config.set(Keys.WIDGETS_SHOW, "on")
            config.set(Keys.WIDGETS_START, "widgets")
            config.set(Keys.SELECTOR_RAIL, "on")
            home { scenario, vm, _ ->
                lateinit var homeWindow: MainActivity
                scenario.onActivity { homeWindow = it }
                // Both windows compose only while the rule waits, as its clock moves them on: each wait for a view
                // is the rule's.
                compose.waitFor("the clock on home", 10_000) { widgetView(homeWindow, id) != null }
                val before = widgetView(homeWindow, id)
                vm.runCommand("settings")
                val pages = resumed(PagesActivity::class.java)
                instrumentation.runOnMainSync { vm.peek(TerminalViewModel.Peek(Keys.WIDGETS_WALLPAPER.key, typing = false)) }
                compose.waitFor("the clock in the look", 10_000) { widgetView(pages, id) != null }
                instrumentation.runOnMainSync { vm.peek(null) }
                compose.waitUntil(5_000) { !homeDrawn() }
                backHome(scenario)
                compose.waitFor("home made its view again", 10_000) { widgetView(homeWindow, id).let { it != null && it !== before } }
            }
        } finally {
            t.close()
        }
    }

    /** The view of app widget [id] in [activity]'s window, if it has one. */
    private fun widgetView(activity: Activity, id: Int): AppWidgetHostView? {
        var found: AppWidgetHostView? = null
        fun look(view: View) {
            if (view is AppWidgetHostView && view.appWidgetId == id) found = view
            if (view is ViewGroup) for (i in 0 until view.childCount) look(view.getChildAt(i))
        }
        instrumentation.runOnMainSync { look(activity.window.decorView) }
        return found
    }

    /** Built again (as after a change Android doesn't hand to it), the window opens on the page it had. */
    @Test
    fun builtAgainItKeepsItsPage() {
        home { _, vm, _ ->
            vm.runCommand("plugins")
            val pages = resumed(PagesActivity::class.java)
            instrumentation.runOnMainSync { vm.openScreen(Screen.SCRIPT_SOURCES) }
            instrumentation.runOnMainSync { pages.recreate() }
            val again = waitForValue("a window built again") {
                resumedNow(PagesActivity::class.java)?.takeIf { it !== pages }
            }
            assertEquals(Screen.SCRIPT_SOURCES, vm.screen.value)
            assertSame("the same view model", vm, SharedTerminal.of(again))
            instrumentation.runOnMainSync { again.onBackPressedDispatcher.onBackPressed() }
            waitUntil("back on Plugins") { vm.screen.value == Screen.SCRIPTS }
        }
    }

    /**
     * Built again in a new process (from Recents, after Android stopped Kolahal), the window puts back
     * what it kept: its pages, Settings' category, and the theme, widget and header module that were
     * open. Here the process lives on, so once the window has saved, navigation forgets them, as a new
     * process starts without them. Android 10 and later tell when a window has saved.
     */
    @Test
    fun builtAgainInANewProcessItPutsBackWhatItKept() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val unsaved = Navigation.UnsavedTheme("llnew", mapOf("background" to 0xFF123456.toInt()))
        home { _, vm, _ ->
            vm.runCommand("settings")
            val pages = resumed(PagesActivity::class.java)
            instrumentation.runOnMainSync {
                vm.settingsCategory.value = "look"
                vm.openScreen(Screen.SCRIPT_SOURCES)
                vm.themeBuilderName.value = "Llkept"
                vm.unsavedThemes["Llkept"] = unsaved
                vm.widgetSettingsKey.value = "llkept"
                vm.headerModule.value = "llkept"
            }
            val app = context.applicationContext as Application
            val forget = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityPostSaveInstanceState(activity: Activity, outState: Bundle) {
                    if (activity !== pages) return
                    vm.onPagesClosed(vm.page.value!!.stack)
                    vm.themeBuilderName.value = null
                    vm.unsavedThemes.clear()
                    vm.widgetSettingsKey.value = null
                    vm.headerModule.value = null
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
            app.registerActivityLifecycleCallbacks(forget)
            val again = try {
                instrumentation.runOnMainSync { pages.recreate() }
                waitForValue("a window built again") {
                    resumedNow(PagesActivity::class.java)?.takeIf { it !== pages }
                }
            } finally {
                app.unregisterActivityLifecycleCallbacks(forget)
            }
            assertSame("the same view model", vm, SharedTerminal.of(again))
            assertEquals(listOf("SETTINGS", "SCRIPT_SOURCES"), vm.savedPages())
            assertEquals(Screen.SCRIPT_SOURCES, vm.screen.value)
            assertEquals("look", vm.settingsCategory.value)
            assertEquals("Llkept", vm.themeBuilderName.value)
            assertEquals("the theme's unsaved changes", mapOf("Llkept" to unsaved), vm.unsavedThemes.toMap())
            assertEquals("llkept", vm.widgetSettingsKey.value)
            assertEquals("llkept", vm.headerModule.value)
        }
    }

    /** Home, as Settings draws it under itself ([com.mtwabpin.kolahal.ui.settings.HomeUnder]). */
    private fun homeDrawn() = runCatching {
        compose.onAllNodesWithTag("home-under").fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
