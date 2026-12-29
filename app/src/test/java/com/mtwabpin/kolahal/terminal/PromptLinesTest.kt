// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.terminal.commands.FeedCommands
import com.mtwabpin.kolahal.terminal.commands.ScriptCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lines typed at the prompt that are treated specially: secret values, log searches, new names. */
class PromptLinesTest {
    /** With a plugin `weather` that has the secret OWM_KEY, and `plain` that has none. */
    private fun carriesSecret(line: String) = ScriptCommands.carriesSecret(line) { plugin ->
        when (plugin) {
            "weather" -> listOf("OWM_KEY")
            "plain" -> emptyList()
            else -> null
        }
    }

    @Test
    fun aLineWithASecretValueIsNotLogged() {
        assertTrue(carriesSecret("script secret weather OWM_KEY abc123"))
        assertTrue(carriesSecret("  Scripts   SECRETS weather OWM_KEY abc123 "))
        assertTrue(carriesSecret("script secret weather OWM_KEY \"two words\""))
        // Any kind of space separates words, as when the command runs.
        assertTrue(carriesSecret("script secret weather OWM_KEY abc123"))
        assertTrue(carriesSecret("script secret w K v | grep x"))
        // `plugin` is the command; `script` is its other name, and both carry the value alike.
        assertTrue(carriesSecret("plugin secret weather OWM_KEY abc123"))
        assertTrue(carriesSecret("Plugins secrets weather OWM_KEY abc123"))
        assertFalse(carriesSecret("plugin secret weather OWM_KEY --clear"))
        // `set` is for options, but a secret's name after it says what the next word is.
        assertTrue(carriesSecret("plugin set weather owm_key abc123"))
        assertFalse(carriesSecret("plugin set weather units metric"))
        assertFalse(carriesSecret("plugin set weather OWM_KEY"))
    }

    /** A value where a name goes: with '=', without the secret's name, or without the plugin's. */
    @Test
    fun aLineThatMayHoldASecretValueIsNotLogged() {
        for (line in listOf(
            "plugin secret weather OWM_KEY=abc123",
            "plugin secret weather abc123",
            "plugin secret weather abc123 --clear",
            "plugin secret plain abc123",
            "plugin secret abc123",
            "plugin secret wether OWM_KEY",
            "plugin secret weather OWM_KEY --clear abc123",
        )) assertTrue(line, carriesSecret(line))
        for (line in listOf("plugin secret", "plugin secret plain", "plugin ls abc123")) assertFalse(line, carriesSecret(line))
    }

    /** A feed's address with a name and password: the line stays out of the log, whichever command takes it. */
    @Test
    fun aLineWithAFeedsLoginIsNotLogged() {
        assertTrue(FeedCommands.carriesLogin("feed add https://me:secret@example.com/feed"))
        assertTrue(FeedCommands.carriesLogin(" Feeds  Add me@mail.com:secret@example.com/feed 2h | grep x"))
        assertTrue(FeedCommands.carriesLogin("feed url 3 \"https://me:secret@example.com/feed\""))
        assertTrue(FeedCommands.carriesLogin("rss https://me:secret@example.com/feed"))
        for (logged in listOf(
            "feed add https://example.com/feed", "feed add https://example.com/@me", "feed", "feeds", "feed add", "rss",
            "feed read 3", "feed tag 3 me@home", "echo feed add https://me:secret@example.com/feed", "",
        )) assertFalse(logged, FeedCommands.carriesLogin(logged))
    }

    @Test
    fun linesWithoutAValueAreLogged() {
        assertFalse(carriesSecret("script secret weather OWM_KEY"))
        assertFalse(carriesSecret("script secret weather OWM_KEY --clear"))
        assertFalse(carriesSecret("script secret weather"))
        assertFalse(carriesSecret("script run weather a b c"))
        assertFalse(carriesSecret("echo script secret w K v"))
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

    /**
     * A plugin may have an installed app's name: typed alone, the name opens the app, with words it
     * runs the plugin; the line that installs it says so.
     */
    @Test
    fun aPluginWithAnAppsNameOpensTheAppAlone() {
        val reserved = CommandCatalog.RESERVED_NAMES
        val apps = mapOf("gemini" to "Gemini", "googlepay" to "Google Pay")
        assertNull(ScriptNames.invalid("gemini", reserved) { false })
        assertEquals("Gemini", ScriptNames.opensApp("gemini", "", apps))
        assertEquals("Google Pay", ScriptNames.opensApp("google-pay", " ", apps))
        assertNull(ScriptNames.opensApp("gemini", "what is a lunar eclipse", apps))
        assertNull(ScriptNames.opensApp("gemini-tools", "", apps))
        assertEquals(
            "'gemini' alone opens the app Gemini\nWith words, or as 'plugin run gemini', it runs the plugin",
            ScriptNames.sharedWithApp("gemini", "Gemini"),
        )
    }
}
