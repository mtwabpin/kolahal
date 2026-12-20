// LAST_UPDATED: [2026-12-20 Sun 10:25]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A notice shows once ([Notice.done]): marked once, by the first page only, and a new one starts fresh. */
class NoticeTest {
    @Test
    fun aNewNoticeIsNotDone() = assertFalse(Notice("Deleted todo", 1).done)

    @Test
    fun itIsMarkedOnceOnly() {
        val n = Notice("Deleted todo", 1, undo = {})
        assertTrue(n.markDone())
        assertTrue(n.done)
        assertFalse("a second page doesn't act on it", n.markDone())
        assertTrue(n.done)
    }

    @Test
    fun theSameTextAgainIsANewNotice() {
        val first = Notice("Deleted todo", 1).apply { markDone() }
        val second = Notice("Deleted todo", 2)
        assertFalse(second.done)
        assertTrue(first != second)
    }

    @Test
    fun doneIsNotPartOfWhatItIs() {
        // The snackbar keys on the notice: marking it must not make it another one.
        val n = Notice("Deleted note", 3)
        val same = n.copy()
        n.markDone()
        assertEquals(same, n)
        assertEquals(same.hashCode(), n.hashCode())
    }
}
