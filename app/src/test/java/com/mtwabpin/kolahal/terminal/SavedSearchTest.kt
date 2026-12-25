// LAST_UPDATED: [2026-12-25 Fri 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which todos and notes a typed word finds ([SavedSearch]). */
class SavedSearchTest {
    private fun todos(typed: String, vararg texts: String) =
        SavedSearch.todos(texts.mapIndexed { i, text -> Todo(i + 1L, text, done = false) }, typed).map { it.text }

    private fun notes(typed: String, vararg texts: String) =
        SavedSearch.notes(texts.mapIndexed { i, text -> Note(i + 1L, text, 0) }, typed).map { it.text }

    @Test
    fun fromThreeLetters() {
        assertFalse(SavedSearch.looksFor("mi"))
        assertFalse(SavedSearch.looksFor("m .-"))
        assertTrue(SavedSearch.looksFor("mil"))
        assertTrue(SavedSearch.looksFor("a 12"))
    }

    @Test
    fun theStartOfAWordInAnyCase() {
        assertEquals(listOf("Buy Milk", "milkshake"), todos("milk", "Buy Milk", "buttermilk", "milkshake"))
        // The first place it stands in may be inside a word, and a later one at a word's start.
        assertEquals(listOf("buttermilk or milk"), todos("milk", "buttermilk or milk"))
        assertEquals(listOf("call the bank (milk)"), notes("milk", "call the bank (milk)", "eggs", ""))
        assertEquals(listOf("oat milk, eggs"), notes("milk, eggs", "oat milk, eggs", "milk and eggs"))
    }

    @Test
    fun severalWordsInAnyOrder() {
        assertEquals(listOf("milk, eggs and bread"), notes("milk bread", "milk, eggs and bread", "milk", "bread"))
        assertEquals(listOf("milk, eggs and bread"), todos("bre  mil", "milk, eggs and bread", "buttermilk bread"))
        // The line with the words together, or else the one with the first of them.
        assertEquals("oat milk", SavedSearch.lineWith("milk\noat milk\nbread", "oat milk"))
        assertEquals("fresh bread", SavedSearch.lineWith("milk\nfresh bread", "bread milk"))
    }

    @Test
    fun twoOpenTodosAtMost() {
        assertEquals(listOf("milk 1", "milk 2"), todos("milk", "milk 1", "milk 2", "milk 3"))
        val done = Todo(1, "milk", done = true)
        assertTrue(SavedSearch.todos(listOf(done), "milk").isEmpty())
    }

    @Test
    fun aNoteShowsTheLineWithTheWord() {
        assertEquals("oat milk", SavedSearch.lineWith("Shopping\n  oat milk\neggs", "milk"))
        assertEquals("milk", SavedSearch.lineWith("milk\neggs", "milk"))
        assertEquals("eggs", SavedSearch.lineWith("milk\neggs", "egg"))
        assertEquals(80, SavedSearch.lineWith("milk " + "x".repeat(200), "milk").length)
        assertTrue(SavedSearch.lineWith("word ".repeat(40) + "milk at the end", "milk").startsWith("milk at"))
    }
}
