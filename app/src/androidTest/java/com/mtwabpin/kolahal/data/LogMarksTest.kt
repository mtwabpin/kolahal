// LAST_UPDATED: [2026-12-23 Wed 19:32]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteFullException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The log's marks in the database: a restore leaves none past the newest line, and the script
 * process reads what home wrote.
 */
@RunWith(AndroidJUnit4::class)
class LogMarksTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val marks = logs.marks
    private var saved = emptyMap<String, String>()

    @get:Rule
    val logLines = LogLinesSince()

    /** Marks as home has them in a release, over a store that throws while [broken]. */
    private inner class Broken(stored: Map<String, String>) {
        @Volatile
        var broken = true
        val stored = java.util.concurrent.ConcurrentHashMap(stored)
        val marks = LogMarks(
            context, inMemory = true, strict = false,
            read = { check(); HashMap(this.stored) },
            write = { changes -> check(); changes.forEach { (k, v) -> if (v == null) this.stored.remove(k) else this.stored[k] = v } },
        )

        private fun check() {
            if (broken) throw SQLiteFullException("database or disk is full")
        }
    }

    @Before
    fun setUp() {
        saved = marks.all()
    }

    @After
    fun tearDown() {
        marks.replaceAll(saved)
        for (what in listOf("Reading where the log starts", "Saving where the log starts"))
            KvStore(context, Stores.WORKER).set("failed:$what", null)
    }

    /** A restore's marks past the newest line come down to it. */
    @Test
    fun aRestoreLeavesNoMarkPastTheNewestLine() {
        val newest = logs.maxId()
        marks.set(
            LogMarks.HIDDEN_UP_TO to newest + 50,
            LogMarks.SEEN_UP_TO to newest,
            LogMarks.HISTORY_FROM to newest + 9,
            LogMarks.CLEARED_UP_TO to "lots"
        )
        marks.restored(newest)
        assertEquals(newest, marks.long(LogMarks.HIDDEN_UP_TO))
        assertEquals(newest, marks.long(LogMarks.SEEN_UP_TO))
        assertEquals(newest, marks.long(LogMarks.HISTORY_FROM))
        assertNull("not a number: gone", marks.string(LogMarks.CLEARED_UP_TO))
    }

    /** The :script process keeps nothing in memory: it reads each mark as home last wrote it. */
    @Test
    fun theScriptProcessReadsWhatHomeWrote() {
        val elsewhere = LogMarks(context, inMemory = false)
        marks.set(LogMarks.HIDDEN_UP_TO to 11L)
        marks.flush()
        assertEquals(11L, elsewhere.long(LogMarks.HIDDEN_UP_TO))
        marks.set(LogMarks.HIDDEN_UP_TO to 12L)
        marks.flush()
        assertEquals(12L, elsewhere.long(LogMarks.HIDDEN_UP_TO))
    }

    /** Both threw in home, on the main thread and on the one that writes. */
    @Test
    fun homeGoesOnWithoutTheStoredMarks() {
        val store = Broken(mapOf(LogMarks.HIDDEN_UP_TO to "7", LogMarks.SEEN_UP_TO to "8", LogMarks.FILTER to "only feeds"))
        assertEquals(0L, store.marks.long(LogMarks.HIDDEN_UP_TO))
        store.marks.set(LogMarks.SEEN_UP_TO to 9L, LogMarks.FILTER to null)
        assertEquals("the change is there at once", 9L, store.marks.long(LogMarks.SEEN_UP_TO))
        store.marks.flush()

        store.broken = false
        assertEquals("the stored one is read again", 7L, store.marks.long(LogMarks.HIDDEN_UP_TO))
        assertEquals("the change made meanwhile stays", 9L, store.marks.long(LogMarks.SEEN_UP_TO))
        assertNull(store.marks.string(LogMarks.FILTER))
        store.marks.set(LogMarks.HISTORY_FROM to 3L)
        store.marks.flush()
        assertEquals(
            "what wasn't stored goes with the next change",
            mapOf(LogMarks.HIDDEN_UP_TO to "7", LogMarks.SEEN_UP_TO to "9", LogMarks.HISTORY_FROM to "3"),
            store.stored.toMap(),
        )
    }

    /** Home changes a mark on the main thread: memory has it at once, and the database gets every change in order. */
    @Test
    fun changesReachTheDatabaseInOrder() {
        val elsewhere = LogMarks(context, inMemory = false)
        for (id in 1L..50L) marks.set(LogMarks.SEEN_UP_TO to id)
        assertEquals("in memory at once", 50L, marks.long(LogMarks.SEEN_UP_TO))
        marks.flush()
        assertEquals("the last one wins in the database", 50L, elsewhere.long(LogMarks.SEEN_UP_TO))
    }
}
