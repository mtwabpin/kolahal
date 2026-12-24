// LAST_UPDATED: [2026-12-25 Fri 00:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.wallpaper.PictureLook
import com.mtwabpin.kolahal.ui.wallpaper.PictureRender
import com.mtwabpin.kolahal.ui.wallpaper.PictureResult
import com.mtwabpin.kolahal.waitFor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A shader's photo (`@image`): the picture in storage ([ShaderImages]) is what the shader draws through its child, on
 * home and in Lab's pictures, and with none it draws its empty state, without an error.
 */
@RunWith(AndroidJUnit4::class)
class ShaderPhotoTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    /**
     * The photo fills its opening, the whole surface, drawn in the photo's own pixels; with none (size 0, 0) the surface
     * is blue, the empty state.
     */
    private val code = """
        // @image photo Photo
        uniform shader content;
        uniform shader photo;
        uniform float2 photoSize;
        uniform float2 resolution;
        half4 main(float2 p) {
            if (photoSize.x <= 0.0) return half4(0.0, 0.0, 1.0, 1.0) + content.eval(p) * 0.0;
            return half4(photo.eval(p / resolution * photoSize).rgb, 1.0) + content.eval(p) * 0.0;
        }
    """.trimIndent()

    @Before
    fun setUp() {
        assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        ShaderSafety.get(app).turnedOn()
        Shaders.remove(app, NAME)
        Shaders.save(app, NAME, code)
    }

    @After
    fun tearDown() {
        Shaders.remove(app, NAME)
        ShaderSafety.get(app).turnedOn()
    }

    /** A picture of one color, as a picked photo is saved. */
    private fun solid(color: Int): Bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun home() {
        config.set(Keys.HOME_STYLE, "tty")
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme {
                Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.safeDrawing)) {
                    Box(Modifier.size(360.dp, 700.dp)) { TerminalScreen(vm) }
                }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("tty-home").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The color in the middle of home, a third of the way down. */
    private fun color(): Color =
        compose.onNodeWithTag("tty-home").captureToImage().toPixelMap().let { it[it.width / 2, it.height / 3] }

    @Test
    fun homeDrawsThePhotoInStorage() {
        ShaderImages.save(app, NAME, "photo", solid(AndroidColor.RED))
        home()
        config.set(Keys.SCREEN_SHADER, NAME)
        compose.waitFor("the photo isn't drawn") { color().let { it.red > 0.8f && it.green < 0.2f && it.blue < 0.2f } }
        // Another photo is drawn again at once.
        compose.runOnIdle { ShaderImages.save(app, NAME, "photo", solid(AndroidColor.GREEN)) }
        compose.waitFor("the new photo isn't drawn") { color().let { it.green > 0.8f && it.red < 0.2f && it.blue < 0.2f } }
        // Removed, the shader draws its empty state.
        compose.runOnIdle { ShaderImages.remove(app, NAME, "photo") }
        compose.waitFor("the empty state isn't drawn") { color().let { it.blue > 0.8f && it.red < 0.2f } }
        assertTrue(LogRepository.get(app).recent(200, afterId = lines.start).none { it.kind == LogKind.ERROR && NAME in it.text })
    }

    /** The first frame of a shader that has a photo has it already, as at a start: the empty state isn't seen before it. */
    @Test
    fun theFirstFrameHasThePhoto() {
        ShaderImages.save(app, NAME, "photo", solid(AndroidColor.RED))
        home()
        config.set(Keys.SCREEN_SHADER, NAME)
        var empty = false
        compose.waitFor("the photo isn't drawn") {
            val now = color()
            if (now.blue > 0.8f && now.red < 0.2f) empty = true
            now.red > 0.8f && now.green < 0.2f && now.blue < 0.2f
        }
        assertTrue("drawn without its photo first", !empty)
    }

    @Test
    fun withNoPhotoItDrawsWithoutAnError() {
        ShaderImages.removeAll(app, NAME)
        home()
        config.set(Keys.SCREEN_SHADER, NAME)
        compose.waitFor("the empty state isn't drawn") { color().let { it.blue > 0.8f && it.red < 0.2f } }
        assertTrue(LogRepository.get(app).recent(200, afterId = lines.start).none { it.kind == LogKind.ERROR && NAME in it.text })
        assertEquals(NAME, config[Keys.SCREEN_SHADER])
    }

    /** Lab's pictures draw the photo too, and the empty state without one. */
    @Test
    fun aPictureDrawsThePhoto() {
        fun middle(photo: Bitmap?): Int {
            val look = PictureLook(emptyMap(), true, emptyList(), 0f, null, 0f, 360, 10f, 20f, photo = photo)
            val result = PictureRender.draw(code, look, 120, 90)
            assertTrue("$result", result is PictureResult.Drawn)
            val bitmap = (result as PictureResult.Drawn).bitmap
            return bitmap.getPixel(60, 45).also { bitmap.recycle() }
        }
        val red = middle(solid(AndroidColor.RED))
        assertTrue("%08x".format(red), AndroidColor.red(red) > 200 && AndroidColor.blue(red) < 50)
        val empty = middle(null)
        assertTrue("%08x".format(empty), AndroidColor.blue(empty) > 200 && AndroidColor.red(empty) < 50)
    }

    private companion object {
        const val NAME = "zz-photo"
    }
}
