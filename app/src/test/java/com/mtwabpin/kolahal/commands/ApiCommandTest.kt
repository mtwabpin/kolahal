// LAST_UPDATED: [2026-12-10 Thu 19:04]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `api [lua|js]`: the language its words ask for, and what the log says after a copy. */
class ApiCommandTest {
    @Test
    fun noWordIsLua() = assertEquals(ScriptLang.LUA, ApiCommand.lang(emptyList()))

    @Test
    fun luaAndJsPickTheLanguage() {
        assertEquals(ScriptLang.LUA, ApiCommand.lang(listOf("lua")))
        assertEquals(ScriptLang.JS, ApiCommand.lang(listOf("js")))
        assertEquals(ScriptLang.JS, ApiCommand.lang(listOf("JS")))
    }

    /** Any other word, or more than one, is a usage error (null). */
    @Test
    fun anotherWordIsNoLanguage() {
        for (args in listOf(listOf("python"), listOf("j"), listOf(""), listOf("lua", "js"), listOf("js", "x")))
            assertNull(args.toString(), ApiCommand.lang(args))
    }

    /** The command is in the catalog with its usage, in help's Scripts section, and offered (not hidden or sensitive). */
    @Test
    fun itIsACommand() {
        assertEquals("api [lua|js]", CommandCatalog.COMMANDS.single { it.name == "api" }.usage)
        assertTrue(CommandCatalog.HELP_SECTIONS.toMap().getValue("plugins").contains("api"))
        assertTrue("api" !in CommandCatalog.HIDDEN && "api" !in CommandCatalog.SENSITIVE)
        assertTrue("api" !in CommandCatalog.SYNONYMS)
    }

    /** A short line says what was copied; a long one is cut, an example's code counted in lines. */
    @Test
    fun theLogSaysWhatWasCopied() {
        assertEquals("Copied \"sun\"\nPaste it into a plugin", ApiCommand.copied("\"sun\""))
        assertEquals("Copied 3 lines\nPaste it into a plugin", ApiCommand.copied("a\nb\nc\n"))
        val long = ApiCommand.copied("\"" + "x".repeat(40) + "\"").lines().first()
        assertTrue(long, long.length <= "Copied ".length + 30 && long.endsWith("…"))
    }
}
