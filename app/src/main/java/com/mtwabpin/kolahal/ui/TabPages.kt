// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.terminal.SHORT_SWIPE_DP
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScreenMove
import com.mtwabpin.kolahal.terminal.TAB_ORDER
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.tabBeside
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Where a page is drawn in the pages' window. A page opened, gone back to or tapped on the tab bar has a
 * place of its own, which gives way to the next one ([ScreenTransition]). The tabs share one while a
 * finger swipes between them: [screen] changes, the place stays ([TabPager]).
 */
@Stable
internal class PagePlace(screen: Screen) {
    var screen by mutableStateOf(screen)
}

/** The places of one stack of pages, the open one and those still going out. Main thread. */
@Stable
internal class PagePlaces(first: Screen) {
    private var open = PagePlace(first)
    private val live = ArrayList<PagePlace>()

    /** No page is on its way out: the open place is the only one drawn. */
    val alone: Boolean get() = live.size <= 1

    /**
     * The place for [screen], which [move] brought. A page that is still going out comes back in its own
     * place: no two places have the same screen, as a screen's kept state can be used only once at a time.
     */
    fun at(screen: Screen, move: ScreenMove): PagePlace {
        val from = open.screen
        if (screen == from) return open
        val swiped = move == ScreenMove.NEXT_TAB && tabBeside(from, next = true) == screen ||
                move == ScreenMove.TAB_BEFORE && tabBeside(from, next = false) == screen
        if (swiped && alone) open.screen = screen
        else open = live.firstOrNull { it.screen == screen } ?: PagePlace(screen)
        return open
    }

    fun drawn(place: PagePlace) {
        if (place !in live) live += place
    }

    fun gone(place: PagePlace) {
        live -= place
    }
}

/** The tabs a page is one of, in the pages' window. Null for a page drawn on its own (a test), and for one that is no tab. */
internal val LocalTabPages = compositionLocalOf<TabPages?> { null }

/**
 * The tabs Settings, Plugins, Shaders and Feeds as pages beside each other, which follow a finger that swipes
 * between them ([tabDrags]). Which tab is open is navigation's to say ([TerminalViewModel.swipeTab]): it
 * changes as the finger lifts, and the pages glide on to it.
 */
@Stable
internal class TabPages(
    private val vm: TerminalViewModel,
    private val place: PagePlace,
    val pager: PagerState,
    private val scope: CoroutineScope,
    private val places: PagePlaces,
) {
    /** The tab that is open. */
    val screen: Screen get() = place.screen

    /** The tab that takes up most of the window: the one lit in the bar. */
    val lit: Screen get() = TAB_ORDER[pager.currentPage]

    /** The pages of which any part shows. */
    var visible by mutableStateOf(pager.currentPage..pager.currentPage)
        private set

    /** A finger moves the pages: their lists don't scroll until it lifts. */
    var held by mutableStateOf(false)
        private set

    /** The page the pages came to rest on. [NOWHERE] while they go to another. */
    private var settled by mutableIntStateOf(pager.currentPage)

    /** The page they rest on, or go to. */
    private var heading = pager.currentPage

    /** How far the finger moved, for the pages to follow. Null while no finger moves them. */
    private var moves: Channel<Float>? = null

    /**
     * Whether [tab] is the page the pages rest on, for what should only run there (a shader that plays).
     * It stays so while a finger moves the page a little and back, and ends once another tab opens.
     */
    fun settledOn(tab: Screen): Boolean = TAB_ORDER.indexOf(tab) == settled

    /**
     * A finger begins to move the pages. False when they can't be moved now: while home shows through the
     * page, while another page is on its way out, and on a category of Settings, which isn't a tab.
     */
    fun hold(): Boolean {
        if (!places.alone || vm.peek.value != null) return false
        if (screen == Screen.SETTINGS && vm.settingsCategory.value != null) return false
        val follow = Channel<Float>(Channel.UNLIMITED)
        moves = follow
        held = true
        scope.launch {
            // Also stops a glide that is still on its way, where it is.
            pager.scroll(MutatePriority.UserInput) {
                for (by in follow) {
                    scrollBy(by)
                    look()
                }
            }
        }
        return true
    }

    /** The finger moved by [by] pixels: above 0 toward the next tab. False once the pages don't follow it any more ([letGo]). */
    fun move(by: Float): Boolean = moves?.trySend(by)?.isSuccess == true

    /** The finger lifted, at [velocity] pixels a second: to the tab beside ([next]: which), or back to the open one (null). */
    fun release(next: Boolean?, velocity: Float) {
        if (moves == null) return
        val from = screen
        if (next != null) vm.swipeTab(from, next)
        // At either end, or when another page was opened meanwhile, no tab was.
        val to = if (next == null) null else tabBeside(from, next)?.takeIf { vm.screen.value == it }
        end(to ?: from, velocity)
    }

    /** Back to the open tab, whatever the finger does now: home shows through the page. */
    fun letGo() {
        if (moves != null) end(screen, 0f)
    }

    /** To [tab], when they aren't on their way there: another tab was opened without a finger. */
    fun goTo(tab: Screen) {
        if (TAB_ORDER.indexOf(tab) != heading) end(tab, 0f)
    }

    private fun end(tab: Screen, velocity: Float) {
        moves?.close()
        moves = null
        val to = TAB_ORDER.indexOf(tab)
        heading = to
        if (to != settled) settled = NOWHERE
        scope.launch {
            pager.scroll(MutatePriority.UserInput) {
                held = false
                val far = pager.getOffsetDistanceInPages(to) * pager.layoutInfo.pageSize
                var at = 0f
                if (far != 0f) animate(0f, far, velocity, spring(visibilityThreshold = 1f)) { value, _ ->
                    // A quick flick doesn't carry them past the page, where the one after it would show.
                    val now = if (far > 0f) value.coerceAtMost(far) else value.coerceAtLeast(far)
                    scrollBy(now - at)
                    at = now
                    look()
                }
                with(pager) { updateCurrentPage(to) }
                look()
                settled = to
            }
        }
    }

    /** Reads which pages show, after each move. */
    private fun look() {
        val at = pager.currentPage + pager.currentPageOffsetFraction
        val now = floor(at).toInt()..ceil(at).toInt()
        if (now != visible) visible = now
    }

    /** How far right the bar on [tab]'s page is drawn, in pixels, to stay where it is while the page moves. */
    fun barShift(tab: Screen, rtl: Boolean): Float {
        val x = (pager.getOffsetDistanceInPages(TAB_ORDER.indexOf(tab)) * pager.layoutInfo.pageSize).roundToInt()
        return if (rtl) x.toFloat() else -x.toFloat()
    }

    private companion object {
        const val NOWHERE = -1
    }
}

/**
 * The tabs in [place], beside each other: [page] draws one. At rest only the open one is drawn; while a finger
 * moves it, the one beside it as well, so a tab that isn't shown reads and draws nothing.
 * - [here]: the place is the open one. One on its way out keeps to its own tab.
 * - A screen reader, a key and a test find only the open tab.
 * - A tap on the bar opens the tab in a place of its own, with a cross-fade ([ScreenTransition]).
 */
@Composable
internal fun TabPager(
    vm: TerminalViewModel,
    place: PagePlace,
    places: PagePlaces,
    here: Boolean,
    page: @Composable (Screen) -> Unit,
) {
    val pager = remember(place) { PagerState(TAB_ORDER.indexOf(place.screen)) { TAB_ORDER.size } }
    val scope = rememberCoroutineScope()
    val tabs = remember(place) { TabPages(vm, place, pager, scope, places) }
    val open = place.screen
    LaunchedEffect(tabs, open) { tabs.goTo(open) }
    // The eye was held on a page that had moved a little: home shows through it at its place.
    LaunchedEffect(tabs) { vm.peek.collect { if (it != null) tabs.letGo() } }
    // [tabDrags] moves the pager, not its own scrolling: that takes the finger from a switch or the eye at once.
    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = false, key = { TAB_ORDER[it].name }) { i ->
        val tab = TAB_ORDER[i]
        // The pager makes the next page before it shows, too: that one stays empty.
        if (tab == open || here && i in tabs.visible) Box(
            Modifier
                .fillMaxSize()
                .then(if (tab == open) Modifier else Modifier.clearAndSetSemantics { }),
        ) {
            CompositionLocalProvider(LocalTabPages provides tabs) { page(tab) }
        }
    }
}

/** A flick back this fast, in dp a second, as the finger lifts, keeps the tab. */
private const val FLICK_BACK_DP = 200f

/**
 * A finger that goes sideways over a tab page moves the [tabs] with it, and opens the tab beside when it lifts.
 * - The page follows from the touch slop on, once the finger goes more sideways than up or down. From then
 *   on the page's list doesn't scroll ([TabPages.held]).
 * - The tab beside opens once the finger is [SHORT_SWIPE_DP] past the touch slop; lifted before, or flicked
 *   back, the page returns. Until that far a press stays a press: a switch slid a little still changes when
 *   the finger lifts, and a held eye stays held.
 * - It sees each move after the page's children, and gives up on a drag one of them took: the list's scroll,
 *   chips that scroll sideways, a slider, a long press. The page then returns.
 * - [on] is asked when the finger goes down: false while the search is open.
 */
internal fun Modifier.tabDrags(tabs: TabPages, rtl: Boolean, on: () -> Boolean): Modifier = pointerInput(tabs, rtl) {
    // A distance to the right, as one toward the next tab.
    fun ahead(x: Float) = if (rtl) x else -x
    awaitEachGesture {
        // A row that can be tapped may consume the press: a drag that starts on a row is still seen.
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!on()) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        val far = slop + SHORT_SWIPE_DP.dp.toPx()
        val speed = VelocityTracker()
        // Added up from each move: the page moves under the finger, so its places on the page say nothing.
        var so = Offset.Zero
        var pointer = down.id
        var follows = false
        var taken = false
        var lifted = false
        var next: Boolean? = null
        var velocity = 0f
        try {
            while (!lifted) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointer } ?: break
                if (change.isConsumed) break
                val step = change.positionChange()
                so += step
                speed.addPosition(change.uptimeMillis, so)
                val sideways = abs(so.x) > abs(so.y)
                if (follows) {
                    if (!tabs.move(ahead(step.x))) break
                } else if (sideways && abs(so.x) > slop) {
                    if (!tabs.hold()) break
                    follows = true
                    // From the slop on, so the page doesn't jump by it.
                    tabs.move(ahead(so.x - sign(so.x) * slop))
                }
                // Every event from here on is the swipe's: the press under the finger is cancelled.
                if (follows && sideways && abs(so.x) >= far) taken = true
                if (taken) change.consume()
                if (!change.pressed) {
                    val other = event.changes.firstOrNull { it.pressed }
                    if (other == null) lifted = true else pointer = other.id
                }
            }
            if (lifted && taken) {
                val x = speed.calculateVelocity().x
                velocity = ahead(x)
                val back = x * so.x < 0f && abs(x) > FLICK_BACK_DP.dp.toPx()
                if (!back && abs(so.x) >= far && abs(so.x) > abs(so.y)) next = ahead(so.x) > 0f
            }
        } finally {
            // Also when the page goes while the finger is down.
            if (follows) tabs.release(next, velocity)
        }
    }
}
