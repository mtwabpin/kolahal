// LAST_UPDATED: [2026-12-24 Thu 16:52]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.ShaderSources
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A `shader` card on a plugin's page and as a widget: its words, its play button, its sliders, and what it does without a scene. */
@RunWith(AndroidJUnit4::class)
class ShaderSceneCardTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pond = WidgetSpec.Shader(
        WidgetBase(), "pond", "A pond", value = "Fe", label = "Iron", caption = "Number 26",
        sliders = listOf(WidgetSpec.ShaderSlider("birds", "Birds", 0f, 7f, step = 1f, value = 2f)),
    )

    /** A phone where a shader moves; battery saver stops it. */
    private var phone by mutableStateOf(ShaderClock.Phone(false, false, false, true, 100))

    private var controls: SceneControls? = null

    private fun show(spec: WidgetSpec.Shader, page: Boolean = true, seen: Boolean = false) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                val made = if (page) rememberSceneControls(spec) else null
                controls = made
                CompositionLocalProvider(
                    LocalSceneControls provides made,
                    LocalOnPage provides page,
                    // A scene that isn't seen neither moves nor asks the phone. One that moves never lets a test come to rest.
                    LocalWidgetsShown provides seen,
                    LocalShaderSources provides ShaderSources(phone = { phone }),
                ) {
                    Column(Modifier.width(368.dp)) {
                        Box { WidgetCard(title = "", height = 368.dp, spec = spec, note = null, description = "card") }
                        made?.let { SceneSliders(it) }
                    }
                }
            }
        }
    }

    private fun drawn() = compose.onAllNodes(hasTestTag(SCENE_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun has(label: String) = compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun needsShaders() = assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)

    @Test
    fun onAPageItPlaysAndPauses() {
        needsShaders()
        show(pond)
        compose.waitFor("the scene never came", 10_000) { drawn() && has("Pause") }
        val card = compose.onNode(hasTestTag(SCENE_TAG), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = compose.onNode(hasTestTag(SCENE_PLAY_TAG)).fetchSemanticsNode().boundsInRoot
        assertTrue("the button at $button isn't in the lower right corner of $card", button.left > card.center.x && button.top > card.center.y)
        compose.onNode(hasTestTag(SCENE_PLAY_TAG)).performClick()
        compose.waitFor("it never paused", 5_000) { has("Play") }
        assertFalse(controls!!.playing)
        compose.onNode(hasTestTag(SCENE_PLAY_TAG)).performClick()
        compose.waitFor("it never played again", 5_000) { has("Pause") }
    }

    /** In battery saver there is no button to press, and the card says why nothing moves. */
    @Test
    fun aPausedPhoneIsSaidInTheButtonsPlace() {
        needsShaders()
        phone = ShaderClock.Phone(true, false, false, false, 100)
        show(pond, seen = true)
        compose.waitFor("the reason never came", 10_000) {
            compose.onAllNodes(hasText("Paused in battery saver"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasTestTag(SCENE_PLAY_TAG)).assertCountEquals(0)
    }

    @Test
    fun aSliderSetsItsParameterAtItsSteps() {
        needsShaders()
        show(pond)
        compose.waitFor("the scene never came", 10_000) { drawn() }
        compose.onNode(hasTestTag(SCENE_SLIDER_TAG + "birds")).performSemanticsAction(SemanticsActions.SetProgress) { it(5.2f) }
        compose.runOnIdle { assertEquals(5f, controls!!.values["birds"]) }
        assertTrue(compose.onAllNodes(hasText("5"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    /** Widget corners is for the sliders' container too: Square fills its corner, which its own leave to the page. */
    @Test
    fun theSlidersTakeTheCornersSetting() {
        needsShaders()
        val config = Config.get(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            config.set(Keys.WIDGET_CORNERS, "own")
            show(pond)
            compose.waitFor("the scene never came", 10_000) { drawn() }
            compose.waitForIdle()
            val density = compose.density.density
            val card = compose.onNode(hasTestTag("widget-card"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            // The container is 8 dp under the card, and its content 16 dp in from its side.
            val left = card.left.toInt()
            val top = (card.bottom + 8 * density).toInt()
            fun corner() = compose.onRoot().captureToImage().toPixelMap().let { it[left + 2, top + 2] to it[left + (8 * density).toInt(), top + (40 * density).toInt()] }
            corner().let { (corner, inside) -> assertNotEquals("its own corners are round", inside, corner) }
            compose.runOnIdle { config.set(Keys.WIDGET_CORNERS, "square") }
            compose.waitForIdle()
            corner().let { (corner, inside) -> assertEquals("Square leaves them round", inside, corner) }
        } finally {
            config.reset(Keys.WIDGET_CORNERS)
        }
    }

    /** The next page's card has the same shader: its sliders start at its own values, and the scene never goes. */
    @Test
    fun anotherCardOfTheSameShaderStartsWithItsOwnSliders() {
        needsShaders()
        var spec by mutableStateOf(pond)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    val made = rememberSceneControls(spec)
                    controls = made
                    CompositionLocalProvider(LocalSceneControls provides made, LocalOnPage provides true, LocalWidgetsShown provides false) {
                        Column(Modifier.width(368.dp)) {
                            Box { WidgetCard(title = "", height = 368.dp, spec = spec, note = null, description = "card") }
                            SceneSliders(made)
                        }
                    }
                }
            }
        }
        compose.waitFor("the scene never came", 10_000) { drawn() }
        compose.onNode(hasTestTag(SCENE_SLIDER_TAG + "birds")).performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        compose.runOnIdle { spec = pond.copy(label = "Cobalt", sliders = listOf(pond.sliders[0].copy(value = 3f))) }
        compose.waitForIdle()
        assertTrue("the scene went", drawn())
        assertTrue(compose.runOnIdle { controls!!.values.isEmpty() && controls!!.meta != null })
        assertTrue(compose.onAllNodes(hasText("3"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    /** An update of the plugin, or its Undo, changes the shader under an open card: the card reads it again. */
    @Test
    fun anOpenCardFollowsThePluginsFiles() {
        needsShaders()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun paint(color: String) = "uniform shader content; uniform float4 date; half4 main(float2 p) { return $color + content.eval(p) * 0.0; }"
        fun put(color: String) = PluginPack.put(context, "zz-pack", mapOf("ground" to paint(color))) {}
        fun middle() = compose.onRoot().captureToImage().toPixelMap().let { it[it.width / 2, it.height / 4] }
        try {
            put("half4(1.0, 0.0, 0.0, 1.0)")
            compose.setContent {
                KolahalTheme {
                    GuiTheme {
                        CompositionLocalProvider(LocalPictureScript provides "zz-pack", LocalWidgetsShown provides false) {
                            Box(Modifier.width(368.dp)) {
                                WidgetCard(title = "", height = 368.dp, spec = WidgetSpec.Shader(WidgetBase(), "ground", "Ground"), note = null, description = "card")
                            }
                        }
                    }
                }
            }
            compose.waitFor("not red", 10_000) { middle().let { it.red > 0.8f && it.blue < 0.2f } }
            put("half4(0.0, 0.0, 1.0, 1.0)")
            compose.waitFor("the card has the shader before", 10_000) { middle().let { it.blue > 0.8f && it.red < 0.2f } }
            // A card that is one still frame has the minute's start.
            put("half4(step(0.001, mod(date.w, 60.0)), 1.0, 0.0, 1.0)")
            compose.waitFor("the card has the seconds", 10_000) { middle().let { it.green > 0.8f && it.red < 0.2f } }
        } finally {
            PluginPack.delete(context, "zz-pack")
        }
    }

    @Test
    fun aWidgetIsOneStillFrame() {
        needsShaders()
        show(pond, page = false)
        compose.waitFor("the scene never came", 10_000) { drawn() }
        compose.onAllNodes(hasTestTag(SCENE_PLAY_TAG)).assertCountEquals(0)
        compose.onAllNodes(hasTestTag(SCENE_SLIDER_TAG + "birds")).assertCountEquals(0)
    }

    /** The card's name is on one line at the foot of a 2x2 card, and the scene behind it is mostly the card's own color. */
    @Test
    fun aNameReadsOverABrightScene() {
        needsShaders()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val white = "uniform shader content; half4 main(float2 p) { return half4(1.0) + content.eval(p) * 0.0; }"
        var font by mutableStateOf(1f)
        var ground = Color.Unspecified
        PluginPack.put(context, "zz-pack", mapOf("board" to white)) {}
        try {
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                    KolahalTheme {
                        GuiTheme {
                            ground = lookColors().card
                            CompositionLocalProvider(LocalPictureScript provides "zz-pack", LocalWidgetsShown provides false) {
                                Box(Modifier.width(193.dp)) {
                                    WidgetCard(title = "Chess puzzle", height = 193.dp, spec = WidgetSpec.Shader(WidgetBase(), "board", "Board"), note = null, description = "card")
                                }
                            }
                        }
                    }
                }
            }
            for (scale in listOf(1f, 1.5f, 2f)) {
                font = scale
                compose.waitFor("the scene never came", 10_000) { drawn() }
                compose.waitForIdle()
                val words = compose.onNode(hasText("Chess puzzle"), useUnmergedTree = true).fetchSemanticsNode()
                val layouts = mutableListOf<TextLayoutResult>()
                words.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                assertEquals("font $scale", 1, layouts.single().lineCount)
                val pixels = compose.onNode(hasTestTag("widget-card"), useUnmergedTree = true).captureToImage().toPixelMap()
                val card = compose.onNode(hasTestTag("widget-card"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val y = (words.boundsInRoot.center.y - card.top).toInt()
                // Beside the words white shows through a little; the scene's top stays white.
                assertEquals("font $scale", ground.red * SCRIM_WORDS + 1f - SCRIM_WORDS, pixels[pixels.width - 40, y].red, 0.06f)
                assertTrue("font $scale: the scene is covered", pixels[pixels.width / 2, 40].red > 0.95f)
            }
        } finally {
            PluginPack.delete(context, "zz-pack")
        }
    }

    /** Scrolled away and back, a card has its scene in its first frame: the shader isn't read and compiled again. */
    @Test
    fun aCardThatComesBackHasItsSceneAtOnce() {
        needsShaders()
        var there by mutableStateOf(true)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides false) {
                        Box(Modifier.width(368.dp)) {
                            if (there) WidgetCard(title = "", height = 368.dp, spec = pond, note = null, description = "card")
                        }
                    }
                }
            }
        }
        compose.waitFor("the scene never came", 10_000) { drawn() }
        // A picture of the card, so it was drawn.
        compose.onNode(hasTestTag(SCENE_TAG), useUnmergedTree = true).captureToImage()
        compose.runOnUiThread { there = false }
        compose.waitForIdle()
        assertFalse(drawn())
        fun card() = compose.onAllNodes(hasTestTag("widget-card"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { there = true }
            var frames = 0
            while (!card() && frames++ < 10) compose.mainClock.advanceTimeByFrame()
            assertTrue("the card never came back", card())
            assertTrue("the card came without its scene", drawn())
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** A still frame keeps its pixels, and is drawn again when its plugin gives it another value. */
    @Test
    fun aStillFrameFollowsItsValues() {
        needsShaders()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var spec by mutableStateOf(WidgetSpec.Shader(WidgetBase(), "tone", "Tone", params = mapOf("tone" to "1")))
        fun middle() = compose.onRoot().captureToImage().toPixelMap().let { it[it.width / 2, it.height / 4] }
        try {
            val code = "// @param tone 0.0..1.0 = 0.0 Tone\nuniform shader content; uniform float tone; " +
                    "half4 main(float2 p) { return half4(tone, 0.0, 1.0 - tone, 1.0) + content.eval(p) * 0.0; }"
            PluginPack.put(context, "zz-tone", mapOf("tone" to code)) {}
            compose.setContent {
                KolahalTheme {
                    GuiTheme {
                        CompositionLocalProvider(LocalPictureScript provides "zz-tone", LocalWidgetsShown provides false) {
                            Box(Modifier.width(368.dp)) { WidgetCard(title = "", height = 368.dp, spec = spec, note = null, description = "card") }
                        }
                    }
                }
            }
            compose.waitFor("not red", 10_000) { middle().let { it.red > 0.8f && it.blue < 0.2f } }
            compose.runOnIdle { spec = spec.copy(params = mapOf("tone" to "0")) }
            compose.waitFor("the card has the value before", 10_000) { middle().let { it.blue > 0.8f && it.red < 0.2f } }
        } finally {
            PluginPack.delete(context, "zz-tone")
        }
    }

    /** The symbol in the terminal font, the name and the caption: each line's leftmost ink is on one edge, on the card's flat color. */
    @Test
    fun theWordsStartOnOneEdge() {
        var spec by mutableStateOf(pond)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalOnPage provides true) {
                        Box(Modifier.width(368.dp)) { WidgetCard(title = "", height = 368.dp, spec = spec, note = null, description = "card") }
                    }
                }
            }
        }
        for ((symbol, name) in listOf("Fe" to "Iron", "Cm" to "Curium", "W" to "Tungsten", "I" to "Iodine")) {
            val value = StyledText.wrap(StyledText.Style.BOLD, StyledText.wrap(StyledText.Style.MONO, symbol))
            compose.runOnIdle { spec = pond.copy(shader = "not-there", value = value, label = name, caption = "Number 26, mass 55.845") }
            compose.waitForIdle()
            val picture = compose.onRoot().captureToImage().toPixelMap()
            val starts = listOf(symbol, name, "Number 26, mass 55.845").map { words ->
                val box = compose.onNode(hasText(words), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val ground = picture[box.left.toInt() - 8, box.top.toInt()]
                fun off(x: Int, y: Int) = picture[x, y].let { abs(it.red - ground.red) + abs(it.green - ground.green) + abs(it.blue - ground.blue) }
                val rows = box.top.toInt() + 1 until box.bottom.toInt() - 1
                val columns = box.left.toInt() - 8 until minOf(box.right.toInt(), picture.width)
                val most = columns.maxOf { x -> rows.maxOf { y -> off(x, y) } }
                columns.first { x -> rows.any { y -> off(x, y) >= most / 4 } }
            }
            assertTrue("$name: $starts", starts.max() - starts.min() <= 1)
        }
    }

    /** A shader that isn't there: the words alone, without sliders that would change nothing. */
    @Test
    fun withoutASceneTheWordsStay() {
        show(pond.copy(shader = "not-there"))
        compose.waitFor("the sliders never went", 10_000) { controls?.gone == true }
        compose.waitForIdle()
        assertFalse(drawn())
        for (word in listOf("Fe", "Iron", "Number 26")) {
            assertTrue(word, compose.onAllNodes(hasText(word), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        }
        compose.onAllNodes(hasTestTag(SCENE_PLAY_TAG)).assertCountEquals(0)
        compose.onAllNodes(hasTestTag(SCENE_SLIDER_TAG + "birds")).assertCountEquals(0)
    }
}
