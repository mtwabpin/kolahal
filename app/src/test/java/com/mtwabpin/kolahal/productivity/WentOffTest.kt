// LAST_UPDATED: [2026-12-25 Fri 00:46]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Where a repeating reminder goes when the phone's clock was ahead and is set back ([WentOff]). */
class WentOffTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun ms(at: String, zone: ZoneId = this.zone): Long = LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli()

    private fun reminder(at: String, rule: String? = "day", time: String? = "09:00") = Reminder(1, ms(at), "pills", rule, time)

    /** The phone's clock says [clock], [minutes] after some moment since its start number [boot]. */
    private fun clocks(clock: String, minutes: Long, boot: Int? = 7) = Clocks(ms(clock), 5_000_000L + minutes * 60_000, boot)

    /** The day and time [r] goes off next, with the clock at [now]. */
    private fun next(r: Reminder, went: WentOff?, now: Clocks): String {
        val at = WentOff.afterClockBack(r, went, now, zone)?.at ?: r.at
        return Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime().toString()
    }

    @Test
    fun fiveDaysAheadAndBackItGoesOffOnTheRealDay() {
        // On the 25th at 10:00 the clock went to the 30th: the 26th's went off at once. Five minutes later it is right again.
        val went = WentOff(ms("2026-12-26T09:00"), clocks("2026-12-30T10:00", 0))
        assertEquals("2026-12-26T09:00", next(reminder("2026-12-31T09:00"), went, clocks("2026-12-25T10:05", 5)))
        // Also when it is due soon, but more than an hour after it went off.
        assertEquals("2026-12-26T09:00", next(reminder("2026-12-31T09:00"), went, clocks("2026-12-26T08:59", 1379)))
    }

    @Test
    fun aYearAheadAndBackItGoesOffOnItsNextDay() {
        val went = WentOff(ms("2026-12-26T09:00"), clocks("2027-12-25T10:00", 0))
        assertEquals("2026-12-26T09:00", next(reminder("2027-12-26T09:00"), went, clocks("2026-12-25T10:01", 1)))
        // Seen only later, such as at the next start.
        assertEquals("2026-12-29T09:00", next(reminder("2027-12-26T09:00"), went, clocks("2026-12-28T12:00", 1, boot = 8)))
        assertEquals("2026-12-28T09:00", next(reminder("2028-01-03T09:00", "mon"), went, clocks("2026-12-25T10:01", 1)))
    }

    @Test
    fun aClockSetBackInStepsMovesItAtEach() {
        // The year is put right first, then the month: the settings change the clock at each.
        var r = reminder("2028-02-26T09:00")
        val went = WentOff(ms("2026-12-26T09:00"), clocks("2028-02-25T10:00", 0))
        val first = WentOff.afterClockBack(r, went, clocks("2027-02-25T10:01", 1), zone)!!
        assertEquals(ms("2027-02-26T09:00"), first.at)
        r = r.copy(at = first.at)
        assertEquals("2026-12-26T09:00", next(r, first.went, clocks("2026-12-25T10:02", 2)))
    }

    @Test
    fun tenMinutesBackItDoesNotGoOffAgainAtOnce() {
        val tomorrow = reminder("2026-12-26T09:00")
        val went = WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 0))
        assertEquals("2026-12-26T09:00", next(tomorrow, went, clocks("2026-12-25T08:52", 2)))
        // Still, when it is asked again: the note stays as it was.
        val back = WentOff.afterClockBack(tomorrow, went, clocks("2026-12-25T08:52", 2), zone)!!
        assertEquals(went, back.went)
        assertEquals("2026-12-26T09:00", next(tomorrow, back.went, clocks("2026-12-25T08:58", 8)))
    }

    @Test
    fun anHourOrMoreAfterItWentOffItGoesOffAgain() {
        val tomorrow = reminder("2026-12-26T09:00")
        val went = WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 0))
        // 59 minutes back, then 60: the time between the two is what the clock went back.
        assertEquals("2026-12-26T09:00", next(tomorrow, went, clocks("2026-12-25T08:06", 5)))
        assertEquals("2026-12-25T09:00", next(tomorrow, went, clocks("2026-12-25T08:05", 5)))
        // Five minutes to nine by the clock, but it went off three hours ago.
        assertEquals("2026-12-25T09:00", next(tomorrow, went, clocks("2026-12-25T08:55", 180)))
    }

    @Test
    fun nothingUnknownHoldsItBack() {
        val tomorrow = reminder("2026-12-26T09:00")
        fun after(then: Int?, now: Int?) = next(
            tomorrow,
            WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 0, then)),
            clocks("2026-12-25T08:52", 2, now),
        )
        assertEquals("2026-12-26T09:00", after(7, 7))
        // The phone was restarted, or doesn't say.
        for ((then, now) in listOf(7 to 8, null to 8, 7 to null, null to null)) assertEquals("$then, $now", "2026-12-25T09:00", after(then, now))
        // What went off was another time's.
        val other = WentOff(ms("2026-12-24T09:00"), clocks("2026-12-25T09:00", 0))
        assertEquals("2026-12-25T09:00", next(tomorrow, other, clocks("2026-12-25T08:52", 2)))
    }

    @Test
    fun aNewZoneHoldsNothingBack() {
        // It went off at 9:00 in Delhi. In London, where it is 3:35, followZone set it for 9:00 the same day.
        val london = ZoneId.of("Europe/London")
        val r = Reminder(1, ms("2026-12-25T09:00", london), "pills", "day", "09:00")
        val went = WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 0))
        assertNull(WentOff.afterClockBack(r, went, clocks("2026-12-25T09:05", 5), london))
    }

    @Test
    fun oneThatDidNotGoOffMeanwhileStays() {
        val now = clocks("2026-12-25T10:00", 60)
        fun stays(r: Reminder, went: WentOff?) = assertNull(WentOff.afterClockBack(r, went, now, zone))
        // A plugin's, that starts in March.
        stays(reminder("2027-03-01T09:00"), null)
        stays(reminder("2027-03-01T09:00"), WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 0)))
        // One that fires once, and one that is due.
        val ahead = WentOff(ms("2026-12-25T09:00"), clocks("2027-12-25T10:00", 0))
        stays(reminder("2027-12-26T09:00", rule = null, time = null), ahead)
        stays(reminder("2026-12-25T09:00"), ahead)
    }

    @Test
    fun aLaterDayChosenOnceTheClockIsRightStays() {
        val went = WentOff(ms("2026-12-26T09:00"), clocks("2027-12-25T10:00", 0))
        val back = WentOff.afterClockBack(reminder("2027-12-26T09:00"), went, clocks("2026-12-25T10:01", 1), zone)!!
        assertNull(WentOff.afterClockBack(reminder("2027-01-10T09:00"), back.went, clocks("2026-12-25T18:00", 480), zone))
    }

    @Test
    fun itIsKeptAsText() {
        for (boot in listOf(7, null)) {
            val went = WentOff(ms("2026-12-25T09:00"), clocks("2026-12-25T09:00", 3, boot))
            assertEquals(went, WentOff.read(went.write()))
        }
        for (bad in listOf(null, "", "x", "1;2", "1;2;x;4")) assertNull(bad, WentOff.read(bad))
    }
}
