// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import java.io.File

/**
 * Counts in [file] how often a shader was started and not proven, so one that crashes the live wallpaper's
 * process is left alone after [MAX_TRIES]. The wallpaper has one for its process; home reads the file and says so
 * ([WallpaperChoice.look]).
 * - A process counts a shader once, however many engines Android makes for it within a moment (the preview,
 *   the picker's pictures, the wallpaper itself): only a crash ends the process, and starts the next try.
 * - A shader that ran long enough is [proven], and its count goes.
 * - One that isn't tried any more is marked so ([giveUp]), as a count of [MAX_TRIES] alone may be of a try that still runs.
 *   Set as the wallpaper again, it starts over ([startOver]). Kolahal 1.17 reads the marks as counts too, and leaves it alone.
 */
class WallpaperGuard(private val file: File) {
    /** The code that this process counted a try of, by its hash; null when none since the last [proven]. */
    private var counted: Int? = null

    /** What the file has: a code's hash and its count. */
    private fun kept(): Pair<String, Int>? {
        val words = runCatching { file.readText().split(' ') }.getOrNull()?.takeIf { it.size == 2 } ?: return null
        return words[0] to (words[1].toIntOrNull() ?: return null)
    }

    private fun tries(code: String): Int = kept()?.takeIf { it.first == code.hashCode().toString() }?.second ?: 0

    /** Under another name first: the other process may read it now, and half a file would count as no tries. */
    private fun keep(hash: String, count: Int) {
        runCatching {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            part.writeText("$hash $count")
            part.renameTo(file)
        }
    }

    /** Whether [code] may be tried: this process tries it already, or it crashed fewer than [MAX_TRIES] times in a row. */
    fun mayTry(code: String): Boolean = counted == code.hashCode() || tries(code) < MAX_TRIES

    /** [code] is about to be compiled and drawn: one more try, unless this process counted it already. */
    fun trying(code: String) {
        val hash = code.hashCode()
        if (counted == hash) return
        counted = hash
        keep(hash.toString(), tries(code) + 1)
    }

    fun proven() {
        counted = null
        file.delete()
    }

    /** [code] isn't tried any more ([mayTry]). */
    fun giveUp(code: String) {
        if (tries(code) == MAX_TRIES) keep(code.hashCode().toString(), GIVEN_UP)
    }

    /** Whether the wallpaper gave its shader up. */
    fun gaveUp(): Boolean = (kept()?.second ?: 0) >= GIVEN_UP

    /** That it [gaveUp] is about to be said. True once: it is said already after that. */
    fun tell(): Boolean {
        val (hash, count) = kept() ?: return false
        if (count != GIVEN_UP) return false
        keep(hash, TOLD)
        return true
    }

    /** The user set the wallpaper's shader: one it gave up is tried anew. False when it gave none up. */
    fun startOver(): Boolean = gaveUp() && file.delete()

    companion object {
        const val MAX_TRIES = 3

        /** In the count's place: it isn't tried any more, and then that home has said so. */
        private const val GIVEN_UP = MAX_TRIES + 1
        private const val TOLD = MAX_TRIES + 2

        /** Why a shader was given up, for the log and where the wallpaper is set. */
        const val WHY = "the live wallpaper stopped $MAX_TRIES times in a row while it was on"

        /** The live wallpaper's, beside the state that home hands it. */
        fun of(context: Context) = WallpaperGuard(File(File(context.filesDir, "wallpaper"), "trying"))
    }
}
