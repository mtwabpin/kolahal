// LAST_UPDATED: [2026-12-20 Sun 19:04]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.termux.TermuxMessages
import com.mtwabpin.kolahal.termux.TermuxRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `t`, on a phone without Termux (the test emulator): off until turned on, and then it says that Termux
 * isn't installed and where to get it. While it is off, `t` is no command's name: an alias of yours called `t` runs.
 */
@RunWith(AndroidJUnit4::class)
class TermuxCommandTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val apps = AppRepository.get(context)
    private var asked = 0

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val logLines = LogLinesSince()

    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun requestTermuxPermission() {
            asked++
        }
    })

    @Before
    fun setUp() {
        assumeFalse("Termux is installed here", TermuxRunner.installed(context))
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
    }

    @After
    fun tearDown() {
        prefs.setAlias("t", null)
    }

    @Test
    fun offUntilTurnedOn() {
        val lines = commands.run("t echo hi")
        assertEquals(1, lines.size)
        assertTrue(lines.single(), lines.single().startsWith("Command not found: t echo hi"))
        assertTrue(lines.single(), "t is off until you turn it on in Settings → Commands" in lines.single())
        // help doesn't list it as one you turned off.
        assertFalse(commands.run("help").any { it.contains("Turned off:") && it.contains(" t") })
    }

    @Test
    fun withoutTermuxItSaysWhereToGetIt() {
        config.set(Keys.COMMANDS_ON, "t")
        val line = commands.lines("t echo hi").single()
        assertEquals(TermuxMessages.NOT_INSTALLED, line.text)
        // A tap opens Termux's page on F-Droid.
        assertEquals(TermuxMessages.F_DROID, line.ctx.values[LogContext.URL])
        // `t` alone says the same, and asks for no permission: there is none to ask for yet.
        assertEquals(listOf(TermuxMessages.NOT_INSTALLED), commands.run("t"))
        assertEquals(0, asked)
    }

    /** The line goes to Termux whole: its `|` and `&&` are the shell's, not Kolahal's filters and chains. */
    @Test
    fun theWholeLineIsTermuxs() {
        config.set(Keys.COMMANDS_ON, "t")
        assertEquals(listOf(TermuxMessages.NOT_INSTALLED), commands.run("t ls | grep a && echo next"))
    }

    /** While `t` is off, an alias named `t` is yours; once `t` is on, the command wins. */
    @Test
    fun anAliasNamedTWorksWhileTIsOff() {
        prefs.setAlias("t", "echo from the alias")
        assertEquals(listOf("from the alias"), commands.run("t"))
        config.set(Keys.COMMANDS_ON, "t")
        assertEquals(listOf(TermuxMessages.NOT_INSTALLED), commands.run("t"))
    }

    /** commands.off keeps its meaning: `t` in it stays off, whatever commands.on says. */
    @Test
    fun commandsOffWins() {
        config.set(Keys.COMMANDS_ON, "t")
        config.set(Keys.COMMANDS_OFF, "t")
        assertTrue(commands.run("t echo hi").single().startsWith("Command not found"))
    }
}
