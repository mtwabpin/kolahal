// LAST_UPDATED: [2026-12-23 Wed 19:32]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The table of [DueTimes], case by case, on a phone of the test's own: its clock, its zone, its alarms and
 * what is stored. Each due moment runs once, never twice and never not at all.
 */
class DueTimesTest {
    /**
     * A phone with one plugin. [start] is a local time, "2026-12-01T06:00". It does what [ScriptScheduler]
     * does with the store and the alarms.
     */
    private class Phone(start: String, vararg times: String, var zone: ZoneId = ZoneId.of("Europe/Berlin")) {
        private var wanted = times.toList().sorted()
        private var stored: String? = null
        val alarms = mutableMapOf<String, Long>()

        /** The runs, as "07:00 at 01T07:00": the daily time, and the day and time it ran. */
        val runs = mutableListOf<String>()
        var now = ms(start)

        init {
            sync()
        }

        fun ms(local: String): Long = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

        private fun keep(times: List<DailyTime>) {
            stored = DueTimes.write(times)
            for (t in times) alarms[t.time] = DueTimes.due(t, zone)
        }

        /** Home sets everything again: at its start, every few hours, after a change of the clock or the times. */
        fun sync() {
            alarms.keys.retainAll(wanted.toSet())
            keep(DueTimes.follow(DueTimes.read(stored, now), wanted, now))
        }

        fun edit(vararg times: String) {
            wanted = times.toList().sorted()
            sync()
        }

        /** The alarm's receiver. */
        fun alarm() {
            val (due, times) = DueTimes.claim(DueTimes.follow(DueTimes.read(stored, now), wanted, now), now, zone)
            keep(times)
            due.forEach { runs += "$it at ${LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).toString().substring(8, 16)}" }
        }

        /** Time goes by until [local]. Each alarm goes off [late] minutes after its time. */
        fun until(local: String, late: Int = 0) {
            val end = ms(local)
            while (true) {
                val (time, at) = alarms.minByOrNull { it.value } ?: break
                val goesOff = maxOf(now, at + late * 60_000L)
                if (goesOff > end) break
                now = goesOff
                alarms -= time
                alarm()
            }
            now = end
        }

        /** The phone is off until [local]: the alarms are gone, and its start sets them again. */
        fun offUntil(local: String) {
            alarms.clear()
            now = ms(local)
            sync()
        }

        /** The clock is set to [local], which Android tells home. The alarms stand on the clock. */
        fun clockTo(local: String) {
            now = ms(local)
            sync()
        }

        fun zoneTo(id: String) {
            zone = ZoneId.of(id)
            sync()
        }
    }

    private fun check(phone: Phone, vararg runs: String) = assertEquals(runs.toList(), phone.runs)

    @Test
    fun anExactAlarmRunsOnceADay() = Phone("2026-12-01T06:00", "07:00", "23:00").run {
        until("2026-12-03T06:00")
        check(this, "07:00 at 01T07:00", "23:00 at 01T23:00", "07:00 at 02T07:00", "23:00 at 02T23:00")
    }

    @Test
    fun aLateAlarmRunsOnceADay() = Phone("2026-12-01T06:00", "07:00").run {
        until("2026-12-03T06:00", late = 50)
        check(this, "07:00 at 01T07:50", "07:00 at 02T07:50")
    }

    /** Home is opened between the time and its late alarm. The moment stays due, and Android sends the alarm at once. */
    @Test
    fun homeOpenedBeforeALateAlarmKeepsTheRun() = Phone("2026-12-01T06:00", "07:00").run {
        until("2026-12-01T07:20", late = 50)
        sync()
        assertEquals(ms("2026-12-01T07:00"), alarms["07:00"])
        until("2026-12-02T06:00")
        check(this, "07:00 at 01T07:20")
    }

    /** The late alarm starts home's process, which sets everything again while the receiver is at work, in either order. */
    @Test
    fun aSyncBesideTheAlarmRunsItOnce() {
        for (syncFirst in listOf(true, false)) Phone("2026-12-01T06:00", "07:00").run {
            now = ms("2026-12-01T07:20")
            if (syncFirst) sync()
            alarm()
            if (!syncFirst) sync()
            // The alarm that the sync set again.
            alarm()
            assertEquals(ms("2026-12-02T07:00"), alarms["07:00"])
            check(this, "07:00 at 01T07:20")
        }
    }

    /** An alarm a moment early counts, and one that has nothing due runs nothing. */
    @Test
    fun anEarlyAlarm() = Phone("2026-12-01T06:00", "07:00").run {
        now = ms("2026-12-01T06:30")
        alarm()
        check(this)
        now = ms("2026-12-01T07:00") - 500
        alarm()
        assertEquals(1, runs.size)
        assertEquals(ms("2026-12-02T07:00"), alarms["07:00"])
    }

    @Test
    fun aRestart() {
        // Not over its time.
        Phone("2026-12-01T06:00", "07:00").run {
            offUntil("2026-12-01T06:05")
            until("2026-12-02T06:00")
            check(this, "07:00 at 01T07:00")
        }
        // Over its time: late, once.
        Phone("2026-12-01T06:00", "07:00").run {
            offUntil("2026-12-01T09:00")
            offUntil("2026-12-01T09:10")
            until("2026-12-02T08:00")
            check(this, "07:00 at 01T09:10", "07:00 at 02T07:00")
        }
        // After it ran.
        Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:01")
            offUntil("2026-12-01T07:05")
            until("2026-12-02T06:00")
            check(this, "07:00 at 01T07:00")
        }
    }

    /** Both times passed while the phone was off: in the order they were due, not in the order of the clock. */
    @Test
    fun offOverSeveralTimes() {
        Phone("2026-12-01T22:00", "07:00", "23:00").run {
            offUntil("2026-12-02T08:00")
            until("2026-12-02T22:00")
            check(this, "23:00 at 02T08:00", "07:00 at 02T08:00")
        }
        // Days later: each once.
        Phone("2026-12-01T22:00", "07:00", "23:00").run {
            offUntil("2026-12-06T08:00")
            until("2026-12-06T22:00")
            check(this, "23:00 at 06T08:00", "07:00 at 06T08:00")
        }
    }

    @Test
    fun theClockGoesForward() {
        Phone("2026-12-01T06:00", "07:00").run {
            clockTo("2026-12-01T10:00")
            until("2026-12-02T08:00")
            check(this, "07:00 at 01T10:00", "07:00 at 02T07:00")
        }
        Phone("2026-12-01T06:00", "07:00").run {
            clockTo("2026-12-01T06:30")
            until("2026-12-01T08:00")
            check(this, "07:00 at 01T07:00")
        }
    }

    @Test
    fun theClockGoesBack() {
        // A few seconds, as the network corrects it, and an hour: the moment is done.
        for (back in listOf("06:59:55", "06:00")) Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:00")
            clockTo("2026-12-01T$back")
            until("2026-12-02T08:00")
            check(this, "07:00 at 01T07:00", "07:00 at 02T07:00")
        }
        // Set at 12:00, and the clock goes back before a moment that never ran.
        Phone("2026-12-01T12:00", "07:00").run {
            clockTo("2026-12-01T06:00")
            until("2026-12-01T08:00")
            check(this, "07:00 at 01T07:00")
        }
        // A week ahead for a while: the days in between run as ever.
        Phone("2026-12-01T06:00", "07:00").run {
            clockTo("2026-12-08T06:00")
            until("2026-12-08T07:30")
            clockTo("2026-12-01T08:00")
            until("2026-12-04T06:00")
            assertEquals(listOf("07:00 at 02T07:00", "07:00 at 03T07:00"), runs.takeLast(2))
        }
    }

    /** A phone whose battery ran out may start in 1970 until the network tells it the time. */
    @Test
    fun aWrongClockAtAStart() {
        for ((right, expected) in listOf(
            "2026-12-01T07:10" to listOf("07:00 at 01T07:00", "07:00 at 02T07:00"),
            // Another moment passed meanwhile.
            "2026-12-02T07:30" to listOf("07:00 at 01T07:00", "07:00 at 02T07:30"),
        )) Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:05")
            offUntil("1970-01-02T00:00")
            sync()
            clockTo(right)
            until("2026-12-03T06:00")
            assertEquals(right, expected, runs)
        }
        // It stays wrong: the plugin runs by the clock there is.
        Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:05")
            offUntil("1970-01-02T00:00")
            until("1970-01-03T08:00")
            check(this, "07:00 at 01T07:00", "07:00 at 02T07:00", "07:00 at 03T07:00")
        }
    }

    @Test
    fun theZoneChanges() {
        // East, past the time: 06:30 in Berlin is 07:30 in Athens.
        Phone("2026-12-01T05:00", "07:00").run {
            until("2026-12-01T06:30")
            zoneTo("Europe/Athens")
            until("2026-12-02T08:00")
            check(this, "07:00 at 01T07:30", "07:00 at 02T07:00")
        }
        // East, after it ran.
        Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:30")
            zoneTo("Europe/Athens")
            until("2026-12-02T08:00")
            check(this, "07:00 at 01T07:00", "07:00 at 02T07:00")
        }
        // West, after it ran: 07:30 in Berlin is 06:30 in London, where 07:00 is still to come.
        Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T07:30")
            zoneTo("Europe/London")
            until("2026-12-02T06:00")
            check(this, "07:00 at 01T07:00", "07:00 at 01T07:00")
        }
        // West, before it ran.
        Phone("2026-12-01T06:00", "07:00").run {
            until("2026-12-01T06:30")
            zoneTo("Europe/London")
            until("2026-12-02T06:00")
            check(this, "07:00 at 01T07:00")
        }
    }

    /** Berlin's clocks go back at 03:00 on 25 October 2026 and forward at 02:00 on 28 March 2027. */
    @Test
    fun theClocksChangeForSummerAndWinter() {
        Phone("2026-10-24T12:00", "02:30", "07:00").run {
            until("2026-10-26T12:00")
            check(this, "02:30 at 25T02:30", "07:00 at 25T07:00", "02:30 at 26T02:30", "07:00 at 26T07:00")
        }
        Phone("2027-03-27T12:00", "02:30", "07:00").run {
            until("2027-03-29T12:00")
            check(this, "02:30 at 28T03:30", "07:00 at 28T07:00", "02:30 at 29T02:30", "07:00 at 29T07:00")
        }
    }

    @Test
    fun theTimesAreEdited() {
        // Added after its time: tomorrow. Added before it: today. The one that stays keeps its moment, also when it is due.
        Phone("2026-12-01T06:00", "07:00").run {
            now = ms("2026-12-01T07:20")
            edit("07:00", "07:10", "08:00")
            until("2026-12-01T09:00")
            check(this, "07:00 at 01T07:20", "08:00 at 01T08:00")
            assertEquals(ms("2026-12-02T07:10"), alarms["07:10"])
        }
        // Removed while it was due: it doesn't run. Set again: from then on.
        Phone("2026-12-01T06:00", "07:00").run {
            now = ms("2026-12-01T07:20")
            edit("08:00")
            assertEquals(setOf("08:00"), alarms.keys)
            alarm()
            edit("07:00", "08:00")
            until("2026-12-02T07:30")
            check(this, "08:00 at 01T08:00", "07:00 at 02T07:00")
        }
    }

    /** What Kolahal up to 1.15 stored holds only the times. They go on from now. */
    @Test
    fun whatAnOlderVersionStored() {
        val now = 1_790_000_000_000
        assertEquals(listOf(DailyTime("07:00", now), DailyTime("23:00", now)), DueTimes.read("07:00,23:00", now))
        assertEquals(emptyList<DailyTime>(), DueTimes.read("", now))
        assertEquals(emptyList<DailyTime>(), DueTimes.read(null, now))
        val kept = listOf(DailyTime("07:00", 5, ran = true, later = 7), DailyTime("23:00", 6))
        assertEquals(kept, DueTimes.read(DueTimes.write(kept), now))
    }
}
