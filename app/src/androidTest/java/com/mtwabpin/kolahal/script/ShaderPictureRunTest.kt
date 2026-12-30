// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.ui.wallpaper.PictureWords
import com.mtwabpin.kolahal.ui.wallpaper.PluginPicture
import com.mtwabpin.kolahal.widgets.ShaderPicture
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `shader.picture`: the picture's size, its words, what it refuses, and both languages. */
@RunWith(AndroidJUnit4::class)
class ShaderPictureRunTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val shaders get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** The runs here are in the test's process, where no provider sets what draws. */
    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ShaderPictures.drawer = ShaderPictures.Drawer(PluginPicture::draw)
    }

    @After
    fun tearDown() {
        ShaderPictures.drawer = null
        scripts.byName("picturer")?.let { scripts.delete(it.id) }
    }

    private fun script(code: String, lang: ScriptLang = ScriptLang.LUA) = scripts.create("picturer", lang, code)

    private fun host(s: Script) = HostApi(context, s.name, scriptId = s.id, notifyEnabled = false, grants = scripts.byId(s.id)!!.grants)

    private fun run(s: Script) = runBlocking { ScriptEngine.forLang(s.lang).run(s.code, s.name, host(s), timeoutMs = 20_000, repl = false) }

    /** The value's font is the app's own, and Android's fonts draw the letters it doesn't have. */
    @Test
    fun aValueInAnyScriptHasItsLetters() {
        val paint = Paint().apply { typeface = PluginPicture.fonts.get(context).bold }
        assertEquals("a fixed width", paint.measureText("i"), paint.measureText("W"))
        for (letter in listOf("Fe", "नमस्ते", "铁", "🙂")) for (at in letter.codePoints().toArray()) {
            assertTrue(letter, paint.hasGlyph(String(Character.toChars(at))))
        }
    }

    /** On a flat ground 1080 px wide, each line's leftmost ink is on one edge: the symbol, the name, the caption and the lines. */
    @Test
    fun theLinesStartOnOneEdge() {
        val ground = 0xFF000000.toInt()
        val colors = listOf("fg", "dim", "accent", "warn").associateWith { 0xFFFFFFFF.toInt() } + ("bg" to ground)
        val edge = PictureWords.side(1080, 3f)
        for ((symbol, name) in listOf("Fe" to "Iron", "Cm" to "Curium", "W" to "Tungsten", "I" to "Iodine")) {
            // As a plugin gives it, with a color; without one Android draws a line another way.
            for (value in listOf(symbol, StyledText.color(StyledText.ColorRole.WARN, symbol))) {
                val picture = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply { eraseColor(ground) }
                val asked = ShaderPicture(
                    "pond", value = value, label = name, caption = "Number 26, mass 55.845",
                    lines = listOf("Transition metal", StyledText.wrap(StyledText.Style.MONO, "Shells 2, 8, 14, 2")),
                )
                PluginPicture.words(Canvas(picture), 1080, 2400, asked, colors, PluginPicture.fonts.get(context))
                // The first pixel with ink in each row, and the rows as lines: a row without ink is between two.
                val row = IntArray(1080)
                val lines = ArrayList<Int>()
                var open = false
                for (y in 0 until 2400) {
                    picture.getPixels(row, 0, 1080, 0, y, 1080, 1)
                    val x = row.indexOfFirst { Color.red(it) >= 64 }
                    if (x >= 0) if (open) lines[lines.lastIndex] = minOf(lines.last(), x) else lines += x
                    open = x >= 0
                }
                assertEquals("$name: $lines", 5, lines.size)
                assertTrue("$name: $lines", lines.max() - lines.min() <= 1)
                assertTrue("$name: $lines, and the edge at $edge", lines.all { kotlin.math.abs(it - edge) <= 1.5f })
            }
        }
    }

    /**
     * A passage and the small lines under it stay in their room, whatever its length, and take most of it when it is long.
     * With `tall` that room starts right under the clock, and a short one stands in the middle of it.
     */
    @Test
    fun aPassageStaysInItsRoom() {
        val ground = 0xFF000000.toInt()
        val colors = listOf("fg", "dim", "accent").associateWith { 0xFFFFFFFF.toInt() } + ("bg" to ground)
        fun rows(text: String, tall: Boolean): IntRange {
            val picture = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply { eraseColor(ground) }
            val asked = ShaderPicture("pond", text = text, tall = tall, lines = listOf("Walden", "Henry David Thoreau"))
            PluginPicture.words(Canvas(picture), 1080, 2400, asked, colors, PluginPicture.fonts.get(context))
            val row = IntArray(1080)
            val ink = (0 until 2400).filter { y ->
                picture.getPixels(row, 0, 1080, 0, y, 1080, 1)
                row.any { Color.red(it) >= 64 }.also { some -> if (some) assertTrue("its sides at $y", (row.take(80) + row.takeLast(80)).none { Color.red(it) >= 64 }) }
            }
            picture.recycle()
            return ink.first()..ink.last()
        }
        val sentence = "I went to the woods because I wished to live deliberately. "
        for (tall in listOf(false, true)) {
            val room = (2400 * if (tall) PictureWords.TALL_TOP else PictureWords.TEXT_TOP).toInt()..(2400 * (1 - PictureWords.BOTTOM)).toInt()
            for (times in listOf(1, 3, 6, 12, 33)) {
                val ink = rows(sentence.repeat(times).trim(), tall)
                assertTrue("$times, tall $tall: $ink in $room", ink.first >= room.first && ink.last <= room.last)
                if (times >= 12) assertTrue("$times, tall $tall: $ink fills $room", ink.last - ink.first > 0.8f * (room.last - room.first))
            }
            val short = rows("Our life is frittered away by detail.", tall)
            if (tall) assertEquals("in the middle", (room.first + room.last) / 2f, (short.first + short.last) / 2f, 40f)
            else assertTrue("at the top: $short in $room", short.first - room.first < 60)
        }
        // A language without spaces between words, and one word longer than a line.
        for (text in listOf("我到林中去因为我希望谨慎地生活".repeat(20), "a".repeat(120))) {
            val ink = rows(text, false)
            assertTrue("$ink", ink.first >= (2400 * PictureWords.TEXT_TOP).toInt() && ink.last <= (2400 * (1 - PictureWords.BOTTOM)).toInt())
        }
    }

    @Test
    fun aPictureIsAsLargeAsTheScreenAndHasItsWords() {
        assumeTrue("shaders need Android 13", shaders)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        // A scene that reads no clock: Pond changes with the time of day, from one picture to the next.
        val code = PluginPack.shader(context, "picturer", "meadow")!!
        fun draw(asked: ShaderPicture) =
            (PluginPicture.draw(context, "picturer", asked, code) { false } as ShaderPictures.Result.Drawn).bitmap
        val plain = draw(ShaderPicture("meadow", dark = true))
        val words = draw(ShaderPicture("meadow", dark = true, value = "Fe", label = "Iron", lines = listOf("Number 26")))
        assertTrue(plain.height > plain.width)
        assertEquals(plain.width to plain.height, words.width to words.height)
        // The top half is the scene alone; the words are in the lower one.
        fun differ(from: Int, to: Int) = (from until to step 7).sumOf { y -> (0 until plain.width step 7).count { x -> plain.getPixel(x, y) != words.getPixel(x, y) } }
        assertEquals(0, differ(0, plain.height / 2))
        assertTrue(differ(plain.height / 2, plain.height) > 100)
    }

    /** One that was being drawn when the runs' process ended isn't drawn again, until a shader is turned on. */
    @Test
    fun aShaderTurnedOnFreesABarredPicture() {
        assumeTrue("shaders need Android 13", shaders)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val code = PluginPack.shader(context, "picturer", "meadow")!!
        fun draw() = PluginPicture.draw(context, "picturer", ShaderPicture("meadow"), code) { false }
        assertTrue(draw() is ShaderPictures.Result.Drawn)
        val marks = ShaderSafety.pictures(context)
        marks.begin(ShaderSafety.id("picturer/meadow", code), ShaderSafety.Mark.PAGE)
        marks.pageRecover(ShaderSafety.Exit.UNKNOWN)
        try {
            assertTrue("${draw()}", (draw() as ShaderPictures.Result.Refused).why.endsWith("or once you turn a shader on"))
        } finally {
            ShaderSafety.get(context).turnedOn()
        }
        assertTrue(draw() is ShaderPictures.Result.Drawn)
    }

    @Test
    fun whatTheShaderHasntGotIsAnError() {
        assumeTrue("shaders need Android 13", shaders)
        val host = host(script("log('hi')"))
        fun said(opts: Map<String, Any?>) = assertThrows(RuntimeException::class.java) { host.shaderPicture(opts) }.message!!
        assertEquals("shader.picture: there is no shader not-there", said(mapOf("shader" to "not-there")))
        assertTrue(said(mapOf("shader" to "pond", "params" to mapOf("fish" to 2))).contains("no parameter 'fish'"))
        assertTrue(said(mapOf("shader" to "pond", "data" to mapOf("fish" to listOf(2)))).contains("no @data 'fish'"))
    }

    /** Both languages get a file of the run's own; an older phone gets none, and no error. */
    @Test
    fun bothLanguagesGetAFile() {
        run(script("local p, why = shader.picture{ shader = 'pond', value = 'Fe' }\nstore.set('size', p and tostring(p.size > 1000) or 'none')\nstore.set('why', why or '')"))
        val lua = scripts.byName("picturer")!!
        val store = KvStore(context, ScriptRepository.scopeOf(lua.id))
        assertEquals(if (shaders) "true" else "none", store.get("size"))
        assertEquals(if (shaders) "" else ShaderPictures.NEEDS, store.get("why").orEmpty())
        scripts.delete(lua.id)
        val js = script("const p = shader.picture({ shader: 'pond' });\nstore.set('size', p ? String(p.size > 1000) : 'none');", ScriptLang.JS)
        run(js)
        assertEquals(if (shaders) "true" else "none", KvStore(context, ScriptRepository.scopeOf(js.id)).get("size"))
    }
}
