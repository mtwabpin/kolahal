// LAST_UPDATED: [2026-12-02 Wed 01:07]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Undo of a delete: a todo taken out comes back with its id, its state and its place in the list. */
@RunWith(AndroidJUnit4::class)
class TodoStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = TodoStore.get(context)

    @After
    fun tearDown() = store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }

    private fun mine() = store.all().filter { MARK in it.text }

    @Test
    fun aTakenTodoComesBackInItsPlace() {
        val a = store.add("$MARK a")
        Thread.sleep(5)
        val b = store.add("$MARK b")
        Thread.sleep(5)
        val c = store.add("$MARK c")
        val before = mine()
        val writes = store.changes.value
        val kept = store.take(b)!!
        assertTrue(store.changes.value > writes)
        assertEquals(listOf(a, c), mine().map { it.id })
        store.restore(listOf(kept))
        assertEquals(before, mine())
        assertNull(store.take(-5))
    }

    @Test
    fun takeDoneTakesTheFinishedOnesAndRestorePutsThemBack() {
        val open = store.add("$MARK open")
        val first = store.add("$MARK first done")
        val second = store.add("$MARK second done")
        store.setDone(first, true)
        Thread.sleep(5)
        store.setDone(second, true)
        val before = mine()
        // Every finished todo goes, the phone's own too: all of them are put back below.
        val taken = store.takeDone()
        val ours = taken.filter { MARK in it.text }
        assertEquals(setOf(first, second), ours.map { it.id }.toSet())
        assertTrue(taken.all { it.done && it.doneAt != null })
        assertEquals(listOf(open), mine().map { it.id })
        store.restore(taken)
        // The finished ones are back after the open one, the most recently finished first.
        assertEquals(before, mine())
        assertEquals(listOf(open, second, first), mine().map { it.id })
    }

    companion object {
        const val MARK = "tstoretest"
    }
}
