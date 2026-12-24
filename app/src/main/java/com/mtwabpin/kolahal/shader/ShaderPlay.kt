// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * One-off shaders (`@once`): they run once for some seconds over home or the Shaders screen, on top of the
 * shader that is on, and go. `shader play hearts` starts one, and so does a script's `shader.play` ([request]).
 * - One plays at a time: another that comes meanwhile is left out. Only a tap on the Shaders screen takes the place of
 *   the one that plays ([play]'s `replace`).
 * - It waits for home or the Shaders screen to be in front, for [WAIT_MS] at most.
 * - It keeps how far it has played ([Playing.elapsed]): when the screen that draws it changes, it goes on.
 */
object ShaderPlay {
    /** One that plays, or waits for home. [seconds]: how long, or null for the shader's own time. */
    data class Playing(val name: String, val seconds: Float?, val at: Long) {
        /**
         * How far it has played, in seconds. The screen that draws it sets it, and the next one starts there,
         * so it ends when it would have. Not part of what it equals.
         */
        @Volatile
        var elapsed: Float = 0f
    }

    /** A one-off shader runs this long at least and at most, in seconds. */
    const val MIN_SECONDS = 1f
    const val MAX_SECONDS = 10f

    /** Its clock moves this much at most from one frame to the next, in ns: after a pause it goes on where it was. */
    const val STEP_NS = 100_000_000L

    /** What `shader play` says when another plays, and its own is left out. */
    const val PLAYING = "A shader is playing"

    /** How long one waits for home to be in front. */
    const val WAIT_MS = 30 * 60_000L

    private const val KEY = "next"

    private val _current = MutableStateFlow<Playing?>(null)

    /** The one that plays, if any. Home draws it, or a full-screen screen over home that draws one ([covered]). */
    val current: StateFlow<Playing?> = _current.asStateFlow()

    private val _covered = MutableStateFlow(0)

    /** How many full-screen screens are over home: one that is there draws it, and home doesn't. */
    val covered: StateFlow<Int> = _covered.asStateFlow()

    fun cover(on: Boolean) = _covered.update { (it + if (on) 1 else -1).coerceAtLeast(0) }

    /** The latest [Playing.at] that started. One that takes another's place starts after it ([play]). */
    private var latest = 0L

    /**
     * Plays [name], unless one plays already. Main process. False when one does.
     * - [replace]: it takes the place of the one that plays, which ends, and it starts from its beginning. True then.
     * - [first] runs just before it starts, and only when it does: no other can start in between.
     */
    @Synchronized
    fun play(
        name: String,
        seconds: Float?,
        at: Long = System.currentTimeMillis(),
        replace: Boolean = false,
        first: () -> Unit = {},
    ): Boolean {
        // One that home never got to show doesn't keep others out.
        _current.value?.let { if (stale(it, at)) _current.compareAndSet(it, null) }
        // Only this, under the lock, starts one: [done] only ends one, so none can start between the look and the set.
        val playing = _current.value
        if (playing != null && !replace) return false
        // [done] compares plays by what they equal. One that takes another's place is later than every one started
        // before it, so it equals none of them: the end of one it replaced can't end it, even of the same shader.
        val start = if (playing != null) maxOf(at, latest + 1) else at
        val next = Playing(name, seconds?.coerceIn(MIN_SECONDS, MAX_SECONDS), start)
        first()
        latest = maxOf(latest, start)
        _current.value = next
        return true
    }

    private fun stale(p: Playing, now: Long) = now - p.at > WAIT_MS

    /** [p] has run, or can't. */
    fun done(p: Playing) {
        _current.compareAndSet(p, null)
    }

    /** Asks home to play [name]: from a script's run, in its own process. */
    fun request(context: Context, name: String, seconds: Float?) {
        KvStore(context, Stores.SHADER_PLAY).set(
            KEY, Json.stringify(mapOf("name" to name, "seconds" to (seconds?.toDouble() ?: 0.0), "at" to System.currentTimeMillis().toString())),
        )
        LogRepository.get(context).onStatusChanged()
    }

    /** Plays what a script asked for, if it did. Returns a name that is no one-off shader's, to say so. Main process, not its main thread. */
    fun load(context: Context): String? {
        val store = KvStore(context, Stores.SHADER_PLAY)
        val raw = store.get(KEY) ?: return null
        // Taken away first: a shader that crashes Kolahal doesn't come back.
        store.set(KEY, null)
        val asked = runCatching { Json.parse(raw) as? Map<*, *> }.getOrNull() ?: return null
        val name = asked["name"] as? String ?: return null
        val at = (asked["at"] as? String)?.toLongOrNull() ?: return null
        if (System.currentTimeMillis() - at > WAIT_MS) return null
        if (!Shaders.once(context, name)) return name
        play(name, (asked["seconds"] as? Number)?.toFloat()?.takeIf { it > 0f }, at)
        return null
    }
}
