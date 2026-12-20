// LAST_UPDATED: [2026-12-20 Sun 10:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the Todo window's snackbars say, and a todo's text as one paragraph. */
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
}
