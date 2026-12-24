// LAST_UPDATED: [2026-12-25 Fri 00:33]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    /** Plain digits, as [java.time.LocalDate] writes them, whatever the language: `%02d` would write Persian or Bengali ones. */
    private fun day(n: Int) = "kolahal-backup-2026-10-${n.toString().padStart(2, '0')}.json"
    private fun zip(n: Int) = day(n).removeSuffix(".json") + ".zip"

    /** A folder Kolahal can't use gets a tap to pick one; a backup too big doesn't, as no folder fixes that. */
    @Test
    fun onlyAFolderProblemOffersTheFolderPicker() {
        val (folder, folderTap) = AutoBackup.failure(IllegalStateException("the backup folder can't be written: run 'backup dir'"))
        assertEquals(
            "Automatic backup failed\nThe backup folder can't be written: run 'backup dir'\nTap to pick the folder",
            folder
        )
        assertEquals("backup dir", folderTap.values[LogContext.RUN])
        val (big, bigTap) = AutoBackup.failure(Backup.TooBig("the backup would be 70 MB, more than the 64 MB import limit"))
        assertEquals(
            "Automatic backup failed\nThe backup would be 70 MB, more than the 64 MB import limit",
            big
        )
        assertEquals(null, bigTap.values[LogContext.RUN])
        // Nor does another folder give the phone more memory or storage.
        val (memory, memoryTap) = AutoBackup.failure(OutOfMemoryError("Failed to allocate a 134217744 byte allocation"))
        assertEquals("Automatic backup failed\nThere isn't enough memory on the phone", memory)
        assertEquals(null, memoryTap.values[LogContext.RUN])
        val (full, fullTap) = AutoBackup.failure(java.io.IOException(Saving.FULL))
        assertEquals("Automatic backup failed\nThe phone's storage is full", full)
        assertEquals(null, fullTap.values[LogContext.RUN])
    }

    /** The oldest automatic backups go past the newest few; a backup you exported by hand, or anything else, stays. */
    @Test
    fun onlyOldAutomaticBackupsGo() {
        val sizes = (listOf(
            day(25),
            day(27),
            day(26),
            "kolahal-backup.json",
            "notes.txt",
            day(24),
            "kolahal-backup-2026-10-28.tmp.json"
        )).associateWith { 100L }
        assertEquals(listOf(day(25), day(24)), AutoBackup.expired(sizes, day(27), 2))
        assertEquals(emptyList<String>(), AutoBackup.expired(sizes, day(27), 7))
    }

    /** A backup without some database may never push out the last one that has it. A complete one makes the incomplete ones needless. */
    @Test
    fun anIncompleteBackupSendsNoCompleteOneAway() {
        fun part(n: Int) = zip(n).replace(".zip", "-incomplete.zip")
        val sizes = listOf(zip(20), zip(21), part(22), part(23), part(24)).associateWith { 100L }
        assertEquals(emptyList<String>(), AutoBackup.expired(sizes, part(24), 3))
        assertEquals(listOf(part(23), part(22)), AutoBackup.expired(sizes, part(24), 1))
        assertEquals(listOf(part(24), part(23), part(22), zip(20)).sorted(), AutoBackup.expired(sizes + (zip(24) to 100L), zip(24), 2).sorted())
        assertEquals("a newer incomplete one stays", listOf(part(22)), AutoBackup.expired(sizes + (zip(22) to 100L), zip(22), 7))
        assertTrue(AutoBackup.isBackup(part(24)))
    }

    /** Android lets a provider report no size, and a file then reads as empty: every backup must not go for that. */
    @Test
    fun readingAsEmptyCostsNothing() {
        val sizes = (20..27).associate { day(it) to 0L }
        assertEquals(emptyList<String>(), AutoBackup.expired(sizes, day(27), 3))
    }

    /** One that reads as empty doesn't push a real one out, and goes itself once it's past those kept. */
    @Test
    fun anEmptyFileDoesntCount() {
        val sizes = mapOf(
            day(1) to 100L,
            day(2) to 0L,
            day(3) to 100L,
            day(4) to 100L,
            day(5) to 0L,
            day(6) to 100L,
            day(7) to 0L
        )
        assertEquals(listOf(day(3), day(2), day(1)), AutoBackup.expired(sizes, day(7), 3))
        assertEquals(listOf(day(2), day(1)), AutoBackup.expired(sizes, day(7), 4))
    }

    /** The older `.json` files count with the zips, in the order of their days. */
    @Test
    fun olderJsonFilesCountToo() {
        val sizes = listOf(day(22), day(23), day(24), zip(25), zip(26), zip(27)).associateWith { 100L }
        assertEquals(listOf(day(23), day(22)), AutoBackup.expired(sizes, zip(27), 4))
        assertEquals(listOf(zip(25), day(24), day(23), day(22)), AutoBackup.expired(sizes, zip(27), 2))
    }

    /** The day's zip takes the place of a `.json` of that day, however many are kept. Another day's pair stays. */
    @Test
    fun aZipReplacesTheJsonOfItsDay() {
        val sizes = listOf(day(26), zip(26), day(27), zip(27)).associateWith { 100L }
        assertEquals(listOf(day(27)), AutoBackup.expired(sizes, zip(27), 7))
        // Also where the provider reports no size.
        assertEquals(listOf(day(27)), AutoBackup.expired(sizes.mapValues { 0L }, zip(27), 7))
    }

    /** What keeps a plugin out of the backup folder knows both kinds, and no other file. */
    @Test
    fun bothKindsAreBackups() {
        assertTrue(AutoBackup.isBackup(day(27)))
        assertTrue(AutoBackup.isBackup(zip(27)))
        for (other in listOf("kolahal-backup.zip", "kolahal-backup-2026-10-27.tmp.zip", "kolahal-backup-2026-10-27.zip.txt", "x" + zip(27)))
            assertFalse(other, AutoBackup.isBackup(other))
    }

    private val today = java.time.LocalDate.of(2026, 10, 27)
    private fun name(vararg there: String, mine: String? = null, incomplete: Boolean = false) =
        AutoBackup.nameOf(today, incomplete, mine) { there.toList() }

    /**
     * A phone that was reset, or a second one, picks the folder that has a backup of today, and backs up what little it has.
     * That file isn't its own, so it stays, and the new one gets a number. Its own of today is replaced, number and all.
     */
    @Test
    fun onlyItsOwnBackupOfTheDayIsReplaced() {
        assertEquals(zip(27), name())
        assertEquals("other days don't matter", zip(27), name(zip(26), day(25), "notes.txt"))
        assertEquals("kolahal-backup-2026-10-27-2.zip", name(zip(26), zip(27)))
        assertEquals("kolahal-backup-2026-10-27-2.zip", name(day(27)))
        assertEquals("kolahal-backup-2026-10-27-4.zip", name(zip(27), "kolahal-backup-2026-10-27-3-incomplete.zip"))
        assertEquals("kolahal-backup-2026-10-27-2-incomplete.zip", name(zip(27), incomplete = true))
        assertEquals(zip(27), name(zip(27), mine = zip(27)))
        assertEquals("kolahal-backup-2026-10-27-2.zip", name(zip(27), mine = "kolahal-backup-2026-10-27-2-incomplete.zip"))
        assertTrue(AutoBackup.isBackup("kolahal-backup-2026-10-27-2.zip"))
        assertTrue(AutoBackup.isBackup("kolahal-backup-2026-10-27-12-incomplete.zip"))
    }

    /** Another's backup of the same day is never deleted, however few are kept. The next day it is one of the older ones. */
    @Test
    fun anothersBackupOfTheDayStays() {
        val second = "kolahal-backup-2026-10-27-2.zip"
        val sizes = listOf(zip(25), zip(26), zip(27), second).associateWith { 100L }
        assertEquals(listOf(zip(26), zip(25)), AutoBackup.expired(sizes, second, 1))
        assertEquals(listOf(zip(26), zip(25)), AutoBackup.expired(sizes, zip(27), 1))
        assertEquals(listOf(zip(25)), AutoBackup.expired(sizes, second, 3))
        assertEquals(listOf(second, zip(26), zip(25)), AutoBackup.expired(sizes + (zip(28) to 100L), zip(28), 2))
        // Its incomplete one of today too. The one with the same number is its own.
        val part = second.replace(".zip", "-incomplete.zip")
        assertEquals(emptyList<String>(), AutoBackup.expired(listOf(zip(27), part).associateWith { 100L }, zip(27), 7))
        assertEquals(listOf(part), AutoBackup.expired(listOf(zip(27), second, part).associateWith { 100L }, second, 7))
    }

    /** With the clock set back, today's isn't the newest by name: it still stays. */
    @Test
    fun theOneJustWrittenStays() {
        val sizes = mapOf(day(27) to 100L, day(26) to 100L, day(25) to 100L, day(20) to 100L)
        assertEquals(listOf(day(25)), AutoBackup.expired(sizes, day(20), 2))
    }
}
