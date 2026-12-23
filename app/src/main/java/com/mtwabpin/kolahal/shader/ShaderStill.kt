// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Stores
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Battery optimization mode (`screen.shader-still`): home, the full-screen screens, the widgets pages' backgrounds and the
 * live wallpaper draw a moving shader as one frame.
 * - The frame is drawn again when something it shows changes, at the same moment of its clock.
 * - It shows another moment only when a plugin asks with `shader.redraw` ([count]), so it is the same picture each time
 *   the phone is looked at, after a restart too.
 * - A new version of the shader waits for that too ([ShaderUpdates]).
 * - No touch and no lean reaches a shader that is kept still.
 */
object ShaderStill {
    /**
     * The first moment, in seconds of `time`, for a shader whose header has no `@still`. Rain, snow, leaves and waves
     * have filled the screen by then, which they haven't at 0.
     */
    const val FIRST = 40f

    /** From one moment to the next, in seconds: far enough to look different, and no round number, as many shaders repeat after one. */
    const val STEP = 37.3f

    /** After so many moments the first comes again, so the clock never gets past about ten minutes. */
    const val MOMENTS = 16

    /** Runs that the user didn't start draw the shader again at most this often, all plugins together. */
    const val EVERY_MS = 60_000L

    /** Whether a shader with [meta] is kept still while the setting is [on]: not a one-off, and not one that works on text. */
    fun keeps(on: Boolean, meta: ShaderMeta): Boolean = on && WallpaperChoice.suits(meta)

    /** The shader's clock, in seconds, for its frame number [count], from 0. */
    fun moment(meta: ShaderMeta, count: Int): Float = (meta.still ?: FIRST) + count.mod(MOMENTS) * STEP

    /** Whether a shader with [meta] shows nothing of its own while it is kept still: only a touch moves it. */
    fun needsTouch(meta: ShaderMeta): Boolean = keeps(true, meta) && ShaderClock.Pace.of(meta, touch = false).stands

    // ---- shader.redraw -------------------------------------------------------------------

    private const val KEY = "redraw"

    private val _count = MutableStateFlow(0)

    /** How many times plugins asked for another moment: the frame number for [moment]. Read from the store by [load]. */
    val count: StateFlow<Int> = _count.asStateFlow()

    /** When a plugin last asked, in ms, and how many times one has: `1766484000000:3` in the store. */
    internal data class Asked(val at: Long, val count: Int) {
        fun text(): String = "$at:$count"

        companion object {
            fun read(text: String?): Asked =
                Asked(text?.substringBefore(':')?.toLongOrNull() ?: 0L, text?.substringAfter(':', "")?.toIntOrNull() ?: 0)
        }
    }

    private fun asked(context: Context): Asked = Asked.read(KvStore(context, Stores.SHADER_PLAY).get(KEY))

    /** Whether a run may ask at [now] when one last did at [last]: always in a run the user started ([byUser]). */
    fun mayAsk(byUser: Boolean, now: Long, last: Long): Boolean = byUser || now - last !in 0 until EVERY_MS

    /** Asks home and the live wallpaper for another moment: from a plugin's run, in its own process. */
    fun request(context: Context, byUser: Boolean) {
        val now = System.currentTimeMillis()
        val last = asked(context)
        if (!mayAsk(byUser, now, last.at)) return
        KvStore(context, Stores.SHADER_PLAY).set(KEY, Asked(now, last.count + 1).text())
        LogRepository.get(context).onStatusChanged()
    }

    /**
     * Reads how many times plugins asked: at start, and when one may have asked, home shown or not. Main process, not its
     * main thread. One read at a time, so the last to finish is the last to read.
     */
    @Synchronized
    fun load(context: Context) {
        val now = asked(context).count
        // A new version of a shader that was kept back for this ([ShaderStore.update]).
        if (now != _count.value) Quietly.run(context, "Updating shaders") { ShaderStore(context).takeHeld(now) }
        _count.value = now
    }
}
