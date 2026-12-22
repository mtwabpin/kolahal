// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.zip.ZipFile

/** `files.zip` ([PluginZip]) and `http.base64` ([FileMarks]): what a script may write, and the bytes that come out. */
class PluginZipTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun refused(block: () -> Unit) = runCatching(block).exceptionOrNull()?.message ?: throw AssertionError("nothing was refused")
    private fun file(name: String, bytes: ByteArray): File = File(folder.root, name).apply { writeBytes(bytes) }

    /** Every byte there is, and no multiple of three. */
    private val bytes = ByteArray(200_000) { (it * 31 + it / 256).toByte() }

    @Test
    fun anEntryIsAFileOrATableOfOne() {
        val entries = PluginZip.entries(listOf("a.txt", mapOf("name" to "b/c.txt", "text" to ""), mapOf("file" to "saved/1", "name" to "d.db")))
        assertEquals(listOf(null, "b/c.txt", "d.db"), entries.map { it.name })
        assertEquals(listOf("a.txt", null, "saved/1"), entries.map { it.file })
        assertEquals(listOf(null, "", null), entries.map { it.text })
    }

    @Test
    fun whatIsNoEntry() {
        for (bad in listOf(null, "a.txt", emptyList<Any>(), listOf(1.0), listOf(null))) {
            assertTrue("$bad", refused { PluginZip.entries(bad) }.startsWith("files.zip expects a list of files"))
        }
        assertTrue(refused { PluginZip.entries(listOf(mapOf("text" to "x"))) }.startsWith("files.zip: file 1: a text needs a name"))
        assertTrue(refused { PluginZip.entries(listOf(mapOf("name" to "a"))) }.startsWith("files.zip: file 1: give it either file or text"))
        assertTrue(refused { PluginZip.entries(listOf(mapOf("name" to "a", "text" to "x", "file" to "b"))) }.startsWith("files.zip: file 1: give it either"))
        assertTrue(refused { PluginZip.entries(listOf("a", mapOf("name" to "b", "txt" to "x"))) }.startsWith("files.zip: file 2: no field 'txt'"))
        assertTrue(refused { PluginZip.entries(listOf(mapOf("name" to 1.0, "text" to "x"))) }.startsWith("files.zip: file 1: name is a text"))
    }

    /** Whoever unpacks the zip gets its files where their names say. */
    @Test
    fun noNameLeadsOutOfTheZipsFolder() {
        for (bad in listOf("", " ", "/a", "../a", "a/../b", "a/..", "./a", "a//b", "a/", "a\\b", "..", "a\nb", "a\u0000", "x".repeat(241))) {
            assertNotNull("this passed: $bad", PluginZip.nameProblem(bad))
        }
        for (good in listOf("a.txt", "notes/today.txt", "a/b/c.db", ".hidden", "é 日.txt", "..a")) assertNull(good, PluginZip.nameProblem(good))
        PluginZip.distinct(listOf("a", "b/a"))
        assertTrue(refused { PluginZip.distinct(listOf("A.txt", "b", "a.txt")) }.startsWith("files.zip: two files are named a.txt"))
    }

    @Test
    fun theZipHasEachFileWhole() {
        val out = File(folder.root, "out.zip")
        var asked = 0
        out.outputStream().use { stream ->
            PluginZip.write(listOf(PluginZip.Part("db/a.db", null, file("a", bytes)), PluginZip.Part("é.txt", "héllo 🙂", null)), stream) { asked++ }
        }
        assertEquals(2, asked)
        ZipFile(out).use { zip ->
            assertEquals(listOf("db/a.db", "é.txt"), zip.entries().asSequence().map { it.name }.toList())
            assertArrayEquals(bytes, zip.getInputStream(zip.getEntry("db/a.db")).readBytes())
            assertEquals("héllo 🙂", zip.getInputStream(zip.getEntry("é.txt")).readBytes().toString(Charsets.UTF_8))
        }
    }

    // ---- http.base64 -----------------------------------------------------------------------

    private fun FileMarks.Body.sent() = Buffer().also { writeTo(it) }.readByteArray()

    @Test
    fun aFileGoesInAsBase64ByteForByte() {
        val marks = FileMarks()
        for (size in listOf(0, 1, 2, 3, 4, 8191, 8192, 49_152, 49_153, bytes.size)) {
            val part = bytes.copyOf(size)
            val mark = marks.mark(file("f$size", part))
            val body = marks.body(Json.stringify(mapOf("content" to mark, "encoding" to "base64")), null)!!
            val sent = body.sent()
            assertEquals("$size bytes", body.contentLength(), sent.size.toLong())
            val json = Json.parse(sent.toString(Charsets.UTF_8)) as Map<*, *>
            assertEquals(Base64.getEncoder().encodeToString(part), json["content"])
            assertEquals("base64", json["encoding"])
            // A redirect sends it once more.
            assertArrayEquals(sent, body.sent())
        }
    }

    /** GitHub removes a file from a tree for `sha: null`, which Lua writes as 0/0, in the same body as files. */
    @Test
    fun aNumberThatIsNoneIsNullBesideAFile() {
        val marks = FileMarks()
        val mark = marks.mark(file("a", byteArrayOf(1, 2, 3)))
        val text = Json.stringify(listOf(mapOf("sha" to Double.NaN), mapOf("sha" to Double.POSITIVE_INFINITY), mapOf("content" to mark)))
        assertEquals("""[{"sha":null},{"sha":null},{"content":"AQID"}]""", marks.body(text, null)!!.sent().toString(Charsets.UTF_8))
    }

    @Test
    fun aMarkMeansNothingElsewhere() {
        val marks = FileMarks()
        val a = file("a", bytes)
        val mark = marks.mark(a)
        assertEquals("the same file has one mark", mark, marks.mark(a))
        assertTrue(marks.isIn("x $mark y"))
        assertEquals(listOf(a), marks.body("$mark $mark", null)!!.files)
        // Text alone, another run's mark, and one that this run never gave.
        assertNull(marks.body("plain", null))
        val other = FileMarks()
        assertFalse(other.isIn(mark))
        assertNull(other.body(mark, null))
        assertNull(marks.body(mark.replace("_0_", "_7_"), null))
    }
}
