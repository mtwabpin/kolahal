// LAST_UPDATED: [2026-12-22 Tue 13:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** A script's image under its log line, decoded for the log's width. */
@RunWith(AndroidJUnit4::class)
class LogImageTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val url = "https://example.com/log-image-${System.nanoTime()}.png"

    @After
    fun tearDown() {
        download().delete()
    }

    /** Where [LogImages] keeps [url]'s download: put there, nothing is fetched. */
    private fun download(): File = downloadedPicture(url)

    /**
     * Dark lines with nothing behind them, on the dark theme: the picture is on a light backdrop.
     * A picture with a background of its own (here, all gray) has none.
     */
    @Test
    fun aDarkDrawingOnADarkLogGetsABackdrop() {
        val before = Term.palette
        Term.palette = Palettes.green
        try {
            // Black strokes across a see-through picture, as Wikipedia's diagrams are.
            val drawing = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply {
                for (y in 0 until 200 step 10) for (x in 0 until 400) setPixel(
                    x,
                    y,
                    android.graphics.Color.BLACK
                )
            }
            download().outputStream().use { drawing.compress(Bitmap.CompressFormat.PNG, 100, it) }
            var shown by mutableStateOf(url)
            compose.setContent { KolahalTheme { Box(Modifier.width(300.dp)) { LogImage(shown) } } }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("picture-backdrop").fetchSemanticsNodes().isNotEmpty()
            }

            // A picture with a background of its own: all gray.
            val photo = "https://example.com/log-photo-${System.nanoTime()}.png"
            val photoFile = File(
                download().parentFile,
                MessageDigest.getInstance("SHA-256").digest(photo.toByteArray())
                    .joinToString("") { "%02x".format(it) })
            photoFile.outputStream().use {
                Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(android.graphics.Color.GRAY) }
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            try {
                compose.runOnIdle { shown = photo }
                compose.waitUntil(5_000) { LogImages.cachedAny(photo) != null }
                compose.waitForIdle()
                compose.onAllNodesWithTag("picture-backdrop").assertCountEquals(0)
            } finally {
                photoFile.delete()
            }
        } finally {
            Term.palette = before
        }
    }

    /** A JPEG [w] by [h], red in its left half and blue in its right, whose EXIF orientation says to turn it 90° clockwise to show it. */
    private fun turnedJpeg(w: Int, h: Int): ByteArray {
        val stored = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.BLUE)
            android.graphics.Canvas(this).drawRect(0f, 0f, w / 2f, h.toFloat(), android.graphics.Paint().apply { color = android.graphics.Color.RED })
        }
        val jpeg = java.io.ByteArrayOutputStream().also { stored.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        // An EXIF part with one entry, orientation (0x0112) 6, right after the file's first two bytes.
        val exif = listOf(
            0xFF, 0xE1, 0, 34, 'E'.code, 'x'.code, 'i'.code, 'f'.code, 0, 0,
            'M'.code, 'M'.code, 0, 42, 0, 0, 0, 8, 0, 1,
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0,
        ).map { it.toByte() }.toByteArray()
        return jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size)
    }

    /**
     * A photo stored lying down with a mark that turns it: its size is the one it shows at. Very tall once turned,
     * its place gets its top, cut from the turned picture: the stored left half, red.
     */
    @Test
    fun aTurnedPhotoHasTheSizeItShowsAt() {
        download().writeBytes(turnedJpeg(400, 200))
        val whole = LogImages.load(context, url, 200)!!
        assertEquals(IntSize(200, 400), LogImages.sizeOf(url))
        assertTrue("${whole.width} by ${whole.height}", whole.height > whole.width)

        val long = "https://example.com/log-turned-${System.nanoTime()}.jpg"
        val file = downloadedPicture(long)
        try {
            file.writeBytes(turnedJpeg(1000, 200))
            val top = LogImages.load(context, long, 200, place = PicturePlace(200, 200, cover = false))!!
            assertEquals(IntSize(200, 1000), LogImages.sizeOf(long))
            assertEquals("a square: ${top.width} by ${top.height}", top.width, top.height)
            val shown = top.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            for (y in listOf(shown.height / 4, shown.height * 3 / 4)) {
                val c = shown.getPixel(shown.width / 2, y)
                assertTrue("red at $y: ${Integer.toHexString(c)}", android.graphics.Color.red(c) > 200 && android.graphics.Color.blue(c) < 60)
            }
        } finally {
            file.delete()
        }
    }

    /**
     * A link whose download is no picture (an error page) is not fetched again at once: the widgets
     * page asks at each visit, and the download can be 10 MB.
     */
    @Test
    fun aLinkThatIsNoPictureWaitsBeforeTheNextTry() {
        download().writeText("<html>Not found</html>")
        assertNull(LogImages.load(context, url, 300))
        assertFalse("the page that is no picture is deleted", download().exists())
        // The picture is there now, but the link is not tried again yet.
        download().outputStream().use {
            Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertNull(LogImages.load(context, url, 300))
    }

    /**
     * A small picture (a feed's thumbnail or icon) is downloaded up to a cap: a larger one gives
     * nothing, whether the server says its length or not, and is not downloaded again at once.
     */
    @Test
    fun aPictureOverItsCapIsNotKept() {
        // Noise compresses badly: a PNG of some 40 KB.
        val png = java.io.ByteArrayOutputStream().also { out ->
            val random = java.util.Random(1)
            Bitmap.createBitmap(IntArray(100 * 100) { random.nextInt() or 0xFF000000.toInt() }, 100, 100, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, out)
        }.toByteArray()
        val socket = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        val served = java.util.concurrent.atomic.AtomicInteger()
        kotlin.concurrent.thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                client.use { c ->
                    val reader = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val path = reader.readLine().orEmpty().split(" ").getOrElse(1) { "" }
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    served.incrementAndGet()
                    val length = if ("length" in path) "Content-Length: ${png.size}\r\n" else ""
                    runCatching {
                        c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n${length}Connection: close\r\n\r\n".toByteArray() + png)
                    }
                }
            }
        }
        try {
            val base = "http://127.0.0.1:${socket.localPort}/cap-${System.nanoTime()}"
            assertNull(LogImages.load(context, "$base-length.png", 100, maxBytes = 1024))
            assertNull(LogImages.load(context, "$base-stream.png", 100, maxBytes = 1024))
            val asked = served.get()
            assertNull(LogImages.load(context, "$base-stream.png", 100, maxBytes = 1024))
            assertTrue("not downloaded again at once", served.get() == asked)
            assertTrue(LogImages.load(context, "$base-fits.png", 100, maxBytes = LogImages.SMALL_BYTES) != null)
        } finally {
            socket.close()
        }
    }

    /** The phone turned, so the log is wider: the image is decoded again for it, not stretched. */
    @Test
    fun aWiderLogDecodesItAgain() {
        download().outputStream().use {
            Bitmap.createBitmap(2000, 500, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        var width by mutableStateOf(200.dp)
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .width(width)
                        .testTag("log")
                ) { LogImage(url) }
            }
        }
        fun px() = compose.onNodeWithTag("log").fetchSemanticsNode().size.width
        // The picture last decoded for this link: as wide as the log, since it is wider and not tall.
        fun decodedWidth() = LogImages.cachedAny(url)?.width
        val narrow = px()
        compose.waitUntil(5_000) { decodedWidth() == narrow }
        compose.runOnIdle { width = 400.dp }
        compose.waitForIdle()
        val wide = px()
        assertTrue("$narrow, then $wide", wide > narrow)
        compose.waitUntil(5_000) { decodedWidth() == wide }
    }
}
