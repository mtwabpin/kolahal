// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.commands.Answers.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Lines the prompt answers without a command. */
class AnswersTest {
    private fun of(s: String) = Answers.of(s, LocalDate.of(2026, 12, 23))

    @Test
    fun sums() {
        for (line in listOf(
            "5+3", "12*7", "2^10", "(2+3)*4", "3x4", "15% of 80", "20% off 80", "sqrt(2)", "sqrt 2", "1/0", "0xff", "5!", "1000-250",
            "5 km in mi", "5 km", "72 f to c", "5'10\" in cm", "a mile in km", "how many cm in a foot", "18:00 - 9:30", "14/3",
        )) assertEquals(line, Kind.SUM, of(line))
    }

    @Test
    fun money() {
        for (line in listOf("100 usd in eur", "$100", "€20 in inr", "100 dollars", "usd to inr", "50 eur")) assertEquals(line, Kind.MONEY, of(line))
    }

    @Test
    fun days() {
        for (line in listOf("days until 14 march", "how long until christmas?", "what day is next fri", "2027-03-14")) assertEquals(line, Kind.DAY, of(line))
    }

    @Test
    fun phoneNumbers() {
        for (line in listOf("555-1234", "+1 555 123 4567", "9876543210", "98765 43210", "(555) 123-4567", "+15551234567")) {
            assertEquals(line, Kind.PHONE, of(line))
        }
    }

    /** Names of apps and commands, and words with a number, stay what they are: not found. */
    @Test
    fun everythingElse() {
        for (line in listOf(
            "5", "2048", "1,000", "1.1.1", "123 456", "maps", "foo bar", "pi", "e", "go to sleep", "try 3", "all 5", "top 10", "level 5 boss", "mp3 cutter",
            "play 3 songs in a row", "wifi on", "math.random(6)", "x", "",
        )) assertNull(line, of(line))
    }

    /** A page pasted into the prompt is read again at each key, on the main thread. A long sum is still answered. */
    @Test(timeout = 10_000)
    fun aLongTextIsReadAtOnce() {
        assertNull(of("Dinner for 2 in the old town, then a walk to the river. ".repeat(3_000)))
        assertNull(of("1,2;".repeat(40_000)))
        assertEquals(Kind.SUM, of(List(200) { "12" }.joinToString(" + ")))
    }
}
