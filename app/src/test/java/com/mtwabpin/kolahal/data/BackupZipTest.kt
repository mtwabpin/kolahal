// LAST_UPDATED: [2026-12-25 Fri 04:01]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.script.PluginDb
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * What is read of a backup's zip, and what isn't: the zip comes from outside, so its names, sizes and counts are only
 * claims. Every zip here is a real one, some with bytes changed afterwards. What a database holds is checked on a
 * device (BackupZipRestoreTest): here [wrongWith] says only whether its text starts with "bad".
 */
class BackupZipTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var folder: File

    /** A file beside [folder], which nothing may touch. */
    private lateinit var outside: File

    @Before
    fun setUp() {
        folder = temp.newFolder("work")
        outside = temp.newFile("outside.db").apply { writeText("mine") }
    }

    private val json = """{"kolahal":3,"aliases":{"a":"ü 🙂"}}"""

    private fun wrongWith(file: File): String? =
        "it has no tables".takeIf { file.inputStream().use { it.readNBytes(3) }.contentEquals("bad".toByteArray()) }

    /** A zip of [files], in their order. [raw]: not compressed, so a file's text is in the zip as it is. */
    private fun zipOf(vararg files: Pair<String, String>, raw: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            if (raw) zip.setLevel(0)
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** These bytes with each [from] made [to], of the same length, so every offset in the zip stays right. */
    private fun ByteArray.with(from: String, to: String): ByteArray {
        assertEquals(from.length, to.length)
        val text = toString(Charsets.ISO_8859_1)
        assertTrue(from, from in text)
        return text.replace(from, to).toByteArray(Charsets.ISO_8859_1)
    }

    /** These bytes with the size that the zip's list gives for the file [name] replaced by [size]. */
    private fun ByteArray.claiming(name: String, size: Int): ByteArray = copyOf().also { bytes ->
        val text = toString(Charsets.ISO_8859_1)
        // The last mention of the name is in the list at the end: its header is 46 bytes before it, the size at 24.
        val header = text.lastIndexOf(name) - 46
        assertEquals("PK\u0001\u0002", text.substring(header, header + 4))
        for (i in 0..3) bytes[header + 24 + i] = (size ushr (8 * i)).toByte()
    }

    private fun read(bytes: ByteArray, all: Long = BackupZip.MAX_ALL) = BackupZip.read(ByteArrayInputStream(bytes), folder, all, ::wrongWith)

    private fun refusal(bytes: ByteArray, all: Long = BackupZip.MAX_ALL): String {
        val failure = runCatching { read(bytes, all) }.exceptionOrNull()
        assertTrue("$failure", failure is IllegalStateException)
        assertEquals("mine", outside.readText())
        return failure!!.message!!
    }

    private fun BackupZip.Read.databases() = databases.associate { it.name to it.file.readText() }

    /** What is written is what is read, and the stream it goes to stays open. */
    @Test
    fun aRoundTrip() {
        val parts = listOf("kolahal.json" to json, "databases/weight.db" to "w".repeat(200_000), "databases/run-log_2.db" to "runs").mapIndexed { i, (name, text) ->
            BackupZip.Part(name, temp.newFile("part$i").apply { writeText(text) })
        }
        var closed = false
        val out = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
            }
        }
        BackupZip.zip(parts, out)
        assertFalse(closed)
        val back = read(out.toByteArray())
        assertEquals(json, back.text)
        assertEquals(mapOf("weight" to "w".repeat(200_000), "run-log_2" to "runs"), back.databases())
        assertEquals(emptyList<String>(), back.leftOut)
        // Each in a file of ours, in the folder given.
        assertTrue(back.databases.all { it.file.parentFile == folder })
        assertFalse("the zip's own copy goes", File(folder, "read.zip").exists())
    }

    /** The zip tells when it was made, for the question before a restore. One that doesn't say, and an older JSON, tell nothing. */
    @Test
    fun aZipTellsWhenItWasMade() {
        val out = ByteArrayOutputStream()
        BackupZip.zip(listOf(BackupZip.Part("kolahal.json", temp.newFile("made").apply { writeText(json) })), out)
        // A zip counts in steps of two seconds.
        assertTrue(System.currentTimeMillis() - read(out.toByteArray()).made!! in -2_000..60_000)

        val none = ByteArrayOutputStream()
        ZipOutputStream(none).use { zip ->
            zip.putNextEntry(ZipEntry("kolahal.json").apply { time = 315_619_200_000L })
            zip.write(json.toByteArray())
            zip.closeEntry()
        }
        assertNull(read(none.toByteArray()).made)
        assertNull(read(json.toByteArray()).made)
    }

    /** Before the question only the text is read: no database is looked at. */
    @Test
    fun withoutACheckNoDatabaseIsRead() {
        val back = BackupZip.read(ByteArrayInputStream(zipOf("kolahal.json" to json, "databases/weight.db" to "bad")), folder, check = null)
        assertEquals(json, back.text)
        assertTrue(back.databases.isEmpty() && back.leftOut.isEmpty())
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    /** Without a database it is a zip all the same. */
    @Test
    fun aZipWithoutDatabases() {
        val back = read(zipOf("kolahal.json" to json))
        assertEquals(json, back.text)
        assertTrue(back.databases.isEmpty() && back.leftOut.isEmpty())
    }

    /** What Kolahal 1.12 and older wrote is told by its first bytes, however short, and handed on as it is. */
    @Test
    fun anOlderJsonIsReadAsItIs() {
        for (text in listOf(json, "[1, 2]", "", "PK", "{}")) assertEquals(text, read(text.toByteArray()).text)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    /** The older file's limit is what it was. */
    @Test
    fun aJsonOverTheLimitIsRefused() {
        val large = object : java.io.InputStream() {
            override fun read() = ' '.code
            override fun read(b: ByteArray, off: Int, len: Int) = len.also { b.fill(32, off, off + len) }
        }
        val failure = runCatching { BackupZip.read(large, folder, check = ::wrongWith) }.exceptionOrNull()
        assertEquals("File is larger than 64 MB", failure?.message)
    }

    /** GitHub's Download ZIP: all in one folder, folders listed too, and other files of the repository beside the backup. */
    @Test
    fun gitHubsFolderIsFound() {
        for (top in listOf("backup-main/", "backup-main/phones/pixel/")) {
            val back = read(
                zipOf(
                    "backup-main/" to "", "backup-main/README.md" to "Hello", "${top}databases/" to "",
                    "${top}databases/weight.db" to "w", "${top}kolahal.json" to json, "backup-main/databases.txt" to "x",
                )
            )
            assertEquals(json, back.text)
            assertEquals(mapOf("weight" to "w"), back.databases())
        }
    }

    /** The backup nearest the top counts, with the databases beside it only. */
    @Test
    fun theOneNearestTheTopCounts() {
        val back = read(zipOf("old/kolahal.json" to "{}", "old/databases/weight.db" to "old", "kolahal.json" to json, "databases/weight.db" to "new"))
        assertEquals(json, back.text)
        assertEquals(mapOf("weight" to "new"), back.databases())
    }

    /** Two side by side: Kolahal doesn't guess. */
    @Test
    fun twoBackupsAreRefused() {
        assertEquals(
            "the zip has more than one backup\nMake a zip of one of its folders, then import that",
            refusal(zipOf("r/pixel/kolahal.json" to json, "r/tablet/kolahal.json" to json)),
        )
        // The same name twice is no backup of ours.
        assertTrue("more than one backup" in refusal(zipOf("kolahal.json" to json, "kolahal.jsoX" to "{}").with("kolahal.jsoX", "kolahal.json")))
    }

    @Test
    fun aZipWithoutABackupIsRefused() {
        val none = "not a Kolahal backup (no kolahal.json in the zip)"
        assertEquals(none, refusal(zipOf("holiday.jpg" to "x")))
        assertEquals(none, refusal(zipOf("kolahal-backup.json" to json, "__MACOSX/._kolahal.json" to "x")))
        assertEquals(none, refusal(zipOf("databases/weight.db" to "w")))
    }

    /** A name that leads out of the folder: the zip is refused, on every Android alike, and nothing is written there. */
    @Test
    fun aNameThatLeadsOutIsRefused() {
        for (name in listOf("../outside.db", "databases/../../outside.db", "/outside.db", "databases/..", "../kolahal.json"))
            assertEquals(name, "the zip is damaged or incomplete", refusal(zipOf("kolahal.json" to json, name to "theirs")))
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    /** Only the databases of plugins are read: any other name is skipped without a word. */
    @Test
    fun otherNamesAreSkipped() {
        val back = read(
            zipOf(
                "kolahal.json" to json, "databases/weight.db" to "w",
                "databases/weight.db-wal" to "x", "databases/a/b.db" to "x", "databases/.db" to "x", "databases/Upper.db" to "x",
                "databases/a b.db" to "x", "databases/a..b.db" to "x", "databases/${"n".repeat(41)}.db" to "x", "databases\\x.db" to "x", "kolahal.db" to "x",
            )
        )
        assertEquals(mapOf("weight" to "w"), back.databases())
        assertEquals(emptyList<String>(), back.leftOut)
    }

    /** One that isn't sound is left out with its reason, and its file goes. The rest is read. */
    @Test
    fun aDatabaseThatIsntSoundIsLeftOut() {
        val back = read(zipOf("kolahal.json" to json, "databases/broken.db" to "bad", "databases/none.db" to "", "databases/weight.db" to "w"))
        assertEquals(mapOf("weight" to "w"), back.databases())
        assertEquals(listOf("database of broken (it has no tables)", "database of none (empty)"), back.leftOut)
        assertEquals(back.databases.map { it.file.name }, folder.list().orEmpty().toList())
    }

    /** Bytes changed on the way don't pass: the zip's checksum finds them. In the text, there is nothing to restore. */
    @Test
    fun changedBytesAreFound() {
        val files = arrayOf("kolahal.json" to json, "databases/weight.db" to "weights of a year", "databases/sleep.db" to "s")
        val back = read(zipOf(*files, raw = true).with("weights of a year", "weights of a YEAR"))
        assertEquals(mapOf("sleep" to "s"), back.databases())
        assertEquals(listOf("database of weight (damaged)"), back.leftOut)
        assertEquals("the zip is damaged or incomplete", refusal(zipOf(*files, raw = true).with("aliases", "ALIASES")))
    }

    /** A size that isn't so, too small or too large, is a damaged file. */
    @Test
    fun aFalseSizeIsFound() {
        val zip = zipOf("kolahal.json" to json, "databases/weight.db" to "w".repeat(5_000), "databases/sleep.db" to "s")
        for (size in listOf(1, 4_999, 5_001, 60_000_000, Int.MAX_VALUE)) {
            val back = read(zip.claiming("databases/weight.db", size))
            assertEquals("$size", mapOf("sleep" to "s"), back.databases())
            assertEquals("$size", listOf("database of weight (damaged)"), back.leftOut)
        }
        assertEquals("the zip is damaged or incomplete", refusal(zip.claiming("kolahal.json", 1)))
    }

    /** A small zip that unpacks to more than a database may be, and says it is small: reading stops at the limit. */
    @Test
    fun aDatabaseOverTheLimitIsLeftOut() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("kolahal.json"))
            zip.write(json.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("databases/huge.db"))
            val mb = ByteArray(1024 * 1024)
            repeat((PluginDb.MAX_BYTES / mb.size).toInt() + 1) { zip.write(mb) }
            zip.closeEntry()
        }
        assertTrue(out.size() < 1024 * 1024)
        for (bytes in listOf(out.toByteArray(), out.toByteArray().claiming("databases/huge.db", 100))) {
            val back = read(bytes)
            assertEquals(listOf("database of huge (larger than 64 MB)"), back.leftOut)
            assertTrue(back.databases.isEmpty())
            assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        }
    }

    /** Each within its limit, and too much together: the whole zip is refused. What is skipped isn't read, so it doesn't count. */
    @Test
    fun tooMuchTogetherIsRefused() {
        val zip = zipOf("kolahal.json" to json, *Array(5) { "databases/d$it.db" to "x".repeat(300_000) }, "photo.jpg" to "x".repeat(900_000))
        assertTrue(refusal(zip, all = 1024L * 1024).startsWith("the files in the zip are over"))
        assertEquals(5, read(zip, all = 2L * 1024 * 1024).databases.size)
    }

    /** One plugin's database twice: neither is taken. */
    @Test
    fun aDatabaseListedTwiceIsLeftOut() {
        val back = read(zipOf("kolahal.json" to json, "databases/a.db" to "1", "databases/b.db" to "2").with("databases/b.db", "databases/a.db"))
        assertEquals(emptyMap<String, String>(), back.databases())
        assertEquals(listOf("database of a (in the zip more than once)"), back.leftOut)
    }

    /** A zip cut short, wherever that is, is refused: never read as a backup with fewer databases. */
    @Test
    fun aZipCutShortIsRefused() {
        val zip = zipOf("kolahal.json" to json, "databases/a.db" to "1".repeat(3_000), "databases/b.db" to "2".repeat(3_000))
        for (size in 4 until zip.size) assertEquals("$size", "the zip is damaged or incomplete", refusal(zip.copyOf(size)))
        assertNull(runCatching { read(zip) }.exceptionOrNull())
    }

    /** Bytes that only begin as a zip does. */
    @Test
    fun whatOnlyStartsAsAZipIsRefused() {
        assertEquals("the zip is damaged or incomplete", refusal("PK\u0003\u0004 and then a letter".toByteArray()))
        // A zip with nothing in it.
        assertTrue("no kolahal.json" in refusal(ByteArray(22).also { byteArrayOf(0x50, 0x4b, 5, 6).copyInto(it) }))
    }

    /** The line that names whose databases aren't in a backup. */
    @Test
    fun theLineNamesThePlugins() {
        assertNull(BackupZip.without(emptyList()))
        assertEquals("Without the database of weight, which couldn't be copied", BackupZip.without(listOf("weight")))
        assertEquals("Without the databases of runs, sleep and weight, which couldn't be copied", BackupZip.without(listOf("runs", "sleep", "weight")))
    }

    /** The zip says which databases it is without, so an import does too. Nobody else's comment is taken for that. */
    @Test
    fun theZipSaysWhatItIsWithout() {
        fun leftOut(vararg names: String): List<String> {
            val out = ByteArrayOutputStream()
            BackupZip.zip(listOf(BackupZip.Part("kolahal.json", temp.newFile().apply { writeText(json) })), out, names.toList())
            return read(out.toByteArray()).leftOut
        }
        assertEquals(emptyList<String>(), leftOut())
        assertEquals(
            listOf("database of runs (it couldn't be copied when the backup was made)", "database of weight (it couldn't be copied when the backup was made)"),
            leftOut("runs", "no name", "weight"),
        )
        val other = ByteArrayOutputStream()
        ZipOutputStream(other).use { zip ->
            zip.setComment("made by hand")
            zip.putNextEntry(ZipEntry("kolahal.json")); zip.write(json.toByteArray()); zip.closeEntry()
        }
        assertEquals(emptyList<String>(), read(other.toByteArray()).leftOut)
    }

    /** The bytes of a database come back as they were, those that are no text too. */
    @Test
    fun bytesStayAsTheyAre() {
        val bytes = ByteArray(300_000) { (it * 31 % 256).toByte() }
        val out = ByteArrayOutputStream()
        BackupZip.zip(
            listOf(
                BackupZip.Part("kolahal.json", temp.newFile().apply { writeText(json) }),
                BackupZip.Part("databases/weight.db", temp.newFile().apply { writeBytes(bytes) }),
            ),
            out,
        )
        assertArrayEquals(bytes, read(out.toByteArray()).databases.single().file.readBytes())
    }
}
