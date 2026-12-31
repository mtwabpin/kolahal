// REVIEWED: no
package com.mtwabpin.kolahal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where your commands name a plugin, for a rename and a delete ([PluginWords]). */
class PluginWordsTest {
    private fun words(
        vararg aliases: Pair<String, String>,
        name: String = "habits",
        command: Boolean = true,
        app: String? = null,
    ) = PluginWords(name, command, aliases.toMap(), TtyCommands.ALWAYS_RESERVED + "top", opensApp = { it == app })

    private fun renamed(line: String, vararg aliases: Pair<String, String>) = words(*aliases).renamed(line, "routine")

    @Test
    fun theCommandGetsTheNewName() {
        assertEquals("routine", renamed("habits"))
        assertEquals("routine today", renamed("habits today"))
        assertEquals("torch on && routine|head 3 && routine", renamed("torch on && Habits|head 3 && habits"))
        assertEquals("  routine  today", renamed("  habits  today"))
        // Pressed for you: the closing word of an eager alias.
        assertEquals("routine RET", renamed("habits RET"))
    }

    @Test
    fun theCommandsThatTakeAPluginDoToo() {
        for (line in listOf(
            "gui habits", "gui habits week", "tty habits", "follow habits", "plugin run habits now", "script run habits", "plugins off habits",
            "plugin on tide habits", "plugin set habits goal 3", "follow habits.lua",
        )) assertEquals(line.replace("habits", "routine"), renamed(line))
    }

    @Test
    fun otherWordsStay() {
        for (line in listOf(
            "echo habits", "open habits", "note habits", "habits-old", "gui notes", "gui", "plugin", "plugin get habits", "plugin new habits", "plugin run tide habits",
            "todo add \"a && habits\"", "= habits", "when wifi: habits", "",
        )) assertEquals(line, renamed(line))
    }

    /** An alias of the plugin's name wins over it, but in what that alias itself stands for the name is the plugin's. */
    @Test
    fun anAliasOfItsNameStays() {
        val own = words("habits" to "habits today")
        assertEquals("habits", own.renamed("habits", "routine"))
        assertEquals("routine today", own.renamedIn("habits", "routine"))
        assertEquals("gui routine", own.renamed("gui habits", "routine"))
    }

    /** Where the new name by itself is something else, the line still runs the plugin. */
    @Test
    fun aNewNameThatIsTakenRunsThePlugin() {
        val aliased = words("h" to "habits", "m" to "open maps")
        assertEquals("plugin run m today", aliased.renamed("habits today", "m"))
        assertEquals("gui m", aliased.renamed("gui habits", "m"))
        assertEquals("the alias itself", "h", aliased.renamedIn("h", "h"))
        val app = words(app = "clock")
        assertEquals("plugin run clock", app.renamed("habits", "clock"))
        assertEquals("with words it is the plugin", "clock today", app.renamed("habits today", "clock"))
    }

    @Test
    fun aNameThatRunsSomethingElseStays() {
        val app = words(app = "habits")
        assertEquals("the app of that name", "habits", app.renamed("habits", "routine"))
        assertEquals("routine today", app.renamed("habits today", "routine"))
        val widget = words(command = false)
        assertEquals("no command", "habits", widget.renamed("habits", "routine"))
        assertEquals("gui routine", widget.renamed("gui habits", "routine"))
        assertEquals("a command's name", "top", words(name = "top").renamed("top", "routine"))
        assertEquals("tty top", words(name = "top").renamed("tty top", "routine"))
        assertEquals("a gesture's own word", "quick", words(name = "quick").renamed("quick", "routine", winning = setOf("quick")))
    }

    @Test
    fun aLineRunsItThroughAliases() {
        val w = words("h" to "habits today", "gm" to "wifi on && h", "habits2" to "echo habits", "weather" to "weather berlin")
        for (line in listOf("habits", "torch on && habits", "h", "H", "gm", "gm|head 2", "plugin off habits")) assertTrue(line, w.isIn(line))
        for (line in listOf("habits2", "weather", "echo h", "torch on", "plugin get habits")) assertFalse(line, w.isIn(line))
        assertTrue("its own name", words("habits" to "habits today").isIn("habits"))
        assertFalse("a circle ends", words("a" to "b", "b" to "a").isIn("a"))
        assertFalse("the app", words(app = "habits").isIn("habits"))
    }
}
