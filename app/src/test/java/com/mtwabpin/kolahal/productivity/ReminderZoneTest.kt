// LAST_UPDATED: [2026-12-23 Wed 00:32]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Where a repeating reminder goes when the phone's time zone changes ([ReminderScheduler.inZone]). */
class ReminderZoneTest {
    private val nine = LocalTime.of(9, 0)
    private val delhi = ZoneId.of("Asia/Kolkata")
    private val london = ZoneId.of("Europe/London")
    private val auckland = ZoneId.of("Pacific/Auckland")
    private val newYork = ZoneId.of("America/New_York")

    private fun moment(day: String, time: String, zone: ZoneId): Long =
        LocalDateTime.parse("${day}T$time").atZone(zone).toInstant().toEpochMilli()

    /** The local day and time in [to] of a 9:00 reminder for [day] in [from], when the zone changes at [now], a time in [from]. */
    private fun moved(rule: String, day: String, from: ZoneId, to: ZoneId, now: String = "2026-12-23T12:00"): String {
        val nowMs = LocalDateTime.parse(now).atZone(from).toInstant().toEpochMilli()
        val at = ReminderScheduler.inZone(rule, nine, moment(day, "09:00", from), nowMs, to)
        return java.time.Instant.ofEpochMilli(at).atZone(to).toLocalDateTime().toString()
    }

    @Test
    fun theNextTimeIsTheNextOneInTheNewZone() {
        // At 12:00 in Delhi it is 06:30 in London, so today's 9:00 is still to come there.
        assertEquals("2026-12-23T09:00", moved("day", "2026-12-24", delhi, london))
        assertEquals("2026-12-24T09:00", moved("day", "2026-12-24", delhi, london, now = "2026-12-23T20:00"))
        assertEquals("2026-12-28T09:00", moved("mon", "2026-12-28", delhi, london))
    }

    @Test
    fun oneThatStartsLaterKeepsItsFirstDay() {
        for (to in listOf(london, auckland, newYork)) {
            assertEquals("$to", "2027-03-01T09:00", moved("day", "2027-03-01", delhi, to))
            assertEquals("$to", "2027-03-01T09:00", moved("month:1", "2027-03-01", delhi, to))
            // The Monday after next, not the next one.
            assertEquals("$to", "2027-01-04T09:00", moved("mon", "2027-01-04", delhi, to))
        }
    }

    @Test
    fun aZoneFarFromUtcKeepsTheDayToo() {
        assertEquals("2027-03-01T09:00", moved("day", "2027-03-01", auckland, london))
        assertEquals("2027-03-01T09:00", moved("day", "2027-03-01", newYork, auckland))
        assertEquals("2027-03-01T09:00", moved("day", "2027-03-01", ZoneId.of("Pacific/Honolulu"), delhi))
    }
}
