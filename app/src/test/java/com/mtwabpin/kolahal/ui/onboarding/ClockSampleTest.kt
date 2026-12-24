// LAST_UPDATED: [2026-12-24 Thu 20:27]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.onboarding

import com.mtwabpin.kolahal.terminal.WorldClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The tour's sample of `date tokyo london` ([clockSample]) is what the command answers in the phone's own zone. */
class ClockSampleTest {
    /** Midday in London, in winter: 21:00 in Tokyo. */
    private val noon = Instant.parse("2026-12-24T12:00:00Z")

    private fun details(zone: String, now: Instant = noon, clock24: Boolean = true) =
        clockSample(now, ZoneId.of(zone), clock24, Locale.UK).map { it.detail.replace('\u202f', ' ') }

    @Test
    fun itFollowsTheZone() {
        assertEquals(listOf("21:00 · 3h 30m ahead", "12:00 · 5h 30m behind"), details("Asia/Kolkata"))
        assertEquals(listOf("21:00 · 14h ahead", "12:00 · 5h ahead"), details("America/New_York"))
    }

    @Test
    fun aPlaceAsHereSaysSo() {
        assertEquals(listOf("21:00 · 9h ahead", "12:00 · same time"), details("Europe/London"))
        assertEquals(listOf("21:00 · same time", "12:00 · 9h behind"), details("Asia/Seoul"))
    }

    /** It is another day there: the day is said, after midnight and before it. */
    @Test
    fun anotherDayIsSaid() {
        assertEquals(
            listOf("05:00 Fri 25 Dec · 17h ahead", "20:00 · 8h ahead"),
            details("America/Los_Angeles", Instant.parse("2026-12-24T20:00:00Z")),
        )
        assertEquals(
            listOf("21:00 Thu 24 Dec · 5h behind", "12:00 Thu 24 Dec · 14h behind"),
            details("Pacific/Kiritimati"),
        )
    }

    /** London's summer time counts: the difference isn't the same all year. */
    @Test
    fun summerTimeCounts() =
        assertEquals("13:00 · 4h 30m behind", details("Asia/Kolkata", Instant.parse("2026-07-24T12:00:00Z"))[1])

    /** The sample's places are those the command finds by the words on the line over it. */
    @Test
    fun thePlacesAreTheCommands() {
        val here = ZoneId.of("America/New_York")
        val command = WorldClock.parse(listOf("tokyo", "london"))!!.map { WorldClock.line(it, noon, here, false, Locale.US) }
        assertEquals(command, clockSample(noon, here, false, Locale.US))
    }
}
