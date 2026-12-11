// LAST_UPDATED: [2026-12-11 Fri 14:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.PagesActivity
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Arrange widgets in home's own activity: closed with Done, it stays closed through a dark
 * mode change, a change of home style and a recreated activity (as a rotation would make one, if
 * Android made one); open, it stays open through them. Opened from Settings, which is the pages'
 * window's, it comes up on home, and its Back returns to Settings as it was.
 */
@RunWith(AndroidJUnit4::class)
class ArrangeWidgetsAcrossChangesTest {
    /** A page opened here opens the pages' window, which mustn't outlive the test. */
    @get:org.junit.Rule
    val pagesClosed = com.mtwabpin.kolahal.PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val config = Config.get(instrumentation.targetContext)

    @After
    fun tearDown() {
        config.reset(Keys.HOME_STYLE)
    }

    /** Home's activity, on home, and its view model. Not a first run: the tour would open over home. */
    private fun launch(): ActivityScenario<MainActivity> {
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.HOME_STYLE, "gui")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { vmOf(it).onHomePressed() }
        return scenario
    }

    private fun vmOf(activity: MainActivity): TerminalViewModel =
        SharedTerminal.of(activity)

    private fun vm(scenario: ActivityScenario<MainActivity>): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        scenario.onActivity { vm = vmOf(it) }
        return vm
    }

    /** Add widget, in the bar at the bottom, is Arrange widgets' own: the widgets page says "Add a widget". */
    private fun arrangeShown() = runCatching {
        compose.onAllNodesWithText("Add widget").fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    private fun logShown() = runCatching {
        compose.onAllNodesWithTag("log").fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /** Home is on top, in the screen state and on the screen. */
    private fun assertHome(scenario: ActivityScenario<MainActivity>, after: String) {
        compose.waitUntil(10_000) { logShown() && !arrangeShown() }
        assertEquals(after, Screen.TERMINAL, vm(scenario).screen.value)
    }

    /** Arrange widgets is on top, in the screen state and on the screen. */
    private fun assertArrange(scenario: ActivityScenario<MainActivity>, after: String) {
        compose.waitUntil(10_000) { arrangeShown() }
        assertEquals(after, Screen.WIDGETS, vm(scenario).screen.value)
    }

    /** What the activity gets when the phone's dark mode is switched: its configuration, with the other night mode. */
    private fun switchDarkMode(scenario: ActivityScenario<MainActivity>) = scenario.onActivity { a ->
        val changed = Configuration(a.resources.configuration)
        val night = changed.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val other =
            if (night == Configuration.UI_MODE_NIGHT_YES) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
        changed.uiMode = (changed.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or other
        a.onConfigurationChanged(changed)
    }

    @Test
    fun closedWithDoneItStaysClosed() {
        launch().use { scenario ->
            assertHome(scenario, "at start")
            val model = vm(scenario)
            instrumentation.runOnMainSync { model.openScreen(Screen.WIDGETS) }
            assertArrange(scenario, "opened")
            compose.onNodeWithTag(ARRANGE_DONE_TAG).performClick()
            assertHome(scenario, "after Done")
            switchDarkMode(scenario)
            assertHome(scenario, "after a dark mode change")
            config.set(Keys.HOME_STYLE, "tty")
            assertHome(scenario, "after home.style tty")
            config.set(Keys.HOME_STYLE, "gui")
            assertHome(scenario, "after home.style gui")
            scenario.recreate()
            assertHome(scenario, "after the activity was made again")
        }
    }

    @Test
    fun openItStaysOpen() {
        launch().use { scenario ->
            assertHome(scenario, "at start")
            val model = vm(scenario)
            instrumentation.runOnMainSync { model.openScreen(Screen.WIDGETS) }
            assertArrange(scenario, "opened")
            switchDarkMode(scenario)
            assertArrange(scenario, "after a dark mode change")
            config.set(Keys.HOME_STYLE, "tty")
            assertArrange(scenario, "after home.style tty")
            scenario.recreate()
            assertArrange(scenario, "after the activity was made again")
            compose.onNodeWithTag(ARRANGE_DONE_TAG).performClick()
            assertHome(scenario, "after Done")
        }
    }

    /** Settings' row that opens Arrange widgets, on its Widgets page: drawn while Settings is. */
    private fun settingsShown() = runCatching {
        compose.onAllNodesWithText(ARRANGE_ROW).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /**
     * Arrange widgets is home's, Settings is the pages' window's: opened from Settings' Widgets page,
     * Arrange widgets comes up on home while the pages' window waits behind it. Back brings that window
     * back, on Settings' Widgets page with the row where it was; Back there goes to Settings' main page.
     */
    @Test
    fun openedFromSettingsItIsHomesAndBackFindsSettingsAsItWas() {
        launch().use { scenario ->
            assertHome(scenario, "at start")
            val model = vm(scenario)
            instrumentation.runOnMainSync {
                model.settingsCategory.value = "widgets"
                model.openScreen(Screen.SETTINGS)
            }
            val pages = resumed(PagesActivity::class.java)
            compose.waitUntil(10_000) { settingsShown() }
            val row = compose.onNodeWithText(ARRANGE_ROW).performScrollTo()
            compose.waitForIdle()
            val where = row.getUnclippedBoundsInRoot().top

            row.performSemanticsAction(SemanticsActions.OnClick)
            waitUntil("home is in front") { scenario.state == Lifecycle.State.RESUMED }
            assertArrange(scenario, "opened from Settings")
            assertFalse("the pages' window waits behind home", pages.isFinishing || pages.isDestroyed)
            assertEquals(Screen.SETTINGS, model.page.value?.screen)

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertSame("the same pages' window", pages, resumed(PagesActivity::class.java))
            compose.waitUntil(10_000) { settingsShown() }
            assertEquals(Screen.SETTINGS, model.screen.value)
            assertEquals(Screen.TERMINAL, model.homeScreen.value)
            assertEquals("widgets", model.settingsCategory.value)
            compose.waitForIdle()
            val back = compose.onNodeWithText(ARRANGE_ROW).getUnclippedBoundsInRoot().top
            assertEquals("where the row is", where.value, back.value, 1f)

            instrumentation.runOnMainSync { pages.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(10_000) { !settingsShown() }
            assertEquals(Screen.SETTINGS, model.screen.value)
            assertEquals(null, model.settingsCategory.value)
        }
    }

    /** The resumed activity of class [type], once there is one. */
    private fun <T : android.app.Activity> resumed(type: Class<T>): T = waitForValue("${type.simpleName} in front") {
        var found: T? = null
        instrumentation.runOnMainSync {
            found = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance(type).firstOrNull()
        }
        found
    }

    /**
     * Opened from the log with Android's animations on, home first turns to the widgets page Arrange
     * opens on: Arrange isn't shown at once, the page is home's page when it is, and Done zooms back into
     * that page, where home stays.
     */
    @Test
    fun fromTheLogHomeTurnsToTheWidgetsPageFirst() = com.mtwabpin.kolahal.withAnimations {
        config.set(Keys.WIDGETS_SHOW, "on")
        try {
            launch().use { scenario ->
                assertHome(scenario, "at start")
                val model = vm(scenario)
                val page = com.mtwabpin.kolahal.data.HomeOrder.idOf(com.mtwabpin.kolahal.widgets.WidgetLocation.PANEL)
                // Home's pager listens for the turn once home has settled.
                compose.waitForIdle()
                var right = Screen.WIDGETS
                instrumentation.runOnMainSync {
                    model.openScreen(Screen.WIDGETS)
                    right = model.homeScreen.value
                }
                assertEquals("home turns first", Screen.TERMINAL, right)
                assertArrange(scenario, "after the turn")
                assertEquals("home turned to the widgets page", page, model.homePageShown)
                compose.onNodeWithTag(ARRANGE_DONE_TAG).performClick()
                compose.waitUntil(10_000) { !arrangeShown() }
                assertEquals(Screen.TERMINAL, model.homeScreen.value)
                assertEquals("home stays on the widgets page", page, model.homePageShown)
            }
        } finally {
            config.reset(Keys.WIDGETS_SHOW)
        }
    }

    private companion object {
        /** The words under Arrange widgets on Settings' Widgets page: only Settings shows them (Arrange widgets' title is "Widgets"). */
        const val ARRANGE_ROW = "Add, resize and reorder widgets"
    }
}
