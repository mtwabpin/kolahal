// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderScene
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.HomeScreenOverlay
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `screen.shader`: a shader over home on the grid and over the full-screen screens. It needs Android 13,
 * so on older versions these tests only check that nothing is drawn.
 */
@RunWith(AndroidJUnit4::class)
class TtyShaderTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val logs = LogRepository.get(app)
    private val commands = CommandRunner(app)

    /** This class's own files: none is left behind. */
    private val mine = listOf("zz-fine", "zz-broken", "zz-wrong", "zz-lean", "zz-press", "zz-fill", "zz-fill-text", "zz-touch", "zz-ink", "zz-scene", "zz-still")

    @Before
    fun setUp() {
        ShaderSafety.get(app).turnedOn()
        mine.forEach { Shaders.remove(app, it) }
        // Earlier tests' lines off home: a touch on home (touchHome) could land on one with a link and open the
        // browser over the test. [lines] puts the marks back after.
        logs.hideScreen()
    }

    @After
    fun tearDown() {
        mine.forEach { Shaders.remove(app, it) }
        ShaderSafety.get(app).turnedOn()
    }

    private val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private fun needsAndroid13() = assumeTrue("shaders need Android 13", supported)

    private fun home(
        style: String = "tty",
        sources: ShaderSources = ShaderSources(),
        shown: () -> Boolean = { true },
    ): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        val vm = vms.terminal(app)
        compose.setContent {
            view = LocalView.current
            KolahalTheme {
                CompositionLocalProvider(LocalShaderSources provides sources, LocalTerminalShown provides shown()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .consumeWindowInsets(WindowInsets.safeDrawing)
                    ) {
                        Box(Modifier.size(360.dp, 700.dp)) { TerminalScreen(vm) }
                        HomeScreenOverlay(vm)
                    }
                }
            }
        }
        return vm
    }

    private fun ttyHome(sources: ShaderSources = ShaderSources(), shown: () -> Boolean = { true }) = home("tty", sources, shown).also {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("tty-home").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The lines the test made, newest last. */
    private fun newLines(): List<LogEntry> = logs.recent(400, afterId = lines.start)

    private fun errors(text: String) = newLines().filter { it.kind == LogKind.ERROR && text in it.text }

    private fun drawn() = ActiveShaders.names.value

    /** Closes `top`. While it runs, Compose's test clock never comes to rest, so nothing here waits for it to. */
    private fun closeTop(vm: TerminalViewModel) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.closeTtyScreen() }

    /** The shaders of kolahal-scripts, and the templates to start one from, compile on this phone's Android. */
    @Test
    fun theSharedShadersCompile() {
        needsAndroid13()
        val shared = InstrumentationRegistry.getInstrumentation().context.assets.list("shaders").orEmpty().map { it.removeSuffix(".agsl") }
        assertTrue("${shared.size}", shared.containsAll(ShaderBox.NAMES))
        val codes = shared.associateWith(InstalledShaders::shaderCode) + ShaderCatalog.TEMPLATES.associateWith { Shaders.template(app, it) }
        for ((name, code) in codes) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) assertNull(name, Shaders.compileError(code))
        }
    }

    @Test
    fun aShaderIsDrawnOverHomeAndOffTakesItAway() {
        needsAndroid13()
        ttyHome()
        assertTrue("drawn before it is set: ${drawn()}", drawn().isEmpty())
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitFor("lcd isn't drawn") { drawn() == listOf("lcd") }
        // Another one takes its place, live.
        config.set(Keys.SCREEN_SHADER, "crt")
        compose.waitFor("crt isn't drawn") { drawn() == listOf("crt") }
        commands.run("shader off")
        compose.waitFor("it is still drawn") { drawn().isEmpty() }
        assertEquals("off", config[Keys.SCREEN_SHADER])
    }

    /** The GUI home has it too, and loses it when it is off. */
    @Test
    fun theGuiHomeHasTheShader() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        home(style = "gui")
        compose.waitFor("lcd isn't drawn over the gui home") { drawn() == listOf("lcd") }
        config.set(Keys.SCREEN_SHADER, "off")
        compose.waitFor("it is still drawn") { drawn().isEmpty() }
    }

    /** A one-off shader runs over the one that is on, in either home style, and goes by itself. */
    @Test
    fun aOneOffShaderPlaysOnTop() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        home(style = "gui", sources = ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) }))
        compose.waitFor("lcd isn't drawn") { drawn() == listOf("lcd") }
        commands.run("shader play hearts 1")
        compose.waitFor("hearts isn't played") { drawn().toSet() == setOf("lcd", "hearts") }
        compose.waitFor("it doesn't end", 10_000) { drawn() == listOf("lcd") && ShaderPlay.current.value == null }
        // It isn't one that can be on.
        commands.run("shader hearts")
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
        commands.run("shader play lcd")
        assertEquals(null, ShaderPlay.current.value)
    }

    /** In battery saver it isn't played, and doesn't wait for later. */
    @Test
    fun aOneOffShaderIsntPlayedInBatterySaver() {
        needsAndroid13()
        home(style = "tty", sources = ShaderSources(phone = { ShaderClock.Phone(true, false, false, true, 100) }))
        commands.run("shader play hearts 1")
        compose.waitFor("it waits") { ShaderPlay.current.value == null }
    }

    /**
     * A one-off is marked while it plays, as the shader on home is: one that was playing when Kolahal crashed is
     * turned off at the next start, and doesn't play again at the next word until a shader is turned on.
     */
    @Test
    fun aOneOffShaderThatCrashedDoesntPlayAgain() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "off")
        home(style = "tty", sources = ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) }))
        val safety = ShaderSafety.get(app)
        val id = ShaderSafety.id("hearts", InstalledShaders.shaderCode("hearts"))
        commands.run("shader play hearts 5")
        compose.waitFor("hearts isn't played") { "hearts" in drawn() }
        // What the next start finds, if Kolahal crashes now.
        assertEquals(id, safety.recover(ShaderSafety.Exit.CRASH))
        compose.waitFor("it doesn't end", 10_000) { ShaderPlay.current.value == null && "hearts" !in drawn() }
        safety.trip(id)
        commands.run("shader play hearts 1")
        // Turned off, it is never drawn: not at once, and not a moment later.
        repeat(15) {
            compose.waitForIdle()
            assertTrue("${drawn()}", "hearts" !in drawn())
            Thread.sleep(100)
        }
        compose.waitFor("it waits") { ShaderPlay.current.value == null }
        safety.turnedOn()
        commands.run("shader play hearts 1")
        compose.waitFor("hearts isn't played") { "hearts" in drawn() }
    }

    /** The full-screen screens have it in either home style. */
    @Test
    fun aScreenHasTheShaderInTheGuiStyleToo() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        val vm = home(style = "gui")
        compose.waitFor("lcd isn't drawn over the gui home") { drawn() == listOf("lcd") }
        compose.runOnIdle { vm.showTtyScreen("top") }
        // Home's and the screen's: two surfaces draw it.
        compose.waitFor("lcd isn't drawn over the screen") { drawn() == listOf("lcd", "lcd") }
        closeTop(vm)
        compose.waitFor("the screen still draws it") { drawn() == listOf("lcd") }
    }

    /** A shader that doesn't compile is a line with the compiler's line and message, and home stays as it is. */
    @Test
    fun aBrokenShaderLogsItsErrorAndDrawsNothing() {
        needsAndroid13()
        Shaders.save(app, "zz-broken", "uniform shader content;\nhalf4 main(float2 p) {\n    return nope;\n}\n")
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "zz-broken")
        compose.waitFor("no line says it is broken") { errors("Shader zz-broken can't be used\n").isNotEmpty() }
        val error = errors("Shader zz-broken can't be used\n").single().text
        assertTrue(error, "\nLine 3: " in error)
        assertTrue("${drawn()}", drawn().isEmpty())
        compose.onNodeWithTag("tty-home").assertExists()
    }

    /** A uniform of the wrong type is caught before the compiler, with the same one line. */
    @Test
    fun aWrongUniformIsCaughtFirst() {
        needsAndroid13()
        Shaders.save(app, "zz-wrong", "uniform shader content; uniform float2 time; half4 main(float2 p) { return content.eval(p); }")
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "zz-wrong")
        compose.waitFor("no line says it is wrong") { errors("'time' must be a float").isNotEmpty() }
        assertTrue("${drawn()}", drawn().isEmpty())
    }

    /** `shader use` keeps the shader that is on when the new one is broken, and says why. */
    @Test
    fun useKeepsTheOldOneWhenTheNewOneIsBroken() {
        needsAndroid13()
        Shaders.save(app, "zz-broken", "uniform shader content;\nhalf4 main(float2 p) { return nope; }")
        commands.run("shader use lcd")
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
        commands.run("shader use zz-broken")
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
        assertTrue(errors("Shader zz-broken can't be used\nLine 2").isNotEmpty())
    }

    /** A shader that was turned off (a crash) isn't drawn until it is turned on again. */
    @Test
    fun aTrippedShaderIsNotDrawnUntilItIsTurnedOnAgain() {
        needsAndroid13()
        ttyHome()
        val id = ShaderSafety.id("lcd", InstalledShaders.shaderCode("lcd"))
        ShaderSafety.get(app).trip(id)
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitForIdle()
        // Read in the background: give it time to have drawn it.
        Thread.sleep(700)
        assertTrue("${drawn()}", drawn().isEmpty())
        commands.run("shader on")
        compose.waitFor("it isn't drawn") { drawn() == listOf("lcd") }
    }

    /**
     * A one-off that was turned off, with no shader ever on over home: `shader on` turns it on again, as its
     * line says, where there is no shader over home to turn on. Without one turned off, it says that none was on.
     */
    @Test
    fun shaderOnTurnsATurnedOffOneOffOnAgain() {
        needsAndroid13()
        val safety = ShaderSafety.get(app)
        val last = safety.last
        try {
            config.set(Keys.SCREEN_SHADER, "off")
            safety.last = null
            commands.run("shader on")
            assertTrue(errors("No shader was on yet").isNotEmpty())
            val id = ShaderSafety.id("hearts", InstalledShaders.shaderCode("hearts"))
            safety.trip(id, "Kolahal stopped while it played over an app")
            assertTrue(safety.isTripped(id))
            commands.run("shader on")
            assertNull(safety.tripped())
            assertTrue(newLines().any { it.text == "Shader hearts is on again" })
            assertEquals("off", config[Keys.SCREEN_SHADER])
        } finally {
            safety.turnedOn()
            safety.last = last
        }
    }

    /** Two fingers held on home turn the shader off, whatever it does to the screen. */
    @Test
    fun twoFingersHeldTurnItOff() {
        needsAndroid13()
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitFor("lcd isn't drawn") { drawn() == listOf("lcd") }
        compose.onNodeWithTag("tty-home").performTouchInput {
            down(0, Offset(width * 0.3f, height * 0.3f))
            down(1, Offset(width * 0.7f, height * 0.3f))
            advanceEventTime(2_500)
            up(0)
            up(1)
        }
        compose.waitFor("the shader is still on") { config[Keys.SCREEN_SHADER] == "off" }
        compose.waitFor("it is still drawn") { drawn().isEmpty() }
        val off = newLines().single { "Two fingers were held" in it.text }
        assertTrue(off.text, off.text.startsWith("Shader lcd turned off\n"))
        assertEquals("shader on", off.ctx.values[LogContext.COPY])
    }

    /** The full-screen host is under it without `screen.shader` too: an old Android simply draws nothing. */
    @Test
    fun onOldAndroidNothingIsDrawnAndTheCommandSaysWhy() {
        assumeTrue("this phone has shaders", !supported)
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitForIdle()
        assertTrue(drawn().isEmpty())
        assertTrue(commands.run("shader use crt").any { "Android 13" in it })
        assertTrue(commands.run("shader").any { "needs Android 13" in it })
    }

    // ---- the lean of the phone -------------------------------------------------------------

    /** A gravity sensor that counts, and gives what the test says. */
    private class FakeGravity : GravitySource {
        @Volatile
        var starts = 0

        @Volatile
        var stops = 0

        @Volatile
        var to: OnGravity? = null

        override fun start(to: OnGravity): Boolean {
            starts++
            this.to = to
            return true
        }

        override fun stop() {
            stops++
            to = null
        }

        /** The readings a second it was last asked for. */
        @Volatile
        var fps = 0

        override fun rate(fps: Int) {
            this.fps = fps
        }
    }

    private val gravity = FakeGravity()

    /** The phone's state as the shader is told it. The tests' own phone has animations off, so nothing would move. */
    @Volatile
    private var phone = ShaderClock.Phone(
        batterySaver = false, animationsOff = false, hot = false, charging = true, batteryPercent = 80,
    )
    private val sources = ShaderSources(phone = { phone }, gravity = { gravity })

    /** A still shader that reads the lean. A moving one would never let Compose's test clock come to rest. */
    private val leaning =
        "uniform shader content;\nuniform float2 tilt;\nhalf4 main(float2 p) { return content.eval(p) * (1.0 - 0.1 * abs(tilt.x)); }"

    private fun useLeaning() {
        Shaders.save(app, "zz-lean", leaning)
        config.set(Keys.SCREEN_SHADER, "zz-lean")
        compose.waitFor("zz-lean isn't drawn") { "zz-lean" in drawn() }
    }

    private fun touchHome() = compose.onNodeWithTag("tty-home").performTouchInput {
        down(Offset(width * 0.5f, height * 0.3f))
        up()
    }

    /** The phone lies flat, then its right side is lowered by 30 degrees. */
    private fun leanRight() = compose.runOnUiThread {
        val to = gravity.to!!
        var at = SystemClock.elapsedRealtimeNanos()
        fun read(x: Float, z: Float) = repeat(25) {
            to.on(x, 0f, z, false, 0, at)
            at += 20_000_000L
        }
        read(0f, 9.81f)
        read(-4.9f, 8.5f)
    }

    /** The motion sensor is read while a shader that declares `tilt` shows, and for no other. Then the lean goes back to 0. */
    @Test
    fun theMotionSensorIsReadOnlyForAShaderThatDeclaresTilt() {
        needsAndroid13()
        ttyHome(sources)
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitFor("lcd isn't drawn") { drawn() == listOf("lcd") }
        compose.waitForIdle()
        assertEquals(0, gravity.starts)
        useLeaning()
        compose.waitFor("the sensor isn't read") { gravity.starts == 1 }
        leanRight()
        assertTrue("${LiveTilt.x}", LiveTilt.x > 0.5f)
        config.set(Keys.SCREEN_SHADER, "lcd")
        compose.waitFor("the sensor is still read") { gravity.stops == 1 }
        compose.waitFor("it still leans") { LiveTilt.x == 0f && LiveTilt.y == 0f }
        assertEquals(1, gravity.starts)
    }

    /** Home and a screen over it share one listener, which goes with the last of them. */
    @Test
    fun twoSurfacesShareOneListener() {
        needsAndroid13()
        val vm = home(style = "gui", sources = sources)
        useLeaning()
        compose.waitFor("the sensor isn't read") { gravity.starts == 1 }
        compose.runOnIdle { vm.showTtyScreen("top") }
        compose.waitFor("zz-lean isn't drawn over the screen") { drawn() == listOf("zz-lean", "zz-lean") }
        closeTop(vm)
        compose.waitFor("the screen still draws it") { drawn() == listOf("zz-lean") }
        compose.waitForIdle()
        assertEquals(1, gravity.starts)
        assertEquals(0, gravity.stops)
        config.set(Keys.SCREEN_SHADER, "off")
        compose.waitFor("the sensor is still read") { gravity.stops == 1 }
    }

    /** Behind the widgets page home doesn't read it. */
    @Test
    fun theSensorIsntReadBehindTheWidgetsPage() {
        needsAndroid13()
        var shown by mutableStateOf(true)
        ttyHome(sources) { shown }
        useLeaning()
        compose.waitFor("the sensor isn't read") { gravity.starts == 1 }
        compose.runOnIdle { shown = false }
        compose.waitFor("the sensor is still read") { gravity.stops == 1 }
        compose.runOnIdle { shown = true }
        compose.waitFor("the sensor isn't read again") { gravity.starts == 2 }
    }

    /** What stops a moving shader stops it, too: here battery saver. A touch after it has ended starts it again. */
    @Test
    fun theSensorIsntReadInBatterySaver() {
        needsAndroid13()
        phone = phone.copy(batterySaver = true)
        ttyHome(sources)
        useLeaning()
        compose.waitForIdle()
        Thread.sleep(700)
        assertEquals(0, gravity.starts)
        phone = phone.copy(batterySaver = false)
        touchHome()
        compose.waitFor("the sensor isn't read", 15_000) { gravity.starts == 1 }
        leanRight()
        phone = phone.copy(batterySaver = true)
        compose.waitFor("the sensor is still read", 15_000) { gravity.stops == 1 }
        compose.waitFor("it still leans") { LiveTilt.x == 0f && LiveTilt.y == 0f }
    }

    /**
     * The sensor gives as many readings as the shader is drawn a second: 60 for a moving one with `@fps 60`, the usual
     * for another, and never more than `screen.shader-fps`, which acts at once.
     */
    @Test
    fun theSensorGivesMoreReadingsOnlyForAFastShader() {
        needsAndroid13()
        ttyHome(sources)
        useLeaning()
        compose.waitFor("the sensor isn't read") { gravity.starts == 1 }
        assertEquals(ShaderClock.FPS, gravity.fps)
        // Its clock is the touch, and it doesn't move before the first: Compose's test clock comes to rest.
        Shaders.save(
            app, "zz-ink",
            "// @animated\n// @fps 60\n// @settles 1\nuniform shader content;\nuniform float touchAge;\nuniform float2 tilt;\n" +
                    "half4 main(float2 p) { return content.eval(p) * (1.0 - 0.1 * abs(tilt.x) - 0.1 * step(100.0, touchAge)); }",
        )
        config.set(Keys.SCREEN_SHADER, "zz-ink")
        compose.waitFor("not 60 a second: ${gravity.fps}") { "zz-ink" in drawn() && gravity.fps == 60 }
        config.set(Keys.SHADER_FPS, "30")
        compose.waitFor("over the maximum: ${gravity.fps}") { gravity.fps == 30 }
        config.set(Keys.SHADER_FPS, "120")
        compose.waitFor("not 60 a second again: ${gravity.fps}") { gravity.fps == 60 }
    }

    // ---- a finger --------------------------------------------------------------------------

    /** The press ends with the finger, and with a gesture that Android cancels; what is below still gets its taps. */
    @Test
    fun aPressEndsWithTheFingerAndWithACancel() {
        var pressed = false
        var taps = 0
        compose.setContent {
            Box(
                Modifier
                    .size(200.dp)
                    .testTag("surface")
                    .pointerInput(Unit) {
                        watchTouches(onTouch = {}, onPress = { pressed = it }, onHold = {})
                    }
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable { taps++ })
            }
        }
        val surface = compose.onNodeWithTag("surface")
        fun isPressed() = compose.runOnIdle { pressed }
        assertFalse(isPressed())
        surface.performTouchInput { down(center) }
        assertTrue(isPressed())
        surface.performTouchInput { up() }
        assertFalse(isPressed())
        assertEquals(1, compose.runOnIdle { taps })

        surface.performTouchInput { down(center) }
        assertTrue(isPressed())
        surface.performTouchInput { cancel() }
        assertFalse("a canceled gesture still presses", isPressed())
        assertEquals(1, compose.runOnIdle { taps })

        // Two fingers: waiting whether they are held takes the events of both.
        surface.performTouchInput {
            down(0, Offset(width * 0.3f, height * 0.5f))
            down(1, Offset(width * 0.7f, height * 0.5f))
        }
        assertTrue(isPressed())
        surface.performTouchInput { up(0) }
        assertTrue(isPressed())
        surface.performTouchInput { up(1) }
        assertFalse(isPressed())
        surface.performTouchInput {
            down(0, Offset(width * 0.3f, height * 0.5f))
            down(1, Offset(width * 0.7f, height * 0.5f))
        }
        assertTrue(isPressed())
        surface.performTouchInput { cancel() }
        assertFalse("two canceled fingers still press", isPressed())
    }

    /** A still shader that declares `pressed` is drawn again when a finger comes down and when it goes. */
    @Test
    fun aStillShaderIsDrawnAgainOnPressAndRelease() {
        needsAndroid13()
        Shaders.save(
            app, "zz-press",
            "uniform shader content;\nuniform float pressed;\n" +
                    "half4 main(float2 p) { return half4(pressed, 0.0, 1.0 - pressed, 1.0) + content.eval(p) * 0.0; }",
        )
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "zz-press")
        fun color(): Color =
            compose.onNodeWithTag("tty-home").captureToImage().toPixelMap().let { it[it.width / 2, it.height / 3] }
        compose.waitFor("it isn't drawn") { color().let { it.blue > 0.8f && it.red < 0.2f } }
        compose.onNodeWithTag("tty-home").performTouchInput { down(Offset(width * 0.5f, height * 0.3f)) }
        compose.waitFor("a press isn't drawn") { color().let { it.red > 0.8f && it.blue < 0.2f } }
        compose.onNodeWithTag("tty-home").performTouchInput { cancel() }
        compose.waitFor("the end of the press isn't drawn") { color().let { it.blue > 0.8f && it.red < 0.2f } }
    }

    /** The color in the middle of home, a third of the way down, where [touchHome] touches. */
    private fun homeColor(): Color =
        compose.onNodeWithTag("tty-home").captureToImage().toPixelMap().let { it[it.width / 2, it.height / 3] }

    private fun isRed(c: Color) = c.red > 0.8f && c.blue < 0.2f
    private fun isBlue(c: Color) = c.blue > 0.8f && c.red < 0.2f

    /**
     * `screen.shader-touch` off: a still shader that reads the touch and the finger is drawn as before the first touch,
     * however it is touched. Turned on, at once, a touch reaches it as before.
     */
    @Test
    fun withTouchOffAStillShaderGetsNoTouch() {
        needsAndroid13()
        Shaders.save(
            app, "zz-touch",
            "uniform shader content;\nuniform float2 touch;\nuniform float pressed;\n" +
                    "half4 main(float2 p) { float t = max(pressed, step(0.0, touch.x)); return half4(t, 0.0, 1.0 - t, 1.0) + content.eval(p) * 0.0; }",
        )
        config.set(Keys.SHADER_TOUCH, "off")
        ttyHome()
        config.set(Keys.SCREEN_SHADER, "zz-touch")
        compose.waitFor("it isn't drawn") { isBlue(homeColor()) }
        compose.onNodeWithTag("tty-home").performTouchInput { down(Offset(width * 0.5f, height * 0.3f)) }
        compose.waitForIdle()
        assertTrue("a press reached it", isBlue(homeColor()))
        compose.onNodeWithTag("tty-home").performTouchInput { up() }
        touchHome()
        compose.waitForIdle()
        assertTrue("a touch reached it", isBlue(homeColor()))
        // On again: it starts as if never touched, and the next touch reaches it.
        config.set(Keys.SHADER_TOUCH, "on")
        compose.waitForIdle()
        assertTrue("an old touch reached it", isBlue(homeColor()))
        touchHome()
        compose.waitFor("a touch doesn't reach it") { isRed(homeColor()) }
        // Off again, at once: the touch it had goes.
        config.set(Keys.SHADER_TOUCH, "off")
        compose.waitFor("the touch stays") { isBlue(homeColor()) }
    }

    /**
     * `screen.shader-touch` off: a touch starts no frames for a shader whose only clock is the touch, and it stays as
     * before the first touch. On, as before: a touch starts its frames until it settles, and its age shows.
     */
    @Test
    fun withTouchOffATouchStartsNoFrames() {
        needsAndroid13()
        Shaders.save(
            app, "zz-ink",
            "// @animated\n// @settles 1\nuniform shader content;\nuniform float touchAge;\n" +
                    "half4 main(float2 p) { float t = 1.0 - step(100.0, touchAge); return half4(t, 0.0, 1.0 - t, 1.0) + content.eval(p) * 0.0; }",
        )
        config.set(Keys.SHADER_TOUCH, "off")
        ttyHome(sources)
        config.set(Keys.SCREEN_SHADER, "zz-ink")
        compose.waitFor("it isn't drawn") { "zz-ink" in drawn() }
        compose.waitFor("it isn't drawn as never touched") { isBlue(homeColor()) }
        touchHome()
        compose.waitForIdle()
        Thread.sleep(500)
        assertTrue("a touch started its frames: ${ActiveShaders.moving.value}", "zz-ink" !in ActiveShaders.moving.value)
        assertTrue("a touch reached it", isBlue(homeColor()))
        // On: a touch starts its frames, which stop once it settles, a second later.
        config.set(Keys.SHADER_TOUCH, "on")
        compose.waitForIdle()
        touchHome()
        compose.waitFor("a touch doesn't start its frames") { "zz-ink" in ActiveShaders.moving.value }
        compose.waitFor("its frames don't stop") { "zz-ink" !in ActiveShaders.moving.value }
        assertTrue("the touch didn't reach it", isRed(homeColor()))
    }

    /**
     * A still shader with its scene in a function of its own is drawn whole at first, then with the scene read from its
     * picture, which looks the same. A parameter shows at once, and the picture is made again with it. The programs of
     * the shared shaders that have one compile.
     */
    @Test
    fun aStillShadersSceneIsReadFromItsPicture() {
        needsAndroid13()
        val own = ShaderBox.NAMES.mapNotNull { name -> ShaderScene.of(InstalledShaders.shaderCode(name))?.let { name to it } }
        assertTrue("${own.map { it.first }}", own.map { it.first }.containsAll(listOf("starry", "kintsugi", "windows", "dunes", "seismograph", "plant-shadow", "stained-glass", "hourglass")))
        for ((name, parts) in own) {
            assertNull("$name, the scene", Shaders.compileError(parts.scene))
            assertNull("$name, the rest", Shaders.compileError(parts.over))
        }

        Shaders.save(
            app, "zz-scene",
            "// @param tone 0.0..1.0 = 0.0 Tone\n" +
                    "uniform shader content;\nuniform float tone;\n" +
                    "half4 scene(float2 xy) { return half4(1.0 - tone, 0.0, tone, 1.0); }\n" +
                    "half4 main(float2 xy) { return scene(xy) + content.eval(xy) * 0.0; }",
        )
        commands.run("shader reset zz-scene")
        try {
            val start = ActiveShaders.fromPicture
            config.set(Keys.SCREEN_SHADER, "zz-scene")
            ttyHome()
            compose.waitFor("it isn't drawn") { "zz-scene" in drawn() && isRed(homeColor()) }
            compose.waitFor("its scene isn't read from a picture") { ActiveShaders.fromPicture > start }
            assertTrue("the picture looks different", isRed(homeColor()))
            val before = ActiveShaders.fromPicture
            commands.run("shader set zz-scene tone 1")
            compose.waitFor("the parameter doesn't show") { isBlue(homeColor()) }
            compose.waitFor("no picture with the parameter") { ActiveShaders.fromPicture > before }
            assertTrue("the new picture looks different", isBlue(homeColor()))
        } finally {
            commands.run("shader reset zz-scene")
        }
    }

    /**
     * `screen.shader-still`: a moving shader is one frame, past its start; a touch and the time change nothing, and it
     * shows another moment when a plugin asks (`shader.redraw`). Its scene is read from a picture. Turned off, it moves again.
     */
    @Test
    fun keptStillAMovingShaderIsOneFrame() {
        needsAndroid13()
        fun code(red: String) = "// @animated\nuniform shader content;\nuniform float time;\n" +
            "half4 scene(float2 xy) { float t = $red; return half4(t, 0.0, 1.0 - t, 1.0); }\n" +
            "half4 main(float2 xy) { return scene(xy) + content.eval(xy) * 0.0; }"
        val meta = ShaderMeta.parse(code("0.0"))
        val at = ShaderStill.count.value
        val first = ShaderStill.moment(meta, at)
        val mid = (first + ShaderStill.moment(meta, at + 1)) / 2
        // Blue at the moment now, red at the next one, also when the moments start over there.
        Shaders.save(app, "zz-still", code(if (first < mid) "step($mid, time)" else "step(time, $mid)"))
        config.set(Keys.SHADER_STILL, "on")
        try {
            val start = ActiveShaders.fromPicture
            ttyHome(sources)
            config.set(Keys.SCREEN_SHADER, "zz-still")
            compose.waitFor("it isn't drawn at its moment") { "zz-still" in drawn() && isBlue(homeColor()) }
            compose.waitFor("its scene isn't read from a picture") { ActiveShaders.fromPicture > start }
            touchHome()
            compose.waitForIdle()
            assertTrue("it moves", "zz-still" !in ActiveShaders.moving.value)
            assertTrue("a touch reached it", isBlue(homeColor()))
            ShaderStill.request(app, byUser = true)
            ShaderStill.load(app)
            compose.waitFor("no other moment after a plugin asked") { isRed(homeColor()) }
            config.set(Keys.SHADER_STILL, "off")
            compose.waitFor("it doesn't move again") { "zz-still" in ActiveShaders.moving.value }
        } finally {
            config.reset(Keys.SHADER_STILL)
        }
    }

    /**
     * `screen.shader-fade` is the value of the parameter of its title in each shader over home: a change shows at once, also while its
     * slider is dragged ([Config.preview]), in a still shader and in one that is kept still. `shader set` names the setting.
     */
    @Test
    fun theFadeSettingDrawsAStillShaderAgain() {
        needsAndroid13()
        val body = "// @param lines 0.0..1.0 = 1.0 Fade toward the newest lines\nuniform shader content;\nuniform float time;\nuniform float lines;\n" +
            "half4 main(float2 xy) { return half4(lines, 0.0, 1.0 - lines, 1.0) + content.eval(xy) * 0.0 * time; }"
        Shaders.save(app, "zz-scene", body)
        Shaders.save(app, "zz-still", "// @animated\n$body")
        config.set(Keys.SHADER_STILL, "on")
        try {
            config.set(Keys.SHADER_FADE, "0")
            ttyHome(sources)
            for (name in listOf("zz-scene", "zz-still")) {
                config.set(Keys.SCREEN_SHADER, name)
                compose.waitFor("$name isn't drawn with the setting") { name in drawn() && isBlue(homeColor()) }
                config.set(Keys.SHADER_FADE, "100")
                compose.waitFor("$name isn't drawn again") { isRed(homeColor()) }
                config.preview(Keys.SHADER_FADE, "0")
                compose.waitFor("$name doesn't show the slider's value") { isBlue(homeColor()) }
                config.preview(Keys.SHADER_FADE, null)
                compose.waitFor("$name keeps the slider's value") { isRed(homeColor()) }
                config.set(Keys.SHADER_FADE, "0")
                compose.waitFor("$name isn't drawn again") { isBlue(homeColor()) }
                assertTrue("$name moves", name !in ActiveShaders.moving.value)
            }
            commands.run("shader set zz-still lines 1")
            compose.waitFor("nothing names the setting") { errors("'config set screen.shader-fade 100' sets it").isNotEmpty() }
            compose.waitForIdle()
            assertTrue("a value of its own counts", isBlue(homeColor()))
        } finally {
            config.preview(Keys.SHADER_FADE, null)
            config.reset(Keys.SHADER_FADE)
            config.reset(Keys.SHADER_STILL)
        }
    }

    /** Kept still, a shader that reads the seconds has the minute's start: drawn again within the minute it is the same. */
    @Test
    fun keptStillTheDateIsTheMinutes() {
        needsAndroid13()
        val body = "float t = step(0.001, mod(date.w, 60.0)); return half4(t, 0.0, 1.0 - t, 1.0)"
        config.set(Keys.SHADER_STILL, "on")
        try {
            ttyHome(sources)
            Shaders.save(app, "zz-still", "// @animated\nuniform shader content;\nuniform float time;\nuniform float4 date;\n" +
                "half4 main(float2 xy) { $body + content.eval(xy) * 0.0 * time; }")
            config.set(Keys.SCREEN_SHADER, "zz-still")
            compose.waitFor("it has the seconds") { "zz-still" in drawn() && isBlue(homeColor()) }
            // The same with a scene of its own, read from its picture.
            val start = ActiveShaders.fromPicture
            Shaders.save(app, "zz-scene", "// @animated\nuniform shader content;\nuniform float time;\nuniform float4 date;\n" +
                "half4 scene(float2 xy) { $body + 0.0 * time; }\nhalf4 main(float2 xy) { return scene(xy) + content.eval(xy) * 0.0; }")
            config.set(Keys.SCREEN_SHADER, "zz-scene")
            compose.waitFor("its scene isn't read from a picture") { ActiveShaders.fromPicture > start }
            assertTrue("its picture has the seconds", isBlue(homeColor()))
        } finally {
            config.reset(Keys.SHADER_STILL)
        }
    }

    // ---- the app selector ------------------------------------------------------------------

    /** The view home is drawn in, for putting the keyboard away ([keyboardDown]). */
    private var view: android.view.View? = null

    /** Puts the keyboard away, as a person does before sliding on the edge: the selector's strip shows only then. */
    private fun keyboardDown() = compose.keyboardDown(view, idleFirst = false)

    /**
     * A still shader that paints all of home magenta, a color no app icon has in its middle: one for text
     * ([text]), or one that isn't, as a scene.
     */
    private fun useFill(text: Boolean) {
        val name = if (text) "zz-fill-text" else "zz-fill"
        Shaders.save(
            app, name,
            (if (text) "// @text\n" else "") +
                    "uniform shader content;\nhalf4 main(float2 p) { return half4(1.0, 0.0, 1.0, 1.0) + content.eval(p) * 0.0; }",
        )
        config.set(Keys.SCREEN_SHADER, name)
        compose.waitFor("$name isn't drawn") { name in drawn() }
    }

    private fun isFill(c: Color) = c.red > 0.95f && c.green < 0.05f && c.blue > 0.95f

    private fun icons() = compose.onAllNodesWithTag("app-selector-icon", useUnmergedTree = true)

    /** Slides along the edge and lifts there, so the list stays open with its icons ([rows]: what the list shows). */
    private fun openSelector(rows: () -> Boolean = { icons().fetchSemanticsNodes().isNotEmpty() }) {
        keyboardDown()
        compose.waitFor("no selector") { compose.onAllNodesWithTag("app-selector").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("app-selector").performTouchInput {
            down(center)
            moveBy(Offset(0f, 20.dp.toPx()), delayMillis = 50)
        }
        compose.waitFor("the list doesn't open") { rows() }
        compose.onNodeWithTag("app-selector").performTouchInput { up() }
        compose.waitForIdle()
    }

    /**
     * The highest app icon the open list shows whole (a row cut by the list's edge is left out): where it
     * is, and the color in its middle, as the screen shows it. One picture; null while the list shows none.
     */
    private fun topIcon(): Pair<Rect, Color>? {
        val nodes = icons().fetchSemanticsNodes()
        val i = nodes.indices
            .filter { nodes[it].boundsInRoot.let { b -> b.width > 0f && b.height >= b.width - 1f } }
            .minByOrNull { nodes[it].boundsInRoot.top } ?: return null
        val picture = icons()[i].captureToImage().toPixelMap()
        return nodes[i].boundsInRoot to picture[picture.width / 2, picture.height / 2]
    }

    /**
     * Each app icon the open list shows whole, by the app's row (its text), highest first: where it is, and the
     * color in its middle, as the screen shows it.
     */
    private fun wholeIcons(): List<Triple<String, Rect, Color>> {
        val nodes = icons().fetchSemanticsNodes()
        // A row is one clickable node: its text is in the merged tree, under the same id.
        val rows = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().associateBy { it.id }
        fun app(icon: androidx.compose.ui.semantics.SemanticsNode): String {
            var p = icon.parent
            while (p != null && p.id !in rows) p = p.parent
            val row = checkNotNull(p?.let { rows[it.id] }) { "an icon outside a row" }
            return (row.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty() +
                    row.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty()).joinToString()
        }
        return nodes.indices
            .filter { nodes[it].boundsInRoot.let { b -> b.width > 0f && b.height >= b.width - 1f } }
            .sortedBy { nodes[it].boundsInRoot.top }
            .map { i ->
                val picture = icons()[i].captureToImage().toPixelMap()
                Triple(app(nodes[i]), nodes[i].boundsInRoot, picture[picture.width / 2, picture.height / 2])
            }
    }

    /**
     * A shader that isn't for text (a scene) takes the page and faint text apart by their color, and would
     * wash out an app icon high on the screen: the app selector is drawn over its picture, and an icon looks
     * as it does with no shader.
     */
    @Test
    fun theSelectorIsDrawnOverAShaderThatIsntForText() {
        needsAndroid13()
        config.set(Keys.SELECTOR_RAIL, "on")
        home(style = "gui")
        useFill(text = false)
        openSelector()
        // Its icon loads in the background: until then the shader's picture shows where it goes.
        compose.waitFor("the icon is drawn through the shader") { topIcon()?.second?.let { !isFill(it) } == true }
        compose.waitForIdle()
        val over = wholeIcons()
        assertFalse("the highest icon is drawn through the shader", isFill(over.first().third))
        // The same icon with no shader. Without it, the selector is built again, closed. Where the list comes to
        // rest after the slide varies by a part of a row, so the icon is found by its app, not by its place.
        config.set(Keys.SCREEN_SHADER, "off")
        compose.waitFor("the shader is still drawn") { drawn().isEmpty() }
        if (compose.onAllNodesWithTag("app-selector-panel").fetchSemanticsNodes().isEmpty()) openSelector()
        val plain = checkNotNull(wholeIcons().firstOrNull()) { "no icon shows whole" }
        assertTrue("the icon's row has its app's name", plain.first.isNotBlank())
        val same = checkNotNull(over.firstOrNull { it.first == plain.first }) {
            "${plain.first} isn't shown whole over the shader: ${over.map { it.first }}"
        }
        val (a, b) = plain.third to same.third
        for ((x, y) in listOf(a.red to b.red, a.green to b.green, a.blue to b.blue)) {
            assertEquals("$b over the shader, $a without it", x, y, 0.02f)
        }
    }

    /** A shader for text works on all of home, the app selector too: a CRT's curve and lines cover the whole screen. */
    @Test
    fun aShaderForTextIsOverTheSelector() {
        needsAndroid13()
        config.set(Keys.SELECTOR_RAIL, "on")
        home(style = "gui")
        useFill(text = true)
        openSelector()
        assertTrue("the selector is drawn over a shader for text", isFill(checkNotNull(topIcon()) { "no icon shows whole" }.second))
    }

    /** On the grid's home, the GUI's selector (`tty.selector gui`) with its icons is drawn over a scene too. */
    @Test
    fun theGuisSelectorOnTheGridIsDrawnOverAShaderThatIsntForText() {
        needsAndroid13()
        config.set(Keys.SELECTOR_RAIL, "on")
        config.set(Keys.TTY_SELECTOR, "gui")
        ttyHome()
        useFill(text = false)
        openSelector()
        compose.waitFor("the icon is drawn through the shader") { topIcon()?.second?.let { !isFill(it) } == true }
    }

    /**
     * On the GUI's home, the grid's selector (`tty.selector tty`) has no icons: it is drawn through a scene
     * with the log's text, as on the grid's home. The still shader paints all of it, its row's words too.
     */
    @Test
    fun theGridsSelectorOnTheGuiHomeIsUnderAShaderThatIsntForText() {
        needsAndroid13()
        config.set(Keys.SELECTOR_RAIL, "on")
        config.set(Keys.TTY_SELECTOR, "tty")
        home(style = "gui")
        useFill(text = false)
        val rows = { compose.onAllNodesWithTag("tty-selector-row") }
        openSelector { rows().fetchSemanticsNodes().isNotEmpty() }
        // A row in the middle of the list: whole, and within home.
        val nodes = rows().fetchSemanticsNodes()
        val middle = nodes.indices.sortedBy { nodes[it].boundsInRoot.top }[nodes.size / 2]
        val picture = rows()[middle].captureToImage().toPixelMap()
        var other = 0
        for (x in 0 until picture.width) for (y in 0 until picture.height) if (!isFill(picture[x, y])) other++
        assertEquals("pixels of the row drawn over the shader", 0, other)
    }

    /** `shader` lists the installed ones with their descriptions, and checks one. */
    @Test
    fun theCommandListsAndChecks() {
        val listed = commands.run("shader").joinToString("\n")
        for (name in ShaderBox.NAMES) assertTrue(listed, name in listed)
        if (supported) {
            assertTrue(commands.run("shader check crt").any { "compiles" in it })
            assertTrue(commands.run("shader check rain").any { "Animated" in it })
            assertTrue(commands.run("shader check foil").any { "Kolahal sets" in it && "tilt" in it })
            assertTrue(commands.run("shader check frost").any { "Kolahal sets" in it && "pressed" in it })
        }
        assertFalse(commands.lines("shader check zz-none").isEmpty())
        assertEquals("off", config[Keys.SCREEN_SHADER])
    }

    /** A shader from a file is the user's own: it shows in the list and can be used; `shader rm` deletes it. */
    @Test
    fun aFileOfYoursIsAShader() {
        Shaders.save(app, "zz-fine", "// @description Mine\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }")
        assertTrue("zz-fine" in Shaders.names)
        assertTrue("zz-fine" in Keys.SCREEN_SHADER.choices)
        // The description is beside the name, in the line's own field, not in its text.
        val listed = commands.lines("shader").single { it.text.startsWith("zz-fine") }
        assertEquals("Mine", listed.ctx.values[LogContext.DESC])
        if (supported) {
            commands.run("shader use zz-fine")
            assertEquals("zz-fine", config[Keys.SCREEN_SHADER])
        }
        commands.run("shader rm zz-fine")
        assertFalse("zz-fine" in Shaders.names)
        // The setting falls back to none when its file is gone.
        assertEquals("off", config[Keys.SCREEN_SHADER])
    }

    /** Off always works, and says so when nothing is on. */
    @Test
    fun offWorksWithNothingOn() {
        assertTrue(commands.run("shader off").any { "No shader is on" in it })
    }
}
