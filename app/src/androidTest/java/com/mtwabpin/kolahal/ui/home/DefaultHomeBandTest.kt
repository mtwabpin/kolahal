// LAST_UPDATED: [2026-12-10 Thu 22:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.SetupChecks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The band that asks to make Kolahal the home app, in both home styles: shown while Kolahal isn't
 * the home app, never in a profile (a work profile, private space or clone), where Android can't
 * make it one. [SetupChecks.canBeHomeForTest] stands in for a real profile.
 */
@RunWith(AndroidJUnit4::class)
class DefaultHomeBandTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    @After
    fun tearDown() {
        SetupChecks.canBeHomeForTest = null
    }

    /** Home in [style], with [canBeHome] read as a profile or the personal profile would, once checked. */
    private fun show(style: String, canBeHome: Boolean): TerminalViewModel {
        // The band is for a phone where Kolahal isn't the home app.
        assumeFalse(SetupChecks.isDefaultLauncher(app))
        SetupChecks.canBeHomeForTest = canBeHome
        config.set(Keys.HOME_STYLE, style)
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
        vm.refreshIsHome()
        compose.waitUntil(5_000) { !vm.isHome.value && vm.canBeHome.value == canBeHome }
        compose.waitForIdle()
        return vm
    }

    @Test
    fun theGuiBandAsksInThePersonalProfile() {
        show("gui", canBeHome = true)
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("default-home")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theGuiBandIsNotInAProfile() {
        show("gui", canBeHome = false)
        compose.onNodeWithTag("default-home").assertDoesNotExist()
    }

    @Test
    fun theTtyBandAsksInThePersonalProfile() {
        show("tty", canBeHome = true)
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("default-home")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theTtyBandIsNotInAProfile() {
        show("tty", canBeHome = false)
        compose.onNodeWithTag("default-home").assertDoesNotExist()
    }
}
