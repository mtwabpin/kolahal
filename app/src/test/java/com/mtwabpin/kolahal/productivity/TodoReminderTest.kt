// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.TodoReminder.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What becomes of a todo's reminder when the todo changes: each case of [TodoReminder.plan]. */
class TodoReminderTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 14)
    private val nine = LocalTime.of(9, 0)
    private val at = TodoDue.at(day, nine, zone)
    private val before = at - 60 * 60_000L
    private val after = at + 5 * 60_000L

    private val todo = Todo(1, "Take pills", done = false, dueDay = day, dueTime = nine, remind = true)
    private val set = Reminder(50, at, "Take pills")

    private fun plan(todo: Todo, pending: Reminder?, now: Long, hasOne: Boolean = pending != null, passedFires: Boolean = false) =
        TodoReminder.plan(todo, hasOne, pending, now, zone, passedFires)

    @Test
    fun dueNeedsAnOpenTodoWithATimeAndRemindMe() {
        assertEquals(at, TodoReminder.due(todo, zone))
        assertNull(TodoReminder.due(todo.copy(done = true), zone))
        assertNull(TodoReminder.due(todo.copy(remind = false), zone))
        assertNull(TodoReminder.due(todo.copy(dueTime = null), zone))
        assertNull(TodoReminder.due(todo.copy(dueDay = null), zone))
    }

    @Test
    fun aTimeAheadMakesOne() {
        assertEquals(Plan.SetAt(at), plan(todo, null, before))
    }

    @Test
    fun aPassedTimeMakesNone() {
        assertEquals(Plan.Keep, plan(todo, null, after))
        assertEquals(Plan.Keep, plan(todo, null, at))
    }

    @Test
    fun oneThatMatchesStays() {
        assertEquals(Plan.Keep, plan(todo, set, before))
        assertEquals(Plan.Retext, plan(todo.copy(text = "Take 2 pills"), set, before))
    }

    /** Its alarm is late: a change to the todo leaves it to go off. */
    @Test
    fun oneThatIsDueButHasNotGoneOffStays() {
        assertEquals(Plan.Keep, plan(todo.copy(description = "2 of them"), set, after))
        assertEquals(Plan.Retext, plan(todo.copy(text = "Take 2 pills"), set, after))
    }

    @Test
    fun aNewTimeMovesOrCancelsIt() {
        val later = todo.copy(dueTime = LocalTime.of(18, 30))
        assertEquals(Plan.SetAt(TodoDue.at(day, LocalTime.of(18, 30), zone)), plan(later, set, before))
        assertEquals(Plan.SetAt(TodoDue.at(day, LocalTime.of(18, 30), zone)), plan(later, set, after))
        assertEquals(Plan.Cancel, plan(todo.copy(dueTime = LocalTime.of(7, 0)), set, before))
    }

    @Test
    fun doneNoTimeAndRemindMeOffCancelIt() {
        for (now in listOf(before, after)) {
            assertEquals(Plan.Cancel, plan(todo.copy(done = true), set, now))
            assertEquals(Plan.Cancel, plan(todo.copy(dueTime = null, remind = false), set, now))
            assertEquals(Plan.Cancel, plan(todo.copy(remind = false), set, now))
        }
    }

    /** One that went off stays the todo's until it is done, or gets a time ahead. */
    @Test
    fun oneThatWentOff() {
        assertEquals(Plan.Keep, plan(todo.copy(text = "Take 2 pills"), null, after, hasOne = true))
        assertEquals(Plan.TakeNotification, plan(todo.copy(done = true), null, after, hasOne = true))
        assertEquals(Plan.Keep, plan(todo.copy(done = true), null, after, hasOne = false))
        assertEquals(
            Plan.SetAt(TodoDue.at(day.plusDays(1), nine, zone)),
            plan(todo.copy(dueDay = day.plusDays(1)), null, after, hasOne = true),
        )
    }

    /** A new time zone moved a pending one behind the clock: it goes off at once, and one in place stays. */
    @Test
    fun inANewZoneAPassedTimeFires() {
        assertEquals(Plan.SetAt(at), plan(todo, set.copy(at = at + 4 * 60 * 60_000L), after, passedFires = true))
        assertEquals(Plan.Keep, plan(todo, set, after, passedFires = true))
    }
}
