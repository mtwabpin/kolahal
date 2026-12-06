// LAST_UPDATED: [2026-12-04 Fri 15:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A Home press while one of home's sheets or questions is open: the sheet's window holds the focus,
 * and the press still closes it and resets home, in both styles (MainActivity.onNewIntent,
 * [com.mtwabpin.kolahal.isHomePress]). A return from another app closes the sheet and keeps what was typed.
 */
@RunWith(AndroidJUnit4::class)
class HomePressSheetTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val config = Config.get(instrumentation.targetContext)

    private fun start(): Pair<ActivityScenario<MainActivity>, TerminalViewModel> {
        instrumentation.targetContext.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        lateinit var vm: TerminalViewModel
        scenario.onActivity {
            vm = ViewModelProvider(it)[TerminalViewModel::class.java]
            vm.onHomePressed()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("prompt", useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return scenario to vm
    }

    /** Delivers Home to the activity as Android does when home's task is in front already. */
    private fun pressHome(scenario: ActivityScenario<MainActivity>) = scenario.onActivity {
        instrumentation.callActivityOnNewIntent(it, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    }

    private fun quickShown(): Boolean = compose.onAllNodesWithText("Quick actions", useUnmergedTree = true)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun focused(scenario: ActivityScenario<MainActivity>): Boolean {
        var focus = true
        scenario.onActivity { focus = it.hasWindowFocus() }
        return focus
    }

    /** Types [text], opens the quick actions and waits until their window has taken the focus. */
    private fun typeAndOpenQuick(scenario: ActivityScenario<MainActivity>, vm: TerminalViewModel, text: String) {
        instrumentation.runOnMainSync { vm.onInputChange(TextFieldValue(text)) }
        instrumentation.runOnMainSync { vm.openQuick() }
        compose.waitUntil(10_000) { quickShown() }
        compose.waitUntil(10_000) { !focused(scenario) }
    }

    private fun homeClosesTheSheetAndClearsThePrompt() {
        val (scenario, vm) = start()
        scenario.use {
            typeAndOpenQuick(scenario, vm, "echo typed")
            pressHome(scenario)
            compose.waitUntil(10_000) { !quickShown() }
            compose.waitUntil(10_000) { compose.runOnIdle { vm.input.text.isEmpty() } }
        }
    }

    @Test
    fun homeClosesTheSheetAndClearsThePromptInTheGuiStyle() = homeClosesTheSheetAndClearsThePrompt()

    /** The tty style's box on the grid is a window of its own too ([com.mtwabpin.kolahal.ui.tty.TtySheet]). */
    @Test
    fun homeClosesTheSheetAndClearsThePromptOnTheGrid() {
        config.set(Keys.HOME_STYLE, "tty")
        config.set(Keys.TTY_QUICK_ACTIONS, "tty")
        homeClosesTheSheetAndClearsThePrompt()
    }

    /** A question of home's (here the notification access one) closes as its Not now would. */
    @Test
    fun homeClosesAQuestion() {
        val (scenario, vm) = start()
        scenario.use {
            instrumentation.runOnMainSync { vm.askNotificationAccess() }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("notification-access-dialog")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            compose.waitUntil(10_000) { !focused(scenario) }
            pressHome(scenario)
            compose.waitUntil(10_000) { !vm.notificationAccessAsk.value }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("notification-access-dialog")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
            }
        }
    }

    /** Home left with the sheet open, and Home pressed elsewhere: the sheet is closed on return, the text stays. */
    @Test
    fun aReturnFromAnotherAppClosesTheSheetAndKeepsWhatWasTyped() {
        val (scenario, vm) = start()
        scenario.use {
            typeAndOpenQuick(scenario, vm, "echo kept")
            scenario.moveToState(Lifecycle.State.CREATED)
            pressHome(scenario)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(10_000) { !quickShown() }
            compose.waitForIdle()
            assertEquals("echo kept", compose.runOnIdle { vm.input.text })
        }
    }
}
