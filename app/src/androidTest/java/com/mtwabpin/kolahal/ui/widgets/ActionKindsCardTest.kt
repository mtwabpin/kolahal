// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The kinds that act at once: a choice, a counter, and a countdown that counts up. The test moves the
 * clock, as a counter waits a moment after the last tap. Sizes as on a phone 411 dp wide: 2×1 is 196
 * by 94, 4×1 403 by 94, 2×2 196 by 196.
 */
@RunWith(AndroidJUnit4::class)
class ActionKindsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var spec by mutableStateOf<WidgetSpec?>(null)
    private var stamp by mutableLongStateOf(1L)

    /** What the card asked the script to run with. */
    private val runs = mutableListOf<String?>()

    /** Taps on the card itself. */
    private var cardTaps = 0

    private fun show(first: WidgetSpec, width: Dp = 196.dp, height: Dp = 94.dp) {
        spec = first
        compose.mainClock.autoAdvance = false
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    // In view, as on the widgets page: a clock ticks only then.
                    CompositionLocalProvider(LocalWidgetsShown provides true) {
                        Box(Modifier.width(width)) {
                            spec?.let {
                                WidgetCard(
                                    title = "Card",
                                    height = height,
                                    spec = it,
                                    note = null,
                                    description = "card",
                                    onClick = { cardTaps++ },
                                    onTap = { tap -> runs += tap.args },
                                    stamp = stamp,
                                )
                            }
                        }
                    }
                }
            }
        }
        advance(500)
    }

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    /** The script's run ends, and the card gets [next]. */
    private fun runEnds(next: WidgetSpec) {
        compose.runOnUiThread {
            spec = next
            stamp++
        }
        advance(500)
    }

    private fun texts(): List<String> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun shows(text: String) = assertTrue("$text in ${texts()}", text in texts())

    // ---- choice ------------------------------------------------------------------------------

    private fun modes(selected: Int?) = WidgetSpec.Choice(
        WidgetBase(title = "Heating"),
        listOf("Off", "Eco", "Home").map { WidgetSpec.Option(it, WidgetTap(args = "mode ${it.lowercase()}")) },
        selected,
    )

    private fun option(label: String) = compose.onNode(
        hasContentDescription(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton),
    )

    private fun chosen(label: String) = listOf("Off", "Eco", "Home").forEach {
        if (it == label) option(it).assertIsSelected() else option(it).assertIsNotSelected()
    }

    /** A tap fills the option at once. The run ends with the new one, or with the old one, which is back then. */
    @Test
    fun aChoiceFillsAtOnceAndFollowsTheScript() {
        show(modes(3), width = 403.dp)
        chosen("Home")
        option("Eco").performClick()
        advance(100)
        chosen("Eco")
        assertEquals(listOf<String?>("mode eco"), runs)
        // A tap on the chosen one starts nothing, and none of these is a tap on the card.
        option("Eco").performClick()
        advance(100)
        assertEquals(1, runs.size)
        assertEquals(0, cardTaps)
        runEnds(modes(2))
        chosen("Eco")

        option("Off").performClick()
        advance(100)
        chosen("Off")
        // The change didn't work: the script reports the option it had.
        runEnds(modes(2))
        chosen("Eco")
        assertEquals(listOf<String?>("mode eco", "mode off"), runs)
    }

    /** With no answer in 10 seconds the script's own option is back. */
    @Test
    fun aChoiceWithoutAnAnswerGoesBack() {
        show(modes(1), width = 403.dp)
        option("Home").performClick()
        advance(100)
        chosen("Home")
        advance(WidgetWords.WORKING_MS)
        chosen("Off")
    }

    // ---- counter -----------------------------------------------------------------------------

    private fun water(value: Double, tap: WidgetTap? = WidgetTap(args = "set")) = WidgetSpec.Counter(
        WidgetBase(title = "Water", tap = tap), value, min = 0.0, max = 8.0, goal = 8.0, unit = "glasses",
    )

    private fun button(name: String) = compose.onNode(hasContentDescription(name))

    /** Quick taps add up on the card, and the script runs once, with the final number after its words. */
    @Test
    fun quickTapsGiveOneRunWithTheFinalNumber() {
        show(water(5.0))
        shows("5")
        shows("of 8 glasses")
        repeat(3) {
            button(MORE).performClick()
            advance(100)
        }
        button(LESS).performClick()
        advance(100)
        shows("7")
        assertEquals(emptyList<String?>(), runs)
        advance(SETTLE_MS)
        assertEquals(listOf<String?>("set 7"), runs)
        // It keeps the number while the script runs, and then has the script's.
        advance(2_000)
        shows("7")
        runEnds(water(6.0))
        shows("6")
        assertEquals(1, runs.size)
        assertEquals(0, cardTaps)
    }

    /** A card that goes away before the wait is over still sends the number. */
    @Test
    fun aCardThatGoesAwaySendsItsNumber() {
        show(water(5.0))
        button(MORE).performClick()
        advance(100)
        compose.runOnUiThread { spec = null }
        advance(100)
        assertEquals(listOf<String?>("set 6"), runs)
    }

    /** The number stops at min and at max: that button is off, and a tap there runs nothing. */
    @Test
    fun theNumberStopsAtItsLimits() {
        show(water(7.0), height = 196.dp)
        repeat(3) {
            button(MORE).performClick()
            advance(100)
        }
        shows("8")
        button(MORE).assertIsNotEnabled()
        button(LESS).assertIsEnabled()
        advance(SETTLE_MS)
        assertEquals(listOf<String?>("set 8"), runs)
        runEnds(water(0.0))
        button(LESS).assertIsNotEnabled()
        button(MORE).assertIsEnabled()
        button(LESS).performClick()
        advance(SETTLE_MS * 2)
        shows("0")
        assertEquals(1, runs.size)
        assertEquals(0, cardTaps)
    }

    /** Without a tap the card has the number alone. */
    @Test
    fun aCounterWithoutATapOnlyShows() {
        show(water(5.0, tap = null), height = 196.dp)
        shows("5")
        compose.onAllNodes(hasContentDescription(MORE)).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription(LESS)).assertCountEquals(0)
    }

    // ---- counting up -------------------------------------------------------------------------

    private fun since(secondsAgo: Long, style: String) = WidgetSpec.Countdown(
        WidgetBase(title = "Client work"), to = System.currentTimeMillis() / 1000 - secondsAgo, label = "Since lunch", style = style, up = true,
    )

    /** The clock shown, in seconds. */
    private fun clock(): Long {
        val time = Regex("""(\d+):(\d\d):(\d\d)""")
        val (h, m, s) = texts().firstNotNullOf { time.matchEntire(it) }.destructured
        return h.toLong() * 3600 + m.toLong() * 60 + s.toLong()
    }

    /** With style clock the time goes on by the second, with no run. */
    @Test
    fun aClockCountsUpByTheSecond() {
        show(since(5_047, "clock"), width = 403.dp)
        shows("Since lunch")
        val first = clock()
        assertTrue("$first", first in 5_047..5_107)
        // The card reads the phone's clock at each tick of the test's.
        Thread.sleep(1_100)
        advance(1_100)
        assertTrue("$first, then ${clock()}", clock() > first)
        assertEquals(emptyList<String?>(), runs)
    }

    /** With style days it is the whole days that passed, one alone as "day". */
    @Test
    fun daysCountUp() {
        show(since(12 * 86_400L + 60, "days"), height = 196.dp)
        shows("12")
        shows("days")
        shows("Since lunch")
        runEnds(since(86_400L + 60, "days"))
        shows("1")
        shows("day")
    }
}
