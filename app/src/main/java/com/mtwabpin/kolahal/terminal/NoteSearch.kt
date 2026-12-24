// LAST_UPDATED: [2026-12-24 Thu 13:52]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Note
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * The notes with the word being typed ([SavedSearch.notes]), for the suggestions. Every note's whole text is read for it,
 * so it runs in [scope], off the main thread, and [found] is called when there is something else to show. A newer word
 * stops the search for the one before.
 */
class NoteSearch(private val scope: CoroutineScope, private val found: () -> Unit) {
    private class Found(val typed: String, val among: List<Note>, val notes: List<Note>)

    private var last: Found? = null
    private var sought: Found? = null
    private var search: Job? = null

    /**
     * The notes of [among] with [typed] in them, as far as they are known. While they are looked for, those found last
     * stand for them if the first still has the word: its row stays where it is from one letter to the next.
     */
    @Synchronized
    fun with(typed: String, among: List<Note>): List<Note> {
        val before = last?.takeIf { it.among === among }
        if (before?.typed == typed) {
            sought = null
            search?.cancel()
            return before.notes
        }
        // A word with more letters is in the same notes, or in fewer.
        val within = if (before != null && typed.startsWith(before.typed, ignoreCase = true)) before.notes else among
        if (within.isEmpty()) return emptyList()
        val shown = before?.notes?.takeIf { it.isNotEmpty() && SavedSearch.has(it.first(), typed) }.orEmpty()
        if (sought?.let { it.typed == typed && it.among === among } != true) {
            search?.cancel()
            sought = Found(typed, among, shown)
            search = scope.launch {
                val notes = SavedSearch.notes(within, typed) { ensureActive() }
                val isNews = synchronized(this@NoteSearch) {
                    // Another word since.
                    ensureActive()
                    sought = null
                    last = Found(typed, among, notes)
                    notes.size != shown.size || notes.firstOrNull() !== shown.firstOrNull()
                }
                if (isNews) found()
            }
        }
        return shown
    }
}
