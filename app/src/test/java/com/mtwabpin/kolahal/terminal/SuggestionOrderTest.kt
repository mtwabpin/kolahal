// LAST_UPDATED: [2026-12-25 Fri 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order of the suggestions ([SuggestionOrder]): with all that Lab's features add, and without any of it. */
class SuggestionOrderTest {
    private fun row(line: String, enter: Boolean = false) = Suggestion.Completion(line, line, enter = enter)
    private fun rows(name: String, n: Int) = List(n) { row("$name ${it + 1}") }
    private fun enters(rows: List<Suggestion.Completion>) = rows.mapIndexed { i, r -> if (i == 0) r.copy(enter = true) else r }
    private fun lines(rows: List<Suggestion>) = rows.map { (it as Suggestion.Completion).replacement }

    /** The most of each that Lab's features give: three shortcuts, two todos, a row for the notes and two contacts, and four rows that save. */
    private val shortcuts = rows("shortcut", 3)
    private val found = rows("saved", 5)
    private val save = rows("save", 4)
    private val none = emptyList<Suggestion>()

    /** The order in 1.16.0, as it was written there. */
    private fun before(whole: List<Suggestion>, options: List<Suggestion>, cmds: List<Suggestion>, apps: List<Suggestion>, launches: Boolean, about: List<Suggestion>) =
        (if (launches) listOf(apps.first()) + cmds.take(3) + apps.drop(1) + about else whole + options + cmds.take(3) + apps + about).distinctBy { it.key }

    @Test
    fun withNothingFromLabItIsTheOldOrder() {
        val commands = rows("command", 5)
        // One of what it is about is among the commands too: a row shows once.
        val about = rows("about", 6) + commands.first()
        for (apps in listOf(0, 1, 12)) for (cmds in listOf(none, commands)) for (isCommand in listOf(false, true)) for (abouts in listOf(none, about)) {
            val matched = rows("app", apps)
            val whole = if (isCommand) enters(rows("whole", 1)) else none
            val options = if (isCommand) rows("option", 4) else none
            for (launches in if (apps > 0 && !isCommand) listOf(false, true) else listOf(false)) {
                val list = if (launches) enters(matched) else matched
                assertEquals(
                    before(whole, options, cmds, list, launches, abouts),
                    SuggestionOrder.word(whole, options, cmds, list, launches, none, none, abouts) { emptyList() },
                )
            }
        }
        // Several words that are no command's: earlier lines alone.
        assertEquals(rows("earlier", 3), SuggestionOrder.words(none, none, none, rows("earlier", 3)) { emptyList() })
    }

    /** Everything at once: the commands and the first three apps keep their places, then what is saved, the other apps, the shortcuts, and what else the word is about. */
    @Test
    fun withEverythingFromLab() {
        val shown = SuggestionOrder.word(none, none, rows("command", 5), enters(rows("app", 4)), true, shortcuts, found, rows("about", 9)) { save }
        assertEquals(
            listOf("app 1", "command 1", "command 2", "command 3", "app 2", "app 3") + lines(found) + "app 4" + lines(shortcuts) + lines(rows("about", 9)),
            lines(shown),
        )
        // Lab adds eight rows at the most, so with the usual `suggestions.max` of 30 none of the others is pushed out here.
        assertEquals(24, shown.size)
        // A smaller one cuts from the end: Lab's rows never take the place of a command or of the first three apps.
        assertTrue(shown.take(6).none { it in shortcuts || it in found })
        // With as many apps as that or fewer, all of them come first, then their shortcuts.
        assertEquals(
            lines(rows("app", 3) + shortcuts + found),
            lines(SuggestionOrder.word(none, none, none, rows("app", 3), false, shortcuts, found, none) { save }),
        )
        // With 12 apps, the most there are, and every group full.
        val most = SuggestionOrder.word(none, none, rows("command", 5), rows("app", 12), false, shortcuts, found, none) { save }
        assertEquals(3 + 12 + 3 + 5, most.size)
        assertTrue(most.size <= 30)
        // What is saved is among the eight rows that show, however many apps match.
        assertEquals(lines(found), lines(most).subList(6, 11))
        assertEquals(lines(rows("app", 3) + found), lines(SuggestionOrder.words(rows("app", 12), shortcuts, found, none) { save }).take(8))
    }

    /** Only the first row is one that Enter acts on, and what saves the line shows only when nothing but what is saved matches. */
    @Test
    fun theRowOfEnterIsFirst() {
        val timed = enters(save)
        assertEquals(lines(timed + found), lines(SuggestionOrder.word(none, none, none, none, false, none, found, none) { timed }))
        assertEquals(lines(found + save), lines(SuggestionOrder.word(none, none, none, none, false, none, found, none) { save }))
        assertEquals(lines(timed + found) + "earlier 1", lines(SuggestionOrder.words(none, none, found, rows("earlier", 1)) { timed }))
        val started = SuggestionOrder.words(none, enters(shortcuts), found, rows("earlier", 1)) { timed }
        assertEquals(lines(shortcuts + found) + "earlier 1", lines(started))
        val opened = SuggestionOrder.words(enters(rows("app", 2)), shortcuts, found, none) { timed }
        assertEquals(listOf("app 1", "app 2") + lines(shortcuts + found), lines(opened))
        for (all in listOf(started, opened)) {
            assertTrue(all.first().enter)
            assertFalse(all.drop(1).any { it.enter })
        }
        val about = SuggestionOrder.word(none, none, none, none, false, none, found, rows("about", 1)) { timed }
        assertEquals(lines(found) + "about 1", lines(about))
    }
}
