// LAST_UPDATED: [2026-12-08 Tue 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import org.junit.Assert.assertEquals
import org.junit.Test

/** The words of a search on the Feeds page ([feedSearchWords]) and their LIKE patterns ([likePattern]). */
class FeedSearchWordsTest {
    @Test
    fun aQueryIsSplitAtSpaces() {
        assertEquals(listOf("Rust", "release"), feedSearchWords("  Rust \t release  "))
        assertEquals(emptyList<String>(), feedSearchWords("   "))
        assertEquals(emptyList<String>(), feedSearchWords(""))
    }

    @Test
    fun aWordIsKeptAsTyped() {
        assertEquals(listOf("C++", "50%", "snake_case"), feedSearchWords("C++ 50% snake_case"))
    }

    @Test
    fun aPatternFindsTheWordAnywhere() {
        assertEquals("%rust%", likePattern("rust"))
    }

    /** `%` and `_` match only themselves, and so does the escape character. */
    @Test
    fun likesWildcardsAreEscaped() {
        assertEquals("%50\\%%", likePattern("50%"))
        assertEquals("%snake\\_case%", likePattern("snake_case"))
        assertEquals("%a\\\\b%", likePattern("a\\b"))
        assertEquals("%\\\\\\%%", likePattern("\\%"))
    }
}
