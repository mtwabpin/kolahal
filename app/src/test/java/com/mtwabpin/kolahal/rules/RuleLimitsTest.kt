// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.commands.TtyCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a rule can't run ([RuleLimits]). */
class RuleLimitsTest {
    private fun refused(line: String, vararg aliases: Pair<String, String>) = RuleLimits.refused(line, aliases.toMap())

    @Test
    fun everydayCommandsRun() {
        for (line in listOf(
            "open music && media play", "dnd on && brightness 10", "ring silent", "torch on", "lock", "theme rose-pine",
            "tts \"Your ride is here\"", "todo add buy milk", "remind 10m tea", "feed fetch", "notifs | head 5", "weather Oslo", "echo clear the table",
        )) assertNull(line, refused(line))
    }

    @Test
    fun harmIsRefusedAndNamed() {
        assertEquals("A rule can't run 'call'\nNothing that calls, texts, deletes, runs code or changes rules", refused("call mom"))
        for (line in listOf(
            "sms mom hi", "uninstall maps", "clear", "lua print(1)", "js 1", "= 2+2", "t ls", "when wifi: torch on", "alias a = b", "unalias a",
            "backup", "restart", "work off", "private lock", "todo rm 1", "notes delete 2", "todo clear", "plugin get weather", "plugins get weather",
            "plugin rm weather", "plugin secret weather KEY x", "shader get pond", "remind cancel 1", "remind past clear", "plugin data hn clear",
        )) assertNotNull(line, refused(line))
        assertTrue(refused("todo rm 1")!!.startsWith("A rule can't run 'todo rm'\n"))
        assertTrue(refused("plugin get weather")!!.startsWith("A rule can't run 'plugin get'\n"))
    }

    /** Each command of a chain, in any case, and what comes before a pipe. */
    @Test
    fun nothingHidesOne() {
        for (line in listOf("torch on && clear", "torch on&&call mom", "Clear", "clear | head 1", "Todo Rm 1")) assertNotNull(line, refused(line))
        assertNotNull("an alias", refused("bye", "bye" to "clear"))
        assertNotNull("through another", refused("a", "a" to "b x", "b" to "torch on && uninstall"))
        assertNotNull("an alias alone for all of it", refused("rule headset: torch on", "rule" to "when"))
        assertEquals("A rule can't run this\nAn alias in it leads back to itself", refused("a", "a" to "b", "b" to "a"))
        assertNull(refused("gm", "gm" to "wifi && feed fetch"))
        for (line in listOf("remind --yes rm 1", "remind --yes --yes past clear", "plugin option hn count --reset")) assertNotNull(line, refused(line))
        // Turned on, `t` is the command whatever your alias says.
        val todo = mapOf("t" to "todo")
        assertNull(RuleLimits.refused("t", todo))
        assertNotNull(RuleLimits.refused("t ls", todo, reserved = TtyCommands.ALWAYS_RESERVED + "t"))
    }

    /** As when it runs, a name isn't expanded again in what it stands for. */
    @Test
    fun anAliasMayStartWithItsOwnName() {
        assertNull(refused("weather", "weather" to "weather berlin"))
        assertNull(refused("w", "w" to "weather", "weather" to "weather berlin && torch on"))
        assertNotNull("what else it stands for counts", refused("weather", "weather" to "weather berlin && clear"))
    }

    @Test
    fun aLineNeedsACommandOnEachSide() {
        assertTrue(refused("  ")!!.startsWith("What should it run?"))
        assertTrue(refused("torch on &&")!!.startsWith("&& needs a command on each side"))
        assertTrue(refused("&& torch on")!!.startsWith("&& needs a command on each side"))
    }

    private val names = RuleLimits.Names(
        commands = setOf("torch", "maps", "wiki", "feed"),
        off = setOf("maps", "wiki"),
        offered = listOf("torch", "feed"),
        plugins = listOf("weather"),
        opensApp = { it.startsWith("maps") || it == "clock" },
    )

    private fun known(line: String, vararg aliases: Pair<String, String>) = RuleLimits.refused(line, aliases.toMap(), names)

    @Test
    fun aNameNobodyKnowsIsSaid() {
        for (line in listOf("torch on", "weather Oslo", "clock", "Weather", "torch on && clock")) assertNull(line, known(line))
        assertNull("an alias", known("light", "light" to "torch on"))
        assertEquals("Command not found: torhc\nDid you mean 'torch on'?", known("torhc on"))
        assertEquals("Command not found: torhc\nDid you mean 'torch on'?", known("feed && torhc on"))
        assertEquals("what an alias stands for", "Command not found: torhc\nDid you mean 'torch on'?", known("light", "light" to "torhc on"))
        // Turned off, its name opens an app, when there is one.
        assertNull(known("maps home"))
        assertEquals("'wiki' is turned off\nTurn it on in Settings → Commands", known("wiki cats"))
    }
}
