// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.withUsageAccess
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Arrange the header: its parts under Left side, Right side and Not shown, dragged or moved by a screen reader. */
@RunWith(AndroidJUnit4::class)
class HeaderPartsScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private lateinit var vm: TerminalViewModel

    private fun show() {
        compose.runOnUiThread { vm = vms.terminal(app) }
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 900.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) { HeaderPartsScreen(vm) }
            }
        }
    }

    /** The headings and the parts, as the settings have them, with the top of home above. */
    @Test
    fun theSidesShowAsTheSettingsHaveThem() {
        show()
        for (text in listOf("Left side", "Right side", "Not shown", "Time", "Battery", "Network")) {
            compose.onNodeWithText(text).assertExists()
        }
        compose.onNodeWithTag("header-preview").assertExists()
        // Today's layout on the left: the time above the date.
        val time = compose.onNodeWithTag("part-time").getUnclippedBoundsInRoot()
        val date = compose.onNodeWithTag("part-date").getUnclippedBoundsInRoot()
        assertEquals(true, time.top < date.top)
    }

    /** A screen reader moves a part to another side, or out of the header, and the settings follow. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun aScreenReaderMovesParts() {
        show()
        compose.onNodeWithTag("part-time")
            .performCustomAccessibilityActionWithLabel("Move to the right side")
        compose.onNodeWithTag("part-battery")
            .performCustomAccessibilityActionWithLabel("Don't show")
        compose.onNodeWithTag("part-network")
            .performCustomAccessibilityActionWithLabel("Move to the left side")
        compose.runOnIdle {
            assertEquals("date,network", config[Keys.HEADER_LEFT])
            assertEquals("alarm,todo,time", config[Keys.HEADER_RIGHT])
        }
        // Within a side: the date down, after the network.
        compose.onNodeWithTag("part-date").performCustomAccessibilityActionWithLabel("Move down")
        compose.runOnIdle { assertEquals("network,date", config[Keys.HEADER_LEFT]) }
    }

    /** Memory, storage, speed and temperature are listed under Not shown, and a screen reader puts one on a side. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun theMonitorPartsCanBeAdded() {
        show()
        for ((key, title) in listOf("memory" to "Memory", "storage" to "Storage", "speed" to "Network speed", "temperature" to "Temperature")) {
            compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:$key")
            compose.onNodeWithText(title, useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("part-speed").performCustomAccessibilityActionWithLabel("Move to the right side")
        compose.runOnIdle { assertEquals("alarm,todo,battery,speed", config[Keys.HEADER_RIGHT]) }
    }

    /** The words a part's row preview gives a screen reader ([RowPartPreview]), or null. */
    private fun previewWords(kind: String): String? = runCatching {
        compose.onNodeWithTag("preview-$kind", useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
    }.getOrNull()

    /** Each part's row shows the part live: the time on its row, and the memory's figure under Not shown. */
    @Test
    fun aPartsRowShowsItLive() {
        show()
        val format = SimpleDateFormat(TimeFormats.clock(config[Keys.CLOCK_24H]), Locale.getDefault())
        val before = format.format(Date())
        val words = previewWords("time")
        val after = format.format(Date())
        assertTrue("time row says $words", words == before || words == after)
        // Memory isn't in the header, and its row still shows how much is in use, once it is read.
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:memory")
        compose.waitUntil(5_000) { previewWords("memory")?.contains("%") == true }
        assertTrue(previewWords("memory")!!.startsWith("memory "))
    }

    /**
     * In the tty style the top of home and the rows show as the grid draws them: the preview draws
     * home's tty header (its semantics are cleared, so this checks that it draws), and the battery's
     * row still shows the battery's level.
     */
    @Test
    fun theTtyStyleShowsTheGridsHeader() {
        config.set(Keys.HOME_STYLE, "tty")
        show()
        compose.onNodeWithTag("header-preview").assertExists()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:battery")
        compose.waitUntil(5_000) { previewWords("battery")?.contains("%") == true }
    }

    /** Without usage access, Unlocks says what it needs, and while it isn't shown it has no handle to put it on. */
    @Test
    fun unlocksOffWithoutUsageAccess() = withUsageAccess("ignore") {
        show()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:unlocks")
        compose.onNodeWithText("Needs usage access", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Allow usage access", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("drag-unlocks", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("drag-network", useUnmergedTree = true).assertExists()
    }

    /** Without usage access, Unlocks on a side still has its handle and can be taken off. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun unlocksOnWithoutUsageAccess() = withUsageAccess("ignore") {
        config.set(Keys.HEADER_LEFT, "time,unlocks")
        show()
        compose.onNodeWithText("Needs usage access", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("drag-unlocks", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("part-unlocks").performCustomAccessibilityActionWithLabel("Don't show")
        compose.runOnIdle { assertEquals("time", config[Keys.HEADER_LEFT]) }
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:unlocks")
        compose.onNodeWithTag("drag-unlocks", useUnmergedTree = true).assertDoesNotExist()
    }

    /** With usage access, Unlocks is a part like the others. */
    @Test
    fun unlocksWithUsageAccess() = withUsageAccess("allow") {
        show()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("part:unlocks")
        compose.onNodeWithText("Today's count", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("drag-unlocks", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Needs usage access", useUnmergedTree = true).assertDoesNotExist()
    }

    /** A setting changed while the page is open shows at once, and the next move starts from it. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun aChangeMadeElsewhereIsKept() {
        show()
        compose.runOnIdle { config.set(Keys.HEADER_LEFT, "time") }
        compose.waitForIdle()
        compose.onNodeWithTag("part-battery").performCustomAccessibilityActionWithLabel("Don't show")
        compose.runOnIdle {
            assertEquals("time", config[Keys.HEADER_LEFT])
            assertEquals("alarm,todo", config[Keys.HEADER_RIGHT])
        }
    }

    /** A tap on a module's row opens its page; a tap on its handle doesn't. */
    @Test
    fun aTapOnARowOpensItsPage() {
        show()
        compose.onNodeWithTag("drag-battery", useUnmergedTree = true).performClick()
        compose.runOnIdle { assertTrue(vm.screen.value != com.mtwabpin.kolahal.terminal.Screen.HEADER_MODULE) }
        compose.onNodeWithTag("part-time").performClick()
        compose.runOnIdle {
            assertEquals(com.mtwabpin.kolahal.terminal.Screen.HEADER_MODULE, vm.screen.value)
            assertEquals("time", vm.headerModule.value)
        }
    }

    /** Dragged by its handle up past Right side, the battery ends the left side. */
    @Test
    fun aDragPastAHeadingChangesSides() {
        show()
        val heading = compose.onNodeWithText("Right side").getUnclippedBoundsInRoot()
        val battery = compose.onNodeWithTag("part-battery").getUnclippedBoundsInRoot()
        // The battery's middle past the heading row's middle (its text, with room above it): into the
        // left side's end, and no further.
        val px =
            with(compose.density) { (heading.top - 8.dp - (battery.top + battery.bottom) / 2).toPx() }
        compose.onNodeWithTag("drag-battery", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, px / 12)) }
            up()
        }
        compose.runOnIdle {
            assertEquals("time,date,battery", config[Keys.HEADER_LEFT])
            assertEquals("alarm,todo", config[Keys.HEADER_RIGHT])
        }
    }
}
