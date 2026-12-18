// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.ui.home.LogImage
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.PicturePlace
import com.mtwabpin.kolahal.ui.home.TOP_OF_PICTURE_TAG
import com.mtwabpin.kolahal.ui.home.TallPictures
import com.mtwabpin.kolahal.ui.home.WHOLE_PICTURE_HINT
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import kotlin.math.abs

/**
 * A very tall picture, as xkcd 3338 (740 by 12,433 pixels), in each place a plugin shows one: a
 * log line, a page's card with `fit = "fit"`, and a widget card with `fit = "fit"`
 * ([TallPictures]). The picture is made here, red at its top and blue below, and put where
 * [LogImages] keeps its downloads: nothing is fetched from the web.
 */
@RunWith(AndroidJUnit4::class)
class TallPictureTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val url = "https://example.com/tall-picture-${System.nanoTime()}.png"
    private val wideUrl = "https://example.com/wide-picture-${System.nanoTime()}.png"

    @After
    fun tearDown() {
        downloadedPicture(url).delete()
        downloadedPicture(wideUrl).delete()
        LogImages.trim()
    }

    /** The comic's size, its top [RED_ROWS] rows red and the rest blue, as [url]'s download. */
    private fun downloadedComic() {
        val picture = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.BLUE)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), RED_ROWS.toFloat(), Paint().apply { color = android.graphics.Color.RED })
        downloadedPicture(url).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        picture.recycle()
    }

    /** Whether [color] is mostly red. */
    private fun red(color: Color) = color.red > 0.7f && color.blue < 0.3f && color.green < 0.3f

    /** The color at the left edge of [tag]'s node, halfway down: a sliver in the middle leaves it the card's. */
    private fun leftMiddle(tag: String): Color {
        val pixels = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        return pixels[pixels.width / 20, pixels.height / 2]
    }

    /** In the log: the comic's top, as wide as the log and as tall as it is wide, with the hint over its faded edge. */
    @Test
    fun aLogLineShowsTheTopAtTheLogsWidth() {
        downloadedComic()
        compose.setContent { KolahalTheme { Box(Modifier.width(360.dp)) { LogImage(url) } } }
        compose.waitFor("the picture's top shows") {
            compose.onAllNodes(hasTestTag(TOP_OF_PICTURE_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
        val bounds = compose.onNodeWithTag(TOP_OF_PICTURE_TAG).getUnclippedBoundsInRoot()
        val w = (bounds.right - bounds.left).value
        val h = (bounds.bottom - bounds.top).value
        assertEquals("as wide as the log", 360f, w, 1f)
        assertTrue("about as tall as it is wide, not 75% of the screen: $w by $h", h <= w + 1f && h > 100f)
        compose.onNodeWithText(WHOLE_PICTURE_HINT).assertExists()
        // Its own size is known, and only its top was read: 740 wide, no taller than wide.
        assertEquals(IntSize(WIDTH, HEIGHT), LogImages.sizeOf(url))
        val read = requireNotNull(LogImages.cachedAny(url))
        assertEquals(WIDTH, read.width)
        assertTrue("only the top is read: ${read.height}", read.height <= WIDTH)
        // The top fills the line's width: red at its left edge.
        assertTrue(red(leftMiddle(TOP_OF_PICTURE_TAG)))
    }

    /**
     * On a page, with `fit = "fit"`: the card is as tall as the comic's shape at its width, and
     * the comic is drawn in slices of 1024 rows, each read alone.
     */
    @Test
    fun aPageCardShowsTheWholePictureInSlices() {
        downloadedComic()
        val spec = WidgetSpec.Image(WidgetBase(title = "xkcd"), image = url, alt = "A long comic", caption = "#3338", fit = "fit")
        val pictures = PagePictures()
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(
                        LocalWidgetsShown provides true,
                        LocalOnPage provides true,
                        LocalPagePictures provides pictures,
                    ) {
                        Box(Modifier.verticalScroll(rememberScrollState())) {
                            Box(Modifier.width(320.dp)) {
                                WidgetCard(
                                    title = "xkcd",
                                    height = pictures.heightDp(spec, 184).dp,
                                    spec = spec,
                                    note = null,
                                    description = WidgetWords.description("xkcd", spec, 0L, ZoneId.systemDefault()),
                                )
                            }
                        }
                    }
                }
            }
        }
        val ratio = HEIGHT.toFloat() / WIDTH
        fun shaped(): Boolean {
            val place = runCatching { compose.onNodeWithTag("widget-picture", useUnmergedTree = true).getUnclippedBoundsInRoot() }
                .getOrNull() ?: return false
            return abs((place.bottom - place.top).value - (place.right - place.left).value * ratio) <= 4f
        }
        compose.waitFor("the picture's place takes the comic's whole shape") { shaped() }
        // The first slice is read at the place's width, in pixels, and the top shows across it.
        val widthPx = compose.onNodeWithTag("widget-picture", useUnmergedTree = true).fetchSemanticsNode().size.width
        compose.waitFor("the first slice is read") { LogImages.cachedSlice(url, widthPx, 0) != null }
        val slice = requireNotNull(LogImages.cachedSlice(url, widthPx, 0))
        assertTrue("a slice is at most ${TallPictures.SLICE_PX} rows: ${slice.height}", slice.height <= TallPictures.SLICE_PX)
    }

    /** A 4x2 widget card with `fit = "fit"`: the comic's top at the card's width, not a sliver in its middle. */
    @Test
    fun aWidgetCardShowsTheTopAtItsWidth() {
        downloadedComic()
        val spec = WidgetSpec.Image(WidgetBase(title = "xkcd"), image = url, alt = "A long comic", caption = "#3338", fit = "fit")
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides true) {
                        Box(Modifier.width(320.dp)) {
                            WidgetCard(
                                title = "xkcd",
                                height = 184.dp,
                                spec = spec,
                                note = null,
                                description = WidgetWords.description("xkcd", spec, 0L, ZoneId.systemDefault()),
                            )
                        }
                    }
                }
            }
        }
        compose.waitFor("the picture shows") {
            compose.onAllNodes(hasTestTag("widget-picture"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        // Only its top was read, at the card's shape: wider than it is tall.
        val read = requireNotNull(LogImages.cachedAny(url))
        assertTrue("the top at the card's shape: ${read.width} by ${read.height}", read.height < read.width)
        // Red at the card's left edge: the top fills the width.
        assertTrue(red(leftMiddle("widget-picture")))
    }

    /** A picture 20,000 pixels wide is read without a crash, and fits the width where it shows whole. */
    @Test
    fun aVeryWidePictureIsReadSmall() {
        downloadedPicture(wideUrl).outputStream().use {
            Bitmap.createBitmap(20_000, 400, Bitmap.Config.RGB_565)
                .apply { eraseColor(android.graphics.Color.RED) }
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // In the log: the whole strip, no wider than twice the log's width.
        val log = requireNotNull(LogImages.load(context, wideUrl, 1000, place = TallPictures.logPlace(1000, 1800)))
        assertTrue("${log.width} by ${log.height}", log.width <= 2000 && log.height in 1..100)
        // In a square that it covers: its start, square.
        val square = requireNotNull(LogImages.load(context, wideUrl, 200, maxPixels = 120_000f, place = PicturePlace(200, 200, cover = true)))
        assertEquals(square.width, square.height)
        assertTrue(square.width.toLong() * square.height <= 120_000)
    }

    private companion object {
        /** xkcd 3338's size. */
        const val WIDTH = 740
        const val HEIGHT = 12_433

        /** The rows of the comic's top that are red. */
        const val RED_ROWS = 2000
    }
}
