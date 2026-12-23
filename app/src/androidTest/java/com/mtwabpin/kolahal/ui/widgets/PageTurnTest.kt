// LAST_UPDATED: [2026-12-23 Wed 14:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PageView
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * A plugin's page that turns, frame by frame: its cards, its scene and its buttons stay where they are, and no frame
 * shows what is under them. The scenes here are one flat color each, red with more or less green, which no card has.
 */
@RunWith(AndroidJUnit4::class)
class PageTurnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val viewModels = TestViewModels()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var vm: TerminalViewModel

    private fun flat(blue: String) = """
        // @name Flat
        // @description One color
        // @data amount 1
        uniform shader content;
        uniform float amount[1];
        half4 main(float2 at) { return half4(1.0, amount[0], $blue, 1.0); }
    """.trimIndent()

    @Before
    fun setUp() {
        assumeTrue("shaders need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        PluginPack.put(context, PLUGIN, mapOf("flat" to flat("0.0"), "other" to flat("0.2"))) {}
    }

    @After
    fun tearDown() = PluginPack.delete(context, PLUGIN)

    private fun page(n: Int, green: Float, shader: String) = PluginPage(
        title = "Turns",
        subtitle = "Page $n",
        cards = listOf(
            PageCard(WidgetSpec.Shader(WidgetBase(), shader, "A color", data = mapOf("amount" to listOf(green)), moves = false), WidgetSize.S4X2),
            PageCard(WidgetSpec.Stat(WidgetBase(), "$n", label = "Page"), WidgetSize.S4X2),
            PageCard(WidgetSpec.Toggles(WidgetBase(), listOf(WidgetSpec.Toggle("Daily", false, WidgetTap(args = "daily $n")))), WidgetSize.S4X1),
        ),
        buttons = listOf(WidgetSpec.Button("Set", WidgetTap(args = "set $n", label = "Set"))),
        previous = PageTurn("Page ${n - 1}", "${n - 1}"),
        next = PageTurn("Page ${n + 1}", "${n + 1}"),
        views = listOf(PageView("One", "one", shader == "flat"), PageView("Two", "two", shader == "other")),
    )

    private fun show(page: PluginPage, args: String) = compose.runOnUiThread {
        vm.pluginPage.value = PluginPageState(PLUGIN, args, page, shownAt = System.currentTimeMillis())
    }

    private fun bounds(tag: String): Rect = compose.onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Where to look, by name: the scene's middle, and a bare spot of each other surface that must stay. Both pages have them in the same places. */
    private fun spots(): Map<String, Offset> {
        val dp = context.resources.displayMetrics.density
        fun corner(card: Int) = bounds(pageCardTag(card)).let { Offset(it.right - 20 * dp, it.bottom - 6 * dp) }
        return mapOf(
            "scene" to bounds(pageCardTag(0)).center,
            "stat" to corner(1),
            "switch row" to corner(2),
            "button" to bounds(pageButtonTag(1)).let { Offset(it.left + 28 * dp, it.center.y) },
            "arrow" to bounds(pageButtonTag(2)).let { Offset(it.left + 10 * dp, it.center.y) },
        )
    }

    private fun colors(spots: Map<String, Offset>): Map<String, Color> {
        val picture: PixelMap = compose.onRoot().captureToImage().toPixelMap()
        return spots.mapValues { (_, at) -> picture[at.x.toInt(), at.y.toInt()] }
    }

    private fun near(a: Color, b: Color) =
        abs(a.red - b.red) < NEAR && abs(a.green - b.green) < NEAR && abs(a.blue - b.blue) < NEAR

    /** Turns from a page to another whose scene is from [shader], and looks at every frame. */
    private fun turns(shader: String) {
        vm = viewModels.terminal(context.applicationContext as Application)
        show(page(1, 0.2f, "flat"), "1")
        compose.setContent { KolahalTheme { PluginPageScreen(vm) } }
        var seen: Any? = null
        val drawn = runCatching {
            compose.waitUntil(10_000) {
                seen = runCatching { colors(spots()) }.getOrElse { it }
                (seen as? Map<*, *>)?.get("scene")?.let { it as Color; it.red > 0.9f && it.blue < 0.1f } == true
            }
        }
        assertTrue("the first scene never came: $seen", drawn.isSuccess)
        compose.waitForIdle()
        // Found once: while cards fade, there may be two in one place.
        val spots = spots()
        val before = colors(spots)

        compose.mainClock.autoAdvance = false
        show(page(2, 0.8f, shader), "2")
        val frames = mutableListOf<Map<String, Color>>()
        // The file is read on another thread, so the frames go on for a second of real time at least.
        val until = System.nanoTime() + 1_000_000_000L
        while (frames.size < FRAMES || System.nanoTime() < until) {
            compose.mainClock.advanceTimeByFrame()
            frames += colors(spots)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = colors(spots)

        assertTrue("the scene never changed: $before, $after", after.getValue("scene").green > before.getValue("scene").green + 0.3f)
        frames.forEachIndexed { i, frame ->
            for ((part, color) in frame) {
                val a = before.getValue(part)
                val b = after.getValue(part)
                fun within(channel: (Color) -> Float) =
                    channel(color) in minOf(channel(a), channel(b)) - NEAR..maxOf(channel(a), channel(b)) + NEAR
                assertTrue("frame $i: the $part is $color, between $a and $b", within { it.red } && within { it.green } && within { it.blue })
            }
        }
        for (part in before.keys - "scene") assertTrue("the $part has another color", near(before.getValue(part), after.getValue(part)))
    }

    /** The same shader with other numbers, as from one element to the next. */
    @Test
    fun aTurnChangesThePageInPlace() = turns("flat")

    /** Another view with a shader of its own: the scene before stays until the new one can be drawn. */
    @Test
    fun anotherViewsSceneTakesThePlaceOfTheOneBefore() = turns("other")

    private companion object {
        const val PLUGIN = "turntest"
        const val FRAMES = 40

        /** A little more than a rounding of the color. */
        const val NEAR = 0.008f
    }
}
