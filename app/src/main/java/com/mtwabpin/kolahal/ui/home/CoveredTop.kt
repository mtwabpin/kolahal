// LAST_UPDATED: [2026-12-24 Thu 20:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * What a page has at the top of its picture of home: a shader's sheet has Back, with the shader's name. Home leaves its place
 * free ([UnderCover]), or the ends of the lines under it would show beside it.
 *
 * [homeHeight]: how tall home is laid out, in pixels, where the picture is a small one of it. Null: as tall as the picture.
 */
@Stable
internal class CoveredTop(private val homeHeight: Int? = null) {
    private var picture by mutableStateOf(Rect.Zero)
    private var cover by mutableStateOf(Rect.Zero)

    /** On the picture of home. */
    val onPicture: Modifier = Modifier.onGloballyPositioned { picture = it.boundsInRoot() }

    /** On what is over it. */
    val onCover: Modifier = Modifier.onGloballyPositioned { cover = it.boundsInRoot() }

    private val scale: Float get() = if (homeHeight == null || picture.height <= 0f) 1f else homeHeight / picture.height

    /** Where the cover starts and ends, in home's own pixels from its top. 0 until both are laid out. */
    val start: Int get() = if (cover.isEmpty) 0 else ((cover.top - picture.top) * scale).roundToInt().coerceAtLeast(0)
    val end: Int get() = if (cover.isEmpty) 0 else ((cover.bottom - picture.top) * scale).roundToInt().coerceAtLeast(0)
}

/** The [CoveredTop] of the page whose picture this home is. Null for home itself, and where nothing is over it. */
internal val LocalCoveredTop = compositionLocalOf<CoveredTop?> { null }

/** The room between what is over home and the first line under it. */
private val COVER_GAP = 4.dp

/**
 * Home's [header], in either style, and under it the room that [covered] takes, so the log begins below that. The header shows
 * only where it ends above it: beside the camera, with the status bar hidden. Elsewhere the two would be in one place.
 */
@Composable
internal fun UnderCover(covered: CoveredTop?, header: @Composable () -> Unit) {
    if (covered == null) {
        header()
        return
    }
    Layout(header) { measurables, constraints ->
        val lines = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val height = lines.sumOf { it.height }
        val fits = height <= covered.start
        val end = if (covered.end > 0) covered.end + COVER_GAP.roundToPx() else 0
        layout(constraints.maxWidth, end) {
            if (fits) {
                var y = 0
                lines.forEach {
                    it.place(0, y)
                    y += it.height
                }
            }
        }
    }
}
