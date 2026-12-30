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
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.core.content.res.ResourcesCompat
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.ShaderPictures
import com.mtwabpin.kolahal.script.ShaderPictures.Result
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.inkStart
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
 * - Such a shader isn't drawn again until its code changes or the user turns a shader on ([ShaderSafety.turnedOn]): it is marked in a store of its own while it is drawn ([safety]).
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
        if (safety.pageBarred(id)) return Result.Refused("Kolahal stopped while it drew the shader ${asked.shader}\nIt is drawn again when its code changes, or once you turn a shader on")
        val (width, height) = screen(context)
        val look = look(context, asked, meta, width, height)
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
        if (listOfNotNull(asked.value, asked.label, asked.text, asked.caption).isEmpty() && asked.lines.isEmpty()) return Result.Drawn(scene)
        val picture = try {
            scene.copy(Bitmap.Config.ARGB_8888, true)
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            scene.recycle()
        } ?: return Result.Refused("there isn't enough memory for the picture")
        words(Canvas(picture), width, height, asked, look.colors, fonts.get(context))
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
    private fun look(context: Context, asked: ShaderPicture, meta: ShaderMeta, width: Int, height: Int): PictureLook {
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
            screenH = height,
        )
    }

    /**
     * The words, from the foot up: their places are parts of the screen, so they look the same on every phone. The value is
     * large, in the bold one of [fonts], and gets smaller until it fits on its line. Each line's first letter is on one edge. Under them the picture fades to its page's color a little, so
     * they read over any scene.
     *
     * With a [ShaderPicture.text] they start at the top of their room, or stand in the middle of it where it is tall: the
     * text is as large as what the others leave of the room lets it be ([PictureWords.textSize]).
     */
    internal fun words(canvas: Canvas, width: Int, height: Int, asked: ShaderPicture, colors: Map<String, Int>, fonts: Fonts) {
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

        fun block(layout: StaticLayout, gap: Float): Block {
            val ink = if (layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT) 0 else inkStart(layout.getLineBottom(0)) { layout.draw(it) }
            return Block(layout, gap * scale, -ink.toFloat())
        }

        fun block(text: String, paint: TextPaint, lines: Int, spacing: Float, gap: Float, regular: Typeface = fonts.regular): Block {
            val styled = styled(text, colors, regular, fonts.bold)
            val layout =
                StaticLayout.Builder.obtain(styled, 0, styled.length, paint, room)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
                    .setLineSpacing(0f, spacing).setIncludePad(false).build()
            return block(layout, gap)
        }

        val passage = asked.text
        val blocks = ArrayList<Block>()
        asked.value?.let { value ->
            val paint = paint(PictureWords.VALUE, 700, colors.getValue("accent")).apply {
                typeface = fonts.bold
                letterSpacing = PictureWords.VALUE_SPACING
            }
            paint.textSize = PictureWords.valueSize(Layout.getDesiredWidth(styled(value, colors, fonts.bold, fonts.bold), paint), room, scale)
            blocks += block(value, paint, 1, 1f, 0f, regular = fonts.bold)
        }
        asked.label?.let { blocks += block(it, paint(PictureWords.LABEL, 500, fg), 2, 1.1f, PictureWords.LABEL_GAP) }
        val over = blocks.size
        // The first small line in the text's color, those after it quieter. Under a passage they are all quieter than it.
        (listOfNotNull(asked.caption) + asked.lines).forEachIndexed { i, line ->
            val size = if (passage == null) PictureWords.SMALL else PictureWords.SMALL_UNDER_TEXT
            val gap = if (i > 0) 2f else if (passage == null) 5f else PictureWords.UNDER_TEXT
            blocks += block(line, paint(size, 400, if (i == 0 && passage == null) fg else dim), if (i == 0 && asked.caption != null) 2 else 1, 1.2f, gap)
        }
        val foot = height * (1f - PictureWords.BOTTOM)
        val top = height * if (asked.tall) PictureWords.TALL_TOP else PictureWords.TEXT_TOP
        if (passage != null) {
            val paint = paint(PictureWords.TEXT, 400, fg).apply { typeface = Typeface.SERIF }
            val gap = if (over == 0) 0f else PictureWords.OVER_TEXT
            val left = foot - top - gap * scale - blocks.sumOf { it.layout.height + it.gap.toDouble() }.toFloat()
            blocks.add(over, block(passage(passage, paint, room, left, scale) { styled(it, colors, fonts.regular, fonts.bold) }, gap))
        }
        val tall = blocks.withIndex().sumOf { (i, b) -> b.layout.height + if (i == 0) 0.0 else b.gap.toDouble() }.toFloat()
        var y = if (passage == null) foot - tall else if (asked.tall) top + (foot - top - tall) / 2 else top
        val bg = colors.getValue("bg") and 0x00FFFFFF
        val from = y - PictureWords.FADE * scale
        val fade = Paint().apply { shader = LinearGradient(0f, from, 0f, if (passage == null) foot else y, bg, bg or (PictureWords.FADE_ALPHA shl 24), Shader.TileMode.CLAMP) }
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

    /**
     * [text] laid out in [paint]'s letters, [room] px wide and at most [tall] px high: as large as it fits. One too long for
     * the smallest size has its lines closer together, and if that isn't enough it ends early, after a whole sentence
     * ([PictureWords.cut]). [styled] gives it its styles.
     */
    private fun passage(text: String, paint: TextPaint, room: Int, tall: Float, scale: Float, styled: (String) -> CharSequence): StaticLayout {
        // What a font calls its height differs from one to another, so the lines' distance is by the letters' size.
        val own = paint.fontMetrics.run { descent - ascent } / paint.textSize
        var spacing = maxOf(PictureWords.TEXT_LINE / own, 1f)

        // Balanced lines, so the last one isn't a single word.
        fun layout(text: String): StaticLayout {
            val styled = styled(text)
            return StaticLayout.Builder.obtain(styled, 0, styled.length, paint, room).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setLineSpacing(0f, spacing).setIncludePad(false).build()
        }

        val plain = StyledText.plain(text)
        // No size breaks a word in two that a smaller one keeps whole.
        val widest = PictureWords.pieces(plain).maxOfOrNull { paint.measureText(it) } ?: 0f
        val size = PictureWords.textSize(if (widest > room) PictureWords.TEXT * room / widest else PictureWords.TEXT) {
            paint.textSize = it * scale
            layout(text).height <= tall
        }
        paint.textSize = (size ?: PictureWords.TEXT_LEAST) * scale
        if (size == null) spacing = 1f
        var laid = layout(text)
        var end = laid.getLineEnd((0 until laid.lineCount).lastOrNull { laid.getLineBottom(it) <= tall } ?: 0)
        while (laid.height > tall && end > 0) {
            end = PictureWords.cut(plain, end)
            laid = layout(PictureWords.ended(StyledText.take(text, end + 1), plain, end))
            end--
        }
        return laid
    }

    /** The app's JetBrains Mono. */
    internal class Fonts(val regular: Typeface, val bold: Typeface)

    /**
     * The font of the value, and of `fmt.mono` in the other words, whatever font is chosen in Settings. Read once, in the
     * process that draws. Android draws a letter it doesn't have with the phone's fonts, as with any font made from a file.
     */
    internal val fonts = Singleton({ context ->
        fun font(id: Int, style: Int) = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.create(Typeface.MONOSPACE, style)
        Fonts(font(R.font.jetbrains_mono_regular, Typeface.NORMAL), font(R.font.jetbrains_mono_bold, Typeface.BOLD))
    })

    /** [text] with its styles and its colors, the theme's by their roles, as a card draws it, and `fmt.mono` in [regular] or [bold]. */
    private fun styled(text: String, colors: Map<String, Int>, regular: Typeface, bold: Typeface): CharSequence {
        if (!StyledText.has(text)) return text
        val out = SpannableStringBuilder()
        for (span in StyledText.lines(StyledText.inline(text)).flatMap { it.spans }) {
            val from = out.length
            out.append(span.text)
            fun mark(what: Any) = out.setSpan(what, from, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.color?.let { mark(ForegroundColorSpan(colors.getValue(PictureWords.colorName(it)))) }
            // Before bold, which is then in the font already.
            if (StyledText.Style.MONO in span.styles) mark(TypefaceSpan(if (StyledText.Style.BOLD in span.styles) bold else regular))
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
        ShaderSafety.pictures(context).also {
            Shaders.renewMarks(context, it)
            it.pageRecover(ShaderSafety.lastExit(context, "${context.packageName}:script"))
        }
    })
}

/**
 * Gives a run's process what draws its pictures ([ShaderPictures.drawer]). The runs' code is under the screen's and can't
 * name it. Android makes a process's providers before anything else runs in it, so it is there before a run is. It has no data.
 */
class PluginPictureProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ShaderPictures.drawer = ShaderPictures.Drawer(PluginPicture::draw)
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

    /** The sizes a passage can have, in steps of a half, and the small lines' under one. */
    const val TEXT = 25f
    const val TEXT_LEAST = 14f
    const val SMALL_UNDER_TEXT = 14f

    /** How far a passage's lines are apart, by the size of its letters. */
    const val TEXT_LINE = 1.36f

    /** The room over a passage and under it. */
    const val OVER_TEXT = 8f
    const val UNDER_TEXT = 14f

    /** Where the words start that have a passage, as a part of the height: in the lower part, or right under the clock. */
    const val TEXT_TOP = 0.55f
    const val TALL_TOP = 0.28f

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

    /**
     * The largest size of a passage, [most] at the most, at which it [fits], or null when it doesn't at [TEXT_LEAST]: a
     * size that fits means that every smaller one does.
     */
    fun textSize(most: Float, fits: (Float) -> Boolean): Float? {
        if (!fits(TEXT_LEAST)) return null
        var low = 0
        var high = ((minOf(most, TEXT) - TEXT_LEAST) * 2).toInt().coerceAtLeast(0)
        while (low < high) {
            val size = (low + high + 1) / 2
            if (fits(TEXT_LEAST + size / 2f)) low = size else high = size - 1
        }
        return TEXT_LEAST + low / 2f
    }

    /** [text] in the pieces that a line may break between: words, or single letters where a language writes no spaces. */
    fun pieces(text: String): List<String> {
        val breaks = BreakIterator.getLineInstance().apply { setText(text) }
        return generateSequence(breaks.first()) { breaks.next().takeIf { it != BreakIterator.DONE } }
            .zipWithNext { from, to -> text.substring(from, to).trimEnd() }.filter { it.isNotEmpty() }.toList()
    }

    /**
     * How many of the first [end] characters of [text] stay when no more fit: up to the last whole sentence in them, or the
     * last whole word when that sentence would leave less than half.
     */
    fun cut(text: String, end: Int): Int {
        if (end >= text.length) return text.trimEnd().length
        fun upTo(at: Int) = text.substring(0, at.coerceAtLeast(0)).trimEnd().length

        // A piece has the blanks after it: the one that ends past [end] may fit without them.
        fun last(breaks: BreakIterator): Int {
            breaks.setText(text)
            return upTo(breaks.following(end)).takeIf { it in 1..end } ?: upTo(if (breaks.isBoundary(end)) end else breaks.preceding(end))
        }
        val sentence = last(BreakIterator.getSentenceInstance())
        if (sentence > end / 2) return sentence
        val word = text.substring(0, last(BreakIterator.getWordInstance())).trimEnd { !it.isLetterOrDigit() }.length
        return if (word > 0) word else end
    }

    /** [taken], the first [end] characters of [text] with "…" after them: the "…" stands apart from a sentence's end. */
    fun ended(taken: String, text: String, end: Int): String {
        val at = taken.lastIndexOf('…')
        return if (at < 0 || end !in 1..text.length || text[end - 1].isLetterOrDigit()) taken else taken.replaceRange(at, at + 1, " …")
    }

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
