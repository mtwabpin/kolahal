// LAST_UPDATED: [2026-12-23 Wed 23:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.tty.ShaderLayers
import com.mtwabpin.kolahal.ui.tty.rememberShaderLayers
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import com.mtwabpin.kolahal.widgets.WidgetPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The tag of the shader behind a widgets page's cards, while it is drawn, for tests. */
internal const val PAGE_SHADER_TAG = "page-shader"

/**
 * The shaders a widgets page can have behind its cards ([WidgetPage.shader]), as Background in a page's
 * options lists them. Pure, so it can be unit tested.
 */
internal object PageBackgrounds {
    /**
     * One shader of the list: its [name], and its [title] as the Shaders screen shows it. [off]: it was turned off
     * after a crash, and isn't drawn behind a page ([ShaderSafety.keptFromPages]).
     */
    data class Choice(val name: String, val title: String, val off: Boolean = false)

    /**
     * The shaders of [sources] (each shader's name and code) that bring their own ground, as a live wallpaper's
     * do ([WallpaperChoice.suits]): a page's background has no text under it, and stays. Not one that works on
     * text or plays once. By title, ignoring case, as the Shaders screen sorts them by name; two of one title go
     * by name. [off] says of a shader's name and code whether it was turned off.
     */
    fun choices(sources: List<Pair<String, String>>, off: (String, String) -> Boolean = { _, _ -> false }): List<Choice> =
        sources.mapNotNull { (name, code) ->
            val meta = ShaderMeta.parse(code)
            if (WallpaperChoice.suits(meta)) Choice(name, meta.title ?: name, off(name, code)) else null
        }.sortedWith(compareBy<Choice, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.name })
}

/**
 * The shader [page] shows behind its cards: its own, while a shader of that name is there and the phone
 * draws shaders ([Shaders.supported]). Null for none, also for one whose file was removed. Asked again
 * when a shader file changes.
 */
@Composable
internal fun rememberPageBackground(page: WidgetPage?): String? {
    val files by Shaders.version.collectAsStateWithLifecycle()
    val name = page?.shader
    return remember(name, files) { name?.takeIf { Shaders.supported && Shaders.exists(it) } }
}

/**
 * The shader [name] behind a widgets page's cards ([rememberPageBackground]): its look, for a surface under the
 * cards, and the watch on its touches, for the page over them ([ShaderLayers]). Null while there is none to draw:
 * [name] is null, its file can't be read, it was turned off after a crash ([ShaderSafety.keptFromPages]), it isn't
 * compiled yet or doesn't compile, a screen reader is on, or Android is older than 13. The page shows its plain
 * ground then.
 * - A moving one moves only while home has settled on its page ([LocalWidgetsShown]), and stands still under the
 *   same rules as on home ([com.mtwabpin.kolahal.shader.ShaderClock]): battery saver, Remove animations, a minute
 *   without a touch unless the phone charges. A still one is drawn once, and again when what it shows changes.
 * - One that follows the day is drawn again each minute, at the cards' minute tick.
 * - Its parameters are the ones set for it ([com.mtwabpin.kolahal.shader.ShaderParams]), as on home, but for `screen.shader-fade`: a page
 *   doesn't have the newest lines.
 * - A touch anywhere on the page reaches it, on a card too, as on home under `screen.shader-touch`. It takes none.
 * - With [marked], it has home's crash guard, under the pages' own marks ([ShaderSafety.Mark.PAGE]): it is marked
 *   before it compiles and while it is drawn, until it has been in front for a while with its page [seen]. One that
 *   was drawn when Kolahal crashed or hung is turned off at the next start, with a line in the log, as home's is, and
 *   isn't drawn behind any page until its code changes or a shader is turned on. The Background choices in a page's
 *   options draw each shader unmarked, as the Shaders screen's previews do. Its errors have no line in the log.
 * - `screen.shader-still` keeps it still as it keeps home's; the Background choices don't follow it.
 * [moves]: whether a moving one may move; Arrange widgets draws the pages beside the one it arranges still.
 * [seen]: whether its page is in view.
 */
@Composable
internal fun rememberPageShader(
    name: String?, moves: Boolean = LocalWidgetsShown.current, seen: Boolean = moves, marked: Boolean = true,
): ShaderLayers? {
    if (name == null) return null
    val context = LocalContext.current.applicationContext
    val safety = remember(context) { ShaderSafety.get(context) }
    // Read again when a file changes, or a shader is turned off or on again.
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by safety.version.collectAsStateWithLifecycle()
    // With the name it was read for: the value stays while another is read.
    val read by produceState<Pair<String, String?>?>(null, name, files, trips) {
        value = name to withContext(Dispatchers.IO) {
            // One drawn when Kolahal last crashed or hung is turned off first, also when home draws no shader.
            Shaders.recover(context)
            Shaders.source(context, name)?.takeUnless { safety.keptFromPages(ShaderSafety.id(name, it)) }
        }
    }
    val code = read?.takeIf { it.first == name }?.second ?: return null
    val (now, _) = rememberNow()
    return rememberShaderLayers(
        name, code, rememberTtyGrid(), moves = moves, minute = now.time / 60_000,
        mark = if (marked) ShaderSafety.Mark.PAGE else null, seen = seen, keeps = marked,
    )
}
