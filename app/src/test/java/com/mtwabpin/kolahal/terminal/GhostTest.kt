// LAST_UPDATED: [2026-12-27 Sun 14:17]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which line the ghost text shows, and whether a swipe runs it ([Ghost.of], [InstantRun.waitsForEnter], [InstantRun.unfinished]). */
class GhostTest {
    private val usages = CommandCatalog.COMMANDS.associate { it.name to it.usage }
    private var rowsAsked = 0

    private fun row(line: String, enter: Boolean = false) = Suggestion.Completion(line.trim(), line, enter = enter)

    private fun ghost(text: String, vararg history: String, rows: List<Suggestion> = emptyList(), unknown: Set<String> = emptySet()) = Ghost.of(
        text, history.toList(),
        knows = { it !in unknown },
        rows = { rowsAsked++; rows },
        waits = { InstantRun.waitsForEnter(it, emptyMap()) },
        unfinished = { InstantRun.unfinished(it, usages) },
    )

    @Test
    fun theNewestEarlierLineComesFirst() {
        val g = ghost("to", "note tomatoes", "todo add milk", "torch on", rows = listOf(row("todo ")))!!
        assertEquals("do add milk", g.rest)
        assertEquals("todo add milk", g.line)
        assertTrue(g.runs)
        // The suggestions aren't needed then.
        assertEquals(0, rowsAsked)
        // In capitals too; what runs is the line as it was.
        assertEquals("todo add milk", ghost("TODO A", "todo add milk")!!.line)
        // After a space, the next word.
        assertEquals("on", ghost("torch ", "torch", "torch on")!!.rest)
    }

    @Test
    fun anEarlierLineThatMeansNothingNowIsLeftOut() {
        // Mistyped, or a command that is gone.
        assertEquals("feeds", ghost("fe", "feds", "feeds", unknown = setOf("feds"))!!.line)
        // It named an item by its number, which may be another one by now.
        assertNull(ghost("todo d", "todo done 3"))
    }

    @Test
    fun thenTheFirstSuggestionThatContinuesTheText() {
        val rows = listOf(row("config set clock.24h "), row("history "), row("hide "))
        val g = ghost("hi", rows = rows)!!
        assertEquals("story", g.rest)
        assertEquals("history", g.line)
        assertTrue(g.runs)
        assertNull(ghost("zz", rows = rows))
    }

    @Test
    fun nothingShowsWhereThereIsNothingToComplete() {
        val any = arrayOf("=2+2", "todo", "/todo")
        for (text in listOf("", "  ", "=2", "/to", "todo")) assertNull(text, ghost(text, *any))
        // A whole command: Enter runs it, and its row is the first.
        assertNull(ghost("feed", rows = listOf(row("feed ", enter = true), row("feeds "))))
        // An answer above the prompt is no line to complete to.
        assertNull(ghost("9:30", rows = listOf(Suggestion.Completion("10:30", "9:30 + 1h", big = "10:30" to ""))))
    }

    /** An unfinished line only fills the prompt, with the space the suggestion has. An earlier one ran as it is. */
    @Test
    fun anUnfinishedLineWaits() {
        for ((typed, line) in listOf("inf" to "info ", "feed a" to "feed add ", "config s" to "config set ", "the" to "theme ")) {
            val g = ghost(typed, rows = listOf(row(line)))!!
            assertFalse(line, g.runs)
            assertEquals(line, g.fill)
        }
        for ((typed, line) in listOf("tor" to "torch ", "torch o" to "torch on ", "app" to "apps ", "help" to "help todo "))
            assertTrue(line, ghost(typed, rows = listOf(row(line)))!!.runs)
    }

    /** What is hard to undo, or may cost something, waits for Enter. Everyday commands don't, though a plugin may not send them. */
    @Test
    fun onlyLastingLinesWaitForEnter() {
        for (line in listOf(
            "call mom", "sms sam hi", "clear", "clear all", "uninstall maps", "todo rm 2", "notes delete 1", "feed remove 3",
            "shader reset", "crashes share", "js launcher.log(1)", "=notify(1)", "wallpaper theme", "open phone:mom", "lend rm sam",
            "echo hi && clear", "cls",
        )) assertTrue(line, InstantRun.waitsForEnter(line, emptyMap()))
        for (line in listOf(
            "todo add milk", "note buy milk", "timer 5m", "remind 6pm call mom", "torch on", "theme nord", "work off", "gui feeds",
            "open maps", "feeds", "weather london", "echo clear the table", "search share prices", "note reset the router", "wifi on && feeds", "config set clock.24h on",
        )) assertFalse(line, InstantRun.waitsForEnter(line, emptyMap()))
        // An alias is what it stands for.
        val aliases = mapOf("c" to "clear", "m" to "torch on", "n" to "m && c")
        assertTrue(InstantRun.waitsForEnter("c", aliases))
        assertFalse(InstantRun.waitsForEnter("m", aliases))
        assertTrue(InstantRun.waitsForEnter("n", aliases))
    }

    /** Every command that needs an argument is unfinished alone, and every other one isn't. */
    @Test
    fun aCommandsUsageSaysWhetherItIsFinished() {
        for ((name, usage) in usages) {
            val asks = usage.substringAfter(' ', "").let { it.isNotBlank() && !it.startsWith("[") }
            assertEquals(usage, asks, InstantRun.unfinished(name, usages))
        }
        assertTrue(InstantRun.unfinished("rename maps", usages))
        assertFalse(InstantRun.unfinished("rename maps = Karten", usages))
        assertFalse(InstantRun.unfinished("weather", usages))
        // The last command of a line counts, and a filter may take a word.
        assertTrue(InstantRun.unfinished("torch on && open", usages))
        assertTrue(InstantRun.unfinished("apps | grep", usages))
    }
}
