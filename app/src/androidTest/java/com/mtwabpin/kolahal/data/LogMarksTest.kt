// LAST_UPDATED: [2026-12-23 Wed 18:43]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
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

    @Before
    fun setUp() {
        saved = marks.all()
    }

    @After
    fun tearDown() {
        marks.replaceAll(saved)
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
