// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.theme.BottomCorners
import com.mtwabpin.kolahal.ui.theme.HomePage
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.LocalBottomCorners
import com.mtwabpin.kolahal.ui.theme.LocalHomePage
import com.mtwabpin.kolahal.ui.theme.ScreenCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Home on the character grid (`home.style tty`): the prompt, the suggestions, the key bar, the
 * header, the long-press sheet and the app selector, with the GUI's tags, words and calls.
 * Some parts are the GUI's own by default (`tty.suggestions`, `tty.selector`, `tty.keybar`,
 * `tty.quick-actions`, `tty.menu`): the tests of the grid's parts put them all on the grid first
 * ([allOnTheGrid]), and a test for each part checks both, in each home style.
 */
@RunWith(AndroidJUnit4::class)
class TtyHomeTest {
    @get:Rule
    val vms = TestViewModels()

    /** The v2 rule, as [com.mtwabpin.kolahal.ui.home.HomeScreenTest]'s: its composition stays on the main thread. */
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val logs = LogRepository.get(app)

    /** The view home is drawn in, for putting the keyboard away ([keyboardDown]). */
    private var view: android.view.View? = null

    /** Home's focus, for taking it from the prompt. */
    private var focusManager: androidx.compose.ui.focus.FocusManager? = null

    /** Whether home's window is in touch mode ([focusByKeys]). */
    private var inputModes: InputModeManager? = null

    /** Home in [style] (`home.style`): the grid's by default. [screenReader]: as with TalkBack on. */
    private fun show(style: String = "tty", screenReader: Boolean = false): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        val vm = vms.terminal(app)
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            inputModes = androidx.compose.ui.platform.LocalInputModeManager.current
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    TerminalScreen(vm, screenReader = screenReader)
                }
            }
        }
        // The GUI's home has no tag of its own; its prompt has the grid's.
        compose.waitUntil(5_000) { hasTag(if (style == "tty") "tty-home" else "prompt-quick") }
        return vm
    }

    /**
     * Puts the keyboard away, as a person does before sliding on the edge: home focuses the prompt,
     * and the selector's strip shows only while the keyboard is down, in both styles.
     */
    private fun keyboardDown() = compose.keyboardDown(view, idleFirst = false)

    /** Puts every part that can be the GUI's on the grid. The tests of the grid's parts start with this. */
    private fun allOnTheGrid() {
        for (key in PARTS) config.set(key, "tty")
    }

    /** Whether a node tagged [tag] shows. */
    private fun hasTag(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Waits for the grid's own version of a part, by [tag]: the `tty.*` keys switch at once. */
    private fun waitForGrid(tag: String) = compose.waitUntil(5_000) { hasTag(tag) }

    /** Whether a node that reads exactly [text] shows. */
    private fun hasWords(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /**
     * An action on a long-press sheet, by its full words: the grid's sheet writes them, and the GUI's
     * sheet, which shows shorter words on its icons and chips, says them to a screen reader.
     */
    private fun action(label: String) = hasText(label) or hasContentDescription(label)

    private fun hasAction(label: String) = compose.onAllNodes(action(label)).fetchSemanticsNodes().isNotEmpty()

    /** Scrolls to the action first: a sheet that opens showing its end may have it above what shows. */
    private fun tapAction(label: String) = compose.onAllNodes(action(label))[0].performScrollTo().performClick()

    /** Puts [text] in the prompt, the cursor at its end. */
    private fun type(vm: TerminalViewModel, text: String) {
        compose.runOnIdle { vm.onInputChange(TextFieldValue(text, TextRange(text.length))) }
        compose.waitForIdle()
    }

    /** A node whose words are [count] texts or more (a suggestion reads its name, then its description). */
    private fun hasTexts(count: Int) = SemanticsMatcher("reads $count texts") { node ->
        (node.config.getOrNull(SemanticsProperties.Text)?.count { it.isNotBlank() } ?: 0) >= count
    }

    /** Typing goes into the field under the grid's row, and ✕ clears it, as in the GUI. */
    @Test
    fun thePromptTypes() {
        val vm = show()
        compose.onNodeWithTag("prompt-quick").assertExists()
        compose.onNodeWithTag("keybar-toggle").assertExists()
        compose.onNodeWithTag("prompt-clear").assertDoesNotExist()
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performTextInput("echo grid")
        compose.runOnIdle { assertEquals("echo grid", vm.input.text) }
        compose.onNodeWithTag("prompt-clear").performClick()
        compose.runOnIdle { assertEquals("", vm.input.text) }
    }

    @Test
    fun aTypedAnswerIsSaidInTheGui() = aTypedAnswerIsSaid("gui")

    @Test
    fun aTypedAnswerIsSaidOnTheGrid() = aTypedAnswerIsSaid("tty")

    /**
     * With a screen reader on, the first line of what a typed command answers is announced, and a line that comes by
     * itself isn't.
     */
    private fun aTypedAnswerIsSaid(style: String) {
        val mark = "said ${System.nanoTime()}"
        val vm = show(style, screenReader = true)
        val said = compose.onNodeWithTag("spoken-answer")
        said.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        said.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        type(vm, "echo $mark")
        compose.runOnIdle { vm.submit() }
        val answer = hasTestTag("spoken-answer") and hasContentDescription(mark)
        compose.waitUntil(10_000) { compose.onAllNodes(answer).fetchSemanticsNodes().isNotEmpty() }
        val id = logs.add(LogKind.SCRIPT, "by itself ${System.nanoTime()}")
        compose.waitUntil(10_000) { hasTag("line-$id") }
        compose.onNode(answer).assertExists()
    }

    /** Without a screen reader nothing is there to announce. */
    @Test
    fun nothingIsSaidWithoutAScreenReader() {
        show()
        compose.onNodeWithTag("spoken-answer").assertDoesNotExist()
    }

    /** The prompt has a name in both styles, beside what is typed: a description would be read in place of it. */
    @Test
    fun thePromptSaysWhatItIsFor() {
        val vm = show("gui")
        type(vm, "echo named")
        fun check() = compose.onNodeWithTag("prompt", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.HintText, "Command"))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            .assert(hasText("echo named"))
        check()
        compose.runOnIdle { config.set(Keys.HOME_STYLE, "tty") }
        waitForGrid("tty-home")
        check()
    }

    /** A command's suggestion reads its name and its description; a tap picks it. */
    @Test
    fun suggestionsShowWithTheirDescriptions() {
        allOnTheGrid()
        val vm = show()
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performTextInput("hel")
        compose.onNodeWithTag("suggestions").assertExists()
        val help = hasClickAction() and hasText("help") and hasAnyAncestor(hasTestTag("suggestions"))
        compose.waitUntil(5_000) { compose.onAllNodes(help).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(help and hasTexts(2)).fetchSemanticsNodes().let { assertTrue("no description beside help", it.isNotEmpty()) }
        compose.onAllNodes(help)[0].performClick()
        compose.runOnIdle { assertTrue(vm.input.text, vm.input.text.startsWith("help")) }
    }

    /** The chips style shows the same suggestions as a strip. */
    @Test
    fun chipsShowToo() {
        allOnTheGrid()
        config.set(Keys.SUGGESTIONS_STYLE, "chips")
        show()
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performTextInput("hel")
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("help") and hasAnyAncestor(hasTestTag("suggestions"))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** A long press on a line opens its menu on the grid: the same actions, and a tap runs one and closes it. */
    @Test
    fun theSheetOpens() {
        allOnTheGrid()
        val id = logs.add(LogKind.OUTPUT, "sheet ${System.nanoTime()}")
        show()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("line-$id").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("line-$id").performTouchInput { longClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Copy text").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Delete line").assertExists()
        compose.onNodeWithText("Copy text").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Copy text").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * A line's box on the grid lists what the line names first and what every line has last, nearest the thumb,
     * as the GUI's sheet does: the command's Run again above Copy text, Delete line last and in view.
     */
    @Test
    fun theLinesBoxEndsWithWhatEveryLineHas() {
        allOnTheGrid()
        val id = logs.add(LogKind.COMMAND, "echo box ${System.nanoTime()}")
        show()
        compose.waitUntil(5_000) { hasTag("line-$id") }
        compose.onNodeWithTag("line-$id").performTouchInput { longClick() }
        waitForGrid("tty-sheet")
        compose.waitUntil(5_000) { hasWords("Run again") }
        fun top(label: String) = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top("Run again") < top("Copy text"))
        assertTrue(top("Copy text") < top("Delete line"))
        assertTrue(top("Star line") < top("Delete line"))
        compose.onNodeWithText("Delete line").assertIsDisplayed()
    }

    /** `$` opens the quick actions on the grid, the title at the top and Settings, the last row, in view. */
    @Test
    fun quickActionsOpen() {
        allOnTheGrid()
        show()
        compose.onNodeWithTag("prompt-quick").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Quick actions", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    /** A tap on a quick action runs it and closes the sheet: Unlocks this week runs `unlocks 7`. */
    @Test
    fun aQuickActionRuns() {
        show()
        compose.onNodeWithTag("prompt-quick").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Unlocks this week").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Unlocks this week").performClick()
        compose.waitUntil(5_000) { logs.recent(50, afterId = lines.start).any { it.text == "unlocks 7" } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * A finger moves a little between down and up, and the tap still runs the action. A click
     * without a move (`performClick`, `input tap`) passed while every tap by hand was lost.
     */
    @Test
    fun aQuickActionRunsWhenTheFingerMoves() {
        show()
        compose.onNodeWithTag("prompt-quick").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Unlocks this week").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Unlocks this week").performTouchInput {
            down(center)
            moveBy(Offset(1f, 2f), delayMillis = 30)
            moveBy(Offset(1f, -1f), delayMillis = 30)
            up()
        }
        compose.waitUntil(5_000) { logs.recent(50, afterId = lines.start).any { it.text == "unlocks 7" } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes().isEmpty() }
    }

    /** A tap on the sheet's border runs nothing and leaves the sheet open. One on the screen behind the sheet closes it. */
    @Test
    fun aTapOnTheSheetsBorderKeepsIt() {
        allOnTheGrid()
        show()
        compose.onNodeWithTag("prompt-quick").performClick()
        waitForGrid("tty-sheet")
        compose.onNodeWithText("Quick actions").performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f), delayMillis = 30)
            up()
        }
        compose.onNodeWithText("Quick actions").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithText("Quick actions").assertExists()
        compose.onNodeWithText("Unlocks this week").assertExists()
        compose.onNodeWithContentDescription("Close").performTouchInput { click(Offset(centerX, 1f)) }
        compose.waitUntil(5_000) { !hasTag("tty-sheet") }
    }

    /**
     * A screen reader reads the box a row at a time: the title is a heading of its own, not a part of one button as large as
     * the screen.
     */
    @Test
    fun theSheetsTitleIsAHeadingOfItsOwn() {
        allOnTheGrid()
        show()
        compose.onNodeWithTag("prompt-quick").performClick()
        waitForGrid("tty-sheet")
        compose.onNodeWithText("Quick actions")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertHasNoClickAction()
    }

    /** The app selector opens on the grid: a slide along the edge brings its list in. */
    @Test
    fun theSelectorOpens() {
        allOnTheGrid()
        config.set(Keys.SELECTOR_RAIL, "on")
        show()
        keyboardDown()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("app-selector").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("app-selector").performTouchInput {
            down(center)
            moveBy(Offset(0f, 20.dp.toPx()), delayMillis = 50)
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("app-selector-panel").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("app-selector").performTouchInput { up() }
    }

    /** The header's parts and the key bar are on the grid, with the GUI's tags. */
    @Test
    fun theHeaderAndTheKeyBarShow() {
        allOnTheGrid()
        config.set(Keys.HEADER_SHOW, "on")
        config.set(Keys.KEYBAR_SHOW, "on")
        config.set(Keys.KEYBAR_AUTO, "off")
        config.set(Keys.KEYBAR, "ESC,TAB,UP,DOWN")
        val vm = show()
        compose.onNodeWithTag("header").assertExists()
        compose.onNodeWithTag("header-time").assertExists()
        assertTrue(compose.onAllNodesWithTag("keybar").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performTextInput("ab")
        // A key's semantic click presses it once: ESC clears the prompt.
        compose.onNodeWithTag("key-esc").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals("", vm.input.text) }
    }

    /**
     * Memory, storage and the temperature on the grid, once chosen: each with its figure in its
     * text, and the GUI's words for a screen reader.
     */
    @Test
    fun theMonitorPartsShowOnTheGrid() {
        config.set(Keys.HEADER_SHOW, "on")
        config.set(Keys.HEADER_LEFT, "memory,storage")
        config.set(Keys.HEADER_RIGHT, "temperature")
        show()
        fun shows(tag: String, text: String, words: String) = compose.onAllNodes(
            hasTestTag(tag) and SemanticsMatcher("shows $text, says $words") { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { Regex(text).matches(it.text) } &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { Regex(words).matches(it) }
            },
        ).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(5_000) { shows("header-memory", "\\d+%", "memory \\d+% in use(, low)?") }
        compose.waitUntil(5_000) { shows("header-storage", "[\\d.]+[BKMGT]", "[\\d.]+ (bytes?|KB|MB|GB|TB) free") }
        compose.waitUntil(5_000) { shows("header-temperature", "-?\\d+°", "battery -?\\d+ degrees?") }
    }

    @Test
    fun theSuggestionsAreTheGuisOrTheGrids() = suggestionsAreTheGuisOrTheGrids("tty")

    @Test
    fun theSuggestionsAreTheGuisOrTheGridsInTheGuiStyle() = suggestionsAreTheGuisOrTheGrids("gui")

    /**
     * `tty.suggestions` in home's [style]: the GUI's list by default, the grid's once set, right above
     * the prompt. A tap picks in both.
     */
    private fun suggestionsAreTheGuisOrTheGrids(style: String) {
        val vm = show(style)
        val help = hasClickAction() and hasText("help") and hasAnyAncestor(hasTestTag("suggestions"))
        type(vm, "hel")
        compose.waitUntil(5_000) { compose.onAllNodes(help).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("the grid's list shows", hasTag("tty-suggestion"))
        compose.onAllNodes(help)[0].performClick()
        compose.runOnIdle { assertTrue(vm.input.text, vm.input.text.startsWith("help")) }

        compose.runOnIdle { config.set(Keys.TTY_SUGGESTIONS, "tty") }
        type(vm, "hel")
        val onGrid = help and hasTestTag("tty-suggestion")
        compose.waitUntil(5_000) { compose.onAllNodes(onGrid).fetchSemanticsNodes().isNotEmpty() }
        val list = compose.onNodeWithTag("suggestions").fetchSemanticsNode().boundsInRoot
        val quick = compose.onNodeWithTag("prompt-quick").fetchSemanticsNode().boundsInRoot
        assertTrue("the list ends at ${list.bottom}, the prompt starts at ${quick.top}", list.bottom <= quick.top + 1f)
        assertTrue("the list is ${list.height} tall", list.height > 0f)
        compose.onAllNodes(onGrid)[0].performClick()
        compose.runOnIdle { assertTrue(vm.input.text, vm.input.text.startsWith("help")) }
    }

    @Test
    fun theChipsAreTheGuisOrTheGrids() = chipsAreTheGuisOrTheGrids("tty")

    @Test
    fun theChipsAreTheGuisOrTheGridsInTheGuiStyle() = chipsAreTheGuisOrTheGrids("gui")

    /** `tty.suggestions` holds for the chips too (`suggestions.style chips`), in home's [style]. */
    private fun chipsAreTheGuisOrTheGrids(style: String) {
        config.set(Keys.SUGGESTIONS_STYLE, "chips")
        val vm = show(style)
        val help = hasText("help") and hasAnyAncestor(hasTestTag("suggestions"))
        type(vm, "hel")
        compose.waitUntil(5_000) { compose.onAllNodes(help).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("the grid's chips show", hasTag("tty-suggestion"))

        compose.runOnIdle { config.set(Keys.TTY_SUGGESTIONS, "tty") }
        compose.waitUntil(5_000) {
            compose.onAllNodes(help and hasTestTag("tty-suggestion")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theSelectorIsTheGuisOrTheGrids() = selectorIsTheGuisOrTheGrids("tty")

    @Test
    fun theSelectorIsTheGuisOrTheGridsInTheGuiStyle() = selectorIsTheGuisOrTheGrids("gui")

    /**
     * `tty.selector` in home's [style]: the GUI's app selector by default, the grid's once set. Both open
     * with a slide along the edge and stay open when the finger lifts there; a long press on an app opens
     * its actions.
     */
    private fun selectorIsTheGuisOrTheGrids(style: String) {
        config.set(Keys.SELECTOR_RAIL, "on")
        show(style)
        openSelector()
        assertFalse("the grid's rows show", hasTag("tty-selector-row"))
        openAnAppsActions()

        compose.runOnIdle { config.set(Keys.TTY_SELECTOR, "tty") }
        openSelector()
        waitForGrid("tty-selector-row")
        openAnAppsActions()
    }

    /** An app's row in the open selector. */
    private val selectorRow = hasClickAction() and hasAnyAncestor(hasTestTag("app-selector-panel"))

    /** Slides along the edge and lifts there, so the list stays open. */
    private fun openSelector() {
        keyboardDown()
        compose.waitUntil(5_000) { hasTag("app-selector") }
        compose.onNodeWithTag("app-selector").performTouchInput {
            down(center)
            moveBy(Offset(0f, 20.dp.toPx()), delayMillis = 50)
        }
        compose.waitUntil(5_000) { hasTag("app-selector-panel") }
        compose.onNodeWithTag("app-selector").performTouchInput { up() }
        compose.waitUntil(5_000) { compose.onAllNodes(selectorRow).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Long-presses an app in the open selector: its actions open, and one of them closes them. */
    private fun openAnAppsActions() {
        compose.onAllNodes(selectorRow)[0].performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitUntil(5_000) { hasAction("Copy package name") }
        tapAction("Copy package name")
        compose.waitUntil(5_000) { !hasAction("Copy package name") }
    }

    @Test
    fun theKeyBarIsTheGuisOrTheGrids() = keyBarIsTheGuisOrTheGrids("tty")

    @Test
    fun theKeyBarIsTheGuisOrTheGridsInTheGuiStyle() = keyBarIsTheGuisOrTheGrids("gui")

    /**
     * `tty.keybar` in home's [style]: the GUI's bar under the prompt by default, the grid's once set, in
     * the same place. A key works in both.
     */
    private fun keyBarIsTheGuisOrTheGrids(style: String) {
        config.set(Keys.KEYBAR_SHOW, "on")
        config.set(Keys.KEYBAR_AUTO, "off")
        config.set(Keys.KEYBAR, "ESC,TAB,UP,DOWN")
        val vm = show(style)
        compose.waitUntil(5_000) { hasTag("keybar") }
        assertFalse("the grid's bar shows", hasTag("tty-keybar"))
        // The bar is right under the prompt, across the whole of home (as wide as the log).
        fun underThePrompt(tag: String) {
            val quick = compose.onNodeWithTag("prompt-quick").fetchSemanticsNode().boundsInRoot
            val bar = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val home = compose.onNodeWithTag(if (style == "tty") "tty-home" else "log").fetchSemanticsNode().boundsInRoot
            assertTrue("$tag starts at ${bar.top}, the prompt ends at ${quick.bottom}", bar.top >= quick.bottom - 1f)
            assertEquals(home.left, bar.left, 1f)
            assertEquals(home.right, bar.right, 1f)
        }
        underThePrompt("keybar")
        type(vm, "ab")
        // The GUI's keys are words and icons, pressed by touch.
        compose.onNode(hasText("ESC") and hasAnyAncestor(hasTestTag("keybar")), useUnmergedTree = true)
            .performTouchInput { click() }
        compose.runOnIdle { assertEquals("", vm.input.text) }

        compose.runOnIdle { config.set(Keys.TTY_KEYBAR, "tty") }
        waitForGrid("tty-keybar")
        underThePrompt("tty-keybar")
        type(vm, "ab")
        compose.onNodeWithTag("key-esc").performTouchInput { click() }
        compose.runOnIdle { assertEquals("", vm.input.text) }
    }

    @Test
    fun theQuickActionsAreTheGuisOrTheGrids() = quickActionsAreTheGuisOrTheGrids("tty")

    @Test
    fun theQuickActionsAreTheGuisOrTheGridsInTheGuiStyle() = quickActionsAreTheGuisOrTheGrids("gui")

    /**
     * `tty.quick-actions` in home's [style]: the GUI's bottom sheet by default, a box on the grid once
     * set. A tap runs an action in both, and `tty.menu` doesn't change them.
     */
    private fun quickActionsAreTheGuisOrTheGrids(style: String) {
        config.set(Keys.TTY_MENU, "tty")
        show(style)
        compose.onNodeWithTag("prompt-quick").performClick()
        compose.waitUntil(5_000) { hasWords("Unlocks this week") }
        assertFalse("the grid's box shows", hasTag("tty-sheet"))
        compose.onNodeWithText("Unlocks this week").performClick()
        compose.waitUntil(5_000) { !hasWords("Quick actions") }

        compose.runOnIdle { config.set(Keys.TTY_QUICK_ACTIONS, "tty") }
        compose.onNodeWithTag("prompt-quick").performClick()
        waitForGrid("tty-sheet")
        compose.onNodeWithText("Unlocks this week").performClick()
        compose.waitUntil(5_000) { !hasTag("tty-sheet") }
    }

    @Test
    fun theLinesMenuIsTheGuisOrTheGrids() = linesMenuIsTheGuisOrTheGrids("tty")

    @Test
    fun theLinesMenuIsTheGuisOrTheGridsInTheGuiStyle() = linesMenuIsTheGuisOrTheGrids("gui")

    /**
     * `tty.menu` in home's [style]: a line's long press opens the GUI's bottom sheet by default, a box on
     * the grid once set. A tap runs an action in both, and `tty.quick-actions` doesn't change them.
     */
    private fun linesMenuIsTheGuisOrTheGrids(style: String) {
        config.set(Keys.TTY_QUICK_ACTIONS, "tty")
        val id = logs.add(LogKind.OUTPUT, "menu ${System.nanoTime()}")
        show(style)
        compose.waitUntil(5_000) { hasTag("line-$id") }
        compose.onNodeWithTag("line-$id").performTouchInput { longClick() }
        compose.waitUntil(5_000) { hasAction("Copy text") }
        assertFalse("the grid's box shows", hasTag("tty-sheet"))
        tapAction("Copy text")
        compose.waitUntil(5_000) { !hasAction("Copy text") }

        compose.runOnIdle { config.set(Keys.TTY_MENU, "tty") }
        compose.onNodeWithTag("line-$id").performTouchInput { longClick() }
        waitForGrid("tty-sheet")
        compose.onNodeWithText("Copy text").performClick()
        compose.waitUntil(5_000) { !hasTag("tty-sheet") }
    }

    /** A switch of style keeps the parts the `tty.*` keys put on the grid: they hold in the gui style too. */
    @Test
    fun theGuiStyleKeepsThePartsOnTheGrid() {
        allOnTheGrid()
        config.set(Keys.KEYBAR_SHOW, "on")
        config.set(Keys.KEYBAR_AUTO, "off")
        val vm = show()
        waitForGrid("tty-keybar")
        compose.runOnIdle { config.set(Keys.HOME_STYLE, "gui") }
        compose.waitUntil(5_000) { !hasTag("tty-home") }
        assertTrue("the grid's bar is gone", hasTag("tty-keybar"))
        type(vm, "hel")
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("help") and hasTestTag("tty-suggestion")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("prompt-quick").performClick()
        waitForGrid("tty-sheet")
    }

    /**
     * The prompt's row on the grid takes the swipes as the GUI's line does: down runs
     * gesture.swipe-down (as on the header), up runs gesture.swipe-up, and none turns each off.
     */
    @Test
    fun thePromptsRowTakesBothSwipes() {
        val down = "grid swiped down ${System.nanoTime()}"
        val up = "grid swiped up ${System.nanoTime()}"
        config.set(Keys.GESTURE_SWIPE_DOWN, "echo $down")
        config.set(Keys.GESTURE_SWIPE_UP, "echo $up")
        val vm = show()
        fun count(mark: String) = logs.recent(50).count { it.text == mark }
        fun swipe(isDown: Boolean) = compose.onNodeWithTag("prompt-quick").performTouchInput {
            if (isDown) swipeDown(startY = 1f, endY = 1f + 120.dp.toPx(), durationMillis = 200)
            else swipeUp(startY = height - 1f, endY = height - 1f - 120.dp.toPx(), durationMillis = 200)
        }

        type(vm, "ab")
        swipe(isDown = true)
        compose.waitUntil(5_000) { count(down) == 1 }
        compose.runOnIdle { assertEquals("ab", vm.input.text) }
        assertEquals(0, count(up))
        swipe(isDown = false)
        compose.waitUntil(5_000) { count(up) == 1 }
        assertEquals(1, count(down))

        compose.runOnIdle { config.set(Keys.GESTURE_SWIPE_DOWN, "none") }
        compose.waitForIdle()
        swipe(isDown = true)
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count(down))
    }

    /**
     * The grid's log takes a swipe down as the GUI's does: while it can't scroll (empty, after `fresh` here) the
     * swipe runs gesture.swipe-down, and on a log long enough to scroll it scrolls instead.
     */
    @Test
    fun aSwipeDownOnALogThatCantScrollRunsTheSwipeDownGesture() {
        val mark = "grid log swiped down ${System.nanoTime()}"
        config.set(Keys.GESTURE_SWIPE_DOWN, "echo $mark")
        // An empty log, as after fresh. The rule puts the hidden lines back after.
        logs.hideScreen()
        val vm = show()
        compose.waitUntil(5_000) { vm.rowsLoaded.value && vm.rows.value.isEmpty() }
        compose.waitForIdle()
        // Wider than the 80 lines added below, so the first mark stays in view.
        fun count() = logs.recent(200).count { it.text == mark }
        fun swipe() = compose.onNodeWithTag("log").performTouchInput {
            swipeDown(startY = top + 8.dp.toPx(), endY = top + 128.dp.toPx(), durationMillis = 200)
        }

        swipe()
        compose.waitUntil(5_000) { count() == 1 }

        val token = "grid long log ${System.nanoTime()}"
        repeat(80) { logs.add(LogKind.OUTPUT, "$token $it") }
        compose.waitUntil(5_000) { vm.rows.value.size >= 80 }
        compose.waitForIdle()
        swipe()
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count())
    }

    /**
     * gesture.prompt-double-tap on the grid's prompt, as on the GUI's: none runs nothing; set to an
     * action, two taps on the empty prompt run it once and the first still focuses the prompt; one tap
     * doesn't run it, nor two with text typed.
     */
    @Test
    fun aDoubleTapOnTheEmptyPromptRunsItsAction() {
        val mark = "grid prompt double-tapped ${System.nanoTime()}"
        val vm = show()
        fun count() = logs.recent(50).count { it.text == mark }
        fun prompt() = compose.onNodeWithTag("prompt")
        fun settle() {
            compose.waitForIdle()
            Thread.sleep(500)
        }

        // None: nothing at all runs.
        val before = logs.maxId()
        prompt().performTouchInput { doubleClick() }
        settle()
        assertFalse(
            "a double tap on the prompt ran something while it was none",
            logs.recent(20).any { it.id > before && (it.kind == LogKind.COMMAND || it.kind == LogKind.ERROR) },
        )

        // An action: from a prompt without the focus, the first tap focuses it and the second runs it.
        compose.runOnIdle { config.set(Keys.GESTURE_PROMPT_DOUBLE_TAP, "echo $mark") }
        compose.waitForIdle()
        compose.runOnIdle { focusManager?.clearFocus() }
        prompt().assertIsNotFocused()
        prompt().performTouchInput { doubleClick() }
        compose.waitUntil(5_000) { count() == 1 }
        prompt().assertIsFocused()

        // One tap runs nothing.
        settle()
        prompt().performTouchInput { click() }
        settle()
        assertEquals(1, count())

        // With text typed, a double tap is the field's alone: the action doesn't run, and the text stays.
        type(vm, "ab")
        prompt().performTouchInput { doubleClick() }
        settle()
        assertEquals(1, count())
        compose.runOnIdle { assertEquals("ab", vm.input.text) }
    }

    @Test
    fun shiftTabLeavesThePromptInTheGui() = shiftTabLeavesThePrompt("gui")

    @Test
    fun shiftTabLeavesThePromptOnTheGrid() = shiftTabLeavesThePrompt("tty")

    /** Tab completes, and Shift+Tab moves the focus to what is before the prompt. Tab from there comes back. */
    @OptIn(ExperimentalTestApi::class)
    private fun shiftTabLeavesThePrompt(style: String) = withKeyboardFocus {
        val vm = show(style)
        focusByKeys()
        val prompt = compose.onNodeWithTag("prompt", useUnmergedTree = true)
        fun focused() = compose.onAllNodes(hasTestTag("prompt") and isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        prompt.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        compose.waitUntil(5_000) { !focused() }
        compose.runOnIdle { assertEquals("Shift+Tab typed or completed something", "", vm.input.text) }
        prompt.performKeyInput { pressKey(Key.Tab) }
        compose.waitUntil(5_000) { focused() }
    }

    @Test
    fun pageKeysScrollTheLogInTheGui() = pageKeysScrollTheLog("gui")

    @Test
    fun pageKeysScrollTheLogOnTheGrid() = pageKeysScrollTheLog("tty")

    /** Page Up and Page Down at the prompt scroll the log, and a search's results while they are in its place. */
    @OptIn(ExperimentalTestApi::class)
    private fun pageKeysScrollTheLog(style: String) = withKeyboardFocus {
        val token = "paged${System.nanoTime()}"
        val newest = (0 until 80).map { logs.add(LogKind.OUTPUT, "$token $it") }.last()
        val vm = show(style)
        focusByKeys()
        // A list keeps a line that went out of view for a while, without placing it.
        fun newestShows() = compose.onAllNodesWithTag("line-$newest").fetchSemanticsNodes().any { it.layoutInfo.isPlaced }
        fun press(key: Key) = compose.onNodeWithTag("prompt", useUnmergedTree = true).performKeyInput { pressKey(key) }
        fun upAndDown() {
            compose.waitUntil(10_000) { newestShows() }
            press(Key.PageUp)
            compose.waitUntil(5_000) { !newestShows() }
            press(Key.PageDown)
            compose.waitUntil(5_000) { newestShows() }
        }
        upAndDown()
        type(vm, "/$token")
        compose.waitUntil(10_000) { vm.search.value?.rows?.isNotEmpty() == true }
        compose.waitForIdle()
        upAndDown()
    }

    /**
     * Runs [test] with home's window out of touch mode, as a hardware keyboard's keys leave it: only then can a button have
     * the focus. The keys a test sends don't do that by themselves.
     */
    private fun withKeyboardFocus(test: () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            test()
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    /** Puts the focus in the prompt, then takes the window out of touch mode ([withKeyboardFocus]). */
    private fun focusByKeys() {
        compose.onNodeWithTag("prompt").performTouchInput { click() }
        compose.onNodeWithTag("prompt").assertIsFocused()
        val modes = checkNotNull(inputModes)
        compose.runOnUiThread { modes.requestInputMode(InputMode.Keyboard) }
        compose.waitUntil(5_000) { modes.inputMode == InputMode.Keyboard }
        compose.onNodeWithTag("prompt").assertIsFocused()
    }

    /** With a hardware keyboard the prompt has the focus from the start, and keeps it when `home.style` changes, either way. */
    @Test
    fun aSwitchOfStyleKeepsAHardwareKeyboardInThePrompt() {
        val vm = vms.terminal(app)
        config.set(Keys.HOME_STYLE, "gui")
        compose.setContent {
            val keys = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current)
                .apply { keyboard = android.content.res.Configuration.KEYBOARD_QWERTY }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalConfiguration provides keys) {
                KolahalTheme { Box(Modifier.size(360.dp, 700.dp)) { TerminalScreen(vm) } }
            }
        }
        fun focused() = compose.onAllNodes(hasTestTag("prompt") and androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(5_000) { focused() }
        for (style in listOf("tty", "gui")) {
            compose.runOnIdle { config.set(Keys.HOME_STYLE, style) }
            compose.waitUntil(5_000) { hasTag("tty-home") == (style == "tty") }
            compose.waitUntil(5_000) { focused() }
        }
    }

    /**
     * Rounded screen corners at the bottom: where they cut the prompt's row, the cells they would cut
     * at its ends stay empty, so the `$` and the text move in by whole cells and the field under them
     * with them. The targets still reach the row's ends. A row above the corners keeps its place.
     */
    @Test
    fun theBottomCornersMoveThePromptsEndsIn() {
        config.set(Keys.HOME_STYLE, "tty")
        val vm = vms.terminal(app)
        var corners by mutableStateOf<BottomCorners?>(BottomCorners.NONE)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalBottomCorners provides corners) {
                    Box(
                        Modifier
                            .size(360.dp, 700.dp)
                            .consumeWindowInsets(WindowInsets.safeDrawing)
                    ) {
                        TerminalScreen(vm)
                    }
                }
            }
        }
        compose.waitUntil(5_000) { hasTag("tty-home") }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val field = bounds("prompt")
        val quick = bounds("prompt-quick")
        val toggle = bounds("keybar-toggle")
        assertTrue("the text starts at ${field.left}", field.left < 150f)
        // Corners of 100 px centered 150 px in from each side, near the window's top: every row lower
        // than 101 px is past their circles, so they hide 150 px at each end of the row.
        val widthPx = with(compose.density) { 360.dp.roundToPx() }
        compose.runOnIdle { corners = BottomCorners(ScreenCorner(100, 150, 1), ScreenCorner(100, widthPx - 150, 1)) }
        compose.waitForIdle()
        val moved = bounds("prompt")
        // The `$` stands past the 150 px, and the text after it.
        assertTrue("the text starts at ${moved.left}", moved.left > 150f)
        // The buttons stand before the right corner's 150 px, and the text before them.
        assertTrue("the text ends at ${moved.right}", moved.right < widthPx - 150f)
        assertEquals(quick.left, bounds("prompt-quick").left, 1f)
        assertEquals(toggle.right, bounds("keybar-toggle").right, 1f)
        // Typing still goes into the field.
        type(vm, "ab")
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performTextInput("c")
        compose.runOnIdle { assertEquals("abc", vm.input.text) }
        // The same corners far under the row: it keeps its place.
        type(vm, "")
        compose.runOnIdle {
            corners = BottomCorners(ScreenCorner(100, 150, 100_000), ScreenCorner(100, widthPx - 150, 100_000))
        }
        compose.waitForIdle()
        assertEquals(field.left, bounds("prompt").left, 1f)
    }

    /**
     * While home turns to or from the widgets page, the log's page slides. The corners belong to the
     * screen, so the cells left empty at the row's ends stay those of the page at rest, and the row
     * moves with the page ([LocalHomePage]).
     */
    @Test
    fun thePromptsEndsMoveWithTheirPage() {
        config.set(Keys.HOME_STYLE, "tty")
        val vm = vms.terminal(app)
        val widthPx = with(compose.density) { 360.dp.roundToPx() }
        // Corners that hide 150 px at each end of every row, as in the test above.
        val corners = BottomCorners(ScreenCorner(100, 150, 1), ScreenCorner(100, widthPx - 150, 1))
        val page = HomePage()
        var shift by mutableIntStateOf(0)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalBottomCorners provides corners, LocalHomePage provides page) {
                    Box(
                        Modifier
                            .size(360.dp, 700.dp)
                            .consumeWindowInsets(WindowInsets.safeDrawing)
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .offset { IntOffset(shift, 0) }
                                .onPlaced { page.coordinates = it },
                        ) {
                            TerminalScreen(vm)
                        }
                    }
                }
            }
        }
        compose.waitUntil(5_000) { hasTag("tty-home") }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
        val field = bounds("prompt")
        assertTrue("the text starts at $field", field > 150f)
        // Halfway through a turn either way: the text moves with the page, by as much as it does.
        for (s in listOf(widthPx / 2, -widthPx / 2)) {
            compose.runOnIdle { shift = s }
            compose.waitForIdle()
            assertEquals(field + s, bounds("prompt"), 1f)
        }
    }

    private companion object {
        /** The parts that can be the GUI's or the grid's, in either style. */
        val PARTS = listOf(
            Keys.TTY_SUGGESTIONS,
            Keys.TTY_SELECTOR,
            Keys.TTY_KEYBAR,
            Keys.TTY_QUICK_ACTIONS,
            Keys.TTY_MENU,
        )
    }
}
