// LAST_UPDATED: [2026-12-21 Mon 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * The Reminders window's groups (`gui reminders`): once under Today, Tomorrow or Later by the day it
 * is due, repeating ones under Repeating, soonest first in each, the time on each row, and when a
 * past one went off.
 */
class ReminderGroupsTest {
    private val zone = ZoneId.of("UTC")

    // Monday 14 Dec 2026, 10:00
    private val now = ms(2026, 12, 14, 10, 0)

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun once(id: Long, at: Long) = Reminder(id, at, "r$id")
    private fun every(id: Long, at: Long, rule: String) = Reminder(id, at, "r$id", rule, "19:00")

    private val evening = once(1, ms(2026, 12, 14, 18, 30))
    private val late = once(2, ms(2026, 12, 14, 8, 0)) // due already: its alarm is on its way
    private val missed = once(3, ms(2026, 12, 13, 9, 0)) // the phone was off at its time
    private val tomorrow = once(4, ms(2026, 12, 15, 9, 0))
    private val midnight = once(5, ms(2026, 12, 15, 0, 0))
    private val wednesday = once(6, ms(2026, 12, 16, 0, 0))
    private val nextYear = once(7, ms(2027, 1, 5, 9, 0))
    private val mondays = every(8, ms(2026, 12, 14, 19, 0), "mon")
    private val daily = every(9, ms(2026, 12, 15, 8, 0), "day")
    private val all = listOf(nextYear, mondays, evening, daily, tomorrow, late, wednesday, missed, midnight)

    @Test
    fun onceGoesUnderItsDayAndRepeatingUnderRepeating() {
        assertEquals(
            listOf(
                ReminderGroup.TODAY to listOf(missed, late, evening),
                ReminderGroup.TOMORROW to listOf(midnight, tomorrow),
                ReminderGroup.LATER to listOf(wednesday, nextYear),
                // Under Repeating, even the one due today: Today keeps the ones that fire once.
                ReminderGroup.REPEATING to listOf(mondays, daily),
            ),
            ReminderGroups.of(all, now, zone),
        )
    }

    @Test
    fun aGroupWithNoneIsLeftOut() {
        assertEquals(listOf(ReminderGroup.LATER), ReminderGroups.of(listOf(wednesday), now, zone).map { it.first })
        assertEquals(listOf(ReminderGroup.REPEATING), ReminderGroups.of(listOf(daily), now, zone).map { it.first })
        assertEquals(emptyList<Pair<ReminderGroup, List<Reminder>>>(), ReminderGroups.of(emptyList(), now, zone))
    }

    /** At the same time, the one set first comes first. */
    @Test
    fun theSameTimeKeepsItsOrder() {
        val a = once(20, ms(2026, 12, 14, 18, 30))
        val b = once(21, ms(2026, 12, 14, 18, 30))
        assertEquals(listOf(a, b), ReminderGroups.of(listOf(b, a), now, zone).single().second)
    }

    /** The day turns over at midnight in the phone's zone, not in UTC. */
    @Test
    fun theDayIsThePhones() {
        val delhi = ZoneId.of("Asia/Kolkata")
        // 23:00 UTC on Monday is 04:30 on Tuesday in Delhi.
        val r = once(30, ms(2026, 12, 14, 23, 0))
        assertEquals(ReminderGroup.TODAY, ReminderGroups.groupOf(r, now, zone))
        assertEquals(ReminderGroup.TOMORROW, ReminderGroups.groupOf(r, now, delhi))
    }

    @Test
    fun eachRowHasItsTime() {
        fun label(r: Reminder, clock24: Boolean = true) =
            ReminderGroups.timeLabel(r, ReminderGroups.groupOf(r, now, zone), now, zone, clock24, Locale.ENGLISH)
        assertEquals("18:30", label(evening))
        assertEquals("6:30 PM", label(evening, clock24 = false))
        assertEquals("Sun 13 Dec 09:00", label(missed))
        assertEquals("09:00", label(tomorrow))
        assertEquals("Wed 16 Dec 00:00", label(wednesday))
        assertEquals("Tue 5 Jan 2027 09:00", label(nextYear))
        assertEquals("Today 19:00", label(mondays))
        assertEquals("Tomorrow 08:00", label(daily))
        assertEquals("Mon 21 Dec 19:00", label(every(10, ms(2026, 12, 21, 19, 0), "mon")))
    }

    @Test
    fun aRepeatingOneSaysHowItRepeats() {
        assertEquals("Every Mon", ReminderGroups.repeatLabel(mondays))
        assertEquals("Every day", ReminderGroups.repeatLabel(daily))
        assertEquals("Every Mon and Thu", ReminderGroups.repeatLabel(every(11, now, "mon,thu")))
        assertEquals("On the 15th of every month", ReminderGroups.repeatLabel(every(12, now, "month:15")))
        assertNull(ReminderGroups.repeatLabel(evening))
        // A rule from a newer version, say: no words, and no crash.
        assertNull(ReminderGroups.repeatLabel(every(13, now, "fortnight")))
    }

    /** A past one says the day it went off, by name when it is near, and its clock. */
    @Test
    fun aPastOneSaysWhenItWentOff() {
        fun label(at: Long, clock24: Boolean = true) = ReminderGroups.pastLabel(at, now, zone, clock24, Locale.ENGLISH)
        assertEquals("Today 09:00", label(ms(2026, 12, 14, 9, 0)))
        assertEquals("Yesterday 18:30", label(ms(2026, 12, 13, 18, 30)))
        assertEquals("Sat 12 Dec 09:00", label(ms(2026, 12, 12, 9, 0)))
        assertEquals("Wed 31 Dec 2025 21:00", label(ms(2025, 12, 31, 21, 0)))
        assertEquals("Today 9:00 AM", label(ms(2026, 12, 14, 9, 0), clock24 = false))
    }
}
