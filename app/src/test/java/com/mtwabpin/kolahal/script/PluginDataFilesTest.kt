// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The data files a plugin brings: their names and limits ([PluginDataFiles]), in a plugin list ([ScriptCatalog.dataFiles]) and in a zip ([PluginFile]). */
class PluginDataFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sha = "a".repeat(64)
    private val mb = 1024L * 1024

    private fun listed(name: String, size: Any? = 9, hash: Any? = sha, path: String = "scripts/words/data/$name") =
        mapOf("name" to name, "size" to size, "sha256" to hash, "path" to path)

    private fun read(vararg files: Map<String, Any?>) = ScriptCatalog.dataFiles("words", files.toList())

    @Test
    fun aDataFilesName() {
        for (good in listOf("words.json", "a.jsonl", "9-birds.json", "a".repeat(40) + ".json")) assertTrue(good, PluginDataFiles.isData(good))
        for (bad in listOf("words", "words.csv", "Words.json", "../words.json", "a/b.json", ".json", "-a.json", "a_b.json", "a.json.zip", "a".repeat(41) + ".json", "a.json\n")) {
            assertFalse(bad, PluginDataFiles.isData(bad))
        }
    }

    @Test
    fun theyHaveLimits() {
        assertTrue(PluginDataFiles.fits(emptyMap()))
        assertTrue(PluginDataFiles.fits(mapOf("a.json" to 64 * mb)))
        assertFalse(PluginDataFiles.fits(mapOf("a.json" to 64 * mb + 1)))
        assertFalse(PluginDataFiles.fits(mapOf("a.json" to 0L)))
        val four = (1..4).associate { "f$it.json" to 64 * mb }
        assertTrue(PluginDataFiles.fits(four))
        assertFalse(PluginDataFiles.fits(four + ("g.json" to 1L)))
        assertFalse(PluginDataFiles.fits((1..21).associate { "f$it.json" to 1L }))
    }

    @Test
    fun aListNamesThem() {
        assertEquals(emptyList<ScriptCatalog.PackFile>(), ScriptCatalog.dataFiles("words", null))
        assertEquals(
            listOf(ScriptCatalog.PackFile("words.json", "scripts/words/data/words.json", 9, sha)),
            read(listed("words.json", 9.0, sha.uppercase())),
        )
        // An entry that can't be right isn't read at all, so the plugin isn't in the list.
        assertNull(read(listed("words.csv")))
        assertNull(read(listed("words.json", null)))
        assertNull(read(listed("words.json", 0)))
        assertNull(read(listed("words.json", 64 * mb + 1)))
        assertNull(read(listed("words.json", hash = "abc")))
        assertNull(read(listed("words.json", path = "scripts/other/data/words.json")))
        assertNull(read(listed("words.json"), listed("words.json")))
        assertNull(ScriptCatalog.dataFiles("words", "words.json"))
        assertNull(ScriptCatalog.dataFiles("words", listOf(1)))
    }

    /** Another data file is another version, and a plugin without any is recorded as before. */
    @Test
    fun aChangedDataFileIsAnotherVersion() {
        val plain = ScriptCatalog.Entry(
            "words", ScriptLang.LUA, "scripts/words/words.lua", title = "Words", desc = "", author = "", version = "1.0",
            tags = emptyList(), uses = emptyList(), on = emptyList(), command = false, every = null, at = emptyList(),
            requires = null, sha256 = sha,
        )
        fun with(hash: String) = plain.copy(data = listOf(ScriptCatalog.PackFile("words.json", "scripts/words/data/words.json", 9, hash)))
        assertEquals(sha, plain.stamp)
        assertNotEquals(sha, with(sha).stamp)
        assertNotEquals(with(sha).stamp, with("b".repeat(64)).stamp)
        assertEquals("they aren't installed with it", emptyList<ScriptCatalog.PackFile>(), with(sha).files)
    }

    // ---- a download ------------------------------------------------------------------------

    private val text = "0123456789".repeat(20_000).toByteArray()

    private fun of(bytes: ByteArray) = DataFile(
        "words.json", bytes.size.toLong(), MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }, "https://example.com/words.json",
    )

    /** The server has [bytes], and can go on in the middle of them if it [resumes]. Gives where each download began. */
    private fun serve(bytes: ByteArray, resumes: Boolean = true, cut: Int = Int.MAX_VALUE): List<Long> {
        val asked = ArrayList<Long>()
        PluginDataFiles.reader = { _, from ->
            asked += from
            when {
                !resumes || from == 0L -> PluginDataFiles.Reply(Cut(bytes.inputStream(), cut), 0)
                from > bytes.size -> PluginDataFiles.Reply("no".byteInputStream(), -1)
                else -> PluginDataFiles.Reply(bytes.inputStream(from.toInt(), bytes.size - from.toInt()), from)
            }
        }
        return asked
    }

    /** A connection that breaks after [left] bytes. */
    private class Cut(private val from: InputStream, private var left: Int) : InputStream() {
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) throw IOException("the connection broke")
            return from.read(b, off, minOf(len, left)).also { left -= it }
        }
    }

    @After
    fun tearDown() {
        PluginDataFiles.reader = null
    }

    private val to get() = File(folder.root, of(text).sha256)
    private val part get() = File(to.path + ".part")

    @Test
    fun aDownloadGoesOnWhereItWasCutShort() {
        serve(text, cut = 70_000)
        assertThrows(IOException::class.java) { PluginDataFiles.download(to, of(text)) }
        assertEquals(70_000L, part.length())
        assertFalse(to.exists())
        val asked = serve(text)
        var got = 0
        PluginDataFiles.download(to, of(text)) { got += it }
        assertEquals(listOf(70_000L), asked)
        assertEquals("what was there counts", text.size, got)
        assertArrayEquals(text, to.readBytes())
        assertFalse(part.exists())
    }

    @Test
    fun aServerThatCantGoOnGivesItWhole() {
        part.writeBytes(text.copyOf(500))
        val asked = serve(text, resumes = false)
        PluginDataFiles.download(to, of(text))
        assertEquals(listOf(500L), asked)
        assertArrayEquals(text, to.readBytes())
    }

    /** What was there is of another file, or longer than what the server has: once more from the beginning. */
    @Test
    fun aWrongBeginningIsLeftOut() {
        part.writeBytes(ByteArray(500))
        var asked = serve(text)
        PluginDataFiles.download(to, of(text))
        assertEquals(listOf(500L, 0L), asked)
        assertArrayEquals(text, to.readBytes())
        to.delete()
        part.writeBytes(ByteArray(text.size))
        asked = serve(text)
        PluginDataFiles.download(to, of(text))
        assertEquals("all of it was there", listOf(0L), asked)
        assertArrayEquals(text, to.readBytes())
    }

    /** The server has another file, which the plugin's data in use is made from: that one stays, and nothing of the download does. */
    @Test
    fun aWrongFileTouchesNoOther() {
        val old = "the old one".toByteArray()
        val inUse = File(folder.root, of(old).sha256).apply { writeBytes(old) }
        val asked = serve(old)
        val e = assertThrows(IOException::class.java) { PluginDataFiles.download(to, of(text)) }
        assertEquals("words.json doesn't match the plugin list\nUpdate the plugin, or check your internet connection", e.message)
        assertEquals("not twice", listOf(0L), asked)
        assertArrayEquals(old, inUse.readBytes())
        assertEquals(listOf(inUse.name), folder.root.list()!!.toList())
        serve(text + text)
        assertThrows(IOException::class.java) { PluginDataFiles.download(to, of(text)) }
        assertEquals("one that is too long", listOf(inUse.name), folder.root.list()!!.toList())
    }

    @Test
    fun whereAnAnswerBegins() {
        assertEquals(0L, PluginDataFiles.startOf(200, null))
        assertEquals(100L, PluginDataFiles.startOf(206, "bytes 100-199/200"))
        assertEquals(-1L, PluginDataFiles.startOf(206, null))
        assertEquals(-1L, PluginDataFiles.startOf(206, "bytes */200"))
        assertEquals(-1L, PluginDataFiles.startOf(416, "bytes */200"))
    }

    // ---- a zip -----------------------------------------------------------------------------

    private val code = "-- @data words.json, birds.jsonl\n-- @setup\nlog(1)"

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
    }.toByteArray()

    private fun datas(zip: ByteArray): Map<String, String> {
        val read = PluginFile.read(ByteArrayInputStream(zip))
        val out = LinkedHashMap<String, String>()
        PluginFile.eachData(ByteArrayInputStream(zip), read.data) { name, input -> out[name] = input.readBytes().toString(Charsets.UTF_8) }
        return out
    }

    @Test
    fun aZipHasThem() {
        val files = arrayOf("words.lua" to code.toByteArray(), "data/words.json" to "[1]".toByteArray(), "data/birds.jsonl" to "2".toByteArray())
        assertEquals(mapOf("words.json" to "[1]", "birds.jsonl" to "2"), datas(zip(*files)))
        assertEquals("a folder zipped whole", mapOf("words.json" to "[1]", "birds.jsonl" to "2"), datas(zip(*files.map { (name, b) -> "words/$name" to b }.toTypedArray())))
        assertEquals("one is missing", mapOf("words.json" to "[1]"), datas(zip(files[0], files[1])))
        // One that isn't named, or in another place, is left out.
        assertEquals(
            emptyMap<String, String>(),
            datas(zip(files[0], "data/other.json" to "3".toByteArray(), "words.json" to "3".toByteArray(), "x/data/words.json" to "3".toByteArray())),
        )
    }

    @Test
    fun aPluginWithDataFilesIsOneZip() {
        val s = Script(1, "words", ScriptLang.LUA, code, 0, true, false, null, null)
        assertTrue(PluginFile.isZip(s))
        val bytes = ByteArray(100_000) { (it * 31).toByte() }
        val file = File(folder.root, "f").apply { writeBytes(bytes) }
        val out = ByteArrayOutputStream()
        PluginFile.write(s, emptyMap(), out, mapOf("words.json" to file))
        val back = PluginFile.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals("words", back.name)
        assertEquals(code, back.code)
        assertEquals(mapOf("data/words.json" to "words.json"), back.data)
        PluginFile.eachData(ByteArrayInputStream(out.toByteArray()), back.data) { _, input -> assertArrayEquals(bytes, input.readBytes()) }
    }
}
