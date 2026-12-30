// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.ScreenSaver
import com.mtwabpin.kolahal.terminal.ScriptScreenRequests
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The idle screensaver (`screen.saver`): it opens over home after its quiet minutes, and the first
 * touch or key only closes it. A minute here is 300 ms. The phone always allows it: device tests run
 * with animations off, which would keep it closed (decode then shows the plain text).
 */
@RunWith(AndroidJUnit4::class)
class HomeScreensaverTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val logLines = LogLinesSince()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    private val fast = ScreenSaverTiming(
        minuteMs = 300L,
        phone = { ScreenSaver.Phone(screenOn = true, batterySaver = false, animationsOff = false) },
    )

    private val saverNode = hasContentDescription("Screensaver: Decoding log")
    private val pluginNode = hasContentDescription("Screensaver: Dots")

    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private val made = mutableListOf<Long>()

    /** The test's plugins go, with nothing left that would run them. */
    @After
    fun tearDown() {
        config.set(Keys.SCREEN_SAVER, "off")
        made.forEach {
            ScriptScheduler.cancel(app, it)
            scripts.delete(it)
        }
    }

    private fun plugin(name: String, code: String): Script =
        scripts.create(name, ScriptLang.LUA, "-- @uses tty\n$code").also { made += it.id }

    /** The result [s] had last, once a run of it has ended. */
    private fun ended(s: Script): String {
        compose.waitUntil(40_000) { scripts.byId(s.id)?.lastStatus != null }
        return scripts.byId(s.id)!!.lastStatus!!
    }

    /** The log's lines since the test began that are from [s] or name it. */
    private fun linesOf(s: Script) = logs.recent(200, afterId = logLines.start).map { it.text }.filter { s.name in it || "saver says" in it }

    /** The view home is drawn in, for putting the keyboard away ([keyboardDown]). */
    private var view: android.view.View? = null

    /**
     * Home as MainActivity shows it: the terminal, with the screens over it, the keyboard down unless
     * [keyboardUp]. In the tty style by default, where decode draws the grid.
     */
    private fun show(saver: String = "decode", keyboardUp: Boolean = false, style: String = "tty"): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        config.set(Keys.SCREEN_SAVER, saver)
        config.set(Keys.SCREEN_SAVER_AFTER, "1")
        val vm = vms.terminal(app)
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            KolahalTheme {
                CompositionLocalProvider(LocalScreenSaverTiming provides fast) {
                    Box(Modifier.fillMaxSize()) {
                        TerminalScreen(vm)
                        HomeScreenOverlay(vm)
                    }
                }
            }
        }
        // As on an idle home: the keyboard up counts as typing, so the screensaver would never come.
        if (!keyboardUp) compose.keyboardDown(view)
        return vm
    }

    /** Lets [ms] of real time go by, with frames running. */
    private fun idleFor(ms: Long) {
        val until = SystemClock.uptimeMillis() + ms
        compose.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() >= until }
    }

    @Test
    fun itOpensAfterTheQuietAndATapClosesIt() {
        val vm = show()
        compose.waitUntil(5_000) { vm.ttyScreen.value == "decode" }
        assertTrue(vm.screenSaverOn.value)
        compose.onNode(saverNode).assertExists()
        compose.onNode(saverNode).performTouchInput { click(center) }
        compose.waitUntil(5_000) { vm.ttyScreen.value == null }
        assertFalse(vm.screenSaverOn.value)
        // The tap only closed it: it reached nothing under it, and nothing was typed.
        assertEquals("", vm.input.text)
    }

    /** A key closes it too, and isn't typed into the prompt. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aKeyClosesItAndTypesNothing() {
        val vm = show()
        compose.waitUntil(5_000) { vm.ttyScreen.value == "decode" }
        compose.waitUntil(5_000) { compose.onAllNodes(saverNode and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(saverNode).performKeyInput { pressKey(Key.A) }
        compose.waitUntil(5_000) { vm.ttyScreen.value == null }
        assertEquals("", vm.input.text)
    }

    /** Not while something is typed at the prompt; once it is cleared, the quiet starts again. */
    @Test
    fun notWhileTyping() {
        val vm = show()
        compose.runOnIdle { vm.insert("echo") }
        idleFor(1_500)
        assertNull(vm.ttyScreen.value)
        compose.runOnIdle { vm.onInputChange(TextFieldValue("")) }
        compose.waitUntil(5_000) { vm.ttyScreen.value == "decode" }
    }

    /**
     * With keyboard.on-home the keyboard stays up on an idle home, so it isn't typing: the
     * screensaver comes anyway and puts the keyboard away.
     */
    @Test
    fun keyboardOnHomeStillOpensIt() {
        config.set(Keys.FOCUS_ON_HOME, "on")
        val vm = show(keyboardUp = true)
        compose.waitUntil(5_000) { vm.ttyScreen.value == "decode" }
        val v = view ?: return
        val ime = androidx.core.view.WindowInsetsCompat.Type.ime()
        compose.waitUntil(5_000) { androidx.core.view.ViewCompat.getRootWindowInsets(v)?.isVisible(ime) != true }
    }

    @Test
    fun offNeverOpens() {
        val vm = show(saver = "off")
        idleFor(1_500)
        assertNull(vm.ttyScreen.value)
        assertFalse(vm.screenSaverOn.value)
    }

    /** A plugin's screen is the screensaver: a touch closes it, though the plugin has a use for taps, and the log gets no line. */
    @Test
    fun aPluginIsTheScreensaverAndATouchClosesIt() {
        val s = plugin(
            "savertest-dots",
            """
                log("saver says hello")
                tty.screen{
                  title = "Dots",
                  start = function(g) g.put(1, 1, "dots") end,
                  tap = function() log("saver says tap") return true end,
                }
            """.trimIndent(),
        )
        val vm = show(saver = s.name)
        compose.waitUntil(40_000) { vm.ttyScreen.value?.startsWith(ScriptScreenRequests.PREFIX) == true }
        assertTrue(vm.screenSaverOn.value)
        compose.waitUntil(10_000) { compose.onAllNodes(pluginNode).fetchSemanticsNodes().isNotEmpty() }
        // Once is enough: it would come again after the test's short minute.
        config.set(Keys.SCREEN_SAVER, "off")
        compose.onNode(pluginNode).performTouchInput { click(center) }
        compose.waitUntil(10_000) { vm.ttyScreen.value == null }
        assertFalse(vm.screenSaverOn.value)
        assertEquals("", vm.input.text)
        compose.waitForIdle()
        assertTrue(ended(s).startsWith("ok"))
        assertEquals(emptyList<String>(), linesOf(s))
    }

    /** One that fails shows nothing and says nothing in the log. It isn't run again before the next touch. */
    @Test
    fun aPluginThatFailsIsRunOnce() {
        val s = plugin("savertest-bad", "error('saver says no')")
        val vm = show(saver = s.name)
        assertTrue(ended(s), ended(s).startsWith("error"))
        val first = scripts.byId(s.id)!!.lastRun
        idleFor(3_000)
        assertNull(vm.ttyScreen.value)
        assertEquals(first, scripts.byId(s.id)!!.lastRun)
        assertEquals(emptyList<String>(), linesOf(s))
        compose.runOnIdle { vm.onUserInput() }
        compose.waitUntil(40_000) { scripts.byId(s.id)!!.lastRun != first }
    }

    /** In the gui style a plugin isn't run. The setting keeps it for the tty style. */
    @Test
    fun theGuiStyleRunsNoPlugin() {
        val s = plugin("savertest-gui", "tty.screen{ title = 'Dots', start = function(g) end }")
        val vm = show(saver = s.name, style = "gui")
        idleFor(3_000)
        assertNull(vm.ttyScreen.value)
        assertNull(scripts.byId(s.id)!!.lastRun)
        assertEquals(s.name, config[Keys.SCREEN_SAVER])
    }
}
