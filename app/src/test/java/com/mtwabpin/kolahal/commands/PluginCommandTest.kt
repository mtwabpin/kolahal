// LAST_UPDATED: [2026-12-11 Fri 23:53]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.terminal.commands.ScriptCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `plugin` and `plugins` are the commands; `script` and `scripts`, their names before, are their other
 * names ([CommandSpec.aka]): typed in full they run the same, but nothing offers them, and no plugin or
 * alias can take any of the four.
 */
class PluginCommandTest {
    private fun spec(name: String) = CommandCatalog.COMMANDS.single { it.name == name }

    // `page` is Lab's plugin pages' ([LabCommands]): it shows only while they are on (LabTest).
    private val subcommands = listOf(
        "ls", "lib", "install", "get", "sources", "source", "new", "edit", "run", "every", "at", "notify", "widget", "on", "off",
        "access", "allow", "deny", "pin", "unpin", "secret", "set", "triggers", "mv", "rm", "cat", "diff", "dir", "export", "import",
    )

    @Test
    fun pluginHasTheSubcommands() {
        val plugin = spec("plugin")
        assertEquals("plugin <sub> <name>", plugin.usage)
        assertEquals("Subcommands: " + subcommands.joinToString(" "), plugin.help)
        assertEquals(subcommands.joinToString(" · "), plugin.args)
        assertEquals(subcommands.toSet(), ScriptCommands.SUBCOMMANDS.toSet())
        assertTrue(plugin.uses.all { it.first.startsWith("plugin ") })
        assertTrue(plugin.sensitive)
        assertTrue(spec("plugins").sensitive)
    }

    @Test
    fun scriptAndScriptsAreTheOtherNames() {
        assertEquals(listOf("script"), spec("plugin").aka)
        assertEquals(listOf("scripts"), spec("plugins").aka)
        assertEquals("plugin", InstantRun.canonical("script"))
        assertEquals("plugin", InstantRun.canonical("Script"))
        assertEquals("plugins", InstantRun.canonical("scripts"))
        assertFalse("script" in CommandCatalog.COMMAND_NAMES)
        assertFalse("scripts" in CommandCatalog.COMMAND_NAMES)
        // Sensitive alike: a plugin can't send `script rm x` any more than `plugin rm x`.
        assertTrue(InstantRun.isSensitive("script rm weather"))
        assertTrue(InstantRun.isSensitive("plugin rm weather"))
        assertTrue(InstantRun.isSensitive("scripts"))
    }

    /** No plugin, alias or library entry can be named after the commands or their other names. */
    @Test
    fun theFourNamesAreReserved() {
        for (name in listOf("plugin", "plugins", "script", "scripts")) {
            assertTrue(name, name in CommandCatalog.RESERVED_NAMES)
            assertTrue(name, name in TtyCommands.reserved(tty = false))
            assertTrue(name, name in TtyCommands.reserved(tty = true))
        }
    }

    /** Suggestions, `help` and Settings → Commands offer `plugin` and `plugins`, never the names before. */
    @Test
    fun onlyThePluginNamesAreOffered() {
        for (tty in listOf(false, true)) {
            val offered = TtyCommands.offeredNames(tty)
            assertTrue("plugin" in offered && "plugins" in offered)
            assertFalse("script" in offered || "scripts" in offered)
        }
        assertTrue("plugin" in CommandsOff.CHOICES && "plugins" in CommandsOff.CHOICES)
        assertFalse("script" in CommandsOff.CHOICES || "scripts" in CommandsOff.CHOICES)
        assertEquals(listOf("plugins", "plugin"), CommandCatalog.HELP_SECTIONS.getValue("plugins").take(2))
        assertFalse(CommandCatalog.HELP_SECTIONS.values.flatten().any { it == "script" || it == "scripts" })
    }

    /** A command turned off under its name before stays off: `commands.off` may hold `script`. */
    @Test
    fun aNameStoredBeforeStillCounts() {
        assertEquals(setOf("plugin", "plugins"), CommandsOff.names("script,scripts"))
        assertTrue(CommandsOff.isOff("plugin", CommandsOff.names("script")))
        assertTrue(CommandsOff.isOff("script", CommandsOff.names("plugin")))
        assertEquals("plugin", CommandsOff.parse("script"))
        assertEquals("plugin", CommandsOff.toggled("script", "plugins", off = false))
    }

    /** What a person reads in the commands' texts says plugin; `JavaScript` and the like stay. */
    @Test
    fun noCommandTextSaysScript() {
        val word = Regex("(?i)\\bscripts?\\b")
        for (spec in CommandCatalog.COMMANDS) {
            val texts = listOf(spec.usage, spec.help, spec.short, spec.args) + spec.uses.flatMap { listOf(it.first, it.second) }
            for (text in texts) assertFalse("${spec.name}: $text", word.containsMatchIn(text))
        }
    }

    /**
     * CommandProcessor runs `plugin` and `script` alike, and `plugins` and `scripts` alike: each pair is
     * one branch, whatever it does (ScriptCommandsTest and GuiCommandTest run them on a device).
     */
    @Test
    fun bothNamesAreDispatched() {
        val processor = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/CommandProcessor.kt").readText()
        assertTrue(Regex("\"plugin\",\\s*\"script\"\\s*->").containsMatchIn(processor))
        assertTrue(Regex("\"plugins\",\\s*\"scripts\"\\s*->").containsMatchIn(processor))
    }
}
