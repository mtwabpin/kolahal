// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// The pictures of the pages with nothing to list ([EmptyPage]): a few loose shapes on a round ground, with no frame,
// drawn from the theme's colors. Each has one shape in the accent color, and an outline of its own.

/** What a picture's shape is painted with ([EmptyTones]). */
internal enum class EmptyTone {
    /** The round ground behind the shapes. */
    GROUND,

    /** A shape at the back. */
    SOFT,

    /** The picture's main shape. */
    BODY,

    /** The page's own color, for the lines and holes cut into a shape. */
    CUT,

    /** The accent color, once in a picture. */
    ACCENT,
}

/** A picture's colors, from the theme's: one for each [EmptyTone]. */
internal data class EmptyTones(val ground: Color, val soft: Color, val body: Color, val cut: Color, val accent: Color) {
    fun of(tone: EmptyTone): Color = when (tone) {
        EmptyTone.GROUND -> ground
        EmptyTone.SOFT -> soft
        EmptyTone.BODY -> body
        EmptyTone.CUT -> cut
        EmptyTone.ACCENT -> accent
    }

    companion object {
        /**
         * The tones on a page of [surface]: its color mixed with the text's ([ink]), and [accent]. On a light page
         * they take more of the text's color, because the same step from the page shows less there.
         */
        fun on(surface: Color, ink: Color, accent: Color): EmptyTones {
            val dark = surface.luminance() < 0.5f
            fun tone(onDark: Float, onLight: Float) = mix(surface, ink, if (dark) onDark else onLight)
            return EmptyTones(
                ground = tone(0.10f, 0.13f),
                soft = tone(0.22f, 0.30f),
                body = tone(0.40f, 0.52f),
                cut = surface,
                accent = accent,
            )
        }

        private fun mix(a: Color, b: Color, share: Float) = Color(
            red = a.red + (b.red - a.red) * share,
            green = a.green + (b.green - a.green) * share,
            blue = a.blue + (b.blue - a.blue) * share,
        )
    }
}

/** One shape of a picture, in its [EmptyPicture.WIDTH] by [EmptyPicture.HEIGHT] box. */
internal sealed interface EmptyShape {
    val tone: EmptyTone

    data class Disc(val x: Float, val y: Float, val r: Float, override val tone: EmptyTone) : EmptyShape

    /** A rectangle with corners of [r], turned by [turn] degrees about its center. */
    data class Block(
        val x: Float, val y: Float, val w: Float, val h: Float, val r: Float,
        override val tone: EmptyTone, val turn: Float = 0f,
    ) : EmptyShape

    /** An outline in SVG path data: filled, or with a [stroke] a line that wide with round ends. */
    data class Outline(val path: String, override val tone: EmptyTone, val stroke: Float? = null) : EmptyShape
}

/** The picture of each empty page, as [shapes] from back to front, over the round ground. */
internal enum class EmptyPicture(build: MutableList<EmptyShape>.() -> Unit) {
    /** Cards of three sizes, one with a +. */
    WIDGETS({
        block(54, 20, 132, 46, 16, EmptyTone.BODY)
        line("M72 37H112M72 50H96", 6, EmptyTone.CUT)
        block(54, 74, 62, 56, 16, EmptyTone.SOFT)
        disc(155, 102, 29, EmptyTone.ACCENT)
        line("M144 102H166M155 91V113", 6, EmptyTone.CUT)
    }),

    /** The sun over still water: nothing went wrong, nothing is left to read. */
    CALM({
        disc(120, 72, 29, EmptyTone.ACCENT)
        block(62, 82, 116, 12, 6, EmptyTone.BODY)
        block(80, 100, 80, 12, 6, EmptyTone.BODY)
        block(100, 118, 40, 12, 6, EmptyTone.BODY)
        block(32, 36, 60, 18, 9, EmptyTone.SOFT)
        block(156, 50, 46, 16, 8, EmptyTone.SOFT)
    }),

    /** Three rows with their check boxes. */
    TODO({
        for (i in 0..2) {
            block(35 + i * 10, 18 + i * 40, 150, 32, 16, if (i == 0) EmptyTone.BODY else EmptyTone.SOFT)
            disc(52 + i * 10, 34 + i * 40, 8, if (i == 0) EmptyTone.ACCENT else EmptyTone.CUT)
            line("M${74 + i * 10} ${34 + i * 40}H${142 - i * 4}", 6, EmptyTone.CUT)
        }
    }),

    /** Two sheets, the front one with a folded corner and lines. */
    NOTES({
        block(64, 30, 74, 98, 14, EmptyTone.SOFT, turn = -10)
        fill("M108 20H146L172 46V116Q172 130 158 130H108Q94 130 94 116V34Q94 20 108 20Z", EmptyTone.BODY)
        fill("M146 20L172 46H156Q146 46 146 36Z", EmptyTone.CUT)
        line("M110 66H154M110 84H154M110 102H134", 6, EmptyTone.CUT)
        disc(66, 38, 15, EmptyTone.ACCENT)
    }),

    /** A bell. */
    REMINDERS({
        disc(120, 119, 13, EmptyTone.ACCENT)
        line("M120 30V26", 12, EmptyTone.BODY)
        fill(
            "M120 28C96 28 86 46 86 66V84C86 94 78 98 74 106Q72 114 80 114H160Q168 114 166 106C162 98 154 94 154 84V66" +
                    "C154 46 144 28 120 28Z",
            EmptyTone.BODY,
        )
        line("M62 40Q48 58 54 80M178 40Q192 58 186 80", 7, EmptyTone.SOFT)
    }),

    /** A calendar's page, one day picked. */
    AGENDA({
        block(62, 26, 116, 104, 18, EmptyTone.BODY)
        line("M90 18V34M150 18V34", 9, EmptyTone.SOFT)
        line("M76 52H164", 5, EmptyTone.CUT)
        for (i in 0..11) if (i != 6) disc(84 + i % 4 * 24, 70 + i / 4 * 20, 4.5, EmptyTone.CUT)
        disc(132, 90, 11, EmptyTone.ACCENT)
    }),

    /** A spark, and what it sets off. */
    RULES({
        block(122, 42, 82, 66, 18, EmptyTone.BODY)
        line("M140 66H186M140 84H170", 6, EmptyTone.CUT)
        line("M94 75H110", 6, EmptyTone.SOFT)
        fill("M68 22L34 82H56L48 128L86 64H62Z", EmptyTone.ACCENT)
    }),

    /** The feed sign: two arcs from a dot. */
    FEEDS({
        line("M80 72A42 42 0 0 1 122 114", 13, EmptyTone.BODY)
        line("M80 42A72 72 0 0 1 152 114", 13, EmptyTone.BODY)
        disc(84, 110, 15, EmptyTone.ACCENT)
    }),

    /** A piece of a puzzle, and one beside it. */
    PLUGINS({
        block(142, 60, 58, 58, 14, EmptyTone.SOFT, turn = 14)
        disc(132, 88, 15, EmptyTone.ACCENT)
        fill(
            "M62 56H80A15 15 0 1 1 104 56H116Q130 56 130 70V116Q130 130 116 130H62Q48 130 48 116V70Q48 56 62 56Z",
            EmptyTone.BODY,
        )
    }),

    /** A phone's screen with waves. */
    SHADERS({
        block(56, 34, 58, 92, 14, EmptyTone.SOFT, turn = -10)
        block(88, 14, 72, 122, 18, EmptyTone.BODY)
        disc(136, 46, 14, EmptyTone.ACCENT)
        line(
            "M98 84Q111 70 124 84T150 84M98 102Q111 88 124 102T150 102M98 120Q111 106 124 120T150 120",
            5, EmptyTone.CUT,
        )
    }),

    /** The sign of a store: a drum of three layers. */
    DATA({
        disc(166, 44, 22, EmptyTone.ACCENT)
        fill("M68 40V112C68 124 90 132 116 132S164 124 164 112V40Z", EmptyTone.BODY)
        fill("M68 40A48 17 0 1 1 164 40A48 17 0 1 1 68 40Z", EmptyTone.SOFT)
        line("M70 72C76 82 94 88 116 88S156 82 162 72M70 100C76 110 94 116 116 116S156 110 162 100", 5, EmptyTone.CUT)
    }),

    /** Bars, one of them the tallest. */
    USAGE({
        block(50, 86, 22, 42, 8, EmptyTone.BODY)
        block(80, 62, 22, 66, 8, EmptyTone.BODY)
        block(110, 24, 22, 104, 8, EmptyTone.ACCENT)
        block(140, 50, 22, 78, 8, EmptyTone.BODY)
        block(170, 96, 22, 32, 8, EmptyTone.BODY)
    }),

    /** Something short that stands for something longer. */
    ALIASES({
        disc(50, 75, 22, EmptyTone.ACCENT)
        line("M82 75H102M94 66L103 75L94 84", 6, EmptyTone.BODY)
        block(114, 53, 98, 44, 16, EmptyTone.BODY)
        line("M132 75H152M166 75H194", 6, EmptyTone.CUT)
    }),

    /** An open folder. */
    FOLDERS({
        disc(144, 50, 26, EmptyTone.ACCENT)
        fill("M58 40Q58 26 72 26H98Q104 26 108 31L118 44H168Q182 44 182 58V116H58Z", EmptyTone.SOFT)
        block(50, 62, 140, 68, 16, EmptyTone.BODY)
        line("M68 112H104", 6, EmptyTone.CUT)
    }),

    /** A table's cells. */
    TABLES({
        for (r in 0..2) for (c in 0..2) {
            val tone = if (r == 1 && c == 1) EmptyTone.ACCENT else if (r == 0) EmptyTone.BODY else EmptyTone.SOFT
            block(48 + c * 50, 24 + r * 36, 44, 30, 8, tone)
        }
    }),

    /** A padlock. */
    ACCOUNTS({
        line("M92 70V50A28 28 0 0 1 148 50V70", 12, EmptyTone.SOFT)
        block(74, 62, 92, 70, 20, EmptyTone.BODY)
        disc(120, 90, 11, EmptyTone.ACCENT)
        line("M120 92V112", 8, EmptyTone.ACCENT)
    });

    /** The shapes over the ground, back to front. */
    val shapes: List<EmptyShape> = buildList(build)

    companion object {
        /** The box the shapes are placed in, and the size they are drawn at, in dp. */
        const val WIDTH = 240f
        const val HEIGHT = 150f

        /** The round ground behind every picture. */
        val GROUND = EmptyShape.Disc(WIDTH / 2, HEIGHT / 2, 66f, EmptyTone.GROUND)

        /** The least height of a window that has room for a picture, in dp. */
        const val MIN_WINDOW_DP = 560f

        /**
         * Whether an empty page has its picture, in a window [windowDp] tall: not in a short one (a phone on its side, split
         * screen), and not in the TTY style ([tty]), which is text alone. The window's height is without the
         * keyboard, so the picture doesn't go as the keyboard comes.
         */
        fun shows(windowDp: Float, tty: Boolean): Boolean = !tty && windowDp >= MIN_WINDOW_DP
    }
}

private fun MutableList<EmptyShape>.disc(x: Int, y: Int, r: Number, tone: EmptyTone) {
    add(EmptyShape.Disc(x.toFloat(), y.toFloat(), r.toFloat(), tone))
}

private fun MutableList<EmptyShape>.block(x: Int, y: Int, w: Int, h: Int, r: Int, tone: EmptyTone, turn: Int = 0) {
    add(EmptyShape.Block(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), r.toFloat(), tone, turn.toFloat()))
}

private fun MutableList<EmptyShape>.fill(path: String, tone: EmptyTone) {
    add(EmptyShape.Outline(path, tone))
}

private fun MutableList<EmptyShape>.line(path: String, width: Int, tone: EmptyTone) {
    add(EmptyShape.Outline(path, tone, width.toFloat()))
}

/**
 * [picture] in the theme's colors, 240 by 150 dp. It is decoration: a screen reader passes over it. Its paths are read
 * once for a size, not at each frame.
 */
@Composable
internal fun EmptyPictureArt(picture: EmptyPicture, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tones = remember(scheme.surface, scheme.onSurface, scheme.primary) {
        EmptyTones.on(scheme.surface, scheme.onSurface, scheme.primary)
    }
    Spacer(
        modifier
            .size(EmptyPicture.WIDTH.dp, EmptyPicture.HEIGHT.dp)
            .drawWithCache {
                val shapes = listOf(EmptyPicture.GROUND) + picture.shapes
                val paths = shapes.map { (it as? EmptyShape.Outline)?.let { s -> PathParser().parsePathString(s.path).toPath() } }
                onDrawBehind {
                    scale(size.width / EmptyPicture.WIDTH, pivot = Offset.Zero) {
                        shapes.forEachIndexed { i, shape ->
                            val color = tones.of(shape.tone)
                            when (shape) {
                                is EmptyShape.Disc -> drawCircle(color, shape.r, Offset(shape.x, shape.y))
                                is EmptyShape.Block -> rotate(shape.turn, Offset(shape.x + shape.w / 2, shape.y + shape.h / 2)) {
                                    drawRoundRect(color, Offset(shape.x, shape.y), Size(shape.w, shape.h), CornerRadius(shape.r))
                                }
                                is EmptyShape.Outline -> {
                                    val path: Path = paths[i] ?: return@forEachIndexed
                                    if (shape.stroke == null) drawPath(path, color)
                                    else drawPath(path, color, style = Stroke(shape.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                    }
                }
            },
    )
}
