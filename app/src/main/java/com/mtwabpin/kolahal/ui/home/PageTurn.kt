// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * How home's pages turn (`home.page-turn`), by its value there ([id]). [shaded]: the pages are drawn by a shader
 * ([TurnShaders]), which needs Android 13. The others only move, turn, fade or clip what is drawn ([PageLook]).
 * [stepsBack]: pages get smaller on the way. That takes its time ([PageTurns.back], [turnTo]): at the pace of a quick
 * swipe the whole screen would shrink and grow again within a quarter of a second.
 */
internal enum class PageTurn(val id: String, val shaded: Boolean = false, val stepsBack: Boolean = false) {
    SLIDE("slide"),
    FADE("fade"),
    COVER("cover"),
    REVEAL("reveal"),
    DEPTH("depth", stepsBack = true),
    ZOOM("zoom", stepsBack = true),
    CUBE("cube", stepsBack = true),
    ROOM("room", stepsBack = true),
    BOOK("book"),
    FLIP("flip", stepsBack = true),
    CAROUSEL("carousel", stepsBack = true),
    ACCORDION("accordion"),
    CURL("curl", shaded = true),
    DISSOLVE("dissolve", shaded = true),
    RIPPLE("ripple", shaded = true),
    CHARACTERS("characters", shaded = true);

    /**
     * Whether it settles slowly ([turnTo]): the turns that step back, and Characters. A cell shows its character for an
     * eighth of the way, which in a quick turn is less than a frame.
     */
    val slow: Boolean get() = stepsBack || this == CHARACTERS

    companion object {
        /** The turn named [id]; [SLIDE] for any other text. */
        fun of(id: String): PageTurn = entries.firstOrNull { it.id == id } ?: SLIDE
    }
}

/**
 * How one page is drawn during a turn. All lengths are in px, and the places are the screen's: 0 is home's left edge.
 *
 * Home's pages are see-through (home's shader or the wallpaper is behind them), so no page hides another: where one
 * covers the other, the one under it is drawn only in what is left, [from] to [to].
 *
 * @property left where the page's left edge is, before the page is scaled and turned.
 * @property pivot the point across the page that it is scaled and turned around, 0 (left) to 1 (right). It is always
 * half way down.
 * @property angle how far it is turned around its vertical axis, in degrees. More than 0: its right side goes away.
 * @property camera how far the eye is from the page, for that.
 * @property shade how dark the page's own drawing gets, 0 to 1.
 * @property corner the radius of its corners.
 * @property edge how dark the shadow is that lies on it at the edge it is cut at, 0 to 1.
 */
internal data class PageLook(
    val left: Float,
    val pivot: Float = 0.5f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val angle: Float = 0f,
    val camera: Float = 0f,
    val alpha: Float = 1f,
    val shade: Float = 0f,
    val corner: Float = 0f,
    val from: Float,
    val to: Float,
    val edge: Float = 0f,
) {
    /** Nothing of the page is seen: it isn't drawn at all. */
    val hidden: Boolean get() = alpha <= 0f || scaleX <= 0f || to <= from

    /** Where the point [x] of a page [width] wide is on the screen, as the layer draws it: scaled, then turned before the eye. */
    fun onScreen(x: Float, width: Float): Float {
        val center = left + pivot * width
        val across = (x - pivot * width) * scaleX
        if (angle == 0f) return center + across
        val eye = camera * scaleX
        val turned = angle * RADIANS
        return center + eye * across * cos(turned) / (eye + across * sin(turned))
    }

    /** The part of the screen that shows the page, from its left to its right; empty (the same twice) when none does. */
    fun shown(width: Float): Pair<Float, Float> {
        if (hidden) return 0f to 0f
        val start = max(onScreen(0f, width), from)
        return start to max(start, min(onScreen(width, width), to))
    }

    /** The same, seen in a mirror: a turn in a right-to-left layout. */
    fun mirrored(width: Float) =
        copy(left = -left, pivot = 1f - pivot, angle = -angle, from = width - to, to = width - from)
}

/** The two pages that a turn is between, and how far it is, 0 to 1: page [from] leaves, page [to] comes. */
internal data class TurnStep(val from: Int, val to: Int, val far: Float) {
    /** Whether home turns to the page after. */
    val forward: Boolean get() = to > from
}

private const val RADIANS = (PI / 180).toFloat()

/** The width the distances of the turns are for. On a wider page they grow with it, so a turn looks the same. */
private const val DRAWN_WIDTH = 360f

/** How strong the shadow at a cut edge is. */
private const val EDGE = 0.35f

/** The math of the turns: what a page's drawing does at a place of the turn. [PageTurns] draws it. */
internal object PageTurnMath {
    /**
     * How the page that is [offset] pages from its settled place (-1 to 1; more than 0: after it) is drawn, on a page
     * [width] px wide where a dp is [dp] px. Null when it is drawn as the pager placed it: a settled page, a page out of
     * sight, and one that only slides. [back]: how much of its step back a turn that has one takes ([PageTurn.stepsBack]),
     * 0 (the pages keep their size) to 1.
     */
    fun look(turn: PageTurn, offset: Float, width: Float, dp: Float, rtl: Boolean = false, back: Float = 1f): PageLook? {
        if (turn == PageTurn.SLIDE || offset == 0f || abs(offset) >= 1f || width <= 0f) return null
        val look = if (offset < 0f) leaving(turn, -offset, width, dp, back) else coming(turn, 1f - offset, width, dp, back)
        return if (rtl) look?.mirrored(width) else look
    }

    /** The step of a turn from page [settled], now at [at] (in pages). A turn over several pages goes page by page. */
    fun step(settled: Int, at: Float): TurnStep = if (at >= settled) floor(at).toInt().let { TurnStep(it, it + 1, at - it) }
    else ceil(at).toInt().let { TurnStep(it, it - 1, it - at) }

    /** The page at the left of the turn, which goes away to the left as [f] goes from 0 to 1. */
    private fun leaving(turn: PageTurn, f: Float, w: Float, dp: Float, back: Float): PageLook? = when (turn) {
        // Gone before the other is far in, so two texts are never read at once.
        PageTurn.FADE -> PageLook(0f, alpha = 1f - smooth(f / 0.7f), from = 0f, to = w)
        PageTurn.COVER -> PageLook(0f, shade = 0.5f * f, from = 0f, to = w * (1f - f), edge = EDGE * smooth(f / 0.15f))
        PageTurn.DEPTH -> PageLook(
            0f, scaleX = 1f - 0.3f * f * back, scaleY = 1f - 0.3f * f * back, alpha = 1f - f.pow(1.6f),
            corner = 28f * dp * smooth(f / 0.2f) * back, from = 0f, to = w * (1f - f),
        )
        PageTurn.CUBE -> cube(f, w, dp, back).let {
            it.copy(left = it.left - w, pivot = 1f, angle = -90f * f, shade = 0.42f * cubeShade(f))
        }
        PageTurn.ROOM -> room(f, w, back).let { it.copy(left = it.left - w, pivot = 1f, angle = 90f * f, shade = roomShade(f)) }
        PageTurn.BOOK -> book(f, w)
        // The back of the card, so nothing of it is seen in the second half.
        PageTurn.FLIP -> if (f >= 0.5f) gone(w) else flip(f, w, dp, back).let { it.copy(angle = -it.angle) }
        PageTurn.ACCORDION -> PageLook(0f, pivot = 0f, scaleX = 1f - f, shade = 0.5f * f, from = 0f, to = w)
        PageTurn.ZOOM -> zoom(-f, f, w, dp, back)
        PageTurn.CAROUSEL -> carousel(-f, f, w, dp, back)
        PageTurn.CURL, PageTurn.DISSOLVE, PageTurn.RIPPLE, PageTurn.CHARACTERS -> inPlace(w)
        PageTurn.SLIDE, PageTurn.REVEAL -> null
    }

    /** The page at the right of the turn, which comes in from the right as [f] goes from 0 to 1. */
    private fun coming(turn: PageTurn, f: Float, w: Float, dp: Float, back: Float): PageLook? = when (turn) {
        PageTurn.FADE -> PageLook(0f, alpha = smooth((f - 0.3f) / 0.7f), from = 0f, to = w)
        PageTurn.REVEAL ->
            PageLook(0f, shade = 0.5f * (1f - f), from = w * (1f - f), to = w, edge = EDGE * smooth((1f - f) / 0.15f))
        PageTurn.CUBE -> cube(f, w, dp, back).let { it.copy(pivot = 0f, angle = 90f * (1f - f), shade = 0.8f * cubeShade(1f - f)) }
        PageTurn.ROOM -> room(f, w, back).let { it.copy(pivot = 0f, angle = -90f * (1f - f), shade = roomShade(1f - f)) }
        // Cut at the edge of the page that turns over it.
        PageTurn.BOOK -> PageLook(
            0f, shade = 0.55f * (1f - f), from = book(f, w).onScreen(w, w).coerceIn(0f, w), to = w,
            edge = EDGE * smooth((1f - f) / 0.15f),
        )
        PageTurn.FLIP -> if (f < 0.5f) gone(w) else flip(1f - f, w, dp, back)
        PageTurn.ACCORDION -> PageLook(0f, pivot = 1f, scaleX = f, shade = 0.5f * (1f - f), from = 0f, to = w)
        PageTurn.ZOOM -> zoom(1f - f, f, w, dp, back)
        PageTurn.CAROUSEL -> carousel(1f - f, f, w, dp, back)
        PageTurn.CURL, PageTurn.DISSOLVE, PageTurn.RIPPLE, PageTurn.CHARACTERS -> inPlace(w)
        PageTurn.SLIDE, PageTurn.COVER, PageTurn.DEPTH -> null
    }

    /** A page that stays where it is settled: its shader does the rest. */
    private fun inPlace(w: Float) = PageLook(0f, from = 0f, to = w)

    private fun gone(w: Float) = PageLook(0f, alpha = 0f, from = 0f, to = w)

    /** Both pages step back, pass, and come forward. [offset]: the page's, in pages. */
    private fun zoom(offset: Float, f: Float, w: Float, dp: Float, back: Float): PageLook {
        val step = back * hill(f) * hill(f)
        val scale = 1f - 0.2f * step
        val apart = (w + 20f * dp * step) * scale
        return PageLook(offset * apart, scaleX = scale, scaleY = scale, corner = 28f * dp * step, from = 0f, to = w)
    }

    /** The edge that the two sides of the cube share, as the page at its right; its other values are both sides'. */
    private fun cube(f: Float, w: Float, dp: Float, back: Float): PageLook {
        val scale = 1f - 0.17f * hill(f) * back
        return PageLook(
            toMiddle((1f - f) * w, scale, w), scaleX = scale, scaleY = scale, camera = w * 1100f / DRAWN_WIDTH,
            corner = 14f * dp * hill(f), from = 0f, to = w,
        )
    }

    /** As [cube], for the corner between two walls. */
    private fun room(f: Float, w: Float, back: Float): PageLook {
        val scale = 1f - 0.3f * hill(f) * back
        return PageLook(
            toMiddle((1f - f) * w, scale, w), scaleX = scale, scaleY = scale, camera = w * 1100f / DRAWN_WIDTH,
            from = 0f, to = w,
        )
    }

    private fun cubeShade(turned: Float) = (1f - cos(turned * PI.toFloat() / 2f)).coerceAtLeast(0f).pow(0.8f)

    private fun roomShade(turned: Float) = 0.55f * sin(turned * PI.toFloat() / 2f).coerceAtLeast(0f).pow(1.5f)

    /** The page that turns on its left edge. Its right edge comes toward the eye, so it is taller than the screen there. */
    private fun book(f: Float, w: Float) = PageLook(
        0f, pivot = 0f, angle = -90f * f.pow(0.75f), camera = w * 1900f / DRAWN_WIDTH, shade = 0.5f * f, from = 0f, to = w,
    )

    /**
     * The side of the card that is seen, [f] (0 to a half) from lying flat. It turns slowly at first and is on its edge
     * only for a moment, so there is always something to see.
     */
    private fun flip(f: Float, w: Float, dp: Float, back: Float): PageLook {
        val scale = 1f - 0.14f * hill(f) * back
        return PageLook(
            0f, scaleX = scale, scaleY = scale, angle = 82f * (2f * f).pow(1.7f), camera = w * 1000f / DRAWN_WIDTH,
            shade = 0.2f * hill(f) * hill(f), corner = 28f * dp * smooth(f / 0.15f), from = 0f, to = w,
        )
    }

    /** Pages on a ring, the one at [offset] turned away from the eye. */
    private fun carousel(offset: Float, f: Float, w: Float, dp: Float, back: Float): PageLook {
        val step = back * hill(f) * hill(f)
        val ring = 415f
        val eye = 1400f
        val turned = offset * 50f
        val near = eye / (eye + ring * (1f - cos(turned * RADIANS)))
        val size = 1f - 0.31f * step
        val across = ring * sin(turned * RADIANS) * near * size * w / DRAWN_WIDTH
        val scale = mix(1f, near * size, step)
        return PageLook(
            // They come together a little after they got smaller: at the same pace they would overlap at first.
            mix(offset * w, across, step * step), scaleX = scale, scaleY = scale, angle = turned * step, camera = w * eye / DRAWN_WIDTH,
            shade = 0.42f * abs(offset) * step, corner = 26f * dp * step, from = 0f, to = w,
        )
    }

    /** 0 at both ends of a turn, 1 in its middle. */
    private fun hill(f: Float) = sin(PI.toFloat() * f).coerceAtLeast(0f)

    /** The place [x] moved toward the middle of the screen, as a drawing scaled by [scale] around it. */
    private fun toMiddle(x: Float, scale: Float, w: Float) = w / 2f + (x - w / 2f) * scale

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
}
