// LAST_UPDATED: [2026-12-01 Tue 22:23]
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

    companion object {
        const val MARK = "nstoretest"
    }
}
