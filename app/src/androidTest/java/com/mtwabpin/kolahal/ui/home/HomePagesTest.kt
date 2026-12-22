// LAST_UPDATED: [2026-12-22 Tue 13:44]
// REVIEWED: no
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.mtwabpin.kolahal.ui.home

import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.widgets.TestWidgets
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Home's two pages: the log, and the widgets page beside it (`widgets.show`), which can come first (`widgets.start`). */
@RunWith(AndroidJUnit4::class)
class HomePagesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val config = Config.get(instrumentation.targetContext)

    @After
    fun tearDown() =
        listOf(Keys.WIDGETS_SHOW, Keys.HOME_PAGES, Keys.WIDGETS_START, Keys.WIDGETS_PAGE_NAME, Keys.SELECTOR_RAIL, Keys.LOG_SWIPE_LEFT, Keys.LOG_SWIPE_RIGHT, Keys.HOME_STYLE)
            .forEach(config::reset)

    @get:Rule
    val lines = com.mtwabpin.kolahal.LogLinesSince()

    private fun widgetsPage() = compose.onNodeWithTag("widgets-page")

    /** Waits until the node tagged [tag] shows: a widgets page beyond the first is tagged `widgets-page-2` and so on. */
    private fun waitForTag(tag: String) = compose.waitUntil(10_000) {
        runCatching { compose.onNodeWithTag(tag).assertIsDisplayed() }.isSuccess
    }

    /** The first start after an install can take a while on an emulator. */
    private fun waitFor(shown: Boolean) = compose.waitUntil(10_000) {
        runCatching { if (shown) widgetsPage().assertIsDisplayed() else widgetsPage().assertIsNotDisplayed() }.isSuccess
    }

    @Test
    fun homeOpensOnTheWidgetsPageAndTypingBringsUpTheLog() {
        // Not a first run: right after an install, the welcome tour would open over home a moment after start.
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.WIDGETS_START, "widgets")
        config.set(Keys.SELECTOR_RAIL, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                vm.openScreen(Screen.TERMINAL)
            }
            waitFor(shown = true)
            // As home's first page it has the strip, as every widgets page does: its name and the marks.
            compose.onNodeWithTag("widgets-strip").assertExists()
            compose.onNodeWithContentDescription("Widgets, page", substring = true).assertExists()
            // The app selector on both pages, the same: as far down, and as high. Where each starts and how
            // high it is, not its bounds: the log page is off screen, and those are cut to the screen.
            fun strips() = compose.onAllNodesWithTag("app-selector-strip", useUnmergedTree = true)
                .fetchSemanticsNodes().map { it.positionInRoot.y to it.size.height }
            runCatching {
                compose.waitUntil(5_000) { strips().let { s -> s.size == 2 && abs(s[0].first - s[1].first) < 1f && s[0].second == s[1].second } }
            }
            val strips = strips()
            assertEquals("$strips", 2, strips.size)
            assertEquals("$strips", strips[0].first, strips[1].first, 1f)
            assertEquals("$strips", strips[0].second, strips[1].second)
            // A key typed there lands in the prompt: the log comes up with it.
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("x")) }
            waitFor(shown = false)
            // Home goes back to the widgets page.
            instrumentation.runOnMainSync { vm.onHomePressed() }
            waitFor(shown = true)
            // With the app selector off, home is the log: the widgets page would have no way to open an app.
            // widgets.start keeps its value, for when the selector is back.
            config.reset(Keys.SELECTOR_RAIL)
            waitFor(shown = false)
            assertEquals("widgets", config[Keys.WIDGETS_START])
            config.set(Keys.SELECTOR_RAIL, "on")
            waitFor(shown = true)
            // Off again: home is the log, and the strip is gone with the widgets page.
            config.reset(Keys.WIDGETS_START)
            waitFor(shown = false)
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("widgets-strip").fetchSemanticsNodes().isEmpty() }
        }
    }

    /** `widgets.page-name off` leaves the name out of the strip; the dots stay. */
    @Test
    fun stripNameIsHiddenWithPageNameOffAndTheDotsStay() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.WIDGETS_START, "widgets")
        config.set(Keys.SELECTOR_RAIL, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { SharedTerminal.of(it).openScreen(Screen.TERMINAL) }
            waitFor(shown = true)
            compose.onNodeWithTag("widgets-strip-name", useUnmergedTree = true).assertExists()
            config.set(Keys.WIDGETS_PAGE_NAME, "off")
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("widgets-strip-name", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithTag("widgets-strip-dots", useUnmergedTree = true).assertExists()
            config.reset(Keys.WIDGETS_PAGE_NAME)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("widgets-strip-name", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /**
     * Without a swipe: a screen reader's and Switch Access's actions on the pager, named after the
     * page they turn to, and `widgets page`, turn home across. Left is the page before: with the page on
     * the left, left leads to it.
     */
    @Test
    fun pageActionsAndTheCommandTurnHomeWithoutASwipe() {
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                vm.onHomePressed()
            }
            waitFor(shown = false)
            val pager = compose.onNodeWithTag("home-pager")
            pager.performCustomAccessibilityActionWithLabel("Widgets")
            waitFor(shown = true)
            pager.performCustomAccessibilityActionWithLabel("Log")
            waitFor(shown = false)
            pager.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.PageRight))
            pager.performSemanticsAction(SemanticsActions.PageLeft)
            waitFor(shown = true)
            pager.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.PageLeft))
            pager.performSemanticsAction(SemanticsActions.PageRight)
            waitFor(shown = false)
            // The command, as typed: home turns to the page, and stays on it.
            instrumentation.runOnMainSync { vm.runCommand("widgets page") }
            waitFor(shown = true)
            Thread.sleep(1_000)
            compose.waitForIdle()
            widgetsPage().assertIsDisplayed()
        }
    }

    /**
     * Back from a screen returns to the home page it was opened from, not to home's first page:
     * Arrange widgets, opened from the widgets page, goes back there. Home still goes to the first page.
     */
    @Test
    fun backFromAScreenReturnsToThePageItWasOpenedFrom() {
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.WIDGETS_START, "widgets")
        config.set(Keys.SELECTOR_RAIL, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                vm.onHomePressed()
            }
            waitFor(shown = true)
            // Away from the first page: typing brings up the log.
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("x")) }
            waitFor(shown = false)
            // A screen opened from the log returns to the log.
            instrumentation.runOnMainSync { vm.openScreen(Screen.WIDGETS) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.closeScreen() }
            waitFor(shown = false)
            // From the widgets page, back to the widgets page.
            instrumentation.runOnMainSync { vm.onHomePressed() }
            waitFor(shown = true)
            instrumentation.runOnMainSync { vm.openScreen(Screen.WIDGETS) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.closeScreen() }
            waitFor(shown = true)
            // Home from a screen goes to home's first page, whatever page was open before.
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("x")) }
            waitFor(shown = false)
            instrumentation.runOnMainSync { vm.openScreen(Screen.WIDGETS) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.onHomePressed() }
            waitFor(shown = true)
        }
    }

    /**
     * Text left at the prompt stays there while home shows a widgets page: Done in Arrange widgets lays home out
     * again on that page, and it stays. A further key typed there brings the log, as the first one does.
     */
    @Test
    fun aDraftAtThePromptKeepsThePageUntilAnotherKey() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                vm.onHomePressed()
            }
            waitFor(shown = false)
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("note bu")) }
            compose.waitForIdle()
            compose.onNodeWithTag("home-pager").performCustomAccessibilityActionWithLabel("Widgets")
            waitFor(shown = true)
            compose.waitUntil(5_000) { vm.homePageShown == "widgets" }
            instrumentation.runOnMainSync { vm.openScreen(Screen.WIDGETS) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.closeScreen() }
            waitFor(shown = true)
            com.mtwabpin.kolahal.holdsFor {
                compose.waitForIdle()
                widgetsPage().assertIsDisplayed()
            }
            assertEquals("note bu", vm.input.text)
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("note buy")) }
            waitFor(shown = false)
            instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue("")) }
        }
    }

    /** The widgets page keeps where it was scrolled to: Back from Arrange widgets returns there, not to the top. */
    @Test
    fun theWidgetsPageKeepsItsScrollAcrossArrangeWidgets() {
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        val t = TestWidgets()
        try {
            // Tall widgets: a page longer than the screen.
            listOf(WidgetSource.BATTERY, WidgetSource.SHORTCUTS, WidgetSource.MEDIA)
                .forEach { t.host.placeBuiltin(it, WidgetSize.S4X4) }
            t.host.chosen()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: TerminalViewModel
                scenario.onActivity {
                    vm = SharedTerminal.of(it)
                    vm.onHomePressed()
                }
                waitFor(shown = false)
                instrumentation.runOnMainSync { vm.runCommand("widgets page") }
                waitFor(shown = true)
                compose.onAllNodes(hasScrollAction() and hasAnyAncestor(hasTestTag("widgets-page")))[0]
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 300f) }
                compose.waitForIdle()
                val scrolled = vm.widgetsScroll[WidgetLocation.PANEL] ?: 0
                assertTrue("the page scrolled: $scrolled", scrolled > 0)
                instrumentation.runOnMainSync { vm.openScreen(Screen.WIDGETS) }
                compose.waitForIdle()
                instrumentation.runOnMainSync { vm.closeScreen() }
                waitFor(shown = true)
                compose.waitForIdle()
                assertEquals(scrolled, vm.widgetsScroll[WidgetLocation.PANEL] ?: 0)
            }
        } finally {
            t.close()
        }
    }

    /**
     * A long-press where no widget is on a widgets page opens Arrange widgets on that page, with the frame at
     * its place: smaller than the screen, in the middle, under the top. Done returns to home on the same
     * page. Device tests run with animations off, so the zoom from home and back is at once.
     */
    @Test
    fun aLongPressOnThePageOpensArrangeWidgetsAndDoneReturnsThere() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        val t = TestWidgets()
        try {
            // One small widget at the top: the rest of the page is free.
            t.host.placeBuiltin(WidgetSource.BATTERY, WidgetSize.S2X1)
            t.host.chosen()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: TerminalViewModel
                var width = 0
                scenario.onActivity {
                    vm = SharedTerminal.of(it)
                    vm.onHomePressed()
                    width = it.window.decorView.width
                }
                waitFor(shown = false)
                instrumentation.runOnMainSync { vm.runCommand("widgets page") }
                waitFor(shown = true)
                widgetsPage().performTouchInput { longClick(Offset(centerX, height * 0.75f)) }
                waitForTag("arrange-frame")
                assertEquals(Screen.WIDGETS, vm.screen.value)
                val frame = compose.onNodeWithTag("arrange-frame").fetchSemanticsNode().boundsInRoot
                assertTrue("smaller than the screen: $frame", frame.width < width)
                assertTrue("under the top: $frame", frame.top > 0f)
                assertEquals("in the middle: $frame", frame.left, width - frame.right, 2f)
                compose.onNodeWithTag("arrange-done").performClick()
                waitFor(shown = true)
                assertEquals(Screen.TERMINAL, vm.screen.value)
            }
        } finally {
            t.close()
        }
    }

    /** Whether the on-screen keyboard is up over [view]'s window, as its insets say. */
    private fun imeUp(view: View): Boolean {
        var up = false
        instrumentation.runOnMainSync {
            up = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return up
    }

    /**
     * Done in Arrange widgets, opened by a long-press on a widgets page, builds home again on that page,
     * and the keyboard stays down: not even for a frame does it come up. It came up for a moment, as the
     * prompt took the focus when home was built.
     */
    @Test
    fun doneInArrangeWidgetsLeavesTheKeyboardDown() = doneLeavesTheKeyboardDown("gui")

    /** The same on the grid (`home.style tty`), whose prompt is a field of its own. */
    @Test
    fun doneInArrangeWidgetsLeavesTheKeyboardDownOnTheGrid() = doneLeavesTheKeyboardDown("tty")

    private fun doneLeavesTheKeyboardDown(style: String) {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.HOME_STYLE, style)
        val t = TestWidgets()
        try {
            // One small widget at the top: the rest of the page is free for the long-press.
            t.host.placeBuiltin(WidgetSource.BATTERY, WidgetSize.S2X1)
            t.host.chosen()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: TerminalViewModel
                lateinit var decor: View
                scenario.onActivity {
                    vm = SharedTerminal.of(it)
                    vm.onHomePressed()
                    decor = it.window.decorView
                }
                waitFor(shown = false)
                instrumentation.runOnMainSync { vm.runCommand("widgets page") }
                waitFor(shown = true)
                // The widgets page puts the keyboard away.
                compose.waitUntil(5_000) { !imeUp(decor) }
                widgetsPage().performTouchInput { longClick(Offset(centerX, height * 0.75f)) }
                waitForTag("arrange-frame")
                // Frame by frame from Done, with time between them for the keyboard to say it is up.
                compose.mainClock.autoAdvance = false
                try {
                    compose.onNodeWithTag("arrange-done").performClick()
                    repeat(12) { frame ->
                        compose.mainClock.advanceTimeByFrame()
                        Thread.sleep(60)
                        assertFalse("$style: the keyboard is up in frame $frame", imeUp(decor))
                    }
                } finally {
                    compose.mainClock.autoAdvance = true
                }
                waitFor(shown = true)
                repeat(20) {
                    Thread.sleep(50)
                    assertFalse("$style: the keyboard is up after Done", imeUp(decor))
                }
            }
        } finally {
            t.close()
        }
    }

    /**
     * Arrange widgets opened straight from the log with the keyboard up (as with Android's animations
     * off, or no widgets page to turn to): its Back returns to the log with the keyboard up again.
     */
    @Test
    fun arrangeWidgetsFromTheLogWithTheKeyboardUpReturnsWithIt() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            lateinit var decor: View
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                vm.onHomePressed()
                decor = it.window.decorView
            }
            waitFor(shown = false)
            compose.onNodeWithTag("prompt").performClick()
            // The emulator has a hardware keyboard, and a tap may leave its keyboard bar down: ask for it as well.
            lateinit var activity: android.app.Activity
            scenario.onActivity { activity = it }
            instrumentation.runOnMainSync {
                WindowCompat.getInsetsController(activity.window, decor).show(WindowInsetsCompat.Type.ime())
            }
            compose.waitUntil(5_000) { imeUp(decor) }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.openArrangeNow() }
            compose.waitUntil(5_000) { vm.screen.value == Screen.WIDGETS }
            compose.waitForIdle()
            instrumentation.runOnMainSync { vm.closeScreen() }
            waitFor(shown = false)
            compose.waitUntil(5_000) { imeUp(decor) }
            compose.onNode(hasTestTag("prompt") and isFocused()).assertExists()
        }
    }

    /**
     * A line's swipe set to none leaves the drag to the pager: with the widgets page left of the log, a swipe
     * right that starts on a line turns to it, and the line stays where it is.
     */
    @Test
    fun aSwipeSetToNoneOnALineTurnsThePage() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.LOG_SWIPE_RIGHT, "none")
        val logs = com.mtwabpin.kolahal.data.LogRepository.get(instrumentation.targetContext)
        val id = logs.add(com.mtwabpin.kolahal.data.LogKind.OUTPUT, "turn the page ${System.nanoTime()}")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { SharedTerminal.of(it).onHomePressed() }
            waitFor(shown = false)
            waitForTag("line-$id")
            compose.onNodeWithTag("line-$id").performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
            waitFor(shown = true)
            assertTrue(logs.recent(20).any { it.id == id })
        }
    }

    /**
     * The page follows the finger in both layout directions: the widgets page is before the log, so left of it, and
     * right of it in a right-to-left layout. Once with a fling and once slowly, there and back.
     */
    @Test
    fun aSwipeMovesThePageWithTheFinger() {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        config.set(Keys.LOG_SWIPE_LEFT, "none")
        config.set(Keys.LOG_SWIPE_RIGHT, "none")
        val logs = com.mtwabpin.kolahal.data.LogRepository.get(instrumentation.targetContext)
        val id = logs.add(com.mtwabpin.kolahal.data.LogKind.OUTPUT, "swipe from here ${System.nanoTime()}")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { SharedTerminal.of(it).onHomePressed() }
            waitFor(shown = false)
            for (rtl in listOf(false, true)) {
                scenario.onActivity {
                    it.window.decorView.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                }
                compose.waitForIdle()
                waitForTag("line-$id")
                for (ms in listOf(200L, 3_000L)) {
                    compose.onNodeWithTag("line-$id").performTouchInput {
                        if (rtl) swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = ms)
                        else swipeRight(startX = left + 10f, endX = right - 10f, durationMillis = ms)
                    }
                    waitFor(shown = true)
                    widgetsPage().performTouchInput {
                        if (rtl) swipeRight(startX = left + 10f, endX = right - 10f, durationMillis = ms)
                        else swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = ms)
                    }
                    waitFor(shown = false)
                }
            }
        }
    }

    /**
     * Three pages, all on the widgets page's side: `widget page` takes a name, the pager's page actions
     * go one page at a time and name the page they turn to, and Back goes from any page straight to
     * the log.
     */
    @Test
    fun severalPagesTurnOneAtATimeAndBackGoesHome() {
        instrumentation.targetContext.getSharedPreferences(
            "launcher",
            android.content.Context.MODE_PRIVATE
        )
            .edit().putBoolean("intro_shown", true).commit()
        config.set(Keys.WIDGETS_SHOW, "on")
        val t = TestWidgets()
        try {
            assertEquals(1, t.host.pages.value.size)
            t.host.addPage()
            t.host.addPage()
            t.host.renamePage(2, "Travel")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: TerminalViewModel
                scenario.onActivity {
                    vm = SharedTerminal.of(it)
                    vm.onHomePressed()
                }
                waitFor(shown = false)
                instrumentation.runOnMainSync { vm.runCommand("widget page trav") }
                waitForTag("widgets-page-3")
                val pager = compose.onNodeWithTag("home-pager")
                // The outermost page has one page beside it, toward home.
                pager.performCustomAccessibilityActionWithLabel("Page 2")
                waitForTag("widgets-page-2")
                pager.performCustomAccessibilityActionWithLabel("Page 1")
                waitFor(shown = true)
                pager.performCustomAccessibilityActionWithLabel("Log")
                waitFor(shown = false)
                // From page 2, Back goes to the log in one step.
                instrumentation.runOnMainSync { vm.runCommand("widget page 2") }
                waitForTag("widgets-page-2")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(10_000) {
                    runCatching { compose.onNodeWithTag("widgets-page-2").assertIsNotDisplayed() }.isSuccess
                }
                waitFor(shown = false)
                assertEquals("log", vm.homePageShown)
            }
        } finally {
            t.close()
        }
    }
}
