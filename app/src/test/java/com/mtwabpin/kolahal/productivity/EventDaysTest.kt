// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.EventDays.Part
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The days an event with times covers, and what it takes of each ([EventDays]). */
class EventDaysTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun local(month: Int, day: Int, h: Int, m: Int = 0) =
        LocalDateTime.of(2026, month, day, h, m).atZone(zone).toInstant().toEpochMilli()

    /** Every day from its first to its last, with its part. */
    private fun parts(begin: Long, end: Long): List<Pair<Int, Part>> {
        val last = EventDays.last(begin, end, zone)
        return generateSequence(EventDays.first(begin, zone)) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }
            .map { it.dayOfMonth to EventDays.part(it, begin, end, zone) }.toList()
    }

    @Test
    fun oneDayIsInsideIt() {
        assertEquals(listOf(17 to Part.INSIDE), parts(local(10, 17, 10), local(10, 17, 11)))
        // Its end is exclusive: to midnight is one day.
        assertEquals(listOf(17 to Part.INSIDE), parts(local(10, 17, 20), local(10, 18, 0)))
        // No length, and an end before its start, are the start's day.
        assertEquals(listOf(17 to Part.INSIDE), parts(local(10, 17, 0), local(10, 17, 0)))
        assertEquals(listOf(17 to Part.INSIDE), parts(local(10, 17, 9), local(10, 16, 9)))
    }

    @Test
    fun aLongerOneStartsGoesOnAndEnds() {
        assertEquals(listOf(17 to Part.START, 18 to Part.END), parts(local(10, 17, 22), local(10, 18, 2)))
        assertEquals(
            listOf(17 to Part.START, 18 to Part.WHOLE, 19 to Part.WHOLE, 20 to Part.END),
            parts(local(10, 17, 10), local(10, 20, 14)),
        )
        // Days it takes from midnight to midnight are whole, the first and the last too.
        assertEquals(listOf(17 to Part.WHOLE, 18 to Part.WHOLE), parts(local(10, 17, 0), local(10, 19, 0)))
        assertEquals(listOf(17 to Part.START, 18 to Part.WHOLE), parts(local(10, 17, 10), local(10, 19, 0)))
    }

    /** The clocks go back on 25 October (a day of 25 hours) and forward on 29 March (one of 23). */
    @Test
    fun aDayIsTheOneOnThePhoneWhenTheClocksChange() {
        assertEquals(
            listOf(24 to Part.START, 25 to Part.WHOLE, 26 to Part.END),
            parts(local(10, 24, 23, 30), local(10, 26, 0, 30)),
        )
        assertEquals(
            listOf(28 to Part.START, 29 to Part.WHOLE, 30 to Part.END),
            parts(local(3, 28, 23, 30), local(3, 30, 0, 30)),
        )
    }

    /** The same event is on other days in another time zone. */
    @Test
    fun theDaysAreTheTimeZonesOwn() {
        val begin = local(10, 17, 20)
        val end = local(10, 17, 23)
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(LocalDate.of(2026, 10, 18), EventDays.first(begin, tokyo))
        assertEquals(LocalDate.of(2026, 10, 18), EventDays.last(begin, end, tokyo))
        val york = ZoneId.of("America/New_York")
        assertEquals(LocalDate.of(2026, 10, 17), EventDays.last(begin, end, york))
    }
}
