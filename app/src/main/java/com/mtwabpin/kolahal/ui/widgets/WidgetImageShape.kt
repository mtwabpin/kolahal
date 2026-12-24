// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.PicturePlace
import com.mtwabpin.kolahal.ui.home.pictureBackdrop
import com.mtwabpin.kolahal.ui.home.pictureDraw
import com.mtwabpin.kolahal.ui.home.rememberWebImage
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.cardBadge

/** The room a whole picture keeps inside its shape's square, as a share of its side: the shape shows around it. */
private const val WHOLE_INSET = 0.05f

/** From this many times as wide as it is tall, a large card has its picture at the start and the words beside it. */
private const val BESIDE_FROM = 1.6f

/**
 * `image` in the Shape look: the picture cut to one of Material's shapes, as a picture in a frame.
 * - Large (2×2): the picture in a cookie, with the caption under it and the card's title under
 *   that, both on up to three lines in a card one cell wide. A card much taller than wide has the
 *   picture at its top. A large card much wider than tall (4×2) has the cookie at the start and the words beside it.
 * - Wide (2×1): the picture in a clover at the start, the caption beside it over the title.
 * - Small: the picture in a cookie alone.
 * - The card's badge ([cardBadge]) is at the end of the first line beside the picture, the
 *   caption's or else the title's ([BadgedLine]): never on the picture. A card that is the shape, a
 *   small one, and a large one with the words under the picture have none.
 * - The picture covers its shape and loses its edges. With [cardLayouts] and `fit = "fit"` (a comic, a chart) it is whole,
 *   over the shape, but in a small card.
 * - Until the picture is there, and when it fails, the shape is in the card's color with the
 *   card's icon in it, or the words the card says in its place ([WidgetWords.pictureNote]).
 * Home fetches the picture as for the other looks ([ImageBody]). The card's description says its
 * `alt` text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShapedImage(spec: WidgetSpec.Image, box: WidgetSizes.Box) {
    val type = MaterialTheme.typography
    val c = lookColors(WidgetLook.SHAPE, roleColor(spec.base))
    val title = LocalUntitled.current
    val badge = spec.cardBadge.takeUnless { box == WidgetSizes.Box.SMALL || LocalCardShaped.current }
    val role = roleColor(spec.base)
    val page = LocalOnPage.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        val wide = box == WidgetSizes.Box.WIDE ||
                (box == WidgetSizes.Box.LARGE && maxWidth >= maxHeight * BESIDE_FROM)
        when {
            box == WidgetSizes.Box.SMALL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PictureInShape(spec, minOf(boxWidth, boxHeight), small = true)
            }

            wide -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                val side = minOf(boxHeight, boxWidth / 2)
                PictureInShape(spec, side)
                Column(
                    Modifier
                        .padding(start = 14.dp)
                        .weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    spec.caption?.let {
                        BadgedLine(badge, role) {
                            Text(
                                cardText(it),
                                style = type.titleSmall,
                                color = c.content,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    title?.let {
                        // Without a caption, the title's is the first line, and has the badge.
                        BadgedLine(badge.takeIf { spec.caption == null }, role) {
                            Text(
                                it,
                                style = type.bodySmall,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }

            else -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!page && isTall(boxWidth, boxHeight)) PictureInShape(spec, minOf(boxWidth, boxHeight / 2))
                else BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    PictureInShape(spec, minOf(maxWidth, maxHeight))
                }
                spec.caption?.let {
                    CaptionText(
                        cardText(it),
                        type.titleSmall,
                        c.content,
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        TextAlign.Center
                    )
                }
                title?.let {
                    CaptionText(AnnotatedString(it), type.bodySmall, c.muted, Modifier.fillMaxWidth(), TextAlign.Center)
                }
            }
        }
    }
}

/**
 * [spec]'s picture cut to the card's shape ([cardShape]: its own at its size, or the one chosen), [side] across,
 * covering it; with `fit = "fit"` and [cardLayouts], whole over the shape. Without the picture, the shape in the card's color, with the card's icon in its
 * role's color, or else the words the card says in the picture's place. [small] makes those words
 * smaller.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PictureInShape(
    spec: WidgetSpec.Image,
    side: Dp,
    small: Boolean = false
) {
    val inView = LocalWidgetsShown.current
    val role = roleColor(spec.base)
    val c = lookColors(WidgetLook.SHAPE, role)
    val whole = cardLayouts && spec.fit == "fit" && !small
    val cut = Modifier.clip(cardShape().toShape())
    // A whole picture reaches over its shape, so the shape is drawn under it and cuts nothing.
    BoxWithConstraints(Modifier.size(side).then(if (whole) Modifier else cut.background(c.shapeFill)), contentAlignment = Alignment.Center) {
        val size = WidgetWords.pictureSize(constraints.maxWidth, constraints.maxHeight)
        // A very tall picture shows its top in the shape, a very wide one its start ([pictureDraw]).
        val place = PicturePlace(constraints.maxWidth, constraints.maxHeight, cover = !whole)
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
        val icon = spec.base.icon
        if (whole) Box(Modifier.fillMaxSize().then(cut).background(c.shapeFill))
        // A very tall or wide one shows a part of it in the shape, as elsewhere.
        val draw = pictureDraw(spec.image, place)
        when {
            picture != null && whole && draw.scale == ContentScale.Fit -> {
                val backdrop = pictureBackdrop(LogImages.inkOf(spec.image), c.shapeFill)
                Image(
                    picture,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(side * WHOLE_INSET)
                        .aspectRatio(picture.width.toFloat() / picture.height.coerceAtLeast(1))
                        .clip(PICTURE_SHAPE)
                        .then(if (backdrop == null) Modifier else Modifier.background(backdrop))
                        .testTag("widget-picture"),
                )
            }

            picture != null -> {
                // A see-through picture whose lines barely show on the card: on a backdrop (pictureBackdrop).
                val backdrop = pictureBackdrop(LogImages.inkOf(spec.image), c.shapeFill)
                Image(
                    picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = draw.alignment,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (whole) cut else Modifier)
                        .then(if (backdrop == null) Modifier else Modifier.background(backdrop))
                        .testTag("widget-picture"),
                )
            }

            icon != null -> WidgetIconText(
                icon,
                MaterialTheme.typography.headlineMedium,
                role,
                size = minOf(side * 0.3f, 40.dp)
            )

            else -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(side / 6)
            ) {
                QuietLine(
                    WidgetWords.pictureNote(
                        failed = state?.isFailure == true,
                        inView = inView,
                        alt = spec.alt
                    ),
                    small = small || side < 120.dp
                )
            }
        }
    }
}
