// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.ClockWords.Alarm
import com.mtwabpin.kolahal.productivity.ClockWords.Timer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

/** The words after `timer` and `alarm`. */
class ClockWordsTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    // Wednesday 14 October 2026, 14:20
    private val now = LocalDateTime.of(2026, 10, 14, 14, 20)

    private fun timer(s: String) = ClockWords.timer(s.split(" "))
    private fun alarm(s: String) = ClockWords.alarm(s.split(" "), now)
    private fun at(h: Int, m: Int = 0, rule: String? = null, label: String = "") = Alarm.At(LocalTime.of(h, m), rule, label)

    @Test
    fun aTimerAndItsLabel() {
        assertEquals(Timer(300, "tea"), timer("5m tea"))
        assertEquals(Timer(1_500, ""), timer("25"))
        assertEquals(Timer(1_500, "focus"), timer("25 focus"))
        assertEquals(Timer(5_400, ""), timer("1h30m"))
    }

    /** `10 min` is ten minutes, not ten minutes with the label "min"; `1 hour` isn't one minute. */
    @Test
    fun aNumberAndItsUnitApart() {
        assertEquals(Timer(600, "tea"), timer("10 min tea"))
        assertEquals(Timer(3_600, ""), timer("1 hour"))
        assertEquals(Timer(90, ""), timer("90 sec"))
        assertEquals(Timer(5_400, ""), timer("1h 30m"))
        assertEquals(Timer(5_400, "roast"), timer("1 hour 30 minutes roast"))
        assertEquals(Timer(1_800, ""), timer("half an hour"))
        assertEquals(Timer(5_400, ""), timer("1.5 hours"))
        assertEquals(Timer(600, ""), timer("for 10 min"))
        // A number of something else is minutes and a label.
        assertEquals(Timer(600, "5k run"), timer("10 5k run"))
    }

    @Test
    fun theLabelMayComeFirst() {
        assertEquals(Timer(300, "tea"), timer("tea 5m"))
        assertEquals(Timer(600, "soft boiled eggs"), timer("soft boiled eggs 10 min"))
        assertEquals(Timer(600, "pasta"), timer("pasta for 10 min"))
        assertNull(timer("soon"))
        assertNull(timer("tea 5m now"))
    }

    @Test
    fun anAlarmAndItsLabel() {
        assertEquals(at(7, label = "wake up"), alarm("7am wake up"))
        assertEquals(at(18, 45), alarm("18:45"))
        assertEquals(at(7), alarm("7"))
        assertEquals(at(12), alarm("noon"))
        assertEquals(at(6, 30, label = "gym"), alarm("gym 6:30"))
        assertEquals(at(7, label = "wake up"), alarm("wake up at 7"))
        assertNull(alarm("25:00"))
        assertNull(alarm("gym"))
    }

    /** `7 pm` was seven in the morning with the label "pm". */
    @Test
    fun hoursAsPeopleWriteThem() {
        assertEquals(at(19), alarm("7 pm"))
        assertEquals(at(19, label = "film"), alarm("7 pm film"))
        assertEquals(at(7, 30), alarm("730"))
        assertEquals(at(6, 30, label = "gym"), alarm("0630 gym"))
        assertEquals(at(18, 45), alarm("1845"))
        // In eight hours: 22:20.
        assertEquals(at(22, 20), alarm("in 8h"))
        assertEquals(at(14, 50, label = "nap"), alarm("in 30 min nap"))
    }

    @Test
    fun daysThatRepeat() {
        assertEquals(at(7, rule = "weekdays"), alarm("weekdays 7am"))
        assertEquals(at(7, rule = "weekdays", label = "gym"), alarm("every weekday at 7 gym"))
        assertEquals(at(7, rule = "weekdays", label = "gym"), alarm("7am weekdays gym"))
        assertEquals(at(6, 30, rule = "mon,wed"), alarm("mon,wed 6:30"))
        assertEquals(at(6, 30, rule = "mon,wed", label = "gym"), alarm("6:30 on mon,wed gym"))
        assertEquals(at(6, 30, rule = "mon,wed"), alarm("every mon and wed 6:30"))
        assertEquals(at(8, rule = "day"), alarm("daily 8am"))
        assertEquals(at(8, rule = "day"), alarm("8am every day"))
        assertEquals(at(10, rule = "sun"), alarm("sundays 10am"))
        assertEquals(at(9, rule = "day"), alarm("every morning"))
        // No time, and days that aren't days of the week.
        assertNull(alarm("weekdays"))
        assertNull(alarm("every month 1st 9am"))
    }

    /** One day is an alarm when it is the next time the clock shows that; else the clock app can't be given it. */
    @Test
    fun oneDay() {
        assertEquals(at(7), alarm("tomorrow 7am"))
        assertEquals(at(7, label = "flight"), alarm("7am tomorrow flight"))
        assertEquals(at(18), alarm("today 6pm"))
        assertEquals(Alarm.OtherDay(LocalDateTime.of(2026, 10, 15, 18, 0), ""), alarm("tomorrow 6pm"))
        assertEquals(Alarm.OtherDay(LocalDateTime.of(2026, 10, 16, 7, 0), "flight"), alarm("fri 7am flight"))
        assertEquals(Alarm.OtherDay(LocalDateTime.of(2026, 12, 3, 7, 0), ""), alarm("7am dec 3"))
        assertEquals(Alarm.Passed(LocalTime.of(9, 0)), alarm("today 9am"))
        assertEquals(Alarm.OtherDay(LocalDateTime.of(2026, 10, 17, 14, 20), ""), alarm("in 3 days"))
    }
}
