// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Tips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `commands.off`: which built-in commands can be turned off, and how the setting reads what is typed. */
class CommandsOffTest {
    @Test
    fun namesAreCommandsInTheCatalogsOrder() {
        val ytFirst = CommandsOff.CHOICES.indexOf("yt") < CommandsOff.CHOICES.indexOf("maps")
        assertEquals(if (ytFirst) "yt,maps" else "maps,yt", CommandsOff.parse("maps, yt"))
        // Commas or spaces, any case, and a name twice counts once.
        assertEquals(CommandsOff.parse("maps,yt"), CommandsOff.parse("YT maps yt"))
        // Another name for a command is that command.
        assertEquals("yt", CommandsOff.parse("youtube"))
        assertEquals("", CommandsOff.parse("none"))
        assertEquals("", CommandsOff.parse(""))
    }

    @Test
    fun onlyCommandsThatCanBeTurnedOff() {
        assertNull("not a command", CommandsOff.parse("yt,nope"))
        for (name in CommandsOff.ALWAYS_ON) assertNull(name, CommandsOff.parse(name))
        assertNull("another name for config", CommandsOff.parse("set"))
        assertNull("the calculator", CommandsOff.parse("="))
        assertTrue(CommandsOff.CHOICES.none { it in CommandsOff.ALWAYS_ON })
        // The setting reads the same way.
        assertNull(Keys.COMMANDS_OFF.parse("help"))
        assertEquals("yt", Keys.COMMANDS_OFF.parse("youtube"))
    }

    /** A backup from a build with more commands, or a command that is gone: the others in the value stay off. */
    @Test
    fun aCommandThatIsGoneLeavesTheOthersOff() {
        fun read(value: String) = Keys.migrate(mapOf(Keys.COMMANDS_OFF.key to value)).getValue(Keys.COMMANDS_OFF.key)
        assertEquals(CommandsOff.parse("yt,maps"), read("yt,gone,maps"))
        assertEquals(CommandsOff.parse("yt,maps"), Keys.COMMANDS_OFF.parse(read("gone,maps,yt")))
        assertEquals("yt", read("yt"))
        // Nothing left to keep: it stays, and an import says it left the setting out.
        assertEquals("gone", read("gone"))
    }

    @Test
    fun aCommandIsOffByAnyOfItsNames() {
        val off = CommandsOff.names("yt,maps")
        assertTrue(CommandsOff.isOff("yt", off))
        assertTrue(CommandsOff.isOff("YouTube", off))
        assertTrue(CommandsOff.isOff("map", off))
        assertFalse(CommandsOff.isOff("wiki", off))
        assertFalse(CommandsOff.isOff("yt", emptySet()))
    }

    @Test
    fun aSwitchTurnsOneCommandOffOrOn() {
        val value = CommandsOff.toggled("", "yt", off = true)
        assertEquals("yt", value)
        assertEquals(CommandsOff.parse("yt,wiki"), CommandsOff.toggled(value, "wiki", off = true))
        assertEquals("", CommandsOff.toggled(value, "yt", off = false))
        // Turning on one that is on changes nothing.
        assertEquals("yt", CommandsOff.toggled(value, "wiki", off = false))
    }

    /** `t` is off until `commands.on` turns it on, and a value of `commands.off` from before means what it meant. */
    @Test
    fun tIsOffUntilTurnedOn() {
        assertEquals(setOf("t"), CommandsOff.UNTIL_ON)
        assertTrue("t" in CommandsOff.CHOICES)
        assertEquals(setOf("t"), CommandsOff.off("", ""))
        assertEquals(emptySet<String>(), CommandsOff.off("", "t"))
        // An existing value: its commands are off as before, and `t` is off too, as it was never on.
        assertEquals(setOf("yt", "maps", "t"), CommandsOff.off("yt,maps", ""))
        assertEquals(setOf("yt", "maps"), CommandsOff.off("yt,maps", "t"))
        // A name in commands.off stays off, in commands.on or not.
        assertEquals(setOf("t"), CommandsOff.off("t", "t"))
    }

    @Test
    fun commandsOnTakesOnlyThoseOffUntilTurnedOn() {
        assertEquals("t", CommandsOff.parseOn("T"))
        assertEquals("", CommandsOff.parseOn("none"))
        assertEquals("", CommandsOff.parseOn(""))
        assertNull(CommandsOff.parseOn("yt"))
        assertNull(CommandsOff.parseOn("t,help"))
        assertEquals("t", Keys.COMMANDS_ON.parse("t"))
        assertEquals("", Keys.COMMANDS_ON.default)
        // commands.off may hold `t` too.
        assertEquals("t", CommandsOff.parse("t"))
    }

    /** Settings → Commands: the switch of `t` writes commands.on, and takes `t` out of commands.off when it turns it on. */
    @Test
    fun theSwitchOfTWritesCommandsOn() {
        assertEquals("" to "t", CommandsOff.switched("", "", "t", on = true))
        assertEquals("" to "", CommandsOff.switched("", "t", "t", on = false))
        assertEquals("yt" to "t", CommandsOff.switched("yt,t", "", "t", on = true))
        // Any other command's switch writes commands.off, as it always did.
        assertEquals("yt" to "t", CommandsOff.switched("", "t", "yt", on = false))
        assertEquals("" to "", CommandsOff.switched("yt", "", "yt", on = true))
    }

    /** While `t` is off its name is no command's, so an alias or a plugin of yours may have it. Once on, the command wins. */
    @Test
    fun tIsReservedOnlyOnceItIsOn() {
        for (tty in listOf(true, false)) {
            assertFalse("t" in TtyCommands.reserved(tty, turnedOn = emptySet()))
            assertTrue("t" in TtyCommands.reserved(tty, turnedOn = setOf("t")))
            // Without the setting, as a check that can't read it: on.
            assertTrue("t" in TtyCommands.reserved(tty))
            assertTrue("help" in TtyCommands.reserved(tty, turnedOn = emptySet()))
        }
        // A backup or an import keeps an alias or a plugin called `t`.
        assertFalse("t" in TtyCommands.ALWAYS_RESERVED)
    }

    /** `t` runs shell code: it never runs without Enter, by instant run, from a tap on a suggestion, or from a plugin. */
    @Test
    fun tIsSensitive() {
        assertTrue("t" in CommandCatalog.SENSITIVE)
        assertTrue(InstantRun.isSensitive("t echo hi"))
        assertTrue(InstantRun.isSensitive("t open htop"))
        assertTrue(InstantRun.isSensitive("tx ls", mapOf("tx" to "t")))
        val usages = mapOf("t" to CommandCatalog.COMMAND_USAGES.getValue("t"))
        assertFalse(InstantRun.canRun("t echo hi", usages, emptyMap(), emptyList(), tapped = true))
        assertFalse(InstantRun.wholeLine("t open", usages, emptyMap()))
    }

    /** The line after `t` is Termux's whole: its `|` and `&&` are the shell's. */
    @Test
    fun tKeepsItsWholeLine() {
        assertEquals(listOf("t ls | grep a && echo b"), Chains.split("t ls | grep a && echo b"))
        assertEquals(listOf("t ls | grep a"), Pipes.split("t ls | grep a"))
        assertEquals(listOf("echo a", "echo b"), Chains.split("echo a && echo b"))
    }

    @Test
    fun aTipForACommandThatIsOffIsSkipped() {
        val first = Tips.next(emptyList(), emptySet())!!
        val head = InstantRun.canonical(first.example.substringBefore(' '))
        if (head !in CommandsOff.CHOICES) return
        assertTrue(Tips.next(emptyList(), emptySet(), setOf(head)) != first)
    }
}
