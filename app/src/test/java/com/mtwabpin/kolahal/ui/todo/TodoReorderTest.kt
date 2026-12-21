// LAST_UPDATED: [2026-12-21 Mon 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import com.mtwabpin.kolahal.productivity.TodoSort
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reorder is offered only while the list can be dragged: Sort on Custom, no search, two todos to move. */
class TodoReorderTest {
    @Test
    fun offeredWithCustomSortNoSearchAndTwoToMove() {
        assertTrue(TodoReorder.offered(TodoSort.CUSTOM, searching = false, movable = 2))
        assertTrue(TodoReorder.offered(TodoSort.CUSTOM, searching = false, movable = 9))
    }

    @Test
    fun notOfferedByDueDate() {
        assertFalse(TodoReorder.offered(TodoSort.DUE, searching = false, movable = 5))
    }

    @Test
    fun notOfferedWhileSearching() {
        assertFalse(TodoReorder.offered(TodoSort.CUSTOM, searching = true, movable = 5))
    }

    @Test
    fun notOfferedWithFewerThanTwoToMove() {
        assertFalse(TodoReorder.offered(TodoSort.CUSTOM, searching = false, movable = 1))
        assertFalse(TodoReorder.offered(TodoSort.CUSTOM, searching = false, movable = 0))
    }
}
