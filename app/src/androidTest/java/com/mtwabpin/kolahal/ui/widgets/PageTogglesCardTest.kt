// LAST_UPDATED: [2026-12-23 Wed 16:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A card of switches on a plugin's page ([LocalOnPage]), 328 dp wide: a row of 72 dp over the whole card for each. */
@RunWith(AndroidJUnit4::class)
class PageTogglesCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun daily(on: Boolean) = WidgetSpec.Toggle("Change wallpaper daily", on, WidgetTap(args = "daily"), icon = "wallpaper")

    private var spec by mutableStateOf(WidgetSpec.Toggles(WidgetBase(), listOf(daily(false))))
    private var stamp by mutableStateOf(0L)
    private var page by mutableStateOf(PageKey(0, "Argon"))
    private val taps = mutableListOf<String?>()

    @Before
    fun setUp() {
        compose.setContent {
            GuiTheme {
                CompositionLocalProvider(LocalOnPage provides true, LocalPageKey provides page) {
                    Box(Modifier.width(328.dp)) {
                        WidgetCard(
                            title = "Argon",
                            height = pageTogglesDp(spec, 328).dp,
                            spec = spec,
                            note = null,
                            description = pageTogglesWords(spec.base.title, spec),
                            onTap = { taps += it.args },
                            stamp = stamp,
                        )
                    }
                }
            }
        }
    }

    private fun row(i: Int) = compose.onNodeWithTag(PAGE_TOGGLE_TAG + i)

    /** The row fills the card, is spoken as a switch with its state, and a tap near any edge, on the words or on the switch works. */
    @Test
    fun oneSwitchIsTheWholeCard() {
        val card = compose.onNodeWithTag("widget-card", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(72f, card.height.value, 1f)
        assertEquals(card, row(0).getUnclippedBoundsInRoot())
        row(0).assert(hasText("Change wallpaper daily"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOff()
        // Not in the card's rounded corners: they are outside of it.
        val spots = listOf(0.5f to 0.04f, 0.5f to 0.96f, 0.01f to 0.5f, 0.99f to 0.5f, 0.3f to 0.5f, 0.9f to 0.5f)
        val missed = spots.filterIndexed { i, (x, y) ->
            // Each as after a run that changed nothing, and past the time in which a second tap doesn't count.
            Thread.sleep(2_100)
            stamp = 100L + i
            compose.waitForIdle()
            taps.clear()
            row(0).performTouchInput { click(Offset(width * x, height * y)) }
            compose.runOnIdle { taps != listOf<String?>("daily") }
        }
        assertEquals("taps that did nothing", emptyList<Pair<Float, Float>>(), missed)
    }

    /** Looks at the next [count] frames: the switch is [on] in each, and says nothing of a run. */
    private fun frames(count: Int, on: Boolean) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        if (on) row(0).assertIsOn() else row(0).assertIsOff()
        row(0).assertIsEnabled().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    /** The switch moves in the first frame after the tap and stays while the run is on and as it ends; a second tap does nothing. */
    @Test
    fun aSwitchMovesWithTheTap() {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row(0).performClick()
        frames(30, on = true)
        row(0).performClick()
        frames(5, on = true)
        assertEquals(listOf<String?>("daily"), taps)
        compose.runOnUiThread {
            spec = WidgetSpec.Toggles(WidgetBase(), listOf(daily(true)))
            stamp = 1
        }
        frames(30, on = true)
    }

    /** After a run that reports the old state, or none, the switch goes back; and so it does with no answer. */
    @Test
    fun aSwitchGoesBackAfterARunThatFailed() {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row(0).performClick()
        frames(5, on = true)
        compose.runOnUiThread { stamp = 1 }
        frames(5, on = false)

        Thread.sleep(2_100)
        row(0).performClick()
        frames(5, on = true)
        compose.mainClock.advanceTimeBy(WidgetWords.WORKING_MS)
        frames(5, on = false)
    }

    /** A link, a form and a page over this one start no run that this page waits for: the switch stays as it is. */
    @Test
    fun aTapWithoutARunMovesNothing() {
        val taps = listOf(
            WidgetTap(url = "https://example.com"), WidgetTap(args = "a", toPage = true), WidgetTap(args = "b", form = WidgetForm()),
        )
        for (tap in taps) {
            compose.runOnIdle { spec = WidgetSpec.Toggles(WidgetBase(), listOf(daily(false).copy(tap = tap))) }
            compose.waitForIdle()
            row(0).performClick()
            compose.waitForIdle()
            row(0).assertIsOff()
        }
    }

    /** Several switches are a row each, touching; a value is a row's second line, and the card's name is over them. */
    @Test
    fun severalSwitchesAreRows() {
        spec = WidgetSpec.Toggles(
            WidgetBase(title = "Home"),
            listOf(daily(true), WidgetSpec.Toggle("Heating", false, WidgetTap(args = "heat"), value = "21°")),
        )
        compose.waitForIdle()
        val first = row(0).getUnclippedBoundsInRoot()
        val second = row(1).getUnclippedBoundsInRoot()
        assertEquals(328f, first.width.value, 1f)
        assertEquals(72f, second.height.value, 1f)
        assertEquals(first.bottom.value, second.top.value, 1f)
        row(1).assert(hasText("21°")).assertIsOff()
        assertEquals(true, compose.onNodeWithText("Home", useUnmergedTree = true).getUnclippedBoundsInRoot().bottom <= first.top + 1.dp)
    }

    private fun two(first: Boolean, second: Boolean) =
        WidgetSpec.Toggles(WidgetBase(), listOf(daily(first), WidgetSpec.Toggle("Heating", second, WidgetTap(args = "heat"))))

    /** Two switches tapped one after the other stay where they went until no run is on, and each goes back 10 seconds after its own tap. */
    @Test
    fun twoSwitchesMoveWithTheirTaps() {
        spec = two(first = false, second = false)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row(0).performClick()
        compose.mainClock.advanceTimeBy(3_000)
        row(1).performClick()
        repeat(10) {
            compose.mainClock.advanceTimeByFrame()
            row(0).assertIsOn()
            row(1).assertIsOn()
        }
        // The first one's run ended, the second one's is on.
        compose.runOnUiThread { spec = two(first = true, second = false) }
        compose.mainClock.advanceTimeByFrame()
        row(0).assertIsOn()
        row(1).assertIsOn()
        assertEquals(listOf<String?>("daily", "heat"), taps)

        compose.runOnUiThread { spec = two(first = false, second = false) }
        compose.mainClock.advanceTimeBy(WidgetWords.WORKING_MS - 3_000)
        row(0).assertIsOff()
        row(1).assertIsOn()
        compose.mainClock.advanceTimeBy(3_000)
        row(1).assertIsOff()
    }

    /**
     * Next's page comes while a switch's run is on: its switch in the same place, with the same label and args,
     * shows what its page says, and takes a tap. The same page changed by another run keeps the switch where it went.
     */
    @Test
    fun aTappedSwitchIsNotTheNextPages() {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row(0).performClick()
        compose.runOnUiThread { spec = WidgetSpec.Toggles(WidgetBase(footer = "Updated"), listOf(daily(false).copy(tap = WidgetTap(args = "daily on")))) }
        frames(5, on = true)
        compose.runOnUiThread {
            spec = WidgetSpec.Toggles(WidgetBase(), listOf(daily(false)))
            page = PageKey(1, "Argon")
        }
        frames(5, on = false)
        row(0).performClick()
        frames(5, on = true)
        assertEquals(listOf<String?>("daily", "daily"), taps)
    }
}
