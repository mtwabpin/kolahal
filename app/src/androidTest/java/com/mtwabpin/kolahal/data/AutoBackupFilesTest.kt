// LAST_UPDATED: [2026-12-25 Fri 00:25]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.net.Uri
import android.os.Build
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.TestFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** A failed automatic backup must not cost a real one. */
@RunWith(AndroidJUnit4::class)
class AutoBackupFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var folder: File
    private lateinit var dir: DocumentFile

    @Before
    fun setUp() {
        folder = File(context.cacheDir, "autobackup-test").apply { deleteRecursively(); mkdirs() }
        dir = DocumentFile.fromFile(folder)
    }

    @After
    fun tearDown() {
        folder.deleteRecursively()
    }

    private fun backup(day: Int, text: String = "backup") =
        File(folder, "kolahal-backup-2026-10-%02d.zip".format(day)).apply { writeText(text) }

    /** One that Kolahal 1.12 or older wrote. */
    private fun older(day: Int) = File(folder, "kolahal-backup-2026-10-%02d.json".format(day)).apply { writeText("older") }

    private fun names() = folder.list().orEmpty().sorted()

    /** What a backup does: writes to the file it's handed. */
    private fun writes(text: String): (Uri) -> Unit = { File(it.path!!).writeText(text) }

    /** Six empty files from failed days, then one good day: the real backups all stay. */
    @Test
    fun emptyFilesDontPushRealBackupsOut() {
        val real = (1..3).map { backup(it) }
        val empty = (10..15).map { backup(it, "") }
        val today = backup(20, "")
        val saved = AutoBackup.saveTo(dir, today.name, keep = 7, write = writes("today"))
        assertEquals(today.name, saved)
        assertEquals("today", today.readText())
        assertEquals((real + empty + today).map { it.name }, names())
    }

    /** A provider that reports no size reads as if every file were empty: none goes for that. */
    @Test
    fun filesThatReadAsEmptyStay() {
        val old = (1..5).map { backup(it, "") }
        val name = "kolahal-backup-2026-10-20.zip"
        AutoBackup.saveTo(dir, name, keep = 3, write = writes("today"))
        assertEquals(old.map { it.name } + name, names())
    }

    @Test
    fun onlyRealBackupsCountTowardsKeep() {
        (1..5).forEach { backup(it) }
        val today = backup(20)
        AutoBackup.saveTo(dir, today.name, keep = 3, write = writes("today"))
        assertEquals(listOf(backup(4).name, backup(5).name, today.name), names())
    }

    /** While a damaged database is set aside, an older backup may be the last with its rows. The others deleted the oldest two. */
    @Test
    fun noOldBackupGoesWhenNoneMay() {
        val old = (1..5).map { backup(it) }
        val name = "kolahal-backup-2026-10-20-incomplete.zip"
        AutoBackup.saveTo(dir, name, keep = 3, deletesOld = false, write = writes("today"))
        assertEquals(old.map { it.name } + name, names())
    }

    /** Written aside, then in place of the day's earlier one, with nothing else left in the folder. */
    @Test
    fun aSecondBackupThatDayReplacesTheFirst() {
        val today = backup(20, "earlier today")
        AutoBackup.saveTo(dir, today.name, keep = 7, write = writes("later"))
        assertEquals("later", today.readText())
        assertEquals(listOf(today.name), names())
    }

    /** Today's file from another phone, or from before this one was reset, stays beside the numbered one. */
    @Test
    fun anothersBackupOfTheDayIsLeftAsItIs() {
        val other = backup(20, "everything")
        val old = (1..2).map { backup(it) }
        val name = "kolahal-backup-2026-10-20-2.zip"
        repeat(2) { AutoBackup.saveTo(dir, name, keep = 1, write = writes("nearly nothing")) }
        assertEquals(listOf(name, other.name), names())
        assertEquals("everything", other.readText())
        assertFalse(old.any { it.exists() })
    }

    /** The write fails: no file left behind, whatever was there stays, and the failure still shows. */
    @Test
    fun aFailedWriteLeavesNothingNew() {
        val old = backup(1)
        try {
            AutoBackup.saveTo(
                dir,
                "kolahal-backup-2026-10-20.zip",
                keep = 7
            ) { throw IOException("disk full") }
            fail("the failure must reach the caller, to be logged")
        } catch (e: IOException) {
            assertEquals("disk full", e.message)
        }
        assertEquals(listOf(old.name), names())
    }

    /** Today's backup, already written, stays when writing it again fails partway. */
    @Test
    fun aFailedWriteKeepsTodaysExistingFile() {
        val today = backup(20, "earlier today")
        runCatching {
            AutoBackup.saveTo(dir, today.name, keep = 7) { uri ->
                File(uri.path!!).writeText("part of")
                throw IOException("disk full")
            }
        }
        assertEquals(listOf(today.name), names())
        assertTrue(today.exists())
        assertEquals("earlier today", today.readText())
        assertFalse(names().isEmpty())
    }

    /** The day's `.json` goes once the zip is in place, and older ones count toward those kept. */
    @Test
    fun aZipTakesThePlaceOfTheDaysJson() {
        val old = (1..4).map { older(it) }
        older(20)
        val name = "kolahal-backup-2026-10-20.zip"
        AutoBackup.saveTo(dir, name, keep = 3, write = writes("today"))
        assertEquals(listOf(old[2].name, old[3].name, name), names())
    }

    /** A zip that can't be written costs the day's `.json` nothing, nor any other. */
    @Test
    fun aFailedZipKeepsTheDaysJson() {
        val all = listOf(1, 2, 20).map { older(it).name }
        runCatching { AutoBackup.saveTo(dir, "kolahal-backup-2026-10-20.zip", keep = 1) { throw IOException("disk full") } }
        assertEquals(all, names())
    }

    /** A file that isn't whole, though nothing failed, is no backup: the earlier ones stay. */
    @Test
    fun aFileThatIsntWholeReplacesNothing() {
        val today = backup(20, "earlier today")
        val old = backup(1)
        val failure = runCatching {
            AutoBackup.saveTo(dir, today.name, keep = 1, whole = { false }, write = writes("half"))
        }.exceptionOrNull()
        assertEquals("${today.name} wasn't saved whole", failure?.message)
        assertEquals(listOf(old.name, today.name), names())
        assertEquals("earlier today", today.readText())
    }

    /** What a backup of an earlier day left unfinished goes with the next one that is written. Other files stay. */
    @Test
    fun anUnfinishedFileOfAnEarlierDayGoes() {
        File(folder, "kolahal-backup-2026-10-03.tmp.zip").writeText("half")
        File(folder, "kolahal-backup-2026-10-04.tmp.json").writeText("half")
        File(folder, "holiday.tmp.zip").writeText("mine")
        val name = "kolahal-backup-2026-10-20.zip"
        AutoBackup.saveTo(dir, name, keep = 7, write = writes("today"))
        assertEquals(listOf("holiday.tmp.zip", name), names())
    }

    /** A folder as the picker gives it, whose app may not rename files: the zip is there under its name, whole, and nothing beside it. */
    @Test
    fun aFolderThatCantRenameGetsTheWholeFileToo() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val source = File(context.cacheDir, "autobackup-test-source.zip")
        val name = "kolahal-backup-2026-10-20.zip"
        try {
            for (renames in listOf(true, false)) {
                folder.deleteRecursively()
                folder.mkdirs()
                val picked = TestFolder(context, folder).apply { this.renames = renames }
                val tree = DocumentFile.fromTreeUri(picked.context, picked.tree)!!
                older(20)
                for (text in listOf("first ".repeat(50_000), "second")) {
                    source.writeText(text)
                    AutoBackup.saveTo(
                        tree, name, keep = 7,
                        whole = { Files.sizeOf(picked.context, it) == source.length() },
                    ) { Files.writeFile(picked.context, it, source) }
                    assertEquals("renames: $renames", listOf(name), names())
                    assertEquals(text, File(folder, name).readText())
                }
            }
        } finally {
            source.delete()
        }
    }

    /** Where files can't be renamed, writing the second copy may fail: the first one, which is whole, stays. */
    @Test
    fun theCopyStaysWhenTheRealFileFails() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val picked = TestFolder(context, folder).apply { renames = false }
        var writes = 0
        runCatching {
            AutoBackup.saveTo(DocumentFile.fromTreeUri(picked.context, picked.tree)!!, "kolahal-backup-2026-10-20.zip", keep = 7) { uri ->
                picked.context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write("whole".toByteArray()) }
                if (++writes == 2) throw IOException("disk full")
            }
        }
        assertEquals(2, writes)
        assertEquals(listOf("kolahal-backup-2026-10-20.tmp.zip"), names())
        assertEquals("whole", File(folder, names().single()).readText())
    }
}
