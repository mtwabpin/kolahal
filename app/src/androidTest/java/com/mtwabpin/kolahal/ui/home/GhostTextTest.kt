// LAST_UPDATED: [2026-12-27 Sun 14:17]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private val target get() = InstrumentationRegistry.getInstrumentation().targetContext

/** Whether [line] is the newest one ↑ brings back: the log has been read. */
private fun newest(vm: TerminalViewModel, line: String): Boolean {
    var found = false
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        vm.historyUp()
        found = vm.input.text == line
        vm.escape()
    }
    return found
}

/** The ghost text in the prompt and the swipe right that takes it, in both of home's styles (`prompt.ghost`). */
@RunWith(AndroidJUnit4::class)
class GhostTextTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()
    private val config = Config.get(target)
    private val logs = LogRepository.get(target)
    private val word = "ghost${System.nanoTime()}"

    private fun show(style: String): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        logs.add(LogKind.COMMAND, "echo $word one")
        // A call waits for Enter.
        logs.add(LogKind.COMMAND, "call $word")
        val vm = vms.terminal(target.applicationContext as Application)
        compose.setContent {
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { TerminalScreen(vm) }
            }
        }
        compose.waitUntil(5_000) { newest(vm, "call $word") }
        return vm
    }

    private fun type(vm: TerminalViewModel, text: String) {
        compose.runOnIdle { vm.onInputChange(TextFieldValue(text, TextRange(text.length))) }
        compose.waitForIdle()
    }

    /** What the prompt's action for a screen reader says: it is there while ghost text shows. */
    private fun action(): String? = compose.onNodeWithTag("prompt").fetchSemanticsNode().config
        .getOrNull(SemanticsActions.CustomActions)?.singleOrNull()?.label

    /** Drags from the start of the field [share] of the screen's width to the right, or to the left. */
    private fun drag(share: Float) = compose.onNodeWithTag("prompt").performTouchInput {
        val by = 360.dp.toPx() * share
        val from = if (by > 0) Offset(left + 4f, centerY) else Offset(right - 4f, centerY)
        swipe(from, from + Offset(by, 0f), durationMillis = 400)
    }

    private fun printed() = logs.recent(30, afterId = lines.start).count { it.kind != LogKind.COMMAND && it.text == "$word one" }

    private fun swipes(style: String) {
        val vm = show(style)
        type(vm, "echo ${word.dropLast(3)}")
        assertEquals("Run echo $word one", action())
        // Short of a third: nothing runs, and the text stays.
        drag(0.2f)
        compose.waitForIdle()
        assertEquals("echo ${word.dropLast(3)}", vm.input.text)
        drag(0.5f)
        compose.waitUntil(5_000) { printed() == 1 }
        assertEquals("", vm.input.text)
        // For one that waits for Enter, the swipe only fills the prompt.
        type(vm, "call gho")
        assertEquals("Complete to call $word", action())
        drag(0.5f)
        compose.waitForIdle()
        assertEquals("call $word", vm.input.text)
        // Nothing left to show.
        assertEquals(null, action())
        assertEquals(1, printed())
    }

    @Test
    fun aSwipeRightRunsTheLine() = swipes("gui")

    @Test
    fun aSwipeRightRunsTheLineOnTheGrid() = swipes("tty")

    /** The GUI draws it right after what is typed, on the same line; with `prompt.ghost off` there is none. */
    @Test
    fun itGoesOnFromTheTypedText() {
        val vm = show("gui")
        type(vm, "echo")
        val ghost = compose.onNodeWithTag("prompt-ghost", useUnmergedTree = true)
        ghost.assertIsDisplayed()
        val near = ghost.fetchSemanticsNode().boundsInRoot
        type(vm, "echo gho")
        val far = ghost.fetchSemanticsNode().boundsInRoot
        assertTrue("$near $far", far.left > near.left && far.top == near.top)
        compose.runOnIdle { config.set(Keys.PROMPT_GHOST, "off") }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("prompt-ghost", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        assertEquals(null, action())
    }

    /** What a screen reader's action does is what the swipe does. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun aScreenReaderCanTakeIt() {
        val vm = show("gui")
        type(vm, "echo gho")
        compose.onNodeWithTag("prompt").performCustomAccessibilityActionWithLabel("Run echo $word one")
        compose.waitUntil(5_000) { printed() == 1 }
    }
}

/** The ghost text's swipe on home, whose pager turns the page on any other sideways swipe on the prompt. */
@RunWith(AndroidJUnit4::class)
class GhostTextPagerTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    @Test
    fun onlyTheGhostTextKeepsThePageStill() {
        target.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE).edit().putBoolean("intro_shown", true).commit()
        val config = Config.get(target)
        config.set(Keys.WIDGETS_SHOW, "on")
        val logs = LogRepository.get(target)
        val word = "ghost${System.nanoTime()}"
        logs.add(LogKind.COMMAND, "echo $word")
        fun waitForPage(shown: Boolean) = compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("widgets-page").run { if (shown) assertIsDisplayed() else assertIsNotDisplayed() } }.isSuccess
        }
        fun drag() = compose.onNodeWithTag("prompt").performTouchInput {
            swipe(Offset(left + 4f, centerY), Offset(right - 4f, centerY), durationMillis = 400)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it).apply { onHomePressed() } }
            waitForPage(shown = false)
            compose.waitUntil(10_000) { newest(vm, "echo $word") }
            scenario.onActivity { vm.onInputChange(TextFieldValue("echo gho", TextRange(8))) }
            compose.waitForIdle()
            drag()
            compose.waitUntil(5_000) { logs.recent(30, afterId = lines.start).any { it.kind != LogKind.COMMAND && it.text == word } }
            waitForPage(shown = false)
            // The prompt is empty now, so nothing shows: the same swipe turns to the page on the left.
            drag()
            waitForPage(shown = true)
        }
    }
}
