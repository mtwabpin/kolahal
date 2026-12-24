// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.GuiScreens
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Lab's features do to the catalog ([LabCommands.catalog]), and that nothing of it is there while they are off. */
class LabCatalogTest {
    private val names = CommandCatalog.COMMAND_NAMES

    /** `reply` is a command, by every list of them, only while its switch is on. */
    @Test
    fun replyIsACommandOnlyWithItsSwitch() {
        fun lists() = listOf(
            CommandCatalog.COMMAND_NAMES, CommandCatalog.RESERVED_NAMES, CommandCatalog.SENSITIVE, CommandCatalog.OFFERED_NAMES,
            CommandCatalog.COMMAND_USAGES.keys, CommandCatalog.HELP_SECTIONS.getValue("people").toSet(),
            TtyCommands.offeredNames(tty = true), TtyCommands.offeredNames(tty = false),
            TtyCommands.reserved(tty = true), TtyCommands.reserved(tty = false),
            TtyCommands.reserved(tty = true, emptySet()), TtyCommands.reserved(tty = false, emptySet()),
        )
        lists().forEach { assertFalse("reply" in it) }
        withLab(Lab.Feature.REPLY) { lists().forEach { assertTrue("reply" in it) } }
        lists().forEach { assertFalse("reply" in it) }
        assertEquals(names, CommandCatalog.COMMAND_NAMES)
        assertSame("made once", CommandCatalog.COMMANDS, CommandCatalog.COMMANDS)
    }

    /** `undo` is a command only with its switch, and no script may send it. */
    @Test
    fun undoIsACommandOnlyWithItsSwitch() {
        assertTrue("undo" !in CommandCatalog.RESERVED_NAMES)
        withLab(Lab.Feature.UNDO) {
            assertTrue("undo" in CommandCatalog.RESERVED_NAMES)
            assertTrue(InstantRun.isSensitive("undo"))
        }
    }

    /** `open -` is in the help of `open` only with its switch. */
    @Test
    fun openLastIsInTheHelpOnlyWithItsSwitch() {
        fun uses() = CommandCatalog.COMMANDS.single { it.name == "open" }.uses.map { it.first }
        assertTrue(uses().isEmpty())
        withLab(Lab.Feature.OPEN_LAST) { assertTrue("open -" in uses()) }
    }

    /** `mute` and `unmute` are commands only with their switch, after `notifs`, and no script may send them. */
    @Test
    fun muteIsACommandOnlyWithItsSwitch() {
        assertTrue(CommandCatalog.RESERVED_NAMES.none { it == "mute" || it == "unmute" })
        withLab(Lab.Feature.MUTE_FOR) {
            assertEquals(listOf("notifs", "mute", "unmute"), CommandCatalog.HELP_SECTIONS.getValue("feeds").takeLast(3))
            assertTrue(InstantRun.isSensitive("mute maps 1h") && InstantRun.isSensitive("unmute maps"))
            assertTrue("notifs mute <app> 1h" in CommandCatalog.COMMANDS.single { it.name == "notifs" }.uses.toMap())
        }
        assertEquals(names, CommandCatalog.COMMAND_NAMES)
    }

    /** A feature that adds to a command changes its words in `help` while it is on, and no other's. */
    @Test
    fun aFeatureChangesTheWordsOfItsCommand() {
        fun help(name: String) = CommandCatalog.COMMANDS.single { it.name == name }.let { it.usage + it.help + it.args + it.uses }
        val plain = CommandCatalog.COMMANDS
        assertFalse("links" in help("log"))
        withLab(Lab.Feature.LOG_SEARCH) {
            assertTrue("links" in help("log"))
            assertEquals(plain.filter { it.name != "log" }, CommandCatalog.COMMANDS.filter { it.name != "log" })
        }
        assertFalse("todos" in help("agenda"))
        val screen = GuiScreens.named("agenda")
        withLab(Lab.Feature.AGENDA) {
            assertTrue("reminders and todos" in help("agenda") && "events, reminders and todos" in help("gui"))
            assertEquals("Events, reminders and todos of the next 14 days", GuiScreens.named("agenda")!!.what)
        }
        assertSame(screen, GuiScreens.named("agenda"))
        assertEquals("Your calendar's next 14 days", screen!!.what)
        assertSame(plain, CommandCatalog.COMMANDS)
    }

    /** What is stored or read back doesn't depend on a switch: a plugin of yours called reply comes back from a backup. */
    @Test
    fun whatIsKeptDoesNotDependOnASwitch() = withLab(*Lab.Feature.entries.toTypedArray()) {
        assertFalse("reply" in TtyCommands.ALWAYS_RESERVED)
        assertFalse("reply" in CommandsOff.CHOICES)
        assertNull(CommandsOff.parse("maps,reply"))
    }

    /**
     * A `reply` runs alone, or not at all: the whole line after it is the message, and it is no part of another line. Only
     * what follows an Enter on the line itself sends (`CommandProcessor.run`'s chat), so what a pipe or a chain has of it never does.
     */
    @Test
    fun replyIsNoPartOfAPipeOrAChain() = withLab(*Lab.Feature.entries.toTypedArray()) {
        for (after in Pipes.SHOWN + Pipes.FILTERS + listOf("copy", "share", "note", "search", "tts")) {
            val line = "reply Sam see you | $after"
            assertEquals(listOf(line), Pipes.split(line))
            assertEquals(listOf(line), Chains.split(line).flatMap(Pipes::split))
        }
        assertEquals(listOf("reply Sam yes && clear"), Chains.split("reply Sam yes && clear"))
        // As the last part it is text for the first command, and never what a pipe hands its output to.
        assertEquals(listOf("help | reply Sam hi"), Pipes.split("help | reply Sam hi"))
        assertEquals("help | reply Sam hi", Pipes.spaced("help|reply Sam hi".replace("|", " | ")))
        assertTrue(InstantRun.isSensitive("reply Sam hi"))
    }

    /** "Did you mean" never makes a `reply` of a line in other words, with every feature on. */
    @Test
    fun noOtherWordStandsForReply() = withLab(*Lab.Feature.entries.toTypedArray()) {
        val words = CommandCatalog.COMMANDS.flatMap { it.aka + it.name } + listOf("answer", "respond", "message", "msg", "text", "send", "chat")
        for (word in words) assertFalse(word, CommandSearch.instead("$word sam yes", CommandCatalog.OFFERED_NAMES).orEmpty().startsWith("reply"))
    }

    /** Without its switch the word is nobody's: a line of it is split as any other. */
    @Test
    fun withoutItsSwitchReplyIsAWordLikeAnother() {
        assertEquals(listOf("reply Sam yes", "head 3"), Pipes.split("reply Sam yes | head 3"))
        assertEquals(listOf("reply Sam yes", "clear"), Chains.split("reply Sam yes && clear"))
        assertFalse(InstantRun.isSensitive("reply Sam hi"))
    }
}
