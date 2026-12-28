// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.WallpaperChoice

/**
 * The shaders a stat may name as its `scene`: a picture behind the text, as a wallpaper is. The card
 * draws one still frame of it as its ground, with the figures over it on a scrim.
 * - A shader that works on the text itself (`crt`, `lcd` …) or plays once (`hearts`, `pulse`) is no
 *   scene: those are the ones that can't be a wallpaper ([WallpaperChoice.suits]). Nor is one that needs a
 *   photo (`@image photo Photo required`, `photo-frame`), though it can be a wallpaper: a card has no photo, and an
 *   empty frame says nothing. One whose photo is optional (`@image` without `required`) is a scene: a card draws it
 *   with none, in the theme's colors. The rule is read from the header ([isScene]).
 * - `widget.show` takes any shader's name. For an installed one that is no scene the card draws without it, and home says
 *   why in the log ([problem]). For one that isn't installed it draws without it, too.
 * - Only shaders installed from kolahal-scripts that nobody edited are drawn on a card
 *   ([com.mtwabpin.kolahal.shader.ShaderStore.cardCode]). For a user's own shader the
 *   card draws the plain stat: a card's shader can't be turned off after a crash as home's can. One with the name of a shader
 *   that came with 1.15 leaves the card that one.
 * Pure: the parser and the stored form ask here.
 */
object StatScenes {
    /**
     * Whether a shader with [meta] can be a card's scene: it can be a wallpaper, and needs no photo
     * ([ShaderMeta.Image.required]). One whose photo is optional is drawn on a card without it.
     */
    fun isScene(meta: ShaderMeta): Boolean = WallpaperChoice.suits(meta) && meta.image?.required != true

    /** The scenes the guide names for a weather card, as the words for what the sky does. */
    val WEATHER = listOf("pond", "rain", "snowfall", "dunes", "mountains")

    /** The longest name read for a scene: longer than any shader's name may be, so a long one is an error, never cut. */
    const val MAX_NAME = 64

    /**
     * Why [name] can't be a stat's scene, as the end of an error that starts with "scene ", or null
     * when it can be. [name] is as the script wrote it, after a trim. [meta]: its header, where it is installed.
     */
    fun problem(name: String, meta: ShaderMeta? = null): String? = when {
        !ShaderCatalog.valid(name) -> "must be a shader's name, such as ${WEATHER.first()}, not '${name.takeWhole(24)}'"
        meta != null && !isScene(meta) -> "$name is no scene: it works on the text, plays once or needs a photo; use a scene such as ${suggested()}"
        else -> null
    }

    /** The weather scenes, for an error: "pond, rain, snowfall, dunes or mountains". */
    private fun suggested(): String = WEATHER.dropLast(1).joinToString() + " or " + WEATHER.last()
}
