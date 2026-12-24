// LAST_UPDATED: [2026-12-25 Fri 00:31]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoFields
import com.mtwabpin.kolahal.productivity.TodoStore
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What the Todo window's snackbars say, a todo's text as one paragraph, and what a todo's page keeps. */
class TodoActionsTest {
    @Test
    fun aTickSaysWhichWayItWent() {
        assertEquals("Marked done", TodoActions.ticked(true))
        assertEquals("Marked not done", TodoActions.ticked(false))
    }

    @Test
    fun deleteFinishedCountsTheTodos() {
        assertEquals("Deleted 1 finished todo", TodoActions.deletedFinished(1))
        assertEquals("Deleted 4 finished todos", TodoActions.deletedFinished(4))
    }

    /** With a tag picked or in a search, Delete finished takes only the todos shown, and says which. */
    @Test
    fun deleteFinishedSaysWhichTodos() {
        assertEquals("Delete finished", TodoActions.deleteFinishedLabel(null, found = false))
        assertEquals("Delete finished tagged #home", TodoActions.deleteFinishedLabel("home", found = false))
        assertEquals("Delete finished results", TodoActions.deleteFinishedLabel(null, found = true))
        assertEquals("Deleted 1 finished todo tagged #home", TodoActions.deletedFinished(1, "home"))
        assertEquals("No finished todos to delete", TodoActions.noneFinished())
        assertEquals("No finished todos tagged #home to delete", TodoActions.noneFinished("home"))
    }

    @Test
    fun aTodoIsOneParagraph() {
        assertEquals("Buy milk and eggs", TodoFields.oneLine("  Buy milk \n and eggs\r\n"))
    }

    private val now = TodoStore.Fields("Buy milk", tags = listOf("home"))

    @Test
    fun thePageShowsAllButDoneAndPlace() {
        val day = LocalDate.of(2026, 12, 24)
        val todo = Todo(7, "Call", done = true, description = "About it", dueDay = day, dueTime = LocalTime.of(9, 0), remind = true, pinned = true, tags = listOf("work"))
        assertEquals(TodoStore.Fields("Call", "About it", day, LocalTime.of(9, 0), true, true, listOf("work")), TodoFields.fieldsOf(todo))
    }

    @Test
    fun aTagTypedInTheTextGoesToTheTags() {
        val kept = TodoFields.kept(now, now.copy(text = "Buy oat milk #errands"))
        assertEquals("Buy oat milk", kept.text)
        assertEquals(listOf("home", "errands"), kept.tags)
    }

    @Test
    fun emptiedTextKeepsTheTextItHad() {
        assertEquals("Buy milk", TodoFields.kept(now, now.copy(text = "   ")).text)
        // Only tags: they are added, and the text stays.
        val tagsOnly = TodoFields.kept(now, now.copy(text = "#errands"))
        assertEquals("Buy milk", tagsOnly.text)
        assertEquals(listOf("home", "errands"), tagsOnly.tags)
    }

    @Test
    fun theTextIsOneLineAndTheDescriptionTrimmed() {
        val kept = TodoFields.kept(now, now.copy(text = "Buy\nmilk", description = "  two pints \n"))
        assertEquals("Buy milk", kept.text)
        assertEquals("two pints", kept.description)
        assertEquals(null, TodoFields.kept(now, now.copy(description = "  \n ")).description)
    }

    @Test
    fun aTimeNeedsADayAndRemindMeATime() {
        val noDay = TodoFields.kept(now, now.copy(dueTime = LocalTime.of(9, 0), remind = true))
        assertEquals(null, noDay.dueTime)
        assertEquals(false, noDay.remind)
        val day = LocalDate.of(2026, 12, 24)
        val noTime = TodoFields.kept(now, now.copy(dueDay = day, remind = true))
        assertEquals(false, noTime.remind)
        val both = TodoFields.kept(now, now.copy(dueDay = day, dueTime = LocalTime.of(9, 0), remind = true))
        assertEquals(true, both.remind)
    }

    /** A reminder set for a time that has passed is said: Remind me turned on, or its day or time changed. */
    @Test
    fun aReminderSetForAPassedTimeIsSaid() {
        val zone = ZoneId.of("Asia/Kolkata")
        val day = LocalDate.of(2026, 12, 24)
        val at = TodoDue.at(day, LocalTime.of(15, 0), zone)
        val morning = now.copy(dueDay = day, dueTime = LocalTime.of(8, 0))
        val evening = now.copy(dueDay = day, dueTime = LocalTime.of(20, 0))
        fun passed(from: TodoStore.Fields, to: TodoStore.Fields) = TodoFields.remindPassed(from, to, at, zone)

        assertEquals(true, passed(morning, morning.copy(remind = true)))
        assertEquals(true, passed(evening.copy(remind = true), morning.copy(remind = true)))
        assertEquals(true, passed(evening.copy(remind = true), evening.copy(dueDay = day.minusDays(1), remind = true)))
        // This very minute isn't ahead either.
        assertEquals(true, passed(now, now.copy(dueDay = day, dueTime = LocalTime.of(15, 0), remind = true)))

        assertEquals(false, passed(evening, evening.copy(remind = true)))
        assertEquals(false, passed(now, morning))
        assertEquals(false, passed(morning.copy(remind = true), morning))
        // Its time passed on its own: another change to it says nothing.
        assertEquals(false, passed(morning.copy(remind = true), morning.copy(remind = true, description = "Oat")))
    }

    @Test
    fun nothingChangedKeepsTheFieldsAsTheyAre() {
        assertEquals(now, TodoFields.kept(now, now))
    }
}
