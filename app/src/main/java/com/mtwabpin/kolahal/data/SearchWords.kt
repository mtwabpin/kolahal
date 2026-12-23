// LAST_UPDATED: [2026-12-23 Wed 22:08]
// REVIEWED: no
package com.mtwabpin.kolahal.data

/**
 * How a page's search field finds its rows: a row is found when it has every word typed.
 * The Commands page, the Plugins tab and Get plugins all search this way.
 * - Spaces, tabs and other blank characters split what is typed into words.
 * - A word can be a part of a longer word: `wea` finds `weather`.
 * - Upper and lower case are the same.
 */
object SearchWords {
    private val BLANKS = Regex("\\s+")

    /** The words of [query]. A blank query has none. */
    fun of(query: String): List<String> = query.split(BLANKS).filter { it.isNotEmpty() }

    /**
     * Whether each of [words] is in one of [texts]. Each word can be in another text: a row's name,
     * its title, its description. With no words, it is true: a blank search finds every row.
     */
    fun allIn(words: List<String>, texts: List<String>): Boolean =
        words.all { word -> texts.any { it.contains(word, ignoreCase = true) } }

    /**
     * How well a row that a search finds fits [words], the best first: 0 when each starts a word of the row's [names], 1 when
     * each starts a word of the names or of its [others], 2 when one is only inside a longer word, as `rain` is in `train`.
     */
    fun rank(words: List<String>, names: List<String>, others: List<String>): Int = when {
        words.all { word -> names.any { starts(it, word) } } -> 0
        words.all { word -> names.any { starts(it, word) } || others.any { starts(it, word) } } -> 1
        else -> 2
    }

    /** Whether a word of [text] starts with [word]: it is at the start, or after something that is no letter or digit. */
    private fun starts(text: String, word: String): Boolean {
        var at = text.indexOf(word, ignoreCase = true)
        while (at > 0 && text[at - 1].isLetterOrDigit()) at = text.indexOf(word, at + 1, ignoreCase = true)
        return at >= 0
    }
}
