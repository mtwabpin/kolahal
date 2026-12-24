// LAST_UPDATED: [2026-12-24 Thu 14:52]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.ControlSpecs
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertTrue
import org.junit.Test

/** A built-in always wins, so every name it answers to is kept from aliases and scripts. */
class ReservedNamesTest {
    @Test
    fun everyNameACommandAnswersToIsReserved() {
        for (name in AppCommands.NAMES + UsageCommands.NAMES + ControlSpecs.NAMES + CommandCatalog.PRODUCTIVITY) {
            assertTrue("$name isn't reserved", name in CommandCatalog.RESERVED_NAMES)
        }
    }

    /** `help favs` shows the command it's another name for, so that has to be a command. */
    @Test
    fun everyOtherNameIsForACommand() {
        for ((other, name) in CommandCatalog.SYNONYMS) assertTrue(
            "$other names $name",
            name in CommandCatalog.COMMAND_NAMES
        )
    }
}

/**
 * The names `CommandProcessor.execute` dispatches on (its `when`) and the command catalog must agree.
 * The safety checks (`InstantRun.isSensitive`, `commands.off`) look a word up through
 * [InstantRun.canonical] and the catalog, while dispatch matches the word as typed. So a name in the
 * `when` but in neither list would pass both checks unseen: a script could run it, and an alias
 * could hide it.
 */
class DispatchNamesTest {
    /** The string labels of the `when (name)` in `execute`, read from the source. */
    private val dispatched: Set<String> by lazy { labels("""(?:\s+if\s.*)?""").toSet() }

    /** Those with no condition of their own (`"reply" if …`): these are commands whatever the Lab switches say. */
    private val always: Set<String> by lazy { labels("").toSet() }

    /** The labels whose line goes on with [condition] before its arrow. */
    private fun labels(condition: String): List<String> {
        val lines =
            com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/CommandProcessor.kt")
                .readLines()
        val start = lines.indexOfFirst { it.trim() == "when (name) {" }
        assertTrue("no `when (name) {` in CommandProcessor.kt", start >= 0)
        // Its own `else`, four spaces further in: one of a `when` inside a branch stands deeper.
        val otherwise = lines[start].takeWhile { it == ' ' } + "    else ->"
        val end = (start + 1 until lines.size).first { lines[it].startsWith(otherwise) }
        val label = Regex("^\\s*((?:\"[^\"]+\",\\s*)*\"[^\"]+\")$condition\\s*->")
        return (start + 1 until end).mapNotNull { label.find(lines[it])?.groupValues?.get(1) }
            .flatMap { Regex("\"([^\"]+)\"").findAll(it).map { m -> m.groupValues[1] }.toList() }
    }

    @Test
    fun theSourceIsRead() = assertTrue(
        dispatched.toString(),
        dispatched.size > 50 && "alias" in dispatched && "maps" in dispatched
    )

    @Test
    fun everyNameDispatchedIsACommandOrAnotherNameForOne() {
        for (name in always) {
            assertTrue(
                "$name is dispatched but isn't a command or a synonym (CommandCatalog.COMMANDS, CommandCatalog.SYNONYMS)",
                name in CommandCatalog.RESERVED_NAMES
            )
            assertTrue(
                "$name stands for ${InstantRun.canonical(name)}, which isn't a command",
                InstantRun.canonical(name) in CommandCatalog.COMMAND_NAMES
            )
        }
    }

    /** With every Lab feature on, the commands they add count too. */
    @Test
    fun soIsEveryNameLabAdds() = withLab(*Lab.Feature.entries.toTypedArray()) {
        for (name in dispatched) assertTrue("$name is dispatched but isn't reserved", name in CommandCatalog.RESERVED_NAMES)
        everyCommandIsDispatched()
    }

    @Test
    fun everyCommandIsDispatched() {
        val groups =
            AppCommands.NAMES + UsageCommands.NAMES + com.mtwabpin.kolahal.commands.ControlSpecs.NAMES + CommandCatalog.PRODUCTIVITY
        // `=` is the calculator, before the `when`.
        val missing = CommandCatalog.COMMAND_NAMES - dispatched - groups - "="
        assertTrue("in the catalog but not dispatched: $missing", missing.isEmpty())
    }

    @Test
    fun everySensitiveNameIsACommand() {
        val unknown = CommandCatalog.SENSITIVE - CommandCatalog.RESERVED_NAMES - "="
        assertTrue("sensitive but not a command: $unknown", unknown.isEmpty())
    }

    /** The compiler asks each new command whether it is sensitive only while the spec has no answer of its own. */
    @Test
    fun aCommandHasToSayWhetherItIsSensitive() {
        val spec = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/commands/CommandSpec.kt").readText()
        assertTrue("CommandSpec.sensitive has a default", Regex("val sensitive: Boolean,").containsMatchIn(spec))
    }

    /** What runs as a whole line without Enter is let through as an exception, so its spec still says sensitive: a script can't send it. */
    @Test
    fun theDeviceControlsThatRunAsAWholeLineAreSensitive() {
        val harmless = ControlSpecs.WHOLE_LINE_OK - CommandCatalog.SENSITIVE
        assertTrue("not sensitive in their specs: $harmless", harmless.isEmpty())
    }
}
