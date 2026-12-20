// LAST_UPDATED: [2026-12-20 Sun 17:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.settings.LAB_CATEGORY
import com.mtwabpin.kolahal.ui.settings.SettingsOverHome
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
 * Lab's Apps page ([AppsPage]) by itself: bottom-up, letter headings in the list over their apps, none in the plain
 * grid, the A–Z strip low on the page, a search that keeps
 * the names that match, and a long-press that opens an app's menu. And its switch and layout on Settings' Lab page.
 * Where it sits on home is [AppsPagePagerTest]'s.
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
    private fun appNamed(label: String) = hasText(label) and hasAnyAncestor(hasTestTag("apps-list"))

    /** The Apps page in [layout] on a phone-sized box, once the apps are read. */
    private fun page(layout: String = "list"): TerminalViewModel {
        config.set(Keys.LAB_APPS_LAYOUT, layout)
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme { Box(Modifier.size(360.dp, 700.dp)) { AppsPage(vm, shown = true) } }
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

    /** The nodes [matcher] finds, each with its test tag and its top on screen, from the top of the page down. */
    private fun fromTop(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes()
        .map { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }.orEmpty() to it.boundsInRoot.top }
        .sortedBy { it.second }

    /**
     * Bottom-up: the letters shown go down the page from later to earlier ones, the first letter's heading is the
     * lowest, and its apps are under it, by the search field.
     */
    @Test
    fun theListRunsBottomUpWithHeadingsOverTheirApps() {
        val vm = page("list")
        compose.waitForNode(tagged("apps-heading-letter "))
        val headings = fromTop(tagged("apps-heading-letter ")).map { it.first.removePrefix("apps-heading-letter ").single() to it.second }
        val places = headings.map { SelectorMath.LETTERS.indexOf(it.first) }
        assertEquals("the letters from the top: ${headings.map { it.first }}", places.sortedDescending(), places)
        // The page opens at the bottom: the first letter there is.
        val first = vm.apps.value.filter { !it.hidden && it.profile.kind !in AppsPageMath.OWN_SECTIONS }
            .map { SelectorMath.letterOf(it.label) }.minBy { SelectorMath.LETTERS.indexOf(it) }
        assertEquals(first, headings.last().first)
        // Something of its own is under the lowest heading: its apps, not another heading.
        val lowestApp = fromTop(tagged("apps-app ")).last().second
        assertTrue("no app under the lowest heading", lowestApp > headings.last().second)
    }

    /** The strip is in the lower part of the page, its first letter at the bottom and its last at the top. */
    @Test
    fun theStripIsLowAndRunsUpward() {
        page("list")
        val page = compose.onNodeWithTag("apps-page").fetchSemanticsNode().boundsInRoot
        val strip = compose.onNodeWithTag("apps-strip").fetchSemanticsNode().boundsInRoot
        assertTrue("the strip starts at ${strip.top} on a page from ${page.top} to ${page.bottom}", strip.top > page.top + page.height * 0.3f)
        val letters = fromTop(tagged("apps-strip-letter "))
        assertTrue(letters.size > 1)
        // From the top down, the letters go from later to earlier.
        val places = letters.map { SelectorMath.LETTERS.indexOf(it.first.removePrefix("apps-strip-letter ").single()) }
        assertEquals(places.sortedDescending(), places)
    }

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
        compose.onNodeWithTag("apps-search").performTextInput("zzqxw")
        compose.waitForText("No apps match")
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

    /** Settings' Lab page has the Apps page's switch, and its layout under it only while the page is on. */
    @Test
    fun theLabPageHasTheSwitchAndTheLayout() {
        config.set(Keys.LAB_ON, "on")
        val vm = vms.terminal(app)
        compose.runOnUiThread { vm.settingsCategory.value = LAB_CATEGORY }
        compose.setContent {
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { SettingsOverHome(vm) }
            }
        }
        compose.waitForText("Apps page")
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasText("Apps page layout")).fetchSemanticsNodes().isEmpty())
        compose.runOnUiThread { config.set(Keys.LAB_APPS_PAGE, "on") }
        compose.waitForText("Apps page layout")
        compose.waitForText("Grid by letter")
        compose.waitForText("List")
    }
}
