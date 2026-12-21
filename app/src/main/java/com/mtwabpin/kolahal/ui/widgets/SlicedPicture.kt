// LAST_UPDATED: [2026-12-21 Mon 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.TallPictures
import kotlinx.coroutines.withContext

/**
 * The whole of a tall picture at [url] ([source] pixels, [LogImages.sizeOf]), as wide as its place
 * and as tall as its shape: in slices of [TallPictures.SLICE_PX] decoded rows each
 * ([TallPictures.slices]), one under the other with no gap. So no bitmap is too large to draw, as a
 * single bitmap of a picture 12,000 pixels tall would be.
 * - A slice is read ([LogImages.loadSlice]) only while it is near the screen: within a screen's
 *   height above it or two below. One that goes further lets go of its bitmap, which stays a while
 *   in a small memory of its own. So a picture of any length holds a few slices at a time.
 * - It fetches nothing new: the picture is the download its place already has. [httpsOnly],
 *   [maxBytes] and [script] are that place's ([LogImages.load]).
 * - It says nothing to a screen reader: its card says the picture's `alt` words.
 */
@Composable
internal fun SlicedPicture(
    url: String,
    source: IntSize,
    modifier: Modifier = Modifier,
    httpsOnly: Boolean = false,
    maxBytes: Long = LogImages.MAX_BYTES,
    script: String? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1)
        // Only the slices that start within its place: a picture longer than a layout can measure
        // shows its start.
        val most = if (constraints.hasBoundedHeight) constraints.maxHeight else UNBOUNDED_PX
        val slices = remember(source, widthPx) { TallPictures.slices(source.width, source.height, widthPx) }
        // As tall as its slices, from the top of its place: a pixel of rounding past the place's
        // bottom is cut there, and squeezes no slice.
        Column(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
        ) {
            slices.forEachIndexed { i, part ->
                val rows = TallPictures.sliceRows(part, source.width, widthPx)
                if (rows.first < most) Slice(url, widthPx, i, rows.last + 1 - rows.first, httpsOnly, maxBytes, script)
            }
        }
    }
}

/** The most pixels a picture is drawn down where its place has no bottom: within what a layout can measure. */
private const val UNBOUNDED_PX = 100_000

/** Slice [index] of [url]'s picture drawn [widthPx] wide, [heightPx] tall: read while it is near the screen. */
@Composable
private fun Slice(
    url: String,
    widthPx: Int,
    index: Int,
    heightPx: Int,
    httpsOnly: Boolean,
    maxBytes: Long,
    script: String?,
) {
    val context = LocalContext.current
    val screen = LocalWindowInfo.current.containerSize.height.coerceAtLeast(1)
    // Null until it has a place on the screen: until then a slice already in memory shows.
    var near by remember { mutableStateOf<Boolean?>(null) }
    var bitmap by remember(url, widthPx, index) { mutableStateOf(LogImages.cachedSlice(url, widthPx, index)) }
    LaunchedEffect(near, url, widthPx, index) {
        val now = near ?: return@LaunchedEffect
        bitmap = if (!now) null else bitmap ?: withContext(LogImages.loader) {
            LogImages.loadSlice(context.applicationContext, url, widthPx, index, httpsOnly, maxBytes, script)
        }
    }
    Box(
        Modifier
            // Exactly its rows, in pixels: the slices meet with no hairline between them.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                layout(widthPx, heightPx) { placeable.place(0, 0) }
            }
            .onGloballyPositioned { at ->
                val top = at.positionInWindow().y
                near = top < 2f * screen && top + at.size.height > -screen.toFloat()
            }
    ) {
        bitmap?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
    }
}
