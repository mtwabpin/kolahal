// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperState
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import com.mtwabpin.kolahal.waitUntil
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a plugin's run gives shaders while home isn't shown (`shader.redraw`, `shader.give`): the run is in the `:script`
 * process, and only its message tells this one. Nothing here reads the store by hand.
 */
@RunWith(AndroidJUnit4::class)
class ShaderRedrawAwayTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val config = Config.get(context)
    private val scripts = ScriptRepository.get(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val wallpaper = WallpaperChoice.name.value

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val logLines = LogLinesSince()

    @After
    fun tearDown() {
        scope.cancel()
        WallpaperChoice.set(context, wallpaper)
        Shaders.remove(context, SHADER)
        scripts.byName(PLUGIN)?.let {
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
    }

    private fun run(code: String) = ScriptScheduler.runNow(context, scripts.create(PLUGIN, ScriptLang.LUA, code))

    /** No home at all: the count, the value and the live wallpaper's state follow the run. */
    @Test
    fun theLiveWallpaperGetsItWithoutHome() {
        config.set(Keys.SHADER_STILL, "on")
        WallpaperChoice.set(context, "dunes")
        scope.launch { WallpaperWriter.run(context) }
        val asked = ShaderStill.count.value + 1
        waitUntil("no state") { WallpaperState.read(context)?.let { it.name == "dunes" && it.still && it.redraw == asked - 1 } == true }
        run("-- @gives snow\nshader.give('snow', 0.75)\nshader.redraw()")
        waitUntil("the wallpaper isn't told", 30_000) { WallpaperState.read(context)?.redraw == asked }
        assertEquals(asked, ShaderStill.count.value)
        waitUntil("the value isn't there") { ShaderValues.given.value["$PLUGIN.snow"] == "0.75" }
    }

    /** Home is stopped as the run asks: it draws nothing then, and its first frame on return has the new moment. */
    @Test
    fun aStoppedHomeComesBackWithTheNewPicture() {
        assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        fun code(red: String) = "// @animated\nuniform shader content;\nuniform float time;\n" +
            "half4 main(float2 xy) { float t = $red; return half4(t, 0.0, 1.0 - t, 1.0) + content.eval(xy) * 0.0; }"
        val meta = ShaderMeta.parse(code("0.0"))
        val before = ShaderStill.count.value
        val first = ShaderStill.moment(meta, before)
        val mid = (first + ShaderStill.moment(meta, before + 1)) / 2
        // Blue at the moment now, red at the next one.
        Shaders.save(context, SHADER, code(if (first < mid) "step($mid, time)" else "step(time, $mid)"))
        config.set(Keys.SHADER_STILL, "on")
        // The moment of the shader's effect in each frame of the window.
        val frames = Collections.synchronizedList(ArrayList<Float>())
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    KolahalTheme {
                        Box(rememberTtyShader(SHADER, rememberTtyGrid()).fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))
                    }
                }
                activity.window.decorView.viewTreeObserver.addOnDrawListener(ViewTreeObserver.OnDrawListener { frames += ActiveShaders.keptAt })
            }
            waitUntil("it isn't drawn at its moment") { middle() == Color.BLUE }
            scenario.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(500)
            frames.clear()
            run("shader.redraw()")
            waitUntil("it isn't taken in", 30_000) { ShaderStill.count.value == before + 1 }
            Thread.sleep(500)
            assertEquals("frames of a stopped home", emptyList<Float>(), frames.toList())
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitUntil("it isn't drawn at the new moment") { middle() == Color.RED }
            assertEquals("the first frame on return: $frames", ShaderStill.moment(meta, before + 1), frames.first(), 0f)
        }
    }

    /** The color in the middle of the screen, as pure as the shader paints it. */
    private fun middle(): Int {
        val shot = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return 0
        val c = shot.getPixel(shot.width / 2, shot.height / 2)
        return when {
            Color.red(c) > 200 && Color.blue(c) < 60 -> Color.RED
            Color.blue(c) > 200 && Color.red(c) < 60 -> Color.BLUE
            else -> c
        }
    }

    private companion object {
        const val PLUGIN = "redrawer"
        const val SHADER = "zz-away"
    }
}
