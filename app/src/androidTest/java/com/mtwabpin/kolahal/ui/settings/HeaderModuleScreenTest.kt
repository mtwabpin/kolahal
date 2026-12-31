// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
import com.mtwabpin.kolahal.data.ConfigKey
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.Header
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A header module's page ([HeaderModuleScreen]): each choice changes the header at once, Reset brings the
 * defaults back, and the command's field shows only once A command is chosen.
 */
@RunWith(AndroidJUnit4::class)
class HeaderModuleScreenTest {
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

    /** The header with [module] on its right side, and under it [module]'s page. */
    private fun show(module: String) {
        config.set(Keys.HEADER_LEFT, if (module == "time") "time" else "none")
        config.set(Keys.HEADER_RIGHT, if (module == "time") "none" else module)
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.headerModule.value = module
        }
        compose.setContent {
            KolahalTheme {
                val version by config.version.collectAsState()
                Column(
                    Modifier
                        .size(360.dp, 900.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    Box(Modifier.width(360.dp)) {
                        Header(
                            status = Status(batteryPct = 50, network = "wifi"),
                            unlocks = 0,
                            profiles = emptyList(),
                            todoCount = 0,
                            config = config,
                            version = version,
                            onTarget = {},
                            onProfileTap = {},
                            onSwipeDown = {},
                        )
                    }
                    HeaderModuleScreen(vm)
                }
            }
        }
    }

    /** What a screen reader hears of the header's [module]: a monitor module's words come with its figure. */
    private fun said(module: String): String = runCatching {
        compose.onNodeWithTag("header-$module").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
    }.getOrDefault("")

    /** The header's text of [module], as its node reads. */
    private fun text(module: String): String = runCatching {
        compose.onNodeWithTag("header-$module").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
    }.getOrDefault("")

    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    /** Memory: GB free shows on the header at once, and Reset brings the percent back. */
    @Test
    fun memoryShowsGbFreeThenResets() {
        show("memory")
        compose.waitUntil(5_000) { said("memory").endsWith("in use") }
        // Nothing is changed yet, so there is nothing to reset.
        compose.onNodeWithTag("module-reset").assertDoesNotExist()
        click("header.memory.shows free")
        compose.waitUntil(5_000) { said("memory").contains(" free") }
        compose.runOnIdle { assertEquals("free", config[Keys.HEADER_MEMORY_SHOWS]) }
        click("header.memory.warn never")
        click("module-reset")
        compose.waitUntil(5_000) { said("memory").endsWith("% in use") }
        compose.runOnIdle {
            assertTrue(config.isDefault(Keys.HEADER_MEMORY_SHOWS))
            assertTrue(config.isDefault(Keys.HEADER_MEMORY_WARN))
        }
    }

    /** Network speed: Down only leaves the upload out of the header. */
    @Test
    fun speedDownOnly() {
        show("speed")
        compose.waitUntil(8_000) { said("speed").startsWith("download") && said("speed").contains("upload") }
        click("header.speed.shows down")
        compose.waitUntil(5_000) { said("speed").startsWith("download") && !said("speed").contains("upload") }
    }

    /** Temperature: °F shows on the header at once. */
    @Test
    fun temperatureInFahrenheit() {
        show("temperature")
        compose.waitUntil(5_000) { said("temperature").endsWith("degrees") || said("temperature").endsWith("degree") }
        click("header.temperature.unit f")
        compose.waitUntil(5_000) { said("temperature").endsWith("Fahrenheit") }
    }

    /** The command's field shows only once A command is chosen; Default takes the command away. */
    @Test
    fun theCommandFieldShowsAfterACommand() {
        show("memory")
        compose.onNodeWithTag("field header.memory.tap").assertDoesNotExist()
        click("tap command")
        compose.onNodeWithTag("field header.memory.tap").performScrollTo().performTextInput("settings")
        compose.runOnIdle { assertEquals("settings", config[Keys.HEADER_TAPS.getValue("memory")]) }
        click("tap default")
        compose.onNodeWithTag("field header.memory.tap").assertDoesNotExist()
        compose.runOnIdle { assertEquals("", config[Keys.HEADER_TAPS.getValue("memory")]) }
    }

    /** A saved command emptied to type another keeps its field; Default still closes it. */
    @Test
    fun anEmptiedCommandKeepsItsField() {
        val tap = Keys.HEADER_TAPS.getValue("memory")
        config.set(tap, "settings")
        show("memory")
        val field = compose.onNodeWithTag("field header.memory.tap")
        field.performScrollTo().performTextClearance()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("", config[tap]) }
        field.assertExists()
        field.performTextInput("todo")
        compose.runOnIdle { assertEquals("todo", config[tap]) }
        click("tap default")
        field.assertDoesNotExist()
        compose.runOnIdle { assertEquals("", config[tap]) }
    }

    /** With Seconds on, the header's time shows seconds and ticks each second. */
    @Test
    fun theTimeTicksSeconds() {
        show("time")
        val seconds = Regex("""\d+:\d\d:\d\d""")
        compose.runOnIdle { assertTrue(text("time"), !seconds.containsMatchIn(text("time"))) }
        click("option header.time.seconds")
        compose.waitUntil(5_000) { seconds.containsMatchIn(text("time")) }
        val first = text("time")
        compose.waitUntil(5_000) { text("time") != first && seconds.containsMatchIn(text("time")) }
    }

    /** The line under [key]'s group, as it reads. */
    private fun line(key: ConfigKey<*>): String =
        compose.onNodeWithTag("line ${key.key}", useUnmergedTree = true).performScrollTo().fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    /** The line under a group says the choice in full, and follows a tap at once. */
    @Test
    fun theLineFollowsATap() {
        show("memory")
        compose.runOnIdle { assertEquals("Warning color over 90% in use", line(Keys.HEADER_MEMORY_WARN)) }
        click("header.memory.warn never")
        compose.runOnIdle { assertEquals("No warning color", line(Keys.HEADER_MEMORY_WARN)) }
        compose.waitUntil(5_000) { Regex("""Shows \d+% of memory in use""").matches(line(Keys.HEADER_MEMORY_SHOWS)) }
        click("header.memory.shows free")
        compose.waitUntil(5_000) { Regex("""Shows [\d.]+[KMGT]? free""").matches(line(Keys.HEADER_MEMORY_SHOWS)) }
        val tap = Keys.HEADER_TAPS.getValue("memory")
        compose.runOnIdle { assertEquals("A tap runs tty top", line(tap)) }
        click("tap command")
        compose.runOnIdle { assertEquals("A tap runs the command below", line(tap)) }
    }

    /** The TTY style's label field is not on the page in the GUI style, and shows once the style is TTY. */
    @Test
    fun theTtyLabelOnlyInTheTtyStyle() {
        config.set(Keys.HOME_STYLE, "gui")
        show("storage")
        compose.onNodeWithTag("option header.storage.label").assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.HOME_STYLE, "tty") }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("option header.storage.label").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field header.storage.label").performScrollTo().assertExists()
        compose.runOnIdle { config.set(Keys.HOME_STYLE, "gui") }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("option header.storage.label").fetchSemanticsNodes().isEmpty() }
    }

    /** On a 360 dp phone every button's short label on [module]'s page fits on its one line. */
    private fun labelsFit(module: String) {
        show(module)
        val keys = Keys.HEADER_MODULE_KEYS[module].orEmpty().filterIsInstance<ConfigKey.Choice>()
        val tags = keys.flatMap { k -> k.choices.map { "${k.key} $it" } } + listOf("tap default", "tap command")
        for (tag in tags) {
            compose.onNodeWithTag(tag).performScrollTo()
            val text = compose.onAllNodes(hasAnyAncestor(hasTestTag(tag)) and hasText("", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().first()
            val results = mutableListOf<TextLayoutResult>()
            text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            assertTrue("$module $tag has no text", results.isNotEmpty())
            val r = results.first()
            val width = r.getLineRight(0) - r.getLineLeft(0)
            assertFalse(
                "$module $tag: \"${r.layoutInput.text}\" doesn't fit (lines ${r.lineCount}, ${width}px in ${text.size.width}px)",
                r.lineCount > 1 || r.isLineEllipsized(0) || width > text.size.width + 0.5f,
            )
        }
    }

    /** Memory has the widest labels (Used/total, Percent, Android). */
    @Test
    fun memoryLabelsFit() = labelsFit("memory")

    @Test
    fun temperatureLabelsFit() {
        config.set(Keys.HEADER_TEMPERATURE_UNIT, "f")
        labelsFit("temperature")
    }

    @Test
    fun storageLabelsFit() = labelsFit("storage")

    @Test
    fun speedLabelsFit() = labelsFit("speed")

    @Test
    fun timeLabelsFit() = labelsFit("time")
}
