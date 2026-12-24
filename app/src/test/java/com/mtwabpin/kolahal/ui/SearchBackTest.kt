// LAST_UPDATED: [2026-12-24 Thu 20:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** What Back does on a page with its search in the page ([SearchBack]). */
class SearchBackTest {
    @Test
    fun theKeyboardThenTheWordsThenThePage() {
        assertEquals(SearchBack.KEYBOARD, SearchBack.of(keyboardUp = true, query = "clock"))
        assertEquals(SearchBack.EMPTY, SearchBack.of(keyboardUp = false, query = "clock"))
        assertEquals(SearchBack.LEAVE, SearchBack.of(keyboardUp = false, query = ""))
    }

    /** With an empty field the keyboard takes Back itself, so one that comes through is for the page. */
    @Test
    fun anEmptyFieldLeavesBackToThePage() = assertEquals(SearchBack.LEAVE, SearchBack.of(keyboardUp = true, query = ""))
}
