// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What `TodoOrder` reads with Lab's Answers ([Lab.Feature.ANSWERS]). TodoOrderTest has what it reads without. */
class TodoOrderAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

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
}
