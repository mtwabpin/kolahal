// LAST_UPDATED: [2026-12-24 Thu 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.commands.LogQuery
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** The line under a log search: what was found, or what was asked for when nothing was. */
class SearchSummaryTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.LOG_SEARCH)

    private val today = LocalDate.of(2026, 12, 23)

    private fun said(text: String, total: Int = 0, searched: Int = total): String {
        val query = LogQuery.parse(LogQuery.wordsOf(text)!!, today, ZoneOffset.UTC) { setOf("xkcd") }
        return searchSummary(TerminalViewModel.LogSearch(query, emptyList(), total, searched), today, Locale.UK)
    }

    @Test
    fun nothingFoundSaysWhatWasAskedFor() {
        assertEquals("Nothing on Friday 18 December", said("/@fri"))
        assertEquals("Nothing on Wednesday 24 December 2025", said("/@24dec"))
        assertEquals("Nothing today or yesterday", said("/@today @yesterday"))
        assertEquals("Nothing for “parcel post” from notifications yesterday", said("/parcel post @notifications @yesterday"))
        assertEquals("Nothing with a link from xkcd or feeds", said("/@links @xkcd @feeds"))
        assertEquals("Nothing starred for “wifi”", said("/wifi @starred"))
        assertEquals("Nothing for “@nobody”", said("/@nobody"))
    }

    /** Without Lab's search by day and kind it says what it said. */
    @Test
    fun withoutLabItSaysWhatItSaid() {
        Lab.now = emptySet()
        assertEquals("No line from notifications or starred has “parcel post” · Esc or back to close", said("/parcel post @notifications @starred"))
        assertEquals("2 of 57 lines from xkcd · showing the newest 0 · tap one to see it in the log", said("/@xkcd", 2, 57))
        assertTrue(said("/").endsWith("@ and a name searches one source's lines"))
    }

    @Test
    fun whatIsFoundIsCounted() {
        val tail = " · showing the newest 0 · tap one to see it in the log"
        assertEquals("2 of 57 lines yesterday$tail", said("/parcel @yesterday", 2, 57))
        // With no words every line of the day is found, so one number is enough.
        assertEquals("57 lines on Friday 18 December$tail", said("/@fri", 57))
        assertEquals("1 starred line with a link$tail", said("/@starred @links", 1))
    }
}
