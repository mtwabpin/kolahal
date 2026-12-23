// LAST_UPDATED: [2026-12-23 Wed 19:36]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What tells damage from a read that went wrong once, and that every database says what happens to a damaged one ([DamagedDb]). */
class DamagedDbTest {
    @Test
    fun onlyDamageIsDamage() {
        assertFalse(DamagedDb.tellsOfDamage("ok"))
        // The phone couldn't read a page (10, 266), or had no memory for it (7).
        for (code in listOf(10, 266, 7)) assertFalse("$code", DamagedDb.tellsOfDamage("Tree 4 page 9: btreeInitPage() returns error code $code"))
        // A page that makes no sense (11), and a file that ends before its page (522).
        for (code in listOf(11, 522)) assertTrue("$code", DamagedDb.tellsOfDamage("Tree 4 page 9: btreeInitPage() returns error code $code"))
        assertTrue(DamagedDb.tellsOfDamage("row 12 missing from index logs_kind_ts"))
    }

    @Test
    fun aMovedFileTellsWhichDatabaseItWas() {
        assertEquals("kolahal.db", DamagedDb.movedFrom("kolahal.db-20261223-201455-038"))
        for (other in listOf("kolahal.db", "kolahal.db-20261223-201455-038-wal", "kolahal.db-20261223-201455-038.done"))
            assertNull(other, DamagedDb.movedFrom(other))
    }

    /** Without a handler of its own, Android deletes a database it finds damaged. */
    @Test
    fun noDatabaseIsLeftToAndroidsHandler() {
        val sources = sourceFile("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        val helpers = sources.filter { Regex("""\bSQLiteOpenHelper\(""").containsMatchIn(it.readText()) }.map { it.name }
        assertEquals("extend KeptDb", listOf("KeptDb.kt"), helpers)
        val opening = sources.filter { Regex("""\bopen(OrCreate)?Database\(""").containsMatchIn(it.readText()) }
        assertTrue(opening.isNotEmpty())
        assertEquals(emptyList<String>(), opening.filter { "DatabaseErrorHandler" !in it.readText() && "setErrorHandler" !in it.readText() }.map { it.name })
    }
}
