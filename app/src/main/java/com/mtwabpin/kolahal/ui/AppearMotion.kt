// LAST_UPDATED: [2026-12-12 Sat 00:23]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible,
        modifier,
        enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f),
        exit = fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultEffectsSpec(), targetScale = 0.6f),
    ) { content() }
}

/**
 * A slot's content that comes and goes as [PopIn] does (a text field's trailing icon): the slot is there
 * while it shows and while it goes, and null once it is gone, so the field lays out as without it.
 */
@Composable
internal fun popInSlot(visible: Boolean, content: @Composable () -> Unit): (@Composable () -> Unit)? {
    val motion = MaterialTheme.motionScheme
    return slot(
        visible,
        fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f),
        fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultEffectsSpec(), targetScale = 0.6f),
        content,
    )
}

/** A slot's content that comes and goes as [OpenIn] does (a text field's error line), as [popInSlot] says. */
@Composable
internal fun openInSlot(visible: Boolean, content: @Composable () -> Unit): (@Composable () -> Unit)? {
    val motion = MaterialTheme.motionScheme
    return slot(
        visible,
        expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec()),
        content,
    )
}

@Composable
private fun slot(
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
 * or closes, so what is below moves along.
 */
@Composable
internal fun OpenIn(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible,
        modifier,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec()),
    ) { content() }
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
 * One line of text that cross-fades when it changes (a count, a button's words, a title a run changed),
 * and takes its new width over the same time.
 */
@Composable
internal fun FadeText(text: String) {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(text, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "text") {
        Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
