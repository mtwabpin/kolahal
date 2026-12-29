// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice

/**
 * Where shaders are in use, by name: Uninstall all leaves those and the ones that something can turn to ([named]), an update of one that is kept still waits for it
 * ([com.mtwabpin.kolahal.shader.ShaderUpdates]), and one that isn't installed is named where people find out why
 * nothing is drawn ([missing]).
 */
object ShaderUses {
    /** One place a shader is in use. [CARD]: behind a card, or on a plugin's. [WORDS]: words in a notification play it ([ShaderWords]). */
    enum class Use { HOME, WALLPAPER, PAGE, CARD, WORDS }

    /**
     * The shaders in use, each with where: [home]'s (`screen.shader`), the live [wallpaper]'s, those behind the widgets
     * [pages], those of the [cards], and the one-offs with [words].
     */
    internal fun of(
        home: String?, wallpaper: String?, pages: List<String?>, cards: List<String?>, words: Collection<String>,
    ): Map<String, Set<Use>> {
        val all = listOf(home to Use.HOME, wallpaper to Use.WALLPAPER) + pages.map { it to Use.PAGE } +
            cards.map { it to Use.CARD } + words.map { it to Use.WORDS }
        return all.mapNotNull { (name, use) -> name?.takeIf(ShaderCatalog::valid)?.let { it to use } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    /** What is in use now, installed or not: the live wallpaper's counts only while it is the phone's. Asks Android: not on the main thread. */
    fun now(context: Context): Map<String, Set<Use>> = of(
        context,
        if (!WallpaperChoice.isWallpaper(context)) null else WallpaperChoice.drawn() ?: WallpaperChoice.name.value,
    )

    /**
     * The [shaders] that may come into use though nothing shows them now, for Uninstall all to leave: each that one of the
     * [commands] has as a word ("shader rain"), and each whose name is a text of its own in the code of a plugin ([codes]),
     * for a card tomorrow, a page or a picture. It is a guess on the safe side: it only says what to keep, never what a
     * plugin may do.
     */
    internal fun named(shaders: Collection<String>, commands: Collection<String>, codes: Collection<String>): Set<String> {
        val words = commands.flatMapTo(HashSet()) { it.lowercase().split(NOT_NAME) }
        codes.forEach { code -> TEXT.findAll(code).forEach { words += it.value } }
        return shaders.filterTo(LinkedHashSet()) { it in words }
    }

    /** [named] on this phone: the aliases, the commands of gestures, header taps and shortcuts, and every plugin. Not on the main thread. */
    fun named(context: Context, shaders: Collection<String>): Set<String> {
        val config = Config.get(context)
        val settings = listOf(
            Keys.GESTURE_DOUBLE_TAP, Keys.GESTURE_PROMPT_DOUBLE_TAP, Keys.GESTURE_PROMPT_LONG_PRESS, Keys.GESTURE_SWIPE_DOWN, Keys.GESTURE_SWIPE_UP,
        ) + Keys.HEADER_TAPS.values
        return named(
            shaders,
            AppPrefs.get(context).aliases().values + settings.map { config[it] } + Shortcuts.read(context).map { it.command },
            ScriptRepository.get(context).all().map { it.code },
        )
    }

    private val NOT_NAME = Regex("[^a-z0-9_-]+")

    /** A shader's name between quotes, or in Lua's long brackets. The quotes aren't taken, as the next text may begin with one. */
    private val TEXT = Regex("""(?<=["'`]|\[\[)[a-z0-9][a-z0-9_-]{0,39}(?=["'`]|\]\])""")

    /**
     * The shaders that would be drawn now if they were installed, by name: home's, the live wallpaper's while it is the
     * phone's, those of the pages and the cards while widgets are on, and what the plugins that are here asked for since
     * Kolahal started: a shader of a `shader` widget, or a stat's `scene`, on a page of theirs too ([Shaders.missed]). A card whose plugin was deleted draws nothing, so it wants none, and words that play a shader
     * ([ShaderWords]) are kept for when it is installed again, not a wish for it. Asks Android: not on the main thread.
     */
    fun missing(context: Context): List<String> {
        val plugins = ScriptRepository.get(context).all().mapTo(HashSet()) { it.name }
        val widgets = Config.get(context)[Keys.WIDGETS_SHOW]
        val host = WidgetHost.get(context)
        Shaders.settingsRead()
        val uses = of(
            Config.get(context).stored(Keys.SCREEN_SHADER),
            WallpaperChoice.name.value?.takeIf { WallpaperChoice.isWallpaper(context) },
            if (widgets) host.pages.value.map { it.shader } else emptyList(),
            if (widgets) host.widgets.value.filter { w -> WidgetSource.scriptRef(w.source).let { it == null || it.script in plugins } }
                .flatMap { cards(context, it) } else emptyList(),
            emptySet(),
        )
        return (uses.keys + askedBy(plugins, Shaders.missed.value)).filterNot(Shaders::exists).distinct().sorted()
    }

    /** The shaders of [missed] that one of [plugins] asked for. */
    internal fun askedBy(plugins: Set<String>, missed: Map<String, Set<String>>): Set<String> =
        missed.filterValues { asked -> asked.any(plugins::contains) }.keys

    /** Every shader that a setting, a page, a card or words name, shown now or not, and that isn't installed: what a backup needs. */
    fun unmet(context: Context): List<String> =
        of(context, WallpaperChoice.name.value).keys.filterNot(Shaders::exists).sorted()

    private fun of(context: Context, wallpaper: String?): Map<String, Set<Use>> {
        Shaders.settingsRead()
        val host = WidgetHost.get(context)
        return of(
            Config.get(context).stored(Keys.SCREEN_SHADER),
            wallpaper,
            host.pages.value.map { it.shader },
            host.widgets.value.flatMap { cards(context, it) },
            ShaderWords.words.value.keys,
        )
    }

    /** The shaders on the card [w]: the scene chosen for it, else what its plugin shows, unless the plugin brings that itself. */
    private fun cards(context: Context, w: PlacedWidget): List<String?> {
        val ref = WidgetSource.scriptRef(w.source)
        val spec = ref?.let { WidgetStates.read(context, it.key).spec }
        return listOf(
            CardScenes.shown(w.scene, (spec as? WidgetSpec.Stat)?.scene),
            (spec as? WidgetSpec.Shader)?.shader?.takeIf { it !in PluginPack.all(context, ref.script) },
        )
    }
}
