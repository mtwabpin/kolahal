// LAST_UPDATED: [2026-12-24 Thu 21:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.keyboardUp
import com.mtwabpin.kolahal.searchList
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.ProviderEntry
import com.mtwabpin.kolahal.widgets.TestWidgets
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings → Widgets → Add widget: each app's widgets with their names and sizes, a search, and a tap to pick one. */
@RunWith(AndroidJUnit4::class)
class WidgetPickerScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val t = TestWidgets()
    private val pm = app.packageManager
    private var picked: ProviderEntry? = null

    @After
    fun tearDown() {
        config.reset(Keys.WIDGETS_SHOW)
        t.close()
    }

    /** The picker, opened from the Widgets screen as Add widget does. */
    private fun show(): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.WIDGETS)
            vm.openScreen(Screen.WIDGET_PICKER)
        }
        compose.setContent { WidgetPickerScreen(vm) { picked = it } }
        return vm
    }

    private fun appName(p: ProviderEntry) =
        pm.getApplicationLabel(pm.getApplicationInfo(p.packageName, 0)).toString()

    /** [p]'s card: its name and its size in cells, a tap to pick it. */
    private fun card(p: ProviderEntry): SemanticsMatcher =
        hasText(t.label(p)) and hasText(t.host.sizeLabel(p.info)) and hasClickAction()

    /** Scrolls the list to [matcher] once the widgets are loaded. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
            }.isSuccess
        }
    }

    /** Every clock widget is listed under the clock app, by name, with its size. */
    @Test
    fun eachWidgetShowsItsNameAndSize() {
        val clocks = t.clocks()
        show()
        compose.onNodeWithText("Added to the widgets page").assertExists()
        scrollTo(hasText(appName(clocks.first())))
        clocks.forEach { p ->
            scrollTo(card(p))
            assertTrue(
                "no card for ${p.flat}",
                compose.onAllNodes(card(p)).fetchSemanticsNodes().isNotEmpty()
            )
        }
    }

    /** Searching a widget's name leaves it and its app; the app's other widgets go. */
    @Test
    fun searchingAWidgetsNameShowsOnlyIt() {
        val clocks = t.clocks()
        assumeTrue("only one clock widget", clocks.size > 1)
        val mine = t.host.providers().filter { it.user == clocks.first().user }
        val apps = mine.map { appName(it).lowercase() }.toSet()
        // A name no other widget's or app's name holds.
        val p = clocks.firstOrNull { c ->
            val q = t.label(c).lowercase()
            mine.count { q in t.label(it).lowercase() } == 1 && apps.none { q in it }
        }
        assumeTrue("every clock widget's name is part of another's", p != null)
        show()
        scrollTo(card(clocks.first()))
        compose.searchList(t.label(p!!))
        scrollTo(card(p))
        compose.onAllNodesWithText(appName(p)).onFirst().assertExists()
        (clocks - p).forEach { compose.onAllNodes(card(it)).assertCountEquals(0) }
    }

    /**
     * Searching the app's name shows all of its widgets, those whose own name doesn't hold it too
     * (a clock app's Stopwatch): one at least, or the test can't tell, and shows as skipped.
     */
    @Test
    fun searchingAnAppsNameShowsAllItsWidgets() {
        val clocks = t.clocks()
        val name = appName(clocks.first())
        val onlyByApp = clocks.filter { name.lowercase() !in t.label(it).lowercase() }
        assumeTrue("every clock widget's name holds \"$name\"", onlyByApp.isNotEmpty())
        show()
        scrollTo(card(clocks.first()))
        compose.searchList(name)
        onlyByApp.forEach { p -> scrollTo(card(p)) }
        clocks.forEach { p -> scrollTo(card(p)) }
    }

    /** The search finds words in any order, a widget's own name with its app's: "<widget> <app>". */
    @Test
    fun searchingFindsWordsInAnyOrder() {
        val p = t.clocks().first()
        show()
        scrollTo(card(p))
        compose.searchList("${t.label(p)} ${appName(p)}")
        scrollTo(card(p))
        compose.searchList("${appName(p)}   ${t.label(p).uppercase()}")
        scrollTo(card(p))
    }

    /** A search that finds nothing says so. */
    @Test
    fun aSearchWithNoMatchSaysSo() {
        val clock = t.clocks().first()
        show()
        scrollTo(card(clock))
        compose.searchList("zzqx kolahal")
        compose.onNodeWithText("No widget matches “zzqx kolahal”").assertExists()
        compose.onAllNodes(card(clock)).assertCountEquals(0)
    }

    /** A tap on a card picks that widget. */
    @Test
    fun aTapPicksTheWidget() {
        val clock = t.clocks().last()
        show()
        scrollTo(card(clock))
        compose.onAllNodes(card(clock)).onFirst().performClick()
        compose.runOnIdle { assertEquals(clock.flat, picked?.flat) }
    }

    /**
     * Each built-in widget shows its preview, drawn with sample data, when Kolahal has the
     * permission its card needs ([BuiltinNeeds]); without it, the row is plain. The card inside is
     * hidden from screen readers: in the tree they read (the merged one) no `widget:builtin:<id>`
     * tag is in the picker. Compose keeps the cleared card in the unmerged tree, so a test looking
     * there while the picker is open would find it.
     */
    @Test
    fun eachBuiltinWidgetShowsAPreview() {
        val granted = BuiltinNeeds.granted(app)
        show()
        pickerBuiltinRows.forEach { b ->
            compose.waitUntil(10_000) {
                runCatching {
                    compose.onNode(hasScrollToKeyAction()).performScrollToKey("s:${b.source}")
                }.isSuccess
            }
            val preview = compose.onAllNodes(hasTestTag(builtinPreviewTag(b.id)), useUnmergedTree = true)
            preview.assertCountEquals(if (BuiltinNeeds.previewed(b.id, granted)) 1 else 0)
            compose.onAllNodes(hasTestTag("widget:${b.source}")).assertCountEquals(0)
        }
    }

    /** With the calendar permission, Agenda shows its preview. */
    @Test
    fun agendaShowsAPreviewWithTheCalendarPermission() {
        // As the app asks for it. Not taken back after: Android stops an app whose permission is revoked.
        val grant = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.READ_CALENDAR")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(grant).use { it.readBytes() }
        compose.waitUntil(5_000) { BuiltinNeed.CALENDAR in BuiltinNeeds.granted(app) }
        show()
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToKeyAction())
                    .performScrollToKey("s:${WidgetSource.builtin(WidgetSource.AGENDA)}")
            }.isSuccess
        }
        compose.onNode(
            hasTestTag(builtinPreviewTag(WidgetSource.AGENDA)),
            useUnmergedTree = true
        ).assertExists()
    }

    /** A tap on a built-in widget's preview places it, as a tap on its title does. */
    @Test
    fun aTapOnAPreviewPlacesTheWidget() {
        val b = pickerBuiltinRows.first()
        // One a stopped run left on the page goes first.
        t.host.widgets.value.firstOrNull { it.source == b.source }?.let { t.host.remove(it.key) }
        val vm = show()
        compose.onNode(hasTestTag(builtinPreviewTag(b.id)), useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { t.host.widgets.value.any { it.source == b.source } }
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
    }

    /**
     * A tap on one of the Shortcuts preview's buttons places the widget, as a tap beside them does.
     * The preview's buttons are drawn off, and an off button still takes the press, so the preview
     * has a layer over it that hands each tap to the row.
     */
    @Test
    fun aTapOnAPreviewsButtonPlacesTheWidget() {
        val b = pickerBuiltinRows.first { it.id == WidgetSource.SHORTCUTS }
        // One a stopped run left on the page goes first.
        t.host.widgets.value.firstOrNull { it.source == b.source }?.let { t.host.remove(it.key) }
        val vm = show()
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToKeyAction()).performScrollToKey("s:${b.source}")
            }.isSuccess
        }
        // Where the card sits in the preview box, as BuiltinPreview lays it out.
        val pageDp = compose.activity.resources.configuration.screenWidthDp - 2 * WidgetLayout.GAP_DP
        val (cardW, cardH) = BuiltinSamples.cardDp(b.size, pageDp)
        compose.onNode(hasTestTag(builtinPreviewTag(b.id)), useUnmergedTree = true).performTouchInput {
            val room = 2 * PREVIEW_PAD_DP
            val scale = BuiltinSamples.scale(
                cardW.toFloat(),
                cardH.toFloat(),
                width.toDp().value - room,
                height.toDp().value - room,
            )
            // The three sample shortcuts are one row of buttons across the card's body, so the
            // middle one is in the middle of the card, its center a little below the card's.
            click(Offset(centerX, centerY + 0.12f * (cardH * scale).dp.toPx()))
        }
        compose.waitUntil(5_000) { t.host.widgets.value.any { it.source == b.source } }
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
    }

    /**
     * A built-in widget on the page already: its row says "Added" and is off, so a screen reader
     * calls it unavailable, and a tap places nothing and leaves the picker up. A built-in widget
     * that is not on the page keeps a row that works.
     */
    @Test
    fun anAddedBuiltinWidgetsRowIsOff() {
        val battery = pickerBuiltinRows.first { it.id == WidgetSource.BATTERY }
        t.host.placeBuiltin(battery.id, battery.size)
        compose.waitUntil(5_000) { t.host.widgets.value.any { it.source == battery.source } }
        val other = pickerBuiltinRows.firstOrNull { b -> t.host.widgets.value.none { it.source == b.source } }
        val vm = show()
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToKeyAction()).performScrollToKey("s:${battery.source}")
            }.isSuccess
        }
        val row = hasText(battery.title) and hasText("Added") and hasClickAction()
        compose.onNode(row).assertIsNotEnabled()
        compose.onNode(row).performClick()
        compose.waitForIdle()
        assertEquals(1, t.host.widgets.value.count { it.source == battery.source })
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
        compose.onAllNodesWithText("already on", substring = true).assertCountEquals(0)
        if (other != null) {
            compose.onNode(hasScrollToKeyAction()).performScrollToKey("s:${other.source}")
            compose.onNode(hasText(other.title) and hasClickAction()).assertIsEnabled()
            compose.onAllNodes(hasText(other.title) and hasText("Added")).assertCountEquals(0)
        }
    }

    /** With the widgets page off, the picker says where the widget goes is off. */
    @Test
    fun itSaysWhenTheWidgetsPageIsOff() {
        config.set(Keys.WIDGETS_SHOW, "off")
        show()
        compose.onNodeWithText("Added to the widgets page, which is off").assertExists()
    }

    /** A message waiting for a widget screen ("Widget not added") shows on the picker. */
    @Test
    fun aWaitingMessageShowsHere() {
        t.host.message("Widget not added")
        show()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Widget not added").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(t.host.messages.value.isEmpty())
    }

    /** Back returns to the Widgets screen the picker was opened from. */
    @Test
    fun backReturnsToTheWidgetsScreen() {
        val vm = show()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
    }

    /** Back empties the search first. The next Back returns to the Widgets screen. */
    @Test
    fun backEmptiesTheSearchFirst() {
        val clock = t.clocks().first()
        val vm = show()
        scrollTo(card(clock))
        compose.searchList("zzqx kolahal")
        compose.onNodeWithText("No widget matches “zzqx kolahal”").assertExists()
        // The keyboard comes up with the words, a little later: it is put away once it is there. It has a test of its own.
        compose.keyboardUp(compose.activity.window.decorView, hasText("No widget matches “zzqx kolahal”"))
        compose.keyboardDown(compose.activity.window.decorView)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("No widget matches “zzqx kolahal”").assertDoesNotExist()
        scrollTo(card(clock))
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
    }

    /**
     * Back with the keyboard up closes the keyboard and keeps the words typed, as on the Plugins and Shaders tabs; the next
     * empties the search. On the window's first page, as from home: there the page asks for Back only once a letter is typed,
     * after the keyboard came up, so Android gives Back to the page and not to the keyboard.
     */
    @Test
    fun backClosesTheKeyboardAndKeepsTheWords() {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.WIDGET_PICKER)
        }
        compose.setContent { CompositionLocalProvider(LocalFirstPage provides true) { WidgetPickerScreen(vm) { } } }
        val view = compose.activity.window.decorView
        val keyboard = { ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        assumeTrue("this phone shows no keyboard", eventually(5_000) { keyboard() })
        field.performTextInput("battery")
        compose.waitForIdle()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.pressBack()
        compose.waitFor("the keyboard is still up") { !keyboard() }
        compose.onNode(hasSetTextAction() and hasText("battery")).assertExists()
        device.pressBack()
        compose.waitFor("the search isn't empty") {
            compose.onAllNodes(hasSetTextAction() and hasText("battery")).fetchSemanticsNodes().isEmpty()
        }
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
    }
}
