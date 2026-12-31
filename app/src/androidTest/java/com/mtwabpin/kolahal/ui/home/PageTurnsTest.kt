// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every page turn (`home.page-turn`), stopped half way: both pages are drawn where [PageTurnMath] puts them, and a settled
 * page is drawn without a layer, as it was before. Three plain pages, red, blue and red, on a green ground.
 */
@RunWith(AndroidJUnit4::class)
class PageTurnsTest {
    @get:Rule
    val compose = createComposeRule()

    private var turn by mutableStateOf(PageTurn.SLIDE)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var turns: PageTurns? = null
    private var density = 1f
    private lateinit var pager: PagerState
    private lateinit var scope: CoroutineScope

    private fun show() = compose.setContent {
        KolahalTheme {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                pager = rememberPagerState { PAGES.size }
                scope = rememberCoroutineScope()
                density = LocalDensity.current.density
                // The emulator's animations are off, and pages would slide.
                val now = rememberPageTurns(pager, turn, animated = { true })
                turns = now
                Box(Modifier.size(300.dp, 400.dp).background(Color.Green)) {
                    HorizontalPager(
                        pager, Modifier.fillMaxSize().testTag(TAG), beyondViewportPageCount = PAGES.size - 1, userScrollEnabled = false,
                    ) { page -> Box(Modifier.fillMaxSize().turnedBy(now, page).background(PAGES[page])) }
                }
            }
        }
    }

    private fun picture(): PixelMap = compose.onNodeWithTag(TAG).captureToImage().toPixelMap()

    private fun position(): Float = compose.runOnIdle { pager.currentPage + pager.currentPageOffsetFraction }

    /** Shows [next] with the pager settled on the first page, its shader compiled. */
    private fun start(next: PageTurn) {
        compose.runOnIdle { turn = next }
        compose.runOnIdle { scope.launch { pager.scrollToPage(0) } }
        compose.waitForIdle()
        if (next == PageTurn.SLIDE) return
        compose.waitFor("${next.id} never got its shader") { turns!!.run { !next.shaded || shader != null || failed != null } }
        assertNull("${next.id} can't be drawn", turns!!.failed)
        assertSettled(next, Color.Red)
    }

    /** Turns to page [to] with the clock stopped, runs [check] about half way, and lets the turn end. */
    private fun halfWay(to: Int, middle: Float, check: () -> Unit) {
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { scope.launch { pager.animateScrollToPage(to, animationSpec = tween(600, easing = LinearEasing)) } }
            var frames = 0
            while (position() < middle && frames++ < 100) compose.mainClock.advanceTimeByFrame()
            assertEquals("the turn never got there", middle, position(), 0.1f)
            check()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
    }

    /** The page of [color] fills the pager, and no page has a layer of the turn's. */
    private fun assertSettled(turn: PageTurn, color: Color) {
        assertEquals("${turn.id}: layers at rest", 0, turns?.layers ?: 0)
        val picture = picture()
        for (x in listOf(1, picture.width / 3, picture.width - 2)) for (y in listOf(1, picture.height / 2, picture.height - 2)) {
            assertEquals("${turn.id} at $x, $y", color, picture[x, y])
        }
    }

    /** What is seen at a place: a page's color, shaded or half faded or not, or the ground's. Null for none of them. */
    private fun PixelMap.seen(x: Int, y: Int): Color? {
        val c = this[x, y]
        return when {
            c.red > c.green + 0.1f && c.red > c.blue + 0.1f -> Color.Red
            c.blue > c.green + 0.1f && c.blue > c.red + 0.1f -> Color.Blue
            c.green > c.red + 0.1f && c.green > c.blue + 0.1f -> Color.Green
            else -> null
        }
    }

    /** Across the middle of the picture, each page is where the math has it, and the ground is where no page is. */
    private fun assertWhereTheMathSays(turn: PageTurn, picture: PixelMap) {
        val f = position().let { it - it.toInt() }
        val rtl = direction == LayoutDirection.Rtl
        val width = picture.width.toFloat()
        fun shown(offset: Float): Pair<Float, Float> {
            val look = PageTurnMath.look(turn, offset, width, density, rtl, if (turn.stepsBack) turns!!.back else 1f)
                ?: PageLook(left = (if (rtl) -offset else offset) * width, from = 0f, to = width)
            return look.shown(width)
        }
        val leaving = shown(-f)
        val coming = shown(1f - f)
        fun Pair<Float, Float>.has(x: Int, margin: Float) = x > first + margin && x < second - margin
        var checked = 0
        for (x in 2 until picture.width - 2 step 7) {
            val seen = picture.seen(x, picture.height / 2)
            val name = "${turn.id} (rtl $rtl) at $f, x $x: leaving $leaving, coming $coming"
            when {
                leaving.has(x, MARGIN) -> assertEquals(name, Color.Red, seen)
                coming.has(x, MARGIN) -> assertEquals(name, Color.Blue, seen)
                !leaving.has(x, -MARGIN) && !coming.has(x, -MARGIN) -> assertEquals(name, Color.Green, seen)
                else -> continue
            }
            checked++
        }
        assertTrue("${turn.id}: $checked places", checked > 10)
    }

    @Test
    fun pagesAreWhereTheMathSaysHalfWay() {
        show()
        for (next in PageTurn.entries.filter { !it.shaded && it != PageTurn.FADE }) for (way in LayoutDirection.entries) {
            compose.runOnIdle { direction = way }
            start(next)
            halfWay(1, 0.45f) {
                val picture = picture()
                assertWhereTheMathSays(next, picture)
                if (next != PageTurn.SLIDE) assertTrue("${next.id}: no layer on its way", turns!!.layers > 0)
            }
            assertSettled(next, Color.Blue)
        }
    }

    /** Fade has both pages in the same place, one faint while the other is there. */
    @Test
    fun fadeMovesNothing() {
        show()
        start(PageTurn.FADE)
        halfWay(1, 0.2f) {
            val picture = picture()
            for (x in listOf(2, picture.width / 2, picture.width - 3)) assertEquals("at $x", Color.Red, picture.seen(x, picture.height / 2))
        }
        assertSettled(PageTurn.FADE, Color.Blue)
    }

    /** A turn with a shader shows both pages on its way, and all but nothing of the ground between them. */
    @Test
    fun aShaderDrawsBothPages() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        show()
        for (next in PageTurn.entries.filter { it.shaded }) for (way in LayoutDirection.entries) {
            compose.runOnIdle { direction = way }
            start(next)
            halfWay(1, 0.5f) {
                val picture = picture()
                assertNull("${next.id} can't be drawn", turns!!.failed)
                assertEquals("${next.id}: layers", 2, turns!!.layers)
                val seen = buildList {
                    for (x in 1 until picture.width step 5) for (y in 1 until picture.height step 5) add(picture.seen(x, y))
                }
                fun part(color: Color) = seen.count { it == color } / seen.size.toFloat()
                assertTrue("${next.id}: ${part(Color.Red)} of the page that leaves", part(Color.Red) > 0.05f)
                assertTrue("${next.id}: ${part(Color.Blue)} of the page that comes", part(Color.Blue) > 0.05f)
                // Between the cells of Characters the ground is seen, as they turn.
                if (next != PageTurn.CHARACTERS) assertTrue("${next.id}: ${part(Color.Green)} of the ground", part(Color.Green) < 0.01f)
            }
            assertSettled(next, Color.Blue)
        }
    }

    /** From the first page to the third: past the second, the turn is between it and the third. */
    @Test
    fun aTurnOverTwoPagesGoesPageByPage() {
        show()
        val all = PageTurn.entries.filter { it != PageTurn.SLIDE && (!it.shaded || Shaders.supported) }
        for (next in all) {
            start(next)
            halfWay(2, 1.45f) {
                picture()
                assertNull("${next.id} can't be drawn", turns!!.failed)
                assertTrue("${next.id}: ${turns!!.layers} layers", turns!!.layers in 1..2)
            }
            assertSettled(next, Color.Red)
        }
    }

    /** A finger that lets go: the pages end exactly on the next one, also when it was fast, or went the other way. */
    @Test
    fun aSwipeEndsOnThePage() {
        show()
        for (next in PageTurn.entries.filter { it.slow && (!it.shaded || Shaders.supported) }) for (speed in listOf(1_500f, 60_000f, -900f)) {
            start(next)
            compose.runOnIdle { pager.dispatchRawDelta(pager.layoutInfo.pageSize * 0.2f) }
            compose.runOnIdle { scope.launch { pager.turnTo(1, turns, speed) } }
            compose.waitForIdle()
            assertEquals("${next.id} at $speed", 1f, position(), 0.0002f)
            compose.runOnIdle { assertEquals(1, pager.settledPage) }
            assertSettled(next, Color.Blue)
        }
    }

    /** Pages get smaller with the time a turn takes, not at once with a quick finger. At rest it starts over. */
    @Test
    fun aStepBackTakesItsTime() {
        show()
        start(PageTurn.ZOOM)
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { pager.dispatchRawDelta(pager.layoutInfo.pageSize * 0.4f) }
            repeat(3) { compose.mainClock.advanceTimeByFrame() }
            assertTrue("after three frames: ${turns!!.back}", turns!!.back < 0.1f)
            compose.mainClock.advanceTimeBy(600)
            assertEquals(1f, turns!!.back, 0f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { scope.launch { pager.turnTo(0, turns) } }
        compose.waitForIdle()
        assertEquals(0f, turns!!.back, 0f)
    }

    /** Slide has nothing to draw with: pages are drawn exactly as the pager has them. */
    @Test
    fun slideAddsNothing() {
        show()
        start(PageTurn.SLIDE)
        assertNull(turns)
        compose.runOnIdle { turn = PageTurn.COVER }
        compose.waitForIdle()
        assertNotNull(turns)
    }

    private companion object {
        const val TAG = "turned-pager"

        /** The pages, by their colors. */
        val PAGES = listOf(Color.Red, Color.Blue, Color.Red)

        /** How far from a page's edge the picture is looked at, in px. */
        const val MARGIN = 6f
    }
}
