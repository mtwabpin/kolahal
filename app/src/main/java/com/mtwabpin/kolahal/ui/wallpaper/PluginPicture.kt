// LAST_UPDATED: [2026-12-23 Wed 13:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.core.content.res.ResourcesCompat
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginPictures.Result
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.widgets.ShaderCard
import com.mtwabpin.kolahal.widgets.ShaderPicture
import java.text.BreakIterator

/**
 * The picture of `shader.picture`: one frame of a shader at the size of the phone's screen, with a few words over its
 * lower part. For a lock screen: the words are under its clock and clear of what it has at the bottom, also where Android
 * shows the picture enlarged ([PictureWords.ZOOM]).
 * - It is drawn in the :script process, where runs are, off the screen ([PictureRender]). A shader that takes the graphics
 *   driver down ends the run and nothing of home's.
 * - Such a shader isn't drawn again until its code changes: it is marked in a store of its own while it is drawn ([safety]).
 */
internal object PluginPicture {
    /** Draws [asked], whose shader is [code], for [plugin]. Not on the main thread. [cancelled] is asked while it waits for the frame. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun draw(context: Context, plugin: String, asked: ShaderPicture, code: String, cancelled: () -> Boolean): Result {
        ShaderMeta.problems(code).firstOrNull()?.let { return Result.Refused("the shader ${asked.shader} can't be drawn: $it") }
        val meta = ShaderMeta.parse(code)
        ShaderCard.problem(asked.shader, meta, asked.params, asked.data)?.let { return Result.Refused(it) }
        val safety = safety.get(context)
        val id = ShaderSafety.id("$plugin/${asked.shader}", code)
        if (safety.pageBarred(id)) return Result.Refused("Kolahal stopped while it drew the shader ${asked.shader}\nIt is drawn again when its code changes")
        val (width, height) = screen(context)
        val look = look(context, asked, meta, width)
        safety.begin(id, ShaderSafety.Mark.PAGE)
        val drawn = try {
            PictureRender.draw(code, look, width, height, cancelled)
        } finally {
            safety.cancel(id, ShaderSafety.Mark.PAGE)
        }
        val scene = when (drawn) {
            is PictureResult.Drawn -> drawn.bitmap
            is PictureResult.Failed -> return Result.Refused("the shader ${asked.shader} can't be drawn: ${drawn.why}")
            PictureResult.OutOfMemory -> return Result.Refused("there isn't enough memory for the picture")
            PictureResult.TooLarge -> return Result.Refused("this phone can't draw a picture of $width × $height")
        }
        if (listOfNotNull(asked.value, asked.label, asked.caption).isEmpty() && asked.lines.isEmpty()) return Result.Drawn(scene)
        val picture = try {
            scene.copy(Bitmap.Config.ARGB_8888, true)
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            scene.recycle()
        } ?: return Result.Refused("there isn't enough memory for the picture")
        words(Canvas(picture), width, height, asked, look.colors, valueFont.get(context))
        return Result.Drawn(picture)
    }

    /** The phone's whole screen, held upright, in pixels. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun screen(context: Context): Pair<Int, Int> {
        val bounds = runCatching { context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds }.getOrNull()
        val metrics = context.resources.displayMetrics
        val w = bounds?.width() ?: metrics.widthPixels
        val h = bounds?.height() ?: metrics.heightPixels
        return minOf(w, h) to maxOf(w, h)
    }

    /**
     * What the frame is drawn with: the colors of the theme home has ([SharedSettings]), dark or light as [asked] says or
     * as they are now, and the scene's moment, its own without one ([ShaderStill.moment]).
     */
    private fun look(context: Context, asked: ShaderPicture, meta: ShaderMeta, width: Int): PictureLook {
        // Neither a theme someone made nor the wallpaper's colors are read in this process otherwise.
        CustomThemes.loadForRun(context)
        val theme = SharedSettings.get(context, Keys.THEME)
        if (MaterialYou.isOne(theme)) MaterialYouPalettes.refresh(context)
        val config = context.resources.configuration
        val night = config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = asked.dark ?: (SharedSettings.get(context, Keys.THEME_ALWAYS_DARK) || night)
        fun px(size: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.toFloat(), context.resources.displayMetrics)
        val (cellW, cellH) = WallpaperState.cell(px(SharedSettings.get(context, Keys.FONT_SIZE)), px(SharedSettings.get(context, Keys.LOG_LINE_HEIGHT)))
        return PictureLook(
            colors = WallpaperWriter.colors(Palettes.named(theme, dark)),
            dark = dark,
            params = ShaderCard.params(meta, asked.params),
            time = asked.time ?: ShaderStill.moment(meta, 0),
            date = null,
            seed = 0f,
            screenW = width,
            cellW = cellW,
            cellH = cellH,
            data = asked.data,
        )
    }

    /**
     * The words, from the foot up: their places are parts of the screen, so they look the same on every phone. The value is
     * large, in [valueFont], and gets smaller until it fits on its line; its first letter stands exactly over the label's. Under them the picture fades to its page's color a little, so
     * they read over any scene.
     */
    private fun words(canvas: Canvas, width: Int, height: Int, asked: ShaderPicture, colors: Map<String, Int>, valueFont: Typeface) {
        val scale = PictureWords.scale(width, height)
        val side = PictureWords.side(width, scale)
        val room = (width - 2 * side).toInt().coerceAtLeast(1)
        val fg = colors.getValue("fg")
        val dim = colors.getValue("dim")
        fun paint(size: Float, weight: Int, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size * scale
            typeface = Typeface.create(Typeface.DEFAULT, weight, false)
            this.color = color
        }

        class Block(val layout: StaticLayout, val gap: Float, val shift: Float)

        fun block(text: String, paint: TextPaint, lines: Int, spacing: Float, gap: Float, shift: Float = 0f): Block {
            // Always with spans: Android draws a line without them another way, which starts elsewhere with a letter spacing.
            val styled = SpannableString(styled(text, colors))
            return Block(
                StaticLayout.Builder.obtain(styled, 0, styled.length, paint, room)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
                    .setLineSpacing(0f, spacing).setIncludePad(false).build(),
                gap * scale,
                shift,
            )
        }

        val blocks = ArrayList<Block>()
        asked.value?.let { value ->
            val paint = paint(PictureWords.VALUE, 700, colors.getValue("accent")).apply {
                typeface = valueFont
                letterSpacing = PictureWords.VALUE_SPACING
            }
            val text = SpannableString(styled(value, colors))
            paint.textSize = PictureWords.valueSize(Layout.getDesiredWidth(text, paint), room, scale)
            val over = asked.label?.let { bearing(styled(it, colors), paint(PictureWords.LABEL, 500, fg)) } ?: 0
            blocks += block(value, paint, 1, 1f, 0f, shift = (over - bearing(text, paint)).toFloat())
        }
        asked.label?.let { blocks += block(it, paint(PictureWords.LABEL, 500, fg), 2, 1.1f, PictureWords.LABEL_GAP) }
        // The first small line in the text's color, those after it quieter.
        (listOfNotNull(asked.caption) + asked.lines).forEachIndexed { i, line ->
            blocks += block(line, paint(PictureWords.SMALL, 400, if (i == 0) fg else dim), if (i == 0 && asked.caption != null) 2 else 1, 1.2f, if (i == 0) 5f else 2f)
        }
        val tall = blocks.withIndex().sumOf { (i, b) -> b.layout.height + if (i == 0) 0.0 else b.gap.toDouble() }.toFloat()
        val foot = height * (1f - PictureWords.BOTTOM)
        var y = foot - tall
        val bg = colors.getValue("bg") and 0x00FFFFFF
        val from = y - PictureWords.FADE * scale
        val fade = Paint().apply { shader = LinearGradient(0f, from, 0f, foot, bg, bg or (PictureWords.FADE_ALPHA shl 24), Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, from, width.toFloat(), height.toFloat(), fade)
        blocks.forEachIndexed { i, b ->
            if (i > 0) y += b.gap
            canvas.save()
            canvas.translate(side + b.shift, y)
            b.layout.draw(canvas)
            canvas.restore()
            y += b.layout.height
        }
    }

    /** How far right of its start the first letter of [text] is drawn, in px. 0 for a text that runs from the right. */
    private fun bearing(text: CharSequence, paint: TextPaint): Int {
        val plain = text.toString()
        if (plain.isEmpty() || TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(plain, 0, plain.length)) return 0
        val at = TextPaint(paint)
        // As the layout draws a line's first letter: without the half of the letter spacing before it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) at.flags = at.flags or Paint.TEXT_RUN_FLAG_LEFT_EDGE
        val letter = BreakIterator.getCharacterInstance().apply { setText(plain) }.next()
        return Rect().also { at.getTextBounds(plain, 0, letter, it) }.left
    }

    /**
     * The value's font: the app's JetBrains Mono, bold, whatever font is chosen in Settings. Read once, in the process that
     * draws. Android draws a letter it doesn't have with the phone's fonts, as with any font made from a file.
     */
    internal val valueFont = Singleton({ context ->
        runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono_bold) }.getOrNull() ?: Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    })

    /** [text] with its styles and its colors, the theme's by their roles, as a card draws it. */
    private fun styled(text: String, colors: Map<String, Int>): CharSequence {
        if (!StyledText.has(text)) return text
        val out = SpannableStringBuilder()
        for (span in StyledText.lines(StyledText.inline(text)).flatMap { it.spans }) {
            val from = out.length
            out.append(span.text)
            fun mark(what: Any) = out.setSpan(what, from, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.color?.let { mark(ForegroundColorSpan(colors.getValue(PictureWords.colorName(it)))) }
            if (StyledText.Style.BOLD in span.styles) mark(StyleSpan(Typeface.BOLD))
            if (StyledText.Style.ITALIC in span.styles) mark(StyleSpan(Typeface.ITALIC))
            if (StyledText.Style.UNDERLINE in span.styles) mark(UnderlineSpan())
            if (StyledText.Style.STRIKE in span.styles) mark(StrikethroughSpan())
        }
        return out
    }

    /**
     * The marks of the shaders drawn here, apart from home's, whose file only the main process may read. What the last
     * :script process was drawing when it crashed is barred as this is made, once in each process.
     */
    private val safety = Singleton({ context ->
        ShaderSafety(Marks(context)).also { it.pageRecover(ShaderSafety.lastExit(context, "${context.packageName}:script")) }
    })

    /** The marks in the database: each is written when [set] returns. */
    private class Marks(context: Context) : ShaderSafety.Store {
        private val store = KvStore(context, Stores.WORKER)
        override fun get(key: String): String? = store.get(PREFIX + key)
        override fun set(key: String, value: String?, now: Boolean) = store.set(PREFIX + key, value)
    }

    private const val PREFIX = "picture:"
}

/**
 * Gives a run's process what draws its pictures ([PluginPictures.drawer]). The runs' code is under the screen's and can't
 * name it. Android makes a process's providers before anything else runs in it, so it is there before a run is. It has no data.
 */
class PluginPictureProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PluginPictures.drawer = PluginPictures.Drawer(PluginPicture::draw)
        return true
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
}

/** Where the words of a picture go, for a screen of 360 × 800 that every other is measured against. Pure. */
internal object PictureWords {
    /**
     * How much larger than it is Android shows a picture set as the wallpaper, about its center: `config_wallpaperMaxScale`,
     * while nothing is open over it. A phone's maker may have set it to 1.
     */
    const val ZOOM = 1.1f

    /** The room at each side as seen at [ZOOM] ([side]), and the text sizes. */
    const val SIDE = 24f
    const val VALUE = 60f
    const val VALUE_LEAST = 18f
    const val VALUE_SPACING = -0.06f
    const val LABEL = 18f
    const val SMALL = 12f

    /**
     * The part of the picture's height left free under the words, for the lock screen's padlock and shortcuts. At [ZOOM]
     * their foot is seen at 80% of the screen's height, and a Pixel's padlock has its middle at 88%.
     */
    const val BOTTOM = 0.23f

    /** How far over the words the fade starts, and its alpha at their foot, of 255. */
    const val FADE = 40f
    const val FADE_ALPHA = 0x80

    /** The room between the value's line and the label's. The value's font has some of its own under its letters. */
    const val LABEL_GAP = 4.6f

    private const val WIDTH = 360f
    private const val HEIGHT = 800f

    /** How much larger than the measure a screen of [width] × [height] px is: by its shorter fit, so the words never reach the clock on a wide one. */
    fun scale(width: Int, height: Int): Float = minOf(width / WIDTH, height / HEIGHT)

    /** The room at each side of a picture [width] px wide, in px: what [ZOOM] leaves of it is [SIDE] at this [scale]. */
    fun side(width: Int, scale: Float): Float = width / 2f - (width / 2f - SIDE * scale) / ZOOM

    /** The value's text size in px: [VALUE], or what lets a line that is [wide] px at that size fit in [room], but [VALUE_LEAST] at the least. */
    fun valueSize(wide: Float, room: Int, scale: Float): Float =
        if (wide <= room) VALUE * scale else maxOf(VALUE * scale * room / wide * 0.98f, VALUE_LEAST * scale)

    /** The name of a color role in a shader's colors ([ShaderMeta.COLORS]). */
    fun colorName(role: StyledText.ColorRole): String = when (role) {
        StyledText.ColorRole.ACCENT -> "accent"
        StyledText.ColorRole.LINK -> "link"
        StyledText.ColorRole.INFO -> "info"
        StyledText.ColorRole.MUTED -> "dim"
        StyledText.ColorRole.TEXT -> "fg"
        StyledText.ColorRole.GOOD -> "good"
        StyledText.ColorRole.WARN -> "warn"
        StyledText.ColorRole.BAD -> "error"
    }
}
