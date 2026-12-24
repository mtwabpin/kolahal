// LAST_UPDATED: [2026-12-25 Fri 00:54]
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
        // Both ways SQLite writes it, under the line that names the database.
        for (text in listOf("unable to get the page. error code=", "btreeInitPage() returns error code ")) {
            val line = "*** in database main ***\nTree 4 page 9: $text"
            // The phone couldn't read a page (10, 266), or had no memory for it (7).
            for (code in listOf(10, 266, 7)) assertFalse("$text$code", DamagedDb.tellsOfDamage("$line$code"))
            // A page that makes no sense (11), and a file that ends before its page (522).
            for (code in listOf(11, 522)) assertTrue("$text$code", DamagedDb.tellsOfDamage("$line$code"))
        }
        assertTrue(DamagedDb.tellsOfDamage("row 12 missing from index logs_kind_ts"))
    }

    @Test
    fun theLineSaysWhatStartsEmpty() {
        val hints = "\nThe damaged file is kept\nTap for Settings → Backup → Import a backup\nWithout a backup, run 'backup start-over'"
        assertEquals("Kolahal's database was damaged\nNotes, todos, reminders, plugins and the log start empty$hints", DamagedDb.line(DamagedDb.MAIN))
        assertEquals("The feeds' database was damaged\nFeeds, their items and what you saved start empty$hints", DamagedDb.line(DamagedDb.FEEDS))
    }

    /** With a safety copy, a tap leads to it, and the line still names the other two ways. */
    @Test
    fun theLineOffersTheSafetyCopy() = assertEquals(
        "Kolahal's database was damaged\nNotes, todos, reminders, plugins and the log start empty\nThe damaged file is kept\n" +
                "Tap to see what the safety copy of 20 Dec 2026 has\nOr use Settings → Backup → Import a backup\nWithout either, run 'backup start-over'",
        DamagedDb.line(DamagedDb.MAIN, "20 Dec 2026"),
    )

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
