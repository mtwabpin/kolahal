// LAST_UPDATED: [2026-12-25 Fri 01:54]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.graphics.Bitmap
import android.net.Uri
import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.PluginBackup
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.shader.ShaderImages
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * `backup.text()` with a heavy backup: an imported font of almost 10 MB and shader photos of 2048 px a side,
 * which travel as base64, made the way the app makes them ([FontFiles.importFrom], [ShaderImages.save] and
 * [ShaderImages.restore]). A Lua plugin and a JavaScript one each send it with `http.request` (PUT, with `auth`)
 * to a server on this phone, which checks that it arrived whole: its length and SHA-256 are the backup's.
 *
 * Each step is timed, and the native memory a run added at most is measured against what [RunWatchdog] allows
 * a Lua run in `:script` (128 MB). Everything goes to logcat under [TAG]: `adb logcat -s BackupUpload`.
 *
 * The test runs in home's process, so a run's `backup.text` makes the backup there at once, as code typed at the
 * prompt does. A plugin in `:script` gets it through [PluginBackup.fromHome] instead, which is timed on its own.
 *
 * What is a limit and what is a fault:
 * - A backup of a few MB must arrive whole from both languages, and one of about 30 MB from Lua.
 * - JavaScript passes Kolahal no string over 4 MB: over that, its run must stop with that limit, and nothing arrives.
 * - Near the import limit (about 50 MB), Lua is measured: the backup arrives whole, or the run stops with its
 *   memory limit, which is logged. Making a backup that big may run out of memory, as Export everything may:
 *   the test is skipped then. Anything else fails.
 */
@RunWith(AndroidJUnit4::class)
class BackupUploadTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notes = NoteStore.get(context)

    /** A shader name for the test's photos; no shader has it, and a backup takes every photo there is. */
    private val shader = "bk-upload-test"

    /** The font that was imported before the test, put back after it. */
    private var fontBefore: Pair<String, ByteArray>? = null

    @Before
    fun setUp() {
        fontBefore = FontFiles.customFile(context)?.let { it.name to it.readBytes() }
        // Text that isn't ASCII, as a real backup has: JavaScript keeps such a string at two bytes a character.
        notes.add("bk upload — ✓ ü 日本 🙂")
    }

    @After
    fun tearDown() {
        notes.all().filter { it.text.startsWith("bk upload") }.forEach { notes.remove(it.id) }
        ShaderImages.removeAll(context, shader)
        val dir = FontFiles.dir(context)
        listOf("custom.ttf", "custom.otf").forEach { File(dir, it).delete() }
        fontBefore?.let { (name, bytes) -> File(dir.apply { mkdirs() }, name).writeBytes(bytes) }
        File(context.cacheDir, "bk-upload-font.ttf").delete()
    }

    /** A web server on this phone that takes one PUT, reads its body as it comes, and keeps its length and SHA-256. */
    private class UploadServer : AutoCloseable {
        class Got(val length: Long, val sha: String, val authorization: String?, val firstByteAt: Long, val lastByteAt: Long)

        private val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/kolahal-backup.json"
        val got = AtomicReference<Got?>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    client.use { c ->
                        val input = BufferedInputStream(c.getInputStream(), 1 shl 16)
                        val headers = readHeaders(input)
                        val firstByteAt = System.currentTimeMillis()
                        val length = headers["content-length"]?.toLong() ?: 0L
                        val digest = MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(1 shl 16)
                        var read = 0L
                        while (read < length) {
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - read).toInt())
                            if (n < 0) break
                            digest.update(buffer, 0, n)
                            read += n
                        }
                        got.set(Got(read, hex(digest.digest()), headers["authorization"], firstByteAt, System.currentTimeMillis()))
                        c.getOutputStream().write("HTTP/1.1 201 Created\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }

        /** The request's header lines up to the empty line, by lowercase name. The body stays in [input]. */
        private fun readHeaders(input: BufferedInputStream): Map<String, String> {
            val lines = ArrayList<String>()
            val line = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) break
                if (b == '\n'.code) {
                    val text = line.toString().trimEnd('\r')
                    line.clear()
                    if (text.isEmpty()) break
                    lines += text
                } else line.append(b.toChar())
            }
            return lines.drop(1).filter { ':' in it }
                .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        }

        override fun close() = socket.close()
    }

    private companion object {
        const val TAG = "BackupUpload"
        const val MB = 1024.0 * 1024

        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

        /** The Authorization header the plugins' `auth = { user = "you", password = "pw" }` sends. */
        const val BASIC = "Basic eW91OnB3"
    }

    /**
     * The backup now: its UTF-8 length and SHA-256, and how long it took to make. The text is encoded a piece at a
     * time and not kept, so the test holds as little of it as it can. Throws [OutOfMemoryError] when there isn't memory for it.
     */
    private fun measure(): Triple<Long, String, Long> {
        val started = System.currentTimeMillis()
        val text = try {
            Backup(context).text()
        } catch (e: Backup.TooBig) {
            // What a person is told then. A backup over the import limit stays a failure.
            throw if ("enough memory" in e.message.orEmpty()) OutOfMemoryError(e.message) else e
        }
        val ms = System.currentTimeMillis() - started
        val digest = MessageDigest.getInstance("SHA-256")
        var length = 0L
        val sink = object : java.io.OutputStream() {
            override fun write(b: Int) {
                digest.update(b.toByte()); length++
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                digest.update(b, off, len); length += len
            }
        }
        java.io.OutputStreamWriter(sink, Charsets.UTF_8).use { w ->
            var i = 0
            while (i < text.length) {
                // Never between the two halves of an emoji: the writer would encode each half alone.
                var end = minOf(text.length, i + (1 shl 16))
                if (end < text.length && text[end - 1].isHighSurrogate()) end++
                w.write(text, i, end - i)
                i = end
            }
        }
        return Triple(length, hex(digest.digest()), ms)
    }

    /** Imports a font of [bytes] bytes as `font import` does: a TrueType font from the phone, made larger. */
    private fun importFont(bytes: Int) {
        val system = File("/system/fonts").listFiles().orEmpty()
            .filter { it.name.endsWith(".ttf") && it.length() < bytes }
            .filter { f -> f.inputStream().use { s -> ByteArray(4).also { s.read(it) } }.contentEquals(byteArrayOf(0, 1, 0, 0)) }
            .maxByOrNull { it.length() } ?: error("no TrueType font in /system/fonts")
        val file = File(context.cacheDir, "bk-upload-font.ttf")
        // The font's own tables, then bytes no table points to: Android loads it as the font it was.
        file.writeBytes(system.readBytes() + Random(7).nextBytes(bytes - system.length().toInt()))
        val imported = runCatching { FontFiles.importFrom(context, Uri.fromFile(file)) }
        if (imported.isFailure) {
            // If Android refuses the larger font, the file goes where an import puts it: a backup reads only its bytes.
            Log.i(TAG, "font import refused the padded font (${imported.exceptionOrNull()?.message}); copied it in place")
            listOf("custom.ttf", "custom.otf").forEach { File(FontFiles.dir(context), it).delete() }
            file.copyTo(File(FontFiles.dir(context).apply { mkdirs() }, "custom.ttf"), overwrite = true)
        }
        assertEquals(bytes.toLong(), FontFiles.customFile(context)?.length())
    }

    /**
     * Saves [count] photos for the test's shader, as a picked photo is saved: 2048 px a side, the most kept, of noise,
     * which a PNG can't make smaller. The first is drawn and saved; the others are restored from its file, as an
     * import does.
     */
    private fun addPhotos(count: Int) {
        val side = ShaderImages.MAX_SIDE
        val random = Random(11)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val row = IntArray(side)
        for (y in 0 until side) {
            for (x in 0 until side) row[x] = 0xFF000000.toInt() or random.nextInt(0x1000000)
            bitmap.setPixels(row, 0, side, 0, y, side, 1)
        }
        try {
            ShaderImages.save(context, shader, "photo1", bitmap)
        } finally {
            bitmap.recycle()
        }
        val bytes = ShaderImages.file(context, shader, "photo1").readBytes()
        for (i in 2..count) assertTrue(ShaderImages.restore(context, shader, "photo$i", bytes))
        Log.i(TAG, "a photo is ${"%.1f".format(bytes.size / MB)} MB as a PNG")
    }

    /** The most native memory grew while [block] ran, sampled every 20 ms. */
    private fun <T> nativePeak(block: () -> T): Pair<T, Long> {
        val base = Debug.getNativeHeapAllocatedSize()
        val peak = AtomicLong(base)
        val done = AtomicBoolean(false)
        val sampler = thread(isDaemon = true) {
            while (!done.get()) {
                peak.accumulateAndGet(Debug.getNativeHeapAllocatedSize()) { a, b -> maxOf(a, b) }
                Thread.sleep(20)
            }
        }
        val result = try {
            block()
        } finally {
            done.set(true)
            sampler.join()
        }
        return result to (peak.get() - base)
    }

    private fun lua(url: String) = """
        -- @uses backup, internet
        local text = backup.text()
        local r = http.request{ url = "$url", method = "PUT", body = text, contentType = "application/json",
          auth = { user = "you", password = "pw" }, timeout = 60 }
        return r.status .. " " .. #text
    """.trimIndent()

    private fun js(url: String) = """
        // @uses backup, internet
        const text = backup.text();
        const r = await http.request({ url: "$url", method: "PUT", body: text, contentType: "application/json",
          auth: { user: "you", password: "pw" }, timeout: 60 });
        return r.status + " " + text.length;
    """.trimIndent()

    private fun host(code: String, values: Map<String, Boolean> = mapOf("backup" to true, "internet" to true)) = HostApi(
        context, "bkupload", scriptId = null, notifyEnabled = false, grants = ScriptAccess.grants(code, values),
    )

    /** What one upload did. [error] is the run's error, null when it ended well. */
    private class Upload(val result: String?, val error: Throwable?, val got: UploadServer.Got?, val runMs: Long, val startedAt: Long, val nativeMb: Double)

    private fun upload(lang: String): Upload = UploadServer().use { server ->
        val engine: ScriptEngine = if (lang == "lua") LuaEngine() else JsEngine()
        val code = if (lang == "lua") lua(server.url) else js(server.url)
        System.gc()
        val startedAt = System.currentTimeMillis()
        val (outcome, native) = nativePeak {
            runCatching { runBlocking { engine.run(code, "bkupload", host(code), ScriptWorker.TIMEOUT_MS, false) } }
        }
        Upload(outcome.getOrNull(), outcome.exceptionOrNull(), server.got.get(), System.currentTimeMillis() - startedAt, startedAt, native / MB)
    }

    /**
     * Uploads from [lang] and checks what arrived against the backup made just before and just after (a line logged
     * meanwhile would change it). [strict]: it must arrive whole; else an engine's memory limit may stop it, logged.
     */
    private fun checkUpload(case: String, lang: String, strict: Boolean) {
        // Export everything itself may run out of memory at this size: then there is nothing to send, and the test says so.
        val before = try {
            measure()
        } catch (e: OutOfMemoryError) {
            Log.i(TAG, "$case: making the backup ran out of memory, as Export everything would: ${e.message}")
            assumeTrue("$case: making the backup ran out of memory (${e.message})", strict)
            throw e
        }
        val up = upload(lang)
        // Made again to compare with, as a line logged meanwhile changes it. Out of memory here, the first must match.
        val after = try {
            measure()
        } catch (_: OutOfMemoryError) {
            null
        }
        val got = up.got
        val line = buildString {
            append("$case $lang: backup ${"%.1f".format(before.first / MB)} MB, made in ${before.third} ms; run ${up.runMs} ms")
            if (got != null) append(
                " (backup.text and into the engine ${got.firstByteAt - up.startedAt} ms, upload ${got.lastByteAt - got.firstByteAt} ms, " +
                    "after ${up.startedAt + up.runMs - got.lastByteAt} ms)"
            )
            append("; native memory up to +${"%.0f".format(up.nativeMb)} MB (a Lua run in :script is stopped past +128 MB)")
            append("; ${up.error?.let { "stopped: ${it.message}" } ?: "returned ${up.result}"}")
        }
        Log.i(TAG, line)
        if (up.error == null) {
            assertTrue(line, got != null)
            assertTrue(line, up.result.orEmpty().startsWith("201 "))
            assertTrue(line, got!!.sha == before.second || got.sha == after?.second)
            assertTrue(line, got.length == before.first || got.length == after?.first)
            assertEquals(line, BASIC, got.authorization)
            return
        }
        val message = up.error.message.orEmpty().lowercase()
        // An engine's own limit (Lua's 64 MB, QuickJS's 64 MB), or the Java heap of this process.
        val memoryLimit = "memory limit exceeded" in message || "out of memory" in message || up.error is OutOfMemoryError
        assertTrue(line, !strict && memoryLimit)
    }

    /** The way a plugin in `:script` gets it: home makes it and leaves it in a file, which the run reads and deletes. */
    @Test
    fun theHandOverGivesWhatExportWrites() {
        val before = Backup(context).text()
        val started = System.currentTimeMillis()
        val handed = PluginBackup.fromHome(context)
        val ms = System.currentTimeMillis() - started
        val after = Backup(context).text()
        Log.i(TAG, "hand-over of ${"%.1f".format(handed.length / MB)} M characters: $ms ms")
        assertTrue(handed == before || handed == after)
        assertTrue(Json.parse(handed) is Map<*, *>)
        // No copy is left behind in the cache.
        assertEquals(emptyList<String>(), File(context.cacheDir, "plugin-backup").list().orEmpty().toList())
    }

    /** The switch off stops the run and names it; the call without its line is an error; a second call is one too. */
    @Test
    fun theRulesOfACall() {
        for (lang in listOf("lua", "js")) {
            val engine: ScriptEngine = if (lang == "lua") LuaEngine() else JsEngine()
            val call = if (lang == "lua") "-- @uses backup\nlocal t = backup.text()" else "// @uses backup\nconst t = backup.text();"
            val off = host(call, mapOf("backup" to false))
            val stopped = runCatching { runBlocking { engine.run(call, "bkupload", off, 10_000, false) } }.exceptionOrNull()
            assertTrue("$lang: $stopped", stopped?.message.orEmpty().contains("Your full backup is off for this plugin"))
            assertEquals(lang, RunStop.Denied("backup", "Your full backup is off for this plugin"), off.stoppedBy)
            assertEquals(lang, "bkupload: your full backup is off for this plugin\nTap to allow it",
                runOutcome("bkupload", stopped!!, off.stoppedBy, repl = false, redact = { it }, errorLine = { null }).line)

            val bare = call.substringAfter('\n')
            val undeclared = runCatching { runBlocking { engine.run(bare, "bkupload", host(bare, emptyMap()), 10_000, false) } }.exceptionOrNull()
            val line = if (lang == "lua") "-- @uses backup" else "// @uses backup"
            assertTrue("$lang: $undeclared", undeclared?.message.orEmpty().contains("backup.text needs a `$line` line"))

            val twice = if (lang == "lua") "$call\nlocal u = backup.text()" else "$call\nconst u = backup.text();"
            val second = runCatching { runBlocking { engine.run(twice, "bkupload", host(twice), 10_000, false) } }.exceptionOrNull()
            assertTrue("$lang: $second", second?.message.orEmpty().contains("backup.text works once a run"))
        }
    }

    /** A backup of a few MB, under JavaScript's 4 MB, with a line that isn't ASCII: both languages send it whole. */
    @Test
    fun aBackupOfAFewMbUploadsFromBoth() {
        importFont(1_500_000)
        checkUpload("small", "lua", strict = true)
        checkUpload("small", "js", strict = true)
    }

    /**
     * JavaScript passes Kolahal no string over 4 MB ([JsEngine]'s guard), so a backup over that stops a
     * JavaScript run with that limit, never with a backup cut short. Lua sends the same backup whole.
     */
    @Test
    fun overFourMbJavaScriptStopsAtItsStringLimit() {
        importFont(4 * 1024 * 1024)
        checkUpload("over 4 MB", "lua", strict = true)
        val up = upload("js")
        Log.i(TAG, "over 4 MB js: ${up.error?.message ?: "returned ${up.result}"}")
        assertTrue("${up.error?.message}", up.error?.message.orEmpty().contains("a string over 4 MB"))
        assertTrue("nothing must arrive: ${up.got?.length}", up.got == null)
    }

    /** About 30 MB: a font of almost 10 MB and one photo. Lua sends it whole. */
    @Test
    fun aHeavyBackupUploadsFromLua() {
        importFont(9_500_000)
        addPhotos(1)
        checkUpload("heavy", "lua", strict = true)
    }

    /**
     * About 50 MB, near the 64 MB a backup may have: the font and two photos. Measured: making it may run out of
     * memory, as Export everything may (the test is skipped then), and a Lua run may stop at its memory limit.
     */
    @Test
    fun aBackupNearTheLimit() {
        importFont(9_500_000)
        addPhotos(2)
        checkUpload("near the limit", "lua", strict = false)
    }
}
