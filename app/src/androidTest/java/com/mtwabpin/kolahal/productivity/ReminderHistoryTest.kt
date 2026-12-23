// LAST_UPDATED: [2026-12-24 Thu 11:49]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.LogContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The reminders that went off ([ReminderStore.past]): kept as one goes off, the last one first,
 * marked handled by the reminder's id, removed one at a time or all, and put back by Undo. The
 * update that adds the table. Rows of the test hold [MARK].
 */
@RunWith(AndroidJUnit4::class)
class ReminderHistoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ReminderStore.get(context)

    @After
    fun tearDown() {
        mine().forEach { store.removePast(it.id) }
        store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }
    }

    private fun mine() = store.past().filter { MARK in it.text }

    /** Moving one to the history takes it out of the reminders and keeps it, not handled, at the time it went off. */
    @Test
    fun oneThatWentOffMovesToTheHistory() {
        val r = store.add(System.currentTimeMillis() - 1_000, "$MARK tea")
        val p = store.moveToPast(r, at = 5_000L)
        assertNull(store.byId(r.id))
        assertEquals(PastReminder(p.id, r.id, "$MARK tea", 5_000L, handled = false), mine().single())
    }

    /** The last one that went off comes first; two at the same moment, the later one first. */
    @Test
    fun theLastOneFirst() {
        val a = store.moveToPast(store.add(1, "$MARK a"), at = 1_000L)
        val b = store.moveToPast(store.add(1, "$MARK b"), at = 3_000L)
        val c = store.moveToPast(store.add(1, "$MARK c"), at = 3_000L)
        assertEquals(listOf(c.id, b.id, a.id), mine().map { it.id })
    }

    /** Done or Snooze on its notification marks it handled by the reminder's id; an id with none changes nothing. */
    @Test
    fun markHandledByTheRemindersId() {
        val r = store.add(1, "$MARK done")
        val other = store.moveToPast(store.add(1, "$MARK other"))
        store.moveToPast(r)
        assertTrue(store.markHandled(r.id))
        assertTrue(mine().single { it.reminder == r.id }.handled)
        assertFalse(mine().single { it.id == other.id }.handled)
        assertFalse(store.markHandled(-7))
    }

    /**
     * Two entries with one reminder id, as a restore of an older backup can leave them: Done marks the
     * last one kept, whose notification shows, and leaves the other as it was.
     */
    @Test
    fun markHandledMarksOnlyTheLastOneWithThatId() {
        val r = store.add(1, "$MARK call mom")
        val older = store.moveToPast(r)
        val newer = store.moveToPast(r.copy(text = "$MARK dentist"))
        assertTrue(store.markHandled(r.id))
        assertTrue(store.pastById(newer.id)!!.handled)
        assertFalse(store.pastById(older.id)!!.handled)
    }

    /** A new reminder set from one marks it handled by its row in the history. */
    @Test
    fun handlePastByItsRow() {
        val p = store.moveToPast(store.add(1, "$MARK again"))
        assertTrue(store.handlePast(p.id))
        assertTrue(store.pastById(p.id)!!.handled)
    }

    /** Remove takes one out and hands it back; putting it back restores it as it was, its id too. */
    @Test
    fun removeAndPutBack() {
        val p = store.moveToPast(store.add(1, "$MARK gone"), at = 2_000L)
        store.markHandled(p.reminder)
        val removed = store.removePast(p.id)!!
        assertTrue(removed.handled)
        assertTrue(mine().isEmpty())
        assertNull(store.removePast(p.id))
        store.putBack(listOf(removed))
        assertEquals(listOf(removed), mine())
    }

    /** Clear history removes every one and hands them back for Undo, which puts them all back. */
    @Test
    fun clearAndPutBack() {
        val before = store.past()
        try {
            store.moveToPast(store.add(1, "$MARK one"), at = 1_000L)
            store.moveToPast(store.add(1, "$MARK two"), at = 2_000L)
            val all = store.past()
            val cleared = store.clearPast()
            assertEquals(all, cleared)
            assertTrue(store.past().isEmpty())
            assertTrue(store.clearPast().isEmpty())
            store.putBack(cleared)
            assertEquals(all, store.past())
        } finally {
            // Whatever the phone held before comes back, if a check above failed half way.
            store.putBack(before)
        }
    }

    /** Each write raises the changes the Reminders page follows. */
    @Test
    fun eachWriteRaisesTheChanges() {
        var seen = store.changes.value
        fun rose(): Boolean = (store.changes.value > seen).also { seen = store.changes.value }
        val p = store.moveToPast(store.add(1, "$MARK changes"))
        assertTrue(rose())
        store.handlePast(p.id)
        assertTrue(rose())
        val removed = store.removePast(p.id)!!
        assertTrue(rose())
        store.putBack(listOf(removed))
        assertTrue(rose())
    }

    /** Updating from version 14 adds the empty history; safe to run twice, and a row stays through the second. */
    @Test
    fun theUpdateAddsTheHistory() {
        val db = SQLiteDatabase.create(null)
        try {
            Db.get(context).upgrade(db, 14)
            db.execSQL("INSERT INTO ${ReminderStore.PAST} (reminder, text, at) VALUES (3, 'kept', 1000)")
            Db.get(context).upgrade(db, 14)
            db.rawQuery("SELECT reminder, text, at, handled FROM ${ReminderStore.PAST}", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(3L, c.getLong(0))
                assertEquals("kept", c.getString(1))
                assertEquals(1000L, c.getLong(2))
                assertEquals(0, c.getInt(3))
                assertFalse(c.moveToNext())
            }
        } finally {
            db.close()
        }
    }

    /** What a reminder opens goes with it: through an edit, to the history, and back by Undo. */
    @Test
    fun whatItOpensStaysWithIt() {
        val link = LogContext.of(LogContext.URL to "https://example.com/a")
        val r = store.add(1, "$MARK opens", opens = link)
        try {
            assertEquals(link, store.byId(r.id)!!.opens)
            assertEquals(link, store.edit(r.id, 2, "$MARK opens", null, null)!!.opens)
            store.remove(r.id)
            store.restore(r)
            val p = store.moveToPast(store.byId(r.id)!!)
            assertEquals(link, p.opens)
            assertEquals(p, store.pastById(p.id))
            store.putBack(listOf(store.removePast(p.id)!!))
            assertEquals(link, store.pastById(p.id)!!.opens)
        } finally {
            store.remove(r.id)
        }
    }

    /** The update that adds what a reminder opens keeps the reminders there are, which open nothing. Safe to run twice. */
    @Test
    fun theUpdateAddsWhatAReminderOpens() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL(
                "CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, text TEXT NOT NULL, " +
                        "created INTEGER NOT NULL, repeat_rule TEXT, repeat_time TEXT)",
            )
            db.execSQL(
                "CREATE TABLE ${ReminderStore.PAST} (id INTEGER PRIMARY KEY AUTOINCREMENT, reminder INTEGER NOT NULL, " +
                        "text TEXT NOT NULL, at INTEGER NOT NULL, handled INTEGER NOT NULL DEFAULT 0)",
            )
            db.execSQL("INSERT INTO reminders (at, text, created) VALUES (5000, 'kept', 1000)")
            db.execSQL("INSERT INTO ${ReminderStore.PAST} (reminder, text, at) VALUES (3, 'kept', 1000)")
            repeat(2) { Db.get(context).upgrade(db, BEFORE_OPENS) }
            for (table in listOf("reminders", ReminderStore.PAST)) db.rawQuery("SELECT text, opens FROM $table", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("kept", c.getString(0))
                assertTrue(table, c.isNull(1))
                assertFalse(c.moveToNext())
            }
        } finally {
            db.close()
        }
    }

    companion object {
        const val MARK = "pasttest"

        /** The database's version just before a reminder could open something ([Db.upgrade]). */
        const val BEFORE_OPENS = 18
    }
}
