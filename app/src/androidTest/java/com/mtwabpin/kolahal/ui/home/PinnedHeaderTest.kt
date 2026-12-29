// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.media.session.PlaybackState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Term
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pinned header: what it shows, the turns its items take, the dots, and what a touch does. */
@RunWith(AndroidJUnit4::class)
class PinnedHeaderTest {
    @get:Rule
    val compose = createComposeRule()
    private val config = Config.get(InstrumentationRegistry.getInstrumentation().targetContext)
    private val taps = mutableListOf<String>()
    private val presses = mutableListOf<String>()
    private var refreshes = 0
    private var pins by mutableStateOf(emptyList<StatusLine>())
    private var np by mutableStateOf<NowPlaying?>(null)
    private var version by mutableIntStateOf(0)
    private var followed by mutableStateOf<String?>(null)

    @After
    fun tearDown() {
        config.reset(Keys.HEADER_PINNED_SECONDS)
        config.reset(Keys.HEADER_PINNED_DOTS)
        config.reset(Keys.HEADER_PINNED_BAR_ABOVE)
        config.reset(Keys.HEADER_PINNED_BAR_BELOW)
    }

    private fun pin(
        name: String,
        text: String = "$name text",
        progress: Float? = null,
        refresh: Int? = null
    ) =
        StatusLine(name, text, progress, refresh)

    private fun track(): NowPlaying {
        val now = System.currentTimeMillis()
        return NowPlaying(
            "com.example.player",
            "Player",
            "Song",
            "Band",
            PlaybackState.STATE_PLAYING,
            0,
            now,
            1f,
            10_000,
            now
        )
    }

    /** The header with [items], its clock driven by the test: nothing moves until [advance]. */
    private fun show(
        vararg items: StatusLine,
        seconds: Int? = null,
        screenReader: Boolean = false
    ) {
        seconds?.let { config.set(Keys.HEADER_PINNED_SECONDS, it.toString()) }
        pins = items.toList()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            KolahalTheme {
                Box(Modifier.width(360.dp)) {
                    PinnedHeader(
                        np,
                        pins,
                        config,
                        version,
                        {},
                        {},
                        { taps += it },
                        { presses += it },
                        { refreshes++ },
                        screenReader = screenReader,
                        followed = followed,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun advance(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    /** Only [name]'s item on screen, none of the others in [all]. */
    private fun showing(name: String, vararg all: String) {
        compose.onNodeWithTag(if (name == "media") "header-media" else "pinned-$name")
            .assertExists()
        all.filter { it != name }
            .forEach { compose.onNodeWithTag("pinned-$it").assertDoesNotExist() }
    }

    @Test
    fun withNothingItTakesNoRoom() {
        show()
        compose.onNodeWithTag("pinned-header").assertDoesNotExist()
    }

    /** A script's item shows its text alone, for room; a screen reader hears the script's name first. */
    @Test
    fun aScriptsItemShowsItsTextAlone() {
        show(pin("cricket", "NZ 136/8 (33.2 ov) v IND"))
        compose.onNodeWithText("NZ 136/8 (33.2 ov) v IND").assertExists()
        compose.onNodeWithText("cricket", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("cricket: NZ 136/8 (33.2 ov) v IND").assertExists()
        // One item: nothing marks which.
        compose.onNodeWithTag("pinned-dots").assertDoesNotExist()
    }

    /** The line `follow` shows outside Kolahal has an icon, and says so to a screen reader; the others don't. The line keeps its height. */
    @Test
    fun aFollowedLineHasAnIcon() {
        show(pin("cricket", "NZ 136/8"))
        val icon = compose.onNodeWithTag("pinned-followed", useUnmergedTree = true)
        icon.assertDoesNotExist()
        val before = compose.onNodeWithTag("pinned-cricket").fetchSemanticsNode().size.height
        followed = "cricket"
        compose.mainClock.advanceTimeByFrame()
        icon.assertExists()
        compose.onNodeWithContentDescription("cricket: NZ 136/8, followed").assertExists()
        assertEquals(before, compose.onNodeWithTag("pinned-cricket").fetchSemanticsNode().size.height)
        followed = "chess"
        compose.mainClock.advanceTimeByFrame()
        icon.assertDoesNotExist()
    }

    /** Each item for header.pinned-seconds, then the next, back round to the first. */
    @Test
    fun itemsTakeTurns() {
        show(pin("a"), pin("b"), pin("c"), seconds = 3)
        showing("a", "a", "b", "c")
        advance(2_900)
        showing("a", "a", "b", "c")
        // Its slide takes a moment.
        advance(1_100)
        showing("b", "a", "b", "c")
        advance(3_000)
        showing("c", "a", "b", "c")
        advance(3_000)
        showing("a", "a", "b", "c")
    }

    @Test
    fun dotsShowUpToTheSetting() {
        show(pin("a"), pin("b"), pin("c"))
        compose.onNodeWithTag("pinned-dots").assertContentDescriptionEquals("1 of 3")

        pins = pins + pin("d")
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("pinned-dots").assertDoesNotExist()

        compose.runOnIdle {
            config.set(Keys.HEADER_PINNED_DOTS, "5")
            version++
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("pinned-dots").assertContentDescriptionEquals("1 of 4")

        compose.runOnIdle {
            config.set(Keys.HEADER_PINNED_DOTS, "0")
            version++
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("pinned-dots").assertDoesNotExist()
    }

    /**
     * A tap on the dots shows the next item at once, and its turn lasts the full time. Their touch is
     * 48 dp wide, the line's end padding included, and as high as the line: a tap at its start edge
     * and one at its top count too. The item's own tap doesn't run.
     */
    @Test
    fun aTapOnTheDotsShowsTheNextItem() {
        show(pin("a"), pin("b"), pin("c"), seconds = 3)
        val dots = compose.onNodeWithTag("pinned-dots")
        dots.assertWidthIsAtLeast(48.dp)
        assertEquals(
            compose.onNodeWithTag("pinned-header").fetchSemanticsNode().size.height,
            dots.fetchSemanticsNode().size.height
        )
        dots.assertHasClickAction()
        dots.performTouchInput { click(Offset(1f, height / 2f)) }
        advance(1_000)
        showing("b", "a", "b", "c")
        dots.assertContentDescriptionEquals("2 of 3")
        dots.performTouchInput { click(Offset(width - 1f, 1f)) }
        advance(1_000)
        showing("c", "a", "b", "c")
        // Its turn started with the tap: it lasts the full 3 seconds.
        advance(1_500)
        showing("c", "a", "b", "c")
        advance(1_500)
        showing("a", "a", "b", "c")
        assertEquals(emptyList<String>(), taps)
    }

    /**
     * While a screen reader is on, the items stay, so the one under its focus isn't replaced. The dots
     * show whatever header.pinned-dots says, and their action shows the next item.
     */
    @Test
    fun aScreenReaderStopsTheTurns() {
        config.set(Keys.HEADER_PINNED_DOTS, "0")
        show(pin("a"), pin("b"), seconds = 2, screenReader = true)
        advance(10_000)
        showing("a", "a", "b")
        compose.onNodeWithTag("pinned-dots").assertContentDescriptionEquals("1 of 2")
            .performSemanticsAction(SemanticsActions.OnClick)
        advance(1_000)
        showing("b", "a", "b")
        advance(10_000)
        showing("b", "a", "b")
    }

    /** What's playing goes first, and the dots count it. */
    @Test
    fun musicGoesFirst() {
        np = track()
        show(pin("cricket"), seconds = 2)
        showing("media", "cricket")
        compose.onNodeWithTag("pinned-dots").assertContentDescriptionEquals("1 of 2")
        advance(3_000)
        showing("cricket")
        compose.onNodeWithTag("header-media").assertDoesNotExist()
        compose.onNodeWithTag("pinned-dots").assertContentDescriptionEquals("2 of 2")
    }

    /** A finger on the line keeps the item showing; its turn starts again when it lifts. */
    @Test
    fun holdingKeepsTheItem() {
        show(pin("a"), pin("b"), seconds = 2)
        compose.onNodeWithTag("pinned-header").performTouchInput { down(center) }
        advance(6_000)
        showing("a", "a", "b")
        compose.onNodeWithTag("pinned-header").performTouchInput { up() }
        advance(1_500)
        showing("a", "a", "b")
        advance(1_500)
        showing("b", "a", "b")
    }

    /** A new text shows in place, and the item keeps its turn's time. */
    @Test
    fun aChangedTextShowsInPlace() {
        show(pin("a"), pin("b"), seconds = 3)
        advance(2_000)
        pins = listOf(pin("a", "a moved on"), pin("b"))
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("a moved on").assertExists()
        showing("a", "a", "b")
        advance(2_000)
        showing("b", "a", "b")
    }

    @Test
    fun aTapRunsItsScriptAndALongPressOpensItsMenu() {
        show(pin("cricket"))
        compose.onNodeWithTag("pinned-cricket").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("cricket"), taps)
        compose.onNodeWithTag("pinned-cricket").performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("cricket"), presses)
    }

    /** One line of the small text: the pinned row at the test's font size. */
    private fun row() =
        with(compose.density) { maxOf(Term.small.lineHeight.toDp(), (Term.fontSize + 4).dp) }

    /**
     * The line is short (4 dp, the text row, the gaps and the 2 dp bar: 35 dp at font size 14), and
     * all of it takes the tap: the space above the text and the bar under it too.
     */
    @Test
    fun theWholeShortLineTakesTheTap() {
        show(pin("cricket", progress = 0.5f))
        compose.onNodeWithTag("pinned-header")
            .assertHeightIsEqualTo(PINNED_TOP + row() + Keys.HEADER_PINNED_BAR_ABOVE.default.dp + 2.dp + Keys.HEADER_PINNED_BAR_BELOW.default.dp)
        compose.onNodeWithTag("pinned-header").performTouchInput { click(Offset(width * 0.3f, 1f)) }
        compose.onNodeWithTag("pinned-header")
            .performTouchInput { click(Offset(width * 0.3f, height - 1f)) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("cricket", "cricket"), taps)
    }

    /**
     * header.pinned-bar-above and -below set the space over and under the bar, and the bar stays
     * at the item's bottom; a change shows at once.
     */
    @Test
    fun theBarsGapsComeFromConfig() {
        show(pin("cricket", progress = 0.5f))
        config.set(Keys.HEADER_PINNED_BAR_ABOVE, "10")
        config.set(Keys.HEADER_PINNED_BAR_BELOW, "6")
        version++
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("pinned-header")
            .assertHeightIsEqualTo(PINNED_TOP + row() + 10.dp + 2.dp + 6.dp)
        compose.onNodeWithTag("pinned-cricket").assertHeightIsEqualTo(row() + 10.dp + 2.dp)
        val half = filled("cricket")
        assertTrue("$half filled", half in 0.45f..0.55f)
    }

    /** How much of the item's width its bar's filled part takes, 0 to 1, read from its pixels. */
    private fun filled(name: String): Float {
        val pixels = compose.onNodeWithTag("pinned-$name").captureToImage().toPixelMap()
        val row = pixels.height - 1
        return (0 until pixels.width).count { pixels[it, row] == Term.prompt }
            .toFloat() / pixels.width
    }

    @Test
    fun theBarShowsOnlyWithAProgress() {
        show(pin("cricket", progress = 0.5f))
        val half = filled("cricket")
        assertTrue("$half filled", half in 0.45f..0.55f)
        pins = listOf(pin("cricket"))
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0f, filled("cricket"))
    }

    /** Items that ask to run again are asked for each second; none ask, nothing runs. */
    @Test
    fun aRefreshIsAskedForOnlyWhenAnItemWantsOne() {
        show(pin("still"))
        advance(3_500)
        assertEquals(0, refreshes)
        pins = listOf(pin("still"), pin("cricket", refresh = 10))
        compose.mainClock.advanceTimeByFrame()
        advance(3_500)
        assertTrue("$refreshes asks", refreshes in 3..5)
    }

    /** Home knows whether the line has anything: a pinned line, or a track while the header shows it. */
    @Test
    fun homeKnowsWhetherTheLineHasAnything() {
        var has: Boolean? = null
        compose.setContent { has = rememberHasPinned(np, pins).value }
        compose.waitForIdle()
        assertEquals(false, has)
        np = track()
        compose.waitForIdle()
        assertEquals(true, has)
        // Paused for longer than the header shows a track.
        val before = System.currentTimeMillis() - NowPlaying.HIDE_AFTER_MS - 60_000
        np = track().copy(state = PlaybackState.STATE_PAUSED, idleSince = before)
        compose.waitForIdle()
        assertEquals(false, has)
        pins = listOf(pin("cricket"))
        compose.waitForIdle()
        assertEquals(true, has)
    }
}
