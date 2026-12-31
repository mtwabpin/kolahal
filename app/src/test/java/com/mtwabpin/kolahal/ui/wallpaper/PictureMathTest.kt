// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import com.mtwabpin.kolahal.shader.ShaderFrame
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shaderFile
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Lab's pictures work out without Android ([PictureMath]). */
class PictureMathTest {
    private fun meta(name: String) = ShaderMeta.parse(shaderFile(name).readText())

    private fun look(time: Float = 41.5f, date: FloatArray? = floatArrayOf(2026f, 11f, 27f, 67200f), seed: Float = 17f) = PictureLook(
        colors = mapOf("bg" to 0xFF101010.toInt()), dark = true, params = listOf(5f), time = time, date = date, seed = seed,
        screenW = 1080, cellW = 10f, cellH = 21f, battery = 0.6f, charging = true,
    )

    @Test
    fun theSizesAreTheScreenAnd2KAnd4KAtItsProportions() {
        val sizes = PictureMath.sizes(1080, 2400, maxSide = null)
        assertEquals(listOf("This screen", "2K", "4K"), sizes.map { it.label })
        assertEquals(listOf("1080 × 2400", "1440 × 3200", "2160 × 4800"), sizes.map { it.pixels })
        // On its side, the short side is the height.
        assertEquals(listOf("2400 × 1080", "3200 × 1440", "4800 × 2160"), PictureMath.sizes(2400, 1080, null).map { it.pixels })
    }

    @Test
    fun aSizeNoLargerThanTheScreenIsLeftOut() {
        assertEquals(listOf("This screen", "4K"), PictureMath.sizes(1440, 3120, null).map { it.label })
        assertEquals(listOf("This screen"), PictureMath.sizes(2160, 4800, null).map { it.label })
    }

    @Test
    fun aSizeTheGpuCantDrawIsLeftOut() {
        fun ids(maxSide: Int?) = PictureMath.sizes(1080, 2400, maxSide).map { it.id }
        assertEquals(listOf("screen", "2k"), ids(4096))
        // 16384, as on most phones now: all of them.
        assertEquals(listOf("screen", "2k", "4k"), ids(16384))
        // A limit at exactly the long side still draws it.
        assertEquals(listOf("screen", "2k", "4k"), ids(4800))
        assertEquals(listOf("screen", "2k"), ids(4799))
        assertEquals(listOf("screen"), ids(2400))
        // None that can be drawn.
        assertEquals(emptyList<String>(), ids(2000))
    }

    @Test
    fun thePictureHasTheSizePickedOrTheScreens() {
        val sizes = PictureMath.sizes(1080, 2400, maxSide = 4096)
        assertEquals("screen", PictureMath.size(sizes, null)?.id)
        assertEquals("2k", PictureMath.size(sizes, "2k")?.id)
        // One picked before it was known that this phone can't draw it.
        assertEquals("screen", PictureMath.size(sizes, "4k")?.id)
        assertNull(PictureMath.size(emptyList(), "2k"))
    }

    @Test
    fun thePictureFillsAWindowOfItsShape() {
        val tall = 1080f / 2400
        assertEquals(PicturePlace.FOOT, PictureMath.place(412f, 915f, tall))
        assertEquals("sideways the picture is wide too", PicturePlace.END, PictureMath.place(915f, 412f, 1 / tall))
        // 2K and 4K are rounded to whole pixels.
        for (size in PictureMath.sizes(1080, 2340, null)) {
            assertEquals(size.label, PicturePlace.FOOT, PictureMath.place(1080f, 2340f, size.width.toFloat() / size.height))
        }
    }

    /** In split screen the whole picture shows, where the most of it does. */
    @Test
    fun inAWindowOfAnotherShapeThePictureIsBesideTheControls() {
        val tall = 1080f / 2400
        assertEquals(PicturePlace.BESIDE, PictureMath.place(412f, 450f, tall))
        assertEquals(PicturePlace.BESIDE, PictureMath.place(412f, 850f, tall))
        assertEquals(PicturePlace.UNDER, PictureMath.place(450f, 412f, 1 / tall))
        assertFalse(PicturePlace.BESIDE.fills || PicturePlace.UNDER.fills)
    }

    @Test
    fun aDraggedPictureHasAMillionPixelsAtMost() {
        assertEquals("a small one is drawn whole", 1f, PictureMath.dragScale(500, 1000))
        for ((w, h) in listOf(1080 to 2400, 1440 to 3200, 2400 to 1080)) {
            val scale = PictureMath.dragScale(w, h)
            assertEquals("$w × $h", 1_000_000f, w * scale * (h * scale), 1_000f)
        }
        assertEquals(1f, PictureMath.dragScale(0, 0))
    }

    @Test
    fun theBarsIconsAreDarkOverALightPicture() {
        fun light(vararg colors: Long) = PictureMath.light(IntArray(colors.size) { colors[it].toInt() })
        assertFalse(light(0xFF191724, 0xFF5A4B5F))
        assertTrue(light(0xFFFAF4ED, 0xFFD2C8C4))
        assertTrue("a day's sky", light(0xFF78AADC))
        assertFalse("nothing read", light())
    }

    @Test
    fun theFileIsNamedForTheShaderAndTheMoment() {
        val at = LocalDateTime.of(2026, 11, 27, 19, 30, 5)
        assertEquals("kolahal-pond-20261127-193005.png", PictureMath.fileName("pond", at))
        assertEquals("kolahal-northern-lights-20261127-193005.png", PictureMath.fileName("northern-lights", at))
        assertEquals("kolahal-a-b-20261127-193005.png", PictureMath.fileName("a/b", at))
    }

    @Test
    fun aLargerPictureIsALargerCopyNotAFinerGrid() {
        assertEquals(20f to 42f, PictureMath.cell(10f, 21f, screenW = 1080, width = 2160))
        assertEquals(10f to 21f, PictureMath.cell(10f, 21f, screenW = 1080, width = 1080))
        assertEquals(5f to 10.5f, PictureMath.cell(10f, 21f, screenW = 1080, width = 540))
    }

    /** The preview, this screen, 2K and 4K have the screen's own columns and rows, whatever the font's size makes the cell. */
    @Test
    fun theGridIsTheSameAtEachSize() {
        for ((w, h) in listOf(1080 to 2400, 1080 to 2340, 1440 to 3120, 720 to 1600, 2400 to 1080)) {
            val sizes = PictureMath.sizes(w, h, null).map { it.width to it.height } + (w * 3 / 8 to h * 3 / 8) + (271 to Math.round(271f * h / w))
            // Cells that divide the screen exactly, where the least rounding error loses a column, and others.
            for (cellW in (20..120).map { w.toFloat() / it } + (20..60).map { it * 0.6f }) {
                val screen = PictureLook(emptyMap(), true, emptyList(), 0f, null, 0f, w, cellW, cellW * 2f, screenH = h)
                val own = (w / cellW).toInt() to (h / (cellW * 2f)).toInt()
                for ((pw, ph) in sizes) {
                    val f = PictureMath.frame(screen, pw, ph)
                    assertEquals("cell $cellW of $w x $h at $pw x $ph", own, f.copyCols to f.copyRows)
                }
            }
        }
        // Without the screen's height the picture's own says it.
        assertEquals(108 to 114, PictureMath.grid(look(), 2160, 4800))
        assertEquals(108 to 114, PictureMath.grid(look(), 1080, 2400))
        // Home and the live wallpaper are no copy: what fits.
        assertEquals(0 to 0, ShaderFrame().let { it.copyCols to it.copyRows })
    }

    @Test
    fun theHourIsTheDateUniform() {
        assertArrayEquals(floatArrayOf(2026f, 11f, 27f, 67200f), PictureMath.date(LocalDate.of(2026, 11, 27), 18 * 60 + 40), 0f)
        assertArrayEquals(floatArrayOf(2026f, 11f, 27f, 0f), PictureMath.date(LocalDate.of(2026, 11, 27), -5), 0f)
        assertEquals("18:40", PictureMath.clock(18 * 60 + 40))
        assertEquals("07:05", PictureMath.clock(7 * 60 + 5))
    }

    @Test
    fun aFrameGetsTheMomentTheHourAndTheSeedAndNoTouch() {
        val old = ShaderFrame().apply {
            touchX = 5f; touchY = 6f; touchAge = 0.2f; pressed = true; tiltX = 0.3f; turnX = 1f; turnY = 0.5f; corner = 40f; cutout[1] = 12f; cols = 40
        }
        val f = PictureMath.frame(look(), 2160, 4800, old)
        assertEquals(2160f, f.width)
        assertEquals(4800f, f.height)
        assertEquals(41.5f, f.seconds)
        assertArrayEquals(floatArrayOf(2026f, 11f, 27f, 67200f), f.date, 0f)
        assertEquals(17f, f.seed)
        assertEquals(-1f, f.touchX)
        assertEquals(-1f, f.touchY)
        assertEquals(ShaderFrame.NEVER, f.touchAge)
        assertFalse(f.pressed)
        assertEquals(0f, f.tiltX)
        assertEquals(0f, f.turnX)
        assertEquals(0f, f.turnY)
        assertEquals(0f, f.corner)
        assertArrayEquals(FloatArray(4), f.cutout, 0f)
        assertEquals(0, f.cols)
        assertEquals(0.6f, f.battery)
        assertEquals(1f, f.charging)
    }

    /**
     * The touch as before the first one ([ShaderFrame.untouched]): what a new frame has, what a picture gets, and what
     * every shader gets on home and as the live wallpaper while `screen.shader-touch` is off. A touch's age counts up
     * from it in a shader that moves; a still one gets 0.
     */
    @Test
    fun aFrameNeverTouchedAndOneTouched() {
        val f = ShaderFrame()
        assertEquals(-1f, f.touchX)
        assertEquals(-1f, f.touchY)
        assertEquals(ShaderFrame.NEVER, f.touchAge)
        assertFalse(f.pressed)
        f.seconds = 12f
        f.touched(30f, 40f, atSeconds = 10.5f, animated = true)
        f.pressed = true
        assertEquals(30f, f.touchX)
        assertEquals(40f, f.touchY)
        assertEquals(1.5f, f.touchAge)
        f.touched(30f, 40f, atSeconds = 10.5f, animated = false)
        assertEquals(0f, f.touchAge)
        // A clock that went back gives no age below 0.
        f.touched(30f, 40f, atSeconds = 20f, animated = true)
        assertEquals(0f, f.touchAge)
        f.untouched()
        assertEquals(-1f, f.touchX)
        assertEquals(-1f, f.touchY)
        assertEquals(ShaderFrame.NEVER, f.touchAge)
        assertFalse(f.pressed)
        // Longer than any ring or fade.
        assertEquals(1000f, ShaderFrame.NEVER)
    }

    @Test
    fun homeAndTheLiveWallpaperGetSeedZeroAndNow() {
        val f = ShaderFrame()
        assertEquals(0f, f.seed)
        assertNull(f.date)
    }

    @Test
    fun aLookMadeAgainWithTheSameChoicesIsTheSame() {
        assertEquals(look(), look())
        assertEquals(look().hashCode(), look().hashCode())
        assertFalse(look() == look(seed = 18f))
        assertFalse(look() == look(date = floatArrayOf(2026f, 11f, 27f, 0f)))
    }

    @Test
    fun aControlShowsOnlyWhereTheSceneHasWhatItNeeds() {
        val pond = meta("pond")
        val dunes = meta("dunes")
        // Pond moves, follows the hour and declares seed; it starts at its @still.
        assertTrue(PictureMath.hasFrame(pond))
        assertTrue(PictureMath.hasHour(pond, listOf(null)))
        assertTrue(PictureMath.hasSeed(pond))
        assertEquals(41.5f, PictureMath.startTime(pond))
        // Dunes stands still: no Frame.
        assertFalse(PictureMath.hasFrame(dunes))
        assertTrue(PictureMath.hasHour(dunes, listOf(null)))
        assertTrue(PictureMath.hasSeed(dunes))
        // Snowfall follows no hour and has no seed. Without @still it starts where its snow has filled the screen.
        val snow = meta("snowfall")
        assertTrue(PictureMath.hasFrame(snow))
        assertNull(snow.still)
        assertEquals(ShaderStill.FIRST, PictureMath.startTime(snow))
        assertTrue(PictureMath.startTime(snow) in 0f..PictureMath.MAX_TIME)
        assertFalse(PictureMath.hasHour(snow, snow.params.map { null }))
        assertFalse(PictureMath.hasSeed(snow))
        // A parameter that follows the time of day is enough for Time of day.
        assertTrue(PictureMath.hasHour(snow, listOf("night")))
        assertFalse(PictureMath.hasHour(snow, listOf("battery")))
    }

    @Test
    fun theParametersAreThePicturesOwn() {
        val birds = ShaderParam.read("birds 0..7 = 5 Birds")!!
        val phone = ShaderValues.Phone(0.5f, false, LocalTime.NOON)
        assertEquals(listOf(5f), PictureMath.values(listOf(birds), emptyMap(), emptyMap(), emptyMap(), phone, emptyMap()))
        assertEquals(listOf(2f), PictureMath.values(listOf(birds), mapOf("birds" to "2"), emptyMap(), emptyMap(), phone, emptyMap()))
        // No lines are over a picture: `screen.shader-fade` doesn't change it. It has what was set for the shader, else its default.
        val fade = ShaderParam.read("lines 0.0..1.0 = 0.0 Fade toward the newest lines")!!
        ShaderParams.showFade(1f)
        try {
            assertEquals(listOf(0.4f), PictureMath.values(listOf(fade), mapOf("lines" to "0.4"), emptyMap(), emptyMap(), phone, emptyMap()))
            assertEquals(listOf(0f), PictureMath.values(listOf(fade), emptyMap(), emptyMap(), emptyMap(), phone, emptyMap()))
        } finally {
            ShaderParams.showFade(null)
        }
    }

    /** Each kind of parameter takes what it follows from the picture's hour, its phone and its own values. */
    @Test
    fun aParameterThatFollowsAValueHasThePictures() {
        val amount = ShaderParam.read("amount 0.0..2.0 = 1.0 Amount")!!
        val birds = ShaderParam.read("birds 0..7 = 5 Birds")!!
        val sky = ShaderParam.read("sky night|black = night Sky")!!
        fun at(hour: Int, battery: Float = 0.5f) = ShaderValues.Phone(battery, false, LocalTime.of(hour, 0))
        fun value(p: ShaderParam, id: String, phone: ShaderValues.Phone, given: Map<String, String> = emptyMap(), formula: String = "") =
            PictureMath.values(listOf(p), emptyMap(), mapOf(p.name to id), mapOf(p.name to formula), phone, given).single()
        // The hour picked, not the phone's.
        assertEquals(0.5f, value(amount, "day", at(6)))
        assertEquals(1.5f, value(amount, "day", at(18)))
        assertEquals(6f, value(birds, "day", at(6), formula = "day"))
        // The battery the picture has.
        assertEquals(1f, value(amount, "battery", at(6, battery = 0.5f)))
        assertEquals(0f, value(amount, "battery", at(6, battery = 0f)))
        // A value of a plugin's, and one that only the picture has: home's own stay out of it.
        assertEquals(2f, value(amount, "weather.rain", at(6), mapOf("weather.rain" to "1.0")))
        assertEquals(1f, value(sky, "weather.sky", at(6), mapOf("weather.sky" to "black")))
        assertEquals(3f, value(birds, "todos", at(6), mapOf("todos" to "3")))
        // None yet: what is set, here the default.
        assertEquals(5f, value(birds, "todos", at(6)))
    }

    @Test
    fun thePictureReadsWhatNothingElseFollows() {
        val birds = ShaderParam.read("birds 0..7 = 5 Birds")!!
        val boats = ShaderParam.read("boats 0..7 = 3 Open to-dos @follow todos")!!
        val both = listOf(birds, boats)
        // What the header suggests counts, until the user picks Nothing.
        assertEquals(setOf("todos"), PictureMath.unread(both, emptyMap(), emptyMap()))
        assertEquals(emptySet<String>(), PictureMath.unread(both, mapOf("boats" to ""), emptyMap()))
        assertEquals(setOf("unlocks", "todos"), PictureMath.unread(both, mapOf("birds" to "unlocks"), emptyMap()))
        // Known already, as a shader in use follows it too.
        assertEquals(setOf("unlocks"), PictureMath.unread(both, mapOf("birds" to "unlocks"), mapOf("todos" to "2")))
        // The phone has these at once, and a plugin's value is there or isn't.
        assertEquals(setOf("todos"), PictureMath.unread(both, mapOf("birds" to "battery"), emptyMap()))
        assertEquals(setOf("todos"), PictureMath.unread(both, mapOf("birds" to "weather.rain"), emptyMap()))
    }

    @Test
    fun theQuestionSaysTheOldWallpaperIsGone() {
        assertEquals("Replace your wallpaper?", PictureMath.QUESTION)
        assertTrue(PictureMath.replaces(live = false).contains("can't bring the old one back"))
        assertFalse(PictureMath.replaces(live = false).contains("live wallpaper"))
        assertTrue(PictureMath.replaces(live = true).endsWith("Kolahal's live wallpaper is replaced too."))
    }
}
