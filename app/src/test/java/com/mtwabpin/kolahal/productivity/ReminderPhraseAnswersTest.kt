// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** What `ReminderPhrase` reads with Lab's Answers ([Lab.Feature.ANSWERS]). ReminderPhraseTest has what it reads without. */
class ReminderPhraseAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private val zone = ZoneId.of("UTC")

    // Monday 14 Dec 2026, 10:00

    private val now = LocalDateTime.of(2026, 12, 14, 10, 0)

    private val nowMs = ms(now)

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    private fun read(s: String) = ReminderPhrase.read(ReminderPhrase.words(s), now, nowMs, zone)

    private fun good(s: String) = read(s) as ReminderPhrase.Good

    /** Times at the end that aren't a clock time: parts of the day, and days by other names. */
    @Test
    fun otherTimesAfterTheText() {
        fun at(s: String) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(good(s).due.at), zone)
        fun dec(d: Int, h: Int) = LocalDateTime.of(2026, 12, d, h, 0)
        assertEquals(dec(14, 20), at("take the bins out tonight"))
        assertEquals("take the bins out", good("take the bins out tonight").text)
        assertEquals(dec(14, 18), at("call mom this evening"))
        assertEquals(dec(18, 18), at("party fri evening"))
        assertEquals("party", good("party fri evening").text)
        assertEquals(dec(14, 18), at("call mom 6 pm"))
        assertEquals("call mom", good("call mom 6 pm").text)
        assertEquals(dec(21, 9), at("dentist next week"))
        assertEquals(dec(15, 9), at("call mom in the morning"))
        // Not tomorrow, with "day after" left in the text.
        assertEquals(dec(16, 9), at("call mom day after tomorrow"))
        assertEquals("call mom", good("call mom the day after tomorrow").text)
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("read the news in the end"))
    }

    /** `remind me to …`: the words people say around a reminder aren't its text. */
    @Test
    fun meAndTo() {
        fun said(s: String) = (ReminderPhrase.read(ReminderPhrase.withoutMe(ReminderPhrase.words(s)), now, nowMs, zone) as ReminderPhrase.Good).text
        assertEquals("call mom", said("me to call mom at 6pm"))
        assertEquals("call mom", said("me at 6pm to call mom"))
        assertEquals("call mom", said("me in 20 min to call mom"))
        assertEquals("call mom", said("tomorrow 9:00 to call mom"))
        assertEquals("to do list", said("tomorrow 9:00 to do list"))
        assertEquals(listOf("me"), ReminderPhrase.withoutMe(listOf("me")))
        assertEquals(listOf("meet", "Ann"), ReminderPhrase.withoutMe(listOf("meet", "Ann")))
    }
}
