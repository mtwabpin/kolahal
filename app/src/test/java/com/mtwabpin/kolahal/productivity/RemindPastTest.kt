// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * `remind past`: the words that ask for the history, and those that are a reminder's text after all,
 * which `remind` then reads as a reminder ([ReminderPhrase]).
 */
class RemindPastTest {
    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 14, 10, 0)
    private val nowMs = now.atZone(zone).toInstant().toEpochMilli()

    private fun of(s: String) = RemindPast.of(ReminderPhrase.words(s))
    private fun read(s: String) = ReminderPhrase.read(ReminderPhrase.words(s), now, nowMs, zone)

    @Test
    fun pastAloneListsThem() {
        assertEquals(RemindPast.List, of("past"))
        assertEquals(RemindPast.List, of("  PAST "))
    }

    @Test
    fun clearAndRmAreItsSubcommands() {
        assertEquals(RemindPast.Clear, of("past clear"))
        assertEquals(RemindPast.Remove(listOf("2")), of("past rm 2"))
        assertEquals(RemindPast.Remove(listOf("#14")), of("past remove #14"))
        assertEquals(RemindPast.Remove(listOf("1", "#14")), of("past rm 1 #14"))
        // No number: the usage says how.
        assertEquals(RemindPast.Remove(emptyList()), of("past rm"))
    }

    /** More words after `past` are a reminder: its text starts with past. */
    @Test
    fun otherWordsAreAReminder() {
        assertNull(of("past due bills at 18:00"))
        assertNull(of("past clear the desk at 18:00"))
        assertNull(of("past rm 3 old files at 18:00"))
        val read = read("past due bills at 18:00") as ReminderPhrase.Good
        assertEquals("past due bills", read.text)
    }

    /** A time first is a reminder, whatever comes after it. */
    @Test
    fun aTimeFirstIsAReminder() {
        assertNull(of("10m past due bills"))
        val read = read("10m past due bills") as ReminderPhrase.Good
        assertEquals("past due bills", read.text)
        assertEquals(nowMs + 10 * 60_000L, read.due.at)
        // `past` alone is no reminder: it has no time, so only the history can read it.
        assertTrue(read("past") is ReminderPhrase.Bad)
    }

    /** A tap on a past one's line puts it in the prompt again, in 10 minutes. */
    @Test
    fun aTapSetsItAgainIn10Minutes() {
        assertEquals("remind 10m call mom", RemindPast.again(PastReminder(1, 7, "call mom", 0)))
    }
}
