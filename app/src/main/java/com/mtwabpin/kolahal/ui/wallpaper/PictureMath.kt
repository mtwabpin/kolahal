// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.mtwabpin.kolahal.shader.ShaderDate
import com.mtwabpin.kolahal.shader.ShaderFrame
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.UsageValues
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A size a picture can be drawn at ([PictureMath.sizes]): its [id], its [label] (This screen, 2K, 4K) and its pixels.
 */
data class PictureSize(val id: String, val label: String, val width: Int, val height: Int) {
    /** Its pixels as people read them: 2160 × 4800. */
    val pixels: String get() = "$width × $height"
}

/**
 * What a picture is drawn with ([PictureShader]), beside its size: the theme's [colors] by role ([ShaderMeta.COLORS])
 * and whether they are the [dark] ones, the value of each parameter in its header's order ([params]), the moment
 * ([time], in seconds of `time`), the hour ([date], [ShaderDate]; null for now), the arrangement ([seed]), and the
 * screen it is a copy of: its size in pixels ([screenW], [screenH]) and the text cell's size there ([cellW], [cellH]). The phone's
 * battery as it was when the picture was made ([battery], [charging]), and the scene's [photo].
 */
data class PictureLook(
    val colors: Map<String, Int>,
    val dark: Boolean,
    val params: List<Float>,
    val time: Float,
    val date: FloatArray?,
    val seed: Float,
    val screenW: Int,
    val cellW: Float,
    val cellH: Float,
    val battery: Float = 1f,
    val charging: Boolean = false,
    /** The photo of a scene that takes one ([ShaderMeta.image]); null for none. Compared as the same picture, not by its pixels. */
    val photo: Bitmap? = null,
    /** The lists of numbers a plugin gives the shader ([ShaderMeta.data]). */
    val data: Map<String, List<Float>> = emptyMap(),
    /** The screen's height; 0 where the picture has the screen's proportions and its own height says it. */
    val screenH: Int = 0,
) {
    // A FloatArray compares by its values here, so a look made again with the same choices is equal.
    override fun equals(other: Any?): Boolean = other is PictureLook && colors == other.colors && dark == other.dark &&
        params == other.params && time == other.time && date.contentEquals(other.date) && seed == other.seed &&
        screenW == other.screenW && cellW == other.cellW && cellH == other.cellH && battery == other.battery &&
        charging == other.charging && photo === other.photo && data == other.data && screenH == other.screenH

    override fun hashCode(): Int = listOf(colors, dark, params, time, date?.toList(), seed, screenW, cellW, cellH, battery, charging, photo?.let(System::identityHashCode), data, screenH).hashCode()
}

/** Where the page of Lab's pictures has the picture and its controls ([PictureMath.place]). */
enum class PicturePlace {
    /** The picture is the whole window, with the controls over its foot. */
    FOOT,

    /** The picture is the whole window, wider than tall, with the controls over its end. */
    END,

    /** The window has another shape, as in split screen: the whole picture, with the controls beside it. */
    BESIDE,

    /** The same, for a picture wider than the window is: the controls are under it. */
    UNDER;

    /** Whether the picture is the whole window. */
    val fills: Boolean get() = this == FOOT || this == END
}

/** What Lab's pictures work out without Android: the sizes, the file's name, the uniforms of a frame and which controls show. */
object PictureMath {
    /** The short side of a 2K and a 4K picture, in pixels. */
    const val SHORT_2K = 1440
    const val SHORT_4K = 2160

    const val SCREEN = "screen"
    const val K2 = "2k"
    const val K4 = "4k"

    /** How far the Frame control goes, in seconds: as far as `@still` may say ([ShaderMeta.MAX_STILL]). */
    const val MAX_TIME = ShaderMeta.MAX_STILL

    /** The arrangements Shuffle picks from: 0 is the scene's own, as on home. */
    const val MAX_SEED = 999

    /**
     * The sizes offered for a screen of [screenW] × [screenH] pixels: This screen, then 2K and 4K, each at the
     * screen's proportions with that short side. Left out are one that is no larger than the screen, and one that this
     * phone can't draw: with a side longer than [maxSide] (the GPU's largest texture, null when it isn't known).
     */
    fun sizes(screenW: Int, screenH: Int, maxSide: Int?): List<PictureSize> {
        val w = screenW.coerceAtLeast(1)
        val h = screenH.coerceAtLeast(1)
        val short = minOf(w, h)
        fun at(id: String, label: String, side: Int): PictureSize {
            val (pw, ph) = if (w <= h) side to Math.round(side.toDouble() * h / w).toInt() else Math.round(side.toDouble() * w / h).toInt() to side
            return PictureSize(id, label, pw, ph)
        }
        return listOfNotNull(
            at(SCREEN, "This screen", short),
            at(K2, "2K", SHORT_2K).takeIf { SHORT_2K > short },
            at(K4, "4K", SHORT_4K).takeIf { SHORT_4K > short },
        ).filter { maxSide == null || maxOf(it.width, it.height) <= maxSide }
    }

    /** The size a picture has: the one picked ([id]) while it is offered, or else the first, This screen. Null when none can be drawn. */
    fun size(sizes: List<PictureSize>, id: String?): PictureSize? = sizes.firstOrNull { it.id == id } ?: sizes.firstOrNull()

    /** How far a window's shape may be from the picture's and still be filled by it: a size is rounded to whole pixels. */
    private const val SAME_SHAPE = 0.01f

    /** Where the picture and its controls go in a window [width] × [height], for a picture [aspect] as wide as it is tall. */
    fun place(width: Float, height: Float, aspect: Float): PicturePlace {
        val window = if (height > 0f) width / height else aspect
        return when {
            abs(window / aspect - 1f) <= SAME_SHAPE -> if (window > 1f) PicturePlace.END else PicturePlace.FOOT
            window > aspect -> PicturePlace.BESIDE
            else -> PicturePlace.UNDER
        }
    }

    /** The most pixels a frame has while a slider is dragged ([dragScale]). */
    private const val DRAG_PIXELS = 1_000_000f

    /**
     * How much smaller, a side, the picture on the page is drawn while a slider is dragged, when each step of the finger is
     * a new frame of [width] × [height] pixels: a heavy scene then keeps up with the finger. When it lifts, it is drawn whole.
     */
    fun dragScale(width: Int, height: Int): Float = sqrt(DRAG_PIXELS / (width.toFloat() * height).coerceAtLeast(1f)).coerceAtMost(1f)

    /** From this luminance on dark icons are easier to read than white ones. */
    private const val LIGHT = 0.3f

    /** Whether [pixels], a part of a picture under one of Android's bars, are light: the bar's icons are dark there. */
    fun light(pixels: IntArray): Boolean = pixels.isNotEmpty() && pixels.sumOf { Color(it).luminance().toDouble() } / pixels.size > LIGHT

    /** The picture's file name: `kolahal-pond-20261127-193005.png`, for shader [shader] saved [at]. */
    fun fileName(shader: String, at: LocalDateTime): String =
        "kolahal-${shader.replace(Regex("[^A-Za-z0-9_-]"), "-")}-${at.format(STAMP)}.png"

    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    /**
     * The text cell's size in a picture [width] pixels wide, of a screen [screenW] wide where it is [cellW] × [cellH]:
     * as much larger, so a larger picture is a larger copy of the screen and not a finer grid.
     */
    fun cell(cellW: Float, cellH: Float, screenW: Int, width: Int): Pair<Float, Float> {
        val scale = if (screenW > 0) width.toFloat() / screenW else 1f
        return cellW * scale to cellH * scale
    }

    /**
     * The columns and rows of text on the screen that a picture [width] × [height] of [look] is a copy of, as the live
     * wallpaper counts them there ([com.mtwabpin.kolahal.shader.ShaderUniforms]). Counted again in the picture, with a cell
     * made larger or smaller, a rounding error can lose the last one where the cell divides the screen exactly.
     */
    fun grid(look: PictureLook, width: Int, height: Int): Pair<Int, Int> {
        val w = if (look.screenW > 0) look.screenW else width
        val h = when {
            look.screenH > 0 -> look.screenH
            look.screenW > 0 && width > 0 -> Math.round(height.toDouble() * look.screenW / width).toInt()
            else -> height
        }
        return (w / look.cellW).toInt() to (h / look.cellH).toInt()
    }

    /** The `date` uniform of [day] at [minute] of the day (0 to 1439). */
    fun date(day: LocalDate, minute: Int): FloatArray {
        val m = minute.coerceIn(0, MINUTES - 1)
        return ShaderDate.of(day.atTime(m / 60, m % 60))
    }

    /** The question before Kolahal sets a picture as the wallpaper itself, where the phone has no screen of its own for it. */
    const val QUESTION = "Replace your wallpaper?"

    /** What the question says: the old one can't come back, and Kolahal's live wallpaper goes too where it is on ([live]). */
    fun replaces(live: Boolean): String =
        "The picture replaces your wallpaper where you pick. Kolahal can't bring the old one back." +
            if (live) " Kolahal's live wallpaper is replaced too." else ""

    /** Minutes in a day: the hour control goes over them. */
    const val MINUTES = 24 * 60

    /** A minute of the day as a clock shows it: 18:40. */
    fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    /**
     * [frame] filled for one picture [width] × [height] of [look]: its moment, hour and arrangement, the phone's
     * battery, no touch, level, not turned, and no corner or cutout (a picture isn't the screen). The same frame, larger,
     * is the same picture larger, with the same [grid].
     */
    fun frame(look: PictureLook, width: Int, height: Int, frame: ShaderFrame = ShaderFrame()): ShaderFrame = frame.apply {
        this.width = width.toFloat()
        this.height = height.toFloat()
        cols = 0
        left = 0
        val (columns, rows) = grid(look, width, height)
        copyCols = columns
        copyRows = rows
        seconds = look.time
        untouched()
        battery = look.battery
        charging = if (look.charging) 1f else 0f
        tiltX = 0f
        tiltY = 0f
        turnX = 0f
        turnY = 0f
        corner = 0f
        cutout.fill(0f)
        date = look.date
        seed = look.seed
    }

    /**
     * Where the Frame control starts: the moment Battery optimization mode shows first, the header's `@still` or
     * [ShaderStill.FIRST]. At 0 the rain, snow and leaves haven't filled the screen yet.
     */
    fun startTime(meta: ShaderMeta): Float = ShaderStill.moment(meta, 0)

    /** Whether the picture has a moment to pick (Frame): the shader moves by itself and reads `time`. */
    fun hasFrame(meta: ShaderMeta): Boolean = meta.animated && meta.once == null && meta.uniforms.any { it.name == "time" && it.floats == 1 }

    /**
     * Whether the picture has an hour to pick (Time of day): the shader reads `date`, or a parameter follows a value
     * that moves with the time of day ([follows]: what each parameter follows, null for nothing).
     */
    fun hasHour(meta: ShaderMeta, follows: List<String?>): Boolean =
        meta.uniforms.any { it.name == ShaderDate.NAME && it.floats == ShaderDate.FLOATS } || follows.any { it in WallpaperDraws.TIME }

    /** Whether the picture has an arrangement to pick (Shuffle): the shader declares `uniform float seed;`. */
    fun hasSeed(meta: ShaderMeta): Boolean = meta.uniforms.any { it.name == ShaderMeta.SEED && it.floats == 1 }

    /**
     * The values from the phone's use, and [ShaderValues.TODOS], that [params] follow and [given] has none of. Kolahal reads them only
     * for the shaders in use ([com.mtwabpin.kolahal.shader.UsageWatch]), so the picture has to read these itself. What plugins gave is all in [given].
     */
    fun unread(params: List<ShaderParam>, followed: Map<String, String>, given: Map<String, String>): Set<String> =
        params.mapNotNull { ShaderParams.follow(followed, it) }.filter { (UsageValues.has(it) || it == ShaderValues.TODOS) && it !in given }.toSet()

    /**
     * Each parameter's value in a picture: what it follows, worked out from [given] and for the [phone], or else what is [set], as
     * home works them out ([ShaderParams]). [followed] and [formulas] are the picture's own, by parameter. `screen.shader-fade`
     * isn't for a picture: no lines are over it.
     */
    fun values(
        params: List<ShaderParam>,
        set: Map<String, String>,
        followed: Map<String, String>,
        formulas: Map<String, String>,
        phone: ShaderValues.Phone,
        given: Map<String, String>,
    ): List<Float> = params.map { p ->
        ShaderParams.follow(followed, p)
            ?.let { ShaderParams.followed(p, it, ShaderParams.formula(formulas, followed, p), phone, given) }
            ?: ShaderParams.of(set, p)
    }
}
