// LAST_UPDATED: [2026-12-22 Tue 17:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.terminal.WidgetFeed
import com.mtwabpin.kolahal.widgets.ArrangeUndo
import com.mtwabpin.kolahal.widgets.CardCorners
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetDrag
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetPlacement
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSource
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A widget held after a long-press, and moved by the finger [pointer]. It is drawn above the pager
 * ([HeldCard]), so it stays under the finger when the pager turns, and it may land on any page.
 * - [from] is its top left on the page when it was lifted, [grab] where the finger held it from there,
 *   both in pixels of the page; [widthPx] and [widthDp] its width there.
 * - [start] is the finger in the window then, [scroll] how far the page was scrolled, and [scale] how
 *   much smaller the frame draws the page. [window] is the finger in the window now.
 * - [oneShape]: the card is one shape ([LocalOneShape]); [before] is every widget as it was then, for Undo.
 * - Let go ([letGo]), it settles ([HeldCard]): to [settleAt], where it lands, or it fades where it is
 *   with none (dropped on Remove, or on a page at the side).
 */
internal class Dragged(
    val key: String,
    val pointer: PointerId,
    val from: Offset,
    val grab: Offset,
    val widthPx: Int,
    val widthDp: Int,
    val start: Offset,
    val scroll: Int,
    val scale: Float,
    val oneShape: Boolean,
    val before: List<PlacedWidget>,
) {
    var window by mutableStateOf(start)

    /** Where it lands if it is let go over the frame now: set by the page in the frame ([ArrangedPage]). */
    var landing: (() -> Landing?)? = null

    /** It has been let go, and settles ([HeldCard]). */
    var letGo by mutableStateOf(false)

    /** Where it settles once let go: its top left in the window now ([Landing.at]). Null: it fades where it was let go. */
    var settleAt: (() -> Offset?)? = null

    /** How far the widget has moved on the page in the frame, with that page scrolled to [scroll] ([ArrangeFrame.heldMove]). */
    fun moved(scroll: Int): Offset = ArrangeFrame.heldMove(start, window, scale, this.scroll, scroll)
}

/**
 * Where a held widget lands: on the page [location], at [column] and [topDp]. [at] is that place's top
 * left in the window, as the page is drawn now (it may scroll); null once the page is gone.
 */
internal class Landing(val location: String, val column: Int, val topDp: Int, val at: () -> Offset?)

/** Where a dragged widget [w] lands if it is dropped now. */
private data class Drop(val w: PlacedWidget, val column: Int, val topDp: Int)

/**
 * The widgets of the page [location], where they are, to arrange: [panel] in reading order, from [all].
 * - A tap on a widget chooses it ([onSelect]); a tap between widgets puts the toolbar away.
 * - The chosen one ([selected]) has an outline and handles. A drag on a handle resizes it, live
 *   ([WidgetHost.resizeTo]): [resizing] holds its key meanwhile.
 * - A long-press lifts a widget ([onDrag]). From then on the screen follows the finger and draws the
 *   widget ([Dragged], [HeldCard]); the page leaves it out. While a widget is held ([dragged]), from
 *   this page or from another one the pager turned from, a dashed box shows where it lands here, the
 *   widgets in the way move down to where they would go, and the page scrolls when the finger is near
 *   the top or bottom of [shown], but not over the Remove target ([overRemove]). It may land down to the
 *   foot of the page as home shows it, or one gap under the lowest other widget
 *   ([WidgetPlacement.lowestDrop]). The page tells the screen where ([Dragged.landing]).
 * - Each widget has actions for a screen reader: Move up, Move down, Move left, Move right, Wider,
 *   Narrower, Taller, Shorter, Move to each other page ([movesOf], as the toolbar's Move to…), what
 *   the widget itself holds ([editOf]: Settings or Widget settings, as in its toolbar) and Remove.
 * - The chosen widget is scrolled into view when it is chosen, when the screen comes back to it, and
 *   each time it moves or changes size.
 * - After a handle drag, and after a screen reader's move or resize, [onArranged] gets the widgets as
 *   they were before, for Undo ([ArrangeUndo]).
 * - [leaving] are the widgets removed from the page a moment ago ([rememberLeaving]), drawn fading out.
 * - A widget that moves (Close gaps, Undo, Move up, one pushed by another's handle or by a held one)
 *   slides from where it was to its new place, across columns too ([moving]). The one whose handle is
 *   held keeps its place under the finger. One removed fades out where it was ([leaving]). The widget
 *   just let go, [settling], is hidden while the held card settles onto its place.
 * - It is laid out at home's size and may be drawn smaller ([scale], [ArrangeFrame]): a touch is read
 *   where it shows, and a handle keeps a touch target 48 dp wide on the screen. Before home has laid
 *   the page out, a widget lands down to [footDp]. While one is held, the column guides go [guideBelow]
 *   pixels further down than the page.
 * - While a snackbar shows over the foot of the frame, [covered] pixels high on the screen, the page
 *   reaches [snackRoom] pixels further down (the page's own pixels, animated by the screen), and the
 *   chosen widget is kept in view above the snackbar: the lowest widget's bottom handle is not under it.
 */
@Composable
internal fun ArrangedPage(
    widgets: WidgetHost,
    location: String,
    all: List<PlacedWidget>,
    panel: List<PlacedWidget>,
    selected: String?,
    onSelect: (String?) -> Unit,
    dragged: Dragged?,
    onDrag: (Dragged?) -> Unit,
    resizing: String?,
    onResize: (String?) -> Unit,
    page: ScrollState,
    shown: () -> Rect,
    overRemove: () -> Boolean,
    labelOf: (PlacedWidget) -> String,
    profiles: (PlacedWidget) -> ProfileKind?,
    feed: WidgetFeed,
    providersVersion: Int,
    scale: Float,
    footDp: Int,
    guideBelow: Float,
    onRemove: (PlacedWidget) -> Unit,
    editOf: (PlacedWidget) -> ToolbarEdit?,
    movesOf: (PlacedWidget) -> List<PageMove> = { emptyList() },
    onArranged: (change: ArrangeUndo.Change, key: String, before: List<PlacedWidget>) -> Unit = { _, _, _ -> },
    settling: String?,
    leaving: LeavingWidgets,
    covered: Int = 0,
    snackRoom: () -> Float = { 0f },
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = currentHaptics()
    var pageWidth by remember { mutableIntStateOf(0) }
    val gapPx = with(density) { WidgetLayout.GAP_DP.dp.roundToPx() }
    val grid = remember(pageWidth, gapPx, density.density, rtl) {
        WidgetDrag(
            pageWidth,
            gapPx,
            density.density,
            rtl
        )
    }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // Where the held widget lands if it is let go now, and where the others would go then. It goes
    // down to the foot of the page as home shows it, or just under the lowest other widget when that
    // is further down ([WidgetPlacement.lowestDrop]): not further, or, held at the bottom, the page
    // would grow and scroll for ever. Before home has laid the page out, the foot is [footDp].
    // The held widget: from this page, or from another one the pager turned from while it was held. It
    // lands here all the same.
    val held = dragged?.let { d -> all.firstOrNull { it.key == d.key } }
    val lowest = remember(panel, held, footDp) {
        val shownDp = widgets.measuredPageHeightDp.takeIf { it > 0 } ?: footDp
        WidgetPlacement.lowestDrop(panel, held?.key, held?.heightDp ?: 0, shownDp)
    }
    // Dropped near another widget's top or bottom, the held widget's top goes onto that line.
    val lines = remember(panel, dragged?.key) { WidgetPlacement.lines(panel, dragged?.key) }

    fun dropAt(d: Dragged, w: PlacedWidget, g: WidgetDrag): Drop {
        val at = d.from + d.moved(page.value)
        return Drop(w, g.dropColumn(at.x, w.span), g.dropTopDp(at.y, lines).coerceAtMost(lowest))
    }

    val drop by remember(panel, held, grid, dragged, lowest) {
        derivedStateOf {
            val d = dragged ?: return@derivedStateOf null
            val w = held ?: return@derivedStateOf null
            dropAt(d, w, grid)
        }
    }
    // The page as it would be with the held widget let go here: a widget from another page comes onto this one.
    val preview = remember(all, drop, location) {
        drop?.let { d ->
            WidgetPlacement.moveToPageAt(
                all,
                d.w.key,
                location,
                d.column,
                d.topDp
            ).associateBy { it.key }
        }
    }
    // A tick each time the landing place moves to another column or row of the page.
    val rowDp = remember(pageWidth) { widgets.rowDp() + WidgetLayout.GAP_DP }
    val landing = drop?.let { it.column to it.topDp / rowDp }
    var ticked by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(landing) {
        if (landing != null && ticked != null && landing != ticked) haptics.play(
            Haptic.STEP
        )
        ticked = landing
    }
    // While a widget is held near the top or bottom of the page, the page scrolls. Not while it is over Remove.
    val edge = with(density) { 64.dp.toPx() }
    val step = with(density) { 12.dp.toPx() }
    val latestShown by rememberUpdatedState(shown)
    val latestOverRemove by rememberUpdatedState(overRemove)
    // The screen asks the page in the frame where the held widget lands when it is let go there: worked
    // out then, from where the finger is.
    val latestLanding by rememberUpdatedState {
        drop?.let { d ->
            Landing(location, d.column, d.topDp) {
                // Where the landing place is drawn now, through the frame's scale and the page's scroll.
                coords?.takeIf { it.isAttached }?.localToWindow(Offset(grid.leftPx(d.column, d.w.span).toFloat(), grid.px(d.topDp)))
            }
        }
    }
    DisposableEffect(dragged) {
        val d = dragged
        val landing = { latestLanding() }
        d?.landing = landing
        onDispose { if (d != null && d.landing === landing) d.landing = null }
    }
    LaunchedEffect(dragged) {
        val d = dragged ?: return@LaunchedEffect
        // Each frame while it is there, until the page can scroll no further. Nothing waits for frames otherwise.
        snapshotFlow {
            if (latestOverRemove()) 0f else latestShown().let {
                WidgetDrag.edgeScroll(
                    d.window.y,
                    it.top,
                    it.bottom,
                    edge,
                    step
                )
            }
        }
            .collectLatest { by ->
                while (by != 0f && page.scrollBy(by) != 0f) withFrameNanos { }
            }
    }

    val latestPanel by rememberUpdatedState(panel)
    val latestGrid by rememberUpdatedState(grid)
    val latestScale by rememberUpdatedState(scale)
    val latestSelected by rememberUpdatedState(selected)
    val latestArranged by rememberUpdatedState(onArranged)
    // 48 dp on the screen, however small the page is drawn.
    val touch = ArrangeFrame.pagePx(with(density) { 48.dp.toPx() }, scale)
    // Read by the gesture below, which outlasts a rotation or a window resize that changes the scale.
    val latestTouch by rememberUpdatedState(touch)
    val guides = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    // The cards' corners (widgets.corners): where the held card lands follows them.
    val corners = rememberCardCorners()
    // The cards that are one shape (Shape in a square box), by key, as each card tells: their outline keeps 28 dp.
    val oneShape = remember { mutableStateMapOf<String, Boolean>() }
    Box(
        Modifier
            .fillMaxWidth()
            // As home has the cards under the strip.
            .padding(top = 4.dp)
            .onSizeChanged {
                pageWidth = it.width
                // The page width in dp: the sizes and the rows are based on it, as on the widgets page.
                widgets.measuredPageDp = with(density) { it.width.toDp().value.toInt() }
            }
            .onGloballyPositioned { coords = it }
            // While a widget is held, the twelve columns show, down to the bottom of the page.
            .then(if (dragged != null) Modifier.columnGuides(grid, guides, guideBelow) else Modifier)
            .pointerInput(Unit) {
                // On the Initial pass, before the cards: a handle and a held widget take the touch
                // from the card under it and from the scrolling page.
                awaitEachGesture {
                    val down =
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val g = latestGrid
                    val chosenNow = latestPanel.firstOrNull { it.key == latestSelected }
                    val handle =
                        chosenNow?.let { g.handleAt(it, down.position.x, down.position.y, latestTouch) }
                    if (chosenNow != null && handle != null) {
                        down.consume()
                        onResize(chosenNow.key)
                        val before = widgets.widgets.value
                        widgets.startResize()
                        try {
                            val minSpan = widgets.minSpanOf(chosenNow)
                            var last = chosenNow.span to chosenNow.heightDp
                            while (true) {
                                val change =
                                    awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                                        ?: break
                                change.consume()
                                if (!change.pressed) break
                                val by = change.position - down.position
                                val span =
                                    if (handle == WidgetDrag.Handle.BOTTOM) chosenNow.span else g.resizeSpan(
                                        chosenNow.column,
                                        chosenNow.span,
                                        by.x,
                                        minSpan
                                    )
                                val height =
                                    if (handle == WidgetDrag.Handle.END) chosenNow.heightDp else g.resizeHeightDp(
                                        chosenNow.heightDp,
                                        by.y
                                    )
                                if (span to height != last) {
                                    if (span != last.first) haptics.play(
                                        Haptic.STEP
                                    )
                                    last = span to height
                                    widgets.resizeTo(chosenNow.key, span, height)
                                }
                            }
                        } finally {
                            widgets.endResize()
                            latestArranged(ArrangeUndo.Change.RESIZE, chosenNow.key, before)
                            onResize(null)
                        }
                        return@awaitEachGesture
                    }
                    val w = g.widgetAt(latestPanel, down.position.x, down.position.y)
                    if (w == null) {
                        // A tap between widgets puts the toolbar away.
                        if (waitForUpOrCancellation() != null) onSelect(null)
                        return@awaitEachGesture
                    }
                    // Held without moving for a long-press: the widget is lifted. Moved or let go first: a scroll or a tap.
                    val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change =
                                awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                                    ?: break
                            if (!change.pressed || change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                        false
                    } ?: true
                    if (!held) return@awaitEachGesture
                    haptics.play(Haptic.LIFT)
                    val from = Offset(g.leftPx(w.column, w.span).toFloat(), g.px(w.topDp))
                    // The rest of the drag is the screen's: it follows the finger above the pager, so the
                    // widget stays held when the pager turns and this page is gone from the frame.
                    onDrag(
                        Dragged(
                            key = w.key,
                            pointer = down.id,
                            from = from,
                            grab = down.position - from,
                            widthPx = g.widthPx(w.span),
                            widthDp = g.widthDp(w.span),
                            start = coords?.localToWindow(down.position) ?: Offset.Zero,
                            scroll = page.value,
                            scale = latestScale,
                            oneShape = oneShape[w.key] == true,
                            // The widgets as they were, for Undo.
                            before = widgets.widgets.value,
                        )
                    )
                }
            },
    ) {
        // Room under the lowest widget, for the lower half of its bottom handle, and for the snackbar
        // while one shows ([snackRoom], read while laying out). While a widget is held, the page reaches
        // down to where it may land at the lowest, so the page scrolls that far.
        WidgetGrid(
            WidgetLayout.GAP_DP.dp, Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
                .layout { measurable, constraints ->
                    val extra = snackRoom().roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(constraints.offset(vertical = -extra))
                    layout(placeable.width, constraints.constrainHeight(placeable.height + extra)) { placeable.place(0, 0) }
                }
                .heightIn(min = held?.let { (lowest + it.heightDp).dp } ?: 0.dp)
        ) {
            // Room above and below it, for its outline and handles.
            val room = with(density) { 8.dp.toPx() }
            (panel + leaving.fading).forEach { w ->
                // The held widget is drawn by the screen, above the pager, while it is held.
                if (dragged?.key == w.key) return@forEach
                key(w.key) {
                    // Removed: it fades out where it was.
                    val going = w !in panel
                    // The others show where they would go if the held widget were let go now.
                    val at = preview?.get(w.key) ?: w
                    var placed by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    // The chosen widget is scrolled into view when it is chosen, and again each time it
                    // moves or changes size: in a long page it
                    // would go off the screen. Also when the screen comes back from the card's settings
                    // page, as the chosen card is composed again. After a frame, so its new place and
                    // the toolbar are laid out first. Not while a handle is held: the page would move
                    // under the finger. The page alone scrolls, not by asking to bring the card into
                    // view: that request reaches the pager too, which then turns a page (Compose's pager
                    // lines a page up with its start, and the frame has pages beside it). Again when a
                    // snackbar comes over the frame's foot or goes: the card is kept above it ([covered]).
                    if (!going && selected == w.key && dragged == null && resizing == null) LaunchedEffect(
                        w.column,
                        w.topDp,
                        w.span,
                        w.heightDp,
                        covered,
                    ) {
                        withFrameNanos { }
                        val card = placed?.takeIf { it.isAttached } ?: return@LaunchedEffect
                        val frame = latestShown()
                        if (frame.height <= 0f) return@LaunchedEffect
                        val top = card.positionInWindow().y - room * scale
                        val by = ArrangeFrame.intoView(
                            top,
                            top + (card.size.height + 2 * room) * scale,
                            frame.top,
                            frame.bottom - covered,
                        )
                        if (by != 0f) page.animateScrollBy(ArrangeFrame.pagePx(by, scale))
                    }
                    val minHeight = remember(w.key, providersVersion) { widgets.minHeightOf(w) }
                    val minSpan = remember(w.key, providersVersion) { widgets.minSpanOf(w) }
                    ArrangedCard(
                        modifier = Modifier
                            .gridPlace(at.column, at.span, at.topDp)
                            .onPlaced { placed = it }
                            // The one whose handle is held stays put under the finger, also in a right-to-left
                            // layout, where a wider widget's left side moves.
                            .then(if (resizing == w.key) Modifier else Modifier.moving())
                            .then(if (going) Modifier.leaving { leaving.gone(w) } else Modifier)
                            // The widget just let go shows once the held card has settled onto it.
                            .alpha(if (settling == w.key) 0f else 1f),
                        w = w,
                        label = labelOf(w),
                        selected = selected == w.key,
                        lifted = false,
                        pausedKind = profiles(w),
                        feed = feed,
                        oneShape = oneShape[w.key] == true,
                        widthDp = grid.widthDp(w.span),
                        onOneShape = remember(w.key) { { one: Boolean -> if (oneShape[w.key] != one) oneShape[w.key] = one } },
                        actions = screenReaderActions(
                            w,
                            widgets,
                            rtl,
                            minHeight,
                            minSpan,
                            movesOf(w),
                            editOf(w),
                            onArranged
                        ) { onRemove(w) },
                        onSelect = { if (!going) onSelect(w.key) },
                    )
                }
            }
            // Where the held widget lands.
            drop?.let { d ->
                val corner = arrangedCorner(d.w, corners, dragged?.oneShape == true, grid.widthDp(d.w.span))
                Box(
                    Modifier
                        .gridPlace(d.column, d.w.span, d.topDp)
                        .height(d.w.heightDp.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(corner))
                        .dashedBorder(MaterialTheme.colorScheme.primary, 2.dp, corner),
                )
            }
        }
        val marked = panel.firstOrNull { it.key == selected }
        if (marked != null && dragged == null && pageWidth > 0) SelectionMarks(
            marked,
            grid,
            arrangedCorner(marked, corners, oneShape[marked.key] == true, grid.widthDp(marked.span)),
            Modifier.matchParentSize()
        )
    }
}

/**
 * The held widget [w] ([Dragged]), drawn over the whole screen, above the pager: under the finger, at
 * the size the frame draws it, raised with a shadow. It stays where the finger is when the pager turns.
 * [screen] is where this screen is in the window. Its place is read while drawing, so a move of the
 * finger draws it again and composes nothing.
 * - Lifted, it rises: its shadow grows and it grows a little ([LIFT_SCALE]), around the finger.
 * - Let go ([Dragged.letGo]), it settles, then [onSettled]: over a place where it lands, it moves from
 *   the finger onto that place and comes down; elsewhere it fades and shrinks where it is.
 * With Android's animations off, it is raised at once and goes at once.
 */
@Composable
internal fun HeldCard(
    d: Dragged,
    w: PlacedWidget,
    label: String,
    pausedKind: ProfileKind?,
    feed: WidgetFeed,
    screen: () -> LayoutCoordinates?,
    modifier: Modifier = Modifier,
    onSettled: () -> Unit,
) {
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    var oneShape by remember(d) { mutableStateOf(d.oneShape) }
    val corner = arrangedCorner(w, rememberCardCorners(), oneShape, d.widthDp)
    // How far it is raised: 0 on the page, 1 held.
    val lift = remember(d) { Animatable(if (ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
    // How far it has settled once let go: 0 at the finger, 1 on its place or faded.
    val settle = remember(d) { Animatable(0f) }
    LaunchedEffect(d) { lift.animateTo(1f, motion.fastSpatialSpec()) }
    val letGo = d.letGo
    val latestSettled by rememberUpdatedState(onSettled)
    LaunchedEffect(d, letGo) {
        if (!letGo) return@LaunchedEffect
        if (d.settleAt != null) launch { lift.animateTo(0f, motion.fastSpatialSpec()) }
        settle.animateTo(1f, if (d.settleAt != null) motion.fastSpatialSpec() else motion.fastEffectsSpec())
        latestSettled()
    }
    ArrangedCard(
        modifier = modifier
            .requiredWidth(with(density) { d.widthPx.toDp() })
            .graphicsLayer {
                val root = screen()?.takeIf { it.isAttached }
                val at = root?.windowToLocal(d.window) ?: d.window
                val raised = lift.value
                val scale = d.scale * (1f + LIFT_SCALE * raised)
                // The finger keeps its place on the card as it grows.
                val held = at - d.grab * scale
                val p = settle.value
                val to = if (d.letGo) d.settleAt?.invoke()?.let { root?.windowToLocal(it) ?: it } else null
                val fades = d.letGo && d.settleAt == null
                // Fading, it shrinks toward its middle.
                val shrink = if (fades) 1f - 0.1f * p else 1f
                val topLeft = if (to != null) lerp(held, to, p) else held
                translationX = topLeft.x + size.width * scale * (1f - shrink) / 2
                translationY = topLeft.y + size.height * scale * (1f - shrink) / 2
                scaleX = scale * shrink
                scaleY = scale * shrink
                alpha = if (fades) (1f - p).coerceIn(0f, 1f) else 1f
                transformOrigin = TransformOrigin(0f, 0f)
                shadowElevation = 16.dp.toPx() * raised.coerceAtLeast(0f)
                shape = RoundedCornerShape(corner)
                clip = false
            },
        w = w,
        label = label,
        selected = false,
        lifted = true,
        pausedKind = pausedKind,
        feed = feed,
        oneShape = oneShape,
        widthDp = d.widthDp,
        onOneShape = { oneShape = it },
        actions = emptyList(),
        onSelect = {},
    )
}

/** How much larger a held widget is drawn than on the page ([HeldCard]). */
private const val LIFT_SCALE = 0.04f

/** The twelve columns of the page, drawn behind it in [color], [below] pixels further down than the page. */
private fun Modifier.columnGuides(grid: WidgetDrag, color: Color, below: Float): Modifier =
    drawBehind {
        repeat(WidgetLayout.COLUMNS) { i ->
            drawRect(
                color,
                Offset(grid.leftPx(i, 1).toFloat(), 0f),
                Size(grid.widthPx(1).toFloat(), size.height + below)
            )
        }
    }

/** A dashed outline [width] wide, with corners [radius] round. */
internal fun Modifier.dashedBorder(color: Color, width: Dp, radius: Dp): Modifier = drawBehind {
    val line = width.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(line / 2, line / 2),
        size = Size(size.width - line, size.height - line),
        cornerRadius = CornerRadius(radius.toPx() - line / 2),
        style = Stroke(
            line,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
        ),
    )
}

/**
 * What a screen reader can do with [w]: move it a row up or down, a column left or right, make it a
 * column wider or narrower (not under [minSpan]), a step (8 dp) taller or shorter (not under
 * [minHeight]), move it to another page ([moves]: "Move to Travel"), what it holds ([edit]: the
 * toolbar's Settings, or Widget settings for an app's widget), and remove it ([onRemove], which asks first). Only what can happen is offered.
 * [onArranged] hears of each move and resize on the page, for Undo.
 */
private fun screenReaderActions(
    w: PlacedWidget,
    widgets: WidgetHost,
    rtl: Boolean,
    minHeight: Int,
    minSpan: Int,
    moves: List<PageMove>,
    edit: ToolbarEdit?,
    onArranged: (change: ArrangeUndo.Change, key: String, before: List<PlacedWidget>) -> Unit,
    onRemove: () -> Unit
): List<CustomAccessibilityAction> {
    fun act(label: String, run: () -> Unit) = CustomAccessibilityAction(label) { run(); true }
    // A move or a resize can be undone, as one by hand. It also takes the place of the change before
    // it: Undo for that one would take this one back too.
    fun arrange(label: String, change: ArrangeUndo.Change, run: () -> Unit) = act(label) {
        val before = widgets.widgets.value
        run()
        onArranged(change, w.key, before)
    }
    fun move(label: String, run: () -> Unit) = arrange(label, ArrangeUndo.Change.MOVE, run)
    fun resize(label: String, run: () -> Unit) = arrange(label, ArrangeUndo.Change.RESIZE, run)
    // Columns count from the start edge: on the right in a right-to-left language.
    val left = if (rtl) 1 else -1
    val columns = 0..(WidgetLayout.COLUMNS - w.span)
    return buildList {
        if (w.topDp > 0) add(move("Move up") { widgets.nudge(w.key, 0, -1) })
        add(move("Move down") { widgets.nudge(w.key, 0, 1) })
        if (w.column + left in columns) add(move("Move left") { widgets.nudge(w.key, left, 0) })
        if (w.column - left in columns) add(move("Move right") { widgets.nudge(w.key, -left, 0) })
        if (w.span < WidgetLayout.COLUMNS) add(resize("Wider") { widgets.resizeWidth(w.key, 1) })
        if (w.span > minSpan) add(resize("Narrower") {
            widgets.resizeWidth(
                w.key,
                -1
            )
        })
        if (w.heightDp < WidgetLayout.MAX_DP) add(resize("Taller") {
            widgets.resize(
                w.key,
                WidgetLayout.STEP_DP
            )
        })
        if (w.heightDp > minHeight) add(resize("Shorter") {
            widgets.resize(
                w.key,
                -WidgetLayout.STEP_DP
            )
        })
        moves.forEach { add(act("Move to ${it.title}", it.onClick)) }
        if (edit != null) add(act(edit.label, edit.onClick))
        add(act("Remove", onRemove))
    }
}

/**
 * The outline of the chosen widget [w], and its handles: a bar on the middle of its end edge and one
 * on the middle of its bottom edge, on the outline. [grid] says where [w] is; [corner] is the card's
 * own corner, which the outline's corners follow.
 */
@Composable
private fun SelectionMarks(w: PlacedWidget, grid: WidgetDrag, corner: Dp, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val left = grid.leftPx(w.column, w.span).toFloat()
        val right = left + grid.widthPx(w.span)
        val top = grid.px(w.topDp)
        val bottom = top + grid.px(w.heightDp)
        val line = 2.dp.toPx()
        // The outline is 5 dp outside the widget: its line's middle is 4 dp out.
        val out = 4.dp.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(left - out, top - out),
            size = Size(right - left + 2 * out, bottom - top + 2 * out),
            cornerRadius = CornerRadius((corner + 4.dp).toPx() - line / 2),
            style = Stroke(line),
        )
        val long = 28.dp.toPx()
        val thick = 6.dp.toPx()
        val round = CornerRadius(3.dp.toPx())
        val end = if (grid.rtl) left - out else right + out
        drawRoundRect(
            color,
            Offset(end - thick / 2, (top + bottom - long) / 2),
            Size(thick, long),
            round
        )
        drawRoundRect(
            color,
            Offset((left + right - long) / 2, bottom + out - thick / 2),
            Size(long, thick),
            round
        )
    }
}

/**
 * One widget as it shows on the widgets page. A tap anywhere on it chooses it ([onSelect]): no tap
 * reaches the widget itself. A card Kolahal draws reads its script from [feed], as it does on the
 * widgets page. [actions] are a screen reader's.
 *
 * A screen reader stops once on it, on the part over it that has its name and [actions]: what the
 * widget shows is hidden from it, and so are an app widget's own buttons ([HostedWidget]'s arranged).
 */
@Composable
private fun ArrangedCard(
    w: PlacedWidget,
    label: String,
    selected: Boolean,
    lifted: Boolean,
    pausedKind: ProfileKind?,
    feed: WidgetFeed,
    oneShape: Boolean,
    onOneShape: (Boolean) -> Unit,
    widthDp: Int,
    actions: List<CustomAccessibilityAction>,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(arrangedCorner(w, rememberCardCorners(), oneShape, widthDp))
    Box(
        modifier
            .fillMaxWidth()
            .then(
                if (lifted) Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    shape
                ) else Modifier
            )
    ) {
        // Only the part over it speaks to a screen reader: what the widget shows is hidden from it.
        Box(
            Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
        ) {
            if (w.source != null) {
                // A shape chosen in the toolbar settles here as it does on the widgets page.
                CompositionLocalProvider(LocalArranging provides true, LocalOneShape provides onOneShape) {
                    SourceWidget(w, w.heightDp.dp, actions = null, feed = feed)
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HostedWidget(w, w.heightDp.dp, pausedKind, onLongPress = {}, arranged = true) { why ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(w.heightDp.dp)
                                .alpha(0.6f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // A locked private space's widget: its label is the same words as [why].
                                if (pausedKind != ProfileKind.PRIVATE) Text(
                                    label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    why,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                    customActions = actions
                }
                .clickable(onClickLabel = "change $label", onClick = onSelect),
        )
    }
}

/**
 * The corner of [w]'s outline in Arrange widgets (its shadow while held, where it lands, its border):
 * one of Kolahal's cards has the corners widgets.corners gives ([corners]), Split's tiles too, unless
 * it is one shape ([oneShape], as the card tells: [LocalOneShape]). Else 28 dp, as every app's widget has.
 * The card's own corner depends on its box ([CardCorners.outline]): 24 dp on a small card, read from
 * its width [widthDp] and its height, as the card measures them ([WidgetSizes.box]). A script's card
 * in Split is its tiles; a built-in card's own look is drawn on a Plain card.
 */
private fun arrangedCorner(w: PlacedWidget, corners: CardCorners?, oneShape: Boolean, widthDp: Int): Dp {
    val look = drawnLookOf(w)
    if (w.source == null || !CardCorners.takenIn(look, oneShape)) return 28.dp
    val split = look == WidgetLook.SPLIT && WidgetSource.builtinId(w.source) == null
    val small = WidgetSizes.box(widthDp, w.heightDp) == WidgetSizes.Box.SMALL
    return CardCorners.outline(corners, split, small).dp
}

/** The look [w] is drawn in, as far as its place tells: a built-in card draws a look it doesn't offer as Plain ([WidgetLook.drawnFor]). */
private fun drawnLookOf(w: PlacedWidget): WidgetLook =
    WidgetSource.builtinId(w.source)?.let { w.look.drawnFor(WidgetSource.builtinKind(it), it) } ?: w.look
