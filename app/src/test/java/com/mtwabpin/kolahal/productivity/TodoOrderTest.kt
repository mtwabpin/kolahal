// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** The todo list's order (pinned, your own, by due day), its due chip's words, and `due` typed after a todo. */
class TodoOrderTest {
    // Monday 14 December 2026.
    private val today = LocalDate.of(2026, 12, 14)

    private fun todo(
        id: Long,
        position: Long,
        pinned: Boolean = false,
        done: Boolean = false,
        day: LocalDate? = null,
        time: LocalTime? = null,
    ) = Todo(id, "t$id", done, dueDay = day, dueTime = time, pinned = pinned, position = position)

    private fun ids(list: List<Todo>) = list.map { it.id }

    /** Custom: the pinned ones first, each group in your order, whatever the ids; the done ones after, as they came. */
    @Test
    fun customPutsThePinnedFirstThenYourOrder() {
        val rows = listOf(
            todo(1, position = 3),
            todo(2, position = 0),
            todo(3, position = 2, pinned = true),
            todo(4, position = 1),
            todo(5, position = 5, pinned = true),
            todo(6, position = 4, done = true),
            todo(7, position = 1, done = true, pinned = true),
        )
        val arranged = TodoOrder.arrange(rows, TodoSort.CUSTOM)
        assertEquals(listOf(3L, 5L, 2L, 4L, 1L, 6L, 7L), ids(arranged))
        // A done todo has the place it would have open: a card keeps a ticked one there.
        val rank = arranged.associate { it.id to it.rank }
        assertEquals(0, rank[7])
        assertEquals(1, rank[3])
        assertEquals(2, rank[5])
        assertTrue(rank.getValue(4) < rank.getValue(6))
    }

    /** Todos from before positions (all 0) keep the order they were added in: by id. */
    @Test
    fun withoutPlacesTheOrderIsTheOrderAdded() {
        val rows = listOf(todo(4, 0), todo(1, 0), todo(6, 0))
        assertEquals(listOf(1L, 4L, 6L), ids(TodoOrder.arrange(rows, TodoSort.CUSTOM)))
    }

    /**
     * By due date: the dated ones first, the earliest (the overdue) first; on one day, the day alone
     * before a time, then by time; the undated ones after, in your order. The pinned ones stay on
     * top, in your order, whatever their days.
     */
    @Test
    fun byDueDatePutsTheOverdueFirstAndTheUndatedLast() {
        val rows = listOf(
            todo(1, position = 0),
            todo(2, position = 1, day = today.plusDays(1)),
            todo(3, position = 2, day = today, time = LocalTime.of(18, 30)),
            todo(4, position = 3, day = today.minusDays(2)),
            todo(5, position = 4, day = today),
            todo(6, position = 5, day = today, time = LocalTime.of(9, 0)),
            todo(7, position = 6),
            todo(8, position = 7, pinned = true, day = today.plusDays(9)),
            todo(9, position = 8, pinned = true),
        )
        assertEquals(
            listOf(8L, 9L, 4L, 5L, 6L, 3L, 2L, 1L, 7L),
            ids(TodoOrder.arrange(rows, TodoSort.DUE)),
        )
        // The same todos in your order.
        assertEquals(
            listOf(8L, 9L, 1L, 2L, 3L, 4L, 5L, 6L, 7L),
            ids(TodoOrder.arrange(rows, TodoSort.CUSTOM)),
        )
    }

    @Test
    fun aSortIsReadBackByItsKey() {
        assertEquals(TodoSort.DUE, TodoSort.of("due"))
        assertEquals(TodoSort.CUSTOM, TodoSort.of("custom"))
        assertEquals(TodoSort.CUSTOM, TodoSort.of(null))
        assertEquals(TodoSort.CUSTOM, TodoSort.of("later"))
    }

    /** Move up and Move down move a todo among the open ones pinned as it is, not past the ends. */
    @Test
    fun aMoveStaysInItsGroup() {
        val all = listOf(
            todo(1, position = 0, pinned = true),
            todo(2, position = 1),
            todo(3, position = 2),
            todo(4, position = 3, pinned = true),
            todo(5, position = 4),
            todo(6, position = 5, done = true),
        )
        val open = TodoOrder.group(all, all[2])
        assertEquals(listOf(2L, 3L, 5L), ids(open))
        assertEquals(listOf(2L, 5L, 3L), TodoOrder.moved(ids(open), 3, 1))
        assertEquals(listOf(3L, 2L, 5L), TodoOrder.moved(ids(open), 3, -1))
        assertNull(TodoOrder.moved(ids(open), 2, -1))
        assertNull(TodoOrder.moved(ids(open), 5, 1))
        assertNull(TodoOrder.moved(ids(open), 4, 1))
        assertEquals(listOf(1L, 4L), ids(TodoOrder.group(all, all[0])))
        assertTrue(TodoOrder.group(all, all[5]).isEmpty())
    }

    /** The chip says the day as a heading would, with the time in the clock's form after it. */
    @Test
    fun theDueWords() {
        val uk = Locale.UK
        fun words(day: LocalDate, time: LocalTime? = null, clock24: Boolean = true) =
            TodoDue.words(day, time, today, clock24, uk)
        assertEquals("Yesterday", words(today.minusDays(1)))
        assertEquals("Today", words(today))
        assertEquals("Tomorrow", words(today.plusDays(1)))
        assertEquals("Fri 18 Dec", words(LocalDate.of(2026, 12, 18)))
        assertEquals("Wed 9 Dec", words(LocalDate.of(2026, 12, 9)))
        assertEquals("Tue 5 Jan 2027", words(LocalDate.of(2027, 1, 5)))
        assertEquals("Today 18:30", words(today, LocalTime.of(18, 30)))
        assertEquals("Tomorrow 09:05", words(today.plusDays(1), LocalTime.of(9, 5)))
        assertEquals("Fri 18 Dec 6:30 pm".lowercase(), words(LocalDate.of(2026, 12, 18), LocalTime.of(18, 30), clock24 = false).lowercase())
        assertNull(TodoDue.words(Todo(1, "no day", false), today, true, uk))
    }

    /** Overdue, in the error color: from the day after the due day. A todo due today isn't, whatever its time. */
    @Test
    fun overdueIsFromYesterdayBack() {
        assertTrue(TodoDue.overdue(today.minusDays(1), today))
        assertTrue(TodoDue.overdue(today.minusDays(30), today))
        assertFalse(TodoDue.overdue(today, today))
        assertFalse(TodoDue.overdue(today.plusDays(1), today))
    }

    /** `due <when>` at the end of a typed todo sets its day; anywhere else the words are the todo's. */
    @Test
    fun dueAtTheEndSplitsTheText() {
        // Monday 14 December 2026, 10:00.
        val now = LocalDateTime.of(2026, 12, 14, 10, 0)
        assertEquals("pay rent" to TimeSpec.Due(LocalDate.of(2026, 12, 18), null, 1), TodoDue.split("pay rent due fri", now))
        assertEquals(
            "call the bank" to TimeSpec.Due(LocalDate.of(2026, 12, 19), LocalTime.of(18, 30), 3),
            TodoDue.split("call the bank  due 19 dec 18:30", now),
        )
        assertEquals("book due tomorrow" to TimeSpec.Due(today, null, 1), TodoDue.split("book due tomorrow due today", now))
        assertEquals("pay the dues" to null, TodoDue.split("pay the dues", now))
        // A day at the end, without a word before it.
        assertEquals("call mom" to TimeSpec.Due(LocalDate.of(2026, 12, 15), null, 1), TodoDue.split("call mom tomorrow", now))
        assertEquals("gym" to TimeSpec.Due(LocalDate.of(2026, 12, 18), LocalTime.of(18, 0), 3), TodoDue.split("gym on fri 6pm", now))
        assertEquals("party" to TimeSpec.Due(LocalDate.of(2026, 12, 18), LocalTime.of(18, 0), 2), TodoDue.split("party fri evening", now))
        assertEquals("dentist" to TimeSpec.Due(LocalDate.of(2026, 12, 21), null, 2), TodoDue.split("dentist next week", now))
        assertEquals("call the day after" to null, TodoDue.split("call the day after", now))
        assertEquals("pack for sat" to null, TodoDue.split("pack for sat", now))
        assertEquals("meet at 5" to null, TodoDue.split("meet at 5", now))
        assertEquals("tomorrow" to null, TodoDue.split("tomorrow", now))
        assertEquals("water plants every mon" to null, TodoDue.split("water plants every mon", now))
        assertEquals("due date for the tax form" to null, TodoDue.split("due date for the tax form", now))
        assertEquals("library books due back" to null, TodoDue.split("library books due back", now))
        assertEquals("due tomorrow" to null, TodoDue.split("due tomorrow", now))
        // `by` does what `due` does.
        assertEquals("pay rent" to TimeSpec.Due(LocalDate.of(2026, 12, 18), null, 1), TodoDue.split("pay rent by friday", now))
        assertEquals("report" to TimeSpec.Due(LocalDate.of(2026, 12, 17), null, 3), TodoDue.split("report due in 3 days", now))
        assertEquals("stand by" to null, TodoDue.split("stand by", now))
        assertEquals("walk by the sea" to null, TodoDue.split("walk by the sea", now))
    }

    /** A plugin's `due`: seconds, at midnight on the phone for a day alone, else at its time. */
    @Test
    fun dueInSeconds() {
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals(
            today.atStartOfDay(zone).toEpochSecond(),
            TodoDue.seconds(today, null, zone),
        )
        assertEquals(
            today.atTime(18, 30).atZone(zone).toEpochSecond(),
            TodoDue.seconds(today, LocalTime.of(18, 30), zone),
        )
        assertEquals(today.atTime(18, 30).atZone(zone).toInstant().toEpochMilli(), TodoDue.at(today, LocalTime.of(18, 30), zone))
    }

    /** The table keeps a time in minutes; one out of a day's range (an edited backup) is none. */
    @Test
    fun timesAndDaysAsTheTableKeepsThem() {
        assertEquals(1110, TodoDue.minutes(LocalTime.of(18, 30)))
        assertEquals(LocalTime.of(18, 30), TodoDue.time(1110))
        assertEquals(LocalTime.MIDNIGHT, TodoDue.time(0))
        assertNull(TodoDue.time(1440))
        assertNull(TodoDue.time(-1))
        assertNull(TodoDue.time(null))
        assertEquals(today, TodoDue.day("2026-12-14"))
        assertNull(TodoDue.day("14 Dec"))
        assertNull(TodoDue.day(null))
    }
}
