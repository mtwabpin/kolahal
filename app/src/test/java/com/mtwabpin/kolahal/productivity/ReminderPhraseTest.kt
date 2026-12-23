// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * The words after `remind`, as the command and the Reminders window's fields read them, and the
 * words the Edit sheet's When field starts with.
 */
class ReminderPhraseTest {
    private val zone = ZoneId.of("UTC")

    // Monday 14 Dec 2026, 10:00
    private val now = LocalDateTime.of(2026, 12, 14, 10, 0)
    private val nowMs = ms(now)

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private fun read(s: String) = ReminderPhrase.read(ReminderPhrase.words(s), now, nowMs, zone)
    private fun good(s: String) = read(s) as ReminderPhrase.Good
    private fun readWhen(s: String) = ReminderPhrase.readWhen(ReminderPhrase.words(s), now, nowMs, zone)

    @Test
    fun aReminderIsATimeAndItsText() {
        val soon = good("in 20 min call mom")
        assertEquals("call mom", soon.text)
        assertEquals(nowMs + 20 * 60_000L, soon.due.at)
        assertTrue(soon.due.relative)
        assertNull(soon.due.rule)

        val morning = good("  tomorrow   9:00 call  mom ")
        assertEquals("call mom", morning.text)
        assertEquals(ms(LocalDateTime.of(2026, 12, 15, 9, 0)), morning.due.at)
        assertFalse(morning.due.relative)

        val bins = good("every mon 19:00 bins")
        assertEquals("bins", bins.text)
        assertEquals("mon", bins.due.rule)
        assertEquals("19:00", bins.due.time)
        assertEquals(ms(LocalDateTime.of(2026, 12, 14, 19, 0)), bins.due.at)
    }

    /** The time may come last, after the text: only when the last words are a time and nothing else. */
    @Test
    fun aTimeMayComeAfterTheText() {
        val soon = good("call mom in 20 min")
        assertEquals("call mom", soon.text)
        assertEquals(nowMs + 20 * 60_000L, soon.due.at)
        assertTrue(soon.due.relative)
        assertEquals(2, soon.due.from)
        assertEquals(3, soon.due.consumed)

        val gym = good("gym fri 8am")
        assertEquals("gym", gym.text)
        assertEquals(ms(LocalDateTime.of(2026, 12, 18, 8, 0)), gym.due.at)

        val bins = good("put the bins out every mon 19:00")
        assertEquals("put the bins out", bins.text)
        assertEquals("mon", bins.due.rule)
        assertEquals(4, bins.due.from)

        // The longest end that is a time: `tomorrow 9:00`, not `9:00` alone.
        val bank = good("call the bank tomorrow 9:00")
        assertEquals("call the bank", bank.text)
        assertEquals(ms(LocalDateTime.of(2026, 12, 15, 9, 0)), bank.due.at)

        // A time at the start still comes first, and its words are never read again at the end.
        assertEquals(0, good("in 20 min call mom at 5").due.from)
        // Words that only look like a time at the end aren't one.
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("buy 2 tickets"))
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("call mom in 2"))
    }

    /**
     * At the end, a time starts with in, at, on or every, is today, tomorrow or tonight, or holds a
     * clock time: a day's name alone at the end stays text.
     */
    @Test
    fun aDayAloneAtTheEndStaysText() {
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("dry clothes in the sun"))
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("pack for sat"))
        val onFri = good("gym on fri")
        assertEquals("gym", onFri.text)
        assertEquals(1, onFri.due.from)
        assertEquals("call mom", good("call mom tomorrow").text)
        assertTrue(ReminderPhrase.endsWithATime(listOf("fri", "8am")))
        assertTrue(ReminderPhrase.endsWithATime(listOf("dec", "3", "18:30")))
        assertFalse(ReminderPhrase.endsWithATime(listOf("sun")))
        assertFalse(ReminderPhrase.endsWithATime(listOf("page", "5")))
    }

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

    @Test
    fun wordsThatArentAReminderSayWhy() {
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE), read("call mom"))
        assertEquals(ReminderPhrase.Bad(ReminderPhrase.USAGE_EVERY), read("every blue moon call mom"))
        val missing = read("in 20 min") as ReminderPhrase.Bad
        assertEquals("Reminder text missing\nType it after the time: remind in 20 min <text>", missing.message)
    }

    /** A time the user typed before 6:00 is asked about first; a duration never is. */
    @Test
    fun theSmallHoursAreAskedAbout() {
        assertTrue(good("tomorrow 2:00 tickets").due.askFirst)
        assertFalse(good("tomorrow 9:00 tickets").due.askFirst)
        val late = LocalDateTime.of(2026, 12, 14, 23, 50)
        val nap = ReminderPhrase.read(ReminderPhrase.words("in 20 min x"), late, ms(late), zone) as ReminderPhrase.Good
        assertFalse(nap.due.askFirst)
    }

    /** The Edit sheet's When field holds a time alone: every word must be part of it. */
    @Test
    fun whenAloneTakesEveryWord() {
        assertEquals(ms(LocalDateTime.of(2026, 12, 15, 9, 0)), readWhen("tomorrow 9:00")?.at)
        assertEquals(nowMs + 20 * 60_000L, readWhen("in 20 min")?.at)
        assertEquals("weekdays", readWhen("every weekday 7:30")?.rule)
        assertNull(readWhen("tomorrow 9:00 call"))
        assertNull(readWhen("whenever"))
        assertNull(readWhen(""))
        assertNull(readWhen("every blue moon"))
    }

    @Test
    fun whatItUnderstood() {
        val clock24 = true
        assertEquals(
            "Tomorrow 09:00, in 23h",
            ReminderPhrase.said(good("tomorrow 9:00 x").due, nowMs, zone, clock24, Locale.ENGLISH),
        )
        assertEquals("10:20 AM, in 20m", ReminderPhrase.said(good("in 20 min x").due, nowMs, zone, false, Locale.ENGLISH))
        assertEquals(
            "19:00, in 9h, then every Mon",
            ReminderPhrase.said(good("every mon 19:00 bins").due, nowMs, zone, clock24, Locale.ENGLISH),
        )
    }

    /** The When field starts with words that read as the reminder's own time, in either clock. */
    @Test
    fun theWhenWordsReadAsTheReminder() {
        val once = listOf(
            LocalDateTime.of(2026, 12, 14, 18, 30) to "today 18:30",
            LocalDateTime.of(2026, 12, 15, 9, 0) to "tomorrow 09:00",
            LocalDateTime.of(2026, 12, 24, 7, 5) to "24 dec 07:05",
            LocalDateTime.of(2027, 3, 1, 21, 0) to "1 mar 2027 21:00",
        )
        for ((at, words) in once) {
            val r = Reminder(1, ms(at), "x")
            assertEquals(words, ReminderPhrase.whenWords(r, nowMs, zone, clock24 = true))
            for (clock24 in listOf(true, false)) {
                val back = readWhen(ReminderPhrase.whenWords(r, nowMs, zone, clock24))
                assertEquals("$words, clock24 $clock24", ms(at), back?.at)
                assertNull(back?.rule)
            }
        }
        assertEquals("today 6:30pm", ReminderPhrase.whenWords(Reminder(1, ms(LocalDateTime.of(2026, 12, 14, 18, 30)), "x"), nowMs, zone, false))

        val rules = listOf(
            "day" to "every day 19:00",
            "weekdays" to "every weekday 19:00",
            "weekend" to "every weekend 19:00",
            "mon,thu" to "every mon,thu 19:00",
            "month:15" to "every month 15 19:00",
            "year:03-14" to "every year mar 14 19:00",
        )
        val time = LocalTime.of(19, 0)
        for ((rule, words) in rules) {
            val r = Reminder(2, ms(Repeat.next(rule, time, now)), "x", rule, "19:00")
            assertEquals(words, ReminderPhrase.whenWords(r, nowMs, zone, clock24 = true))
            for (clock24 in listOf(true, false)) {
                val back = readWhen(ReminderPhrase.whenWords(r, nowMs, zone, clock24))
                assertNotNull("$words, clock24 $clock24", back)
                assertEquals(words, rule, back!!.rule)
                assertEquals(words, "19:00", back.time)
                assertEquals(words, r.at, back.at)
            }
        }
    }
}
