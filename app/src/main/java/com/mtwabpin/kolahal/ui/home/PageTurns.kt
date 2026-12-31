// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.DefaultCameraDistance
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/**
 * What draws the turns of [pager]'s pages as [turn] says (`home.page-turn`); give it to each page ([turnedBy]). Null while
 * pages only slide: for [PageTurn.SLIDE], with a screen reader on, and for a turn that needs a newer Android.
 * [animated]: false while Android's Remove animations is on, and pages slide then too.
 */
@Composable
internal fun rememberPageTurns(
    pager: PagerState,
    turn: PageTurn,
    animated: () -> Boolean = ValueAnimator::areAnimatorsEnabled,
): PageTurns? {
    val spoken = rememberScreenReader()
    if (turn == PageTurn.SLIDE || spoken || turn.shaded && !Shaders.supported) return null
    val dark = Term.bg.luminance() < 0.5f
    val turns = remember(pager, turn, dark) { PageTurns(pager, turn, dark, animated) }
    LaunchedEffect(turns) { turns.follow() }
    if (turn.shaded && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) CompileTurn(turns)
    return turns
}

/** Compiles the shader of [turns] and gives it the theme, again when that changes. Until it is there, pages slide. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun CompileTurn(turns: PageTurns) {
    val context = LocalContext.current.applicationContext
    val turn = turns.turn
    val look = TurnShaders.Look(
        density = LocalDensity.current.density,
        rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
        dark = turns.dark,
        ground = Term.bg.toArgb(),
        paper = Term.surface.toArgb(),
        // The print on the paper is text; a character on its way is the prompt's color.
        ink = (if (turn == PageTurn.CURL) Term.fg else Term.prompt).toArgb(),
        glow = Term.prompt.toArgb(),
        metrics = if (turn == PageTurn.CHARACTERS) rememberTtyGrid().metrics else null,
    )
    LaunchedEffect(turns, turns.failed) {
        turns.failed?.let { Shaders.reportTurn(context, turn.id, it) }
    }
    LaunchedEffect(turns, look) {
        val shader = withContext(Dispatchers.IO) {
            try {
                TurnShaders.compile(turn)
            } catch (e: RuntimeException) {
                turns.fail(e)
                null
            }
        } ?: return@LaunchedEffect
        try {
            TurnShaders.prepare(shader, look)
            turns.shader = shader
        } catch (e: RuntimeException) {
            turns.fail(e)
        }
    }
}

/** The turns of [pager]'s pages, as [turn] draws them. It only draws: where the pager has a page, it takes its touches. */
@Stable
internal class PageTurns(
    private val pager: PagerState,
    val turn: PageTurn,
    val dark: Boolean,
    private val animated: () -> Boolean,
) {
    /** The turn's compiled shader ([RuntimeShader]), once it is there. */
    var shader: Any? by mutableStateOf(null)

    /** Why the turn's shader can't be drawn on this phone. Pages slide from then on. */
    var failed: String? by mutableStateOf(null)
        private set

    /**
     * How much of its step back a turn takes ([PageTurn.stepsBack]), 0 to 1. It grows with the time since the turn began,
     * not with the finger: pages get a little smaller in a quick swipe, and all the way in a slow one.
     */
    var back by mutableFloatStateOf(0f)
        private set

    /** The page home was settled on last: a turn starts there. */
    private var settled = pager.currentPage

    /** Where the finger went down that turns the page now, in the pager. Null when no finger does. */
    private var finger: Offset? = null

    /** How many pages are drawn through a layer of this now. None at rest. For tests. */
    var layers = 0
        internal set

    fun fail(e: RuntimeException) {
        failed = e.message ?: "it can't be drawn"
    }

    /** A drag across the pages starts at [at]. One that takes over a turn on its way changes nothing. */
    fun touched(at: Offset) {
        if (atRest) finger = at
    }

    private val atRest: Boolean get() = abs(pager.currentPageOffsetFraction) < AT_REST

    /** Follows the page home is settled on, until it is cancelled. */
    suspend fun follow() = snapshotFlow { if (atRest) pager.currentPage else null }.collectLatest { page ->
        if (page == null) {
            if (turn.stepsBack) animate(back, 1f, animationSpec = tween(STEP_BACK)) { value, _ -> back = value }
            return@collectLatest
        }
        settled = page
        finger = null
        back = 0f
    }

    /** How far [page] is from its settled place, in px, on pages [width] px wide: as the pager places it, in whole px. */
    fun placed(page: Int, width: Float): Int =
        ((page - pager.currentPage) * width).roundToInt() - (pager.currentPageOffsetFraction * width).roundToInt()

    /** How [page] is drawn now ([PageTurnMath.look]). Null: as the pager placed it. */
    fun look(page: Int, width: Float, density: Float, rtl: Boolean): PageLook? {
        // Before the checks: what reads this must hear of the next move also while pages slide.
        val offset = if (width > 0f) placed(page, width) / width else 0f
        if (failed != null || turn.shaded && shader == null || !animated()) return null
        return PageTurnMath.look(turn, offset, width, density, rtl, if (turn.stepsBack) back else 1f)
    }

    /** What the turn's shader draws over [page] now. Null for a turn without one, and when it can't be drawn. */
    fun effect(page: Int, size: Size, rtl: Boolean): RenderEffect? {
        val program = shader ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val at = pager.currentPage + pager.currentPageOffsetFraction
        // The paper is always the page at the left, in both directions: counted from page 0, every turn goes to the page after.
        val step = PageTurnMath.step(if (turn == PageTurn.CURL) 0 else settled, at)
        // Without a finger, from the middle of the edge that the page comes from.
        val from = finger ?: Offset(if (step.forward != rtl) size.width else 0f, size.height / 2f)
        return try {
            TurnShaders.effect(program as RuntimeShader, step, page == step.to, size.width, size.height, from.x, from.y)
                .asComposeRenderEffect()
        } catch (e: RuntimeException) {
            fail(e)
            null
        }
    }

    private companion object {
        /** Less than half a px of any phone's page, in pages. */
        const val AT_REST = 0.0002f

        /** How long a step back takes, in milliseconds. */
        const val STEP_BACK = 450
    }
}

/** How quickly a slow turn ([PageTurn.slow]) settles, as a spring's stiffness: in about half a second. The others take half of that. */
private const val CALM = 150f

/**
 * Turns to [page], at the pace that suits [turns]. [speed]: how fast the finger that let go moved the pages, in px a
 * second, more than 0 toward the page after. A slow turn goes on from it, as it would seem to stop for a moment; the
 * others are too quick for that to be seen.
 */
internal suspend fun PagerState.turnTo(page: Int, turns: PageTurns?, speed: Float = 0f) {
    if (turns?.turn?.slow != true) return animateScrollToPage(page)
    val way = (page - currentPage - currentPageOffsetFraction) * (layoutInfo.pageSize + layoutInfo.pageSpacing)
    if (speed == 0f || abs(way) > layoutInfo.pageSize) return animateScrollToPage(page, animationSpec = spring(stiffness = CALM))
    // Faster than this it would go past the page.
    val most = sqrt(CALM) * abs(way)
    scroll {
        updateTargetPage(page)
        var gone = 0f
        animate(0f, way, speed.coerceIn(-most, most), spring(stiffness = CALM)) { at, _ -> gone += scrollBy(at - gone) }
    }
}

/** Draws this page, [page] of the pager, as [turns] says while home turns. At rest it adds nothing, no layer either. */
internal fun Modifier.turnedBy(turns: PageTurns?, page: Int): Modifier =
    if (turns == null) this else this then PageTurnElement(turns, page)

private data class PageTurnElement(val turns: PageTurns, val page: Int) : ModifierNodeElement<PageTurnNode>() {
    override fun create() = PageTurnNode(turns, page)

    override fun update(node: PageTurnNode) = node.show(turns, page)
}

/**
 * Draws a page in a layer while it turns. Only the drawing moves: the page stays where the pager placed it, so touches,
 * the keyboard and a card that asks where it is find it there, as with pages that slide.
 *
 * The page's own content gets a plain layer for that time too. Each frame of a turn then draws that layer again, and not
 * every line of the page.
 */
private class PageTurnNode(private var turns: PageTurns, private var page: Int) :
    Modifier.Node(), LayoutModifierNode, DrawModifierNode {

    private var layer: GraphicsLayer? = null

    /** Whether the page is drawn another way than the pager placed it. It changes twice in a turn, not in each frame. */
    private var turning = turningOf(turns, page)

    private fun turningOf(turns: PageTurns, page: Int): State<Boolean> =
        derivedStateOf { turns.look(page, WHOLE, 1f, rtl = false) != null }

    fun show(turns: PageTurns, page: Int) {
        release()
        this.turns = turns
        this.page = page
        turning = turningOf(turns, page)
    }

    override fun onDetach() = release()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val content = measurable.measure(constraints)
        return layout(content.width, content.height) {
            if (turning.value) content.placeWithLayer(0, 0) else content.place(0, 0)
        }
    }

    override fun ContentDrawScope.draw() {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val look = turns.look(page, size.width, density, rtl)
        val effect = if (look != null && turns.turn.shaded) turns.effect(page, size, rtl) else null
        if (look == null || turns.turn.shaded && effect == null) {
            release()
            drawContent()
            return
        }
        if (look.hidden) return
        val drawn = layer ?: requireGraphicsContext().createGraphicsLayer().also {
            layer = it
            turns.layers++
        }
        drawn.record { this@draw.drawContent() }
        val placed = turns.placed(page, size.width).let { if (rtl) -it else it }
        val shade = if (turns.dark) 1f else IN_LIGHT
        drawn.show(look, placed.toFloat(), size, shade)
        drawn.renderEffect = effect
        clipRect(left = look.from - placed, right = look.to - placed) {
            drawLayer(drawn)
            if (look.edge > 0f) drawEdge(look, placed.toFloat(), shade)
        }
    }

    private fun GraphicsLayer.show(look: PageLook, placed: Float, whole: Size, shade: Float) {
        translationX = look.left - placed
        pivotOffset = Offset(look.pivot * whole.width, whole.height / 2f)
        scaleX = look.scaleX
        scaleY = look.scaleY
        rotationY = look.angle
        // Android turns a page after it scaled it, so the eye comes nearer by as much.
        cameraDistance = if (look.angle == 0f) DefaultCameraDistance else look.camera * look.scaleX / CAMERA_UNIT
        alpha = look.alpha
        // Only what the page draws gets darker, not what shows through it.
        colorFilter =
            if (look.shade > 0f) ColorFilter.tint(Color.Black.copy(alpha = min(look.shade * shade, 1f)), BlendMode.SrcAtop) else null
        clip = look.corner > 0f
        if (look.corner > 0f) setRoundRectOutline(cornerRadius = look.corner)
    }

    /** The soft shadow that the page over this one throws on it, from the edge this one is cut at. */
    private fun DrawScope.drawEdge(look: PageLook, placed: Float, shade: Float) {
        val wide = EDGE_WIDTH.toPx()
        val atLeft = look.from > 0f
        val start = (if (atLeft) look.from else look.to) - placed
        val end = if (atLeft) start + wide else start - wide
        drawRect(
            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = look.edge * shade), Color.Transparent), startX = start, endX = end),
            topLeft = Offset(min(start, end), 0f),
            size = Size(wide, size.height),
        )
    }

    private fun release() {
        val old = layer ?: return
        requireGraphicsContext().releaseGraphicsLayer(old)
        turns.layers--
        layer = null
    }

    private companion object {
        /** A page's width for [turning], where only whether it turns counts: finer than any screen's px. */
        const val WHOLE = 10_000f

        /** A layer's camera distance is in units of so many px. */
        const val CAMERA_UNIT = 72f

        /** How much weaker the shades are on a light theme, where the same black looks darker. */
        const val IN_LIGHT = 0.55f

        val EDGE_WIDTH = 24.dp
    }
}
