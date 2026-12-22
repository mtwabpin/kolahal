// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The values of an SQL statement as SQLite gets them ([RunDb.values]), and Android's errors in a plugin's words. */
class RunDbValuesTest {
    private fun one(value: Any?) = RunDb.values(listOf(value), 1, pad = false).single()
    private fun refused(block: () -> Unit) = runCatching(block).exceptionOrNull()?.message ?: throw AssertionError("nothing was refused")

    @Test
    fun aWholeNumberStaysWhole() {
        assertEquals(3L, one(3.0))
        assertEquals(3L, one(3))
        assertEquals(-3L, one(-3.0))
        assertEquals(RunDb.MAX_WHOLE, one(RunDb.MAX_WHOLE.toDouble()))
        // Lua's own whole numbers are longer than a double's.
        assertEquals(Long.MAX_VALUE, one(Long.MAX_VALUE))
        assertEquals(71.4, one(71.4))
        assertEquals(1e300, one(1e300))
        assertEquals(Double.POSITIVE_INFINITY, one(Double.POSITIVE_INFINITY))
    }

    @Test
    fun theOtherValues() {
        assertEquals(null, one(null))
        assertEquals("3", one("3"))
        assertEquals("", one(""))
        assertEquals(1L, one(true))
        assertEquals(0L, one(false))
        assertTrue(refused { one(Double.NaN) }.startsWith("A value isn't a number"))
        assertTrue(refused { one(listOf(1)) }.startsWith("A list or a table can't be a value"))
        assertTrue(refused { one(emptyMap<String, Any?>()) }.startsWith("A list or a table can't be a value"))
    }

    @Test
    fun asManyValuesAsMarks() {
        assertEquals("The SQL has 1 ?, and got 2 values", refused { RunDb.values(listOf(1, 2), 1, pad = false) })
        assertEquals("The SQL has 2 ? marks, and got 1 value", refused { RunDb.values(listOf(1), 2, pad = false) })
        // A Lua list ends before a nil at its end.
        assertEquals(listOf(1L, null, null), RunDb.values(listOf(1), 3, pad = true))
        assertEquals("The SQL has 0 ? marks, and got 1 value", refused { RunDb.values(listOf(1), 0, pad = true) })
        assertEquals(emptyList<Any?>(), RunDb.values(emptyList(), 0, pad = false))
    }

    /** SQLite's own words, without its codes, the statement Android repeats, and the file's path. */
    @Test
    fun androidsErrorsArePlain() {
        fun plain(message: String?) = PluginDb.plain(message, "/data/x/7.db")
        assertEquals("no such table: weight", plain("no such table: weight (code 1 SQLITE_ERROR): , while compiling: SELECT * FROM weight"))
        assertEquals("no such table: weight", plain("no such table: weight (code 1): , while compiling: SELECT * FROM weight"))
        assertEquals("UNIQUE constraint failed: weight.day", plain("UNIQUE constraint failed: weight.day (code 1555 SQLITE_CONSTRAINT_PRIMARYKEY[1555])"))
        assertEquals("Can't open the database", plain("Can't open /data/x/7.db (code 14 SQLITE_CANTOPEN)"))
        assertEquals("The statement failed", plain(null))
    }
}
