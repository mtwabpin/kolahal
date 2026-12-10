// LAST_UPDATED: [2026-12-10 Thu 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.pictureBackdrop
import com.mtwabpin.kolahal.ui.home.rememberWebImage
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

/** The corners of a picture inside its card. The card's own corners are rounder. */
private val PICTURE_SHAPE = RoundedCornerShape(12.dp)

/**
 * `image`: a picture from the web, with its caption under it.
 * - The picture fills its place. With `fit = "crop"` (the default) it covers the place and loses
 *   its edges. With `fit = "fit"` the whole picture shows, with room around it.
 * - Only a large card has the caption: a small or a low one gives all its room to the picture.
 *   A screen reader still hears it.
 * - With [bleed], the picture covers the whole card, to its edges, and the card puts the caption on
 *   a chip over it ([BleedImageCard]). This body then draws neither the caption nor corners.
 * - The Shape look cuts the picture to a Material shape ([ShapedImage]).
 * - With `fit = "fit"`, the card's badge ([cardBadge]) is right after the caption, on its line
 *   ([BadgedLine]). A cropped picture has none: it would sit on the photo. Nor has a card without
 *   the caption.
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
internal fun ImageBody(spec: WidgetSpec.Image, box: WidgetSizes.Box, bleed: Boolean = false) {
    // Shape cuts the picture to a Material shape: WidgetImageShape.kt.
    if (LocalWidgetLook.current == WidgetLook.SHAPE) return ShapedImage(spec, box)
    val inView = LocalWidgetsShown.current
    val caption = spec.caption.takeIf { box == WidgetSizes.Box.LARGE && !bleed }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (bleed) Modifier else Modifier.clip(PICTURE_SHAPE))
        ) {
            val size = WidgetWords.pictureSize(constraints.maxWidth, constraints.maxHeight)
            val state = rememberWebImage(
                spec.image,
                size.widthPx,
                size.maxPixels,
                enabled = inView,
                httpsOnly = true,
                script = LocalPictureScript.current
            )
            val picture = state?.getOrNull()
            if (picture != null) {
                // A see-through picture whose lines barely show on the card: on a backdrop (pictureBackdrop).
                val backdrop = pictureBackdrop(
                    LogImages.inkOf(spec.image),
                    MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Image(
                    picture,
                    contentDescription = null,
                    contentScale = if (spec.fit == "fit") ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (backdrop == null) Modifier else Modifier
                                .background(backdrop)
                                .padding(6.dp)
                        )
                        .testTag("widget-picture"),
                )
            } else {
                val note = WidgetWords.pictureNote(
                    failed = state?.isFailure == true,
                    inView = inView,
                    alt = spec.alt
                )
                QuietLine(note, small = box == WidgetSizes.Box.SMALL)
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
            Text(
                cardText(caption),
                style = MaterialTheme.typography.labelMedium,
                color = lookColors().muted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}
