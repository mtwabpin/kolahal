// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.shaderFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What home hands the live wallpaper ([WallpaperState]), and which shaders can be one. */
class WallpaperStateTest {
    private val state = WallpaperState(
        name = "dunes", code = "// @name Dunes\n\"quoted\" \\ and ☾\nuniform shader content;",
        set = mapOf("wind" to "1.5"), follows = mapOf("camels" to "battery"), formulas = mapOf("camels" to "battery / 20"),
        given = mapOf("weather.rain" to "0.25", "weather.sky" to "clear"),
        dark = mapOf("bg" to 0xFF0B0D0B.toInt(), "fg" to -1), light = mapOf("bg" to 0xFFF3F7F1.toInt()),
        alwaysDark = true, cellW = 22.5f, cellH = 48f,
    )

    @Test
    fun itComesBackAsItWas() {
        assertEquals(state, WallpaperState.decode(state.encode()))
        val bare = state.copy(set = emptyMap(), follows = emptyMap(), formulas = emptyMap(), given = emptyMap(), alwaysDark = false)
        assertEquals(bare, WallpaperState.decode(bare.encode()))
        val again = state.copy(again = 2)
        assertEquals(again, WallpaperState.decode(again.encode()))
        assertEquals("a file of 1.17", 0, WallpaperState.decode(state.encode().replace("\"again\"", "\"other\""))?.again)
    }

    /** Only what the shader's parameters follow goes over: another value a plugin gives leaves the wallpaper as it is. */
    @Test
    fun onlyWhatItFollowsGoesOver() {
        val boats = ShaderParam.read("boats 0..7 = 3 Open to-dos @follow todos")!!
        val rain = ShaderParam.read("rain 0..1 = 0 Rain")!!
        val given = mapOf("todos" to "4", "weather.rain" to "0.25", "steps.today" to "812")
        assertEquals(mapOf("todos" to "4"), WallpaperState.followed(listOf(boats, rain), emptyMap(), given))
        assertEquals(mapOf("todos" to "4", "weather.rain" to "0.25"), WallpaperState.followed(listOf(boats, rain), mapOf("rain" to "weather.rain"), given))
        // Turned off for that parameter.
        assertEquals(emptyMap<String, String>(), WallpaperState.followed(listOf(boats, rain), mapOf("boats" to ""), given))
        assertEquals(emptyMap<String, String>(), WallpaperState.followed(emptyList(), emptyMap(), given))
    }

    /**
     * Whether a touch reaches the shader (`screen.shader-touch`) goes over, so the wallpaper follows the setting at
     * once. A file written before there was the setting has none: on, as it was then.
     */
    @Test
    fun theTouchSettingGoesOver() {
        assertTrue(state.touch)
        val off = state.copy(touch = false)
        assertEquals(off, WallpaperState.decode(off.encode()))
        assertNotEquals(state, off)
        val before = state.encode().replace(",\"touch\":true", "").replace("\"touch\":true,", "")
        assertFalse("touch" in before)
        assertEquals(state, WallpaperState.decode(before))
    }

    /** Battery optimization mode and a plugin's `shader.redraw` go over; a file written before there were the fields has neither. */
    @Test
    fun keepingStillGoesOver() {
        assertFalse(state.still)
        val still = state.copy(still = true, redraw = 3)
        assertEquals(still, WallpaperState.decode(still.encode()))
        assertNotEquals(state, still)
        val before = state.encode().replace(",\"still\":false", "").replace(",\"redraw\":\"0\"", "")
        assertFalse("still" in before || "redraw" in before)
        assertEquals(state, WallpaperState.decode(before))
    }

    /** The user's maximum frame rate goes over; a file written before there was the setting has 30, as then. */
    @Test
    fun theMaximumFrameRateGoesOver() {
        assertEquals(ShaderClock.FPS, state.fps)
        val fast = state.copy(fps = 120)
        assertEquals(fast, WallpaperState.decode(fast.encode()))
        assertNotEquals(state, fast)
        val before = state.encode().replace(",\"fps\":\"30\"", "")
        assertFalse("fps" in before)
        assertEquals(state, WallpaperState.decode(before))
    }

    /** The Material You theme in use goes over; a file written before there was the field has none. */
    @Test
    fun thePhonesThemeGoesOver() {
        val phones = state.copy(phoneTheme = "material-you")
        assertEquals(phones, WallpaperState.decode(phones.encode()))
        val before = state.encode().replace(",\"phoneTheme\":\"\"", "").replace("\"phoneTheme\":\"\",", "")
        assertFalse("phoneTheme" in before)
        assertEquals(state, WallpaperState.decode(before))
    }

    /** Kolahal's values from the phone's use go over with the scripts' ones, as home works them out. */
    @Test
    fun thePhonesUseGoesOver() {
        val use = state.copy(given = state.given + mapOf("unlocks" to "37", "screen.usual" to "1.25", "screen.h3" to "0.33", "away" to "412.5"))
        assertEquals(use, WallpaperState.decode(use.encode()))
    }

    /**
     * A cell is a character wide and a line tall. `log.line-height` is a line's height (22 at the default text
     * size of 14), not a part of the text's size: taken as one, a cell was 14 times too tall, and a shader
     * that sizes its picture by the cell drew it 14 times too large as a wallpaper.
     */
    @Test
    fun aCellIsALineTall() {
        // The default sizes on a screen with 2.8125 pixels to one.
        val (wide, tall) = WallpaperState.cell(textPx = 14f * 2.8125f, linePx = 22f * 2.8125f)
        assertEquals(23.6f, wide, 0.1f)
        assertEquals(61.9f, tall, 0.1f)
        // Large text on a low line: a cell is never shorter than its text.
        assertEquals(57.6f, WallpaperState.cell(textPx = 48f, linePx = 20f).second, 0.1f)
        // At every size the settings allow, it is less than ten characters tall.
        for (text in 10..24) for (line in 10..56) {
            val (w, h) = WallpaperState.cell(text * 3f, line * 3f)
            assertTrue("$text, $line", h > w && h < w * 10f)
        }
    }

    /** What home writes reads back the same, so a new process sees that the file holds it already. */
    @Test
    fun theFileHoldsWhatWasWritten() {
        val odd = state.copy(cellW = 14f * 0.6f * 2.625f, cellH = 14f * 1.15f * 2.625f)
        assertEquals(odd, WallpaperState.decode(odd.encode()))
        assertNotEquals(odd, WallpaperState.decode(odd.copy(cellW = Math.nextUp(odd.cellW)).encode()))
    }

    @Test
    fun whatIsNoneIsNone() {
        for (bad in listOf("", "{", "[]", "{}", "{\"name\":\"a\"}", state.encode().replace("\"cellW\"", "\"other\""))) {
            assertNull(bad.take(30), WallpaperState.decode(bad))
        }
    }

    /** One that works on text is none, and neither is a one-off. (Shaders aren't supported on this JVM: that is asked first.) */
    @Test
    fun shadersThatWorkOnText() {
        val metas = ShaderBox.NAMES.associateWith { ShaderMeta.parse(shaderFile(it).readText()) }
        assertEquals(setOf("crt", "lcd", "eink", "foil", "riso"), metas.filterValues { it.text }.keys)
        assertTrue(metas.getValue(WallpaperChoice.DEFAULT).let { !it.text && it.once == null })
        assertNotNull(WallpaperChoice.problem("crt", metas.getValue("crt")))
        if (!Shaders.supported) assertEquals(Shaders.NEEDS, WallpaperChoice.problem("pond", metas.getValue("pond")))
        // The scenes know that they are one.
        assertEquals(
            setOf("mountains", "pond", "dunes", "rain", "blossom", "rain-eaves", "rain-valley", "rain-window", "stained-glass", "plant-shadow", "paper-boats", "lighthouse", "clockwork", "koi", "starry", "mandala", "meadow", "trails", "woods", "lanterns", "kintsugi", "record", "candle", "hourglass", "windows", "seismograph", "photo-frame"),
            metas.filterValues { it.uses(ShaderMeta.WALLPAPER) }.keys,
        )
    }
}
