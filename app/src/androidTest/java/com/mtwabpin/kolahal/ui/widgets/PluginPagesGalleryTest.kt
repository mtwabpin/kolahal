// LAST_UPDATED: [2026-12-24 Thu 16:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.PictureTool
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.comic
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.script.Fmt
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.min

/**
 * Pictures of plugins' pages (`page.show`) as the pages' window draws them, from what each plugin
 * handed `page.show`, as JSON: each goes through the real parser ([PageParser]) and is drawn by
 * [PluginPageScreen] with its top bar, views, cards and row of buttons. It is a tool, for looking at
 * the pages: it checks only that pictures were made.
 *
 * Its input is a folder on the device that the shell can read (the `pages` instrumentation argument,
 * else `/data/local/tmp/kolahal-pages`), with an `index.tsv`: a line for each picture, `name`, the
 * JSON file's name, the plugin's title (the top bar names it, as it names the plugin) and how to draw
 * it: `dark` (Kolahal's default theme) or `light` (its light version), or `large` (dark, at the largest
 * font size, 200%). After a dash come `font13` (font size 1.3) and `narrow` (320 dp wide), such as `light-narrow`. A JSON's text may hold fmt's styles as tokens, U+E000, `["name", args…]`, U+E001,
 * which become the real styled text here ([Tokens]). An `image` or a side's `mark` with an https link
 * gets a stand-in picture, as if it had been downloaded.
 *
 * Each picture is saved twice in `files/gallery-pages`: `<name>.png`, the whole page, as tall as
 * its cards, with the row of buttons at its end; and `<name>-screen.png`, the first screen as a
 * person sees it. A page the parser refuses is named in `errors.txt` with its error.
 *
 *     adb push <folder>/. /data/local/tmp/kolahal-pages
 *     adb pull /sdcard/Android/data/com.mtwabpin.kolahal.debug/files/gallery-pages
 */
@RunWith(AndroidJUnit4::class)
class PluginPagesGalleryTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val viewModels = TestViewModels()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val paletteBefore = Term.palette
    private val input = InstrumentationRegistry.getArguments().getString("pages") ?: "/data/local/tmp/kolahal-pages"
    private val pictures = mutableListOf<File>()

    /** One picture to draw: [page] under [plugin]'s name, at [heightDp] (null: the window's), in [variant]. */
    private data class Shot(val page: PluginPage, val plugin: String, val variant: String, val heightDp: Float?)

    private var shown by mutableStateOf<Shot?>(null)

    /** The layer the shown page draws into, and the graphics context that makes more. */
    private var layer: GraphicsLayer? = null
    private var graphics: GraphicsContext? = null

    /** The bottom navigation bar's height, in pixels. */
    private var navigationPx = 0

    @Before
    fun setUp() {
        config.preview(Keys.CLOCK_24H, "on")
    }

    @After
    fun tearDown() {
        Term.palette = paletteBefore
        config.preview(Keys.CLOCK_24H, null)
        pictures.forEach { it.delete() }
        LogImages.trim()
    }

    @Test
    @PictureTool
    fun everyPageIsDrawnAndSaved() {
        val out = checkNotNull(context.getExternalFilesDir("gallery-pages")) { "no external files" }
        out.listFiles()?.forEach { it.delete() }
        val vm = viewModels.terminal(context.applicationContext as Application)
        val errors = StringBuilder()
        val index = shell("cat $input/index.tsv").lines().map { it.split('\t') }.filter { it.size >= 4 }
        assertTrue("no index.tsv in $input", index.isNotEmpty())
        // Each shot is drawn by its key, so a new page starts afresh.
        compose.setContent {
            val shot = shown
            if (shot != null) key(shot) {
                val base = LocalDensity.current
                val density = if ("large" in shot.variant) fontOf(LARGE_FONT) else if ("font13" in shot.variant) fontOf(1.3f) else base
                navigationPx = WindowInsets.navigationBars.getBottom(base)
                graphics = LocalGraphicsContext.current
                val drawn = rememberGraphicsLayer()
                layer = drawn
                CompositionLocalProvider(LocalDensity provides density) {
                    KolahalTheme {
                        Box(
                            Modifier
                                .then(if ("narrow" in shot.variant) Modifier.width(320.dp) else Modifier.fillMaxWidth())
                                .then(
                                    shot.heightDp?.let { Modifier.wrapContentHeight(Alignment.Top, unbounded = true).requiredHeight(it.dp) }
                                        ?: Modifier.fillMaxHeight()
                                )
                                .drawWithContent {
                                    drawn.record { this@drawWithContent.drawContent() }
                                    drawLayer(drawn)
                                }
                                .background(Term.bg)
                        ) { PluginPageScreen(vm) }
                    }
                }
            }
        }
        for ((name, file, plugin, variant) in index) {
            val page = try {
                parse(shell("cat $input/$file"))
            } catch (e: Exception) {
                errors.append("$name\t${e.message}\n")
                continue
            }
            Term.palette = Palettes.named(Keys.THEME.default, dark = "light" !in variant)
            standInPictures(page)
            instrumentation { vm.pluginPage.value = PluginPageState(plugin, "", page, shownAt = System.currentTimeMillis()) }
            // The whole page: drawn tall first, to find where its cards end, then as tall as they need.
            val tallDp = TALL_DP
            draw(Shot(page, plugin, variant, tallDp))
            val needed = neededDp(page, tallDp)
            draw(Shot(page, plugin, variant, needed))
            save(File(out, "$name.png"))
            draw(Shot(page, plugin, variant, null))
            save(File(out, "$name-screen.png"))
        }
        File(out, "errors.txt").writeText(errors.toString())
        assertTrue("no picture made", (out.listFiles()?.size ?: 0) > 1)
    }

    private fun instrumentation(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    /** A density at font size [scale], with Android's own scaling of large text. */
    private fun fontOf(scale: Float): Density {
        val c = Configuration(context.resources.configuration).apply { fontScale = scale }
        return Density(context.createConfigurationContext(c))
    }

    /** Shows [shot] and waits until it and its pictures are drawn. */
    private fun draw(shot: Shot) {
        shown = shot
        compose.waitForIdle()
        // Pictures and app icons load off the main thread.
        Thread.sleep(PICTURES_MS)
        compose.waitForIdle()
    }

    /**
     * How tall [page] needs its window to be to show every card, from the tall drawing at [tallDp]:
     * where its last card ends, the room under the cards, and the row of buttons (or the navigation bar).
     */
    private fun neededDp(page: PluginPage, tallDp: Float): Float {
        val density = context.resources.displayMetrics.density
        val rows = (page.cards.last().spec as? WidgetSpec.Rows)?.items?.size ?: 0
        val end = compose.pageEndDp(page.cards.size - 1, rows, compose.density) ?: return tallDp
        val hasRow = page.buttons.isNotEmpty() || page.previous != null || page.next != null
        val barTop = if (hasRow) {
            // A name left out has no button: the first of the row that is there.
            val i = (0..2).first { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(pageButtonTag(it)), true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTagNow(pageButtonTag(i)).getUnclippedBoundsInRoot().top.value - ROW_PADDING_DP
        } else tallDp - navigationPx / density
        return min(tallDp, end + BELOW_CARDS_DP + (tallDp - barTop))
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTagNow(tag: String) =
        onNode(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true)

    /** Saves what the shown page's layer drew, in strips the GPU can make, put together here. */
    private fun save(file: File) {
        val full = checkNotNull(layer)
        val context = checkNotNull(graphics)
        val size = full.size
        val picture = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        var top = 0
        while (top < size.height) {
            val h = min(STRIP_PX, size.height - top)
            val strip = runBlocking {
                withContext(Dispatchers.Main) {
                    val part = context.createGraphicsLayer()
                    try {
                        val y = top.toFloat()
                        part.record(Density(1f), LayoutDirection.Ltr, IntSize(size.width, h)) {
                            translate(top = -y) { drawLayer(full) }
                        }
                        part.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        context.releaseGraphicsLayer(part)
                    }
                }
            }
            canvas.drawBitmap(strip, 0f, top.toFloat(), Paint())
            strip.recycle()
            top += h
        }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        picture.recycle()
        assertTrue("${file.name} is empty", file.length() > 0)
    }

    /** [text] as a page: fmt's tokens made real, then read as `page.show` reads it. */
    private fun parse(text: String): PluginPage {
        val raw = Tokens.expandAll(Json.decode(text)) as? Map<*, *> ?: error("not a JSON object")
        return PageParser.parse(raw, text = { it }, link = { it })
    }

    /** A picture on disk for each https picture of [page]: a comic for xkcd's, else a plain one. */
    private fun standInPictures(page: PluginPage) {
        val links = page.cards.flatMap { card ->
            when (val s = card.spec) {
                is WidgetSpec.Image -> listOf(s.image)
                is WidgetSpec.Rows -> s.items.mapNotNull { it.image }
                is WidgetSpec.Versus -> s.sides.mapNotNull { it.mark }
                else -> emptyList()
            }
        }.filter { it.startsWith("https://") }
        for (link in links) {
            val file = downloadedPicture(link)
            if (file.exists()) continue
            val bitmap = if ("xkcd" in link) comic(Term.palette) else plain(link)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            pictures += file
        }
    }

    /** A picture with a color and a circle of its own for each [link]. */
    private fun plain(link: String): Bitmap {
        val hue = (link.hashCode() and 0xffff) % 360
        val picture = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.35f, 0.55f)))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.HSVToColor(floatArrayOf((hue + 40f) % 360, 0.3f, 0.85f)) }
        canvas.drawCircle(110f, 90f, 60f, paint)
        return picture
    }

    /**
     * fmt's styles, as the harness writes them: U+E000, a JSON list of the call's name and its
     * arguments, U+E001. Each becomes what fmt gives a plugin in the app: the innermost first, so a
     * style inside a table's cell is real before the table is made.
     */
    private object Tokens {
        private val TOKEN = Regex("([^]*)")
        private val fmt = Fmt(now = { TimeFormats.Now.system(clock24 = true) }, text = ::text)

        fun expandAll(v: Any?): Any? = when (v) {
            is String -> expand(v)
            is Map<*, *> -> v.mapValues { expandAll(it.value) }
            is List<*> -> v.map { expandAll(it) }
            else -> v
        }

        fun expand(s: String): String {
            var t = s
            while (true) {
                val m = TOKEN.find(t) ?: return t
                val call = Json.decode(m.groupValues[1]) as List<*>
                val made = call(call[0] as String, call.drop(1))
                val before = t.substring(0, m.range.first)
                // Inside another token's JSON the result is a JSON string's content.
                val nested = before.count { it == '' } > before.count { it == '' }
                t = t.replaceRange(m.range, if (nested) Json.stringify(made).removeSurrounding("\"") else made)
            }
        }

        private fun text(v: Any?): String = when (v) {
            null -> "nil"
            is String -> v
            is Double -> Json.numberText(v)
            is Map<*, *>, is List<*> -> Json.stringify(v)
            else -> v.toString()
        }

        private fun call(name: String, a: List<Any?>): String = when (name) {
            "bold" -> StyledText.wrap(StyledText.Style.BOLD, text(a.getOrNull(0)))
            "italic" -> StyledText.wrap(StyledText.Style.ITALIC, text(a.getOrNull(0)))
            "underline" -> StyledText.wrap(StyledText.Style.UNDERLINE, text(a.getOrNull(0)))
            "strike" -> StyledText.wrap(StyledText.Style.STRIKE, text(a.getOrNull(0)))
            "mono" -> StyledText.wrap(StyledText.Style.MONO, text(a.getOrNull(0)))
            "code" -> StyledText.wrap(StyledText.Style.CODE, text(a.getOrNull(0)))
            "color" -> StyledText.color(Fmt.color("fmt.color", a.getOrNull(0)?.toString()), text(a.getOrNull(1)))
            "list" -> StyledText.list((a[0] as List<*>).map(::text), numbered = a.getOrNull(1) == true)
            "table" -> {
                val opts = a.getOrNull(1) as? Map<*, *>
                StyledText.table(
                    (a[0] as List<*>).map { r -> (r as List<*>).map { if (it == null) "" else text(it) } },
                    header = opts?.get("header") == true,
                    align = opts?.get("align")?.toString().orEmpty(),
                )
            }
            "tag" -> fmt.tag(a)
            "link" -> fmt.link(a)
            "bar" -> fmt.bar(a)
            "bars" -> fmt.bars(a)
            "ranges" -> fmt.ranges(a)
            "stats" -> fmt.stats(a)
            "plain" -> StyledText.plain(text(a.getOrNull(0)))
            else -> error("no fmt.$name")
        }
    }

    private companion object {
        /** The height a page is first drawn at, to find where its cards end. */
        const val TALL_DP = 9000f

        /** The room under the last card ([PageCards]'s bottom padding over the bar). */
        const val BELOW_CARDS_DP = 16f

        /** The room over a page's row of buttons ([PageButtons]). */
        const val ROW_PADDING_DP = 12f

        /** The largest font size Android offers. */
        const val LARGE_FONT = 2f

        /** How long pictures and icons get to load. */
        const val PICTURES_MS = 700L

        /** The tallest strip the GPU makes at once. */
        const val STRIP_PX = 4096
    }
}
