// LAST_UPDATED: [2026-12-24 Thu 20:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.searchList
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A script's own widget on the widget screens: its row in the picker's Kolahal section, which says
 * "Added" once it is placed and then places another, and its card on the Widgets screen, where a
 * tap selects it.
 */
@RunWith(AndroidJUnit4::class)
class WidgetPickerScriptsTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule
    val logLines = LogLinesSince()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val t = TestScriptWidgets("wpick")

    @After
    fun tearDown() = t.close()

    private val title = "Wpick Weather"
    private val code =
        "-- @title $title\n-- @widget stat 2x1\nwidget.show{ title = 'Weather', value = 24, label = 'Sunny' }"

    /** A view model on [screen], reached from the Widgets screen, that has read [scripts]. */
    private fun model(screen: Screen, vararg scripts: Script): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.WIDGETS)
            if (screen != Screen.WIDGETS) vm.openScreen(screen)
        }
        waitUntil("the view model hasn't read the scripts") {
            vm.scriptList.value.map { it.name }.containsAll(scripts.map { it.name })
        }
        return vm
    }

    /** A chosen card: selected, and no tab. The tab of the page being arranged is selected too. */
    private fun isChosen() = isSelected() and !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Scrolls the picker's list to [matcher]. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
            }.isSuccess
        }
    }

    /**
     * The picker's first section has a row for a script with a `@widget` line. A tap places the
     * widget at once and hands over to the Widgets screen. From then on the row says "Added", and
     * a second tap places another one.
     *
     * A script that only sets a status line has no row: the line shows at the top of home, and
     * there are no Status cards.
     */
    @Test
    fun thePickerListsAScriptsWidgetAndSaysWhenItIsAdded() {
        val s = t.create("-weather", code)
        val line = t.create("-line", "-- @title Wpick Line\nstatus('3 new')")
        val plain = t.create("-plain", "-- @title Wpick Plain\nreturn 1")
        val vm = model(Screen.WIDGET_PICKER, s, line, plain)
        compose.setContent { WidgetPickerScreen(vm) { } }

        // Its title, its kind and the size of its `@widget` line.
        val row = hasText(title) and hasText("Stat") and hasText("2×1") and hasClickAction()
        // The section's title first: the built-in widgets' previews put it off the screen by the row.
        scrollTo(hasText("Kolahal"))
        scrollTo(row)
        compose.onAllNodes(row and hasText("Added", substring = true)).assertCountEquals(0)
        compose.onAllNodesWithText("Wpick Plain").assertCountEquals(0)

        // The search finds it by its script's name too, and leaves the others out.
        compose.searchList(s.name)
        compose.waitForNode(row)
        compose.onAllNodesWithText("No widget matches “${s.name}”").assertCountEquals(0)
        // The script with a status line has no row, and no row is a Status card.
        for (q in listOf(line.name, "Wpick Line", "status card")) {
            compose.searchList(q)
            compose.waitForText("No widget matches “$q”")
        }
        compose.onAllNodesWithText("Status card", substring = true).assertCountEquals(0)
        compose.searchList("")
        scrollTo(row)

        compose.onNode(row).performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
        val placed = t.placed(s)
        assertEquals(6, t.entry(s.name)!!.span)
        assertTrue(placed.grants.allows(ScriptAccess.WIDGET))
        assertEquals(
            "24",
            (t.stored(s.name).spec as com.mtwabpin.kolahal.widgets.WidgetSpec.Stat).value
        )
        // The message waits for a widget screen. Here the picker is still up, and shows it.
        compose.waitForText("Added $title")
        scrollTo(row)
        // A script's own widget can be placed again, and the row says so.
        compose.waitForNode(row and hasText("Added · 1 of 6"))

        // Its row to the top of the list: lower down, the "Added" snackbar would take the tap. (The app
        // leaves the picker after a widget is placed; here it stays.)
        compose.onNode(hasScrollToNodeAction()).performScrollToKey("s:${WidgetSource.script(s.name)}")
        // A second tap places a further widget of the script, with a run of its own.
        compose.onNode(row).performClick()
        val second = WidgetRef(s.name, "2")
        t.placed(s)
        assertEquals(listOf(WidgetRef(s.name), second), t.host.placedOf(s.name))
        assertEquals(
            "24",
            (t.stored(second).spec as com.mtwabpin.kolahal.widgets.WidgetSpec.Stat).value
        )
        compose.waitForText("Added $title 2", ms = 15_000)
        // This script declares no option, so there is nothing to open on the Widgets screen.
        compose.runOnIdle { assertNull(vm.widgetOptionsAsked.value) }
        // The script with a status line has nothing on the page.
        assertTrue(t.host.widgets.value.none { it.provider.contains(line.name) })
    }

    /**
     * A tap on the row of a script whose widget is on the page places a further widget, and hands
     * over to the Widgets screen. That screen opens the new widget's options, so you can set what
     * differs from the first one.
     */
    @Test
    fun aTapOnAnAddedScriptAddsAnotherAndOpensItsOptions() {
        val s = t.place(
            t.create(
                "-city",
                "-- @title Wpick City\n-- @widget stat 2x1\n-- @option city London The city to show\nwidget.show{ value = options.city }"
            )
        )
        val vm = model(Screen.WIDGET_PICKER, s)
        compose.setContent {
            // As home does: the picker, the Widgets screen once the picker has closed, and the
            // widget's settings page when it opens.
            val saved = rememberSaveableStateHolder()
            val screen = vm.screen.collectAsState().value
            saved.SaveableStateProvider(screen.name) {
                when (screen) {
                    Screen.WIDGET_PICKER -> WidgetPickerScreen(vm) { }
                    Screen.WIDGET_SETTINGS -> WidgetSettingsScreen(vm)
                    else -> WidgetsScreen(vm) { _, _ -> }
                }
            }
        }
        val row = hasText("Wpick City") and hasText("Stat") and hasClickAction()
        scrollTo(row)
        compose.waitForNode(row and hasText("Added · 1 of 6"))
        // Below its most, a script's row stays on, and says what a tap does.
        compose.onNode(row and hasClickLabel(ADD_ANOTHER)).assertIsEnabled()
        compose.onNode(row).performClick()

        val second = WidgetRef(s.name, "2")
        t.placed(s)
        assertEquals(listOf(WidgetRef(s.name), second), t.host.placedOf(s.name))
        // It follows the script's options until one is set for it.
        assertEquals(
            "London",
            (t.stored(second).spec as com.mtwabpin.kolahal.widgets.WidgetSpec.Stat).value
        )
        // Its settings page opens with its options, and says that they are this widget's own.
        compose.waitForText(WidgetOptionWords.WIDGET)
        compose.onNodeWithTag("option city").assertExists()
        compose.runOnIdle {
            assertEquals(Screen.WIDGET_SETTINGS, vm.screen.value)
            assertNull(vm.widgetOptionsAsked.value)
        }
        // Back is Arrange widgets, with the new widget chosen.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
        compose.onNodeWithTag("widget-settings").assertExists()
    }

    /**
     * The script's first widget was removed, and a further one is still on the page. A tap places
     * the first one again, not a third: only the first is filled by the runs on the script's timer.
     */
    @Test
    fun aTapAddsTheFirstWidgetAgainWhenItIsGone() {
        val s = t.place(t.create("-weather", code))
        val second = t.placeAnother(s)
        t.host.remove(t.key(s.name))
        t.host.settle()
        assertEquals(listOf(second), t.host.placedOf(s.name))
        val vm = model(Screen.WIDGET_PICKER, s)
        compose.setContent { WidgetPickerScreen(vm) { } }
        val row = hasText(title) and hasText("Stat") and hasClickAction()
        scrollTo(row)
        compose.waitForNode(row and hasText("Added · 1 of 6"))
        compose.onNode(row).performClick()
        t.placed(s)
        assertEquals(setOf(WidgetRef(s.name), second), t.host.placedOf(s.name).toSet())
        assertEquals(
            "24",
            (t.stored(s.name).spec as com.mtwabpin.kolahal.widgets.WidgetSpec.Stat).value
        )
        compose.waitForText("Added $title")
    }

    /** The words beside the check mark are whole, on one line and inside the card, at the usual and at 1.5 times text size. */
    @Test
    fun theAddedWordsStayOnOneLine() {
        val s = t.place(t.create("-weather", code))
        val vm = model(Screen.WIDGET_PICKER, s)
        var font by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, font)) {
                Box(Modifier.size(360.dp, 640.dp)) { WidgetPickerScreen(vm) { } }
            }
        }
        val row = hasText(title) and hasText("Stat") and hasClickAction()
        for (size in listOf(1f, 1.5f)) {
            compose.runOnIdle { font = size }
            scrollTo(row)
            val words = hasText("Added · 1 of 6") and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
            val node = compose.onNode(words, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val drawn = layouts.single()
            assertEquals("at $size", 1, drawn.lineCount)
            // Not hasVisualOverflow: it can say so of a line that is whole.
            assertTrue("at $size: the words are cut", drawn.getLineRight(0) - drawn.getLineLeft(0) <= drawn.size.width + 1)
            val at = node.getUnclippedBoundsInRoot()
            val card = compose.onNode(row).getUnclippedBoundsInRoot()
            assertTrue("at $size: $at isn't inside $card", at.left >= card.left + 16.dp && at.right <= card.right - 16.dp)
        }
    }

    /** At six widgets of one script the row counts them and is off: a tap places no more, and says nothing. */
    @Test
    fun aScriptWithSixWidgetsGetsNoMore() {
        val s = t.place(t.create("-weather", code))
        repeat(WidgetRef.MAX_PER_SCRIPT - 1) {
            assertTrue(
                t.host.placeAnother(
                    s,
                    com.mtwabpin.kolahal.widgets.WidgetSize.S2X1
                ) != null
            )
        }
        t.placed(s)
        val vm = model(Screen.WIDGET_PICKER, s)
        compose.setContent { WidgetPickerScreen(vm) { } }
        val row = hasText(title) and hasText("Stat") and hasClickAction()
        scrollTo(row)
        compose.waitForNode(row and hasText("Added · 6 of 6"))
        compose.onNode(row).assertIsNotEnabled()
        compose.onNode(row).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("$title has 6 widgets already", substring = true).assertCountEquals(0)
        assertEquals(6, t.host.placedOf(s.name).size)
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
    }

    /**
     * The Widgets screen draws the script's card as the widgets page does, with what the script
     * showed. The card takes no taps of its own there: a tap selects it, to resize, move or remove it.
     * What it shows is drawn, not read out: a screen reader stops on it once, by its name.
     */
    @Test
    fun theWidgetsScreenDrawsTheCardAndATapSelectsIt() {
        val s = t.place(t.create("-weather", code))
        t.run(s)
        val height = t.entry(s.name)!!.heightDp
        val vm = model(Screen.WIDGETS, s)
        // Placed by the test, not by the picker: no widget is chosen yet.
        t.host.chosen()
        compose.setContent { WidgetsScreen(vm) { _, _ -> } }

        val inCard = hasAnyAncestor(hasTestTag("widget:${s.name}"))
        fun drawn() = compose.onAllNodes(
            inCard and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        )
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
        compose.waitFor("the card doesn't draw what the script showed") {
            drawn().containsAll(
                listOf(
                    "24",
                    "Sunny"
                )
            )
        }
        // What it shows is drawn, not read out: a screen reader stops on it once, by its name.
        compose.onAllNodes(hasContentDescription("Weather: 24, Sunny")).assertCountEquals(0)
        compose.onAllNodes(hasTestTag("widget:${s.name}")).assertCountEquals(0)
        compose.onAllNodes(hasClickLabel("change $title")).assertCountEquals(1)
        compose.onAllNodes(inCard and hasClickAction()).assertCountEquals(0)
        compose.onAllNodes(isChosen()).assertCountEquals(0)

        // It is named by its script's title.
        compose.onNode(hasClickLabel("change $title")).performClick()
        compose.onNode(isChosen()).assertExists()
        compose.onNodeWithText(title).assertExists()
        compose.onNodeWithTag("toolbar-line").assertTextEquals("Plain")
        assertEquals(6, t.entry(s.name)!!.span)

        // Its smallest size is one cell: a quarter of the page. Its settings page sets the size.
        compose.runOnIdle { t.host.setSize(t.entry(s.name)!!.key, WidgetSize.S1X1) }
        compose.waitForIdle()
        assertEquals(3, t.entry(s.name)!!.span)
        assertTrue("1×1 is shorter than 2×1 here: $height", t.entry(s.name)!!.heightDp <= height)
        compose.waitFor("the narrow card doesn't draw the value") {
            drawn().containsAll(
                listOf(
                    "24",
                    "Sunny"
                )
            )
        }

        // Remove asks first. Then the widget is off the page, and its script keeps nothing for it.
        compose.onNodeWithTag(TOOLBAR_REMOVE_TAG).performClick()
        compose.onNodeWithText("Remove $title?").assertExists()
        compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        assertNull(t.entry(s.name))
        t.host.settle()
        assertFalse(t.scripts.byId(s.id)!!.grants.allows(ScriptAccess.WIDGET))
        assertEquals(WidgetState(null, false), t.stored(s.name))
        compose.onAllNodes(hasClickLabel("change $title")).assertCountEquals(0)
        compose.onAllNodes(isChosen()).assertCountEquals(0)
    }

    /**
     * A plugin whose widget is switched off on its sheet ([PluginParts]) has no row in Add widget,
     * while one with it on has.
     */
    @Test
    fun aWidgetSwitchedOffIsNotOffered() {
        val shown = t.create("-weather", code)
        val hidden = t.create("-hidden", code.replace(title, "Wpick Hidden"))
        ScriptRepository.get(app).setPart(hidden.id, PluginParts.WIDGET, false)
        val vm = model(Screen.WIDGET_PICKER, shown, hidden)
        waitUntil("the view model hasn't read the switch") { vm.widgetScripts.value?.get(hidden.name)?.widgetOn == false }
        compose.setContent { WidgetPickerScreen(vm) { } }

        scrollTo(hasText("Kolahal"))
        scrollTo(hasText(title) and hasClickAction())
        compose.onAllNodesWithText("Wpick Hidden").assertCountEquals(0)
    }

    /**
     * A widget already placed stays on the page when its plugin's widget is switched off, and says
     * "Widget is off" in place of its content. A tap on it opens Plugins, where it is switched on.
     */
    @Test
    fun aPlacedWidgetSwitchedOffStaysAndSaysSo() {
        val s = t.place(t.create("-weather", code))
        t.run(s)
        ScriptRepository.get(app).setPart(s.id, PluginParts.WIDGET, false)
        val vm = model(Screen.WIDGETS, s)
        waitUntil("the view model hasn't read the switch") { vm.widgetScripts.value?.get(s.name)?.widgetOn == false }
        t.host.chosen()
        compose.setContent { WidgetsScreen(vm) { _, _ -> } }

        compose.waitFor("the card doesn't say its widget is off") {
            compose.onAllNodes(hasText(WidgetWords.WIDGET_OFF), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasText("Sunny"), useUnmergedTree = true).assertCountEquals(0)
        assertEquals(listOf(WidgetRef(s.name)), t.host.placedOf(s.name))
    }
}
