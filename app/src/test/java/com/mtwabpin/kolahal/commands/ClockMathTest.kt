// REVIEWED: no
package com.mtwabpin.kolahal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

/** Sums with times of day and spans. */
class ClockMathTest {
    private fun sum(s: String) = ClockMath.answer(s, LocalTime.of(14, 20, 31))

    @Test
    fun fromOneTimeToAnother() {
        assertEquals("8h 30m", sum("18:00 - 9:30"))
        assertEquals("8h 30m", sum("9:30 to 18:00"))
        assertEquals("over midnight", "8h 25m", sum("22:15 to 6:40"))
        assertEquals("8h 30m", sum("9:30 am to 6 pm"))
        assertEquals("8h 30m", sum("6pm - 9:30am"))
        assertEquals("3h 40m", sum("now until 18:00"))
        assertEquals("0m", sum("9:30 - 9:30"))
    }

    @Test
    fun aTimeAndASpan() {
        assertEquals("11:15", sum("9:30 + 1h45m"))
        assertEquals("11:15 am", sum("9:30am + 1h 45m"))
        assertEquals("01:30", sum("23:00 + 2.5 hours"))
        assertEquals("23:45", sum("0:15 - 30 min"))
        assertEquals("15:50", sum("now + 90 min"))
        assertEquals("07:45", sum("5:30 + 2:15"))
        assertEquals("12:30 pm", sum("11 am + 90m"))
    }

    /** 2.05 hours are 7379.999999999999 seconds as a double. */
    @Test
    fun decimalsAreWholeSeconds() {
        assertEquals("2h 13m", sum("2.05h + 10 min"))
        assertEquals("11:33", sum("9:30 + 2.05h"))
        for (n in 1..999) for ((unit, seconds) in listOf("h" to 36, "min" to 60)) {
            val typed = if (unit == "h") "${n / 100}.${"%02d".format(n % 100)}" else "${n / 10}.${n % 10}"
            val expected = if (unit == "h") n * seconds else n * seconds / 10
            assertEquals("$typed $unit", sum("${expected}s + 0s"), sum("$typed $unit + 0s"))
        }
    }

    @Test
    fun spansAlone() {
        assertEquals("2h 35m", sum("1h45m + 50m"))
        assertEquals("55m", sum("1h45m - 50m"))
        assertEquals("-10m", sum("50m - 1h"))
        assertEquals("30h", sum("1 day + 6 hours"))
        assertEquals("1h 5s", sum("1h + 5s"))
        assertEquals("6h 15m", sum("8:00 to 12:15 + 2h"))
    }

    @Test
    fun linesThatAreNoSuchSum() {
        for (line in listOf("18:00", "1h45m", "18 - 9", "2 + 3", "25:00 - 9:00", "9:75 + 1h", "13pm + 1h", "1h - 9:30", "9:30 +", "9:30 + milk", "now", "nowhere + 1h", "5 m + 3", "")) {
            assertNull(line, sum(line))
        }
    }
}
