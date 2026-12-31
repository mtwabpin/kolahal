// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.terminal.LogRow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Where home's log is scrolled: the list's state, whether it follows the newest line, and the line
 * a search result jumped to. It sits above home's body, so it is the same whichever body draws
 * the log. [rememberLogScroll] makes one and runs its effects.
 */
@Stable
internal class LogScroll(val list: LazyListState) {
    /**
     * Whether new lines scroll into view. Only the user's scrolls change it: inserting items shifts
     * the anchor, and that must not stop following.
     */
    var followNewest by mutableStateOf(true)

    /** The line a search result jumped to, highlighted for a moment. */
    var flash by mutableStateOf<Long?>(null)

    /** A day's first line, by id, that the log is to go to: the line that names the day goes to the top, with the day under it. */
    var dayToTop: Long? = null

    /** The list of a search's results while they are in the log's place ([rememberResults]). */
    var results: LazyListState? = null

    /** Whether the list is scrolled away from the newest lines, so "Scroll to bottom" shows. */
    val awayFromBottom by derivedStateOf { list.firstVisibleItemIndex > 2 }

    /**
     * Follows the newest line again and scrolls to it. The scroll is requested for the list's next
     * layout, never forced inside this one: scrollToItem measures at once, which can happen inside
     * a layout pass under the test clock.
     */
    fun toNewest() {
        followNewest = true
        list.requestScrollToItem(0)
    }

    /** Scrolls a page, up to [older] lines or down: the log, or a search's results in its place. A tenth of what shows stays in view. */
    suspend fun page(older: Boolean) {
        val shown = results ?: list
        val page = shown.layoutInfo.viewportSize.height * 0.9f
        // The lists are reversed: forward is up, to older lines.
        shown.scrollBy(if (older) page else -page)
        // The scroll is over before the effect that watches the user's scrolls can see it.
        if (shown === list) followNewest = list.atNewestLine
    }
}

/** At the newest line, or close enough to follow it. */
private val LazyListState.atNewestLine: Boolean
    get() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset < 48

/** The state for the list of a search's results in the log's place, which [LogScroll.page] scrolls while it shows. */
@Composable
internal fun LogScroll.rememberResults(): LazyListState {
    val found = rememberLazyListState()
    DisposableEffect(this, found) {
        results = found
        onDispose { if (results === found) results = null }
    }
    return found
}

/**
 * Page Up and Page Down on a hardware keyboard scroll the log ([LogScroll.page]), wherever the focus is on home: the
 * prompt has no use for them. Made once, so home's body isn't rebuilt for it.
 */
@Composable
internal fun rememberPageKeys(scroll: LogScroll): Modifier {
    val scope = rememberCoroutineScope()
    return remember(scroll, scope) {
        Modifier.onPreviewKeyEvent { e ->
            val older = when (e.key) {
                Key.PageUp -> true
                Key.PageDown -> false
                else -> return@onPreviewKeyEvent false
            }
            if (e.type == KeyEventType.KeyDown) scope.launch { scroll.page(older) }
            true
        }
    }
}

/** The height kept at the top of the log for the line that names a day, when the log goes there ([LogScroll.dayToTop]). */
private val DAY_HEIGHT = 56.dp

/** No newest row seen yet. */
private object Unseen

/**
 * The log's [LogScroll], with its effects:
 * - it follows the newest line (index 0 with reverseLayout) unless the user scrolled up;
 * - near the oldest loaded line (the top of the reversed list) it asks for older ones ([onLoadOlder]);
 * - back at the newest lines it says so ([onAtNewest]), so older pages can be dropped;
 * - once [jumpTo]'s line is loaded, it scrolls to it, with a few newer lines below it, and
 *   highlights it briefly ([LogScroll.flash]); then [onJumpDone].
 * [rows] are the log's rows, newest first, as the list shows them.
 */
@Composable
internal fun rememberLogScroll(
    rows: List<LogRow>,
    jumpTo: Long?,
    onJumpDone: () -> Unit,
    onAtNewest: () -> Unit,
    onLoadOlder: () -> Unit,
): LogScroll {
    val list = rememberLazyListState()
    val scroll = remember(list) { LogScroll(list) }
    val atNewest by rememberUpdatedState(onAtNewest)
    val loadOlder by rememberUpdatedState(onLoadOlder)
    val jumpDone by rememberUpdatedState(onJumpDone)
    val dayHeight = with(LocalDensity.current) { DAY_HEIGHT.roundToPx() }
    LaunchedEffect(list) {
        snapshotFlow {
            list.isScrollInProgress to list.atNewestLine
        }.collect { (scrolling, atBottom) ->
            // Also check when the list has stopped at the bottom. A fling that stops at the newest
            // line can end in the same frame it arrives, with no "scrolling and at bottom" state
            // between. Inserting items does not count as the list stopping.
            if (scrolling) scroll.followNewest = atBottom
            else if (atBottom) {
                scroll.followNewest = true
                // Back at the newest lines: older pages loaded while scrolling up can be dropped.
                atNewest()
            }
        }
    }
    // On the newest *row* (rows are built after entries), so the scroll targets the new line. Skip it
    // while a finger or a fling is still scrolling: a forced scroll would yield to those too. Asked while
    // composing the new rows, so the list lays them out from the bottom in the same frame: asked after,
    // it would first keep the line that was newest in place, push the new one below the edge, and then
    // jump, which also stops a line's fade in on Undo ([LineMotion]).
    val newest = rows.firstOrNull()?.key
    val followed = remember { arrayOfNulls<Any>(1).also { it[0] = Unseen } }
    if (newest != followed[0]) {
        followed[0] = newest
        if (scroll.followNewest && !list.isScrollInProgress) list.requestScrollToItem(0)
    }
    LaunchedEffect(list) {
        snapshotFlow {
            val info = list.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index
                ?: 0) >= info.totalItemsCount - 5
        }.collect { nearTop -> if (nearTop) loadOlder() }
    }
    LaunchedEffect(jumpTo, rows) {
        val id = jumpTo ?: return@LaunchedEffect
        val index = rows.indexOfFirst { it is LogRow.Entry && it.entry.id == id }
        if (index < 0) return@LaunchedEffect
        if (scroll.dayToTop == id) {
            val top = if (rows.getOrNull(index + 1) is LogRow.Day) index + 1 else index
            val room = list.layoutInfo.run { viewportEndOffset - afterContentPadding }
            // The list is reversed, so an item asked for sits at the bottom: as far up as this, it is the first on screen.
            scroll.followNewest = false
            list.requestScrollToItem(top, -(room - dayHeight).coerceAtLeast(0))
            withFrameNanos {}
            withFrameNanos {}
            // Less than a screen of lines after it: the log is at its end, and follows new lines as before.
            scroll.followNewest = list.firstVisibleItemIndex == 0
            scroll.dayToTop = null
            jumpDone()
            return@LaunchedEffect
        }
        // If it is one of the newest lines, keep following new ones.
        scroll.followNewest = index <= 3
        list.requestScrollToItem((index - 3).coerceAtLeast(0))
        jumpDone()
        scroll.flash = id
    }
    LaunchedEffect(scroll.flash) {
        if (scroll.flash != null) {
            kotlinx.coroutines.delay(2_500.milliseconds)
            scroll.flash = null
        }
    }
    return scroll
}
