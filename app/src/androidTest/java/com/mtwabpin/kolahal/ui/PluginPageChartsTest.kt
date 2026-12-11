// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.widgets.CHART_PLOT_TAG
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a chart draws on a plugin's page that it doesn't on the widgets page: a finger on its plot
 * picks a point and the card's head says it, running nothing; a screen reader steps through the
 * points. The page is opened as a person opens it, with `gui <plugin>`.
 */
@RunWith(AndroidJUnit4::class)
class PluginPageChartsTest {
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val pagesClosed = PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scripts = ScriptRepository.get(context)
    private val made = mutableListOf<Long>()

    /**
     * A page with a week of screen time as bars, a name and words for each day. A tap on the card
     * would run the plugin with "tapped", which the subtitle then says.
     */
    private val week = """
        -- @command
        -- @page
        local said = "none"
        if event and event.name == "page" then said = args[1] or "" end
        page.show{
          title = "Week",
          subtitle = said,
          cards = {
            { kind = "chart", size = "4x2", style = "bars", tap = { args = "tapped" },
              points = { 192, 245, 131, 312, 208, 96, 221 }, min = 0,
              value = "3h 41m", label = "Today",
              labels = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" },
              texts = { "3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m" } },
          },
        }
    """.trimIndent()

    @Before
    fun setUp() = notFirstStart(context)

    @After
    fun tearDown() = made.forEach {
        ScriptScheduler.cancel(context, it)
        scripts.delete(it)
    }

    /** A plugin of [name], deleted after the test. One a killed run left behind goes first. */
    private fun script(name: String, code: String): Script {
        scripts.byName(name)?.let { scripts.delete(it.id) }
        return scripts.create(name, ScriptLang.LUA, code).also { made += it.id }
    }

    /** Home, as Android shows it, with its view model, for [block]. */
    private fun home(block: (TerminalViewModel) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            block(vm)
        }

    private fun subtitle(vm: TerminalViewModel): String? {
        var s: String? = null
        instrumentation.runOnMainSync { s = vm.pluginPage.value?.page?.subtitle }
        return s
    }

    /** Whether a text on the page shows [text]. */
    private fun shows(text: String) =
        compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** `gui <name>` with the plugin [name], waiting for its chart's plot. */
    private fun openWeek(vm: TerminalViewModel, name: String) {
        vm.runCommand("gui $name")
        resumed(PagesActivity::class.java)
        waitUntil("the run fills the page", 30_000) { subtitle(vm) == "none" }
        waitUntil("the plot shows") { compose.onAllNodesWithTag(CHART_PLOT_TAG).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * While a finger is on the plot, the head says the point under it, its words where the value was
     * and its name where the label was; letting go gives the chart's own back. The touch runs nothing,
     * though the card has a tap.
     */
    @Test
    fun aFingerOnAChartSaysThePointAndRunsNothing() {
        script("ppweek", week)
        home { vm ->
            openWeek(vm, "ppweek")
            // The middle of seven bars is the fourth: Thursday's.
            compose.onNodeWithTag(CHART_PLOT_TAG).performTouchInput { down(center) }
            waitUntil("the head says the point picked") { shows("5h 12m") && shows("Thu") }
            assertFalse("the value gives way", shows("3h 41m"))
            compose.onNodeWithTag(CHART_PLOT_TAG).performTouchInput { up() }
            waitUntil("letting go gives the chart's own back") { shows("3h 41m") && shows("Today") }
            stays("a touch on the plot runs nothing") { subtitle(vm) == "none" }
        }
    }

    /** For a screen reader the plot is an adjustable item: it says the latest point, and a step picks another. */
    @Test
    fun aScreenReaderStepsThroughTheChartsPoints() {
        script("ppsteps", week)
        home { vm ->
            openWeek(vm, "ppsteps")
            fun says(state: String) = runCatching {
                compose.onNodeWithTag(CHART_PLOT_TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))
            }.isSuccess
            waitUntil("it says the latest point") { says("Sun, 3h 41m") }
            compose.onNodeWithTag(CHART_PLOT_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
            waitUntil("a step picks Wednesday") { says("Wed, 2h 11m") }
            waitUntil("and the head says it") { shows("2h 11m") && shows("Wed") }
            stays("a step runs nothing") { subtitle(vm) == "none" }
        }
    }
}
