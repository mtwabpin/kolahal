// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.ui.arrival
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.PicturePlace
import com.mtwabpin.kolahal.ui.home.rememberWebImage

/** The size of an item's thumbnail. */
internal val THUMBNAIL = 56.dp

/**
 * The picture at [url] for a place [width] by [height], to be cropped to it: decoded so its
 * shorter side still fills the place, for pictures up to three times as wide as tall (or tall as
 * wide). A picture far taller than that shows its top, and one far wider its start: only that
 * part is read ([TallPictures]). Null while it loads, a failure when it can't be loaded.
 * - It is fetched over https only, at most [LogImages.SMALL_BYTES], and only
 *   while it is on screen: a row that isn't composed fetches nothing.
 */
@Composable
internal fun rememberFeedPicture(url: String, width: Dp, height: Dp = width): Result<ImageBitmap>? {
    val density = LocalDensity.current
    val w = with(density) { width.roundToPx() }.coerceAtLeast(1)
    val h = with(density) { height.roundToPx() }.coerceAtLeast(1)
    val side = maxOf(w, h)
    return rememberWebImage(
        url,
        widthPx = 3 * side,
        maxPixels = 3f * w * h,
        enabled = true,
        httpsOnly = true,
        maxBytes = LogImages.SMALL_BYTES,
        place = PicturePlace(w, h, cover = true),
    )
}

/**
 * An item's thumbnail: [image] cropped to a rounded square, with [duration] (seconds) as a clock
 * at its corner. With no [image] yet (it loads, or it failed) the place stays empty, so the row
 * keeps its size and nothing jumps. A picture that loads fades in; one from the cache shows at once.
 */
@Composable
internal fun ItemThumbnail(image: ImageBitmap?, duration: Long?) {
    Box(Modifier.size(THUMBNAIL).arrival(image != null)) {
        if (image != null) {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(THUMBNAIL)
                    .clip(MaterialTheme.shapes.medium)
                    .testTag("feed-thumbnail"),
            )
            if (duration != null) DurationBadge(duration, Modifier.padding(3.dp))
        }
    }
}

/**
 * A feed's icon ([url], a feed's own icon or its site's favicon), [size] square and rounded. With
 * no icon, or while it loads, or when it can't be loaded: the first letter of [name] on a container
 * color. [enabled] false (a feed switched off) shows it faded. A screen reader skips it: the
 * feed's name is next to it.
 */
@Composable
internal fun FeedIcon(url: String?, name: String, size: Dp, enabled: Boolean = true) {
    val image = url?.let { rememberFeedPicture(it, size) }?.getOrNull()
    val shape = if (size < 24.dp) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.small
    Box(
        Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(
                if (image != null) MaterialTheme.colorScheme.surfaceContainerHighest
                else MaterialTheme.colorScheme.primaryContainer
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .testTag("feed-icon"),
            )
        } else {
            val letter = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '#'
            Text(
                letter.toString(),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
                fontSize = with(LocalDensity.current) { (size * 0.55f).toSp() },
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { testTag = "feed-letter" },
            )
        }
    }
}

/** The height of the larger card's picture. */
internal val HERO = 180.dp

/**
 * The larger card's picture: [image] across the row, [HERO] high, cropped and rounded, with
 * [duration] (seconds) as a clock at its corner. With no [image] yet the place stays empty. A picture
 * that loads fades in; one from the cache shows at once.
 */
@Composable
internal fun LeadPicture(image: ImageBitmap?, duration: Long?) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .height(HERO)
            .arrival(image != null)
    ) {
        if (image != null) {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.large)
                    .testTag("feed-lead-picture"),
            )
            if (duration != null) DurationBadge(duration, Modifier.padding(8.dp))
        }
    }
}

/** How long an episode or a video is, as a clock (`1:04:20`), on a dark pill at a picture's corner. */
@Composable
internal fun BoxScope.DurationBadge(seconds: Long, modifier: Modifier = Modifier) {
    Text(
        FeedWords.clock(seconds),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        modifier = modifier
            .align(Alignment.BottomEnd)
            .background(Color.Black.copy(alpha = 0.65f), CircleShape)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
