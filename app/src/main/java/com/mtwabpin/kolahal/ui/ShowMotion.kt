// LAST_UPDATED: [2026-12-11 Fri 19:32]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/*
 * How a part of a page comes, goes or changes in place, in the theme's quick motion: a bar, a row, a
 * message line. With Android's animations off each change shows at once.
 */

/**
 * A part that comes in: it opens to its height as it fades in. With [from] at the top (as for a bar at
 * the bottom of a page) its top shows first, so it seems to slide up into place.
 */
@Composable
internal fun openIn(from: Alignment.Vertical = Alignment.Top): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return expandVertically(motion.fastSpatialSpec(), expandFrom = from) + fadeIn(motion.fastEffectsSpec())
}

/** A part that goes: it closes toward [towards] as it fades out, the reverse of [openIn]. */
@Composable
internal fun closeOut(towards: Alignment.Vertical = Alignment.Top): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = towards) + fadeOut(motion.fastEffectsSpec())
}

/**
 * One content giving way to another in the same place, for an AnimatedContent's transitionSpec: the
 * two cross-fade, and the place takes the new one's size with the theme's quick spatial spring,
 * clipped while it changes.
 */
@Composable
internal fun <S> fadeSwap(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val motion = MaterialTheme.motionScheme
    return remember(motion) {
        {
            (fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()))
                .using(SizeTransform(clip = true) { _, _ -> motion.fastSpatialSpec() })
        }
    }
}

/**
 * A picture's place that fades its picture in once it is [here], in the theme's default effects motion.
 * One that is here from the first frame (from a cache) shows at once, with no fade.
 */
@Composable
internal fun Modifier.arrival(here: Boolean): Modifier {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val alpha = remember { Animatable(if (here) 1f else 0f) }
    LaunchedEffect(here) { if (here) alpha.animateTo(1f, fade) }
    // Read while drawing: the fade redraws the picture and nothing else.
    return graphicsLayer { this.alpha = alpha.value }
}
