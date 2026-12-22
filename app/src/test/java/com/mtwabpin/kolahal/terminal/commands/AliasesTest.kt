// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.terminal.commands.Aliases.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a line expands through aliases, and what an `alias …` line asks for. */
class AliasesTest {
    private val reserved = setOf("help", "echo", "open")

    private fun expand(line: String, vararg aliases: Pair<String, String>) =
        Aliases.expand(line, reserved, aliases.toMap()::get)

    @Test
    fun onlyTheFirstWordExpands() {
        assertEquals("open maps now", expand("m now", "m" to "open maps"))
        assertEquals("x m", expand("x m", "m" to "open maps"))
        assertEquals("open maps", expand("m", "m" to "open maps"))
    }

    /** Five expansions at most: the sixth alias in a chain stays as it is. */
    @Test
    fun aChainExpandsFiveTimes() {
        val chain = (0..5).map { "a$it" to "a${it + 1}" }.toTypedArray()
        assertEquals("a5 x", expand("a0 x", *chain))
        assertEquals("a6 x", expand("a1 x", *chain))
    }

    @Test
    fun aCircleStops() {
        assertEquals("a x", expand("a x", "a" to "b", "b" to "a"))
        assertEquals("a", expand("a", "a" to "a"))
    }

    /** A built-in name wins over an alias of it (one could come from an old backup), in any case. */
    @Test
    fun aBuiltInIsNeverExpanded() {
        assertEquals("help", expand("help", "help" to "echo hijacked"))
        assertEquals("Help me", expand("Help me", "Help" to "echo hijacked"))
        // An alias may lead to a built-in, which then runs as it is.
        assertEquals("echo hi", expand("e hi", "e" to "echo", "echo" to "open x"))
    }

    @Test
    fun aPipeEndsTheAliasName() {
        assertEquals("echo a b | grep a", expand("hf|grep a", "hf" to "echo a b"))
        // An alias may hold a filter of its own.
        assertEquals(
            "echo a b | head 1 | grep a",
            expand("hf | grep a", "hf" to "echo a b | head 1")
        )
    }

    @Test
    fun aliasLines() {
        assertEquals(Request.ShowAll, Aliases.parse("", reserved))
        assertEquals(Request.ShowAll, Aliases.parse("   ", reserved))
        assertEquals(Request.Show("m"), Aliases.parse("M", reserved))
        assertEquals(Request.Define("m", "open maps"), Aliases.parse("M = open maps", reserved))
        assertEquals(Request.Define("m", "open maps"), Aliases.parse("m='open maps'", reserved))
        // Quotes go only when they hold the whole expansion.
        assertEquals(
            Request.Define("m", "open \"maps\""),
            Aliases.parse("m = open \"maps\"", reserved)
        )
        assertEquals(Request.Usage, Aliases.parse("m =", reserved))
        assertEquals(Request.Usage, Aliases.parse("= open maps", reserved))
        assertEquals(Request.BuiltIn("help"), Aliases.parse("Help = echo no", reserved))
        // Only the first word before "=" is the name.
        assertEquals(
            Request.Define("m", "open maps"),
            Aliases.parse("m extra = open maps", reserved)
        )
    }

    /** `--eager` at the end of the line, or right after `alias`, marks it eager and isn't part of the expansion. */
    @Test
    fun eagerAtTheEndOrRightAfterAlias() {
        assertEquals(Request.Define("gg", "gui ", eager = true), Aliases.parse("gg = 'gui ' --eager", reserved))
        assertEquals(Request.Define("gg", "gui ", eager = true), Aliases.parse("--eager gg = 'gui '", reserved))
        assertEquals(Request.Define("rr", "restart RET", eager = true), Aliases.parse("rr = restart RET --eager", reserved))
        assertEquals(Request.Define("m", "open maps", eager = false), Aliases.parse("m = open maps", reserved))
        // In quotes, it is part of the expansion.
        assertEquals(Request.Define("x", "echo --eager"), Aliases.parse("x = 'echo --eager'", reserved))
        // Alone it names nothing.
        assertEquals(Request.Usage, Aliases.parse("--eager", reserved))
        assertEquals(Request.Usage, Aliases.parse("gg = --eager", reserved))
    }

    /** Quotes around the whole expansion keep it as written, spaces too; without them it is trimmed. */
    @Test
    fun quotesKeepSpaces() {
        assertEquals(Request.Define("gg", "gui "), Aliases.parse("gg = 'gui '", reserved))
        assertEquals(Request.Define("s", "  two  spaces  "), Aliases.parse("s = \"  two  spaces  \"", reserved))
        assertEquals(Request.Define("s", "two  spaces"), Aliases.parse("s =   two  spaces   ", reserved))
    }

    /** A closing RET presses Enter after the rest is in the prompt; RET anywhere else is text. */
    @Test
    fun typedStripsAClosingRet() {
        assertEquals("restart" to true, Aliases.typed("restart RET"))
        assertEquals("" to true, Aliases.typed("RET"))
        assertEquals("gui " to false, Aliases.typed("gui "))
        assertEquals("echo RET hi" to false, Aliases.typed("echo RET hi"))
        assertEquals("echo RETURN" to false, Aliases.typed("echo RETURN"))
        assertEquals("echoRET" to false, Aliases.typed("echoRET"))
        assertEquals("echo ret" to false, Aliases.typed("echo ret"))
    }

    /** Expanded other than by typing (the quick menu, a gesture), an eager alias runs without its closing RET. */
    @Test
    fun anEagerAliasRunsWithoutItsClosingRet() {
        val stored = mapOf("rrr" to "restart RET", "t" to "torch RET", "e" to "echo RET hi", "n" to "notes RET")
        val eager = setOf("rrr", "t", "e")
        val lookup = { name: String -> stored[name]?.let { Aliases.running(it, name in eager) } }
        assertEquals("restart", Aliases.expand("rrr", reserved, lookup).trim())
        assertEquals("torch on", Aliases.expand("t on", reserved, lookup))
        assertEquals("echo RET hi", Aliases.expand("e", reserved, lookup).trim())
        // In a normal alias RET is text.
        assertEquals("notes RET", Aliases.expand("n", reserved, lookup).trim())
    }

    /** One edit from --eager and starting with e is a misspelling; any other `--word` is part of the expansion. */
    @Test
    fun misspeltEager() {
        for (word in listOf("--eagr", "--eagre", "--EAGER", "--eagerr", "--eaget")) assertTrue(word, Aliases.misspelt(word))
        for (word in listOf("--eager", "--all", "--pager", "--ear", "--aggressive", "eagr", "-eagr")) assertFalse(word, Aliases.misspelt(word))
        assertEquals(Request.UnknownOption("--eagr"), Aliases.parse("x = ls --eagr", reserved))
        assertEquals(Request.UnknownOption("--eagre"), Aliases.parse("--eagre x = ls", reserved))
        assertEquals(Request.UnknownOption("--EAGER"), Aliases.parse("x = ls --EAGER", reserved))
        assertEquals(Request.Define("la", "ls --all"), Aliases.parse("la = ls --all", reserved))
        assertEquals(Request.Define("p", "less --pager"), Aliases.parse("p = less --pager", reserved))
        assertEquals(Request.Define("e", "echo --ear"), Aliases.parse("e = echo --ear", reserved))
        assertEquals(Request.Define("a", "echo --aggressive"), Aliases.parse("a = echo --aggressive", reserved))
        // Quoted, a misspelling is text.
        assertEquals(Request.Define("x", "ls --eagr"), Aliases.parse("x = 'ls --eagr'", reserved))
    }

    /** An alias may not lead back to itself through others; one that starts with its own name may. */
    @Test
    fun loopsAreRefused() {
        fun parse(line: String, vararg aliases: Pair<String, String>) = Aliases.parse(line, reserved, aliases.toMap()::get)
        assertEquals(Request.Loop("a", "b"), parse("a = b x", "b" to "a"))
        assertEquals(Request.Loop("a", "b"), parse("a = b", "b" to "c y", "c" to "a"))
        assertEquals(Request.Loop("a", "b"), parse("a = b|grep x", "b" to "a"))
        assertEquals(Request.Define("ls", "ls -a"), parse("ls = ls -a"))
        assertEquals(Request.Define("a", "b"), parse("a = b", "b" to "echo hi"))
        // Through a built-in the chain stops: it isn't expanded.
        assertEquals(Request.Define("a", "echo a"), parse("a = echo a", "echo" to "a"))
        assertEquals(Request.Loop("a", "b"), Aliases.define("a", "b", true, reserved, mapOf("b" to "a")::get))
    }

    /** How `alias` lists one: (eager) after an eager one, and an expansion that starts or ends with a space in quotes. */
    @Test
    fun listings() {
        assertEquals("gg = 'gui '  (eager)", Aliases.shown("gg", "gui ", true))
        assertEquals("m = open maps", Aliases.shown("m", "open maps", false))
        assertEquals("rr = restart RET  (eager)", Aliases.shown("rr", "restart RET", true))
        assertEquals("q = \" it's\"", Aliases.shown("q", " it's", false))
        assertEquals("open maps", Aliases.quotedIfSpaced("open maps"))
        assertEquals("' x'", Aliases.quotedIfSpaced(" x"))
    }

    private fun commands(line: String, vararg aliases: Pair<String, String>) =
        Aliases.commands(line, reserved, aliases.toMap()::get)

    /** An alias may stand for several commands, and each of them expands. */
    @Test
    fun anAliasStandsForSeveralCommands() {
        assertEquals(listOf("wifi on", "weather now"), commands("m now", "m" to "wifi on && weather"))
        assertEquals(listOf("echo a", "echo b", "torch"), commands("ab && torch", "ab" to "a && b", "a" to "echo a", "b" to "echo b"))
        // The same alias twice, side by side: both expand.
        assertEquals(listOf("echo a", "echo a"), commands("aa", "aa" to "a && a", "a" to "echo a"))
        assertEquals(listOf("echo hi | grep h", "clear"), commands("e|grep h && c", "e" to "echo hi", "c" to "clear"))
        assertNull(commands("a &&"))
        assertNull(commands("a", "a" to "echo a && && echo b"))
    }

    /** An alias that starts with its own name runs the command of that name, and the rest once. */
    @Test
    fun anAliasOfItsOwnNameRunsTheRestOnce() {
        assertEquals(listOf("hn", "note read the news"), commands("hn", "hn" to "hn && note read the news"))
        assertEquals(listOf("echo hi", "hn", "echo done"), commands("echo hi && hn", "hn" to "hn && echo done"))
        // Through another alias too, and in a circle an old backup can bring.
        assertEquals(listOf("hn", "echo done", "torch"), commands("m", "m" to "hn && torch", "hn" to "hn && echo done"))
        assertEquals(listOf("a", "echo b", "echo a"), commands("a", "a" to "b && echo a", "b" to "a && echo b"))
    }
}
