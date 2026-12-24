// LAST_UPDATED: [2026-12-25 Fri 04:10]
// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.HomeScreenOverlay
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.tty.ActiveShaders
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.ShaderSources
import com.mtwabpin.kolahal.ui.wallpaper.PictureLook
import com.mtwabpin.kolahal.ui.wallpaper.PictureMath
import com.mtwabpin.kolahal.ui.wallpaper.PictureRender
import com.mtwabpin.kolahal.ui.wallpaper.PictureResult
import com.mtwabpin.kolahal.ui.wallpaper.PictureShader
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import com.mtwabpin.kolahal.waitFor
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import java.time.LocalDate
import kotlin.math.abs

/**
 * Every shader in the tests' copies of kolahal-scripts:
 * - [onHome]: set over home in both styles, each parameter at both ends while it is on, then off. A one-off is played.
 * - [asPictures]: drawn at 100 x 100, 2400 x 400 and as a phone's screen, with each parameter at both ends, dark and
 *   light. Where the defaults show a picture, no end may make it one flat color or black.
 *
 *     --class com.mtwabpin.kolahal.night.ShadersHardConditionsTest [--arg only=pond]
 *
 * A frame that is flat because the parameter says so (no stars, no rain) is listed too: a person decides. A shader over
 * text or one that only a touch moves has no picture of its own, so it only has to draw. Needs Android 13.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class ShadersHardConditionsTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val lines = LogLinesSince()
    @get:Rule(order = -2) val installed = InstalledShaders(ALL)
    @get:Rule(order = -1) val configReset = ConfigReset()
    @get:Rule val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val commands = CommandRunner(app)
    private val names = ALL.filter { argument("only").let { only -> only == null || it == only } }

    @Before
    fun needsAndroid13() = assumeTrue("shaders need Android 13", Shaders.supported)

    @Test
    fun onHome() {
        val findings = Findings("shaders-home")
        try {
            for (style in listOf("gui", "tty")) {
                config.set(Keys.HOME_STYLE, style)
                val vm = vms.terminal(app)
                for (name in names) {
                    val done = "$name over home, $style style"
                    findings.watch(done) { home(vm) { compose -> overHome(findings, compose, name, done) } }
                    config.set(Keys.SCREEN_SHADER, "off")
                    net.into(findings, done)
                }
            }
        } finally {
            names.forEach { commands.run("shader reset $it") }
            ShaderSafety.get(app).turnedOn()
        }
        findings.assertNone()
    }

    private fun overHome(findings: Findings, compose: androidx.compose.ui.test.junit4.ComposeTestRule, name: String, done: String) {
        val meta = ShaderMeta.parse(InstalledShaders.shaderCode(name))
        ShaderSafety.get(app).turnedOn()
        if (meta.once != null) {
            commands.run("shader play $name 1")
            compose.waitFor("$name isn't played") { name in ActiveShaders.names.value }
            compose.waitFor("$name doesn't end", 15_000) { name !in ActiveShaders.names.value && ShaderPlay.current.value == null }
            return
        }
        config.set(Keys.SCREEN_SHADER, name)
        compose.waitFor("$name isn't drawn") { ActiveShaders.names.value == listOf(name) }
        // The fade is one setting for all shaders (`screen.shader-fade`): `shader set` only says so.
        for (p in meta.params - listOfNotNull(meta.fade).toSet()) for (value in listOf(p.min, p.max)) {
            val line = "shader set $name ${p.name} ${p.text(value)}"
            for (e in commands.lines(line)) if (e.kind == LogKind.ERROR) findings.add(done, "`$line` says: ${e.shownText}")
            // Some frames with it.
            Thread.sleep(150)
            if (ActiveShaders.names.value != listOf(name)) {
                findings.add(done, "it is no longer drawn after `$line`")
                break
            }
        }
        commands.run("shader reset $name")
        config.set(Keys.SCREEN_SHADER, "off")
        compose.waitFor("$name is still drawn after off") { ActiveShaders.names.value.isEmpty() }
    }

    /** Home on a screen of its own, as TtyShaderTest shows it, its clock running. */
    private fun home(vm: TerminalViewModel, check: (androidx.compose.ui.test.junit4.ComposeTestRule) -> Unit) {
        val compose = createAndroidComposeRule<ComponentActivity>()
        val body = object : Statement() {
            override fun evaluate() {
                // A phone that is cool, charging and has its animations: nothing holds a shader back.
                val sources = ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) })
                compose.setContent {
                    KolahalTheme {
                        CompositionLocalProvider(LocalShaderSources provides sources, LocalTerminalShown provides true) {
                            Box(Modifier.consumeWindowInsets(WindowInsets.safeDrawing)) {
                                Box(Modifier.size(360.dp, 640.dp)) { TerminalScreen(vm) }
                                HomeScreenOverlay(vm)
                            }
                        }
                    }
                }
                check(compose)
            }
        }
        (compose as TestRule).apply(body, Description.createTestDescription("night", "home")).evaluate()
    }

    @Test
    @RequiresApi(33)
    fun asPictures() {
        val findings = Findings("shaders-pictures")
        for (name in names) {
            val code = InstalledShaders.shaderCode(name)
            val meta = ShaderMeta.parse(code)
            val compiled = PictureShader.compile(code)
            val shader = compiled.getOrNull()
            if (shader == null) {
                findings.add(name, "it doesn't compile: ${compiled.exceptionOrNull()?.message}")
                continue
            }
            val pictures = WallpaperChoice.suits(meta) && !ShaderStill.needsTouch(meta)
            val defaults = meta.params.map { it.default }
            for ((w, h) in SIZES) for (dark in listOf(true, false)) {
                val done = "$name at $w x $h, ${if (dark) "dark" else "light"}"
                fun drawn(params: List<Float>, what: String): Shown? = findings.watch(what) {
                    val look = PictureLook(
                        WallpaperWriter.colors(Palettes.named("rose-pine", dark)), dark, params, PictureMath.startTime(meta),
                        PictureMath.date(LocalDate.of(2026, 12, 23), (if (dark) 23 else 11) * 60), 0f, 1080, 25f, 52f, screenH = 2400,
                    )
                    when (val result = PictureRender.draw(shader, look, w, h)) {
                        is PictureResult.Drawn -> shown(result.bitmap)
                        is PictureResult.Failed -> null.also { findings.add(what, "it can't be drawn: ${result.why}") }
                        else -> null.also { findings.add(what, "it can't be drawn: $result") }
                    }
                }

                val usual = drawn(defaults, done) ?: continue
                if (pictures && usual.flat) findings.add(done, "with its defaults it is one flat color")
                meta.params.forEachIndexed { i, p ->
                    for (value in listOf(p.min, p.max)) {
                        val what = "$done, ${p.name} ${p.text(value)}"
                        val now = drawn(defaults.toMutableList().also { it[i] = value }, what) ?: continue
                        // A fade's end is meant to leave nothing.
                        if (!pictures || p.isFade) continue
                        if (now.flat && !usual.flat) findings.add(what, "it is one flat color, where the default shows a picture")
                        else if (now.black && !usual.black) findings.add(what, "it is black, where the default shows a picture")
                    }
                }
            }
            net.into(findings, name)
        }
        findings.assertNone()
    }

    private class Shown(val flat: Boolean, val black: Boolean)

    private fun shown(bitmap: Bitmap): Shown {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()
        val first = pixels[0]
        // Dithering moves a color by a step or two.
        fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) <= 3 && abs(Color.green(a) - Color.green(b)) <= 3 && abs(Color.blue(a) - Color.blue(b)) <= 3
        return Shown(flat = pixels.all { near(it, first) }, black = pixels.all { maxOf(Color.red(it), Color.green(it), Color.blue(it)) < 8 })
    }

    private companion object {
        val ALL: List<String> = InstrumentationRegistry.getInstrumentation().context.assets.list("shaders").orEmpty()
            .filter { it.endsWith(".agsl") }.map { it.removeSuffix(".agsl") }.sorted()

        val SIZES = listOf(100 to 100, 2400 to 400, 270 to 600)
    }
}
