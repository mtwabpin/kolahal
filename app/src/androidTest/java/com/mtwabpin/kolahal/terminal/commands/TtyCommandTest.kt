// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * `tty <name>` opens a full-screen screen in either home style, `tty` alone lists them as `gui` lists
 * its own, and `screen`, the prefix before it, is no command.
 */
@RunWith(AndroidJUnit4::class)
class TtyCommandTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val logLines = LogLinesSince()
    private val shown = CopyOnWriteArrayList<String>()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun showTtyScreen(name: String) {
            shown += name
        }
    })

    @Test
    fun ttyOpensAScreenInBothStyles() {
        for (style in listOf("gui", "tty")) {
            config.set(Keys.HOME_STYLE, style)
            shown.clear()
            assertEquals(style, emptyList<String>(), commands.run("tty top"))
            commands.run("tty Decode")
            assertEquals(style, listOf("top", "decode"), shown.toList())
        }
    }

    @Test
    fun ttyAloneListsTheScreensATapOpensOne() {
        val lines = commands.lines("tty")
        // The screen plugins that are installed are named after Kolahal's own.
        assertEquals(TtyScreens.names, lines.map { it.text }.take(TtyScreens.names.size))
        for (line in lines) {
            assertEquals("tty ${line.text}", line.ctx.values[LogContext.RUN])
            assertTrue(line.text, line.ctx.values[LogContext.DESC].orEmpty().isNotBlank())
        }
        assertEquals(emptyList<String>(), shown.toList())
    }

    @Test
    fun anUnknownNameSaysWhichThereAre() {
        val lines = commands.lines("tty notes")
        val screens = "No TTY screen called notes\nScreens: ${TtyScreens.names.joinToString(", ")}"
        assertTrue(lines.single().text, lines.single().text.startsWith(screens))
        assertEquals(LogKind.ERROR, lines.single().kind)
        assertEquals(emptyList<String>(), shown.toList())
    }

    /** A screen plugin is listed by its title, and one that is off isn't: `tty` with its name turns it on by a tap. */
    @Test
    fun aScreenPluginIsAmongThem() {
        val scripts = ScriptRepository.get(context)
        val script = scripts.create("ttytest-dots", ScriptLang.LUA, "-- @title Dots\n-- @uses tty\ntty.screen{ start = function(g) end }\n")
        try {
            val line = commands.lines("tty").single { it.text == script.name }
            assertEquals("tty ${script.name}", line.ctx.values[LogContext.RUN])
            assertEquals("Dots", line.ctx.values[LogContext.DESC])
            scripts.setEnabled(script.id, false)
            assertTrue(commands.lines("tty").none { it.text == script.name })
            val off = commands.lines("tty ${script.name}").single()
            assertEquals("${script.name} is off\nTap to turn it on", off.text)
            assertEquals("plugin on ${script.name}", off.ctx.values[LogContext.RUN])
        } finally {
            scripts.delete(script.id)
        }
        assertEquals(emptyList<String>(), shown.toList())
    }
}
