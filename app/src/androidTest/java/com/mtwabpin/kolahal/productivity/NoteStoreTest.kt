// LAST_UPDATED: [2026-12-14 Mon 12:26]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.FullBackup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A note's edit time: the update that adds it, the order it gives, an edit, Undo of a delete, and a backup without it. */
@RunWith(AndroidJUnit4::class)
class NoteStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = NoteStore.get(context)

    @After
    fun tearDown() = store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }

    private fun mine() = store.all().filter { MARK in it.text }

    /** Updating from version 9: each note gets an edit time, the time it was made. Safe to run twice. */
    @Test
    fun theUpdateGivesEachNoteItsMadeTimeAsItsEditTime() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, created INTEGER NOT NULL)")
            db.execSQL("INSERT INTO notes (text, created) VALUES ('old', 1000), ('older', 500)")
            Db.get(context).upgrade(db, 9)
            Db.get(context).upgrade(db, 9)
            db.rawQuery("SELECT text, created, updated FROM notes ORDER BY id", null).use { c ->
                val rows = buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getLong(1), c.getLong(2))) }
                assertEquals(listOf(Triple("old", 1000L, 1000L), Triple("older", 500L, 500L)), rows)
            }
        } finally {
            db.close()
        }
    }

    /** The list is the most recently edited first; scripts' `notes.list` keeps the newest made first. */
    @Test
    fun anEditMovesANoteToTheTop() {
        val now = System.currentTimeMillis()
        val a = store.add("$MARK a", now - 2_000)
        val b = store.add("$MARK b", now - 1_000)
        assertEquals(listOf(b, a), mine().map { it.id })
        assertTrue(store.edit(a, "$MARK a, edited", now))
        assertEquals(listOf(a, b), mine().map { it.id })
        assertEquals(listOf(b, a), store.all(byCreated = true).filter { MARK in it.text }.map { it.id })
        val edited = store.byId(a)!!
        assertEquals(now - 2_000, edited.created)
        assertEquals(now, edited.updated)
        assertFalse(store.edit(-5, "nothing"))
    }

    /** Undo of a delete puts the note back with its id and both times. */
    @Test
    fun aRestoredNoteKeepsItsIdAndTimes() {
        val id = store.add("$MARK kept", 1_000)
        store.edit(id, "$MARK kept, edited", 2_000)
        val note = store.byId(id)!!
        store.remove(id)
        store.restore(note)
        assertEquals(note, store.byId(id))
    }

    /** A backup made before notes had an edit time restores them with their made time as it. */
    @Test
    fun anOlderBackupRestoresNotesWithoutAnEditTime() {
        val id = store.add("$MARK from an old backup", 1_234_000)
        store.edit(id, "$MARK from an old backup", 9_999_000)
        @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
        @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
        @Suppress("UNCHECKED_CAST") val rows = tables["notes"] as List<Map<String, Any?>>
        tables["notes"] = rows.map { it - "updated" }
        data["tables"] = tables
        FullBackup.importRaw(context, data)
        val back = store.byId(id)!!
        assertEquals(1_234_000L, back.created)
        assertEquals(1_234_000L, back.updated)
    }

    /** Updating from version 11: every note gets `pinned`, not pinned. Safe to run twice. */
    @Test
    fun theUpdateFrom11LeavesEveryNoteUnpinned() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, created INTEGER NOT NULL, updated INTEGER)")
            db.execSQL("INSERT INTO notes (text, created, updated) VALUES ('old', 1000, 2000)")
            Db.get(context).upgrade(db, 11)
            Db.get(context).upgrade(db, 11)
            db.rawQuery("SELECT text, updated, pinned FROM notes", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("old", c.getString(0))
                assertEquals(2000L, c.getLong(1))
                assertEquals(0, c.getInt(2))
            }
            // A note added after it, as an older version would, isn't pinned either.
            db.execSQL("INSERT INTO notes (text, created) VALUES ('new', 3000)")
            assertEquals(0L, android.database.DatabaseUtils.longForQuery(db, "SELECT pinned FROM notes WHERE text = 'new'", null))
        } finally {
            db.close()
        }
    }

    /** Pin to top: first, an edit keeps it there; Unpin: back to its place by its last edit. */
    @Test
    fun aPinnedNoteComesFirstUntilUnpinned() {
        val now = System.currentTimeMillis()
        val a = store.add("$MARK a", now - 3_000)
        val b = store.add("$MARK b", now - 2_000)
        val c = store.add("$MARK c", now - 1_000)
        assertEquals(listOf(c, b, a), mine().map { it.id })
        assertTrue(store.setPinned(a, true))
        assertEquals(listOf(a, c, b), mine().map { it.id })
        assertTrue(store.byId(a)!!.pinned)
        // An edit of another note doesn't move it above the pinned one; an edit of the pinned one keeps its pin.
        store.edit(b, "$MARK b, edited", now)
        assertEquals(listOf(a, b, c), mine().map { it.id })
        store.edit(a, "$MARK a, edited", now - 500)
        assertTrue(store.byId(a)!!.pinned)
        assertEquals(listOf(a, b, c), mine().map { it.id })
        // Pinning leaves the edit time as it was.
        assertEquals(now - 500, store.byId(a)!!.updated)
        assertTrue(store.setPinned(a, false))
        assertEquals(listOf(b, a, c), mine().map { it.id })
        assertFalse(store.setPinned(-5, true))
    }

    /** Undo of a delete puts a pinned note back pinned. */
    @Test
    fun aRestoredNoteKeepsItsPin() {
        val id = store.add("$MARK pinned", 1_000)
        store.setPinned(id, true)
        val note = store.byId(id)!!
        store.remove(id)
        store.restore(note)
        assertTrue(store.byId(id)!!.pinned)
    }

    /** A backup keeps the pin; one made before pins restores its notes unpinned. */
    @Test
    fun aBackupKeepsThePinAndAnOlderOneHasNone() {
        val id = store.add("$MARK backed up", 1_000)
        store.setPinned(id, true)
        val data = FullBackup.export(context)
        FullBackup.importRaw(context, data)
        assertTrue(store.byId(id)!!.pinned)

        @Suppress("UNCHECKED_CAST") val old = data.toMutableMap()
        @Suppress("UNCHECKED_CAST") val tables = (old["tables"] as Map<String, Any?>).toMutableMap()
        @Suppress("UNCHECKED_CAST") val rows = tables["notes"] as List<Map<String, Any?>>
        tables["notes"] = rows.map { it - "pinned" }
        old["tables"] = tables
        FullBackup.importRaw(context, old)
        assertFalse(store.byId(id)!!.pinned)
    }

    companion object {
        const val MARK = "nstoretest"
    }
}
