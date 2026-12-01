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
            assertEquals(style, emptyList<String>(), commands.run("tty clock"))
            commands.run("tty Matrix")
            assertEquals(style, listOf("clock", "matrix"), shown.toList())
        }
    }

    @Test
    fun ttyAloneListsTheScreensATapOpensOne() {
        val lines = commands.lines("tty")
        assertEquals(TtyScreens.names, lines.map { it.text })
        for (line in lines) {
            assertEquals("tty ${line.text}", line.ctx.values[LogContext.RUN])
            assertTrue(line.text, line.ctx.values[LogContext.DESC].orEmpty().isNotBlank())
        }
        assertEquals(emptyList<String>(), shown.toList())
    }

    @Test
    fun anUnknownNameSaysWhichThereAre() {
        val lines = commands.lines("tty notes")
        assertEquals(
            listOf("No TTY screen called notes\nScreens: ${TtyScreens.names.joinToString(", ")}"),
            lines.map { it.text },
        )
        assertEquals(LogKind.ERROR, lines.single().kind)
        assertEquals(emptyList<String>(), shown.toList())
    }

    /** `screen <word>` goes on as any unknown word does (an app of its name, or not found): no screen opens, in either style. */
    @Test
    fun screenIsNoCommand() {
        for (style in listOf("gui", "tty")) {
            config.set(Keys.HOME_STYLE, style)
            val lines = commands.lines("screen qqzzx")
            assertTrue(lines.toString(), lines.none { it.text.startsWith("No TTY screen") || it.text.startsWith("Usage: screen") })
        }
        assertEquals(emptyList<String>(), shown.toList())
    }
}
