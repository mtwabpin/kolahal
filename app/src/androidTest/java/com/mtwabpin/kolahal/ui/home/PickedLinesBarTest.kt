// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Select several lines: taps pick lines, and the bar over the prompt copies, stars or deletes them together, in both home styles. */
@RunWith(AndroidJUnit4::class)
class PickedLinesBarTest {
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
    private val token = "plb${System.nanoTime()}"

    @Before
    fun setUp() {
        logs.filter = null
        config.set(Keys.LOG_TIPS, "off")
    }

    @After
    fun tearDown() = com.mtwabpin.kolahal.contacts.ContactsRepository.get(app).setActive(false)

    private fun TerminalViewModel.line(n: Int): LogEntry? = entries.value.firstOrNull { it.text == "$token $n" }

    /** Home in [style] with four lines, the switch on or off. */
    private fun home(style: String, on: Boolean = true): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        if (on) {
            config.set(Keys.LAB_ON, "on")
            config.set(Lab.Feature.PICK_LINES.switch!!.key, "on")
        }
        repeat(4) { logs.add(LogKind.OUTPUT, "$token $it") }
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
        compose.waitUntil(10_000) { vm.line(3) != null && shown("line-${vm.line(3)!!.id}") }
        return vm
    }

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Select lines in the first line's sheet, then a tap on the third. */
    private fun pickTwo(vm: TerminalViewModel) {
        val first = vm.line(0)!!
        compose.runOnIdle { vm.actionsFor(first).first { it.label == "Select lines" }.run() }
        compose.waitUntil(5_000) { shown(PICKED_TAG) }
        compose.onNodeWithTag("line-${vm.line(2)!!.id}").performClick()
        compose.waitForIdle()
        assertEquals(setOf(first.id, vm.line(2)!!.id), vm.picked.ids.value)
        compose.onNodeWithTag("line-${first.id}").assertIsSelected()
        compose.onNodeWithTag("line-${vm.line(1)!!.id}").assertIsNotSelected()
    }

    private fun starsThenDeletes(style: String) {
        val vm = home(style)
        pickTwo(vm)
        compose.onNodeWithTag("$PICKED_TAG-star").performClick()
        compose.waitUntil(5_000) { vm.line(0)!!.starred && vm.line(2)!!.starred }
        assertEquals(false, vm.line(1)!!.starred)
        compose.waitUntil(5_000) { !shown(PICKED_TAG) }

        pickTwo(vm)
        val before = listOf(vm.line(0), vm.line(2))
        compose.onNodeWithTag("$PICKED_TAG-delete").performClick()
        compose.waitUntil(5_000) { vm.line(0) == null && vm.line(2) == null }
        assertTrue(vm.line(1) != null && vm.line(3) != null)
        // One Undo for both: each back in its place, with its star.
        compose.waitUntil(5_000) { vm.undo.value?.text == "2 lines deleted" }
        compose.runOnIdle { vm.undo() }
        compose.waitUntil(5_000) { listOf(vm.line(0), vm.line(2)) == before }
    }

    @Test
    fun starsThenDeletesInTheGuiStyle() = starsThenDeletes("gui")

    @Test
    fun starsThenDeletesInTheTtyStyle() = starsThenDeletes("tty")

    @Test
    fun copyPutsThemOneUnderTheOther() {
        val vm = home("gui")
        pickTwo(vm)
        compose.onNodeWithTag("$PICKED_TAG-copy").performClick()
        var copied: String? = null
        compose.waitUntil(5_000) {
            compose.runOnUiThread { copied = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() }
            copied == "$token 0\n$token 2"
        }
        assertNull(vm.picked.ids.value)
    }

    @Test
    fun typingAndCancelEndIt() {
        val vm = home("gui")
        pickTwo(vm)
        compose.onNodeWithTag("$PICKED_TAG-cancel").performClick()
        compose.waitUntil(5_000) { !shown(PICKED_TAG) }
        pickTwo(vm)
        compose.onNodeWithTag("prompt").performTextInput("he")
        compose.waitUntil(5_000) { vm.picked.ids.value == null && !shown(PICKED_TAG) }
        assertTrue(listOf(0, 1, 2, 3).all { vm.line(it) != null })
    }

    @Test
    fun withTheSwitchOffTheSheetHasNoSelect() {
        val vm = home("gui", on = false)
        compose.runOnIdle { assertTrue(vm.actionsFor(vm.line(0)!!).none { it.label == "Select lines" }) }
    }
}
