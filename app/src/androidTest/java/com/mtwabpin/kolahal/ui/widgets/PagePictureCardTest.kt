// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import kotlin.math.abs

/**
 * On a plugin's page, a picture with `fit = "fit"` makes its card as tall as the picture's shape
 * ([PagePictures]), a tall one too (TallPictureTest). The card is drawn as the page draws it, with the
 * page's [LocalPagePictures]. No test here asks the web for anything: the picture's file is put where
 * [LogImages] keeps its downloads, as ImageWidgetCardTest does.
 */
@RunWith(AndroidJUnit4::class)
class PagePictureCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val url = "https://example.com/page-picture-${System.nanoTime()}.png"
    private val comic = WidgetSpec.Image(WidgetBase(title = "Comic"), image = url, alt = "A comic", caption = "Monday", fit = "fit")

    @After
    fun tearDown() {
        downloadedPicture(url).delete()
        LogImages.trim()
    }

    /** A picture of [width] by [height] pixels, opaque, as [url]'s download. */
    private fun downloaded(width: Int, height: Int) {
        downloadedPicture(url).outputStream().use {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(android.graphics.Color.rgb(200, 60, 60)) }
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** [comic]'s card as a page draws it, 4x2 until its picture tells its shape. */
    private fun show() {
        val pictures = PagePictures()
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(
                        LocalWidgetsShown provides true,
                        LocalOnPage provides true,
                        LocalPagePictures provides pictures,
                    ) {
                        // A page scrolls: a card may be taller than the screen.
                        Box(Modifier.verticalScroll(rememberScrollState())) {
                            Box(Modifier.width(320.dp)) {
                                WidgetCard(
                                    title = "Comic",
                                    height = pictures.heightDp(comic, 184).dp,
                                    spec = comic,
                                    note = null,
                                    description = WidgetWords.description("Comic", comic, 0L, ZoneId.systemDefault()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** Whether the picture's place is [ratio] times as tall as it is wide, within 2 dp. */
    private fun shaped(ratio: Float): Boolean {
        val place = runCatching { compose.onNodeWithTag("widget-picture", useUnmergedTree = true).getUnclippedBoundsInRoot() }.getOrNull()
            ?: return false
        return abs((place.bottom - place.top).value - (place.right - place.left).value * ratio) <= 2f
    }

    /** A picture twice as wide as it is tall makes its card lower than a 4x2: its picture half its width high. */
    @Test
    fun aWidePictureMakesItsCardLow() {
        downloaded(800, 400)
        show()
        compose.waitFor("the picture's place takes its shape") { shaped(0.5f) }
    }

    /** A picture five widths tall makes its card five widths tall: it shows whole, in slices. */
    @Test
    fun aTallPictureTakesItsWholeShape() {
        downloaded(200, 1000)
        show()
        compose.waitFor("the picture's place is five widths tall") { shaped(5f) }
    }
}
