// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
 *   swipe follows the finger instead ([TabPager]).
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

    /**
     * How a page that comes and goes over what stays (a reference over the code or over home) comes in:
     * as a page opened from the one shown, [transform]'s forward way in.
     */
    val enter: EnterTransition get() = transform(PageWay.FORWARD).targetContentEnter

    /** How such a page goes: back to the page it was opened from, [transform]'s back way out. */
    val exit: ExitTransition get() = transform(PageWay.BACK).initialContentExit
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
    // A tab swiped to stays in its place ([PagePlaces.at]) and doesn't come by here. If it ever does, it moves as the finger did.
    ScreenMove.BACK, ScreenMove.TAB_BEFORE -> PageWay.BACK
    ScreenMove.NEXT_TAB -> PageWay.FORWARD
    ScreenMove.TAB -> PageWay.ACROSS
    // Home never takes part in a transition; a screen opened from home comes in at once.
    ScreenMove.OPEN, ScreenMove.HOME -> PageWay.FORWARD
}

/**
 * A page of the pages' window (in [place], never home's own), and the transition from the one before it
 * ([PageMotion]). [move] says how the screen last changed: it is read as the transition starts.
 * [content] draws a place. It is called for each place on its own, so the screen going out goes
 * on drawing itself until it is gone. A swipe between tabs changes the screen in its place, with no transition.
 * - While two screens are drawn, the theme's background is under them. Settings and Shaders have no
 *   background of their own there, so home can show through them while the eye is held: without it,
 *   the wallpaper would show through the two screens as they fade.
 * - With Android's animations off, the screen changes at once.
 */
@Composable
internal fun ScreenTransition(place: PagePlace, move: () -> ScreenMove, content: @Composable (PagePlace) -> Unit) =
    PageTurn(place, "screen", under = { drawRect(Term.bg) }, way = { pageWay(move()) }, content = content)

/**
 * Pages of one screen opened one from another, as Settings opens a category from its main page and
 * Crash reports from About. [key] is the page shown and [depth] how deep it is (the first page 0).
 * [content] draws a page whole, with its own bars, list and buttons, and is called for each page on
 * its own: while pages change, the one going out goes on drawing itself.
 * - Going to a deeper page moves forward, to a shallower one back, on the theme's [PageMotion]: the
 *   whole page moves as one, as Android's own Settings does.
 * - Each page keeps its saved state (its scroll place, an open search) while a page opened from it
 *   is in front. A page Back leaves, or one another as deep replaces, loses it: it opens afresh.
 * - [opening]: another number for the same [key] is that page opened anew. It opens afresh too, when another page was over it.
 * - [under] is drawn under the two pages while they change, so what is under the screen doesn't
 *   show through them as they fade.
 * - With Android's animations off, the page changes at once.
 */
@Composable
internal fun PageStack(
    key: String,
    depth: Int,
    under: DrawScope.() -> Unit,
    opening: Int = 0,
    content: @Composable (String) -> Unit,
) {
    val depths = remember { HashMap<String, Int>() }
    depths[key] = depth
    val saved = rememberSaveableStateHolder()
    // Which opening of each page has state here. The page that shows has its own in use, and starts again by itself.
    val openings = rememberSaveable { HashMap<String, Int>() }
    val last = remember { arrayOfNulls<String>(1) }
    if (last[0] != key && openings.getOrDefault(key, opening) != opening) saved.removeState(key)
    openings[key] = opening
    last[0] = key
    // A page still drawn as it goes out keeps its state until it is gone, and doesn't save it then.
    LaunchedEffect(key) {
        depths.forEach { (page, d) -> if (page != key && d >= depth) saved.removeState(page) }
    }
    PageTurn(
        key,
        "pages",
        under,
        way = { if ((depths[targetState] ?: 0) < (depths[initialState] ?: 0)) PageWay.BACK else PageWay.FORWARD },
    ) { page -> saved.SaveableStateProvider(page) { content(page) } }
}

/**
 * What [ScreenTransition] and [PageStack] share: [shown] gives way to the one before it on the theme's
 * [PageMotion], in the way [way] says for each change, and [under] is drawn under the two while they
 * change. [label] names the transition for the tools. With Android's animations off, [shown] changes at
 * once.
 */
@Composable
private fun <T> PageTurn(
    shown: T,
    label: String,
    under: DrawScope.() -> Unit,
    way: AnimatedContentTransitionScope<T>.() -> PageWay,
    content: @Composable (T) -> Unit,
) {
    if (!ValueAnimator.areAnimatorsEnabled()) {
        content(shown)
        return
    }
    val motion = rememberPageMotion()
    val turn = updateTransition(shown, label = label)
    turn.AnimatedContent(
        modifier = Modifier
            .fillMaxSize()
            // Read while drawing, so the start and end of a change only redraw this.
            .drawBehind { if (turn.isRunning || turn.currentState != turn.targetState) under() },
        transitionSpec = { motion.transform(way(this)) },
    ) { page -> content(page) }
}
