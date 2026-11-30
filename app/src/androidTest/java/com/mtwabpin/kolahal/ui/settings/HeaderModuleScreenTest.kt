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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
}
