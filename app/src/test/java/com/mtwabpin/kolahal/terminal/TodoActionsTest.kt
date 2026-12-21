// LAST_UPDATED: [2026-12-21 Mon 11:07]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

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

    @Test
    fun aTodoIsOneParagraph() {
        assertEquals("Buy milk and eggs", TodoActions.oneLine("  Buy milk \n and eggs\r\n"))
    }

    private val now = TodoStore.Fields("Buy milk", tags = listOf("home"))

    @Test
    fun thePageShowsAllButDoneAndPlace() {
        val day = LocalDate.of(2026, 12, 24)
        val todo = Todo(7, "Call", done = true, description = "About it", dueDay = day, dueTime = LocalTime.of(9, 0), remind = true, pinned = true, tags = listOf("work"))
        assertEquals(TodoStore.Fields("Call", "About it", day, LocalTime.of(9, 0), true, true, listOf("work")), TodoActions.fieldsOf(todo))
    }

    @Test
    fun aTagTypedInTheTextGoesToTheTags() {
        val kept = TodoActions.kept(now, now.copy(text = "Buy oat milk #errands"))
        assertEquals("Buy oat milk", kept.text)
        assertEquals(listOf("home", "errands"), kept.tags)
    }

    @Test
    fun emptiedTextKeepsTheTextItHad() {
        assertEquals("Buy milk", TodoActions.kept(now, now.copy(text = "   ")).text)
        // Only tags: they are added, and the text stays.
        val tagsOnly = TodoActions.kept(now, now.copy(text = "#errands"))
        assertEquals("Buy milk", tagsOnly.text)
        assertEquals(listOf("home", "errands"), tagsOnly.tags)
    }

    @Test
    fun theTextIsOneLineAndTheDescriptionTrimmed() {
        val kept = TodoActions.kept(now, now.copy(text = "Buy\nmilk", description = "  two pints \n"))
        assertEquals("Buy milk", kept.text)
        assertEquals("two pints", kept.description)
        assertEquals(null, TodoActions.kept(now, now.copy(description = "  \n ")).description)
    }

    @Test
    fun aTimeNeedsADayAndRemindMeATime() {
        val noDay = TodoActions.kept(now, now.copy(dueTime = LocalTime.of(9, 0), remind = true))
        assertEquals(null, noDay.dueTime)
        assertEquals(false, noDay.remind)
        val day = LocalDate.of(2026, 12, 24)
        val noTime = TodoActions.kept(now, now.copy(dueDay = day, remind = true))
        assertEquals(false, noTime.remind)
        val both = TodoActions.kept(now, now.copy(dueDay = day, dueTime = LocalTime.of(9, 0), remind = true))
        assertEquals(true, both.remind)
    }

    @Test
    fun nothingChangedKeepsTheFieldsAsTheyAre() {
        assertEquals(now, TodoActions.kept(now, now))
    }
}
