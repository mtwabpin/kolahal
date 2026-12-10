// LAST_UPDATED: [2026-12-10 Thu 15:14]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.Haptics
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.QuickMenu
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The button's size: a regular floating action button. */
private val FAB = 56.dp

/** From the button's centre to the inner ring. A touch closer than this is on the button. */
private val BUTTON_R = 36.dp

/** The inner ring's outer edge, and the outer ring's, before they shrink to fit the log. */
private val INNER_R = 150.dp
private val OUTER_R = 290.dp

/** The space between wedges, and the roundness of their corners. */
private val GAP = 6.dp
private val CORNER = 6.dp

/** How far past either end of the quarter a touch still counts as on its first or last wedge. */
private const val TOLERANCE = (20 * PI / 180).toFloat()
private const val QUARTER = (PI / 2).toFloat()

/** Where a touch is on the quick menu: on the button, a section of the inner ring, a slot of the outer one, or outside. */
internal sealed interface RingHit {
    data object Button : RingHit
    data object Outside : RingHit
    data class Section(val index: Int) : RingHit
    data class Slot(val index: Int) : RingHit
}

/**
 * The quarter ring around the button's [center], in px, fanning from the bottom edge up and away from the corner:
 * to the left of a button on the right ([left] false), to the right of one on the left. An angle (radians) goes from 0,
 * along the bottom, to a quarter turn, straight up.
 */
internal class Ring(val center: Offset, val button: Float, val inner: Float, val outer: Float, val left: Boolean) {
    /**
     * What is at [d] from the centre, with [sections] on the inner ring and [slots] on the outer. With [far], anything
     * past the inner ring in the quarter is on a slot, as a slide reaches for it; otherwise past the outer ring is outside.
     */
    fun hit(d: Offset, sections: Int, slots: Int, far: Boolean): RingHit {
        val r = d.getDistance()
        if (r < button) return RingHit.Button
        val a = atan2(-d.y, if (left) d.x else -d.x)
        if (a < -TOLERANCE || a > QUARTER + TOLERANCE) return RingHit.Outside
        val t = (a / QUARTER).coerceIn(0f, 0.9999f)
        return when {
            r < inner -> RingHit.Section((t * sections).toInt())
            far || r < outer + button / 2 -> RingHit.Slot((t * slots.coerceAtLeast(1)).toInt())
            else -> RingHit.Outside
        }
    }

    /** The point at angle [a] and radius [r]. */
    fun point(a: Float, r: Float): Offset =
        Offset(center.x + (if (left) 1 else -1) * r * cos(a), center.y - r * sin(a))

    /** Angle [a] as a canvas arc counts it: degrees, clockwise from the right. */
    fun degrees(a: Float): Float = (a * 180 / PI).toFloat().let { if (left) -it else 180 + it }

    companion object {
        /**
         * The ring for a log of [size] with the button in its bottom corner, [left] or right, [inset] from the side
         * and [bottom] from the bottom. It shrinks to fit a small log.
         */
        fun of(size: IntSize, left: Boolean, inset: Float, bottom: Float, density: Density): Ring = with(density) {
            val half = FAB.toPx() / 2
            val center = Offset(if (left) inset + half else size.width - inset - half, size.height - bottom - half)
            val room = min(if (left) size.width - center.x else center.x, center.y) - 8.dp.toPx()
            val k = (room / OUTER_R.toPx()).coerceIn(0.5f, 1f)
            Ring(center, BUTTON_R.toPx(), INNER_R.toPx() * k, OUTER_R.toPx() * k, left)
        }
    }
}

/** What the quick menu shows: whether it is [open], its [sections], the chosen one and its page, and a slide's place. */
@Stable
internal class QuickMenuState {
    var open by mutableStateOf(false)
        private set
    var sections by mutableStateOf<List<QuickMenu.Section>>(emptyList())
        private set

    /** The chosen section. It stays chosen for the next opening. */
    var section by mutableIntStateOf(0)
    var page by mutableIntStateOf(0)

    /** While a slide goes on: what is under the finger, and where the finger is from the centre. */
    var hover by mutableStateOf<RingHit?>(null)
    var finger by mutableStateOf<Offset?>(null)

    /** The log's size, set as it is laid out; read only when the ring is worked out, so it never rebuilds anything. */
    var size = IntSize.Zero

    fun open(sections: List<QuickMenu.Section>) {
        this.sections = sections
        if (section !in sections.indices) section = 0
        page = 0
        open = true
    }

    /** Puts [lines] in the Commands section, once they are worked out. */
    fun commands(lines: List<String>) {
        val items = lines.map { QuickMenu.Item(it, it) }.ifEmpty { listOf(QuickMenu.NONE) }
        sections = sections.map { if (it.label == "Commands") it.copy(items = items) else it }
    }

    fun close() {
        open = false
        hover = null
        finger = null
    }

    /** The chosen section's items. */
    val items: List<QuickMenu.Item> get() = sections.getOrNull(section)?.items.orEmpty()

    /** The items on the outer ring now, and whether its last slot is "More…". */
    val shown: Pair<List<QuickMenu.Item>, Boolean>
        get() = items.let { all -> QuickMenu.page(all.size, page).let { (range, more) -> all.slice(range) to more } }

    /** How many slots the outer ring has now. */
    val slots: Int get() = shown.let { (items, more) -> items.size + if (more) 1 else 0 }

    /** The item in [slot], or null for "More…". */
    fun item(slot: Int): QuickMenu.Item? = shown.first.getOrNull(slot)
}

/** What the quick menu does on a tap, a slide and its end. */
private class QuickMenuActions(
    private val state: QuickMenuState,
    private val haptics: Haptics,
    private val sections: () -> List<QuickMenu.Section>,
    private val run: (String) -> Unit,
) {
    fun openMenu() = state.open(sections())

    /** A tap on the open ring at [d] from the centre. */
    fun tap(d: Offset, ring: Ring) {
        when (val hit = ring.hit(d, state.sections.size, state.slots, far = false)) {
            RingHit.Button, RingHit.Outside -> state.close()
            is RingHit.Section -> choose(hit.index)
            is RingHit.Slot -> pick(hit.index)
        }
    }

    /** Chooses section [index]: its items show on the outer ring. */
    fun choose(index: Int) {
        if (index == state.section) return
        state.section = index
        state.page = 0
        haptics.play(Haptic.STEP)
    }

    /** A tap on [slot] of the outer ring: its item runs, or "More…" shows the next items. */
    fun pick(slot: Int) {
        if (slot >= state.slots) return
        val item = state.item(slot)
        if (item == null) {
            state.page++
            haptics.play(Haptic.STEP)
        } else item.line?.let(::runItem)
    }

    private fun runItem(line: String) {
        state.close()
        haptics.play(Haptic.DONE)
        run(line)
    }

    fun slideStart() {
        if (!state.open) openMenu()
        haptics.play(Haptic.LIFT)
    }

    fun slide(d: Offset, ring: Ring) {
        state.finger = d
        val hit = ring.hit(d, state.sections.size, state.slots, far = true)
        val was = state.hover
        when (hit) {
            is RingHit.Section -> choose(hit.index)
            is RingHit.Slot -> if (hit != was) {
                haptics.play(Haptic.STEP)
                // Reaching "More…" shows the next items; it stays under the finger, so leave it and come back for more.
                if (state.item(hit.index) == null && hit.index < state.slots) state.page++
            }
            else -> Unit
        }
        state.hover = hit
    }

    /** The finger lifts at [d]: an item there runs; on the button or outside, the menu closes; elsewhere it stays open. */
    fun slideEnd(d: Offset, ring: Ring) {
        val hit = ring.hit(d, state.sections.size, state.slots, far = true)
        state.hover = null
        state.finger = null
        when (hit) {
            RingHit.Button, RingHit.Outside -> state.close()
            is RingHit.Slot -> state.item(hit.index)?.line?.let(::runItem)
            is RingHit.Section -> Unit
        }
    }
}

/**
 * Lab's quick menu ([com.mtwabpin.kolahal.data.Lab.Feature.QUICK_MENU]), over the log in either home style: a floating
 * button in the bottom corner on the app selector's side, and the ring it opens. A tap opens the ring; a press and a slide
 * opens it at once and picks what the finger lifts on. An item runs as a typed line ([TerminalViewModel.runAsTyped]).
 *
 * The button hides while [covered] (a sheet is open), while the keyboard is up, while the app selector is open, and
 * while a full-screen screen or `decode` shows; an open ring closes then. Closed, only the button is composed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickMenuButton(vm: TerminalViewModel, state: QuickMenuState, covered: Boolean, configVersion: Int) {
    val ime = WindowInsets.isImeVisible
    val selectorOpen by remember { derivedStateOf { vm.selectorFade.floatValue > 0f } }
    val screen by vm.ttyScreen.collectAsStateWithLifecycle()
    val hidden = covered || ime || selectorOpen || screen != null || vm.logDecode.active
    LaunchedEffect(hidden) { if (hidden) state.close() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { state.close() }
    if (hidden && !state.open) return

    val config = vm.config
    val rail = remember(configVersion) { config[Keys.SELECTOR_RAIL] }
    // On the app selector's side; on the right without it.
    val left = remember(configVersion) { rail && config[Keys.SELECTOR_SIDE] == "left" }
    // Just inside the selector's letter strip (36 dp), and just above the prompt.
    val inset = if (rail) 44.dp else 16.dp
    val bottom = 12.dp
    val density = LocalDensity.current
    val haptics = currentHaptics()
    val actions = remember(vm, state, haptics) { QuickMenuActions(state, haptics, vm::quickMenu, vm::runAsTyped) }
    val ring = { with(density) { Ring.of(state.size, left, inset.toPx(), bottom.toPx(), this) } }
    BackHandler(enabled = state.open) { state.close() }
    // Your most used lines are read from the log as the menu opens, off the main thread; until then, the last ones.
    LaunchedEffect(state.open) { if (state.open) state.commands(vm.quickCommands()) }

    GuiTheme {
        Box(Modifier.fillMaxSize().onSizeChanged { state.size = it }) {
            if (state.open) {
                val shownRing = ring()
                RingOverlay(state, shownRing, onTap = { actions.tap(it, shownRing) }, onSection = actions::choose, onSlot = actions::pick)
            }
            val currentRing by rememberUpdatedState(ring)
            Box(
                Modifier
                    .align(if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight)
                    .absolutePadding(left = if (left) inset else 0.dp, right = if (left) 0.dp else inset, bottom = bottom)
                    .pointerInput(actions) {
                        // Press and slide: past the touch slop the ring opens and follows the finger, and the button's
                        // own tap is called off. The touches are taken before the button sees them.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val c = Offset(size.width / 2f, size.height / 2f)
                            var sliding = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (sliding) {
                                        change.consume()
                                        actions.slideEnd(change.position - c, currentRing())
                                    }
                                    break
                                }
                                if (!sliding && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    sliding = true
                                    actions.slideStart()
                                }
                                if (sliding) {
                                    change.consume()
                                    actions.slide(change.position - c, currentRing())
                                }
                            }
                        }
                    },
            ) {
                ToggleFloatingActionButton(
                    checked = state.open,
                    onCheckedChange = { if (it) actions.openMenu() else state.close() },
                ) {
                    val progress = checkedProgress
                    Icon(
                        painterResource(if (progress > 0.5f) R.drawable.ic_close else R.drawable.ic_apps),
                        contentDescription = "Quick menu",
                        modifier = with(ToggleFloatingActionButtonDefaults) { Modifier.animateIcon({ checkedProgress }) },
                    )
                }
            }
        }
    }
}

/** The open ring over the log: the log dimmed, the sections, the chosen one's items, and a slide's chip. */
@Composable
private fun RingOverlay(
    state: QuickMenuState,
    ring: Ring,
    onTap: (Offset) -> Unit,
    onSection: (Int) -> Unit,
    onSlot: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(160)) }
    val onTapNow by rememberUpdatedState(onTap)
    val ringNow by rememberUpdatedState(ring)
    val gap = with(LocalDensity.current) { GAP.toPx() }
    val corner = with(LocalDensity.current) { CORNER.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value }
            .background(colors.scrim.copy(alpha = 0.45f))
            // Every touch here is the menu's: a tap on a wedge chooses or runs it, anywhere else closes the menu.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var up = down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        up = change.position
                        if (!change.pressed) break
                    }
                    onTapNow(up - ringNow.center)
                }
            },
    ) {
        val sections = state.sections
        val items = state.shown.first
        val slots = state.slots
        val hover = state.hover
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 0.85f + 0.15f * appear.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(ring.center.x / size.width, ring.center.y / size.height)
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val n = sections.size.coerceAtLeast(1)
                for (i in sections.indices) {
                    wedge(ring, QUARTER * i / n, QUARTER * (i + 1) / n, ring.button, ring.inner, gap, corner,
                        if (i == state.section) colors.primary else colors.surfaceContainerHigh)
                }
                val m = slots.coerceAtLeast(1)
                for (i in 0 until slots) {
                    wedge(ring, QUARTER * i / m, QUARTER * (i + 1) / m, ring.inner, ring.outer, gap, corner,
                        if (hover == RingHit.Slot(i)) colors.primaryContainer else colors.surfaceContainer)
                }
            }
            val n = sections.size.coerceAtLeast(1)
            sections.forEachIndexed { i, section ->
                val chosen = i == state.section
                val at = ring.point(QUARTER * (i + 0.5f) / n, ring.button + (ring.inner - ring.button) * 0.62f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .centeredAt(at)
                        .clearAndSetSemantics {
                            contentDescription = section.label
                            role = Role.Button
                            onClick(section.label) { onSection(i); true }
                        },
                ) {
                    val tint = if (chosen) colors.onPrimary else colors.onSurface
                    Icon(painterResource(section.icon), null, tint = tint, modifier = Modifier.size(20.dp))
                    Text(
                        section.label,
                        color = tint,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 76.dp),
                    )
                }
            }
            for (i in 0 until slots) {
                val item = items.getOrNull(i)
                val label = item?.label ?: "More…"
                val at = ring.point(QUARTER * (i + 0.5f) / slots, ring.inner + (ring.outer - ring.inner) * 0.55f)
                val color = when {
                    hover == RingHit.Slot(i) -> colors.onPrimaryContainer
                    item != null && item.line == null -> colors.onSurfaceVariant
                    else -> colors.onSurface
                }
                Text(
                    label,
                    color = color,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .centeredAt(at)
                        .widthIn(max = 72.dp)
                        .clearAndSetSemantics {
                            contentDescription = label
                            role = Role.Button
                            onClick(label) { onSlot(i); true }
                        },
                )
            }
        }
        // A slide's chip, above the finger: the line that letting go runs.
        val finger = state.finger
        val line = (hover as? RingHit.Slot)?.let { state.item(it.index)?.line }
        if (finger != null && line != null) {
            val at = ring.center + finger - Offset(0f, with(LocalDensity.current) { 64.dp.toPx() })
            Text(
                line,
                color = colors.inverseOnSurface,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                modifier = Modifier
                    .centeredAt(at, clamp = true)
                    .background(colors.inverseSurface, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Places this so its centre is at [at] in the parent; with [clamp], kept inside the parent's width. It takes no room
 * of its own in the parent's layout.
 */
private fun Modifier.centeredAt(at: Offset, clamp: Boolean = false): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    var x = (at.x - placeable.width / 2f).roundToInt()
    if (clamp) x = x.coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
    val y = (at.y - placeable.height / 2f).roundToInt()
    layout(constraints.minWidth, constraints.minHeight) { placeable.place(x, y) }
}

/**
 * A wedge of the ring from angle [from] to [to] and radius [r0] to [r1], [gap] from its neighbours, its corners rounded
 * by [corner]: the shape is drawn inset by the corner's radius, then stroked with round joins as wide as twice that.
 */
private fun DrawScope.wedge(ring: Ring, from: Float, to: Float, r0: Float, r1: Float, gap: Float, corner: Float, color: Color) {
    val inside = gap / 2 + corner
    val ra = r0 + inside
    val rb = r1 - inside
    if (rb <= ra) return
    val inset = inside / ra
    val a = from + inset
    val b = to - inset
    if (b <= a) return
    val start = ring.degrees(a)
    val end = ring.degrees(b)
    val path = Path().apply {
        arcTo(Rect(ring.center, rb), start, end - start, true)
        arcTo(Rect(ring.center, ra), end, start - end, false)
        close()
    }
    drawPath(path, color)
    drawPath(path, color, style = Stroke(width = corner * 2, join = StrokeJoin.Round))
}
