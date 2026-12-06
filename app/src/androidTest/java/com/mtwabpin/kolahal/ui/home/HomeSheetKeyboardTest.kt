// LAST_UPDATED: [2026-12-04 Fri 15:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A home sheet opened with the on-screen keyboard up waits for the keyboard to go down, then slides
 * up once ([HomeState.open]). Both moving at once made the sheet sit on the keyboard, jump to full
 * height and drop (4 December 2026). The clock is stepped a frame at a time while the keyboard
 * moves in real time, and every frame is recorded.
 */
@RunWith(AndroidJUnit4::class)
class HomeSheetKeyboardTest {
    @get:Rule
    val vms = TestViewModels()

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

    private var view: View? = null
    private var imeInsets: WindowInsets? = null
    private var density: Density? = null

    private val ime = WindowInsetsCompat.Type.ime()

    private fun show(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            view = LocalView.current
            imeInsets = WindowInsets.ime
            density = LocalDensity.current
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    TerminalScreen(vm)
                }
            }
        }
        compose.waitForIdle()
        return vm
    }

    /** The keyboard's height as home reads it, in pixels. */
    private fun keyboardHeight(): Int = compose.runOnUiThread {
        val d = density
        if (d == null) 0 else imeInsets?.getBottom(d) ?: 0
    }

    private fun keyboardShown(): Boolean = view?.let { ViewCompat.getRootWindowInsets(it)?.isVisible(ime) } == true

    /** Focuses the prompt and brings the on-screen keyboard up. Skips the test on a device that shows none. */
    private fun keyboardUp() {
        compose.onNodeWithTag("prompt", useUnmergedTree = true).performClick()
        val v = view ?: error("no view")
        compose.runOnUiThread {
            val window = (v.context as? android.app.Activity)?.window ?: return@runOnUiThread
            WindowCompat.getInsetsController(window, v).show(ime)
        }
        val up = runCatching { compose.waitUntil(10_000) { keyboardShown() && keyboardHeight() > 0 } }.isSuccess
        assumeTrue("no on-screen keyboard came up", up)
    }

    /** One frame: the keyboard's height, and the top of the sheet's title in its window (null: no sheet). */
    private data class Frame(val keyboard: Int, val sheetTop: Float?, val quickTitles: Int, val lineMenu: Boolean)

    private fun frame(): Frame {
        val titles = compose.onAllNodesWithText("Quick actions", useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val lineMenu = compose.onAllNodes(hasText("Copy text") or hasContentDescription("Copy text"), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        return Frame(keyboardHeight(), titles.firstOrNull()?.boundsInWindow?.top, titles.size, lineMenu)
    }

    /**
     * Steps the clock [n] frames, giving the keyboard a frame's real time for each, and records
     * every one. The clock stands still between steps.
     */
    private fun frames(n: Int = 120): List<Frame> = List(n) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(16)
        compose.waitForIdle()
        frame()
    }

    /**
     * The keyboard is down before the sheet shows, and the sheet moves up into its place once: from
     * the frame it is placed in (a sheet's window reports a top of 0 for a frame or two before), no
     * frame shows it lower than the one before, but for its spring settling, which stays under
     * [SETTLE]. The jank this guards against dropped it by the keyboard's height. Closed with Back,
     * it leaves the keyboard down.
     */
    private fun quickActionsWaitForTheKeyboard() {
        show()
        keyboardUp()
        compose.mainClock.autoAdvance = false
        val recorded = try {
            compose.onNodeWithTag("prompt-quick").performClick()
            frames()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        val first = recorded.indexOfFirst { it.sheetTop != null }
        assertTrue("the sheet never showed: $recorded", first >= 0)
        assertEquals("the keyboard was still up when the sheet showed: $recorded", 0, recorded[first].keyboard)
        val shown = recorded.drop(first)
        assertTrue("the sheet went away again: $recorded", shown.all { it.sheetTop != null })
        val placed = shown.dropWhile { it.sheetTop!! <= 0f }
        assertTrue("the sheet was never placed: $recorded", placed.isNotEmpty())
        val settle = with(density!!) { SETTLE.toPx() }
        for ((a, b) in placed.zipWithNext()) {
            assertTrue("the sheet dropped from ${a.sheetTop} to ${b.sheetTop}: $recorded", b.sheetTop!! <= a.sheetTop!! + settle)
        }
        val settled = shown.takeLast(10).map { it.sheetTop }.distinct()
        assertEquals("the sheet didn't settle: $recorded", 1, settled.size)

        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
        }
        Thread.sleep(1_000)
        compose.waitForIdle()
        assertFalse("the keyboard came back when the sheet closed", keyboardShown())
    }

    @Test
    fun quickActionsWaitForTheKeyboardInTheGuiStyle() = quickActionsWaitForTheKeyboard()

    /** The tty style's box on the grid ([com.mtwabpin.kolahal.ui.tty.TtySheet]) goes through the same slot. */
    @Test
    fun quickActionsWaitForTheKeyboardOnTheGrid() {
        config.set(Keys.HOME_STYLE, "tty")
        config.set(Keys.TTY_QUICK_ACTIONS, "tty")
        quickActionsWaitForTheKeyboard()
    }

    /**
     * Sheets asked for while the keyboard goes down: the last ask wins, and one sheet opens. A
     * line's long press and then `$` twice open the quick actions alone, once.
     */
    @Test
    fun theLastAskDuringTheWaitWins() {
        val id = logs.add(LogKind.OUTPUT, "sheet wait ${System.nanoTime()}")
        val vm = show()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("line-$id").fetchSemanticsNodes().isNotEmpty() }
        keyboardUp()
        val longPress = compose.onNodeWithTag("line-$id").fetchSemanticsNode().config[SemanticsActions.OnLongClick].action
        assertNotNull(longPress)
        compose.mainClock.autoAdvance = false
        val recorded = try {
            compose.runOnUiThread {
                longPress!!.invoke()
                vm.openQuick()
                vm.openQuick()
            }
            frames(60)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertTrue("the line's menu showed: $recorded", recorded.none { it.lineMenu })
        assertTrue("more than one sheet: $recorded", recorded.all { it.quickTitles <= 1 })
        val first = recorded.indexOfFirst { it.quickTitles == 1 }
        assertTrue("the quick actions never showed: $recorded", first >= 0)
        assertTrue("the sheet closed and opened again: $recorded", recorded.drop(first).all { it.quickTitles == 1 })
    }

    /**
     * The wait for the keyboard, held open by the test: closing the sheets during it, as a Home press
     * does ([HomeState.closeSheets], through [TerminalViewModel.sheetCloses]), leaves no menu when the
     * wait ends. Without the close, the menu shows. On the emulator the keyboard is down within a
     * frame, so the real wait is too short to press Home in.
     */
    @Test
    fun closingDuringTheWaitLeavesNoMenu() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var state: HomeState? = null
        compose.setContent {
            state = rememberHomeState(emptyList(), null, {}, {}, {}, keyboardDown = { gate.await() })
        }
        compose.waitForIdle()
        val home = state!!
        compose.runOnUiThread { home.open { ActionMenu("Waiting", emptyList(), null) } }
        compose.waitForIdle()
        compose.runOnUiThread { home.closeSheets() }
        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(null, compose.runOnUiThread { home.menu })

        val again = kotlinx.coroutines.CompletableDeferred<Unit>()
        compose.runOnUiThread { home.open { again.await(); ActionMenu("Shown", emptyList(), null) } }
        again.complete(Unit)
        compose.waitUntil(5_000) { compose.runOnUiThread { home.menu?.title } == "Shown" }
    }

    private companion object {
        /** How far a sheet's spring may carry it past its place before it settles: far less than a keyboard. */
        val SETTLE = 32.dp
    }
}
