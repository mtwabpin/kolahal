// LAST_UPDATED: [2026-12-23 Wed 15:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Assert.assertFalse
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
        PluginPack.put(context, PLUGIN, mapOf("flat" to flat)) {}
        vm = viewModels.terminal(context.applicationContext as Application)
    }

    @After
    fun tearDown() = PluginPack.delete(context, PLUGIN)

    private fun put(n: Int, shader: String = "flat", tap: WidgetTap? = null, moves: Boolean = false) = compose.runOnUiThread {
        val spec = WidgetSpec.Shader(
            WidgetBase(tap = tap), shader, "A color", data = mapOf("green" to listOf(if (n == 1) 0.2f else 0.8f)),
            value = "E$n", label = "Element $n", moves = moves,
        )
        val page = PluginPage(
            title = "Scenes", cards = listOf(PageCard(spec, WidgetSize.S4X4)), next = PageTurn("Element ${n + 1}", "${n + 1}"),
        )
        vm.pluginPage.value = PluginPageState(PLUGIN, "$n", page, shownAt = System.currentTimeMillis())
    }

    private fun show(shader: String = "flat", tap: WidgetTap? = null, moves: Boolean = false) {
        put(1, shader, tap, moves)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(
                    LocalShaderSources provides ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) }),
                ) { PluginPageScreen(vm) }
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
        val before = compose.runOnIdle { vm.pluginPage.value }
        full().performTouchInput { swipeLeft() }
        compose.waitFor("the swipe ran nothing") { vm.pluginPage.value !== before }
        put(2)
        compose.waitFor("the scene never changed", 10_000) { there(FULL_SCENE_TAG) && green() > 0.6f }
        compose.waitFor("its words never changed") {
            compose.onAllNodes(hasTestTag(FULL_SCENE_TAG) and hasContentDescription("Element 2", substring = true)).fetchSemanticsNodes().isNotEmpty()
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
