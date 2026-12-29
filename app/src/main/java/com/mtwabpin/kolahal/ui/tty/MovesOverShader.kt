// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import com.mtwabpin.kolahal.shader.ShaderMeta

/**
 * A small part of home that moves by itself, such as the wave of the music line, while a shader is on home.
 *
 * A shader is worked out again for all of home whenever anything under it changes, whatever its own rate is and also
 * while it is paused or kept still. So the part isn't drawn under it:
 * - Over a shader that isn't for text, it is [over] the picture: it keeps its place in home's layout, and a small layer
 *   beside home's own draws it there ([MovesOverShaderBox]). The shader keeps its own rate.
 * - A shader for text ([ShaderMeta.coversSelector]) works on what is drawn, so the part stays under it, and moves no
 *   more often than the shader does ([rate]).
 */
@Stable
internal class MovesOverShader {
    /** The shader on home is drawn, and isn't for text: the part is drawn over its picture. */
    var over by mutableStateOf(false)
        private set

    /** How often the shader over the part is drawn now, in frames a second; null when there is none, or it doesn't move by itself. */
    private var under by mutableStateOf<(() -> Int)?>(null)

    /** How often the part may be drawn, in frames a second: [most], or less under a shader for text. 0: it stands still. */
    fun rate(most: Int): Int = if (over) most else under?.invoke()?.coerceAtMost(most) ?: most

    /** Home's shader is drawn: it is [picture], or one for text that is drawn [rate] times a second now (null: see [under]). */
    fun shown(picture: Boolean, rate: (() -> Int)?) {
        over = picture
        under = rate
    }

    /** Home's shader is gone. */
    fun gone() = shown(picture = false, rate = null)

    private var home: LayoutCoordinates? = null

    /** What the layer draws, its size and its place on home; null while there is nothing to draw over the shader. */
    internal var part by mutableStateOf<Part?>(null)
        private set

    internal data class Part(val at: IntOffset, val size: IntSize, val draw: DrawScope.() -> Unit)

    /** On the box that holds home and the layer: what [Part.at] counts from. */
    val box: Modifier = Modifier.onPlaced { home = it }

    /** On the part's place in home's layout while it is [over]: the layer draws [draw] there, in a space of the same size. */
    fun place(draw: DrawScope.() -> Unit): Modifier = Modifier.onGloballyPositioned { here ->
        val from = home?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        part = Part(from.localPositionOf(here, Offset.Zero).round(), here.size, draw)
    }

    /** The part isn't drawn over the shader any more. */
    fun drop() {
        part = null
    }
}

/** Where what moves on home may be drawn over its shader; null where there is no shader, or while its place moves. */
internal val LocalMovesOverShader = staticCompositionLocalOf<MovesOverShader?> { null }

/** Tells [moves] how the shader on home with [meta] is drawn, while it is composed. [rate]: see [MovesOverShader.shown]. */
@Composable
internal fun TellMovesOverShader(moves: MovesOverShader, meta: ShaderMeta, key: Any?, rate: (() -> Int)?) {
    DisposableEffect(moves, meta, key) {
        moves.shown(!meta.coversSelector, rate)
        onDispose { moves.gone() }
    }
}

/**
 * Holds home as [content] and, over it, what moves there while a shader is drawn on it ([LocalMovesOverShader]): a layer
 * of its own, cut to its size, so a frame draws only this strip again.
 */
@Composable
internal fun MovesOverShaderBox(content: @Composable () -> Unit) {
    val moves = remember { MovesOverShader() }
    Box(moves.box) {
        CompositionLocalProvider(LocalMovesOverShader provides moves, content)
        MovingPart(moves)
    }
}

@Composable
private fun MovingPart(moves: MovesOverShader) {
    val part = moves.part ?: return
    Spacer(
        Modifier
            .layout { measurable, _ ->
                val it = measurable.measure(Constraints.fixed(part.size.width, part.size.height))
                layout(it.width, it.height) { it.place(part.at) }
            }
            .graphicsLayer { clip = true }
            .drawBehind(part.draw)
    )
}
