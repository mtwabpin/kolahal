// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.terminal.TtyNames.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What `tty` lists, and what it does with a name: Kolahal's own screens, your screen plugins, and the names that are plugins now. */
class TtyNamesTest {
    private fun plugin(name: String, header: String = "-- @uses tty", enabled: Boolean = true) =
        Script(1, name, ScriptLang.LUA, "$header\ntty.screen{}\n", 0, enabled, notify = false, lastRun = null, lastStatus = null)

    @Test
    fun itListsKolahalsOwnThenYourPlugins() {
        val scripts = listOf(
            plugin("tty-clock", "-- @title Large clock\n-- @uses tty"),
            plugin("dots", "-- @desc Dots that move\n-- @uses tty"),
            plugin("bare"),
            plugin("off-one", enabled = false),
            plugin("weather", "-- @command"),
            // Kolahal's own has the name: `plugin run top` runs this one.
            plugin("top"),
        )
        val listed = TtyNames.listed(scripts)
        assertEquals(listOf("top", "decode", "tty-clock", "dots", "bare"), listed.map { it.first })
        assertEquals("Large clock", listed.first { it.first == "tty-clock" }.second)
        assertEquals("Dots that move", listed.first { it.first == "dots" }.second)
        assertTrue(listed.all { it.second.isNotBlank() })
        assertEquals(listOf("top", "decode"), TtyNames.listed(emptyList()).map { it.first })
    }

    @Test
    fun aNameOpensAScreenOrRunsAPlugin() {
        val dots = plugin("dots")
        val scripts = listOf(dots, plugin("top"), plugin("still", enabled = false), plugin("weather", "-- @command"))
        assertEquals(Answer.Own("top"), TtyNames.answer("top", scripts))
        assertEquals(Answer.Own("decode"), TtyNames.answer("Decode", scripts))
        assertEquals(Answer.Plugin(dots), TtyNames.answer("Dots", scripts))
        assertEquals(Answer.Off("still"), TtyNames.answer("still", scripts))
        // A plugin without a screen isn't one of them.
        assertEquals(Answer.None("No TTY screen called weather\nScreens: top, decode, dots"), TtyNames.answer("weather", scripts))
    }

    /** `tty clock`, one of Kolahal's own before 1.25.0: it says what to do now, and Copy gives that command. */
    @Test
    fun theOldNamesSayTheyArePluginsNow() {
        for (name in listOf("matrix", "pipes", "sl", "clock", "boot")) {
            assertTrue(name, name in TtyNames.NOW_PLUGINS)
            assertEquals(
                Answer.None("$name is a plugin now\n'plugin get tty-$name' installs it", "plugin get tty-$name"),
                TtyNames.answer(name, emptyList()),
            )
        }
        assertEquals(
            Answer.None("clock is a plugin now\n'tty-clock' runs it", "tty-clock"),
            TtyNames.answer("clock", listOf(plugin("tty-clock"))),
        )
        assertEquals(
            Answer.None("clock is a plugin now\n'plugin on tty-clock' turns it on", "plugin on tty-clock"),
            TtyNames.answer("clock", listOf(plugin("tty-clock", enabled = false))),
        )
        // A plugin of yours with the old name is the one it runs.
        val own = plugin("clock")
        assertEquals(Answer.Plugin(own), TtyNames.answer("clock", listOf(own, plugin("tty-clock"))))
    }
}
