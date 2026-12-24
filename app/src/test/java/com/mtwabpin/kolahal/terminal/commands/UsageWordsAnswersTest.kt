// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.commands.UsageWords.Asked
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** What `UsageWords` reads with Lab's Answers ([Lab.Feature.ANSWERS]). UsageWordsTest has what it reads without. */
class UsageWordsAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private fun of(line: String) = UsageWords.of(line.split(' ').filter { it.isNotEmpty() })

    @Test
    fun aDayByItsName() {
        assertEquals(Asked.Days(1), of("today"))
        assertEquals(Asked.Yesterday, of("yesterday"))
        assertEquals(Asked.Days(7), of("7 days"))
        assertEquals(Asked.Days(14), of("last 14 days"))
        assertEquals(Asked.Days(7), of("7d"))
        assertEquals(Asked.Summary("week", listOf("week")), of("this week"))
        assertEquals(Asked.Summary("month", listOf("month")), of("last month"))
    }

    /** The app and the time in either order. One app always shows its last 7 days, so the days beside it are left out. */
    @Test
    fun anAppAndATime() {
        assertEquals(Asked.Summary("week", listOf("week", "youtube")), of("youtube week"))
        assertEquals(Asked.Summary("month", listOf("month", "google", "maps")), of("google maps this month"))
        for (line in listOf("7 youtube", "youtube 7", "youtube today", "yesterday youtube")) assertEquals(line, Asked.App(listOf("youtube")), of(line))
        // An app's whole name wins.
        val names = setOf("reading week", "2048 plus")
        fun app(line: String) = UsageWords.of(line.split(' ')) { it.joinToString(" ") in names }
        assertEquals(Asked.App(listOf("reading", "week")), app("reading week"))
        assertEquals(Asked.App(listOf("2048", "plus")), app("2048 plus"))
    }
}
