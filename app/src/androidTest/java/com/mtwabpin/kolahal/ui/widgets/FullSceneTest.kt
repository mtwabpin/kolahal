// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.ShaderSources
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A tap on a shader's card on a plugin's page: the scene over the whole screen ([FullSceneView]). The scenes are flat colors. */
@RunWith(AndroidJUnit4::class)
class FullSceneTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val viewModels = TestViewModels()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var vm: TerminalViewModel

    @Before
    fun setUp() {
        assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val flat = """
            // @name Flat
            // @description One color
            // @data green 1
            // @animated
            uniform shader content;
            uniform float time;
            uniform float green[1];
            half4 main(float2 at) { return half4(1.0, green[0], 0.0 * time, 1.0); }
        """.trimIndent()
        // Half green at the start, more of it turned to the right and less turned to the left. It stands still by itself.
        val solid = """
            // @name Solid
            // @description One color, as far as it is turned
            uniform shader content;
            uniform float2 turn;
            half4 main(float2 at) { return half4(1.0, half(0.5 + 0.4 * sin(turn.x)), 0.0, 1.0); }
        """.trimIndent()
        PluginPack.put(context, PLUGIN, mapOf("flat" to flat, "solid" to solid)) {}
        vm = viewModels.terminal(context.applicationContext as Application)
    }

    @After
    fun tearDown() = PluginPack.delete(context, PLUGIN)

    private fun put(n: Int, shader: String = "flat", tap: WidgetTap? = null, moves: Boolean = false) = compose.runOnUiThread {
        // Solid takes none.
        val data = if (shader == "solid") emptyMap<String, List<Float>>() else mapOf("green" to listOf(if (n == 1) 0.2f else 0.8f))
        val spec = WidgetSpec.Shader(
            WidgetBase(tap = tap), shader, "A color", data = data,
            value = "E$n", label = "Element $n", moves = moves,
        )
        val page = PluginPage(
            title = "Scenes", cards = listOf(PageCard(spec, WidgetSize.S4X4)), next = PageTurn("Element ${n + 1}", "${n + 1}"),
        )
        vm.pluginPage(PLUGIN).value = PluginPageState(PLUGIN, "$n", page, shownAt = System.currentTimeMillis())
    }

    private fun show(shader: String = "flat", tap: WidgetTap? = null, moves: Boolean = false) {
        put(1, shader, tap, moves)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(
                    LocalShaderSources provides ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) }),
                ) { PluginPageScreen(vm, PLUGIN) }
            }
        }
    }

    private fun there(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun opens() = compose.onAllNodes(hasClickLabel(FullScene.OPEN)).fetchSemanticsNodes().isNotEmpty()
    private fun full(): SemanticsNodeInteraction = compose.onNode(hasTestTag(FULL_SCENE_TAG))

    private fun open() {
        compose.waitFor("the card never could be opened", 10_000) { opens() }
        compose.onNode(hasClickLabel(FullScene.OPEN)).performClick()
        compose.waitFor("the scene never opened") { there(FULL_SCENE_TAG) }
        compose.waitForIdle()
    }

    /** How green the middle of the whole screen's scene is, its red being full. */
    private fun green(): Float {
        val picture = full().captureToImage().toPixelMap()
        val at = picture[picture.width / 2, picture.height / 3]
        assertTrue("the scene isn't drawn: $at", at.red > 0.9f && at.blue < 0.1f)
        return at.green
    }

    @Test
    fun aTapOpensTheSceneAndBackClosesIt() {
        show()
        open()
        val room = compose.activity.window.decorView
        val scene = full().fetchSemanticsNode().size
        assertTrue("$scene of ${room.width} x ${room.height}", scene.width >= room.width && scene.height >= room.height)
        assertTrue(green() < 0.4f)
        // To the window in front, the scene's.
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitFor("Back never closed it") { !there(FULL_SCENE_TAG) }
        assertTrue("the page went too", there(SCENE_TAG) && opens())
    }

    @Test
    fun theBackButtonClosesIt() {
        show()
        open()
        // The page has a Back of its own under it.
        val backs = compose.onAllNodes(hasContentDescription("Back"))
        backs[backs.fetchSemanticsNodes().size - 1].performClick()
        compose.waitFor("Back never closed it") { !there(FULL_SCENE_TAG) }
        assertTrue(there(SCENE_TAG))
    }

    @Test
    fun aTapHidesTheWordsAndAnotherShowsThem() {
        show()
        open()
        assertTrue(there(FULL_SCENE_WORDS_TAG))
        full().performClick()
        compose.waitFor("the words stayed") { !there(FULL_SCENE_WORDS_TAG) }
        assertTrue(there(FULL_SCENE_TAG))
        full().performClick()
        compose.waitFor("the words never came back") { there(FULL_SCENE_WORDS_TAG) }
    }

    /** Play is in the lower right of the screen. The page's clock is stopped here: a moving scene never comes to rest. */
    @Test
    fun theButtonIsInTheLowerRight() {
        compose.mainClock.autoAdvance = false
        show(moves = true)
        fun until(what: String, check: () -> Boolean) {
            val end = System.nanoTime() + 10_000_000_000L
            while (!check()) {
                assertTrue(what, System.nanoTime() < end)
                compose.mainClock.advanceTimeByFrame()
                Thread.sleep(5)
            }
        }
        until("the card never could be opened") { opens() }
        compose.onNode(hasClickLabel(FullScene.OPEN)).performClick()
        until("the scene never opened") { there(FULL_SCENE_TAG) }
        compose.mainClock.advanceTimeBy(2_000)
        val scene = full().fetchSemanticsNode().boundsInRoot
        // The card under it has a button of its own.
        val button = compose.onNode(hasTestTag(SCENE_PLAY_TAG) and hasAnyAncestor(isDialog()), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val dp = context.resources.displayMetrics.density
        assertTrue("$button in $scene", button.right in scene.right - 60 * dp..scene.right && button.top > scene.height * 0.75f)
    }

    /** A swipe asks for the next page, and the page that comes changes the open scene in place. */
    @Test
    fun aSwipeTurnsThePageUnderIt() {
        show()
        open()
        val before = compose.runOnIdle { vm.pluginPage(PLUGIN).value }
        full().performTouchInput { swipeLeft() }
        compose.waitFor("the swipe ran nothing") { vm.pluginPage(PLUGIN).value !== before }
        put(2)
        compose.waitFor("the scene never changed", 10_000) { there(FULL_SCENE_TAG) && green() > 0.6f }
        compose.waitFor("its words never changed") {
            compose.onAllNodes(hasTestTag(FULL_SCENE_TAG) and hasContentDescription("Element 2", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A drag turns a shader that declares `turn`, and not the page; a double tap takes it back. The test waits for the page to
     * come to rest each time, so a frame after the glide would keep it from ending.
     */
    @Test
    fun aDragTurnsTheSceneAndADoubleTapTakesItBack() {
        show("solid")
        open()
        assertEquals(0.5f, green(), 0.05f)
        val before = compose.runOnIdle { vm.pluginPage(PLUGIN).value }
        // A quarter of a turn or so, and the finger rests before it lifts: no glide.
        full().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width / 20f, 0f)) }
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
        assertTrue("not turned: ${green()}", green() > 0.75f)
        assertTrue("the words went", there(FULL_SCENE_WORDS_TAG))
        full().performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(0.5f, green(), 0.05f)
        assertTrue("a double tap hid the words", there(FULL_SCENE_WORDS_TAG))
        assertSame("the page turned", before, compose.runOnIdle { vm.pluginPage(PLUGIN).value })
    }

    /** Let go in a move, it goes on after the finger. */
    @Test
    fun aFlingGlidesOn() {
        show("solid")
        open()
        // To the left, an eighth of the width: without a glide that is a turn of 22 degrees at most.
        full().performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(-width / 40f, 0f)) }
            up()
        }
        compose.waitForIdle()
        assertTrue("it stopped with the finger: ${green()}", green() < 0.3f)
    }

    /** The foot of the screen stays the page's: a swipe there runs its next. */
    @Test
    fun aSwipeAtTheFootTurnsThePageOfASceneThatCanBeTurned() {
        show("solid")
        open()
        val before = compose.runOnIdle { vm.pluginPage(PLUGIN).value }
        full().performTouchInput { swipe(Offset(width * 0.8f, height * 0.9f), Offset(width * 0.2f, height * 0.9f)) }
        compose.waitFor("the swipe ran nothing") { vm.pluginPage(PLUGIN).value !== before }
        // A turn would stay with the same scene on the next page.
        put(2, "solid")
        compose.waitFor("the scene turned, or went", 10_000) { there(FULL_SCENE_TAG) && green() in 0.45f..0.55f }
    }

    /** With a keyboard in use, as only then the scene has the focus: nine presses are an eighth of a turn. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theArrowKeysTurnIt() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.setInTouchMode(false)
        try {
            show("solid")
            open()
            compose.waitFor("the scene never had the focus") {
                compose.onAllNodes(hasTestTag(FULL_SCENE_TAG) and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            full().performKeyInput { repeat(9) { pressKey(Key.DirectionRight) } }
            compose.waitForIdle()
            assertEquals(0.5f + 0.4f * 0.707f, green(), 0.05f)
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @Test
    fun aCardsOwnTapWins() {
        show(tap = WidgetTap(args = "own", label = "Own"))
        compose.waitFor("the scene never came", 10_000) { there(SCENE_TAG) }
        compose.waitForIdle()
        assertFalse(opens())
        compose.onNode(hasClickLabel("Own")).performClick()
        compose.waitForIdle()
        assertFalse(there(FULL_SCENE_TAG))
    }

    @Test
    fun withoutASceneThereIsNoTap() {
        show(shader = "not-there")
        compose.waitFor("the words never came") { there(pageCardTag(0)) }
        Thread.sleep(1_000)
        compose.waitForIdle()
        assertFalse(there(SCENE_TAG))
        assertFalse(opens())
    }

    private companion object {
        const val PLUGIN = "fullscenetest"
    }
}
