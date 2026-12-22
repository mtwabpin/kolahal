// LAST_UPDATED: [2026-12-23 Wed 02:29]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.productivity.TodoTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** What `todos.add`, `notes.add` and `reminders.add` make of what they are given, and what they refuse. */
class PluginItemsTest {
    private val zone = ZoneId.of("Asia/Tokyo")

    /** Wednesday 23 December 2026. */
    private fun ms(day: Int, hour: Int, minute: Int = 0, second: Int = 0) =
        ZonedDateTime.of(2026, 12, day, hour, minute, second, 0, zone).toInstant().toEpochMilli()

    private val now = ms(23, 10)

    /** A time as a plugin gives it: seconds, with a fraction. */
    private fun seconds(ms: Long) = ms / 1000.0

    private fun error(run: () -> Any?): String = runCatching(run).exceptionOrNull()?.message ?: "no error"

    // ---- todos ----------------------------------------------------------------------------

    @Test
    fun aTodoIsKeptAsItsPageKeepsOne() {
        val t = PluginItems.todo("  Pay the\nwater bill #Home ", mapOf("description" to " by card\nor cash ", "tags" to listOf("bills", "#home"), "pinned" to true), zone)
        assertEquals("Pay the water bill", t.text)
        assertEquals("by card\nor cash", t.description)
        assertEquals(listOf("bills", "home"), t.tags)
        assertTrue(t.pinned)
        assertNull(t.dueDay)
        assertNull(t.dueTime)
        assertFalse(t.remind)
        // Without options, and with the empty tables of both languages.
        for (none in listOf(null, emptyMap<String, Any>(), emptyList<Any>())) assertEquals("Tea", PluginItems.todo("Tea", none, zone).text)
        assertEquals(emptyList<String>(), PluginItems.todo("Tea", mapOf("tags" to emptyMap<String, Any>()), zone).tags)
    }

    @Test
    fun dueIsADayAndATimeOrTheDayAlone() {
        val due = seconds(ms(24, 18, 30, 45))
        val timed = PluginItems.todo("x", mapOf("due" to due), zone)
        assertEquals(LocalDate.of(2026, 12, 24), timed.dueDay)
        assertEquals(LocalTime.of(18, 30), timed.dueTime)
        val day = PluginItems.todo("x", mapOf("due" to due, "allDay" to true), zone)
        assertEquals(LocalDate.of(2026, 12, 24), day.dueDay)
        assertNull(day.dueTime)
        assertTrue(error { PluginItems.todo("x", mapOf("allDay" to true), zone) }.startsWith("todos.add: allDay needs due"))
        assertTrue(error { PluginItems.todo("x", mapOf("due" to "tomorrow"), zone) }.startsWith("todos.add: due must be a number"))
        // Milliseconds, as Date.now() gives them.
        assertTrue(error { PluginItems.todo("x", mapOf("due" to now.toDouble()), zone) }.contains("in seconds, not milliseconds"))
    }

    @Test
    fun aTodoThatCantBeKeptIsAnError() {
        for (blank in listOf("", " \n ", "#home")) assertTrue(blank, error { PluginItems.todo(blank, null, zone) }.startsWith("todos.add: the todo has no text"))
        assertEquals("todos.add: the text must be text", error { PluginItems.todo(null, null, zone) })
        assertEquals("todos.add: the text must be text", error { PluginItems.todo(3.0, null, zone) })
        assertEquals("todos.add: the text is over 4,000 characters", error { PluginItems.todo("a".repeat(4001), null, zone) })
        assertTrue(error { PluginItems.todo("x", mapOf("tags" to "home"), zone) }.startsWith("todos.add: tags must be a list"))
        assertTrue(error { PluginItems.todo("x", mapOf("tags" to listOf("two words")), zone) }.startsWith("todos.add: 'two words' can't be a tag"))
        assertTrue(error { PluginItems.todo("x", mapOf("pinned" to "yes"), zone) }.startsWith("todos.add: pinned must be true or false"))
        // One tag too many, with the one in the text, is said and not dropped.
        val most = (1..TodoTags.MAX).map { "tag$it" }
        assertEquals(most, PluginItems.todo("x", mapOf("tags" to most), zone).tags)
        assertTrue(error { PluginItems.todo("x #more", mapOf("tags" to most), zone) }.startsWith("todos.add: a todo has at most ${TodoTags.MAX} tags"))
    }

    // ---- notes ----------------------------------------------------------------------------

    @Test
    fun aNoteHasItsTitleOnTheFirstLine() {
        assertEquals("Standup\n- one\n- two", PluginItems.note("\n- one\r\n- two\n", mapOf("title" to " Standup ")).text)
        assertEquals("- one", PluginItems.note("- one", null).text)
        assertEquals("Only a title", PluginItems.note("", mapOf("title" to "Only a\ntitle")).text)
        assertTrue(PluginItems.note("x", mapOf("pinned" to true)).pinned)
        assertFalse(PluginItems.note("x", null).pinned)
        assertEquals("notes.add: the note is empty", error { PluginItems.note(" \n ", null) })
        assertEquals("notes.add: the note is over 150,000 characters", error { PluginItems.note("a".repeat(PluginItems.MAX_LONG), mapOf("title" to "b")) })
    }

    // ---- reminders ------------------------------------------------------------------------

    private fun reminder(text: Any?, at: Any?, opts: Any? = null) = PluginItems.reminder(text, at, opts, now, zone)

    @Test
    fun aReminderIsAheadAndOnOneLine() {
        val at = now + 3_600_000
        assertEquals(PluginItems.NewReminder(at, "Water bill"), reminder(" Water\n bill ", seconds(at) + 0.7))
        assertTrue(error { reminder("x", seconds(now)) }.startsWith("reminders.add: that time has passed"))
        // A number of seconds from now, taken for a time.
        assertTrue(error { reminder("x", 3600.0) }.startsWith("reminders.add: that time has passed"))
        assertTrue(error { reminder("x", seconds(now) + 101 * 366 * 86_400.0) }.startsWith("reminders.add: that time is more than 100 years ahead"))
        assertTrue(error { reminder("x", null) }.startsWith("reminders.add: the time must be a number"))
        assertEquals("reminders.add: the reminder has no text", error { reminder("  ", seconds(at)) })
    }

    @Test
    fun oneThatRepeatsStartsAtItsTime() {
        // A time next week that is one of its days: that is the first, not this evening's.
        val r = reminder("Pills", seconds(ms(30, 19)), mapOf("repeats" to "every day"))
        assertEquals("day", r.rule)
        assertEquals("19:00", r.time)
        assertEquals(ms(30, 19), r.at)
        // Wednesday isn't one of its days: Thursday is the first after it.
        assertEquals(ms(24, 19), reminder("Bins", seconds(ms(23, 19)), mapOf("repeats" to "mon,thu")).at)
        for (bad in listOf("often", "every day 9:00", "every", "", 7.0, true)) {
            assertTrue("$bad", error { reminder("x", seconds(ms(30, 19)), mapOf("repeats" to bad)) }.startsWith("reminders.add: repeats can't be read"))
        }
    }

    /** When a reminder that [repeats] first goes off, given the time [from]. Set on 23 December 2026. */
    private fun first(from: LocalDateTime, repeats: String, zone: ZoneId = this.zone): LocalDateTime {
        val at = seconds(from.atZone(zone).toInstant().toEpochMilli())
        val r = PluginItems.reminder("x", at, mapOf("repeats" to repeats), now, zone)
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(r.at), zone)
    }

    private fun nine(year: Int, month: Int, day: Int) = LocalDateTime.of(year, month, day, 9, 0)

    @Test
    fun theFirstTimeIsTheFirstOfItsDaysAtOrAfterTheTime() {
        // A start in a later month, on a day that matches.
        assertEquals(nine(2027, 3, 1), first(nine(2027, 3, 1), "every month 1"))
        assertEquals(nine(2027, 1, 4), first(nine(2027, 1, 4), "every mon"))
        // A Wednesday, a Saturday, and a day later in the same month.
        assertEquals(nine(2027, 1, 11), first(nine(2027, 1, 6), "every mon"))
        assertEquals(nine(2027, 1, 11), first(nine(2027, 1, 9), "every weekday"))
        assertEquals(nine(2027, 1, 15), first(nine(2027, 1, 6), "every month 15"))
        // Short months use their last day, and so does 29 February.
        assertEquals(nine(2027, 2, 28), first(nine(2027, 2, 1), "every month 31"))
        assertEquals(nine(2027, 2, 28), first(nine(2027, 2, 1), "every year 29 feb"))
        assertEquals(nine(2028, 2, 29), first(nine(2028, 2, 28), "every year 29 feb"))
        // Midnight belongs to its own day, and seconds count as the next minute, so that it is never early.
        assertEquals(LocalDateTime.of(2027, 1, 4, 0, 0), first(LocalDateTime.of(2027, 1, 4, 0, 0), "every mon"))
        assertEquals(LocalDateTime.of(2027, 1, 4, 9, 1), first(nine(2027, 1, 4).plusSeconds(30), "every mon"))
    }

    @Test
    fun aClockChangeOnTheFirstNightNeverMakesItEarly() {
        val berlin = ZoneId.of("Europe/Berlin")
        // 31 October 2027: 02:30 comes twice, and the start is the second one.
        val second = ZonedDateTime.ofLocal(LocalDateTime.of(2027, 10, 31, 2, 30), berlin, ZoneOffset.ofHours(1)).toInstant().toEpochMilli()
        val r = PluginItems.reminder("x", seconds(second), mapOf("repeats" to "every day"), now, berlin)
        assertEquals(second, r.at)
        assertEquals("02:30", r.time)
        // 28 March 2027: there is no 02:30, so the first of its days that night is an hour on.
        assertEquals(LocalDateTime.of(2027, 3, 28, 3, 30), first(LocalDateTime.of(2027, 3, 27, 2, 30), "every sun", berlin))
    }

    /** The 100 years count for the day it first goes off, not only for the time given. */
    @Test
    fun theFirstTimeIsInReachToo() {
        val last = seconds(now) + TimeSpec.MAX_DURATION_S - 60
        assertTrue(reminder("x", last).at > now)
        val day = LocalDateTime.ofInstant(Instant.ofEpochMilli((last * 1000).toLong()), zone).minusDays(1).dayOfMonth
        assertTrue(error { reminder("x", last, mapOf("repeats" to "every month $day")) }.startsWith("reminders.add: that time is more than 100 years ahead"))
    }

    @Test
    fun repeatsIsReadAsRemindReadsItAndAsTheListSaysIt() {
        // Friday 25 December 2026.
        val at = LocalDateTime.of(2026, 12, 25, 19, 0)
        val words = mapOf(
            "every day" to "day", "day" to "day", "Every Weekday" to "weekdays", "every weekend" to "weekend",
            "every mon,thu" to "mon,thu", "every mon, thu" to "mon,thu", "every week" to "fri",
            "every month 15" to "month:15", "every month 1st" to "month:1", "every month" to "month:25",
            "every year 3 dec" to "year:12-03", "every year mar 14" to "year:03-14", "every year" to "year:12-25",
        )
        for ((said, rule) in words) assertEquals(said, rule, PluginItems.rule(said, at))
        // The words reminders.list gives can be given back.
        for (rule in listOf("day", "weekdays", "weekend", "mon", "mon,thu", "mon,wed,fri", "month:1", "month:15", "month:31", "year:12-03", "year:02-29")) {
            assertEquals(Repeat.label(rule), rule, PluginItems.rule(Repeat.label(rule), at))
        }
        for (bad in listOf("every month 40", "every year feb 30", "every blue moon", "hourly")) assertNull(bad, PluginItems.rule(bad, at))
    }

    // ---- all three ------------------------------------------------------------------------

    /** A name that is no option is an error that lists them, and so is something that is no table. */
    @Test
    fun anUnknownOptionListsTheOptions() {
        assertEquals("todos.add: no option done\nOptions: description, due, allDay, pinned, tags", error { PluginItems.todo("x", mapOf("done" to true), zone) })
        assertEquals("notes.add: no option tags\nOptions: title, pinned", error { PluginItems.note("x", mapOf("tags" to listOf("a"))) })
        assertEquals("reminders.add: no option repeat\nOptions: repeats", error { reminder("x", seconds(ms(24, 9)), mapOf("repeat" to "day")) })
        assertTrue(error { PluginItems.note("x", "title") }.startsWith("notes.add: its options must be a table/object"))
    }

    /** A secret's value is masked wherever text is kept. */
    @Test
    fun secretsAreMasked() {
        val mask = { s: String -> s.replace("hunter2", "***") }
        val t = PluginItems.todo("a hunter2", mapOf("description" to "b hunter2"), zone, mask)
        assertEquals("a ***", t.text)
        assertEquals("b ***", t.description)
        assertEquals("***\n***", PluginItems.note("hunter2", mapOf("title" to "hunter2"), mask).text)
        assertEquals("***", PluginItems.reminder("hunter2", seconds(ms(24, 9)), null, now, zone, mask).text)
    }
}
