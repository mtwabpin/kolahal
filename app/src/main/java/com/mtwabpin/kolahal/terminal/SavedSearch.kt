// LAST_UPDATED: [2026-12-25 Fri 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Todo

/**
 * The todos and notes that hold a word you type, for the suggestions (Lab's Find what you saved,
 * [com.mtwabpin.kolahal.data.Lab.Feature.FIND_SAVED]). What is typed must start a word of theirs: `milk` and `mil` find
 * "Buy milk", `ilk` doesn't. Of several words each must, in any order: `eggs mil` finds "milk and eggs". It runs on each key, so it makes no copy of a text; the notes, whose texts are long, are searched
 * off the main thread ([NoteSearch]). Pure.
 */
object SavedSearch {
    /** The fewest letters and digits that are looked for. */
    private const val SHORTEST = 3

    /** The most rows of one kind. */
    const val EACH = 2

    /** As much of a note's line as a row has. */
    private const val LABEL = 80

    /** Whether [typed] is long enough to look for. */
    fun looksFor(typed: String): Boolean = typed.count(Char::isLetterOrDigit) >= SHORTEST

    /** The first open todos of [all] with [typed] in their words, in the list's order. */
    fun todos(all: List<Todo>, typed: String): List<Todo> {
        val words = wordsOf(typed)
        return all.asSequence().filter { !it.done && hasAll(it.text, words) }.take(EACH).toList()
    }

    /** Every note of [all] with [typed] in it, in the list's order. [each] is called before each one, to stop a search nobody waits for. */
    fun notes(all: List<Note>, typed: String, each: () -> Unit = {}): List<Note> {
        val words = wordsOf(typed)
        return all.filter {
            each()
            hasAll(it.text, words)
        }
    }

    /** Whether [note] has [typed] in it. */
    fun has(note: Note, typed: String): Boolean = hasAll(note.text, wordsOf(typed))

    /** The line of [text] that [typed] is in, or else its first word, cut to [LABEL]. One with the word far into it starts at the word. */
    fun lineWith(text: String, typed: String): String {
        val whole = at(text, typed)
        val at = (if (whole >= 0) whole else wordsOf(typed).firstOrNull()?.let { at(text, it) } ?: 0).coerceAtLeast(0)
        val lineStart = text.lastIndexOf('\n', at) + 1
        val start = if (at - lineStart > LABEL / 2) at else lineStart
        val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        return text.substring(start, minOf(end, start + LABEL)).trim()
    }

    private fun wordsOf(typed: String): List<String> = typed.split(' ').filter { it.isNotEmpty() }

    private fun hasAll(text: String, words: List<String>): Boolean = words.isNotEmpty() && words.all { at(text, it) >= 0 }

    /** Where [typed] starts a word of [text], or -1. */
    private fun at(text: String, typed: String): Int {
        var i = text.indexOf(typed, ignoreCase = true)
        while (i > 0 && text[i - 1].isLetterOrDigit()) i = text.indexOf(typed, i + 1, ignoreCase = true)
        return i
    }
}
