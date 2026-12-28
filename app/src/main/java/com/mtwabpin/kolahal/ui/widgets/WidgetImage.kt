// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.PicturePlace
import com.mtwabpin.kolahal.ui.home.TallPictures
import com.mtwabpin.kolahal.ui.home.pictureBackdrop
import com.mtwabpin.kolahal.ui.home.pictureDraw
import com.mtwabpin.kolahal.ui.home.rememberWebImage
import com.mtwabpin.kolahal.widgets.CardCorners
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge
import kotlin.math.abs
import kotlin.math.roundToInt

/** The corners of a picture inside its card. The card's own corners are rounder. */
internal val PICTURE_SHAPE = RoundedCornerShape(12.dp)

/**
 * On a plugin's page (PluginPageScreen), the heights of the cards of pictures that show whole
 * (`fit = "fit"`): each is as tall as its picture's shape needs at the card's width, up to
 * [MAX_DP], once the picture has loaded ([ImageBody] tells it, [tell]); until then, and for every
 * other card, its size's height. A tall picture draws in slices there ([SlicedPicture]). Null
 * elsewhere: the widgets page keeps its boxes.
 */
internal val LocalPagePictures = compositionLocalOf<PagePictures?> { null }

/** The cards' heights of a page's pictures that show whole ([LocalPagePictures]), by their description. */
@Stable
internal class PagePictures {
    /** The height each picture's card was last given, in dp. No drawing reads it: it is plain. */
    private val given = HashMap<WidgetSpec.Image, Int>()

    /** The height each card takes for its picture's shape, once the picture told it. */
    private val heights = mutableStateMapOf<WidgetSpec.Image, Int>()

    /** The height of [spec]'s card, in dp: its size's [sizeDp] until a picture that shows whole told its shape. */
    fun heightDp(spec: WidgetSpec, sizeDp: Int): Int {
        if (spec !is WidgetSpec.Image || spec.fit != "fit") return sizeDp
        return (heights[spec] ?: sizeDp).also { given[spec] = it }
    }

    /**
     * Told by [spec]'s picture: it has [placeDp] of height in its card, and its shape wants [wantDp].
     * The card grows or shrinks by the difference, to [LEAST_DP] at least. What is
     * around the picture (the card's edges, its name, the caption) stays as it is, so a second word
     * from the picture finds it as tall as it wants and changes nothing.
     */
    fun tell(spec: WidgetSpec.Image, placeDp: Int, wantDp: Int) {
        val card = given[spec] ?: return
        val next = (card - placeDp + wantDp).coerceAtLeast(LEAST_DP)
        // A dp of rounding between the picture's room and the card's is no change.
        if (abs(next - card) > 1) heights[spec] = next
    }

    companion object {
        /**
         * The tallest a picture is on a page, in dp: about 90 widths of a phone's card. A longer one
         * shows its first [MAX_DP]. So the card stays within what a layout can measure.
         */
        const val MAX_DP = 30_000

        /**
         * The lowest a picture's card goes, in dp: the least a large card is ([WidgetSizes.box]), so the
         * card keeps the one layout while it takes its picture's height. A very wide strip has room
         * around it.
         */
        const val LEAST_DP = 150

        /**
         * The height a picture of [widthPx] by [heightPx] wants at [widthDp] wide, in dp: its own
         * shape, a long comic too, up to [MAX_DP]. Null for a picture of no size.
         */
        fun wantDp(widthDp: Int, widthPx: Int, heightPx: Int): Int? {
            if (widthPx <= 0 || heightPx <= 0 || widthDp <= 0) return null
            return minOf(widthDp.toLong() * heightPx / widthPx, MAX_DP.toLong()).toInt()
        }
    }
}

/**
 * A picture that is its whole widget, with its card hidden ([com.mtwabpin.kolahal.widgets.WidgetParts.CARD]). Its corners are the ones
 * [corners] gives every card. Without a choice there, a picture that covers its place has the cards' own, and one that
 * shows whole has slight ones ([CardCorners.SLIGHT]): larger ones cut into a comic's frame at 2×2. Until it has loaded, its
 * words are on a card of the color [card], as they would be hard to read on the wallpaper.
 */
internal class AlonePicture(private val corners: CardCorners?, private val small: Boolean, val card: Color) {
    /** The corners of a widget that fills its place. */
    val filled: Shape = RoundedCornerShape(CardCorners.dp(corners, small).dp)

    /** The corners of a picture drawn [whole], or covering its place. */
    fun shape(whole: Boolean): Shape = if (whole && corners == null) RoundedCornerShape(CardCorners.SLIGHT.dp.dp) else filled
}

/** The size a picture of [source] pixels has when all of it shows in a place of [place] pixels: as large as fits. */
internal fun wholeSize(source: IntSize, place: IntSize): IntSize {
    if (source.width <= 0 || source.height <= 0) return place
    val scale = minOf(place.width.toFloat() / source.width, place.height.toFloat() / source.height)
    return IntSize(
        (source.width * scale).roundToInt().coerceIn(1, place.width.coerceAtLeast(1)),
        (source.height * scale).roundToInt().coerceIn(1, place.height.coerceAtLeast(1)),
    )
}

/**
 * `image`: a picture from the web, with its caption under it.
 * - The picture fills its place. With `fit = "crop"` (the default) it covers the place and loses
 *   its edges. With `fit = "fit"` the whole picture shows, with room around it.
 * - A picture far taller than its place (more than three times as tall as wide, and more than
 *   three times the place's shape, as a long comic in a 4x2) shows its top at the place's width,
 *   with either `fit`, and only that part is read ([TallPictures], [pictureDraw]). A picture far
 *   wider than a place it covers shows its start. A wide picture with `fit = "fit"` keeps fitting the width.
 * - The caption is one line, and up to three in a tall, narrow card ([CaptionText]).
 * - Only a large card has the caption: a small or a low one gives all its room to the picture.
 *   A screen reader still hears it.
 * - With [bleed], the picture covers the whole card, to its edges, and the card puts the caption on
 *   a chip over it ([BleedImageCard]). This body then draws neither the caption nor corners.
 * - With [alone], the picture is the whole widget ([AlonePicture]): the caption and the badge go, and the corners are the picture's
 *   own, also of one with room around it.
 * - The Shape look cuts the picture to a Material shape ([ShapedImage]).
 * - With `fit = "fit"`, the card's badge ([cardBadge]) is right after the caption, on its line
 *   ([BadgedLine]). A cropped picture has none: it would sit on the photo. Nor has a card without
 *   the caption.
 * - On a plugin's page ([LocalPagePictures]), a picture with `fit = "fit"` tells the page its shape once
 *   it has loaded, and its card becomes as tall as the shape needs ([PagePictures]); its caption shows
 *   at any height there. A tall picture there shows whole, as tall as its shape, at the card's
 *   width, in slices ([SlicedPicture]), so no bitmap is too large to draw.
 *
 * Home fetches the picture, not the script ([rememberWebImage], [LogImages]):
 * - Only while the widgets page is in view ([LocalWidgetsShown]). The page is composed beside the
 *   log, and the Widgets screen draws real cards too. Neither fetches or decodes anything.
 * - Where the page is not in view, a picture that is already in memory shows. Without one, the
 *   card shows the `alt` text. So no card says "Loading" for ever.
 * - Over https only, and only from hosts its script's `@connects` lists ([LocalPictureScript]), redirects included.
 * - Decoded off the main thread, for the size of its place ([WidgetWords.pictureSize]).
 *
 * The picture is no item for a screen reader. The card's description says its `alt` text
 * ([WidgetWords.description]), whether the picture has loaded or not.
 */
@Composable
internal fun ImageBody(spec: WidgetSpec.Image, box: WidgetSizes.Box, bleed: Boolean = false, alone: AlonePicture? = null) {
    // Shape cuts the picture to a Material shape: WidgetImageShape.kt.
    if (LocalWidgetLook.current == WidgetLook.SHAPE) return ShapedImage(spec, box)
    val inView = LocalWidgetsShown.current
    // On a page, a picture that shows whole makes its card as tall as its shape.
    val pictures = LocalPagePictures.current?.takeIf { spec.fit == "fit" && !bleed }
    val caption = spec.caption.takeIf { (box == WidgetSizes.Box.LARGE || pictures != null) && !bleed && alone == null }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (bleed || alone != null) Modifier else Modifier.clip(PICTURE_SHAPE)),
            contentAlignment = if (alone == null) Alignment.TopStart else Alignment.Center,
        ) {
            val size = WidgetWords.pictureSize(constraints.maxWidth, constraints.maxHeight)
            // On a page, a picture that shows whole is first read in a square at the card's width:
            // a very tall one gives its top, and then draws whole in slices. Elsewhere the place is
            // the card's: a very tall picture shows its top there ([pictureDraw]).
            val place = if (pictures != null) TallPictures.pagePlace(constraints.maxWidth)
            else PicturePlace(constraints.maxWidth, constraints.maxHeight, cover = spec.fit != "fit")
            val state = rememberWebImage(
                spec.image,
                size.widthPx,
                size.maxPixels,
                enabled = inView,
                httpsOnly = true,
                script = LocalPictureScript.current,
                place = place,
            )
            val picture = state?.getOrNull()
            // The picture's own size: a part of it may be what was read.
            val source = picture?.let { LogImages.sizeOf(spec.image) ?: IntSize(it.width, it.height) }
            if (source != null && pictures != null) {
                val placeDp = maxHeight.value.toInt()
                val wantDp = PagePictures.wantDp(maxWidth.value.toInt(), source.width, source.height)
                if (wantDp != null) LaunchedEffect(spec, placeDp, wantDp) { pictures.tell(spec, placeDp, wantDp) }
            }
            if (picture != null && source != null) {
                // A see-through picture whose lines barely show on the card: on a backdrop (pictureBackdrop).
                val backdrop = pictureBackdrop(
                    LogImages.inkOf(spec.image),
                    MaterialTheme.colorScheme.surfaceContainerHigh
                )
                val ground = Modifier
                    .then(if (alone == null) Modifier.fillMaxSize() else Modifier.alone(alone, source, spec, place))
                    .then(
                        if (backdrop == null) Modifier else Modifier
                            .background(backdrop)
                            .padding(6.dp)
                    )
                    .testTag("widget-picture")
                if (pictures != null && TallPictures.isTall(source.width, source.height, place)) {
                    // On a page, a tall picture shows whole at the card's width, in slices; its top,
                    // read already, shows until the first slice is read.
                    Box(ground) {
                        Image(
                            picture,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(picture.width.toFloat() / picture.height),
                        )
                        SlicedPicture(spec.image, source, httpsOnly = true, script = LocalPictureScript.current)
                    }
                } else {
                    val draw = pictureDraw(spec.image, place)
                    Image(
                        picture,
                        contentDescription = null,
                        contentScale = draw.scale,
                        alignment = draw.alignment,
                        modifier = ground,
                    )
                }
            } else {
                val note = WidgetWords.pictureNote(
                    failed = state?.isFailure == true,
                    inView = inView,
                    alt = spec.alt
                )
                if (alone == null) QuietLine(note, small = box == WidgetSizes.Box.SMALL)
                else Box(
                    Modifier
                        .fillMaxSize()
                        .clip(alone.filled)
                        .background(alone.card)
                        .padding(8.dp)
                ) { QuietLine(note, small = box == WidgetSizes.Box.SMALL) }
            }
        }
        val badge = spec.cardBadge.takeIf { spec.fit == "fit" }
        if (caption != null && badge != null) {
            // The caption and the badge after it, in the middle of the line, as the caption alone is.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                BadgedLine(badge, roleColor(spec.base), end = false) {
                    Text(
                        cardText(caption),
                        style = MaterialTheme.typography.labelMedium,
                        color = lookColors().muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else if (caption != null) {
            CaptionText(
                cardText(caption),
                MaterialTheme.typography.labelMedium,
                lookColors().muted,
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                TextAlign.Center,
            )
        }
    }
}

/** The place and the corners of [spec]'s picture, [source] pixels large, that is its whole widget ([AlonePicture]), in [place]. */
@Composable
private fun Modifier.alone(alone: AlonePicture, source: IntSize, spec: WidgetSpec.Image, place: PicturePlace): Modifier {
    // A picture that shows whole has room around it: the corners go on the picture, not on the room.
    val whole = pictureDraw(spec.image, place).scale == ContentScale.Fit
    val sized = if (!whole) fillMaxSize() else wholeSize(source, IntSize(place.widthPx, place.heightPx)).let {
        with(LocalDensity.current) { size(it.width.toDp(), it.height.toDp()) }
    }
    return sized.clip(alone.shape(whole))
}
