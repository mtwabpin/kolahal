// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderSuits
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.shader.WallpaperGuard
import com.mtwabpin.kolahal.terminal.ShaderRow
import com.mtwabpin.kolahal.ui.widgets.STILL

/** What the Shaders screen says of a shader, as plain functions (ShaderPageTest). */
internal object ShaderPage {
    /** While shaders are kept still (`screen.shader-still`): what to know of one that only a touch moves. Null for any other. */
    fun needsTouch(meta: ShaderMeta): String? =
        "This shader shows nothing without a touch, so it stays empty while Battery optimization mode is on".takeIf { ShaderStill.needsTouch(meta) }

    /** Under a shader's description: whether it is on or was turned off, where it is from and what differs. [inUse] is the one set. */
    fun notes(row: ShaderRow, inUse: String, words: String? = null, wallpaper: WallpaperChoice.Where? = null): List<String> = listOfNotNull(
        when {
            row.turnedOff -> turnedOff(row)
            row.name == inUse -> "In use"
            else -> null
        },
        from(row).takeIf { row.origin?.source != ScriptCatalog.SOURCE },
        if (row.origin?.edited == true) "Edited" else null,
        if (row.meta.animated && row.meta.once == null) "Animated" else null,
        if (row.meta.tilt) USES_TILT else null,
        if (row.meta.ownParams.isNotEmpty()) "Adjustable" else null,
        words?.let { "Plays on: $it" },
        wallpaper?.label,
        if (row.origin?.newer == true) update(row) else null,
    )

    /** The shader Kolahal's live wallpaper draws, and the screens it is on. [turnedOff]: it gave the shader up after several crashes. */
    data class Wallpaper(val name: String, val where: WallpaperChoice.Where, val turnedOff: Boolean = false) {
        /** Whether the wallpaper gave the shader [name] up: setting it again tries it anew. */
        fun gaveUp(name: String): Boolean = turnedOff && name == this.name

        /** The screens the shader [name] is on as the wallpaper; null for any other. */
        fun of(name: String): WallpaperChoice.Where? = where.takeIf { name == this.name }
    }

    /** What the sheet of a shader that the wallpaper gave up says, over its Set as wallpaper. */
    const val WALLPAPER_OFF = "Turned off: ${WallpaperGuard.WHY}. Set as wallpaper tries it again."

    /**
     * What the wallpaper's button on a shader's sheet says. With it on one screen only ([where]), as after a picture
     * was put on the lock screen, it can be set again, for the other.
     */
    fun wallpaperButton(where: WallpaperChoice.Where?): String =
        if (where == WallpaperChoice.Where.BOTH) where.label else "Set as wallpaper"

    /** The chips under the search field: each keeps the shaders that [keeps] it. */
    enum class Filter(val label: String, val keeps: (ShaderRow) -> Boolean) {
        DARK("Dark theme", { it.meta.suits[ShaderSurface.DARK] == ShaderFit.GOOD }),
        LIGHT("Light theme", { it.meta.suits[ShaderSurface.LIGHT] == ShaderFit.GOOD }),
        WALLPAPER("Wallpaper", { it.meta.suits[ShaderSurface.WALLPAPER] == ShaderFit.GOOD }),
        STILL("Still", { !it.meta.animated }),
        ANIMATED("Animated", { it.meta.animated }),
        TILT("Tilt", { it.meta.tilt }),
        ADJUSTABLE("Adjustable", { it.meta.ownParams.isNotEmpty() }),
        ONCE("One-off", { it.meta.once != null }),
        YOURS("Yours", { it.yours }),
    }

    /** Whether [row] has every word of [query], in its name, title, description or tags, and passes every one of [filters]. */
    fun matches(row: ShaderRow, query: String, filters: Set<Filter>): Boolean {
        if (filters.any { !it.keeps(row) }) return false
        val text = listOfNotNull(row.name, row.title, row.meta.description, row.meta.author, row.meta.tags.joinToString(" "))
            .joinToString(" ").lowercase()
        return query.lowercase().split(' ').all { it in text }
    }

    /**
     * [rows] in the page's order, in each of its groups: by the title shown ([ShaderRow.title]), ignoring case, with the
     * same order in every language of the phone; two of one title go by file name.
     */
    fun sorted(rows: List<ShaderRow>): List<ShaderRow> = rows.sortedWith(BY_TITLE)

    /** Under "Shaders that aren't installed" on the page: which, and what for. */
    fun missing(names: List<String>): String =
        "${names.joinToString()}\nYour settings, widgets or plugins use ${if (names.size == 1) "it" else "them"}"

    /** The question before Uninstall all takes [count] shaders away, and what is under it: [kept] more were installed from a list. */
    fun uninstallAll(count: Int, kept: Int): Pair<String, String> =
        "Uninstall ${if (count == 1) "1 shader" else "$count shaders"}?" to
            "You can install them again from Get shaders. Their settings are kept." + when (kept) {
                0 -> ""
                1 -> " 1 shader that is in use or edited stays."
                else -> " $kept shaders that are in use or edited stay."
            }

    // String.CASE_INSENSITIVE_ORDER compares letter by letter, without the phone's locale.
    private val BY_TITLE: Comparator<ShaderRow> =
        compareBy<ShaderRow, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.name }

    /** Of a shader that follows how the phone leans. */
    const val USES_TILT = "Uses tilt"

    /** A shared shader's file, and what it does, in the list: `glow.agsl · animated · uses tilt`. */
    fun fileLine(e: SharedShader): String = listOfNotNull(
        "${e.name}.${ShaderCatalog.EXT}",
        if (e.animated) "animated" else null,
        if (e.tilt) USES_TILT.lowercase() else null,
    ).joinToString(" · ")

    /** What a shader works well over, on its sheet: "a dark theme, a light theme". Null when nothing is said. */
    fun worksWellOver(suits: Map<ShaderSurface, ShaderFit>): String? =
        ShaderSuits.HOME.filter { suits[it] == ShaderFit.GOOD }.takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { "a ${it.label.lowercase()}" }

    /** Whether a shared shader follows how the phone leans: its list says so, or its [code], once that is here. */
    fun usesTilt(e: SharedShader, code: String?): Boolean =
        e.tilt || (code != null && ShaderMeta.parse(code).tilt)

    /**
     * Whether a shader's sheet has Make a picture (Lab's pictures): only while they are on ([picturesOn]), for one
     * that is drawn there ([drawable]: shaders are drawn on this phone, it wasn't turned off and has no problem) and
     * can be a wallpaper ([WallpaperChoice.suits]): a scene, not a one-off nor one on text. Not for one that shows nothing
     * without a touch ([ShaderStill.needsTouch]): its picture would be empty.
     */
    fun makesPicture(meta: ShaderMeta, drawable: Boolean, picturesOn: Boolean): Boolean =
        picturesOn && drawable && WallpaperChoice.suits(meta) && !ShaderStill.needsTouch(meta)

    /**
     * Play, on a one-off's row and in its sheet: null where there is none (a shader that isn't a one-off, or a screen
     * reader is on, as nothing plays then), else whether it can be pressed. It can't where shaders aren't drawn
     * ([supported]), for one that was turned off, or one that couldn't be used ([problem]); the page says why.
     */
    fun play(row: ShaderRow, problem: String?, supported: Boolean, screenReader: Boolean): Boolean? = when {
        row.meta.once == null || screenReader -> null
        else -> supported && !row.turnedOff && problem == null
    }

    /**
     * Whether Play in a one-off's sheet can be pressed: where its [play] can, and also for one that was turned off, which
     * plays and is on again, as Use turns any other on again. Not with a screen reader on, where the sheet has no Play,
     * where shaders aren't drawn, or for one that couldn't be used. Where it can, the phone may still keep it from
     * playing ([noPlay]).
     */
    fun sheetPlays(row: ShaderRow, play: Boolean?, problem: String?, supported: Boolean): Boolean =
        play == true || (play == false && row.turnedOff && supported && problem == null)

    /** What a one-off's sheet says in place of Play while a screen reader is on, where it doesn't play. */
    const val NO_PLAY_WITH_SCREEN_READER = "One-off shaders don't play while a screen reader is on"

    /**
     * The line in place of Play at a one-off's sheet's foot: [NO_PLAY_WITH_SCREEN_READER] where it has no Play ([play]
     * is null, as a screen reader is on). Null for one with Play, and for one that isn't a one-off.
     */
    fun noPlayLine(row: ShaderRow, play: Boolean?): String? =
        if (row.meta.once != null && play == null) NO_PLAY_WITH_SCREEN_READER else null

    /**
     * What a tap that would play a one-off (the Play on its row, the Play in its sheet) says instead where [phone] keeps it
     * from playing ([ShaderClock.moves] at a touch), so the page doesn't stay silent while nothing plays; null where it
     * plays. The first reason that holds is said.
     */
    fun noPlay(phone: ShaderClock.Phone): String? = ShaderClock.rests(phone)?.let { "One-off shaders don't play $it" }

    /** That the safe mode turned it off, with the reason when it is known. */
    fun turnedOff(row: ShaderRow): String = row.why?.let { "Turned off: $it" } ?: "Turned off"

    /** Where it is from: the source it was installed from, or the user. */
    fun from(row: ShaderRow): String = row.origin?.let { "From ${it.source}" } ?: "Yours"

    /** "Update to 1.1", or without a version "Update available". */
    fun update(row: ShaderRow): String =
        row.latest?.version?.ifBlank { null }?.let { "Update to $it" } ?: "Update available"

    /** Its file, version and author: `glow.agsl · v1.0 · by ann`. */
    fun byLine(row: ShaderRow): String = listOfNotNull(
        "${row.name}.agsl",
        row.meta.version?.let { "v$it" },
        row.meta.author?.let { "by $it" },
    ).joinToString(" · ")
}
