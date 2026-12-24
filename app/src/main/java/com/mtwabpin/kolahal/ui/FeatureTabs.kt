// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.SHORT_SWIPE_DP
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TAB_ORDER
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import kotlin.math.abs

/** The screens behind the gear, in tab order. A swipe goes by the same order ([tabDrags]). */
internal val FEATURE_TABS = TAB_ORDER

/**
 * A sideways swipe over a page turns it (a plugin's page, a shader full screen): [onSwipe] gets next true for a
 * swipe toward the start side (leftward in a left-to-right layout), false for one toward the end side.
 * - It acts when the finger lifts, once the finger moved sideways [SHORT_SWIPE_DP] past the touch
 *   slop, and more sideways than up or down. The page doesn't follow the finger; the tabs' pages do ([tabDrags]).
 * - It takes the drag only once it is a swipe: that far sideways, and more sideways than up or
 *   down. Until then a press stays a press: a switch slid a little still changes when the finger
 *   lifts, and a held eye stays held.
 * - It sees each move after the page's children, and gives up on a drag one of them took: the
 *   list's scroll, chips that scroll sideways, a slider, a row's own swipe, a long press. The list
 *   takes a drag that goes past the touch slop up or down before it is a swipe.
 * - [onSwipe] is read when the swipe acts, so it may change without the gesture starting again.
 *   Null then means a swipe does nothing: null when the finger
 *   goes down, the gesture is left alone.
 * - [rtl]: the layout is right to left, where the start side is on the right.
 */
internal fun Modifier.tabSwipes(rtl: Boolean, onSwipe: () -> ((next: Boolean) -> Unit)?): Modifier = pointerInput(rtl) {
    awaitEachGesture {
        // A row that can be tapped may consume the press: a drag that starts on a row is still seen.
        val down = awaitFirstDown(requireUnconsumed = false)
        // A swipe would do nothing: nothing is taken, the press under the finger is left as it is.
        if (onSwipe() == null) return@awaitEachGesture
        val far = viewConfiguration.touchSlop + SHORT_SWIPE_DP.dp.toPx()
        // Null when a child took the drag first, or the finger lifted. The check comes again after each
        // further touch slop sideways, and the drag is taken only once it is a swipe: [far] sideways,
        // and more sideways than up or down. Taking it cancels the press under the finger, so a switch
        // slid a little, or a held button the thumb drifts on, keeps its press until then.
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
            val so = change.position - down.position
            if (abs(so.x) >= far && abs(so.x) > abs(so.y)) change.consume()
        } ?: return@awaitEachGesture
        // Every event until the last finger lifts is the swipe's, also one with no sideways change (a
        // finger that rests, or moves only up or down): left unconsumed, it would let the list pick
        // the drag up again. One that comes already consumed means a child took it: no swipe.
        var at = drag.position
        var pointer = drag.id
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointer } ?: return@awaitEachGesture
            if (change.isConsumed) return@awaitEachGesture
            change.consume()
            at = change.position
            if (!change.pressed) pointer = event.changes.firstOrNull { it.pressed }?.id ?: break
        }
        val moved = at - down.position
        if (abs(moved.x) < far || abs(moved.x) <= abs(moved.y)) return@awaitEachGesture
        onSwipe()?.invoke((moved.x < 0f) != rtl)
    }
}

/**
 * The Settings | Scripts | Shaders | Feeds navigation bar at the bottom of each of these four screens
 * ([GuiListPage]'s tabs): Material's short navigation bar, each section an icon over its word.
 * - The open section's icon is in the accent's pill, filled where its icon has a filled form.
 * - Each item is a tab to a screen reader: "Selected" on the open one, "1 of 4" and so on.
 * - Switching sections replaces the screen ([TerminalViewModel.switchTab]), so one Back leaves all four.
 * - Each of the four pages has its own bar. While a finger moves the pages it stays where it is, over the one on
 *   the page beside, and both light the tab that takes up most of the window ([TabPages]).
 * - With three-button navigation the page's color is behind the buttons ([navigationBarScrim]) and
 *   the items end above them; the gesture handle has the bar's color behind it.
 * - At a large font size, a word that doesn't fit shrinks to fit its item, down to the usual font
 *   size's 10 sp, then ends in "…".
 */
@Composable
internal fun FeatureTabs(vm: TerminalViewModel, current: Screen, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    // Down to 10 sp at the usual font size, at every font size: four words fit a narrow phone at 2×.
    val autoSize = shrinkToFit(style, smallest = 10.sp)
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIndicatorColor = colors.primary,
        selectedIconColor = colors.onPrimary,
    )
    val pages = LocalTabPages.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val open = pages?.screen ?: current
    val lit = pages?.lit ?: current
    ShortNavigationBar(
        modifier
            // Read by its layer, so a page that moves doesn't compose its bar again.
            .then(if (pages != null) Modifier.graphicsLayer { translationX = pages.barShift(current, rtl) } else Modifier)
            .navigationBarScrim()
            .testTag("feature-tabs"),
    ) {
        for (screen in FEATURE_TABS) {
            val on = screen == lit
            val (label, icon) = when (screen) {
                Screen.FEEDS -> "Feeds" to R.drawable.ic_nav_rss_feed
                Screen.SCRIPTS -> "Plugins" to if (on) R.drawable.ic_nav_extension_fill else R.drawable.ic_nav_extension
                Screen.SHADERS -> "Shaders" to if (on) R.drawable.ic_nav_gradient_fill else R.drawable.ic_nav_gradient
                else -> "Settings" to if (on) R.drawable.ic_nav_settings_fill else R.drawable.ic_nav_settings
            }
            ShortNavigationBarItem(
                selected = on,
                onClick = { if (screen != open) vm.switchTab(screen) },
                // The word under it names the item.
                icon = { Icon(painterResource(icon), contentDescription = null) },
                label = {
                    Text(
                        label,
                        style = style,
                        autoSize = autoSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
            )
        }
    }
}
