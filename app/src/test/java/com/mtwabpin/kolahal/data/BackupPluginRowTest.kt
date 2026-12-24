// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every column of a plugin's row is in the backup or is left out here, with why. [Backup] writes the plugins by hand, by
 * name, so a column it forgets comes back empty on a new phone, and nobody would know. Whole tables, preferences files and
 * folders have the same question in [StoresTest].
 */
class BackupPluginRowTest {
    /** Each column of `scripts` in the backup, and its key there as [Backup] writes it. */
    private val saved = mapOf(
        "name" to "\"name\"", "lang" to "\"lang\"", "code" to "\"code\"", "interval_min" to "\"every\"", "at_times" to "\"at\"",
        "enabled" to "\"enabled\"", "notify" to "\"notify\"", "access" to "\"access\"", "keeps_internet" to "KeptInternet.KEY",
    )

    private val leftOut = mapOf(
        "id" to "another phone gives the plugin another",
        "last_run" to "tells of a run on this phone",
        "last_status" to "tells of a run on this phone",
        "changed_at" to "the plugin is new on the other phone",
        "service_seen" to "says that you read About this service on this phone",
    )

    private fun source(name: String) = sourceFile("src/main/java/com/mtwabpin/kolahal/data/$name").readText()

    @Test
    fun everyColumnIsInTheBackupOrSaysWhyNot() {
        val columns = source("Db.kt").substringAfter("CREATE TABLE IF NOT EXISTS scripts (").substringBefore("\n            )")
            .trim().lines().map { it.trim().substringBefore(' ') }
        assertTrue("found too few columns: $columns", columns.size > 10)
        assertEquals("neither in the backup nor left out here", emptyList<String>(), columns - saved.keys - leftOut.keys)
        assertEquals("no such column", emptySet<String>(), saved.keys + leftOut.keys - columns.toSet())
        val written = source("Backup.kt").substringAfter("\"scripts\" to all.map {").substringBefore("PluginPack.saved")
        assertEquals("Backup doesn't write it", emptyList<String>(), saved.values.filter { "$it to " !in written })
    }
}
