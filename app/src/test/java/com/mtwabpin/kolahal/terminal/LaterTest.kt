// LAST_UPDATED: [2026-12-24 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.productivity.ReminderChoice.TimeChip
import com.mtwabpin.kolahal.productivity.ReminderTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Which lines the sheet's Later is for, the times it offers, and what a reminder of a line keeps. */
class LaterTest {
    private fun entry(kind: LogKind, text: String, vararg ctx: Pair<String, String?>, id: Long = 1) =
        LogEntry(id, 0, kind, null, text, LogContext.of(*ctx))

    private val notif = KolahalNotificationListener.CTX_KEY to "0|x"
    private val app = LogContext.PKG to "com.example.chat"

    @Test
    fun itIsForNotificationsFeedsLinksAndResults() {
        assertTrue(Later.offered(entry(LogKind.SCRIPT, "Sam: Friday?", app, notif)))
        assertTrue(Later.offered(entry(LogKind.SCRIPT, "A story", LogContext.URL to "https://example.com/a")))
        assertTrue(Later.offered(entry(LogKind.OUTPUT, "1. A story", LogContext.URL to "https://example.com/a", LogContext.COMMAND to "feed open 1")))
        assertTrue(Later.offered(entry(LogKind.OUTPUT, "42")))
    }

    @Test
    fun itIsNotForTheRest() {
        assertFalse("a command's echo", Later.offered(entry(LogKind.COMMAND, "echo hi", LogContext.COMMAND to "echo hi")))
        assertFalse("an error", Later.offered(entry(LogKind.ERROR, "No such app")))
        assertFalse("Kolahal's own words", Later.offered(entry(LogKind.INFO, "Launched Maps", app)))
        assertFalse("an app in a list", Later.offered(entry(LogKind.OUTPUT, "Maps", app)))
        assertFalse("a chip in a list", Later.offered(entry(LogKind.OUTPUT, "42", id = -1)))
        assertFalse("a line that fills the prompt", Later.offered(entry(LogKind.OUTPUT, "notes grep", LogContext.COMMAND to "notes grep ")))
        assertFalse("nothing to say", Later.offered(entry(LogKind.OUTPUT, "  ")))
        for (key in listOf(LogContext.TODO, LogContext.REMINDER, LogContext.PAST_REMINDER, LogContext.NOTE, LogContext.EVENT, LogContext.PHONE, LogContext.APPS)) {
            assertFalse(key, Later.offered(entry(LogKind.OUTPUT, "x", key to "1")))
        }
    }

    @Test
    fun theTextIsOnePlainLine() {
        assertEquals("Llat story", Later.text(entry(LogKind.SCRIPT, StyledText.wrap(StyledText.Style.BOLD, "Llat") + "\n  story ")))
        assertEquals(200, Later.text(entry(LogKind.OUTPUT, "a".repeat(5_000))).length)
    }

    @Test
    fun thisEveningIsOfferedOnlyWhileItIsAhead() {
        val day = LocalDateTime.of(2026, 12, 24, 10, 0)
        assertEquals(listOf(TimeChip.IN_1_HOUR, TimeChip.THIS_EVENING, TimeChip.TOMORROW), Later.chips(day))
        assertEquals(listOf(TimeChip.IN_1_HOUR, TimeChip.TOMORROW), Later.chips(day.withHour(19)))
        assertEquals("Remind me this evening 19:00", Later.inFull("This evening 19:00"))
    }

    /** The web link before the app, and nothing else of the line: no command, number or other kind of link. */
    @Test
    fun aReminderKeepsTheLinkOrTheApp() {
        val link = LogContext.of(LogContext.URL to "https://example.com/a")
        assertEquals(link, ReminderTarget.of(LogContext.of(LogContext.URL to "https://example.com/a", app, LogContext.COPY to "x")))
        val chat = LogContext.of(app, LogContext.USER to "0")
        assertEquals(chat, ReminderTarget.of(LogContext.of(app, LogContext.USER to "0")))
        assertNull(ReminderTarget.of(LogContext.of(LogContext.COPY to "x")))
        assertEquals(link, ReminderTarget.read(link.toJson()))
        assertNull(ReminderTarget.read(null))
        assertNull(ReminderTarget.read("not json"))
        assertNull(ReminderTarget.read("""{"url":"tel:5550100","command":"clear all"}"""))
        assertFalse(ReminderTarget.ofPeople(link))
        assertFalse(ReminderTarget.ofPeople(null))
    }

    /** A reminder of somebody's words says so whatever it opens, and still does once it was stored: the lines that repeat its text stay out of backups. */
    @Test
    fun aReminderOfSomebodysWordsKeepsThatMark() {
        val url = LogContext.URL to "https://example.com/a"
        for (mark in listOf(notif, LogContext.PERSONAL to "1", LogContext.PHONE to "5550100")) {
            for (what in listOf(listOf(app), listOf(url), listOf(app, url), emptyList())) {
                val kept = ReminderTarget.of(LogContext.of(*what.toTypedArray(), mark))
                assertTrue("$mark $what", ReminderTarget.ofPeople(kept))
                assertEquals("$mark $what", kept, ReminderTarget.read(kept!!.toJson()))
                assertEquals("$mark $what", what.isNotEmpty(), ReminderTarget.opens(kept))
                // Only the mark: not whose it was, nor the notification.
                assertTrue(kept.values.keys.toString(), kept.values.keys.all { it in setOf("pkg", "url", LogContext.PERSONAL) })
            }
        }
        assertTrue(ReminderTarget.ofPeople(ReminderTarget.of(LogContext.of(app), source = com.mtwabpin.kolahal.calls.CallEvents.SOURCE)))
    }
}
