// LAST_UPDATED: [2026-12-24 Thu 20:27]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.onboarding

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tour: how Kolahal works, and the first few settings on the way, each one tap. */
@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private lateinit var vm: TerminalViewModel

    @get:Rule
    val configReset = ConfigReset()

    /** Where the tour notes that the app selector's page has opened: cleared, so each test's tour is the first. */
    private val launcher = app.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val selectorShown = launcher.contains("tour_selector_shown")

    @Before
    fun setUp() {
        launcher.edit().remove("tour_selector_shown").commit()
    }

    @After
    fun tearDown() {
        val edit = launcher.edit()
        if (selectorShown) edit.putBoolean("tour_selector_shown", true) else edit.remove("tour_selector_shown")
        edit.commit()
    }

    /** The tour, opened from home, on a phone-sized frame, while it is open: so it can be opened again. */
    private fun show() {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.ONBOARDING)
        }
        compose.setContent {
            val screen by vm.screen.collectAsState()
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 720.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) { if (screen == Screen.ONBOARDING) OnboardingScreen(vm) }
            }
        }
    }

    private fun back() {
        compose.onNodeWithTag("tour-back").performClick()
        compose.waitForIdle()
    }

    private fun skip() {
        compose.onNodeWithTag("tour-skip").performClick()
        compose.waitForIdle()
    }

    private fun next() {
        compose.onNodeWithTag("tour-next").performClick()
        compose.waitForIdle()
    }

    private fun shows(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    private fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** The first page's sample has the times of this phone's own zone, in its 12 or 24 hours, and none of it is cut. */
    @Test
    fun theSampleOfDateHasThisPhonesTimes() {
        config.set(Keys.CLOCK_24H, "on")
        show()
        compose.waitForIdle()
        val zone = java.time.ZoneId.systemDefault()
        // The minute may turn between the drawing and the reading: the one before is right as well.
        val now = java.time.Instant.now()
        val answers = listOf(now, now.minusSeconds(60)).map { clockSample(it, zone, clock24 = true) }
        for (place in listOf("Tokyo", "London")) {
            val node = compose.onNodeWithTag("tour-clock $place", useUnmergedTree = true)
            node.assertIsDisplayed()
            val config = node.fetchSemanticsNode().config
            val shown = config[SemanticsProperties.Text].single().text
            assertTrue("$place: $shown", answers.any { a -> a.single { it.place == place }.detail == shown })
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val drawn = layouts.single()
            assertTrue("$place is cut", (0 until drawn.lineCount).all { drawn.getLineRight(it) - drawn.getLineLeft(it) <= drawn.size.width + 1 })
        }
    }

    @Test
    fun theTourGoesPageByPageAndEndsAtHome() {
        show()
        shows("A home screen you type into.")
        for (title in listOf(
            "Type to open",
            "Tap $ for quick actions",
            "Everything goes in the log",
            "Make it yours",
            "Above the keyboard",
            "The app selector",
            "Permissions",
            "You're all set"
        )) {
            next()
            shows(title)
        }
        compose.onNodeWithText("Start").assertIsDisplayed()
        next()
        assertEquals(Screen.TERMINAL, vm.screen.value)
    }

    @Test
    fun backGoesToThePageBeforeAndSkipLeaves() {
        show()
        next()
        shows("Type to open")
        compose.onNodeWithTag("tour-back").performClick()
        compose.waitForIdle()
        shows("A home screen you type into.")
        compose.onNodeWithTag("tour-skip").performClick()
        compose.waitForIdle()
        assertEquals(Screen.TERMINAL, vm.screen.value)
    }

    /**
     * Skip is at the bottom, on Next's line, not at the top: on the first page in Back's place at the
     * start, then beside Back, with the page dots clear of both. The last page has Back and no Skip.
     */
    @Test
    fun skipIsAtTheBottomBesideBack() {
        show()
        fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val pages = bounds("tour")
        compose.onNodeWithTag("tour-back").assertDoesNotExist()
        var skip = bounds("tour-skip")
        var nextAt = bounds("tour-next")
        assertTrue("Skip $skip under the page $pages", skip.top >= pages.bottom)
        assertTrue("Skip $skip at the start", skip.left < 40.dp)
        assertTrue("Skip $skip on Next's line $nextAt", skip.top < nextAt.bottom && skip.bottom > nextAt.top)

        next()
        val back = bounds("tour-back")
        skip = bounds("tour-skip")
        nextAt = bounds("tour-next")
        val dots = compose.onNode(hasContentDescription("Page 2 of", substring = true)).getUnclippedBoundsInRoot()
        assertTrue("Back $back at the start", back.left < 40.dp && back.top >= pages.bottom)
        assertTrue("Skip $skip beside Back $back", skip.left >= back.right && skip.top < back.bottom && skip.bottom > back.top)
        assertTrue("dots $dots between Skip $skip and Next $nextAt", dots.left >= skip.right && dots.right <= nextAt.left)

        repeat(7) { next() }
        shows("You're all set")
        compose.onNodeWithTag("tour-skip").assertDoesNotExist()
        compose.onNodeWithTag("tour-back").assertExists()
    }

    @Test
    fun eachSettingTakesOneTap() {
        show()
        next()
        tap("Chips")
        assertEquals("chips", config[Keys.SUGGESTIONS_STYLE])
        tap("Apps")
        assertEquals("apps", config[Keys.LAUNCH_INSTANT])
        tap("All")
        assertEquals("all", config[Keys.LAUNCH_INSTANT])
        next(); next(); next()
        shows("Make it yours")
        tap("Amber")
        assertEquals("amber", config[Keys.THEME])
        tap("16")
        assertEquals(16, config[Keys.FONT_SIZE])
        tap("24-hour")
        assertTrue(config[Keys.CLOCK_24H])
        next()
        tap("Key bar")
        assertTrue(config[Keys.KEYBAR_SHOW])
        tap("Most-used apps")
        assertTrue(config[Keys.SUGGEST_IDLE])
        next()
        tap("Left edge")
        assertTrue(config[Keys.SELECTOR_RAIL])
        assertEquals("left", config[Keys.SELECTOR_SIDE])
        tap("Off")
        assertFalse(config[Keys.SELECTOR_RAIL])
    }

    private fun caption(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    /** Typing: the caption under the preview says what each choice does. */
    @Test
    fun theTypingPreviewSaysWhatEachChoiceDoes() {
        show()
        next()
        tap("Off")
        caption("Off: nothing runs until you press Enter or tap a suggestion.")
        tap("Apps")
        caption("Apps: an app opens once only one match is left; commands require Enter.")
    }

    /** The log's lines answer a tap and a long-press in the caption. */
    @Test
    fun theLogsLinesCanBeTried() {
        show()
        repeat(3) { next() }
        compose.onNodeWithTag("tour-try-line 0").performClick()
        caption("Tap: runs cal again.")
        compose.onNodeWithTag("tour-try-line 0").performTouchInput { longClick() }
        caption("Long-press: run again, edit in the prompt, copy, delete, and when it ran.")
    }

    /**
     * The log's lines in the tour act at the distances of home's lines (LineSwipe.limit): a short
     * swipe right copies, a shorter one does nothing, and the same short swipe left is not a delete,
     * which needs a third of the line's width.
     */
    @Test
    fun theLogsLinesSwipeAsFarAsHomesDo() {
        show()
        repeat(3) { next() }
        val line = compose.onNodeWithTag("tour-try-line 0")
        // 20 dp, of which the touch slop takes 8: the line springs back.
        line.performTouchInput { swipeRight(startX = centerX, endX = centerX + 20.dp.toPx()) }
        compose.waitForIdle()
        caption("Try them: tap a line, long-press it, or swipe it sideways.")
        // 64 dp: past the short distance, well short of a third of the line.
        line.performTouchInput { swipeRight(startX = centerX, endX = centerX + 64.dp.toPx()) }
        compose.waitForIdle()
        caption("Swiped right: copied.")
        line.performTouchInput { swipeLeft(startX = centerX, endX = centerX - 64.dp.toPx()) }
        compose.waitForIdle()
        caption("Swiped right: copied.")
        line.assertIsDisplayed()
    }

    /**
     * The third page: a tap on its preview's `$` opens a small quick actions sheet, Settings last,
     * nearest the thumb. A tap on a row, or beside the sheet, closes it and runs nothing.
     */
    @Test
    fun theQuickActionsPreviewOpensAndCloses() {
        show()
        next(); next()
        shows("Tap $ for quick actions")
        compose.onNode(hasContentDescription("Page 3 of", substring = true)).assertExists()
        val dollar = compose.onNodeWithTag("tour-quick-dollar")
        dollar.assert(hasContentDescription("Quick actions"))
        assertEquals("Open", dollar.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        compose.onNodeWithTag("tour-quick-sheet").assertDoesNotExist()

        dollar.performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("tour-quick-sheet").assertIsDisplayed()
        val settings = compose.onNodeWithTag("tour-quick Settings").getUnclippedBoundsInRoot()
        val notifications = compose.onNodeWithTag("tour-quick Notifications").getUnclippedBoundsInRoot()
        assertTrue("Settings $settings under Notifications $notifications", settings.top >= notifications.bottom)
        compose.onNodeWithTag("tour-quick Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("tour-quick-sheet").assertDoesNotExist()
        assertEquals(Screen.ONBOARDING, vm.screen.value)
        shows("Tap $ for quick actions")

        dollar.performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("tour-quick-sheet").assertIsDisplayed()
        // Above the sheet, at the top of the preview.
        compose.onNodeWithTag("tour-quick-scrim").performTouchInput { click(Offset(centerX, 8.dp.toPx())) }
        compose.waitForIdle()
        compose.onNodeWithTag("tour-quick-sheet").assertDoesNotExist()
        assertEquals(Screen.ONBOARDING, vm.screen.value)
    }

    private fun onPage(n: Int) =
        compose.onNode(hasContentDescription("Page $n of 9")).assertExists()

    /** A sideways swipe on a part of a page with nothing to swipe turns the page, either way. */
    @Test
    fun aSwipeTurnsThePage() {
        show()
        onPage(1)
        // Across the top of the page, where its title is: nothing there takes a swipe.
        fun across(from: Float, to: Float) = compose.onNodeWithTag("tour").performTouchInput {
            val y = 26.dp.toPx()
            swipe(Offset(width * from, y), Offset(width * to, y))
        }
        across(0.9f, 0.1f)
        compose.waitForIdle()
        onPage(2)
        shows("Type to open")
        across(0.1f, 0.9f)
        compose.waitForIdle()
        onPage(1)
        shows("A home screen you type into.")
    }

    /** A swipe on a log line in the log page's preview swipes the line, and the page stays. */
    @Test
    fun aSwipeOnALogLineStaysOnThePage() {
        show()
        repeat(3) { next() }
        onPage(4)
        val line = compose.onNodeWithTag("tour-try-line 0")
        // Fast and across the whole line: enough to turn the page, were the swipe the pager's.
        line.performTouchInput { swipeLeft(startX = width * 0.95f, endX = width * 0.05f, durationMillis = 150) }
        compose.waitForIdle()
        caption("Swiped left: deleted. Undo shows for a moment.")
        onPage(4)
        shows("Everything goes in the log")
    }

    /** The look preview's clock follows the clock setting. */
    @Test
    fun theClockPreviewFollowsTheSetting() {
        show()
        repeat(4) { next() }
        // The header is off at first; its clock shows once it's on.
        compose.onNodeWithTag("tour-clock").assertDoesNotExist()
        tap("Header")
        tap("24-hour")
        val shown = compose.onNodeWithTag("tour-clock")
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        assertTrue(shown, Regex("\\d{2}:\\d{2}").matches(shown))
        tap("12-hour")
        val twelve = compose.onNodeWithTag("tour-clock")
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        assertTrue(twelve, twelve.contains(' '))
    }

    /** The key bar shows in the keyboard preview once it's on. */
    @Test
    fun theKeyBarShowsInThePreview() {
        show()
        repeat(5) { next() }
        compose.onAllNodesWithText("|", useUnmergedTree = true).assertCountEquals(0)
        tap("Key bar")
        compose.onAllNodesWithText("|", useUnmergedTree = true).assertCountEquals(1)
    }

    /** The app selector's page turns it on, on the right edge, and it can be tried in the preview at once. */
    @Test
    fun theSelectorIsOnWhenItsPageOpens() {
        show()
        repeat(5) { next() }
        assertFalse(config[Keys.SELECTOR_RAIL])
        next()
        assertTrue(config[Keys.SELECTOR_RAIL])
        compose.onNodeWithTag("choice Right edge").assertIsOn()
        compose.onNodeWithTag("choice Off").assertIsOff()
        compose.onNodeWithTag("app-selector").assertExists()
        val frame = compose.onNodeWithTag("tour-selector-preview").getUnclippedBoundsInRoot()
        val strip = compose.onNodeWithTag("app-selector").getUnclippedBoundsInRoot()
        assertEquals(frame.right.value, strip.right.value, 1f)
        tap("Off")
        compose.onAllNodesWithTag("app-selector").assertCountEquals(0)
    }

    /** Off on the selector's page stays off when the person leaves the page and comes back, either way. */
    @Test
    fun offOnTheSelectorsPageStaysOff() {
        show()
        repeat(6) { next() }
        tap("Off")
        next()
        back()
        shows("The app selector")
        back()
        next()
        shows("The app selector")
        assertFalse(config[Keys.SELECTOR_RAIL])
        compose.onNodeWithTag("choice Off").assertIsOn()
        compose.onAllNodesWithTag("app-selector").assertCountEquals(0)
    }

    /** Off chosen in an earlier tour stays off when the tour runs again. */
    @Test
    fun anEarlierOffStaysOffWhenTheTourRunsAgain() {
        show()
        repeat(6) { next() }
        tap("Off")
        skip()
        assertEquals(Screen.TERMINAL, vm.screen.value)
        compose.runOnUiThread { vm.openScreen(Screen.ONBOARDING) }
        compose.waitForIdle()
        shows("A home screen you type into.")
        repeat(6) { next() }
        shows("The app selector")
        assertFalse(config[Keys.SELECTOR_RAIL])
        compose.onNodeWithTag("choice Off").assertIsOn()
    }

    /** Skipping the tour before the selector's page leaves the selector off. */
    @Test
    fun skippingBeforeTheSelectorsPageLeavesItOff() {
        show()
        repeat(5) { next() }
        shows("Above the keyboard")
        skip()
        assertEquals(Screen.TERMINAL, vm.screen.value)
        assertFalse(config[Keys.SELECTOR_RAIL])
    }

    /** The permissions page offers the ones most people want, with the rest left to the checklist. */
    @Test
    fun thePermissionsPageOffersTheHomeApp() {
        show()
        repeat(7) { next() }
        shows("Permissions")
        compose.waitUntil(5_000) { vm.setupChecks.value.isNotEmpty() }
        compose.onNodeWithText("Default home app").performScrollTo().assertIsDisplayed()
    }

    /** In a profile (work profile, private space, clone) the permissions page leaves out the home app: Android chooses it in the personal profile. */
    @Test
    fun thePermissionsPageLeavesOutTheHomeAppInAProfile() {
        com.mtwabpin.kolahal.terminal.SetupChecks.canBeHomeForTest = false
        try {
            show()
            repeat(7) { next() }
            shows("Permissions")
            compose.waitUntil(5_000) { vm.setupChecks.value.isNotEmpty() }
            compose.onNodeWithText("Default home app").assertDoesNotExist()
            compose.onNodeWithText(vm.setupChecks.value.first { it.fix in TOUR_CHECKS }.title).performScrollTo().assertIsDisplayed()
        } finally {
            com.mtwabpin.kolahal.terminal.SetupChecks.canBeHomeForTest = null
        }
    }

    /**
     * The last page says what plugins are, and its `plugins` button asks navigation for Plugins. No
     * window shows here: PagesWindowTest checks the window that closes and the one that opens.
     */
    @Test
    fun theLastPageShowsPluginsAndOpensThem() {
        show()
        repeat(8) { next() }
        shows("You're all set")
        compose.onNodeWithText("Plugins").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Plugins add commands, widgets and timers", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("tour-try plugins").performScrollTo().performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.SCRIPTS }
    }

    @Test
    fun tourOpensIt() {
        vm = vms.terminal(app)
        vm.runCommand("tour")
        compose.waitUntil(5_000) { vm.screen.value == Screen.ONBOARDING }
    }
}
