// LAST_UPDATED: [2026-12-26 Sat 10:28]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParsingTest {
    /** An empty text at the end isn't a word, but can be told from none. */
    @Test
    fun anEmptyTextAtTheEndIsSeen() {
        for (line in listOf("set wx city \"\"", "set wx city ''", "set wx city \"\" ")) {
            assertEquals(listOf("set", "wx", "city"), CommandParsing.tokenize(line))
            assertTrue(line, CommandParsing.endsEmpty(line))
        }
        for (line in listOf("", "set wx city", "set wx city \"New York\"", "set wx city x\"\"", "set \"\" city")) assertFalse(line, CommandParsing.endsEmpty(line))
    }

    /** A keyboard starts a word with a capital: `plugin Get weather` is `plugin get weather`. The other words stay as typed. */
    @Test
    fun aSubcommandCountsInAnyCase() {
        val words = CommandParsing.words("Plugin Secret Weather API_KEY")
        assertEquals("plugin", words.name)
        assertEquals(listOf("secret", "Weather", "API_KEY"), words.args)
        assertEquals("Secret Weather API_KEY", words.rest)
        for (line in listOf("script LS", "feed Ls", "feeds Ls", "torch Ls", "notifications Ls", "set Ls", "config Ls")) {
            assertEquals(line, listOf("ls"), CommandParsing.words(line).args)
        }
        // A text, a file or a name stays as typed.
        for (line in listOf("echo Hi", "edit Notes.txt", "open Maps", "todo Buy milk", "alias Gm = open gmail", "weather Oslo")) {
            assertEquals(line, line.substringAfter(' '), CommandParsing.words(line).args.joinToString(" "))
        }
    }

    /**
     * Every command whose usage line has a word of its own first takes it in any case. A command that isn't in
     * [CommandParsing.OWN_WORD] reads its words itself, and is named here.
     */
    @Test
    fun everyCommandWithSubcommandsTakesThemInAnyCase() {
        val own = CommandCatalog.COMMANDS.filter { spec ->
            UsageLine.tokens(spec.usage).drop(1).firstOrNull()?.let { place -> UsageLine.choices(place).any { it.word != null } } == true
        }.map { it.name }.toSet()
        val readThemselves = setOf("alias", "date", "edit", "notes", "skill.md", "t", "todo", "tts", "usage")
        assertEquals(emptySet<String>(), own - CommandParsing.OWN_WORD - readThemselves)
        // Their names, and no other spelling, which would never be asked for.
        assertEquals(emptySet<String>(), CommandParsing.OWN_WORD.filter { InstantRun.canonical(it) != it }.toSet())
    }

    @Test
    fun onAndOffCountInAnyCase() {
        assertEquals(true, CommandParsing.onOff("On"))
        assertEquals(false, CommandParsing.onOff("OFF"))
        assertNull(CommandParsing.onOff("one"))
        assertNull(CommandParsing.onOff(null))
        assertEquals(CommandParsing.DailyTimes.Times(emptyList()), CommandParsing.dailyTimes(listOf("Off")))
    }

    @Test
    fun tokenizeHonorsQuotes() {
        assertEquals(
            listOf("open", "Google Maps", "-w"),
            CommandParsing.tokenize("open \"Google Maps\" -w")
        )
        assertEquals(listOf("a", "b c"), CommandParsing.tokenize("  a   'b c' "))
    }

    @Test
    fun anApostropheInsideAWordIsALetter() {
        assertEquals(
            listOf("sms", "mom", "I'm", "late"),
            CommandParsing.tokenize("sms mom I'm late")
        )
        assertEquals(
            listOf("open", "Domino's", "-w", "--resume"),
            CommandParsing.tokenize("open Domino's -w --resume")
        )
        assertEquals(listOf("say", "it's ok"), CommandParsing.tokenize("say \"it's ok\""))
    }

    @Test
    fun everyKindOfSpaceIsAPlainOne() {
        assertEquals("script secret x K v", CommandParsing.spaces("script\tsecret\u00A0x K\nv"))
        val plain = "already plain"
        assertTrue(plain === CommandParsing.spaces(plain))
    }

    @Test
    fun parseInterval() {
        assertEquals(30, CommandParsing.parseInterval("30m"))
        assertEquals(30, CommandParsing.parseInterval("30"))
        assertEquals(120, CommandParsing.parseInterval("2h"))
        assertEquals(1440, CommandParsing.parseInterval("1d"))
        assertEquals(0, CommandParsing.parseInterval("off"))
        assertNull(CommandParsing.parseInterval("soon"))
    }

    @Test
    fun formatInterval() {
        assertEquals("30m", CommandParsing.formatInterval(30))
        assertEquals("2h", CommandParsing.formatInterval(120))
        assertEquals("1d", CommandParsing.formatInterval(1440))
        assertEquals("not whole hours", "90m", CommandParsing.formatInterval(90))
    }

    /** A typo is one letter off for a short name (four letters or fewer), two for a longer one. */
    @Test
    fun aTypoIsNearItsName() {
        assertTrue(CommandParsing.isNear("tod", "todo"))
        assertFalse(CommandParsing.isNear("td", "todo"))
        assertTrue(CommandParsing.isNear("wether", "weather"))
        assertTrue(CommandParsing.isNear("weathr", "weather"))
        assertFalse(CommandParsing.isNear("wthr", "weather"))
    }

    /** "Did you mean": the closest near name, the first one on a tie; one-letter names never. */
    @Test
    fun theNearestNameIsSuggested() {
        assertEquals("help", CommandParsing.nearest("hlp", listOf("todo", "help")))
        assertEquals("notes", CommandParsing.nearest("notez", listOf("notes", "note")))
        assertEquals("calc", CommandParsing.nearest("calx", listOf("calc", "cal")))
        assertEquals("cal", CommandParsing.nearest("calx", listOf("cal", "calc")))
        assertNull(CommandParsing.nearest("zzzz", listOf("help", "todo")))
        assertNull(CommandParsing.nearest("q", listOf("x")))
        // Swapped letters count as two, so a four-letter name isn't offered for them.
        assertNull(CommandParsing.nearest("hepl", listOf("help")))
    }

    /** A week at most; a number too big to multiply is refused, not wrapped round to some other time. */
    @Test
    fun digitsOfOtherScriptsAreNumbers() {
        assertEquals("5+3", CommandParsing.plainDigits("٥+٣"))
        assertEquals("1.5h, 42 चाय", CommandParsing.plainDigits("१.५h, ۴۲ चाय"))
        assertEquals("5 km in mi", CommandParsing.plainDigits("5 km in mi"))
    }

    @Test
    fun anIntervalPastAWeekIsRefused() {
        assertEquals(10_080, CommandParsing.parseInterval("7d"))
        assertEquals(10_080, CommandParsing.parseInterval("10080"))
        assertNull(CommandParsing.parseInterval("8d"))
        assertNull(CommandParsing.parseInterval("10081"))
        assertNull(CommandParsing.parseInterval("1500000d"))
        // These used to wrap: to 352 minutes, and to a negative number read as "off".
        assertNull(CommandParsing.parseInterval("6405119470038039d"))
        assertNull(CommandParsing.parseInterval("10000000000000000d"))
        assertNull(CommandParsing.parseInterval("99999999999999999999"))
    }
}
