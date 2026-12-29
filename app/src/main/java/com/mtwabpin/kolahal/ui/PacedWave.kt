// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderPacer
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.ui.tty.nextFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** The touches and keys that reach Kolahal's windows. */
internal object UserInput {
    /** How many came. */
    var count by mutableIntStateOf(0)
        private set

    fun came() {
        count++
    }
}

/** How many frames a second a wave is drawn at most: from one to the next it moves by less than a dp. */
internal const val WAVE_FPS = 30

/**
 * Moves a wave that says "playing" while it is composed: [phase] is how far, 0 to 1 of a wavelength. It takes [periodMs]
 * for one, and changes [rate] times a second (0: it stands still for now). It also stands still, as it is:
 * - with [rests], after a minute without a touch, as home's shader does ([rememberRests]),
 * - while another window has the focus, such as the notification shade or a sheet over home,
 * - while the page is hidden: its frames stop,
 * - with the phone's animations off.
 */
@Composable
internal fun MoveWave(phase: MutableFloatState, periodMs: Int, rests: Boolean = true, rate: () -> Int = { WAVE_FPS }) {
    val now by rememberUpdatedState(rate)
    val resting by rememberRests(rests)
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(phase, focused, periodMs) {
        if (!focused) return@LaunchedEffect
        val animations = coroutineContext[MotionDurationScale]
        fun scale() = animations?.scaleFactor ?: 1f
        fun fps() = if (scale() > 0f && !resting) now() else 0
        val pacer = ShaderPacer()
        while (true) {
            val fps = fps()
            if (fps <= 0) {
                snapshotFlow { fps() }.first { it > 0 }
                pacer.restart()
                continue
            }
            val frame = pacer.nextFrame(fps, screen = { withInfiniteAnimationFrameNanos { it } })
            val moved = pacer.drawn(frame, fps) / (periodMs * 1_000_000f * scale().coerceAtLeast(0.01f))
            phase.floatValue = (phase.floatValue + moved) % 1f
        }
    }
}

/**
 * Whether nobody has touched Kolahal for [ShaderClock.IDLE_MS] ([UserInput]). Coming back to the window counts as a
 * touch. Never while the phone charges, as for a shader ([ShaderClock.moves]), nor without [on].
 */
@Composable
private fun rememberRests(on: Boolean): State<Boolean> {
    val status = DeviceStatus.get(LocalContext.current).status
    val focused = LocalWindowInfo.current.isWindowFocused
    return produceState(false, focused, on) {
        value = false
        if (!on) return@produceState
        snapshotFlow { UserInput.count }.collectLatest {
            value = false
            while (true) {
                delay(ShaderClock.IDLE_MS)
                value = !status.value.charging
            }
        }
    }
}
