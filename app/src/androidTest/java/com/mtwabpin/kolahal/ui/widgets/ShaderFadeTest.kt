// LAST_UPDATED: [2026-12-23 Wed 23:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import com.mtwabpin.kolahal.ui.tty.rememberTtyShader
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * `screen.shader-fade` is for the surfaces with the newest lines: home's shader follows it, and the same shader behind a widgets page
 * ([rememberPageShader]) and as a card's scene ([CardScene]) doesn't. The shader is one color: blue at 0, red at 1.
 */
@RunWith(AndroidJUnit4::class)
class ShaderFadeTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders(emptyList())

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    @Before
    fun setUp() {
        assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        ShaderSafety.get(app).turnedOn()
        // As installed from kolahal-scripts: a card draws no other.
        ShaderStore(app).recordShared(mapOf(NAME to CODE))
        Shaders.save(app, NAME, CODE)
    }

    @After
    fun tearDown() {
        ShaderParams.reset(app, NAME)
        ShaderSafety.get(app).turnedOn()
    }

    private fun show() {
        val stat = WidgetSpec.Stat(WidgetBase(), value = "14°", scene = NAME)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetLook provides WidgetLook.PLAIN) {
                        Column {
                            Box(Modifier.size(120.dp).testTag(HOME).then(rememberTtyShader(NAME, rememberTtyGrid())).page(marked = true))
                            Box(Modifier.size(120.dp).testTag(PAGE).then(rememberPageShader(NAME)?.look ?: Modifier).page(marked = true))
                            Box(Modifier.width(184.dp).testTag(CARD)) {
                                WidgetCard(
                                    title = "",
                                    height = 92.dp,
                                    spec = stat,
                                    note = null,
                                    description = WidgetWords.description(null, stat, 0, ZoneId.of("UTC")),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun picture(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
    private fun color(tag: String): Color = picture(tag).let { it[it.width / 2, it.height / 2] }
    private fun isRed(tag: String) = color(tag).let { it.red > 0.8f && it.blue < 0.2f }
    private fun isBlue(tag: String) = color(tag).let { it.blue > 0.8f && it.red < 0.2f }

    @Test
    fun onlyHomeFollowsTheSetting() {
        config.set(Keys.SHADER_FADE, "0")
        show()
        compose.waitFor("home isn't drawn at 0", 10_000) { isBlue(HOME) }
        compose.waitFor("the page isn't drawn with the shader's default", 10_000) { isBlue(PAGE) }
        compose.waitFor("the card never drew its scene", 10_000) {
            compose.onAllNodes(hasTestTag(STAT_SCENE_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        val page = picture(PAGE).buffer
        val card = picture(CARD).buffer
        config.set(Keys.SHADER_FADE, "100")
        compose.waitFor("home isn't drawn again at 100") { isRed(HOME) }
        compose.waitForIdle()
        assertArrayEquals("the page's background follows the setting", page, picture(PAGE).buffer)
        assertArrayEquals("the card's scene follows the setting", card, picture(CARD).buffer)
        // A value kept from 1.15 counts for them, and not for home.
        config.set(Keys.SHADER_FADE, "0")
        compose.waitFor("home isn't drawn again at 0") { isBlue(HOME) }
        ShaderParams.set(app, NAME, ShaderMeta.parse(CODE).fade!!, 1f)
        compose.waitFor("the page doesn't have the shader's value") { isRed(PAGE) }
        compose.waitFor("the card's scene doesn't have the shader's value") { !picture(CARD).buffer.contentEquals(card) }
        assertFalse("home has the shader's value", isRed(HOME))
        // Its only parameter is the fade: a reset still clears what is kept.
        CommandRunner(app).run("shader reset $NAME")
        compose.waitFor("the page keeps the shader's value") { isBlue(PAGE) }
    }

    private companion object {
        const val NAME = "zz-fade"
        const val HOME = "home"
        const val PAGE = "page"
        const val CARD = "card"
        const val CODE = "// @param lines 0.0..1.0 = 0.0 Fade toward the newest lines\nuniform shader content;\nuniform float lines;\n" +
            "half4 main(float2 xy) { return half4(lines, 0.0, 1.0 - lines, 1.0) + content.eval(xy) * 0.0; }"
    }
}
