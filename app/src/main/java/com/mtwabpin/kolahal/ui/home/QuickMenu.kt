// LAST_UPDATED: [2026-12-22 Tue 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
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
import com.mtwabpin.kolahal.ui.growIn
import com.mtwabpin.kolahal.ui.shrinkAway
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The button's size: a regular floating action button. */
private val FAB = 56.dp

/** From the button's centre to the inner ring. A touch closer than this is on the button. */
private val BUTTON_R = 38.dp

/** The inner ring's outer edge, and the outer ring's, before they shrink to fit the log. */
private val INNER_R = 186.dp
private val OUTER_R = 296.dp

/** The space between wedges, the roundness of their corners, and how far a label keeps from its wedge's edges. */
private val GAP = 4.dp
private val CORNER = 10.dp
private val PAD = 3.dp

/** A section's icon on the inner ring, and the space between it and its label. */
private val ICON = 20.dp
private val ICON_GAP = 2.dp

/** The room a typical label of the outer ring takes, with its margins: it sets how the slots share the turn ([Ring.edges]). */
private val WORD = 54.dp
private val LINE = 26.dp

/** How far past either end of the quarter a touch still counts as on its first or last wedge. */
private const val TOLERANCE = (20 * PI / 180).toFloat()
private const val QUARTER = (PI / 2).toFloat()

/** How many radii, and how many angles, [Ring.fit] tries across a wedge. */
private const val STEPS = 32
private const val TURNS = 16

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
 * along the bottom, to a quarter turn, straight up. [word] and [line] are the size of a typical label, which sets how
 * the outer ring shares the turn among its slots ([edges]).
 */
internal class Ring(
    val center: Offset,
    val button: Float,
    val inner: Float,
    val outer: Float,
    val left: Boolean,
    val word: Float = 0f,
    val line: Float = 0f,
) {
    /**
     * What is at [d] from the centre, with [sections] on the inner ring and [slots] on the outer, placed by the chosen
     * [section] ([slots]). With [far], anything past the inner ring in the quarter is on a slot, as a slide reaches for
     * it; otherwise past the outer ring is outside. The part of the quarter a short list leaves empty is outside.
     */
    fun hit(d: Offset, sections: Int, section: Int, slots: Int, far: Boolean): RingHit {
        val r = d.getDistance()
        if (r < button) return RingHit.Button
        val a = atan2(-d.y, if (left) d.x else -d.x)
        if (a < -TOLERANCE || a > QUARTER + TOLERANCE) return RingHit.Outside
        val t = (a / QUARTER).coerceIn(0f, 0.9999f)
        return when {
            r < inner -> RingHit.Section((t * sections).toInt())
            far || r < outer + button / 2 -> {
                val e = slots(slots, section, sections)
                val at = t * QUARTER
                if (at < e.first() || at >= e.last()) RingHit.Outside
                else RingHit.Slot((1 until e.size - 1).count { e[it] <= at })
            }
            else -> RingHit.Outside
        }
    }

    /**
     * The angles where the outer ring's [n] slots meet. They are slots of a full ring ([edges] of
     * [QuickMenu.MAX_ITEMS]), so a short list keeps wedges of the usual size: the run of them nearest the chosen
     * [section] of [sections], the rest of the quarter left empty.
     */
    fun slots(n: Int, section: Int, sections: Int): FloatArray {
        val full = QuickMenu.MAX_ITEMS
        val k = n.coerceIn(1, full)
        val middle = (section + 0.5f) / sections.coerceAtLeast(1) * full
        val start = (middle - k / 2f).roundToInt().coerceIn(0, full - k)
        return edges(full).copyOfRange(start, start + k + 1)
    }

    /**
     * The angles where [n] slots meet across the quarter. A level label takes more of the turn near the top, where the
     * slots stand upright, than near the bottom, where they lie flat: each slot gets a share by what a typical label
     * needs at its place, half of it evenly, so the slots still look alike.
     */
    fun edges(n: Int): FloatArray {
        val e = FloatArray(n + 1) { QUARTER * it / n }
        if (n < 2 || word <= 0f) return e
        repeat(6) {
            val need = FloatArray(n) { i -> ((e[i] + e[i + 1]) / 2).let { a -> word * sin(a) + line * cos(a) } }
            val mean = need.average().toFloat()
            val share = FloatArray(n) { 1 + need[it] / mean }
            val total = share.sum()
            for (i in 1 until n) e[i] = e[i - 1] + QUARTER * share[i - 1] / total
        }
        return e
    }

    /** The point at angle [a] and radius [r]. */
    fun point(a: Float, r: Float): Offset =
        Offset(center.x + (if (left) 1 else -1) * r * cos(a), center.y - r * sin(a))

    /** Angle [a] as a canvas arc counts it: degrees, clockwise from the right. */
    fun degrees(a: Float): Float = (a * 180 / PI).toFloat().let { if (left) -it else 180 + it }

    /**
     * Where a level box [w] by [h] px fits in the wedge from angle [from] to [to] and radius [r0] to [r1], [margin]
     * inside its edges, with a narrower box [topW] by [topH] (an icon) stacked on it: the stack's centre nearest the
     * wedge's middle, or null if it fits nowhere.
     */
    fun fit(from: Float, to: Float, r0: Float, r1: Float, w: Float, h: Float, margin: Float, topW: Float = 0f, topH: Float = 0f): Offset? {
        val mid = (from + to) / 2
        val middle = (r0 + r1) / 2
        val mx = middle * cos(mid)
        val my = middle * sin(mid)
        val stack = h + topH
        var best: Offset? = null
        var bestD = Float.MAX_VALUE
        for (j in 0..TURNS) {
            val a = from + (to - from) * j / TURNS
            for (i in 0..STEPS) {
                val r = r0 + (r1 - r0) * i / STEPS
                val dx = r * cos(a) - mx
                val dy = r * sin(a) - my
                val d = dx * dx + dy * dy
                if (d >= bestD) continue
                val holds = inside(from, to, r0, r1, a, r, w, h, (h - stack) / 2, margin) &&
                    (topH == 0f || inside(from, to, r0, r1, a, r, topW, topH, (stack - topH) / 2, margin))
                if (holds) {
                    bestD = d
                    best = point(a, r)
                }
            }
        }
        return best
    }

    /** The widest level box [h] px high that fits in that wedge, centred on its middle line: its width, and its centre. */
    fun widest(from: Float, to: Float, r0: Float, r1: Float, h: Float, margin: Float): Pair<Float, Offset> {
        val a = (from + to) / 2
        var bestW = 0f
        var bestR = (r0 + r1) / 2
        for (i in 0..STEPS) {
            val r = r0 + (r1 - r0) * i / STEPS
            if (!inside(from, to, r0, r1, a, r, 0f, h, 0f, margin)) continue
            var lo = 0f
            var hi = 2 * r1
            repeat(18) {
                val w = (lo + hi) / 2
                if (inside(from, to, r0, r1, a, r, w, h, 0f, margin)) lo = w else hi = w
            }
            if (lo > bestW) {
                bestW = lo
                bestR = r
            }
        }
        return bestW to point(a, bestR)
    }

    /**
     * Whether a level box [w] by [h] px, centred [dy] px above the point at angle [a] and radius [r], is [margin] inside
     * the wedge from [from] to [to] and [r0] to [r1]. Worked out with the corner on the right, x away from it and y up;
     * a level box is the same mirrored. The wedge's sides and outer arc hold the box when they hold its corners; the
     * inner arc, when the box's nearest point to the centre is past it.
     */
    private fun inside(from: Float, to: Float, r0: Float, r1: Float, a: Float, r: Float, w: Float, h: Float, dy: Float, margin: Float): Boolean {
        val cx = r * cos(a)
        val cy = r * sin(a) + dy
        val x0 = cx - w / 2
        val x1 = cx + w / 2
        val y0 = cy - h / 2
        val y1 = cy + h / 2
        val outer = r1 - margin
        val sf = sin(from)
        val cf = cos(from)
        val st = sin(to)
        val ct = cos(to)
        for (x in floatArrayOf(x0, x1)) for (y in floatArrayOf(y0, y1)) {
            if (x * x + y * y > outer * outer) return false
            if (y * cf - x * sf < margin || x * st - y * ct < margin) return false
        }
        val nx = 0f.coerceIn(x0, x1)
        val ny = 0f.coerceIn(y0, y1)
        return nx * nx + ny * ny >= (r0 + margin) * (r0 + margin)
    }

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
            Ring(center, BUTTON_R.toPx(), INNER_R.toPx() * k, OUTER_R.toPx() * k, left, WORD.toPx(), LINE.toPx())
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
        when (val hit = ring.hit(d, state.sections.size, state.section, state.slots, far = false)) {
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
        val hit = ring.hit(d, state.sections.size, state.section, state.slots, far = true)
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
        val hit = ring.hit(d, state.sections.size, state.section, state.slots, far = true)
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
 * The button hides while [covered] (a sheet is open, or the log's notice shows, whose Undo it would cover), while the
 * keyboard is up, while the app selector is open, and while a full-screen screen or `decode` shows; an open ring closes
 * then. Closed, only the button is composed.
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
    // The button grows out of its corner as it shows and shrinks back into it as it hides. The ring fades and
    // grows from the button as it opens, and plays that back, quicker, as it closes.
    val fab = remember { MutableTransitionState(!hidden) }
    fab.targetState = !hidden || state.open
    val appear = remember { Animatable(0f) }
    LaunchedEffect(state.open) { appear.animateTo(if (state.open) 1f else 0f, tween(if (state.open) 160 else 100)) }
    val ringShown by remember { derivedStateOf { appear.value > 0f } }
    // Gone and still: only what is above is composed.
    if (!fab.targetState && fab.isIdle && !fab.currentState && !state.open && !ringShown) return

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
            if (state.open || ringShown) {
                val shownRing = ring()
                // While it closes, its touches do nothing more.
                RingOverlay(
                    state,
                    shownRing,
                    appear,
                    onTap = { if (state.open) actions.tap(it, shownRing) },
                    onSection = { if (state.open) actions.choose(it) },
                    onSlot = { if (state.open) actions.pick(it) },
                )
            }
            val currentRing by rememberUpdatedState(ring)
            val corner = TransformOrigin(if (left) 0f else 1f, 1f)
            AnimatedVisibility(
                visibleState = fab,
                modifier = Modifier
                    .align(if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight)
                    .absolutePadding(left = if (left) inset else 0.dp, right = if (left) 0.dp else inset, bottom = bottom),
                enter = growIn(corner),
                exit = shrinkAway(corner),
            ) {
                Box(
                    Modifier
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
}

/** The open ring over the log: the log dimmed, the sections, the chosen one's items, and a slide's chip. */
@Composable
private fun RingOverlay(
    state: QuickMenuState,
    ring: Ring,
    /** How far the ring has come in: 0 closed, 1 open. */
    appear: Animatable<Float, AnimationVector1D>,
    onTap: (Offset) -> Unit,
    onSection: (Int) -> Unit,
    onSlot: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val onTapNow by rememberUpdatedState(onTap)
    val ringNow by rememberUpdatedState(ring)
    val gap = with(density) { GAP.toPx() }
    val corner = with(density) { CORNER.toPx() }
    val margin = with(density) { (GAP / 2 + PAD).toPx() }
    val sections = state.sections
    // While home is scrambled, the ring and a slide's chip show no words of yours.
    val shown = state.shown.first
    val chosen = sections.getOrNull(state.section)?.label.orEmpty()
    val scramble = LocalScramble.current
    val items = remember(shown, chosen, scramble) {
        if (scramble == null) shown else shown.mapIndexed { i, item -> scrambledItem(item, chosen, i, scramble) }
    }
    val slots = state.slots
    val hover = state.hover
    val slotLabels = (0 until slots).map { items.getOrNull(it)?.label ?: "More…" }
    // Labels sit level, each as large as its wedge holds it whole: worked out again only when the ring or its words change.
    val measurer = rememberTextMeasurer()
    val styles = remember(type) {
        listOf(type.labelMedium, type.labelSmall).map { it.copy(textAlign = TextAlign.Center, lineBreak = LineBreak.Heading) }
    }
    val key = listOf(ring.center, ring.button, ring.inner, ring.outer, ring.left, styles, density)
    val sectionPlaces = remember(key, sections.map { it.short }) {
        val icon = with(density) { Size(ICON.toPx(), (ICON + ICON_GAP).toPx()) }
        placeLabels(measurer, ring, sections.map { it.short }, styles, even(sections.size), ring.button, ring.inner, margin, icon)
    }
    val slotPlaces = remember(key, slotLabels, state.section, sections.size) {
        placeLabels(measurer, ring, slotLabels, styles, ring.slots(slots, state.section, sections.size), ring.inner, ring.outer, margin, null)
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value }
            // The log fades toward the background, light or dark, so the ring stands out as draft A draws it.
            .background(colors.surface.copy(alpha = 0.84f))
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
                val e = even(sections.size)
                for (i in sections.indices) {
                    wedge(ring, e[i], e[i + 1], ring.button, ring.inner, gap, corner,
                        if (i == state.section) colors.primary else colors.surfaceContainerHighest)
                }
                val o = ring.slots(slots, state.section, sections.size)
                for (i in 0 until slots) {
                    wedge(ring, o[i], o[i + 1], ring.inner, ring.outer, gap, corner,
                        if (hover == RingHit.Slot(i)) colors.primary else colors.surfaceContainerHigh)
                }
            }
            sections.forEachIndexed { i, section ->
                val place = sectionPlaces.getOrNull(i) ?: return@forEachIndexed
                val tint = if (i == state.section) colors.onPrimary else colors.onSurface
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .centeredAt(place.center)
                        .clearAndSetSemantics {
                            contentDescription = section.label
                            role = Role.Button
                            // Which section the outer ring shows, for a screen reader.
                            selected = i == state.section
                            onClick(section.label) { onSection(i); true }
                        },
                ) {
                    if (place.icon) {
                        Icon(painterResource(section.icon), null, tint = tint, modifier = Modifier.size(ICON))
                        Spacer(Modifier.height(ICON_GAP))
                    }
                    PlacedText(section.short, place, tint)
                }
            }
            for (i in 0 until slots) {
                val place = slotPlaces.getOrNull(i) ?: continue
                val item = items.getOrNull(i)
                val label = slotLabels[i]
                val color = when {
                    hover == RingHit.Slot(i) -> colors.onPrimary
                    item == null -> colors.primary
                    item.line == null -> colors.onSurfaceVariant
                    else -> colors.onSurface
                }
                PlacedText(
                    label,
                    place,
                    color,
                    Modifier
                        .centeredAt(place.center)
                        .clearAndSetSemantics {
                            contentDescription = label
                            role = Role.Button
                            onClick(label) { onSlot(i); true }
                        },
                )
            }
        }
        // A slide's chip, above the finger: the line that letting go runs, in the terminal's font.
        val finger = state.finger
        val line = (hover as? RingHit.Slot)?.let { items.getOrNull(it.index)?.line }
        if (finger != null && line != null) {
            val at = ring.center + finger - Offset(0f, with(density) { 72.dp.toPx() })
            val shape = RoundedCornerShape(50)
            Text(
                line,
                color = colors.primary,
                style = type.labelLarge.copy(fontFamily = Term.fontFamily),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .centeredAt(at, clamp = true)
                    .widthIn(max = 280.dp)
                    .background(colors.surfaceContainerHighest, shape)
                    .border(1.dp, colors.primary, shape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** A label as [placeLabels] placed it: its words in its style, on its lines, centred in its width. */
@Composable
private fun PlacedText(text: String, place: Placed, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        style = place.style,
        maxLines = place.lines,
        softWrap = place.lines > 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.width(with(LocalDensity.current) { place.width.toDp() }),
    )
}

/** The angles where [n] even wedges meet across the quarter. */
private fun even(n: Int): FloatArray = n.coerceAtLeast(1).let { m -> FloatArray(m + 1) { QUARTER * it / m } }

/** Where a label goes on the ring: its [center], the [width] it is laid out in, its [style] and [lines], and whether an [icon] shows above it. */
private class Placed(val center: Offset, val width: Float, val style: TextStyle, val lines: Int, val icon: Boolean)

/**
 * Places [texts] one to a wedge, the wedges meeting at [edges] (angles), from radius [r0] to [r1], [margin] inside each
 * wedge's edges. All take the first of [styles] in which each fits whole, on one line or, for words without an [icon],
 * two. With [icon] (its width, and its height with the space under it), each sits under its icon. A text that fits in
 * no style shows in the last one, without its icon if it must, and cut short if even that fails.
 */
private fun placeLabels(
    measurer: TextMeasurer,
    ring: Ring,
    texts: List<String>,
    styles: List<TextStyle>,
    edges: FloatArray,
    r0: Float,
    r1: Float,
    margin: Float,
    icon: Size?,
): List<Placed> {
    fun place(i: Int, style: TextStyle, icon: Size?): Placed? {
        val from = edges[i]
        val to = edges[i + 1]
        val text = texts[i]
        val one = measurer.measure(text, style, softWrap = false, maxLines = 1)
        val w = one.size.width.toFloat() + 1
        val h = one.size.height.toFloat()
        ring.fit(from, to, r0, r1, w, h, margin, icon?.width ?: 0f, icon?.height ?: 0f)
            ?.let { return Placed(it, w, style, 1, icon != null) }
        val words = text.trim().split(' ').filter { it.isNotEmpty() }
        if (icon != null || words.size < 2) return null
        val room = ring.widest(from, to, r0, r1, 2 * h, margin).first
        if (words.any { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width + 1 > room }) return null
        val two = measurer.measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = room.toInt()))
        if (two.hasVisualOverflow) return null
        val tw = (0 until two.lineCount).maxOf { two.getLineRight(it) - two.getLineLeft(it) } + 1
        return ring.fit(from, to, r0, r1, tw, two.size.height.toFloat(), margin)?.let { Placed(it, room.toInt().toFloat(), style, 2, false) }
    }
    for (style in styles) {
        val all = texts.indices.mapNotNull { place(it, style, icon) }
        if (all.size == texts.size) return all
    }
    val last = styles.last()
    return texts.indices.map { i ->
        place(i, last, icon) ?: place(i, last, null) ?: run {
            val h = measurer.measure(texts[i], last, softWrap = false, maxLines = 1).size.height.toFloat()
            val (w, at) = ring.widest(edges[i], edges[i + 1], r0, r1, h, margin)
            Placed(at, w, last, 1, false)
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
 * Its sides run parallel to the wedge's edges, so the gaps between wedges are as wide all along; where they meet
 * before the inner arc, the wedge ends in a rounded point.
 */
private fun DrawScope.wedge(ring: Ring, from: Float, to: Float, r0: Float, r1: Float, gap: Float, corner: Float, color: Color) {
    val d = gap / 2 + corner
    val ra = r0 + d
    val rb = r1 - d
    if (rb <= ra) return
    val ob = asin(d / rb)
    if (to - from <= 2 * ob) return
    // Where the two sides meet, on the wedge's middle line.
    val apex = d / sin((to - from) / 2)
    if (apex >= rb) return
    val path = Path().apply {
        val start = ring.degrees(from + ob)
        arcTo(Rect(ring.center, rb), start, ring.degrees(to - ob) - start, true)
        if (ra > apex) {
            val oa = asin(d / ra)
            val end = ring.degrees(to - oa)
            arcTo(Rect(ring.center, ra), end, ring.degrees(from + oa) - end, false)
        } else {
            ring.point((from + to) / 2, apex).let { lineTo(it.x, it.y) }
        }
        close()
    }
    drawPath(path, color)
    drawPath(path, color, style = Stroke(width = corner * 2, join = StrokeJoin.Round))
}
