// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderPacer
import com.mtwabpin.kolahal.shader.ShaderTurn
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.nextFrame
import com.mtwabpin.kolahal.ui.tty.rememberShaderFps
import kotlin.math.PI

/**
 * How far a finger turned the scene that is open over the whole screen ([ShaderTurn]), for a shader that declares `turn`.
 * What draws the scene reads [at], so a scene that stands still is drawn again only while this changes.
 *
 * Neither battery saver nor `screen.shader-touch` stops it, as only a finger on this very scene moves it. With Remove
 * animations on it stops where the finger lets go. [phone]: its state now, for [ShaderClock].
 */
@Stable
internal class SceneTurn(val phone: () -> ShaderClock.Phone) {
    private val turn = ShaderTurn()

    /** The uniform, in radians. */
    var at by mutableStateOf(Offset.Zero)
        private set

    /** It moves by itself ([ShaderTurn.moving]). */
    var moving by mutableStateOf(false)
        private set

    /** Stops it where it is. */
    fun hold() {
        turn.hold()
        show()
    }

    /** A finger moved [by] px on a scene [width] px wide. */
    fun drag(by: Offset, width: Int) {
        turn.drag(by.x, by.y, width.toFloat())
        show()
    }

    /** The finger let go at [speed]. */
    fun fling(speed: Velocity, width: Int) {
        if (phone().animationsOff) return
        turn.fling(speed.x, speed.y, width.toFloat())
        show()
    }

    /** Back to the start. */
    fun goBack() {
        turn.goBack(glides = !phone().animationsOff)
        show()
    }

    /** One frame of a glide, [ns] after the one before. */
    fun step(ns: Long) {
        turn.step(ns / 1_000_000_000f)
        show()
    }

    /** One press of an arrow key, or one repeat while it is held. False for any other key. */
    fun key(key: Key): Boolean {
        val by = when (key) {
            Key.DirectionLeft -> Offset(-KEY_STEP, 0f)
            Key.DirectionRight -> Offset(KEY_STEP, 0f)
            Key.DirectionUp -> Offset(0f, -KEY_STEP)
            Key.DirectionDown -> Offset(0f, KEY_STEP)
            else -> return false
        }
        turn.turnBy(by.x, by.y)
        show()
        return true
    }

    private fun show() {
        at = Offset(turn.x, turn.y)
        moving = turn.moving
    }

    private companion object {
        /** 5 degrees: small enough that a held key looks like a turn. */
        const val KEY_STEP = (5 * PI / 180).toFloat()
    }
}

/**
 * The turn of [scene], from the start each time it is opened, and for another scene. Null for one that can't be turned,
 * [turns] false.
 */
@Composable
internal fun rememberSceneTurn(scene: Any, turns: Boolean): SceneTurn? {
    val context = LocalContext.current
    val sources = LocalShaderSources.current
    return if (turns) remember(scene, context, sources) { SceneTurn { sources.phone(context) } } else null
}

/**
 * Moves [turning] on while it glides, under the user's maximum frame rate ([ShaderClock.turnFps], [ShaderPacer]). Returns how
 * many frames a second that is, and 0 while it rests: then nothing runs.
 */
@Composable
internal fun glideScene(turning: SceneTurn?): Int {
    if (turning == null) return 0
    val most = rememberShaderFps()
    val moving = turning.moving
    val fps = remember(turning, moving, most) { if (moving) ShaderClock.turnFps(turning.phone(), most) else 0 }
    if (fps == 0) return 0
    LaunchedEffect(turning, fps) {
        val pacer = ShaderPacer()
        // Until it rests, which takes this away.
        while (true) turning.step(pacer.drawn(pacer.nextFrame(fps), fps))
    }
    return fps
}

/**
 * A finger on this turns the scene ([turning]), and one that touches it while it glides stops it.
 * - It is the finger's from the touch slop on, in any direction: until then a press stays a press, and what is under this
 *   in the chain gets no part of the drag.
 * - More fingers change nothing: it follows the first, and when that one lifts, another that is down.
 * - [takes] says whether a finger that goes down at a place on this, of a size, turns it. Where it says no, the gesture is left alone.
 * - [onTurn] is called when a drag begins and when it ends.
 *
 * Both are kept from the first composition: they read what may change.
 */
internal fun Modifier.turnsScene(turning: SceneTurn, takes: (Offset, IntSize) -> Boolean, onTurn: () -> Unit): Modifier =
    pointerInput(turning) {
        awaitEachGesture {
            // The scene under the finger consumes the press, as it can be tapped.
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!takes(down.position, size)) return@awaitEachGesture
            turning.hold()
            var over = Offset.Zero
            val drag = awaitTouchSlopOrCancellation(down.id) { change, past ->
                change.consume()
                over = past
            } ?: return@awaitEachGesture
            onTurn()
            turning.drag(over, size.width)
            val speed = VelocityTracker()
            // Added up from each move, as another finger is at another place.
            var so = over
            speed.addPosition(drag.uptimeMillis, so)
            var pointer = drag.id
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointer } ?: break
                // Android took the gesture, as for Back.
                if (change.isConsumed) break
                val step = change.positionChange()
                event.changes.forEach { it.consume() }
                so += step
                speed.addPosition(change.uptimeMillis, so)
                turning.drag(step, size.width)
                if (!change.pressed) {
                    val other = event.changes.firstOrNull { it.pressed }
                    if (other == null) {
                        turning.fling(speed.calculateVelocity(), size.width)
                        break
                    }
                    pointer = other.id
                }
            }
            onTurn()
        }
    }

/** The arrow keys of a keyboard turn the scene ([turning]) as a finger does, while what is in this has the focus. */
internal fun Modifier.turnsSceneByKeys(turning: SceneTurn, onTurn: () -> Unit): Modifier = onKeyEvent { e ->
    (e.type == KeyEventType.KeyDown && turning.key(e.key)).also { if (it) onTurn() }
}
