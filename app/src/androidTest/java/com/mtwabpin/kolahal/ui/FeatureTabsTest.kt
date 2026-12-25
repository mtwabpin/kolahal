// LAST_UPDATED: [2026-12-25 Fri 17:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.openSearch
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.scripts.ScriptsScreen
import com.mtwabpin.kolahal.ui.settings.FEEDS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.PLUGINS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.SHADERS_CATEGORY
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Settings | Scripts | Shaders | Feeds navigation bar: its order, the open one, the title row and
 * its actions, the search behind its button, Back, room at a list's end, and the words at large font sizes.
 */
@RunWith(AndroidJUnit4::class)
class FeatureTabsTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    // With its activity, so a test can press Back.
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val feeds = FeedRepository.get(app)
    private val scripts = ScriptRepository.get(app)
    private lateinit var vm: TerminalViewModel

    /** Where home notes that its first run's tour was shown: set, so no tour takes a page's place. */
    private val launcher = app.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val toured = launcher.contains("intro_shown")

    @After
    fun tearDown() {
        if (!toured) launcher.edit().remove("intro_shown").commit()
        feeds.all().filter { MARK in it.url }.forEach { feeds.remove(it.id) }
        FeedScheduler.sync(app)
        scripts.byName(SCRIPT)?.let { ScriptScheduler.cancel(app, it.id); scripts.delete(it.id) }
    }

    /** A script of the test's own, so Scripts has its search and its Filters and Sort. Deleted after. */
    private fun addScript() {
        if (scripts.byName(SCRIPT) == null) scripts.create(SCRIPT, ScriptLang.LUA, "return 1")
    }

    /** An item of the navigation bar. */
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasAnyAncestor(hasTestTag("feature-tabs"))

    /** A field with nothing typed in it: its placeholder is not its text. */
    private val emptyField = SemanticsMatcher("nothing typed") {
        it.config.getOrNull(SemanticsProperties.EditableText)?.text == ""
    }

    private fun SemanticsNode.label() =
        config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }

    /**
     * The four screens as the pages' window shows them ([WindowPages]), on a phone-sized frame, open on [first].
     */
    private fun show(first: Screen) {
        launcher.edit().putBoolean("intro_shown", true).commit()
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(first)
        }
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    // Back is the page's own, so a test sees it go home.
                    WindowPages(vm, onPickWidget = {}, onFirstPage = { false })
                }
            }
        }
    }

    /** Taps the tab that reads [label], and waits for its screen with its tab selected. */
    private fun open(label: String, screen: Screen) {
        compose.waitForNode(tab and hasText(label, substring = true))
        compose.onNode(tab and hasText(label, substring = true)).performClick()
        compose.waitFor("$screen isn't open") { vm.screen.value == screen }
        compose.waitForNode(tab and isSelected() and hasText(label, substring = true))
    }

    /**
     * The navigation bar switches sections: each of the four screens shows the four in order, with its
     * own selected. A tap on the open one leaves it open.
     */
    @Test
    fun theNavigationBarSwitchesSections() {
        show(Screen.SETTINGS)
        val labels = listOf("Settings", "Plugins", "Shaders", "Feeds")
        for ((label, screen) in labels.zip(FEATURE_TABS)) {
            open(label, screen)
            val tabs = compose.onAllNodes(tab).fetchSemanticsNodes()
            assertEquals(labels, tabs.map { it.label() })
            assertEquals(
                listOf(label),
                tabs.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }
                    .map { it.label() })
            compose.onNode(tab and hasText(label)).performClick()
            compose.waitForIdle()
            assertEquals(screen, vm.screen.value)
        }
    }

    /**
     * On each of the four screens the navigation bar is at the bottom, one row, and Back and the title
     * are on one line at the top. Settings, Scripts and Shaders have a search button above the bar at
     * the end, and no field until it is tapped; Feeds has none.
     */
    @Test
    fun theNavigationBarIsAtTheBottomAndTheTitleOneLineAtTheTop() {
        // A script, so Scripts has its search.
        addScript()
        show(Screen.SETTINGS)
        val (frame, near) = with(compose.density) { 700.dp.toPx() to 96.dp.toPx() }
        val labels = listOf("Settings", "Plugins", "Shaders", "Feeds")
        for ((label, screen) in labels.zip(FEATURE_TABS)) {
            open(label, screen)
            val bar = compose.onNodeWithTag("feature-tabs").fetchSemanticsNode().boundsInRoot
            assertTrue("$label: the bar ends at ${bar.bottom} of $frame", bar.bottom > frame - near / 4)
            assertTrue("$label: the bar is ${bar.height} tall", bar.height < near)
            val items = compose.onAllNodes(tab).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals("$label: the items in one row", 1, items.map { it.top.toInt() }.distinct().size)
            val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
            assertTrue("$label: Back is at ${back.top}", back.top < near)
            val title = compose.onAllNodes(hasText(label) and !hasAnyAncestor(hasTestTag("feature-tabs")))
                .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height > 0f }
            assertTrue("$label: a title beside Back", title.any { it.top < back.bottom && it.bottom > back.top && it.left >= back.right })
            assertEquals("$label: a field before the search is open", 0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
            val button = compose.onAllNodes(hasContentDescription("Search ${label.lowercase()}") and hasClickAction())
                .fetchSemanticsNodes()
            if (screen == Screen.FEEDS) assertEquals(label, 0, button.size)
            else {
                assertEquals(label, 1, button.size)
                val box = button.single().boundsInRoot
                assertTrue("$label: the search button ends at ${box.bottom}, the bar starts at ${bar.top}", box.bottom <= bar.top)
                assertTrue("$label: the search button is at ${box.left}", box.left > bar.width / 2)
            }
        }
    }

    /**
     * The tabs' actions are in the title row, and none is at the bottom: Scripts' Filters, Sort and
     * Show details, Shaders' eye, the gear at the end of both, and Feeds' Refresh all with Import OPML and Export OPML in its menu.
     */
    @Test
    fun theActionsAreInTheTitleRow() {
        addScript()
        show(Screen.SETTINGS)
        val near = with(compose.density) { 96.dp.toPx() }
        val actions = mapOf(
            Screen.SCRIPTS to listOf("Filters", "Sort", "Show details", "Plugin settings"),
            Screen.SHADERS to listOf("Hold to see the home screen", "Shader settings"),
            Screen.FEEDS to listOf("Refresh all", "More options"),
        )
        val labels = listOf("Settings", "Plugins", "Shaders", "Feeds")
        for ((label, screen) in labels.zip(FEATURE_TABS)) {
            open(label, screen)
            val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
            for (name in actions[screen].orEmpty()) {
                val nodes = compose.onAllNodes(hasContentDescription(name) and !hasAnyAncestor(hasTestTag("script-card")))
                    .fetchSemanticsNodes()
                assertEquals("$label: $name", 1, nodes.size)
                val box = nodes.single().boundsInRoot
                assertTrue("$label: $name is at ${box.top}, Back at ${back.top}", box.top < near && box.bottom > back.top)
            }
        }
        // With no feeds, the page itself has an Import OPML row too: the menu adds one.
        fun imports() = compose.onAllNodes(hasText("Import OPML")).fetchSemanticsNodes().size
        val before = imports()
        compose.onNodeWithText("Export OPML").assertDoesNotExist()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForNode(hasText("Export OPML"))
        assertEquals(before + 1, imports())
    }

    /** The Feeds tab has a gear too, at the end of its title row, and Back from the page returns to the tab. */
    @Test
    fun theFeedsGearOpensItsPage() {
        show(Screen.SETTINGS)
        open("Feeds", Screen.FEEDS)
        val gear = hasContentDescription("Feed settings") and hasClickAction()
        compose.waitForNode(gear)
        val near = with(compose.density) { 96.dp.toPx() }
        assertTrue(compose.onNode(gear).fetchSemanticsNode().boundsInRoot.top < near)
        compose.onNode(gear).performClick()
        compose.waitFor("Feed settings isn't open") { vm.screen.value == Screen.SETTINGS && vm.settingsCategory.value == FEEDS_CATEGORY }
        compose.pressBack()
        compose.waitFor("Back doesn't return to Feeds") { vm.screen.value == Screen.FEEDS }
    }

    /**
     * The gear on Plugins and on Shaders opens their page of settings, and Back there returns to the tab.
     * From Settings' own list, Back on the same page goes to that list.
     */
    @Test
    fun theGearOpensTheSettingsAndBackReturnsToTheTab() {
        show(Screen.SETTINGS)
        for ((label, screen, gear) in listOf(
            Triple("Plugins", Screen.SCRIPTS, "Plugin settings" to PLUGINS_CATEGORY),
            Triple("Shaders", Screen.SHADERS, "Shader settings" to SHADERS_CATEGORY),
        )) {
            val (name, category) = gear
            // By Android's Back, then by the arrow in the title row.
            for (arrow in listOf(false, true)) {
                open(label, screen)
                compose.waitForNode(hasContentDescription(name) and hasClickAction())
                compose.onNode(hasContentDescription(name) and hasClickAction()).performClick()
                compose.waitFor("$name isn't open") { vm.screen.value == Screen.SETTINGS && vm.settingsCategory.value == category }
                compose.waitFor("the tabs still show") { compose.onAllNodes(hasTestTag("feature-tabs")).fetchSemanticsNodes().isEmpty() }
                if (arrow) compose.onNodeWithContentDescription("Back").performClick() else compose.pressBack()
                compose.waitFor("Back doesn't return to $label") { vm.screen.value == screen }
                compose.waitForNode(tab and isSelected() and hasText(label))
            }
        }
        open("Settings", Screen.SETTINGS)
        compose.waitForNode(hasText("Fade, touch, frame rate, battery optimization"))
        // To the end of the list, as the tab bar covers a row that only just came in.
        repeat(3) { compose.onRoot().performTouchInput { swipeUp(startY = centerY, endY = top + 200f) } }
        compose.waitForIdle()
        compose.onNodeWithText("Fade, touch, frame rate, battery optimization").performClick()
        compose.waitFor("the page isn't open") { vm.settingsCategory.value == SHADERS_CATEGORY }
        compose.pressBack()
        compose.waitFor("Back doesn't go to the list") { vm.settingsCategory.value == null }
        assertEquals(Screen.SETTINGS, vm.screen.value)
    }

    /** Plugins' bar has four buttons: on a narrow phone at twice the font size its title is still whole, on one line. */
    @Test
    fun thePluginsTitleFitsBesideFourButtons() {
        addScript()
        compose.runOnUiThread { vm = vms.terminal(app) }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                KolahalTheme {
                    Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { ScriptsScreen(vm) }
                }
            }
        }
        compose.waitForNode(hasContentDescription("Show details") and !hasAnyAncestor(hasTestTag("script-card")))
        compose.onNodeWithContentDescription("Plugin settings").assertExists()
        val titles = compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasText("Plugins") and
                    !hasAnyAncestor(hasTestTag("feature-tabs")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertTrue("no title", titles.isNotEmpty())
        for (node in titles) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertFalse("the title ends in …", layout.isLineEllipsized(0))
        }
    }

    /**
     * The search button puts a field where the navigation bar was, focused, and hides the bar and the
     * floating buttons; ✕ empties it, closes it and brings them back. On Scripts, Add script stays
     * where it is and the small search button sits over it.
     */
    @Test
    fun theSearchButtonOpensAFieldWhereTheBarWasAndCloseBringsTheBarBack() {
        addScript()
        show(Screen.SETTINGS)
        open("Plugins", Screen.SCRIPTS)
        val add = compose.onNodeWithContentDescription("Add plugin").fetchSemanticsNode().boundsInRoot
        val button = compose.onNode(hasContentDescription("Search plugins") and hasClickAction())
            .fetchSemanticsNode().boundsInRoot
        assertTrue("the search button ends at ${button.bottom}, Add plugin starts at ${add.top}", button.bottom <= add.top)
        assertTrue("the search button is at ${button.right}, Add plugin at ${add.right}", abs(button.right - add.right) < 2f)
        val bar = compose.onNodeWithTag("feature-tabs").fetchSemanticsNode().boundsInRoot

        val field = compose.openSearch("Search plugins", "script-search")
        compose.waitFor("the field isn't focused") {
            field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true
        }
        compose.waitFor("the navigation bar is still shown") {
            compose.onAllNodes(hasTestTag("feature-tabs")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("Add plugin").assertDoesNotExist()
        compose.onNode(hasContentDescription("Search plugins") and hasClickAction()).assertDoesNotExist()
        val box = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the field ends at ${box.bottom}, over the bar's place ${bar.top}..${bar.bottom}", box.bottom > bar.top)
        field.performTextInput("zzzz")

        compose.onNodeWithContentDescription("Close the search").performClick()
        compose.waitForNode(hasTestTag("feature-tabs"))
        compose.waitForNode(hasContentDescription("Add plugin"))
        compose.onNode(hasTestTag("script-search")).assertDoesNotExist()
        // The search is empty again when it opens next.
        compose.openSearch("Search plugins", "script-search").assert(emptyField)
    }

    /**
     * Shaders' search: Back closes it (the keyboard, when up, takes Back first), then goes home. The
     * search is empty after.
     */
    @Test
    fun backClosesTheSearchThenGoesHome() {
        show(Screen.SETTINGS)
        open("Shaders", Screen.SHADERS)
        compose.openSearch("Search shaders", "shader-search").performTextInput("crt")
        compose.waitForNode(hasSetTextAction() and hasTestTag("shader-search") and hasText("crt"))
        compose.pressBack()
        compose.waitForNode(hasTestTag("feature-tabs"))
        compose.onNode(hasTestTag("shader-search")).assertDoesNotExist()
        assertEquals(Screen.SHADERS, vm.screen.value)
        compose.openSearch("Search shaders", "shader-search").assert(emptyField)
        compose.pressBack()
        compose.waitForNode(hasTestTag("feature-tabs"))
        compose.pressBack()
        compose.waitFor("Back doesn't go home") { vm.screen.value == Screen.TERMINAL }
    }

    /**
     * Shaders' eye, held while the thumb drifts sideways past the touch slop but less than a swipe,
     * shows home until it is let go, and the tab stays: the drift is no swipe.
     */
    @Test
    fun theEyeHoldsWhileTheThumbDrifts() {
        show(Screen.SHADERS)
        // The chips: there once the shaders are read. Before, the page still changes under the finger.
        compose.waitForNode(hasTestTag("shader-filter DARK"))
        val label = "Hold to see the home screen"
        compose.waitForNode(hasContentDescription(label))
        val eye = compose.onNodeWithContentDescription(label)
        eye.performTouchInput {
            down(center)
            // Toward the end, within the button, at once: a swipe that way would go to Feeds.
            val step = (viewConfiguration.touchSlop + 4.dp.toPx()) / 4
            repeat(4) { moveBy(Offset(step, 0f)) }
            advanceEventTime(1_000)
        }
        compose.waitFor("home isn't shown") { vm.peek.value != null }
        stays("home stopped showing while the eye is held") { vm.peek.value != null }
        eye.performTouchInput { up() }
        compose.waitFor("home is still shown") { vm.peek.value == null }
        assertEquals(Screen.SHADERS, vm.screen.value)
    }

    /** Presses the title line beside Back and slides [by] dp sideways, 10 dp at a time. The finger stays down. */
    private fun slideOverTitle(by: Int) {
        compose.onNodeWithContentDescription("Back").performTouchInput {
            down(Offset(centerX + (if (by > 0) 48 else 220).dp.toPx(), centerY))
            repeat(abs(by) / 10) { moveBy(Offset((if (by > 0) 10 else -10).dp.toPx(), 0f)) }
        }
        compose.waitForIdle()
    }

    private fun lift() = compose.onRoot().performTouchInput { up() }

    /**
     * A tab page follows the finger, and the navigation bar stays where it is. Taken back before the finger
     * lifts, the page returns and the tab stays; let go further on, the tab beside opens.
     */
    @Test
    fun thePageFollowsTheFingerAndTheBarStays() {
        show(Screen.SETTINGS)
        open("Plugins", Screen.SCRIPTS)
        fun x(node: SemanticsNode) = node.positionInRoot.x
        fun back() = x(compose.onNodeWithContentDescription("Back").fetchSemanticsNode())
        fun bar() = x(compose.onNodeWithTag("feature-tabs").fetchSemanticsNode())
        val backAt = back()
        val barAt = bar()
        val dp = with(compose.density) { 1.dp.toPx() }
        slideOverTitle(100)
        // The slop is left out, so the page is a little behind the finger.
        assertTrue("the page moved by ${(back() - backAt) / dp} dp", back() - backAt in 60 * dp..100 * dp)
        assertEquals("the bar", barAt, bar(), 1f)
        assertEquals(Screen.SCRIPTS, vm.screen.value)
        compose.onRoot().performTouchInput {
            repeat(9) { moveBy(Offset(-10.dp.toPx(), 0f)) }
            up()
        }
        compose.waitFor("the page isn't back") { abs(back() - backAt) < 1f }
        stays("the tab stays") { vm.screen.value == Screen.SCRIPTS }
        slideOverTitle(100)
        lift()
        compose.waitFor("Settings isn't open") { vm.screen.value == Screen.SETTINGS }
        compose.waitForNode(tab and isSelected() and hasText("Settings"))
        compose.waitFor("Settings isn't in its place") { abs(back() - backAt) < 1f }
        assertEquals("the bar", barAt, bar(), 1f)
    }

    /** A tab come back to is where it was scrolled. */
    @Test
    fun aTabKeepsItsScrollPlace() {
        show(Screen.SETTINGS)
        compose.waitForNode(hasText("Look & feel"))
        val list = compose.onNode(hasScrollToIndexAction())
        fun place() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 400f) }
        compose.waitForIdle()
        val at = place()
        assertTrue("the list didn't scroll", at > 0f)
        slideOverTitle(-100)
        lift()
        compose.waitFor("Plugins isn't open") { vm.screen.value == Screen.SCRIPTS }
        compose.waitForNode(tab and isSelected() and hasText("Plugins"))
        slideOverTitle(100)
        lift()
        compose.waitFor("Settings isn't open") { vm.screen.value == Screen.SETTINGS }
        compose.waitForNode(tab and isSelected() and hasText("Settings"))
        assertEquals(at, place(), 1f)
    }

    /**
     * The lists leave room at their end: Shaders' last row scrolls clear of the floating buttons
     * (the search button over Add shader) and of the navigation bar.
     */
    @Test
    fun theLastRowScrollsClearOfTheFloatingButtons() {
        show(Screen.SETTINGS)
        open("Shaders", Screen.SHADERS)
        // The chips: there once the shaders are read.
        compose.waitForNode(hasTestTag("shader-filter DARK"))
        val list = compose.onNode(hasScrollToIndexAction())
        fun atEnd() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            .let { it.value() >= it.maxValue() }
        // Scrolled on by more than it holds, a screen at a time: the rows further on are measured as it goes.
        repeat(60) {
            if (!atEnd()) {
                list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2_000f) }
                compose.waitForIdle()
            }
        }
        assertTrue("the list didn't reach its end", atEnd())
        val last = list.fetchSemanticsNode().children.map { it.boundsInRoot }.filter { it.height > 0f }.maxOf { it.bottom }
        val search = compose.onNode(hasContentDescription("Search shaders") and hasClickAction())
            .fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("feature-tabs").fetchSemanticsNode().boundsInRoot
        assertTrue("the last row ends at ${last}, the search button starts at ${search.top}", last <= search.top)
        assertTrue("the last row ends at ${last}, the bar starts at ${bar.top}", last <= bar.top)
    }

    /**
     * On a narrow phone (360 dp, less the page's margins), each tab's word is whole on one line at the usual font size and at
     * 1.3 and 2 times it: a word too long shrinks. Feeds is just "Feeds", with 102 unread too.
     */
    @Test
    fun theFourWordsFitAtLargeFontSizes() {
        val feed = feeds.add("http://127.0.0.1:9/$MARK/${System.nanoTime()}.xml", "Tabs")
        feeds.insertItems(feed.id, (1..102).map { FeedRepository.NewItem("t$it", "Item $it", null, null, null) })
        feeds.recordFetch(feed.id, "ok")
        compose.runOnUiThread { vm = vms.terminal(app) }
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current.density
            // Made again at each scale, as Android makes the activity again when the font size changes.
            key(scale) {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    KolahalTheme { Box(Modifier.width(328.dp)) { FeatureTabs(vm, Screen.SHADERS) } }
                }
            }
        }
        val words = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                hasAnyAncestor(hasTestTag("feature-tabs"))
        for (s in listOf(1f, 1.3f, 2f)) {
            compose.runOnIdle { scale = s }
            compose.waitFor("Feeds shown") {
                compose.onAllNodes(words and hasText("Feeds"), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(words and hasText("Feeds · ", substring = true), useUnmergedTree = true)
                .assertCountEquals(0)
            val nodes = compose.onAllNodes(words, useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(4, nodes.size)
            for (node in nodes) {
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                val size = "${layout.layoutInput.style.fontSize}, ${layout.size.width} of ${layout.layoutInput.constraints.maxWidth} px"
                assertEquals("$text at $s", 1, layout.lineCount)
                assertFalse("$text at $s ends in … ($size)", layout.isLineEllipsized(0))
                assertEquals("$text at $s", text.length, layout.getLineEnd(0, visibleEnd = true))
                assertFalse("$text at $s", layout.hasVisualOverflow)
            }
        }
    }

    private companion object {
        const val MARK = "kolahal-feature-tabs-test"
        const val SCRIPT = "ftt-script"
    }
}
