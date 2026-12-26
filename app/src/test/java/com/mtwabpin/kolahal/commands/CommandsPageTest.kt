// LAST_UPDATED: [2026-12-26 Sat 10:28]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The guide's command page (site/src/content/docs/reference/commands.md) names what `help` does ([CommandCatalog]): every
 * command, its other names, and each word it takes. Rows with a Lab tag are left out: the catalog has those only while Lab is on.
 */
class CommandsPageTest {
    private val page = sourceFile("../site/src/content/docs/reference/commands.md").readText()

    /** The cells of each table row about a command, `\\|` read as `|`. */
    private val rows: List<List<String>> = page.lines().filter { it.startsWith("| `") && "<Lab " !in it }
        .map { line -> line.split(Regex("(?<!\\\\)\\|")).drop(1).dropLast(1).map { it.trim().replace("\\|", "|") } }

    /** The texts in backquotes. */
    private fun quoted(text: String) = Regex("`([^`]+)`").findAll(text).map { it.groupValues[1] }.toList()

    private fun rowsOf(command: String) = rows.filter { row -> quoted(row[0]).any { it.substringBefore(' ') == command } }

    @Test
    fun everyCommandIsOnThePageAndNoOther() {
        assertEquals(emptyList<String>(), CommandCatalog.COMMANDS.map { it.name }.filter { rowsOf(it).isEmpty() })
        // `/<words>` searches the log: it has a row, and is no command.
        val named = rows.flatMap { quoted(it[0]) }.map { it.substringBefore(' ') }.filterNot { it.startsWith('/') }.toSet()
        assertEquals(emptySet<String>(), named - CommandCatalog.COMMAND_NAMES)
    }

    /** Not the names from before ([CommandCatalog.FORMER_NAMES]): the page tells of them in a sentence. */
    @Test
    fun thePageHasEachOtherName() {
        for (spec in CommandCatalog.COMMANDS) {
            val given = rowsOf(spec.name).filter { it.size == 3 }.flatMap { quoted(it[1]) }.filter { ' ' !in it }.toSet()
            assertEquals(spec.name, spec.aka.toSet() - CommandCatalog.FORMER_NAMES, given)
        }
    }

    /** `feed history`, `apps -l`: each word that help shows after a command is in the command's rows. */
    @Test
    fun thePageHasEachWordACommandTakes() {
        for (spec in CommandCatalog.COMMANDS) {
            val usages = listOf(spec.usage) + spec.uses.map { it.first }.filter { it.startsWith(spec.name + " ") }
            val words = usages.mapNotNull { UsageLine.tokens(it).drop(1).firstOrNull() }.flatMap(UsageLine::choices).mapNotNull { it.word }.toSet()
            val told = rowsOf(spec.name).joinToString("\n") { it.joinToString(" ") }
            for (word in words) {
                assertTrue("${spec.name} $word", Regex("(?<![\\w-])${Regex.escape(word)}(?![\\w-])").containsMatchIn(told))
            }
        }
    }
}
