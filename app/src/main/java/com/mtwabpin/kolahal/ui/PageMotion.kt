// LAST_UPDATED: [2026-12-05 Sat 03:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScreenMove
import com.mtwabpin.kolahal.ui.theme.Term

/** Which way a change of page goes ([PageMotion]). */
internal enum class PageWay {
    /** To a page opened from the one shown. */
    FORWARD,

    /** Back to the page it was opened from. */
    BACK,

    /** To a page beside it: another tab. */
    ACROSS,
}

/**
 * How one page gives way to another, in the theme's motion: Material's shared axis, sideways, as
 * Android's own Settings moves between its pages.
 * - Forward, the new page comes in from the end side by [PAGE_SHIFT] while it fades in, and the old
 *   one moves out the same way toward the start side while it fades out. Back is the same in reverse.
 * - Across (another tab, by a tap on the bar), the two pages only cross-fade. A tab reached by a
 *   swipe moves forward (the next tab) or back (the one before) instead ([pageWay]).
 * - The move takes the theme's default spatial spring, the fades its default effects spring.
 * - [shift] is the move forward in pixels, measured from the left: below 0 in a right-to-left layout,
 *   where the sides are mirrored.
 */
@Immutable
internal class PageMotion(private val motion: MotionScheme, private val shift: Int) {
    fun transform(way: PageWay): ContentTransform {
        val enter = fadeIn(motion.defaultEffectsSpec())
        val exit = fadeOut(motion.defaultEffectsSpec())
        // Each page takes its own size at once: the container's size is not animated, and nothing is clipped.
        if (way == PageWay.ACROSS) return ContentTransform(enter, exit, sizeTransform = null)
        val from = if (way == PageWay.FORWARD) shift else -shift
        return ContentTransform(
            slideInHorizontally(motion.defaultSpatialSpec()) { from } + enter,
            slideOutHorizontally(motion.defaultSpatialSpec()) { -from } + exit,
            sizeTransform = null,
        )
    }
}

/** How far a page moves as it comes in or goes out: Material's shared axis moves it 30 dp. */
private val PAGE_SHIFT = 30.dp

/** The theme's [PageMotion], for this screen's density and layout direction. */
@Composable
internal fun rememberPageMotion(): PageMotion {
    val motion = MaterialTheme.motionScheme
    val shift = with(LocalDensity.current) { PAGE_SHIFT.roundToPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(motion, shift, rtl) { PageMotion(motion, if (rtl) -shift else shift) }
}

/** The way a change of screen goes, by how [Navigation][com.mtwabpin.kolahal.terminal.Navigation] made it. */
internal fun pageWay(move: ScreenMove): PageWay = when (move) {
    // A tab swiped to moves as the finger did: the next one comes in from the end side, the one before from the start side.
    ScreenMove.BACK, ScreenMove.TAB_BEFORE -> PageWay.BACK
    ScreenMove.NEXT_TAB -> PageWay.FORWARD
    ScreenMove.TAB -> PageWay.ACROSS
    // Home never takes part in a transition; a screen opened from home comes in at once.
    ScreenMove.OPEN, ScreenMove.HOME -> PageWay.FORWARD
}

/**
 * A screen over home ([screen], never home itself), and the transition from the one before it
 * ([PageMotion]). [move] says how the screen last changed: it is read as the transition starts.
 * [content] draws a screen. It is called for each screen on its own, so the screen going out goes
 * on drawing itself until it is gone.
 * - While two screens are drawn, the theme's background is under them. Settings and Shaders have no
 *   background of their own there, so home can show through them while the eye is held: without it,
 *   the wallpaper would show through the two screens as they fade.
 * - With Android's animations off, the screen changes at once.
 */
@Composable
internal fun ScreenTransition(screen: Screen, move: () -> ScreenMove, content: @Composable (Screen) -> Unit) {
    if (!ValueAnimator.areAnimatorsEnabled()) {
        content(screen)
        return
    }
    val motion = rememberPageMotion()
    val turn = updateTransition(screen, label = "screen")
    turn.AnimatedContent(
        modifier = Modifier
            .fillMaxSize()
            // Read while drawing, so the start and end of a transition only redraw this.
            .drawBehind { if (turn.isRunning || turn.currentState != turn.targetState) drawRect(Term.bg) },
        transitionSpec = { motion.transform(pageWay(move())) },
    ) { shown -> content(shown) }
}
