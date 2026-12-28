// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId

/**
 * The card of an `image` widget: its picture, its caption, and what it says without a picture.
 *
 * No test here asks the web for anything. A picture's file is put where [LogImages] keeps its
 * downloads, as LogImageTest does, so the card finds it there.
 */
@RunWith(AndroidJUnit4::class)
class ImageWidgetCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val url = "https://example.com/widget-picture-${System.nanoTime()}.png"
    private val picture = WidgetSpec.Image(
        WidgetBase(title = "Comic"),
        image = url,
        alt = "A graph of sleep",
        caption = "Monday"
    )

    @After
    fun tearDown() {
        download().delete()
        LogImages.trim()
    }

    /** The place of the picture the card draws, in dp from the card's own top left. */
    private fun pictureAt(): androidx.compose.ui.unit.DpRect {
        compose.waitFor("the card draws no picture") { hasPicture() }
        compose.waitForIdle()
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val p = compose.onNodeWithTag("widget-picture", useUnmergedTree = true).getUnclippedBoundsInRoot()
        return androidx.compose.ui.unit.DpRect(p.left - card.left, p.top - card.top, p.right - card.left, p.bottom - card.top)
    }

    /** With its card hidden, a picture that shows whole is as large as fits, in the middle, with no caption. Off again, the card is back. */
    @Test
    fun aPictureThatShowsWholeStandsAlone() {
        downloaded(300, 100)
        show(picture.copy(fit = "fit"), shown = true)
        draws("Monday")
        val inCard = pictureAt()
        assertTrue("$inCard", inCard.left >= 16.dp)
        hidden = setOf(WidgetParts.CARD)
        compose.waitFor("the caption stays: ${texts()}") { texts().isEmpty() }
        val alone = pictureAt()
        assertEquals(0f, alone.left.value, 1f)
        assertEquals(320f, alone.right.value, 1f)
        assertEquals(106.7f, (alone.bottom - alone.top).value, 1f)
        assertEquals(alone.top.value, 200f - alone.bottom.value, 1f)
        hidden = emptySet()
        draws("Monday")
    }

    /** A picture that covers its card covers the widget's whole place, with no chip over it. */
    @Test
    fun aPictureThatCoversItsPlaceStandsAlone() {
        hidden = setOf(WidgetParts.CARD)
        downloaded(300, 100)
        show(picture, shown = true)
        val alone = pictureAt()
        assertEquals(0f, alone.left.value, 1f)
        assertEquals(0f, alone.top.value, 1f)
        assertEquals(320f, alone.right.value, 1f)
        assertEquals(200f, alone.bottom.value, 1f)
        assertEquals(emptyList<String>(), texts())
    }

    /** With no picture to show, its words are there. */
    @Test
    fun withoutItsPictureTheWordsAreThere() {
        hidden = setOf(WidgetParts.CARD)
        show(picture, shown = false)
        draws("A graph of sleep")
        assertFalse(hasPicture())
    }

    /** After a failed run the card is there, with the caption and the time. */
    @Test
    fun aFailedRunBringsTheCardBack() {
        hidden = setOf(WidgetParts.CARD)
        downloaded(300, 100)
        show(picture.copy(fit = "fit"), shown = true, footer = WidgetWords.Footer("Failed 10:42", said = "Failed 10:42", failed = true))
        draws("Monday", "Failed 10:42")
        compose.waitFor("the card draws no picture") { hasPicture() }
    }

    /** Where [LogImages] keeps [url]'s download: put there, nothing is fetched. */
    private fun download(url: String = this.url): File = downloadedPicture(url)

    /** A picture of [width] by [height] pixels as [url]'s download. */
    private fun downloaded(width: Int, height: Int) {
        download().outputStream().use {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Whether the widgets page is in view. A test changes it while the card is drawn. */
    private var inView by mutableStateOf(false)

    /** The parts the card hides. A test changes them while the card is drawn. */
    private var hidden by mutableStateOf(emptySet<String>())

    /** [spec]'s card, [width] by [height]. */
    private fun show(
        spec: WidgetSpec.Image,
        shown: Boolean,
        width: Dp = 320.dp,
        height: Dp = 200.dp,
        footer: WidgetWords.Footer? = null,
        onPage: Boolean = false,
        look: WidgetLook = WidgetLook.PLAIN,
    ) {
        inView = shown
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides inView, LocalHiddenParts provides hidden, LocalOnPage provides onPage, LocalWidgetLook provides look) {
                        Box(Modifier.width(width)) {
                            WidgetCard(
                                title = spec.base.title ?: "image",
                                height = height,
                                spec = spec,
                                note = null,
                                description = WidgetWords.description(
                                    spec.base.title,
                                    spec,
                                    0L,
                                    ZoneId.systemDefault()
                                ),
                                footer = footer,
                            )
                        }
                    }
                }
            }
        }
    }

    private val hasWords = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)

    /** Every text the card draws, each as its own. */
    private fun texts(): List<String> = compose.onAllNodes(hasWords, useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun hasPicture() =
        compose.onAllNodes(hasTestTag("widget-picture"), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    private fun draws(vararg expected: String) =
        compose.waitFor("the card doesn't draw ${expected.toList()}, it draws ${texts()}") {
            texts().containsAll(
                expected.toList()
            )
        }

    private val hasDescription =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)

    /** Waits until the card says [expected] to a screen reader. That is the only description in it: the picture has none. */
    private fun says(expected: String) {
        fun said() =
            compose.onAllNodes(hasDescription, useUnmergedTree = true).fetchSemanticsNodes()
                .flatMap { it.config[SemanticsProperties.ContentDescription] }
        compose.waitFor("the card doesn't say “$expected”, it says ${said()}") {
            said() == listOf(
                expected
            )
        }
    }

    /** In view, the card fetches its picture and draws it with its caption. A screen reader hears the words for it. */
    @Test
    fun inViewItDrawsItsPictureAndCaption() {
        downloaded(800, 400)
        show(picture, shown = true)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        draws("Comic", "Monday")
        assertFalse(
            texts().toString(),
            texts().any { it == "A graph of sleep" || it == WidgetWords.PICTURE_LOADING || it == WidgetWords.PICTURE_UNAVAILABLE })
        says("Comic: A graph of sleep, Monday")
        // It is in memory now, decoded no larger than twice its place.
        val kept = assertNotNullAnd(LogImages.cachedAny(url))
        val place = compose.onNodeWithTag("widget-picture", useUnmergedTree = true)
            .fetchSemanticsNode().size
        assertTrue(
            "${kept.width}×${kept.height} for a place of $place",
            kept.width <= place.width * 2 + 32 && kept.width * kept.height <= 2 * (place.width + 16) * (place.height + 16)
        )
    }

    /**
     * A cropped picture covers the whole card, to its edges. Its caption, its title and the footer
     * are on a chip over it, so a failed run still shows.
     */
    @Test
    fun aCroppedPictureCoversTheCardAndKeepsItsFooter() {
        downloaded(800, 400)
        show(
            picture,
            shown = true,
            footer = WidgetWords.Footer("Failed 10:42", "Failed at 10:42", failed = true)
        )
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        draws("Monday", "Comic", "Failed 10:42")
        val card =
            compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().size
        val place = compose.onNodeWithTag("widget-picture", useUnmergedTree = true)
            .fetchSemanticsNode().size
        assertEquals("the picture is as big as the card", card, place)
        compose.onNodeWithTag(PICTURE_CHIP_TAG, useUnmergedTree = true).assertExists()
    }

    /** On a plugin's page a picture with no title and no caption is the picture alone: no empty chip over it. */
    @Test
    fun aCroppedPictureWithNoWordsHasNoChip() {
        fun chips() = compose.onAllNodes(hasTestTag(PICTURE_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().size
        downloaded(800, 400)
        show(picture.copy(base = WidgetBase(), caption = null), shown = true, onPage = true)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        assertEquals(0, chips())
    }

    /** In the Shape look a picture that fits is whole over its shape: as wide for its height as the file, not cut to a square. */
    @Test
    fun aFittedPictureIsWholeInShape(): Unit = withLab(Lab.Feature.CARD_LAYOUTS) {
        downloaded(800, 400)
        show(picture.copy(fit = "fit"), shown = true, width = 200.dp, look = WidgetLook.SHAPE)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        val drawn = compose.onNodeWithTag("widget-picture", useUnmergedTree = true).fetchSemanticsNode().size
        assertEquals("$drawn", 2f, drawn.width.toFloat() / drawn.height, 0.05f)
    }

    /** Without Lab's Card layouts it is cut to the shape, as any picture. */
    @Test
    fun aFittedPictureIsCutToItsShapeWithoutTheCardLayouts() {
        downloaded(800, 400)
        show(picture.copy(fit = "fit"), shown = true, width = 200.dp, look = WidgetLook.SHAPE)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        val drawn = compose.onNodeWithTag("widget-picture", useUnmergedTree = true).fetchSemanticsNode().size
        assertEquals("$drawn", 1f, drawn.width.toFloat() / drawn.height, 0.05f)
    }

    /** A picture that fits keeps the card's frame: room around the picture. */
    @Test
    fun aFittedPictureKeepsTheCardsFrame() {
        downloaded(800, 400)
        show(picture.copy(fit = "fit"), shown = true)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        val card =
            compose.onNodeWithTag("widget-card", useUnmergedTree = true).fetchSemanticsNode().size
        val framed = compose.onNodeWithTag("widget-picture", useUnmergedTree = true)
            .fetchSemanticsNode().size
        assertTrue("$framed inside $card", framed.width < card.width && framed.height < card.height)
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    /**
     * Out of view, the card fetches nothing and decodes nothing, even with the file at hand. It shows
     * the words for the picture, and never "Loading". Once the page is in view, the picture comes.
     */
    @Test
    fun outOfViewItShowsItsWordsUntilThePageIsInView() {
        downloaded(400, 400)
        show(picture, shown = false)
        draws("Comic", "A graph of sleep", "Monday")
        compose.waitForIdle()
        Thread.sleep(500)
        assertFalse("a picture was decoded out of view", hasPicture())
        assertNull(LogImages.cachedAny(url))
        assertFalse(texts().toString(), texts().contains(WidgetWords.PICTURE_LOADING))
        says("Comic: A graph of sleep, Monday")

        compose.runOnIdle { inView = true }
        compose.waitFor("the picture isn't drawn once the page is in view; the card draws ${texts()}") { hasPicture() }
        // Out of view again, the picture stays.
        compose.runOnIdle { inView = false }
        compose.waitForIdle()
        assertTrue(hasPicture())
    }

    /** A link with no file at hand is not asked for out of view: no file appears for it. */
    @Test
    fun outOfViewNothingIsFetched() {
        show(picture, shown = false)
        draws("A graph of sleep")
        compose.waitForIdle()
        Thread.sleep(500)
        assertFalse(download().exists())
        assertFalse(hasPicture())
    }

    /** Out of view, a picture that is already in memory shows, at whatever size it has there: the Widgets screen draws it so. */
    @Test
    fun outOfViewAPictureInMemoryShows() {
        downloaded(600, 300)
        assertNotNull(
            LogImages.load(
                context,
                url,
                widthPx = 300,
                maxPixels = 90_000f,
                httpsOnly = true
            )
        )
        show(picture, shown = false, width = 240.dp, height = 240.dp)
        compose.waitFor("the picture in memory isn't drawn; the card draws ${texts()}") { hasPicture() }
        assertFalse(texts().toString(), texts().contains("A graph of sleep"))
    }

    /** A file that is no picture: the card says so, and the file goes, so the next look tries again. */
    @Test
    fun aFileThatIsNoPictureIsUnavailable() {
        download().writeText("<html>not found</html>")
        show(picture, shown = true)
        draws("Comic", WidgetWords.PICTURE_UNAVAILABLE)
        assertFalse(hasPicture())
        assertFalse(download().exists())
        says("Comic: A graph of sleep, Monday")
    }

    /** A small card has no room for the caption. A screen reader still hears it. */
    @Test
    fun aSmallCardHasThePictureAlone() {
        downloaded(300, 300)
        show(picture, shown = true, width = 120.dp, height = 96.dp)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        assertEquals(emptyList<String>(), texts())
        says("Comic: A graph of sleep, Monday")
    }

    /** A low, wide card has the picture alone: no title line, and no room for its caption. */
    @Test
    fun aLowCardHasNoCaption() {
        downloaded(900, 300)
        show(picture.copy(fit = "fit"), shown = true, width = 320.dp, height = 120.dp)
        compose.waitFor("the picture isn't drawn; the card draws ${texts()}") { hasPicture() }
        // No title and no caption: the card says them to a screen reader.
        assertEquals(emptyList<String>(), texts())
        says("Comic: A graph of sleep, Monday")
    }

    /** A widget's picture is https only: a plain http link is never loaded, even with its file at hand. */
    @Test
    fun aPlainHttpLinkIsNeverLoaded() {
        val plain = "http://example.com/widget-picture-${System.nanoTime()}.png"
        val file = download(plain)
        try {
            file.outputStream().use {
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertNull(
                LogImages.load(
                    context,
                    plain,
                    widthPx = 64,
                    maxPixels = 4096f,
                    httpsOnly = true
                )
            )
            // A log line still takes it.
            assertNotNull(LogImages.load(context, plain, widthPx = 64))
        } finally {
            file.delete()
        }
    }
}
