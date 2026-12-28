// LAST_UPDATED: [2026-12-28 Mon 13:06]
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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The empty log's clock, in both home styles: in the middle while nothing is in the log, and gone with the next line. */
@RunWith(AndroidJUnit4::class)
class EmptyLogClockTest {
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

    private fun exists() = compose.onAllNodesWithTag(EMPTY_CLOCK_TAG).fetchSemanticsNodes().isNotEmpty()

    private fun itShowsWhileTheLogIsEmpty(style: String) {
        val config = Config.get(app)
        config.set(Keys.HOME_STYLE, style)
        config.set(Keys.CLOCK_24H, "on")
        logs.add(LogKind.OUTPUT, "a line before")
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
        compose.waitUntil(5_000) { vm.rows.value.isNotEmpty() }
        assertTrue("no clock over a log with lines", !exists())

        compose.runOnIdle { vm.clearScreen() }
        compose.waitUntil(5_000) { exists() }
        val clock = compose.onNodeWithTag(EMPTY_CLOCK_TAG).fetchSemanticsNode()
        val said = clock.config[SemanticsProperties.ContentDescription].single()
        assertTrue(said, Regex("""\d\d:\d\d, .+ \d{1,2} .+""").matches(said))
        val log = compose.onNodeWithTag("log").fetchSemanticsNode().boundsInRoot
        assertEquals("in the middle across", log.center.x, clock.boundsInRoot.center.x, 3f)
        assertEquals("in the middle down", log.center.y, clock.boundsInRoot.center.y, log.height / 20)

        logs.add(LogKind.OUTPUT, "a line after")
        compose.waitUntil(5_000) { !exists() }
    }

    @Test
    fun itShowsWhileTheLogIsEmptyInTheGuiStyle() = itShowsWhileTheLogIsEmpty("gui")

    @Test
    fun itShowsWhileTheLogIsEmptyInTheTtyStyle() = itShowsWhileTheLogIsEmpty("tty")
}
