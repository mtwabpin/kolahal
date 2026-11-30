/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.rememberWebImage
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.text.BreakIterator

/**
 * The pictures of a list's rows ([WidgetSpec.Row.image]): which rows draw one, at what size, and
 * what stands in while it loads. Pure, so JVM tests cover it; [RowPicture] draws one.
 * - Only a large card has them. A small (1×1) or a wide card shows its lead, or rows too low for one.
 * - Plain and Tonal: at the row's start, in the icon's place ([plainDp]). Split: in the rank chip's
 *   place, [SPLIT_DP]. Shape: in the rank's small shape, at its size. Bold: its large first row
 *   alone, [BOLD_DP]; Bold's lines have no icons, and no pictures.
 * - A rounded square with [CORNER_DP] corners, or round with the list's `avatars`. Shape cuts it to
 *   the row's own shape.
 * - With `done`, the checkbox comes first, then the picture. Where range bars need the room, the
 *   pictures give way first, as icons do.
 */
internal object RowPictures {
    /** The least and the most side of a picture in a Plain or Tonal row, in dp. */
    const val LEAST_DP = 24
    const val MOST_DP = 40

    /** A Plain or Tonal picture is the row's height less this, in dp: 32 in a 44 dp row. */
    const val ROOM_DP = 12

    /** Under this width, in dp, a Plain or Tonal list has [LEAST_DP] pictures: words need the room. */
    const val NARROW_DP = 200

    /** Split's picture, in the rank chip's place, in dp. */
    const val SPLIT_DP = 28

    /** Bold's, beside its large first row, in dp. */
    const val BOLD_DP = 40

    /** The corners of a picture that isn't round, in dp. */
    const val CORNER_DP = 8

    /** The room after a picture, before the row's words, in dp: as after an icon. */
    const val GAP_DP = 10

    /**
     * The side of a Plain or Tonal row's picture, in dp: the row's [rowDp] less [ROOM_DP], from
     * [LEAST_DP] to [MOST_DP]; [LEAST_DP] in a list under [NARROW_DP] wide.
     */
    fun plainDp(rowDp: Float, widthDp: Float): Int =
        if (widthDp < NARROW_DP) LEAST_DP else (rowDp - ROOM_DP).toInt().coerceIn(LEAST_DP, MOST_DP)

    /**
     * The side of a row's picture in [look] and [box], in dp, or null where none is drawn.
     * [rowDp] and [widthDp] are a Plain or Tonal row's height and the list's width ([plainDp]),
     * [rankDp] the side of Shape's rank, and [first] says the row is the first of the list.
     */
    fun sideDp(
        look: WidgetLook,
        box: WidgetSizes.Box,
        rowDp: Float,
        widthDp: Float,
        rankDp: Int,
        first: Boolean
    ): Int? = when {
        box != WidgetSizes.Box.LARGE -> null
        look == WidgetLook.BOLD -> BOLD_DP.takeIf { first }
        look == WidgetLook.SPLIT -> SPLIT_DP
        look == WidgetLook.SHAPE -> rankDp
        else -> plainDp(rowDp, widthDp)
    }

    /**
     * What stands in for a picture that hasn't loaded, or can't be: the first letter or digit of
     * [title], as it reads (no styles), in capitals. A title with neither has its first character as
     * it is seen (an emoji of several counting as one). Empty for a blank title.
     */
    fun letter(title: String): String {
        val words = StyledText.plain(title).trim()
        var i = 0
        while (i < words.length) {
            val cp = words.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return String(Character.toChars(Character.toUpperCase(cp)))
            i += Character.charCount(cp)
        }
        if (words.isEmpty()) return ""
        val seen = BreakIterator.getCharacterInstance().apply { setText(words) }
        return words.substring(0, seen.next().coerceAtLeast(1))
    }

    /** The shape of a picture in Plain, Tonal, Split and Bold: round with [avatars], else a rounded square. */
    fun shape(avatars: Boolean): Shape = if (avatars) CircleShape else RoundedCornerShape(CORNER_DP.dp)

    /** The test tags of a row's picture, and of what stands in for it. */
    const val TAG = "row-picture"
    const val STAND_IN_TAG = "row-picture-stand-in"
}

/**
 * A row's picture, [side] across, cut to [shape]. Home fetches it, as an `image` card's
 * ([ImageBody], [rememberWebImage]), with that card's rules:
 * - Only while the widgets page is in view ([LocalWidgetsShown]). Out of view, a picture already in
 *   memory shows.
 * - Over https only, redirects included. At most 10 MB, kept on disk with the log's pictures.
 * - Decoded off the main thread, two at a time ([LogImages.loader]), for the size it is drawn at
 *   ([WidgetWords.pictureSize]): never its full size. The decoded picture goes in the cards' memory
 *   cache, which is bounded and let go when memory is short.
 * - A link that gave no picture is not fetched again for 10 minutes.
 * While it loads, or when it can't: the row's icon, else the title's first letter
 * ([RowPictures.letter]), in [role] on its container, in the same shape. Never a spinner or a hole.
 *
 * It is no item for a screen reader: the row's words say what the row is.
 */
@Composable
internal fun RowPicture(
    row: WidgetSpec.Row,
    side: Dp,
    shape: Shape,
    role: Color,
    modifier: Modifier = Modifier
) {
    val url = row.image ?: return
    val px = with(LocalDensity.current) { side.roundToPx() }.coerceAtLeast(1)
    val size = WidgetWords.pictureSize(px, px)
    val state = rememberWebImage(
        url,
        size.widthPx,
        size.maxPixels,
        enabled = LocalWidgetsShown.current,
        httpsOnly = true
    )
    val picture = state?.getOrNull()
    val color = row.color?.let { colorOf(it) } ?: role
    Box(
        modifier
            .size(side)
            .clip(shape)
            .background(roleContainer(color))
            .testTag(if (picture != null) RowPictures.TAG else RowPictures.STAND_IN_TAG)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val icon = row.icon
        when {
            picture != null -> Image(
                picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            icon != null -> WidgetIconText(icon, MaterialTheme.typography.titleMedium, color, size = side / 2)
            else -> Text(
                RowPictures.letter(row.title),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = color,
                maxLines = 1,
            )
        }
    }
}
