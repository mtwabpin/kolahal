// LAST_UPDATED: [2026-12-24 Thu 13:52]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Note
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

/** The search of the notes for the suggestions ([NoteSearch]): never where it is asked, the latest word wins, and its row stays in place. */
class NoteSearchTest {
    /** Runs what is launched only when the test says so ([run]). */
    private class Later : CoroutineDispatcher() {
        val waiting = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            waiting += block
        }

        fun run() {
            while (waiting.isNotEmpty()) waiting.removeFirst().run()
        }
    }

    /** Notes that count how often one is read. */
    private class Read(val notes: List<Note>) : AbstractList<Note>() {
        var reads = 0
        override val size get() = notes.size
        override fun get(index: Int) = notes[index].also { reads++ }
    }

    private val later = Later()
    private var told = 0
    private val search = NoteSearch(CoroutineScope(later)) { told++ }

    private fun note(id: Long, text: String) = Note(id, text, 0)
    private val milk = note(1, "Buy milk")
    private val mild = note(2, "Mild soap")
    private val eggs = note(3, "Eggs")

    @Test
    fun aKeyReadsNoNotes() {
        val notes = Read(listOf(milk, mild, eggs))
        assertEquals(emptyList<Note>(), search.with("mil", notes))
        assertEquals(0, notes.reads)
        later.run()
        assertEquals(1, told)
        assertTrue(notes.reads > 0)
        assertEquals(listOf(milk, mild), search.with("mil", notes))
        assertTrue("asked again, it searches no more", later.waiting.isEmpty())
    }

    @Test
    fun theLatestWordWins() {
        val notes = listOf(milk, mild, eggs)
        search.with("mil", notes)
        search.with("egg", notes)
        later.run()
        assertEquals("only the last one is told", 1, told)
        assertEquals(listOf(eggs), search.with("egg", notes))
        search.with("mil", notes)
        search.with("egg", notes)
        later.run()
        assertEquals("back to a word that was found", listOf(eggs), search.with("egg", notes))
    }

    /** The row for the next letter, or without the last one, is there at once while its first note still has the word. */
    @Test
    fun theRowStaysWhileItSearches() {
        val notes = listOf(milk, mild, eggs)
        search.with("mil", notes)
        later.run()
        assertEquals(milk, search.with("milk", notes).first())
        later.run()
        assertEquals(listOf(milk), search.with("milk", notes))
        assertEquals(milk, search.with("mil", notes).first())
        later.run()
        assertEquals(listOf(milk, mild), search.with("mil", notes))
        assertEquals("its first note hasn't the word", emptyList<Note>(), search.with("mild", notes))
        later.run()
        assertEquals(listOf(mild), search.with("mild", notes))
    }

    /** A word that nothing had has nothing with more letters either, so there is no search; nothing new to show isn't told. */
    @Test
    fun nothingFoundIsQuiet() {
        val notes = listOf(milk)
        search.with("zqf", notes)
        later.run()
        assertEquals(0, told)
        assertEquals(emptyList<Note>(), search.with("zqfe", notes))
        assertTrue(later.waiting.isEmpty())
    }

    @Test
    fun newNotesAreSearched() {
        search.with("mil", listOf(milk))
        later.run()
        val more = listOf(mild, milk)
        search.with("mil", more)
        later.run()
        assertEquals(listOf(mild, milk), search.with("mil", more))
    }
}
