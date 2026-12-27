// LAST_UPDATED: [2026-12-27 Sun 15:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Apps page ([AppsPage]) by itself: from the top, letter headings over their apps (none in the plain grid), room
 * to pull the top into reach, the A–Z strip low on the page bringing a letter to the middle, its letter bubble beside
 * it right to left too, a search that keeps the names that match with the best lowest, and a long-press that opens an
 * app's menu. Where it sits on home is [AppsPagePagerTest]'s.
 */
@RunWith(AndroidJUnit4::class)
class AppsPageTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    /** A node whose test tag starts with [prefix]. */
    private fun tagged(prefix: String) = SemanticsMatcher("a tag starting with $prefix") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }

    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

    /** An app's row or place on the page named [label]: not the search field, which may hold the same words. */
    private fun appNamed(label: String) = hasText(label) and hasAnyAncestor(hasTestTag("apps-list") or hasTestTag("apps-results"))

    /** The Apps page in [layout] on a phone-sized box, once the apps are read; in [direction], the phone's by default. */
    private fun page(layout: String = "list", direction: LayoutDirection? = null): TerminalViewModel {
        config.set(Keys.APPS_LAYOUT, layout)
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp)) {
                    if (direction == null) AppsPage(vm, shown = true)
                    else CompositionLocalProvider(LocalLayoutDirection provides direction) { AppsPage(vm, shown = true) }
                }
            }
        }
        compose.waitFor("no apps were read", 10_000) { vm.apps.value.isNotEmpty() }
        compose.waitForNode(tagged("apps-app "), ms = 10_000)
        return vm
    }

    @Test
    fun theListHasLetterHeadings() {
        page("list")
        compose.waitForNode(tagged("apps-heading-letter "))
        compose.onNodeWithTag("apps-strip").assertExists()
    }

    @Test
    fun theGridByLetterHasLetterHeadings() {
        page("grid-letters")
        compose.waitForNode(tagged("apps-heading-letter "))
    }

    @Test
    fun thePlainGridHasNoLetterHeadings() {
        page("grid")
        compose.waitForIdle()
        assertTrue(count(tagged("apps-heading-letter ")) == 0)
    }

    /**
     * The nodes [matcher] finds that show, each with its test tag and its top on screen, from the top of the page down.
     * The list keeps a row or two past its end, whose bounds are empty and at 0: they would come first.
     */
    private fun fromTop(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes()
        .filter { !it.boundsInRoot.isEmpty }
        .map { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }.orEmpty() to it.boundsInRoot.top }
        .sortedBy { it.second }

    /** A letter's heading on the page, by its letter, and where its top is on screen. */
    private fun headings() = fromTop(tagged("apps-heading-letter "))
        .map { it.first.removePrefix("apps-heading-letter ").single() to it.second }

    /** The first letter of the apps the page lists, as the app selector sorts them: the page's first heading. */
    private fun firstLetter(vm: TerminalViewModel) = vm.apps.value
        .filter { !it.hidden && it.profile.kind !in AppsPageMath.OWN_SECTIONS }
        .map { SelectorMath.letterOf(it.label) }.minBy { SelectorMath.LETTERS.indexOf(it) }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /**
     * From the top: the letters shown go down the page from earlier to later ones (A's row above Z's), the page opens
     * with the first letter's heading at its top, and each heading is over its apps.
     */
    @Test
    fun theListRunsFromTheTopWithHeadingsOverTheirApps() {
        val vm = page("list")
        compose.waitForNode(tagged("apps-heading-letter "))
        val headings = headings()
        val places = headings.map { SelectorMath.LETTERS.indexOf(it.first) }
        assertEquals("the letters from the top: ${headings.map { it.first }}", places.sorted(), places)
        // It opens past the room above it: the first heading is the top one, at the top of the list.
        assertEquals(firstLetter(vm), headings.first().first)
        val list = bounds("apps-list")
        assertTrue("the first heading is at ${headings.first().second} in a list from ${list.top}", headings.first().second < list.top + list.height * 0.15f)
        // An app comes under the first heading, before the next one.
        val firstApp = fromTop(tagged("apps-app ")).first().second
        assertTrue("no app under the first heading", firstApp > headings.first().second)
        if (headings.size > 1) assertTrue(firstApp < headings[1].second)
    }

    /** The page can be pulled down past its top until its first rows are in the lower half of the list. */
    @Test
    fun theTopCanBePulledDownIntoReach() {
        page("list")
        compose.waitForNode(tagged("apps-heading-letter "))
        val list = bounds("apps-list")
        compose.onNodeWithTag("apps-list").performTouchInput {
            swipeDown(startY = height * 0.1f, endY = height * 0.95f, durationMillis = 600)
        }
        compose.waitForIdle()
        val first = headings().first().second
        assertTrue("the first heading only came to $first in a list from ${list.top} to ${list.bottom}", first > list.top + list.height * 0.4f)
        // What shows above it is the room, which stays where the finger leaves it.
        compose.onNodeWithTag("apps-room").assertExists()
    }

    /**
     * The strip is in the lower part of the page, its first letter at the top and its last at the bottom; a tap on its
     * first letter glides that letter's heading to about the middle of the list (the room above it allows that).
     */
    @Test
    fun theStripIsLowRunsDownAndBringsALetterToTheMiddle() {
        val vm = page("list")
        val page = bounds("apps-page")
        val strip = bounds("apps-strip")
        assertTrue("the strip starts at ${strip.top} on a page from ${page.top} to ${page.bottom}", strip.top > page.top + page.height * 0.3f)
        val letters = fromTop(tagged("apps-strip-letter "))
        assertTrue(letters.size > 1)
        val places = letters.map { SelectorMath.LETTERS.indexOf(it.first.removePrefix("apps-strip-letter ").single()) }
        assertEquals(places.sorted(), places)
        // A tap on the first letter, in the strip's own place.
        val first = firstLetter(vm)
        val letter = compose.onNodeWithTag("apps-strip-letter $first").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("apps-strip").performTouchInput {
            down(Offset(width / 2f, letter.center.y - strip.top))
            up()
        }
        compose.waitForIdle()
        val list = bounds("apps-list")
        val heading = headings().first { it.first == first }.second
        val middle = list.top + list.height / 2
        assertTrue("the heading is at $heading, the middle at $middle", kotlin.math.abs(heading - middle) < list.height * 0.15f)
    }

    /** A screen reader stops on the strip, which says what it does, and not on each of its letters. */
    @Test
    fun theStripIsOneStopForAScreenReader() {
        page("list")
        compose.onNodeWithTag("apps-strip").assert(hasContentDescription("A to Z: slide to a letter"))
        val letters = compose.onAllNodes(tagged("apps-strip-letter "), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(letters.isNotEmpty())
        assertTrue(letters.all { SemanticsProperties.HideFromAccessibility in it.config })
    }

    /** Right to left, with the strip on the [side] edge: a press on it shows the letter bubble beside it, not across the page. */
    private fun bubbleBesideTheStrip(side: String) {
        config.set(Keys.SELECTOR_SIDE, side)
        page("list", LayoutDirection.Rtl)
        val page = bounds("apps-page")
        val strip = bounds("apps-strip")
        assertTrue("the strip is at ${strip.left} on the $side", (strip.center.x > page.center.x) == (side == "right"))
        compose.onNodeWithTag("apps-strip").performTouchInput { down(center) }
        compose.waitForNode(hasTestTag("apps-letter-bubble"))
        val bubble = bounds("apps-letter-bubble")
        compose.onNodeWithTag("apps-strip").performTouchInput { up() }
        assertTrue("the bubble is at ${bubble.left}, the strip at ${strip.left}", (bubble.center.x > page.center.x) == (side == "right"))
    }

    @Test
    fun rightToLeftTheBubbleIsBesideARightStrip() = bubbleBesideTheStrip("right")

    @Test
    fun rightToLeftTheBubbleIsBesideALeftStrip() = bubbleBesideTheStrip("left")

    /** A search's best match is the lowest of them, right above the field. */
    @Test
    fun theBestMatchIsAtTheBottom() {
        page("list")
        compose.onNodeWithTag("apps-search").performTextInput("Settings")
        compose.waitForNode(appNamed("Settings"))
        compose.waitForIdle()
        val best = compose.onNode(appNamed("Settings")).fetchSemanticsNode().boundsInRoot.top
        assertEquals(best, fromTop(tagged("apps-app ")).last().second, 0.5f)
        val field = compose.onNodeWithTag("apps-search").fetchSemanticsNode().boundsInRoot.top
        assertTrue(best < field)
    }

    /** Settings is on every phone: a search for it keeps it, and fewer apps than before. */
    @Test
    fun theSearchKeepsTheNamesThatMatch() {
        page("list")
        val before = count(tagged("apps-app "))
        compose.onNodeWithTag("apps-search").performTextInput("Settings")
        compose.waitForNode(appNamed("Settings"))
        compose.waitFor("the search kept every app") { count(tagged("apps-app ")) < before || before == 1 }
        // Matches have no letters, and no strip.
        assertTrue(count(tagged("apps-heading-letter ")) == 0)
        assertTrue(count(hasTestTag("apps-strip")) == 0)
        compose.onNodeWithTag("apps-search").performTextReplacement("zzqxw")
        compose.waitForText("No app matches “zzqxw”", substring = true)
    }

    /** A long-press on an app opens the menu an app has everywhere, with App info. */
    @Test
    fun aLongPressOpensTheAppsMenu() {
        page("list")
        compose.onNodeWithTag("apps-search").performTextInput("Settings")
        compose.waitForNode(appNamed("Settings"))
        compose.onNode(appNamed("Settings")).performTouchInput { longClick() }
        compose.waitForNode(hasText("App info") or hasContentDescription("App info"), ms = 10_000)
    }

    /** The same in the grid: the long-press is on the app's place. */
    @Test
    fun aLongPressInTheGridOpensTheAppsMenu() {
        page("grid")
        compose.onNodeWithTag("apps-search").performTextInput("Settings")
        compose.waitForNode(appNamed("Settings"))
        compose.onNode(appNamed("Settings")).performTouchInput { longClick() }
        compose.waitForNode(hasText("App info") or hasContentDescription("App info"), ms = 10_000)
    }
}
