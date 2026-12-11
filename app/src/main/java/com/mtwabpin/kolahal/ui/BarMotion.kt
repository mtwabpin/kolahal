// LAST_UPDATED: [2026-12-11 Fri 19:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.util.lerp

/**
 * A bar whose content changes for another of a different height when [key] changes (a tab page's
 * small top bar and a page's large one): its height goes from the old one to the new one with the
 * theme's default spatial motion instead of in one frame, so what is under it moves along. Between
 * changes the bar takes its own height at once (a large bar collapsing as the list scrolls). The
 * content is clipped to the height shown, from the top. With Android's animations off, at once.
 */
@Composable
internal fun Modifier.heightSwap(key: Any): Modifier {
    // The height last laid out, and the one the bar had when [key] changed.
    val last = remember { IntArray(1) { -1 } }
    val from = remember(key) { last[0] }
    val grow = remember(key) { Animatable(if (from < 0 || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(grow) { grow.animateTo(1f, spec) }
    return clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val f = grow.value
        val height = if (f >= 1f || from < 0) placeable.height else lerp(from, placeable.height, f).coerceAtLeast(0)
        last[0] = height
        layout(placeable.width, height) { placeable.place(0, 0) }
    }
}
