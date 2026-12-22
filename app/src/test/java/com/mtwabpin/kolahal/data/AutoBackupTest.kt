// LAST_UPDATED: [2026-12-22 Tue 23:45]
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

    /** With the clock set back, today's isn't the newest by name: it still stays. */
    @Test
    fun theOneJustWrittenStays() {
        val sizes = mapOf(day(27) to 100L, day(26) to 100L, day(25) to 100L, day(20) to 100L)
        assertEquals(listOf(day(25)), AutoBackup.expired(sizes, day(20), 2))
    }
}
