// LAST_UPDATED: [2026-12-25 Fri 01:12]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.UsageLine
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.widgets.ShaderUses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What completes `shader …` ([ShaderCommands.completions]). */
class ShaderCompletionTest {
    private fun of(vararg parts: String, shared: List<String> = emptyList()) =
        ShaderCommands.completions(listOf("shader") + parts, shared, installed = ShaderBox.NAMES)

    @Test
    fun theFirstWordIsASubcommandOrAShader() {
        val words = of("")
        assertTrue(words.toString(), words.containsAll(listOf("ls", "use", "off", "get", "save", "rm") + ShaderBox.NAMES))
    }

    /** `get` completes what the sources have, `use` what is on the phone. */
    @Test
    fun theSecondWordIsTheSubcommandsShader() {
        assertEquals(listOf("glow", "owner/shaders/glow"), of("get", "", shared = listOf("glow", "owner/shaders/glow")))
        assertTrue(of("get", "").isEmpty())
        assertTrue(of("use", "").containsAll(ShaderBox.NAMES))
        assertTrue(of("off", "").isEmpty())
        // save offers the templates too, which make a shader of the user's; the others don't.
        assertTrue(of("save", "").containsAll(ShaderBox.NAMES + ShaderCatalog.TEMPLATES))
        assertTrue(of("use", "").none { it in ShaderCatalog.TEMPLATES })
    }

    /** `get` and `rm` take several: each word completes to one that isn't typed yet. */
    @Test
    fun severalToGetOrRemove() {
        assertEquals(listOf("snow"), of("get", "glow", "", shared = listOf("glow", "snow")))
        assertTrue(of("get", "glow", "", shared = listOf("glow")).isEmpty())
        for (word in listOf("rm", "delete")) {
            assertEquals(ShaderBox.NAMES, of(word, ""))
            assertEquals(ShaderBox.NAMES - setOf("rain", "pond"), of(word, "rain", "pond", ""))
        }
        // The others take one name.
        assertTrue(of("use", "rain", "").isEmpty())
    }

    /** What uninstalling says: which, that the one over home is off, and what else no longer shows one. */
    @Test
    fun whatUninstallingSays() {
        assertEquals("Uninstalled rain", ShaderCommands.uninstalled(listOf("rain"), null, emptyMap()))
        assertEquals(
            "Uninstalled rain, pond\nrain was in use, so the shader is off\nThe live wallpaper no longer shows pond\nYour widgets no longer show rain",
            ShaderCommands.uninstalled(
                listOf("rain", "pond"), "rain",
                mapOf(
                    "rain" to setOf(ShaderUses.Use.HOME, ShaderUses.Use.PAGE), "pond" to setOf(ShaderUses.Use.WALLPAPER),
                    "hearts" to setOf(ShaderUses.Use.WORDS),
                ),
            ),
        )
        // Many are counted.
        assertEquals("Uninstalled 62 shaders", ShaderCommands.uninstalled(ShaderBox.NAMES, null, emptyMap()))
    }

    /** `set` completes a shader's parameters, then what one can be. */
    @Test
    fun setCompletesParametersAndValues() {
        val params = listOf("amount 0.0..2.0 = 1.0", "shape round|star = star").mapNotNull(ShaderParam::read)
        fun of(vararg words: String) =
            ShaderCommands.completions(listOf("shader") + words, params = { if (it == "snow") params else emptyList() }, installed = ShaderBox.NAMES)
        assertTrue(of("set", "").containsAll(ShaderBox.NAMES))
        assertEquals(listOf("amount", "shape"), of("set", "snow", ""))
        assertEquals(listOf("amount", "shape"), of("reset", "snow", ""))
        // `reset` takes several parameters, and `check` several shaders: those typed already aren't offered again.
        assertEquals(listOf("shape"), of("reset", "snow", "amount", ""))
        assertEquals(ShaderBox.NAMES.toSet() - "snow", of("check", "snow", "").toSet())
        assertEquals(listOf("0", "1", "2"), of("set", "snow", "amount", ""))
        assertEquals(listOf("round", "star"), of("set", "snow", "shape", ""))
        assertTrue(of("reset", "snow", "amount", "shape", "").isEmpty())
        assertTrue(of("set", "other", "").isEmpty())
        assertTrue(of("use", "snow", "").isEmpty())
        val follow = ShaderCommands.completions(listOf("shader", "follow", "snow", "amount", ""), values = { listOf("battery") }, params = { params })
        assertEquals(listOf("battery", "off"), follow)
    }

    /** `play` offers only the one-off shaders it is given, as it plays no other; `use` still offers every shader. */
    @Test
    fun playOffersOnlyTheOneOffs() {
        fun of(vararg words: String) = ShaderCommands.completions(listOf("shader") + words, once = { listOf("hearts", "comet") }, installed = ShaderBox.NAMES)
        assertEquals(listOf("hearts", "comet"), of("play", ""))
        assertTrue(ShaderCommands.completions(listOf("shader", "play", "")).isEmpty())
        assertTrue(of("use", "").containsAll(ShaderBox.NAMES))
        assertTrue("play" in of(""))
    }

    /** `edit` takes a shader's name: it completes the shaders there are, and not the templates. */
    @Test
    fun editCompletesTheShaders() {
        assertTrue("edit" in of(""))
        assertTrue("edit" in ShaderCommands.TAKE_NAME)
        assertTrue(of("edit", "").containsAll(ShaderBox.NAMES))
        assertTrue(of("edit", "").none { it in ShaderCatalog.TEMPLATES })
        assertTrue(of("edit", "crt", "").isEmpty())
        // No shader can be called edit: `shader edit` is always the subcommand.
        assertTrue("edit" in ShaderCatalog.WORDS)
    }

    /**
     * `shader` takes the words `plugin` and `feed` take: `ls` (or `list`), `rm` (or `remove`, `delete`), `save`, and
     * `get --update`. The old words are no subcommands and are not in the usage line; the live wallpaper is `wallpaper shader`.
     */
    @Test
    fun theOldWordsAreGone() {
        val old = listOf("copy", "update", "wallpaper")
        val first = of("")
        for (word in old) {
            assertFalse(word, word in ShaderCommands.SUBCOMMANDS)
            assertFalse(word, word in ShaderCommands.TAKE_NAME)
            assertFalse(word, word in first)
            assertTrue(word, of(word, "").isEmpty())
        }
        assertTrue(listOf("rm", "remove", "delete", "save").all { it in ShaderCommands.TAKE_NAME })
        // The other spellings run, and complete what follows them, but aren't offered themselves.
        for (word in listOf("list", "remove", "delete")) assertFalse(word, word in first)
        assertEquals(of("rm", ""), of("remove", ""))
        assertTrue(of("list", "").isEmpty())
        assertTrue(listOf("ls", "rm", "delete", "save").all { it in ShaderCatalog.WORDS })
        val usage = CommandCatalog.COMMAND_USAGES.getValue("shader")
        val words = UsageLine.choices(UsageLine.tokens(usage)[1]).mapNotNull { it.word }
        assertTrue(words.toString(), words.containsAll(listOf("ls", "get", "save", "rm")))
        assertTrue(words.toString(), words.none { it in old })
        val uses = CommandCatalog.COMMANDS.first { it.name == "shader" }.uses.map { it.first }
        assertTrue(uses.toString(), "shader get --update" in uses)
        assertTrue(uses.toString(), uses.none { use -> old.any { use.startsWith("shader $it") } })
    }

    /** A word the command reads can't be a shader's name, or that shader couldn't be named. */
    @Test
    fun everySubcommandIsAWordNoShaderHas() {
        assertEquals(emptyList<String>(), ShaderCommands.SUBCOMMANDS - ShaderCatalog.WORDS.toSet())
    }
}
