// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.script.FollowRules.End
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What `follow` makes of a plugin's status line, when its plugin runs again, and when it ends. */
class FollowRulesTest {
    /** The lines the shared plugins set, and what the chip shows for each. */
    @Test
    fun theChipHoldsWhatTheLineIsAbout() {
        val chips = mapOf(
            // football
            "ARS 2–1 CHE · 67'" to "2-1",
            "ARS 0–0 CHE · HT" to "0-0",
            "ARS v CHE · Postponed" to null,
            "Rovers 2 - 1 City, 67'" to "2-1",
            // cricket: the team that bats, also with the series after it
            "NZ 214/3 (33.2 ov) v IND" to "214/3",
            "NZ 185 v IND 42/1 (8.5 ov) · India require 144 runs" to "42/1",
            "IND 42/1 (8.5 ov) v NZ 185/9 (20 ov) · Series 2-1" to "42/1",
            // chess: a move is no score
            "Carlsen–Caruana · 17. b3" to null,
            "Carlsen–Caruana · 17... Be6" to null,
            "Carlsen–Caruana · 17. b2-b3" to null,
            "Carlsen–Caruana · 1-0" to "1-0",
            "Carlsen–Caruana · ½-½" to "½-½",
            // focus
            "Focus until 17:45" to "17:45",
            "Break until 5:45 PM" to "5:45",
            // countdown
            "New year: in 2 days" to "2d",
            "New year: in 1 day" to "1d",
            "New year: in 120 days" to "120d",
            "New year: today" to "today",
            "New year: tomorrow" to "1d",
            "New year: 2 days ago" to null,
            // crypto, weather, aqi, charging
            "BTC 97.3k ▲ 2.1% · ETH 3.4k ▼ 1.0%" to "▲2.1%",
            "Tokyo: ☀️ 25°C" to "25°C",
            "Oslo: -3°C, snow 40%" to "-3°C",
            "Good 42 · Tokyo" to null,
            "Charging since 17:45 (42%)" to "42%",
            "Charging from 45%" to "45%",
        )
        assertEquals(chips, chips.mapValues { FollowRules.chip(it.key) })
    }

    /** Dates, ranges and longer numbers aren't scores, and what doesn't fit is left out whole. */
    @Test
    fun theChipNeverShowsAPartOfANumber() {
        for (text in listOf(
            "Due 2026-12-29", "Due 29/12/2026", "Call 555-1234", "In 2-14 days", "Rain 30-40%", "Up 1,234.5%", "Load 12-25°C",
            "Up 12:34:56", "Up 100.123%", "Takes 5-10 min", "Version 1-2-3", "In 1 week, 2 days", "Nothing", "",
        )) assertNull(text, FollowRules.chip(text))
        assertEquals("102-110", FollowRules.chip("LAL 102-110 BOS"))
        assertEquals("1:02:33", FollowRules.chip("Left: 1:02:33"))
    }

    @Test
    fun aLineInTwoPartsIsTitleAndText() {
        assertEquals("Rovers 2 - 1 City" to "67'", FollowRules.parts("Rovers 2 - 1 City, 67'"))
        assertEquals("ARS 2–1 CHE" to "67'", FollowRules.parts("ARS 2–1 CHE · 67'"))
        // The dot goes before the comma, and only the first one splits.
        assertEquals("NZ 185, all out" to "IND 42/1 · 8.5 ov", FollowRules.parts("NZ 185, all out · IND 42/1 · 8.5 ov"))
        assertEquals("BTC 1,234" to null, FollowRules.parts("BTC 1,234"))
        assertEquals("Focus until 17:45" to null, FollowRules.parts("Focus until 17:45"))
        assertEquals("Focus," to null, FollowRules.parts("Focus, "))
    }

    @Test
    fun itRunsAgainOnceAMinuteAtMost() {
        assertEquals(60, FollowRules.every(10, saver = false))
        assertEquals(600, FollowRules.every(600, saver = false))
        assertEquals(300, FollowRules.every(10, saver = true))
        assertEquals(600, FollowRules.every(600, saver = true))
        // Never run: due now. Then a minute after the last run, however late.
        assertEquals(0, FollowRules.wait(null, 60, 5_000))
        assertEquals(60_000, FollowRules.wait(5_000, 60, 5_000))
        assertEquals(1, FollowRules.wait(5_000, 60, 64_999))
        assertEquals(0, FollowRules.wait(5_000, 60, 900_000))
    }

    @Test
    fun howOftenInWords() {
        assertEquals("Refreshes every minute", FollowRules.everyWords(60))
        assertEquals("Refreshes every 90 seconds", FollowRules.everyWords(90))
        assertEquals("Refreshes every 10 minutes", FollowRules.everyWords(600))
        assertEquals("Refreshes every hour", FollowRules.everyWords(3600))
    }

    private val on = FollowRules.Plugin(on = true, setsStatus = true)
    private val live = StatusLine("football", "ARS 2–1 CHE · 67'", refresh = 30)
    private val over = StatusLine("football", "ARS 3–1 CHE · FT")

    @Test
    fun itEndsWithTheLineThePluginOrTheDay() {
        assertNull(FollowRules.ended(on, live, asked = true, followedMs = 0))
        // A line that never asked for refreshes goes on without them.
        assertNull(FollowRules.ended(on, over, asked = false, followedMs = 0))
        assertEquals(End.DONE, FollowRules.ended(on, over, asked = true, followedMs = 0))
        assertEquals(End.CLEARED, FollowRules.ended(on, null, asked = true, followedMs = 0))
        assertNull(FollowRules.ended(on, live, asked = true, followedMs = FollowRules.LONGEST_MS - 1))
        assertEquals(End.TIME, FollowRules.ended(on, live, asked = true, followedMs = FollowRules.LONGEST_MS))
        // Each of these clears the line too: the plugin is the reason to give.
        assertEquals(End.DELETED, FollowRules.ended(null, null, asked = true, followedMs = 0))
        assertEquals(End.OFF, FollowRules.ended(on.copy(on = false), null, asked = true, followedMs = 0))
        assertEquals(End.NO_STATUS, FollowRules.ended(on.copy(setsStatus = false), null, asked = true, followedMs = 0))
    }

    @Test
    fun theLogSaysWhyItEnded() {
        assertEquals("football ended: Rovers 3 - 1 City\nStopped following", FollowRules.endText(End.DONE, "football", "Rovers 3 - 1 City"))
        assertEquals("Stopped following football\nIt was followed for 8 hours", FollowRules.endText(End.TIME, "football", "x"))
    }
}
