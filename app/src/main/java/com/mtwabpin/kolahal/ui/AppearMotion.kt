// LAST_UPDATED: [2026-12-21 Mon 13:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow

/*
 * Small things that come and go in place, in the theme's motion, rather than in one frame. With
 * Android's animations off, they show and go at once.
 */

/**
 * An icon or button that comes and goes where it stands (a field's × or ✓, a reset icon): it fades and
 * grows in, and fades and shrinks out. Its room comes and goes at once, so use it where nothing moves for it.
 */
@Composable
internal fun PopIn(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, modifier, enter = popIn(), exit = popOut()) { content() }
}

/**
 * A slot's content that comes and goes as [PopIn] does (a text field's trailing icon): the slot is there
 * while it shows and while it goes, and null once it is gone, so the field lays out as without it.
 */
@Composable
internal fun popInSlot(visible: Boolean, content: @Composable () -> Unit): (@Composable () -> Unit)? =
    animatedSlot(visible, popIn(), popOut(), content)

/** [PopIn]'s way in: it fades in and grows from 0.6 of its size. */
@Composable
private fun popIn(): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f)
}

/** [PopIn]'s way out: it fades out and shrinks to 0.6 of its size. */
@Composable
private fun popOut(): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultEffectsSpec(), targetScale = 0.6f)
}

/** A slot's content that comes and goes as [OpenIn] does (a text field's error line), as [popInSlot] says. */
@Composable
internal fun openInSlot(visible: Boolean, content: @Composable () -> Unit): (@Composable () -> Unit)? {
    return animatedSlot(visible, openIn(Alignment.Bottom, quick = false), closeOut(Alignment.Bottom, quick = false), content)
}

/**
 * A slot's content that comes and goes by [enter] and [exit] (a text field's icon, a row's trailing
 * button): the slot is there while it shows and while it goes, and null once it is gone, so what holds
 * it lays out as without it.
 */
@Composable
internal fun animatedSlot(
    visible: Boolean,
    enter: EnterTransition,
    exit: ExitTransition,
    content: @Composable () -> Unit,
): (@Composable () -> Unit)? {
    val shown = remember { MutableTransitionState(visible) }
    shown.targetState = visible
    if (!visible && shown.isIdle) return null
    return { AnimatedVisibility(shown, enter = enter, exit = exit) { content() } }
}

/**
 * A line that comes and goes in a column (an error under a field, a note): it fades while its room opens
 * or closes, so what is below moves along. It is [openIn] and [closeOut] from the bottom, at the theme's
 * default speed.
 */
@Composable
internal fun OpenIn(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        modifier,
        enter = openIn(Alignment.Bottom, quick = false),
        exit = closeOut(Alignment.Bottom, quick = false),
    ) { content() }
}

/**
 * A button or word that comes in beside others in a row (Back and Skip, Undo): it fades in as its room
 * opens, so what is beside it moves along, in the theme's default motion.
 */
@Composable
internal fun widenIn(): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec())
}

/**
 * The reverse of [widenIn]: it fades out as its room closes. [quickFade] fades it on the theme's fast
 * effects spec, while its room closes at the default speed.
 */
@Composable
internal fun narrowOut(quickFade: Boolean = false): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return if (quickFade) fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec())
    else fadeOut(motion.defaultEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec())
}

/**
 * How much a list whose rows wait for a read is shown: nothing until [ready], then it fades in, so the
 * rows don't all appear in one frame after the empty ones. A list ready from its first frame (a kept read)
 * shows at once. [arrival] is the same for a picture.
 */
@Composable
internal fun rememberReveal(ready: Boolean): State<Float> {
    val reveal = remember { Animatable(if (ready) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(ready) { if (ready) reveal.animateTo(1f, spec) }
    return reveal.asState()
}

/**
 * An arrow that opens something, turned: 180 degrees while [open], none while closed, on the theme's default
 * spatial spec. The turn is read while drawing, so nothing recomposes while the arrow turns.
 */
@Composable
internal fun Modifier.turned(open: Boolean): Modifier {
    val turn = animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "turn")
    return graphicsLayer { rotationZ = turn.value }
}

/**
 * One line of text that cross-fades when it changes (a count, a button's words, a title a run changed),
 * and takes its new width over the same time.
 */
@Composable
internal fun FadeText(text: String) {
    AnimatedContent(text, transitionSpec = crossFade(resize = true), label = "text") {
        Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One content cross-fading to the next in the same place, for an AnimatedContent's transitionSpec, on
 * the theme's default effects spec: a page fading through to the next, a button's words. With [resize]
 * the place takes the new one's size over Compose's default size spring, clipped; without it, each
 * content takes its own size at once. [fadeSwap] is the quick one, with the theme's spring for the size.
 */
@Composable
internal fun <S> crossFade(resize: Boolean): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    return {
        if (resize) fadeIn(fade) togetherWith fadeOut(fade)
        else (fadeIn(fade) togetherWith fadeOut(fade)).using(null)
    }
}
