// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.content.Context
import androidx.core.util.AtomicFile
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import java.io.File

/**
 * All that the live wallpaper draws with, as home hands it over in a file: the wallpaper has a process of its
 * own, so a shader that crashes it doesn't take home along, and that process can't see home's settings change.
 */
data class WallpaperState(
    val name: String,
    /** The shader's code; empty when none is installed that it could draw: the page of the theme's color shows alone. */
    val code: String,
    /** What its parameters are set to, what they follow and the formulas, and the values that scripts gave and the phone's use ([com.mtwabpin.kolahal.shader.UsageValues]). */
    val set: Map<String, String>,
    val follows: Map<String, String>,
    val formulas: Map<String, String>,
    /** What plugins and the phone's use gave of the values that its parameters follow, and no others ([followed]). */
    val given: Map<String, String>,
    /** The theme's colors by role, for dark and for light. */
    val dark: Map<String, Int>,
    val light: Map<String, Int>,
    val alwaysDark: Boolean,
    val cellW: Float,
    val cellH: Float,
    /** A touch reaches the shader (`screen.shader-touch`). A file written before there was the setting has none: on. */
    val touch: Boolean = true,
    /** It is kept still (`screen.shader-still`, [com.mtwabpin.kolahal.shader.ShaderStill]). A file written before there was the setting has none: off. */
    val still: Boolean = false,
    /** The most frames a second a moving shader is drawn (`screen.shader-fps`, [ShaderClock.most]). A file written before there was the setting has none: 30, as then. */
    val fps: Int = ShaderClock.FPS,
    /** Which moment a shader that is kept still shows ([ShaderStill.count], `shader.redraw`); 0 while it isn't. */
    val redraw: Int = 0,
    /**
     * What tells the shader's photo from another ([com.mtwabpin.kolahal.shader.ShaderImages.stamp]): 0 for none. The
     * wallpaper reads the photo's file itself, again when this changes.
     */
    val photo: Long = 0L,
    /**
     * The Material You theme whose colors these are, which Android makes from the wallpaper; empty for another
     * theme. When only those colors change, Android isn't asked to take the wallpaper's colors again
     * ([WallpaperDraws.colorsChange]).
     */
    val phoneTheme: String = "",
    /**
     * How often the user set a shader again that the wallpaper had given up ([com.mtwabpin.kolahal.shader.WallpaperGuard]):
     * when it grows, the wallpaper reads its state and tries the shader anew.
     */
    val again: Int = 0,
) {
    fun encode(): String = Json.stringify(
        mapOf(
            "name" to name, "code" to code, "set" to set, "follows" to follows, "formulas" to formulas, "given" to given,
            "dark" to dark.mapValues { it.value.toString() }, "light" to light.mapValues { it.value.toString() },
            "alwaysDark" to alwaysDark, "cellW" to cellW.toDouble(), "cellH" to cellH.toDouble(), "touch" to touch,
            "still" to still, "fps" to fps.toString(), "redraw" to redraw.toString(),
            "photo" to photo.toString(), "phoneTheme" to phoneTheme,
            "again" to again.toString(),
        )
    )

    companion object {
        /** Null when [text] isn't one. */
        fun decode(text: String): WallpaperState? = runCatching {
            val all = Json.parse(text) as Map<*, *>
            fun texts(key: String) = (all[key] as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.toString() }
            fun colors(key: String) = texts(key).mapValues { it.value.toInt() }
            WallpaperState(
                name = all["name"] as String, code = all["code"] as String,
                set = texts("set"), follows = texts("follows"), formulas = texts("formulas"), given = texts("given"),
                dark = colors("dark"), light = colors("light"), alwaysDark = all["alwaysDark"] == true,
                cellW = (all["cellW"] as Number).toFloat(), cellH = (all["cellH"] as Number).toFloat(),
                touch = all["touch"] != false,
                still = all["still"] == true,
                fps = all["fps"]?.toString()?.let(ShaderClock::most) ?: ShaderClock.FPS,
                redraw = all["redraw"]?.toString()?.toIntOrNull() ?: 0,
                photo = all["photo"]?.toString()?.toLongOrNull() ?: 0L,
                phoneTheme = all["phoneTheme"]?.toString().orEmpty(),
                again = all["again"]?.toString()?.toIntOrNull() ?: 0,
            )
        }.getOrNull()

        /**
         * The values of [given] that a shader's [params] follow, where what was picked for them is [follows]. Only these go
         * over: a value that the wallpaper doesn't show would have it read its state and draw again each time a plugin gives it.
         */
        fun followed(params: List<ShaderParam>, follows: Map<String, String>, given: Map<String, String>): Map<String, String> {
            val ids = params.mapNotNullTo(HashSet()) { ShaderParams.follow(follows, it) }
            return given.filterKeys { it in ids }
        }

        /** A character's width as a part of the text's size, in the terminal's fonts. */
        private const val WIDE = 0.6f

        /** A line of text's own height as a part of its size, about: a cell is never shorter than its text. */
        private const val TALL = 1.2f

        /**
         * The text cell's size in pixels, near to what home's grid measures with the font
         * ([com.mtwabpin.kolahal.ui.tty.GridMetrics]): a character wide and a line tall. [textPx] is the text's
         * size (`font.size`) and [linePx] a line's height (`log.line-height`), which is a height of its own and
         * not a part of the text's size.
         */
        fun cell(textPx: Float, linePx: Float): Pair<Float, Float> = textPx * WIDE to maxOf(linePx, textPx * TALL)

        /** The folder it is in, which the wallpaper watches. */
        fun dir(context: Context) = File(context.filesDir, "wallpaper")

        /** The state's file in [dir]. */
        const val FILE = "state.json"

        private fun file(context: Context) = File(dir(context), FILE)

        /**
         * The state home wrote last, or null when there is none. The file itself is read, not through [AtomicFile]:
         * that deletes a write in progress ([write]'s other file), and the state it holds would be lost. The file
         * is always whole, as [write] renames a whole one over it.
         */
        fun read(context: Context): WallpaperState? =
            runCatching { file(context).readText() }.getOrNull()?.let(::decode)

        /** Not on the main thread. */
        fun write(context: Context, state: WallpaperState) {
            dir(context).mkdirs()
            val file = AtomicFile(file(context))
            val out = file.startWrite()
            try {
                out.write(state.encode().toByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }
}
