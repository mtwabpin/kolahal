// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.shader.WallpaperGuard
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home hands the live wallpaper its shader and what it is set to, when either changes. */
@RunWith(AndroidJUnit4::class)
class WallpaperWriterTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val before = WallpaperChoice.name.value

    @After
    fun tearDown() {
        scope.cancel()
        WallpaperChoice.set(context, before)
        ShaderParams.reset(context, "dunes")
    }

    private fun waitFor(what: String, check: (WallpaperState) -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            if (WallpaperState.read(context)?.let(check) == true) return
            Thread.sleep(50)
        }
        throw AssertionError(what)
    }

    @Test
    fun itFollowsTheChoiceAndTheParameters() {
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        waitFor("not dunes") { it.name == "dunes" && it.code == Shaders.source(context, "dunes") }
        val camels = Shaders.params(context, "dunes").first { it.name == "camels" }
        ShaderParams.setFollow(context, "dunes", camels, "battery", "battery / 20")
        waitFor("not followed") { it.follows["camels"] == "battery" && it.formulas["camels"] == "battery / 20" }
        val state = WallpaperState.read(context)!!
        assertTrue(state.dark.getValue("bg") != state.light.getValue("bg"))
        // A cell is a character wide and a line tall: `log.line-height` is a height, not a part of the text's size.
        assertTrue("${state.cellW} by ${state.cellH}", state.cellW > 1f && state.cellH > state.cellW && state.cellH < state.cellW * 10f)
        // One that is gone: the default.
        WallpaperChoice.set(context, "no-such-shader")
        waitFor("not the default") { it.name == WallpaperChoice.DEFAULT }
        assertEquals(WallpaperChoice.DEFAULT, WallpaperState.read(context)?.name)
        assertFalse(WallpaperChoice.isWallpaper(context))
    }

    /** One the wallpaper gave up after several crashes is said once in the log; set again, it goes over to be tried anew. */
    @Test
    fun oneGivenUpIsSaidOnceAndTriedAgain() {
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        waitFor("not dunes") { it.name == "dunes" }
        val state = WallpaperState.read(context)!!
        val file = File(WallpaperState.dir(context), "trying")
        val logs = LogRepository.get(context)
        fun said() = logs.recent(50).count { it.text.startsWith("Shader dunes turned off as the wallpaper") }
        val was = said()
        try {
            repeat(WallpaperGuard.MAX_TRIES) { WallpaperGuard(file).trying(state.code) }
            WallpaperGuard(file).giveUp(state.code)
            repeat(3) { WallpaperChoice.look(context) }
            assertTrue(WallpaperChoice.turnedOff.value)
            val end = System.currentTimeMillis() + 5_000
            while (said() == was && System.currentTimeMillis() < end) Thread.sleep(50)
            Thread.sleep(300)
            assertEquals(was + 1, said())
            WallpaperChoice.set(context, "dunes")
            waitFor("it isn't tried again") { it.name == "dunes" && it.again == state.again + 1 }
            assertFalse(WallpaperChoice.turnedOff.value)
            assertTrue(WallpaperGuard(file).mayTry(state.code))
            // One that wasn't given up is set again with nothing written, so the wallpaper isn't drawn again.
            WallpaperChoice.set(context, "dunes")
            Thread.sleep(500)
            assertEquals(state.again + 1, WallpaperState.read(context)?.again)
        } finally {
            file.delete()
        }
    }

    /** `screen.shader-touch` goes over at once, so the wallpaper's shader stops reacting to touch without a restart. */
    @Test
    fun itFollowsTheTouchSetting() {
        val config = Config.get(context)
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        try {
            config.set(Keys.SHADER_TOUCH, "off")
            waitFor("touch isn't off") { it.name == "dunes" && !it.touch }
            config.set(Keys.SHADER_TOUCH, "on")
            waitFor("touch isn't on") { it.touch }
        } finally {
            config.reset(Keys.SHADER_TOUCH)
        }
    }

    /** `screen.shader-fps` goes over at once, so the wallpaper is drawn at the new rate without a restart. */
    @Test
    fun itFollowsTheMaximumFrameRate() {
        val config = Config.get(context)
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        try {
            for (fps in listOf(30, 120, 60)) {
                config.set(Keys.SHADER_FPS, "$fps")
                waitFor("not at most $fps") { it.name == "dunes" && it.fps == fps }
            }
        } finally {
            config.reset(Keys.SHADER_FPS)
        }
    }

    /** No lines are over a wallpaper: `screen.shader-fade` leaves its state as it is, so it isn't drawn again. */
    @Test
    fun theFadeSettingLeavesItAlone() {
        val config = Config.get(context)
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        try {
            waitFor("not dunes") { it.name == "dunes" }
            Thread.sleep(500)
            val before = WallpaperState.read(context)
            config.set(Keys.SHADER_FADE, "30")
            Thread.sleep(1_000)
            assertEquals(before, WallpaperState.read(context))
        } finally {
            config.reset(Keys.SHADER_FADE)
        }
    }

    /** `screen.shader-still` goes over at once, and so does a plugin's `shader.redraw`, only while it is on. */
    @Test
    fun itFollowsKeepShadersStill() {
        val config = Config.get(context)
        scope.launch { WallpaperWriter.run(context) }
        WallpaperChoice.set(context, "dunes")
        try {
            ShaderStill.load(context)
            ShaderStill.request(context, byUser = true)
            ShaderStill.load(context)
            waitFor("a redraw goes over while it is off") { it.name == "dunes" && !it.still && it.redraw == 0 }
            config.set(Keys.SHADER_STILL, "on")
            waitFor("still isn't on") { it.still }
            ShaderStill.request(context, byUser = true)
            val asked = ShaderStill.count.value + 1
            ShaderStill.load(context)
            waitFor("the redraw doesn't go over") { it.redraw == asked }
            config.set(Keys.SHADER_STILL, "off")
            waitFor("still isn't off") { !it.still }
        } finally {
            config.reset(Keys.SHADER_STILL)
        }
    }

    /** With a Material You theme, new colors of the phone go over at once, with no setting changed. */
    @Test
    fun itFollowsThePhonesColors() {
        assumeTrue("Material You needs Android 12", MaterialYou.supported)
        val config = Config.get(context)
        WallpaperChoice.set(context, "dunes")
        config.set(Keys.THEME, MaterialYou.NAME)
        try {
            scope.launch { WallpaperWriter.run(context) }
            for (color in listOf(Color(0xFF102030), Color(0xFF302010))) {
                MaterialYouPalettes.take(darkColorScheme(surface = color), lightColorScheme())
                // No screen is shown, whose frames would tell of the change.
                Snapshot.sendApplyNotifications()
                waitFor("not the phone's new colors") { it.phoneTheme == MaterialYou.NAME && it.dark["bg"] == color.toArgb() }
            }
        } finally {
            config.reset(Keys.THEME)
            MaterialYouPalettes.refresh(context)
        }
    }

    /**
     * The wallpaper reads while home writes, as when Android's preview makes an engine just after Set as wallpaper:
     * it reads the state before, and leaves home's write in progress alone, so that state isn't lost.
     */
    @Test
    fun aReadLeavesAWriteInProgressAlone() {
        val dir = WallpaperState.dir(context).apply { mkdirs() }
        val file = File(dir, WallpaperState.FILE)
        // Home's write in progress, under the name it has until it is whole.
        val writing = File(dir, WallpaperState.FILE + ".new")
        val was = file.takeIf { it.isFile }?.readBytes()
        val state = WallpaperState(
            name = "dunes", code = "uniform shader content;", set = emptyMap(), follows = emptyMap(), formulas = emptyMap(),
            given = emptyMap(), dark = mapOf("bg" to -16777216), light = mapOf("bg" to -1), alwaysDark = false, cellW = 20f, cellH = 50f,
        )
        try {
            file.writeText(state.encode())
            writing.writeText(state.copy(name = "pond").encode())
            assertEquals(state, WallpaperState.read(context))
            assertTrue("the write in progress is gone", writing.isFile)
        } finally {
            writing.delete()
            if (was != null) file.writeBytes(was) else file.delete()
        }
    }
}
