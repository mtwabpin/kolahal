// LAST_UPDATED: [2026-12-24 Thu 14:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's New lines by app: the chips over the prompt after time away, in both home styles, and home without them while it is off. */
@RunWith(AndroidJUnit4::class)
class NewLinesChipsTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val logs = LogRepository.get(app)
    private val config = Config.get(app)
    private val token = "nlc${System.nanoTime()}"
    private var seenUpTo = Long.MAX_VALUE

    @Before
    fun setUp() {
        seenUpTo = logs.seenUpTo
        logs.filter = null
        // No tip on return: it would land among the lines.
        config.set(Keys.LOG_TIPS, "off")
    }

    @After
    fun tearDown() {
        logs.filter = null
        logs.seenUpTo = seenUpTo
        // The return started contacts' reloads; as a process with no home started has them.
        com.mtwabpin.kolahal.contacts.ContactsRepository.get(app).setActive(false)
    }

    /** Home in [style], left and come back to after two lines of Alpha and one of Beta. */
    private fun comeBack(style: String, on: Boolean): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        if (on) {
            config.set(Keys.LAB_ON, "on")
            config.set(Lab.Feature.NEW_LINES.switch!!.key, "on")
        }
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) { TerminalScreen(vm) }
            }
        }
        val seen = logs.add(LogKind.OUTPUT, "$token seen")
        compose.waitUntil(5_000) { vm.entries.value.any { it.id == seen } }
        assertFalse("no chips before home was left", exists(NEW_LINES_TAG))
        compose.runOnUiThread {
            vm.onPause()
            vm.onStarted(false)
        }
        logs.add(LogKind.SCRIPT, "$token a1", "Alpha")
        logs.add(LogKind.SCRIPT, "$token b1", "Beta")
        val last = logs.add(LogKind.SCRIPT, "$token a2", "Alpha")
        compose.runOnUiThread {
            vm.onStarted(true)
            vm.onResume()
        }
        compose.waitUntil(5_000) { vm.rows.value.any { it is LogRow.Entry && it.entry.id == last && it.unread } }
        return vm
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun chip(place: Int) = compose.onNodeWithTag("$NEW_LINES_TAG-$place")

    /** What a screen reader says for the chip at [place], in either style. */
    private fun spoken(place: Int): String {
        val node = chip(place).fetchSemanticsNode().config
        return node.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
            ?: node[SemanticsProperties.Text].joinToString("") { it.text }
    }

    private fun texts(vm: TerminalViewModel) =
        vm.rows.value.mapNotNull { (it as? LogRow.Entry)?.entry?.text }.filter { token in it }.map { it.substringAfter(' ') }

    private fun type(vm: TerminalViewModel, text: String) =
        compose.runOnIdle { vm.onInputChange(TextFieldValue(text, TextRange(text.length))) }

    private fun aChipShowsItsLines(style: String) {
        val vm = comeBack(style, on = true)
        compose.waitUntil(5_000) { exists("$NEW_LINES_TAG-1") }
        // The one with the newest line first.
        assertEquals("Alpha, 2 new", spoken(0))
        assertEquals("Beta, 1 new", spoken(1))
        // A Material chip is drawn lower than what it takes a touch on: the row has that height.
        compose.onNodeWithTag(NEW_LINES_TAG).assertHeightIsAtLeast(48.dp)
        chip(0).assertIsNotSelected()

        chip(1).performClick()
        compose.waitUntil(5_000) { texts(vm) == listOf("b1") }
        chip(1).assertIsSelected()
        chip(0).assertIsNotSelected()

        // Another chip switches, and the same one again shows every line.
        chip(0).performClick()
        compose.waitUntil(5_000) { texts(vm) == listOf("a1", "a2") }
        chip(0).assertIsSelected().performClick()
        compose.waitUntil(5_000) { texts(vm) == listOf("seen", "a1", "b1", "a2") }
        assertNull(vm.filter.value)
        chip(0).assertIsNotSelected()

        // Out of the way while something is typed.
        type(vm, "x")
        compose.waitUntil(5_000) { !exists(NEW_LINES_TAG) }
        type(vm, "")
        compose.waitUntil(5_000) { exists(NEW_LINES_TAG) }

        // They go with the next command.
        logs.add(LogKind.COMMAND, "$token command")
        compose.waitUntil(5_000) { !exists(NEW_LINES_TAG) }
    }

    @Test
    fun aChipShowsItsLinesInTheGuiStyle() = aChipShowsItsLines("gui")

    @Test
    fun aChipShowsItsLinesInTheTtyStyle() = aChipShowsItsLines("tty")

    /** The new lines are there and marked as before, and nothing is over the prompt. */
    private fun withTheSwitchOffNothingShows(style: String) {
        val vm = comeBack(style, on = false)
        compose.waitForIdle()
        assertFalse(exists(NEW_LINES_TAG))
        assertTrue(vm.rows.value.any { it is LogRow.Unread })
        // The switch alone does nothing either: Lab is off.
        compose.runOnIdle { config.set(Lab.Feature.NEW_LINES.switch!!.key, "on") }
        compose.waitForIdle()
        assertFalse(exists(NEW_LINES_TAG))
        assertNull(vm.filter.value)
    }

    @Test
    fun withTheSwitchOffNothingShowsInTheGuiStyle() = withTheSwitchOffNothingShows("gui")

    @Test
    fun withTheSwitchOffNothingShowsInTheTtyStyle() = withTheSwitchOffNothingShows("tty")
}
