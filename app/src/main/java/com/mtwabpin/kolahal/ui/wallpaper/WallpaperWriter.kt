// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.content.Context
import android.util.TypedValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.Palette
import com.mtwabpin.kolahal.ui.theme.Palettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb

/** Writes [WallpaperState] while a shader is the live wallpaper's, whenever something it has changes. Main process. */
object WallpaperWriter {
    /** Changes that come together, as a slider's do, are written once. */
    private const val TOGETHER_MS = 120L

    private var last: WallpaperState? = null

    /**
     * The phone's own colors, again when they change (Android's Wallpaper & style): the `material-you` themes
     * have them, and no setting changes with them. With another theme the state stays the same, and isn't written.
     */
    private fun phoneColors() = snapshotFlow { MaterialYouPalettes.of(dark = true) to MaterialYouPalettes.of(dark = false) }

    @OptIn(FlowPreview::class)
    suspend fun run(context: Context) {
        val config = Config.get(context)
        combine(
            WallpaperChoice.name,
            merge(ShaderParams.values, ShaderParams.follows, ShaderParams.formulas, ShaderValues.given, ShaderStill.count, phoneColors(), WallpaperChoice.again),
            Shaders.version, config.version, ShaderImages.version,
        ) { name, _, _, _, _ -> name }
            .debounce(TOGETHER_MS)
            .collect { name ->
                withContext(Dispatchers.IO) { Quietly.run(context, "Writing the live wallpaper") { write(context, config, name) } }
            }
    }

    /** Each time home shows: whether the wallpaper gave its shader up meanwhile, which the log then says ([WallpaperChoice.look]). */
    suspend fun look(context: Context, lifecycle: Lifecycle) = lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        withContext(Dispatchers.IO) { WallpaperChoice.look(context) }
    }

    /**
     * Also when none was chosen: the wallpaper can be picked in Android's own list. With none installed that it could draw,
     * the state has no code, and the wallpaper is the theme's color ([WallpaperState.code]).
     */
    private fun write(context: Context, config: Config, chosen: String?) {
        val drawn = WallpaperChoice.drawn(chosen)
        val name = drawn.orEmpty()
        val now = if (drawn == null) "" else Shaders.source(context, name) ?: return
        // What the wallpaper has is kept while only what its header says is another: a new state draws it again.
        val before = last ?: WallpaperState.read(context)
        val code = before?.code?.takeIf { before.name == name && ShaderMeta.sameDrawing(it, now) } ?: now
        val theme = config[Keys.THEME]
        val follows = ShaderParams.follows.value[name].orEmpty()
        val meta = ShaderMeta.parse(code)
        val metrics = context.resources.displayMetrics
        // Both are sizes of text, as home's grid takes them.
        fun px(size: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.toFloat(), metrics)
        val (cellW, cellH) = WallpaperState.cell(px(config[Keys.FONT_SIZE]), px(config[Keys.LOG_LINE_HEIGHT]))
        val still = config[Keys.SHADER_STILL]
        val state = WallpaperState(
            name = name,
            code = code,
            set = ShaderParams.values.value[name].orEmpty(),
            follows = follows,
            formulas = ShaderParams.formulas.value[name].orEmpty(),
            given = WallpaperState.followed(meta.params, follows, ShaderValues.given.value),
            dark = colors(Palettes.named(theme, dark = true)),
            light = colors(Palettes.named(theme, dark = false)),
            phoneTheme = if (MaterialYou.isOne(theme)) theme else "",
            alwaysDark = config[Keys.THEME_ALWAYS_DARK],
            cellW = cellW,
            cellH = cellH,
            touch = config[Keys.SHADER_TOUCH],
            still = still,
            fps = ShaderClock.most(config[Keys.SHADER_FPS]),
            redraw = if (still) ShaderStill.count.value else 0,
            // The wallpaper reads the photo's file itself: this tells it when it is another.
            photo = meta.image?.let { ShaderImages.stamp(context, name, it.name) } ?: 0L,
            again = WallpaperChoice.again.value,
        )
        if (state == last) return
        // In a new process: the file may hold it already, and then it isn't written and synced again.
        if (last == null && before == state) {
            last = state
            return
        }
        WallpaperState.write(context, state)
        last = state
    }

    /** The colors of [p] by the names shaders know them by ([com.mtwabpin.kolahal.shader.ShaderMeta.COLORS]). */
    internal fun colors(p: Palette): Map<String, Int> = mapOf(
        "bg" to p.bg, "surface" to p.surface, "fg" to p.fg, "dim" to p.dim, "accent" to p.prompt,
        "error" to p.error, "warn" to p.warn, "good" to p.good, "info" to p.info, "link" to p.link,
    ).mapValues { it.value.toArgb() }
}
