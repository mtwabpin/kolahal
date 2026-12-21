// LAST_UPDATED: [2026-12-21 Mon 15:45]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.terminal.commands.ScriptCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lines typed at the prompt that are treated specially: secret values, log searches, new names. */
class PromptLinesTest {
    @Test
    fun aLineWithASecretValueIsNotLogged() {
        assertTrue(ScriptCommands.carriesSecret("script secret weather OWM_KEY abc123"))
        assertTrue(ScriptCommands.carriesSecret("  Scripts   SECRETS weather OWM_KEY abc123 "))
        assertTrue(ScriptCommands.carriesSecret("script secret weather OWM_KEY \"two words\""))
        // Any kind of space separates words, as when the command runs.
        assertTrue(ScriptCommands.carriesSecret("script secret weather OWM_KEY abc123"))
        assertTrue(ScriptCommands.carriesSecret("script secret w K v | grep x"))
        // `plugin` is the command; `script` is its other name, and both carry the value alike.
        assertTrue(ScriptCommands.carriesSecret("plugin secret weather OWM_KEY abc123"))
        assertTrue(ScriptCommands.carriesSecret("Plugins secrets weather OWM_KEY abc123"))
        assertFalse(ScriptCommands.carriesSecret("plugin secret weather OWM_KEY --clear"))
    }

    @Test
    fun linesWithoutAValueAreLogged() {
        assertFalse(ScriptCommands.carriesSecret("script secret weather OWM_KEY"))
        assertFalse(ScriptCommands.carriesSecret("script secret weather OWM_KEY --clear"))
        assertFalse(ScriptCommands.carriesSecret("script secret weather"))
        assertFalse(ScriptCommands.carriesSecret("script run weather a b c"))
        assertFalse(ScriptCommands.carriesSecret("echo script secret w K v"))
    }

    @Test
    fun aSlashStartsALogSearch() {
        assertEquals(emptyList<String>(), searchWords("/"))
        assertEquals(listOf("battery", "low"), searchWords("/battery   low "))
        assertEquals(listOf("github.com/x"), searchWords("/github.com/x"))
        assertNull(searchWords("battery"))
        assertNull(searchWords(" /battery"))
        assertNull(searchWords(""))
    }

    @Test
    fun scriptNamesForNewAndRenamedScripts() {
        val taken = setOf("weather")
        val reserved = CommandCatalog.RESERVED_NAMES
        assertNull(ScriptNames.invalid("my-script_2", reserved) { it in taken })
        assertTrue(ScriptNames.invalid("Weather", reserved) { it in taken }.orEmpty().contains("lowercase"))
        assertTrue(
            ScriptNames.invalid("a".repeat(41), reserved) { it in taken }.orEmpty().contains("lowercase")
        )
        assertTrue(
            ScriptNames.invalid("help", reserved) { it in taken }.orEmpty().contains("built-in command")
        )
        // The other names a command answers to are taken too: a script named `text` would never run.
        assertTrue(
            ScriptNames.invalid("text", reserved) { it in taken }.orEmpty().contains("built-in command")
        )
        assertTrue(ScriptNames.invalid("weather", reserved) { it in taken }.orEmpty().contains("already"))
        // `plugin` and `plugins` are commands, and `script` and `scripts` their other names: no plugin takes one.
        for (name in listOf("plugin", "plugins", "script", "scripts")) {
            assertTrue(name, ScriptNames.invalid(name, reserved) { it in taken }.orEmpty().contains("built-in command"))
        }
    }

    /** A name refused for a new or renamed plugin gets the same words in the dialogs, `plugin new` and `plugin mv`. */
    @Test
    fun aRefusedPluginNameIsSaidOneWay() {
        val reserved = CommandCatalog.RESERVED_NAMES
        assertEquals(
            "Invalid plugin name\nUse lowercase letters, digits, - and _, up to 40",
            ScriptNames.invalid("no way", reserved) { false },
        )
        assertEquals("'help' is a built-in command\nPick another name", ScriptNames.invalid("help", reserved) { false })
        assertEquals("Plugin 'weather' already exists", ScriptNames.invalid("weather", reserved) { it == "weather" })
        assertEquals(ScriptNames.alreadyExists("weather"), ScriptNames.invalid("weather", reserved) { it == "weather" })
    }

    /** A new or renamed plugin can't take an installed app's name: typing it would run the plugin, not open the app. */
    @Test
    fun aPluginCantTakeAnAppsName() {
        val reserved = CommandCatalog.RESERVED_NAMES
        val apps = mapOf("gallery" to "Gallery", "googlepay" to "Google Pay")
        assertEquals(
            "'gallery' is the name of the app Gallery\nPick another name",
            ScriptNames.invalid("gallery", reserved, apps) { false },
        )
        assertEquals(
            "'google-pay' is the name of the app Google Pay\nPick another name",
            ScriptNames.invalid("google-pay", reserved, apps) { false },
        )
        assertNull(ScriptNames.invalid("gallery-tools", reserved, apps) { false })
        // A built-in name says so first.
        assertEquals("'help' is a built-in command\nPick another name", ScriptNames.invalid("help", reserved, mapOf("help" to "Help")) { false })
    }
}
