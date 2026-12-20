// LAST_UPDATED: [2026-12-20 Sun 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.SharedTerminal
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Where Lab's Apps page sits on home's pager: right of the log while Lab and its switch are on in the GUI style,
 * and not there with Lab off or in the TTY style. Home is started as [HomePageOrderTest] starts it.
 */
@RunWith(AndroidJUnit4::class)
class AppsPagePagerTest {
    /** A page opened here opens the pages' window, which mustn't outlive the test. */
    @get:Rule
    val pagesClosed = com.mtwabpin.kolahal.PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val config = Config.get(instrumentation.targetContext)

    @After
    fun tearDown() = listOf(Keys.LAB_ON, Keys.LAB_APPS_PAGE, Keys.LAB_APPS_LAYOUT, Keys.HOME_STYLE, Keys.HOME_PAGES, Keys.WIDGETS_SHOW)
        .forEach(config::reset)

    /** The label of the pager's action for the page right of the one shown, or null for none. */
    private fun rightOf(): String? {
        val c = compose.onNodeWithTag("home-pager").fetchSemanticsNode().config
        return if (SemanticsActions.PageRight in c) c[SemanticsActions.PageRight].label else null
    }

    private fun waitForRight(label: String?) = compose.waitUntil(10_000) {
        runCatching { rightOf() == label }.getOrDefault(false)
    }

    private fun appsPages() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("apps-page")).fetchSemanticsNodes().size

    /** Home with the widgets pages on (so there is a pager), on the log. */
    private fun start(): ActivityScenario<MainActivity> {
        config.set(Keys.WIDGETS_SHOW, "on")
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { SharedTerminal.of(it).onHomePressed() }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("home-pager").assertExists() }.isSuccess }
        return scenario
    }

    /** Switched on with Lab off, nothing shows: no page right of the log. */
    @Test
    fun withLabOffThereIsNoAppsPage() {
        config.set(Keys.LAB_APPS_PAGE, "on")
        start().use {
            waitForRight(null)
            assertNull(rightOf())
            assertTrue(appsPages() == 0)
        }
    }

    /** In the TTY style the page isn't there, Lab and its switch on, `apps` in the order or not. */
    @Test
    fun inTheTtyStyleThereIsNoAppsPage() {
        config.set(Keys.LAB_ON, "on")
        config.set(Keys.LAB_APPS_PAGE, "on")
        config.set(Keys.HOME_STYLE, "tty")
        config.set(Keys.HOME_PAGES, "widgets,log,apps")
        start().use {
            waitForRight(null)
            assertTrue(appsPages() == 0)
        }
    }

    /** Switched on in the GUI style: the Apps page is right of the log, and the page action turns to it. */
    @Test
    fun switchedOnTheAppsPageIsRightOfTheLog() {
        config.set(Keys.LAB_ON, "on")
        config.set(Keys.LAB_APPS_PAGE, "on")
        start().use {
            waitForRight("Apps")
            compose.onNodeWithTag("home-pager").performSemanticsAction(SemanticsActions.PageRight)
            compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("apps-page").assertIsDisplayed() }.isSuccess }
            waitForRight(null)
        }
    }
}
