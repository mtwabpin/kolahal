// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** What the Rules page and the log say about a rule. */
class RuleWordsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
    private fun ran(at: LocalDateTime?, clock24: Boolean = true) =
        RuleWords.ran(at?.let(::ms), ms(LocalDateTime.of(2027, 1, 2, 20, 0)), zone, clock24, Locale.ENGLISH)

    private val rides = Rule(1, RuleEvent(RuleKind.NOTIFICATION, RuleApp("com.example.rides", "Rides"), "arriving"), "ring normal")

    @Test
    fun whenItLastRan() {
        assertEquals("Not run yet", ran(null))
        assertEquals("Ran today 19:15", ran(LocalDateTime.of(2027, 1, 2, 19, 15)))
        assertEquals("Ran today 7:15 PM", ran(LocalDateTime.of(2027, 1, 2, 19, 15), clock24 = false))
        assertEquals("Ran yesterday 09:00", ran(LocalDateTime.of(2027, 1, 1, 9, 0)))
        assertEquals("Ran Tue 22 Dec 2026 09:00", ran(LocalDateTime.of(2026, 12, 22, 9, 0)))
    }

    @Test
    fun aFullHourIsShort() {
        assertEquals("10 PM", RuleWords.clock(LocalTime.of(22, 0), false, Locale.ENGLISH))
        assertEquals("10:30 PM", RuleWords.clock(LocalTime.of(22, 30), false, Locale.ENGLISH))
        assertEquals("22:00", RuleWords.clock(LocalTime.of(22, 0), true, Locale.ENGLISH))
    }

    @Test
    fun whatTheLogSays() {
        assertEquals("Added rule: a headset connects", RuleWords.added(Rule(on = RuleEvent(RuleKind.HEADSET), run = "open music"), true))
        assertEquals("Added rule: a notification from Rides with \"arriving\"", RuleWords.added(rides, true))
        assertEquals("Added rule: Do Not Disturb goes on", RuleWords.added(Rule(on = RuleEvent(RuleKind.DND_ON), run = "torch on"), true))
        assertEquals(
            "Deleted rule: the phone starts charging, after 22:00",
            RuleWords.deleted(Rule(on = RuleEvent(RuleKind.CHARGER), run = "dnd on", hours = Hours(LocalTime.of(22, 0))), true),
        )
    }

    /** Copy gives the rule as typed. A line with words out of a notification stays out of backups. */
    @Test
    fun theLineAboutARule() {
        val said = RuleWords.context(rides)
        assertEquals("when notification from rides has \"arriving\": ring normal", said.copy)
        assertEquals("1", said.values[LogContext.PERSONAL])
        assertNull(RuleWords.context(Rule(on = RuleEvent(RuleKind.HEADSET), run = "open music")).values[LogContext.PERSONAL])
    }

    /** A feed's name and password never reach the log. */
    @Test
    fun aFeedsLoginStaysOutOfTheLog() {
        val feed = Rule(1, RuleEvent(RuleKind.WIFI), "torch on && rss https://me:secret@example.com/feed")
        assertEquals("torch on && rss https://example.com/feed", RuleWords.command(feed))
        assertNull(RuleWords.copied(feed))
        assertNull(RuleWords.context(feed).values[LogContext.COPY])
        val note = Rule(1, RuleEvent(RuleKind.WIFI), "note write to me@example.com")
        assertEquals("note write to me@example.com", RuleWords.command(note))
        assertEquals("when wifi: note write to me@example.com", RuleWords.copied(note))
    }
}
