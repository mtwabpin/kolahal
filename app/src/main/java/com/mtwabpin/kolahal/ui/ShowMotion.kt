// LAST_UPDATED: [2026-12-21 Mon 11:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer

/*
 * How a part of a page comes, goes or changes in place, in the theme's motion, mostly its quick one: a
 * bar, a row, a message line. With Android's animations off each change shows at once.
 */

/**
 * A part that comes in: it opens to its height as it fades in. With [from] at the top (as for a bar at
 * the bottom of a page) its top shows first, so it seems to slide up into place. [quick] takes the
 * theme's fast specs (a bar, a row); otherwise its default ones (a line in a column, as [OpenIn]).
 */
@Composable
internal fun openIn(from: Alignment.Vertical = Alignment.Top, quick: Boolean = true): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return if (quick) expandVertically(motion.fastSpatialSpec(), expandFrom = from) + fadeIn(motion.fastEffectsSpec())
    else expandVertically(motion.defaultSpatialSpec(), expandFrom = from) + fadeIn(motion.defaultEffectsSpec())
}

/** A part that goes: it closes toward [towards] as it fades out, the reverse of [openIn], [quick] as there. */
@Composable
internal fun closeOut(towards: Alignment.Vertical = Alignment.Top, quick: Boolean = true): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return if (quick) shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = towards) + fadeOut(motion.fastEffectsSpec())
    else shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = towards) + fadeOut(motion.defaultEffectsSpec())
}

/**
 * A button or icon that comes in where it stands, as Material's floating buttons show: it grows from
 * nothing at [origin] (its middle unless given) as it fades in, in the theme's fast motion.
 */
@Composable
internal fun growIn(origin: TransformOrigin = TransformOrigin.Center): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return scaleIn(motion.fastSpatialSpec(), transformOrigin = origin) + fadeIn(motion.fastEffectsSpec())
}

/** A button or icon that goes where it stands, the reverse of [growIn]: it shrinks to nothing at [origin] as it fades out. */
@Composable
internal fun shrinkAway(origin: TransformOrigin = TransformOrigin.Center): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return scaleOut(motion.fastSpatialSpec(), transformOrigin = origin) + fadeOut(motion.fastEffectsSpec())
}

/**
 * One content giving way to another in the same place, for an AnimatedContent's transitionSpec: the
 * two cross-fade, and the place takes the new one's size on the theme's quick effects spring, which
 * doesn't overshoot, clipped while it changes. The spatial spring bounced: a row that opened, such
 * as a note's Open link, shook as it settled.
 */
@Composable
internal fun <S> fadeSwap(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val motion = MaterialTheme.motionScheme
    return remember(motion) {
        {
            (fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()))
                .using(SizeTransform(clip = true) { _, _ -> motion.fastEffectsSpec() })
        }
    }
}

/**
 * A picture's place that fades its picture in once it is [here], in the theme's default effects motion:
 * [rememberReveal] read while drawing. One that is here from the first frame (from a cache) shows at once,
 * with no fade.
 */
@Composable
internal fun Modifier.arrival(here: Boolean): Modifier {
    val reveal = rememberReveal(here)
    // Read while drawing: the fade redraws the picture and nothing else.
    return graphicsLayer { alpha = reveal.value }
}

/**
 * [value], or while it is null, the last value it had: what a part shows while it goes (a bar, a band,
 * a page, an Undo), once what it showed is gone. For a list, pass null for an empty one.
 */
@Composable
internal fun <T : Any> lastShown(value: T?): T? {
    val last = remember { LastShown<T>() }
    if (value != null) last.value = value
    return value ?: last.value
}

/** Holds [lastShown]'s value between compositions. It is not state: a change to it redraws nothing. */
private class LastShown<T : Any> {
    var value: T? = null
}
