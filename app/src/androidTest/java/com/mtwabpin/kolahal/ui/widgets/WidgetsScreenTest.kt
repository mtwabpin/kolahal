// LAST_UPDATED: [2026-12-22 Tue 17:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.graphics.Bitmap
import android.os.Process
import android.os.UserManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.WidgetsStart
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.ProviderEntry
import com.mtwabpin.kolahal.widgets.TestWidgets
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetOrder
import com.mtwabpin.kolahal.widgets.WidgetPages
import com.mtwabpin.kolahal.widgets.WidgetPlacement
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Settings → Widgets → Arrange widgets: placed widgets live, where they are, their look and size, and the ones to add again. */
@RunWith(AndroidJUnit4::class)
class WidgetsScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val t = TestWidgets()
    private val widgets = t.host

    @After
    fun tearDown() {
        config.reset(Keys.WIDGETS_SHOW)
        t.close()
        widgets.releaseViews(compose.activity)
    }

    /**
     * The screen, as it opens. A widget just placed is chosen at once, unless [fresh] is false.
     * [onSettings] gets the widget whose Widget settings was asked for.
     */
    private fun show(
        fresh: Boolean = false,
        onSettings: (PlacedWidget) -> Unit = {},
        onReAdd: (ProviderEntry, PlacedWidget) -> Unit = { _, _ -> }
    ): TerminalViewModel {
        if (!fresh) widgets.chosen()
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.WIDGETS)
        }
        compose.setContent { WidgetsScreen(vm, onSettings = onSettings, onReAdd = onReAdd) }
        return vm
    }

    private fun card(label: String) = compose.onNode(hasClickLabel("change $label"))

    /** A tap on the widget called [label]: its toolbar comes up. Another widget's toolbar is put away first, so it hides nothing. */
    private fun choose(label: String) {
        if (compose.onAllNodesWithTag(TOOLBAR_DONE_TAG).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag(TOOLBAR_DONE_TAG).performClick()
        }
        card(label).performClick()
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertExists()
    }

    /** A chosen card: selected. A choice of background in the page's options is selected too. */
    private fun isChosen() = isSelected() and !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    /** The chosen widget: its place on the screen, its size as home draws it, in dp. */
    private fun chosenCard() = compose.onNode(isChosen()).getUnclippedBoundsInRoot()

    /** The frame the page being arranged is drawn in, in dp. */
    private fun frame() = compose.onNodeWithTag(ARRANGE_FRAME_TAG).getUnclippedBoundsInRoot()

    /** How much smaller the frame draws the page than home does: home's page is as wide as the window. */
    private fun scale() = frame().width.value / compose.onRoot().getUnclippedBoundsInRoot().width.value

    private fun panel() = WidgetOrder.inLocation(widgets.widgets.value, WidgetLocation.PANEL)

    /** Runs the screen reader's action [label] on this card. */
    private fun SemanticsNodeInteraction.act(label: String) {
        val action =
            fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        compose.runOnUiThread { action.action() }
        compose.waitForIdle()
    }

    /**
     * A clock on the page, Kolahal allowed to bind it, made full width (a new one starts at its own
     * width); and what the screen calls it.
     */
    private fun placeClock(index: Int = 0): Pair<PlacedWidget, String> {
        val clocks = t.clocks()
        assumeTrue("only ${clocks.size} clock widgets on this device", clocks.size > index)
        val clock = clocks[index]
        t.allowBinding(clock)
        val placed = t.place(clock)
        widgets.resizeTo(placed.key, WidgetLayout.COLUMNS, placed.heightDp)
        return t.get(placed.key)!! to t.label(clock)
    }

    /** One of Kolahal's own widgets on the page, at [size]; and what the screen calls it. */
    private fun placeBuiltin(
        id: String,
        size: WidgetSize = WidgetSize.S2X2
    ): Pair<PlacedWidget, String> {
        assumeTrue("$id was on the widgets page before the test", widgets.placeBuiltin(id, size))
        return t.get("s:" + WidgetSource.builtin(id))!! to WidgetSource.builtinTitle(id)!!
    }

    /** With the widgets page off, the screen offers to turn it on, in a tap, rather than saying where the widgets appear. */
    @Test
    fun withThePageOffItSaysSoAndTurnsItOn() {
        config.set(Keys.WIDGETS_SHOW, "off")
        show()
        compose.onNodeWithText("They appear on the widgets page beside the terminal", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Turn on the widgets page").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(true, config[Keys.WIDGETS_SHOW])
        compose.onNodeWithText("Turn on the widgets page").assertDoesNotExist()
    }

    /** No widgets yet: the frame says where they will show, and Add widget opens the picker. Nothing to close up. */
    @Test
    fun anEmptyPageOffersToAddOne() {
        assumeTrue("widgets were placed before the test", widgets.widgets.value.isEmpty())
        val vm = show()
        compose.onNodeWithText("No widgets yet").assertExists()
        compose.onNodeWithText("They appear on the widgets page beside the terminal: swipe sideways on the home screen to reach it.")
            .assertExists()
        compose.onNodeWithText("Close gaps").assertDoesNotExist()
        compose.onNodeWithText("Add widget").performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
    }

    /** Page 1 empty while page 2 holds a widget: it says it is empty, as page 2 would, not "No widgets yet". */
    @Test
    fun anEmptyPageOneWithWidgetsElsewhereSaysItIsEmpty() {
        assumeTrue("widgets were placed before the test", widgets.widgets.value.isEmpty())
        widgets.addTo = WidgetLocation.PANEL
        val (w, _) = placeBuiltin(WidgetSource.BATTERY)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        widgets.moveToPage(w.key, second!!)
        show()
        val title = WidgetPages.title(widgets.pages.value, 0)
        compose.onNodeWithText("Nothing on $title yet").assertExists()
        compose.onNodeWithText("No widgets yet").assertDoesNotExist()
    }

    /**
     * Page 1 empty while page 2 holds a widget: page 1's options have Remove page, which removes it at once.
     * Page 2 becomes page 1, with its name and its widget, and the screen shows it.
     */
    @Test
    fun anEmptyPageOneWithWidgetsElsewhereCanBeRemoved() {
        assumeTrue("widgets were placed before the test", widgets.widgets.value.isEmpty())
        assumeTrue("pages were added before the test", widgets.pages.value.size == 1)
        widgets.addTo = WidgetLocation.PANEL
        val (w, _) = placeBuiltin(WidgetSource.BATTERY)
        val second = widgets.addPage()!!
        widgets.renamePage(1, "Travel")
        widgets.moveToPage(w.key, second)
        show()
        arrangingPage("Page 1")
        compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
        compose.onNodeWithText("Remove page").performScrollTo().performClick()
        compose.waitFor("page 1 is still there") { widgets.pages.value.size == 1 }
        assertEquals(listOf(WidgetLocation.PANEL), widgets.pages.value.map { it.location })
        assertEquals("Travel", widgets.pages.value[0].name)
        assertEquals(WidgetLocation.PANEL, t.get(w.key)!!.location)
        arrangingPage("Travel")
    }

    /** Add widget, in the bar at the bottom, opens the picker. */
    @Test
    fun addWidgetOpensThePicker() {
        val vm = show()
        compose.onNodeWithText("Add widget").performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
    }

    /** "Added Clock", said as the picker hands over to this screen, shows here once. */
    @Test
    fun aWaitingMessageShowsOnceTheScreenOpens() {
        widgets.message("Added Clock")
        show()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Added Clock").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(widgets.messages.value.isEmpty())
    }

    /** A widget the picker just placed is chosen as the screen opens, so it can be moved at once. */
    @Test
    fun aNewWidgetIsChosenAtOnce() {
        val (_, label) = placeBuiltin(WidgetSource.BATTERY)
        show(fresh = true)
        compose.waitForIdle()
        compose.onNode(isSelected() and hasClickLabel("change $label")).assertExists()
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertExists()
        assertNull(widgets.toChoose.value)
    }

    /** The Agenda has the Now look. Its days are on its settings page, not in the toolbar. */
    @Test
    fun theAgendaHasTheNowLookAndItsDaysOnItsPage() {
        val (_, agenda) = placeBuiltin(WidgetSource.AGENDA)
        show()
        choose(agenda)
        // An agenda's own look, beside the five it shares.
        compose.onNodeWithTag("look Now").assertExists()
        compose.onNodeWithTag("days 14").assertDoesNotExist()
    }

    /**
     * One of Kolahal's own widgets has a Look row, and its line says its look. Neither kind has a size
     * row, steps or Square: the handles resize, and the settings page has the sizes. An app's widget's
     * line says its size. Both say how to move and resize.
     */
    @Test
    fun ownWidgetsHaveLooksAndNoKindHasSizes() {
        val (_, own) = placeBuiltin(WidgetSource.BATTERY)
        val (clockWidget, clock) = placeClock()
        show()
        choose(own)
        // Battery is a progress card: every look but Poster, which is for a stat, a countdown and a clock, and Now, an agenda's.
        (WidgetLook.entries - WidgetLook.POSTER - WidgetLook.ownOnly - WidgetLook.NOW).forEach { compose.onNodeWithTag("look ${it.label}").assertExists() }
        compose.onNodeWithTag("look Poster").assertDoesNotExist()
        compose.onNodeWithTag("look Now").assertDoesNotExist()
        compose.onNodeWithTag("look Plain").assertIsOn()
        compose.onNodeWithTag("size 2×2").assertDoesNotExist()
        compose.onNodeWithTag("toolbar-line").assertTextEquals("Plain")
        compose.onNodeWithText("Long-press and drag to move. Drag a handle to resize.").assertExists()
        compose.onNodeWithText("Square").assertDoesNotExist()
        compose.onNodeWithContentDescription("Increase height").assertDoesNotExist()
        // Its Settings opens its page; color, shape and size are there, not in the toolbar.
        compose.onNodeWithTag("widget-settings").assertExists()
        compose.onNodeWithTag("color own").assertDoesNotExist()

        choose(clock)
        // Its own Settings is gone. A clock whose setup can run again has Widget settings in its place.
        compose.onNodeWithText("Settings").assertDoesNotExist()
        compose.onNodeWithTag("look Plain").assertDoesNotExist()
        compose.onNodeWithTag("toolbar-line")
            .assertTextEquals(WidgetLayout.sizeLine(clockWidget.span, clockWidget.heightDp))
        compose.onNodeWithText("Long-press and drag to move. Drag a handle to resize.").assertExists()
        compose.onNodeWithContentDescription("Increase height").assertDoesNotExist()
        compose.onNodeWithText("Square").assertDoesNotExist()
    }

    /** A tap on a look gives the widget that look, at once; the others stay as they were. */
    @Test
    fun aLookTapChangesTheLook() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        choose(label)
        compose.onNodeWithTag("look Tonal").performClick()
        compose.waitForIdle()
        assertEquals(WidgetLook.TONAL, t.get(w.key)!!.look)
        compose.onNodeWithTag("look Tonal").assertIsOn()
        compose.onNodeWithTag("look Plain").assertIsOff()
        compose.onNodeWithTag("toolbar-line").assertTextEquals("Tonal")
        compose.onNodeWithTag("look Shape").performClick()
        compose.waitForIdle()
        assertEquals(WidgetLook.SHAPE, t.get(w.key)!!.look)
    }

    /**
     * The Look row offers only the looks that change the widget's kind: Shortcuts (buttons) has no
     * Bold. A Bold stored for it is kept, but the card draws Plain and the row says so.
     */
    @Test
    fun theLookRowOffersOnlyLooksThatChangeTheKind() {
        val (w, label) = placeBuiltin(WidgetSource.SHORTCUTS, WidgetSize.S4X1)
        widgets.setLook(w.key, WidgetLook.BOLD)
        show()
        choose(label)
        compose.onNodeWithTag("look Bold").assertDoesNotExist()
        listOf("Plain", "Tonal", "Split", "Shape").forEach {
            compose.onNodeWithTag("look $it").assertExists()
        }
        compose.onNodeWithTag("look Plain").assertIsOn()
        compose.onNodeWithTag("toolbar-line").assertTextEquals("Plain")
        assertEquals(WidgetLook.BOLD, t.get(w.key)!!.look)
    }

    /**
     * A screen reader moves a widget a column at a time, and a row down: drawn there too. Move left
     * isn't offered at the start edge.
     */
    @Test
    fun aScreenReaderMovesAWidget() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, t.get(w.key)!!.topDp)
        show()
        val left = card(label).getUnclippedBoundsInRoot().left
        val labels =
            card(label).fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertFalse("Move left at the start edge: $labels", "Move left" in labels)
        assertTrue(
            labels.containsAll(
                listOf(
                    "Move down",
                    "Move right",
                    "Wider",
                    "Narrower",
                    "Taller",
                    "Shorter",
                    "Remove"
                )
            )
        )
        card(label).act("Move right")
        assertEquals(1, t.get(w.key)!!.column)
        assertTrue("drawn further right", card(label).getUnclippedBoundsInRoot().left > left)
        val top = t.get(w.key)!!.topDp
        card(label).act("Move down")
        assertTrue("a row down", t.get(w.key)!!.topDp >= top + widgets.rowDp())
        card(label).act("Wider")
        assertEquals(7, t.get(w.key)!!.span)
    }

    /** The screen reader's actions on the card called [label]. */
    private fun actionsOf(label: String) =
        card(label).fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    /** Waits until the card called [label] is named so: its app's name loads off the main thread. */
    private fun waitForCard(label: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasClickLabel("change $label")).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * An app's widget whose setup may run again has Widget settings in its toolbar and for a screen
     * reader; each hands the widget to the screen's caller, which opens its setup.
     */
    @Test
    fun widgetSettingsOpenAnAppWidgetsSetupAgain() {
        val p = t.withSetup(again = true)
        t.allowBinding(p)
        val w = t.place(p)
        val label = t.label(p)
        val asked = mutableListOf<String>()
        show(onSettings = { asked += it.key })
        waitForCard(label)
        compose.waitUntil(5_000) { "Widget settings" in actionsOf(label) }
        // Before Remove, as in the toolbar.
        val actions = actionsOf(label)
        assertEquals(actions.indexOf("Remove") - 1, actions.indexOf("Widget settings"))
        choose(label)
        compose.onNodeWithTag("widget-settings").performClick()
        compose.runOnIdle { assertEquals(listOf(w.key), asked) }
        card(label).act("Widget settings")
        assertEquals(listOf(w.key, w.key), asked)
    }

    /**
     * No Widget settings for an app's widget whose setup runs only as it is placed, nor for one with
     * no setup screen. A card that holds something has its own edit as a screen reader's action too.
     */
    @Test
    fun widgetSettingsOnlyWhereTheSetupMayRunAgain() {
        val again = t.withSetup(again = true)
        val once = t.withSetup(again = false)
        val clock = t.clocks(unconfigured = true).first()
        t.allowBinding(clock)
        t.place(again)
        t.place(once)
        t.place(clock)
        val (_, shortcuts) = placeBuiltin(WidgetSource.SHORTCUTS)
        show()
        listOf(again, once, clock).forEach { waitForCard(t.label(it)) }
        // Once the first one has it, the screen has read which can run their setup again.
        compose.waitUntil(5_000) { "Widget settings" in actionsOf(t.label(again)) }
        listOf(once, clock).forEach {
            val label = t.label(it)
            assertFalse(label, "Widget settings" in actionsOf(label))
            choose(label)
            compose.onNodeWithText("Widget settings").assertDoesNotExist()
        }
        // One of Kolahal's own cards has Settings, which opens its page (Edit shortcuts is there).
        assertTrue("Settings" in actionsOf(shortcuts))
        assertFalse("Widget settings" in actionsOf(shortcuts))
    }

    /**
     * Widget settings need the widget's profile listed and running ([isRunning]). A private space that
     * Android hides while it is locked isn't listed: its widget opens nothing.
     */
    @Test
    fun widgetSettingsNeedTheProfileListedAndRunning() {
        val me = Process.myUserHandle()
        val serial = app.getSystemService(UserManager::class.java).getSerialNumberForUser(me)
        val personal = Profile(me, serial, ProfileKind.PERSONAL, quiet = false)
        assertTrue(listOf(personal).isRunning(serial))
        assertFalse(listOf(personal.copy(quiet = true)).isRunning(serial))
        assertFalse("not listed", listOf(personal).isRunning(serial + 1))
        assertFalse("not read yet", emptyList<Profile>().isRunning(serial))
    }

    /**
     * A widget's profile: paused or locked ([pausedKind]) and its kind ([kindOf]) as listed. A profile
     * the list misses is a locked private space only when Android says so (`lockedPrivate`, asked of
     * [com.mtwabpin.kolahal.widgets.WidgetHost.isLockedPrivate]), and only then is Android asked.
     */
    @Test
    fun aProfileTheListMissesIsAskedOfAndroid() {
        val me = Process.myUserHandle()
        val serial = app.getSystemService(UserManager::class.java).getSerialNumberForUser(me)
        val personal = Profile(me, serial, ProfileKind.PERSONAL, quiet = false)
        val space = Profile(me, serial + 7, ProfileKind.PRIVATE, quiet = true)
        val asked = mutableListOf<Long>()
        val hidden: (Long) -> Boolean = { asked += it; it == serial + 9 }
        val listed = listOf(personal, space)
        assertEquals(null, listed.pausedKind(serial, hidden))
        assertEquals(ProfileKind.PRIVATE, listed.pausedKind(serial + 7, hidden))
        assertEquals(ProfileKind.WORK, listOf(personal.copy(kind = ProfileKind.WORK, quiet = true)).pausedKind(serial, hidden))
        assertTrue("Android isn't asked for a listed profile", asked.isEmpty())
        assertEquals("hidden while locked", ProfileKind.PRIVATE, listed.pausedKind(serial + 9, hidden))
        assertEquals(null, listed.pausedKind(serial + 8, hidden))
        assertEquals(ProfileKind.PERSONAL, listed.kindOf(serial, hidden))
        assertEquals(ProfileKind.PRIVATE, listed.kindOf(serial + 9, hidden))
        assertEquals("can't be found", null, listed.kindOf(serial + 8, hidden))
        // The widget's name then: none in a hidden private space; kept where the profile can't be found.
        assertFalse(namesApp(listed.kindOf(serial + 9, hidden)))
        assertTrue(namesApp(listed.kindOf(serial + 8, hidden)))
    }

    /**
     * A row under "Restored from backup" whose profile is a private space shows neither the app's
     * package nor its name, and still adds the widget again in one tap.
     */
    @Test
    fun aRestoredPrivateSpaceWidgetIsNotNamed() {
        val clock = t.clocks().first()
        val repo = com.mtwabpin.kolahal.apps.AppRepository.get(app)
        val listed = repo.profiles.value.ifEmpty {
            listOf(Profile(Process.myUserHandle(), clock.serial, ProfileKind.PERSONAL, quiet = false))
        }
        val space = Profile(Process.myUserHandle(), 4247, ProfileKind.PRIVATE, quiet = true)
        try {
            repo.standInForTests(emptyList(), listed + space)
            t.restore(clock.flat, 4247, height = 160)
            show()
            compose.onNodeWithText("Restored from backup").performScrollTo()
            compose.waitForText("Private space widget")
            compose.onNodeWithText(t.label(clock)).assertDoesNotExist()
            compose.onAllNodesWithText(clock.packageName, substring = true).assertCountEquals(0)
            compose.onNodeWithText("Add again").assertIsEnabled()
        } finally {
            repo.standInForTests(null)
        }
    }

    /**
     * A row whose profile isn't on this phone (a work profile on the phone the backup came from, say)
     * keeps its package and name: Android doesn't know the profile, so nothing says it was a private space.
     */
    @Test
    fun aRestoredWidgetOfAProfileNotHereKeepsItsName() {
        val clock = t.clocks().first()
        t.restore(clock.flat, 4249, height = 160)
        show()
        compose.onNodeWithText("Restored from backup").performScrollTo()
        compose.waitForText(t.label(clock))
        compose.onAllNodesWithText(clock.packageName, substring = true).assertCountEquals(1)
        compose.onNodeWithText("Private space widget").assertDoesNotExist()
    }

    /** After Close gaps the snackbar offers Undo, which puts every widget back where it was. */
    @Test
    fun undoAfterCloseGapsPutsThePageBack() {
        val (w, _) = placeBuiltin(WidgetSource.BATTERY)
        val (o, _) = placeBuiltin(WidgetSource.TODOS)
        widgets.moveTo(w.key, 0, 0)
        widgets.moveTo(o.key, 6, t.get(w.key)!!.heightDp + 200)
        show()
        val before = panel().map { it.key to it.topDp }
        compose.onNodeWithText("Close gaps").performClick()
        compose.waitForText("Gaps closed")
        assertNotEquals(before, panel().map { it.key to it.topDp })
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't put the page back") { panel().map { it.key to it.topDp } == before }
        compose.onNodeWithText("Gaps closed").assertDoesNotExist()
    }

    /**
     * After a drop that moved a widget the snackbar offers Undo: the widget, and the ones it pushed,
     * go back. A second change takes the first one's place: only it goes back.
     */
    @Test
    fun undoAfterAMoveTakesBackThatMoveOnly() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        // A gap above it, for Close gaps to close.
        widgets.moveTo(w.key, 0, 200)
        show()
        compose.onNodeWithText("Close gaps").performClick()
        compose.waitForText("Gaps closed")
        val packed = panel().map { it.key to (it.column to it.topDp) }
        card(label).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            repeat(10) { moveBy(Offset(width / 10f, 0f)) }
            up()
        }
        compose.waitForText("Widget moved")
        assertEquals(6, t.get(w.key)!!.column)
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't move the widget back") { t.get(w.key)!!.column == 0 }
        assertEquals(packed, panel().map { it.key to (it.column to it.topDp) })
    }

    /**
     * A screen reader's move and resize can be undone too, and take the place of the change before
     * them: Undo gives back the size, not the place that Move down changed first.
     */
    @Test
    fun undoAfterAScreenReadersChangeTakesBackThatChangeOnly() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, 0)
        show()
        val height = t.get(w.key)!!.heightDp
        card(label).act("Move down")
        compose.waitForText("Widget moved")
        val top = t.get(w.key)!!.topDp
        assertTrue("moved down: $top", top > 0)
        card(label).act("Taller")
        compose.waitForText("Widget resized")
        assertTrue(t.get(w.key)!!.heightDp > height)
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't give the size back") { t.get(w.key)!!.heightDp == height }
        assertEquals(top, t.get(w.key)!!.topDp)
    }

    /** Close gaps moves every widget up as far as it goes. */
    @Test
    fun closeGapsPacksThePage() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        val top = t.get(w.key)!!.topDp
        widgets.moveTo(w.key, t.get(w.key)!!.column, top + 400)
        compose.waitForIdle()
        val down = card(label).getUnclippedBoundsInRoot().top
        val packed = WidgetPlacement.closeGaps(widgets.widgets.value)
        compose.onNodeWithText("Close gaps").performClick()
        compose.waitForIdle()
        assertEquals(
            packed.filter(WidgetPlacement::onPage).map { it.key to it.topDp },
            widgets.widgets.value.filter(WidgetPlacement::onPage).map { it.key to it.topDp })
        assertTrue("the widget is drawn higher", card(label).getUnclippedBoundsInRoot().top < down)
        assertTrue(t.get(w.key)!!.topDp <= top)
    }

    /** A long-press lifts a widget, and a drag to the side moves it there when it is let go. */
    @Test
    fun aLongPressAndDragMovesAWidget() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, t.get(w.key)!!.topDp)
        show()
        card(label).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            // The width of the card to the side: half the page.
            repeat(10) { moveBy(Offset(width / 10f, 0f)) }
        }
        compose.waitForIdle()
        // While it is held, Remove takes the bottom bar's place.
        compose.onNodeWithTag("remove-target").assertExists()
        card(label).performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(6, t.get(w.key)!!.column)
        // Let go, it is chosen: its toolbar has a Remove of its own, and the target is gone.
        compose.onNode(isChosen()).assertExists()
        compose.onNodeWithTag("remove-target").assertDoesNotExist()
    }

    /**
     * With nothing chosen, Add widget, Close gaps and Done are in the bar at the bottom, down to the screen's
     * edge and under the frame. A chosen widget's toolbar takes the bar's place, under the frame too, and
     * the frame doesn't move or change size; the toolbar's Done gives the bar back.
     */
    @Test
    fun closeGapsAndAddWidgetAreAtTheBottom() {
        val (_, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val framed = frame()
        val bar = compose.onNodeWithTag("arrange-bar").getUnclippedBoundsInRoot()
        assertTrue("bar $bar on screen $screen", bar.top > screen.top + screen.height / 2 && bar.bottom >= screen.bottom - 1.dp)
        listOf("Close gaps", "Add widget", "Done").forEach {
            val button = compose.onNodeWithText(it).getUnclippedBoundsInRoot()
            assertTrue("$it $button in bar $bar", button.top >= bar.top && button.bottom <= bar.bottom)
            assertTrue("$it $button under the frame $framed", button.top >= framed.bottom)
        }
        choose(label)
        compose.onNodeWithTag("arrange-bar").assertDoesNotExist()
        compose.onNodeWithText("Add widget").assertDoesNotExist()
        assertEquals(framed, frame())
        val toolbar = compose.onNodeWithTag(TOOLBAR_DONE_TAG).getUnclippedBoundsInRoot()
        assertTrue("toolbar $toolbar under the frame $framed", toolbar.top >= framed.bottom)
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).performClick()
        assertEquals(framed, frame())
        compose.onNodeWithTag("arrange-bar").assertExists()
        compose.onNodeWithText("Add widget").assertExists()
    }

    /**
     * While a widget is held, Remove takes the bottom bar's place, down to the screen's edge, and the
     * frame stays where it was. Let go on it, the widget asks first; Cancel keeps it where it was.
     */
    @Test
    fun aWidgetDroppedOnRemoveAtTheBottomAsksFirst() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        val before = t.get(w.key)!!.let { it.column to it.topDp }
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val framed = frame()
        val at = card(label).getUnclippedBoundsInRoot()
        compose.onRoot().performTouchInput {
            down(Offset(((at.left + at.right) / 2).toPx(), ((at.top + at.bottom) / 2).toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, 8.dp.toPx()))
        }
        compose.waitForIdle()
        val target = compose.onNodeWithTag("remove-target").getUnclippedBoundsInRoot()
        assertTrue("Remove $target on screen $screen", target.top > screen.top + screen.height / 2 && target.bottom >= screen.bottom - 1.dp)
        compose.onNodeWithTag("arrange-bar").assertDoesNotExist()
        assertEquals(framed, frame())
        compose.onRoot().performTouchInput {
            moveTo(Offset(((target.left + target.right) / 2).toPx(), ((target.top + target.bottom) / 2).toPx()))
        }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { up() }
        compose.onNodeWithText("Remove $label?").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(before, t.get(w.key)!!.let { it.column to it.topDp })
        compose.onNodeWithTag("remove-target").assertDoesNotExist()
    }

    /**
     * A widget at the foot of a long page scrolls clear of the bar at the bottom. Lifted there, it is
     * not over Remove, which takes the bar's place: it moves as any other widget does.
     */
    @Test
    fun aWidgetAtTheFootOfThePageStaysClearOfRemove() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, 1600)
        show()
        compose.waitForIdle()
        // To the end of the page, by swipes in the frame beside the card, which is in the page's start half.
        repeat(6) {
            compose.onNodeWithTag(ARRANGE_FRAME_TAG).performTouchInput {
                swipe(Offset(width * 0.85f, height * 0.8f), Offset(width * 0.85f, height * 0.2f))
            }
        }
        compose.waitForIdle()
        val bar = compose.onNodeWithTag("arrange-bar").getUnclippedBoundsInRoot()
        val at = card(label).getUnclippedBoundsInRoot()
        assertTrue("card $at above bar $bar", at.bottom <= bar.top)
        compose.onRoot().performTouchInput {
            down(Offset(((at.left + at.right) / 2).toPx(), ((at.top + at.bottom) / 2).toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            // The width of the card to the side: half the page.
            repeat(10) { moveBy(Offset((at.right - at.left).toPx() / 10f, 0f)) }
        }
        compose.waitForIdle()
        val target = compose.onNodeWithTag("remove-target").getUnclippedBoundsInRoot()
        assertTrue("card $at above Remove $target", at.bottom <= target.top)
        compose.onRoot().performTouchInput { up() }
        compose.waitForText("Widget moved")
        compose.onNodeWithText("Remove $label?").assertDoesNotExist()
        assertEquals(6, t.get(w.key)!!.column)
    }

    /**
     * A lone widget dragged far down lands at the foot of the page as home shows it, with empty space
     * above it, not just under where it was; and home shows it there, at the bottom, with nothing scrolled.
     */
    @Test
    fun aLoneWidgetDropsAtTheFootOfThePage() {
        assumeTrue("widgets were on page 1 before the test", panel().isEmpty())
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, 0)
        widgets.chosen()
        val measured = widgets.measuredPageHeightDp
        try {
            lateinit var vm: TerminalViewModel
            compose.runOnUiThread { vm = vms.terminal(app) }
            val home = mutableStateOf(true)
            // Home lays the page out first: Arrange widgets reads how tall it shows.
            widgets.measuredPageHeightDp = 0
            compose.setContent { if (home.value) WidgetPanel(vm) else WidgetsScreen(vm, onReAdd = { _, _ -> }) }
            compose.waitFor("home didn't lay the page out") { widgets.measuredPageHeightDp > 0 }
            val shownDp = widgets.measuredPageHeightDp
            compose.runOnUiThread {
                vm.openScreen(Screen.WIDGETS)
                home.value = false
            }
            compose.waitForIdle()
            card(label).performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
                // Far below the screen: it lands at the foot, no further.
                repeat(20) { moveBy(Offset(0f, 100.dp.toPx())) }
                up()
            }
            compose.waitForText("Widget moved")
            val foot = WidgetPlacement.lowestDrop(panel(), w.key, w.heightDp, shownDp)
            assertTrue("the foot $foot is under where it was", foot > WidgetLayout.GAP_DP)
            assertEquals(0 to foot, t.get(w.key)!!.let { it.column to it.topDp })
            compose.runOnUiThread { home.value = true }
            compose.waitForIdle()
            val page = compose.onNodeWithTag("widgets-page").getUnclippedBoundsInRoot()
            val card = compose.onNodeWithTag("widget:" + WidgetSource.builtin(WidgetSource.BATTERY), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue("card $card on page $page", card.bottom <= page.bottom && card.top > page.top + page.height / 2)
            // Only the navigation bar and a step at most under it.
            assertTrue("card $card on page $page", page.bottom - card.bottom < 96.dp)
        } finally {
            widgets.measuredPageHeightDp = measured
        }
    }

    /** Dragging the chosen widget's end edge makes it wider by columns; its bottom edge, taller by 8 dp steps. */
    @Test
    fun aHandleDragResizes() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        widgets.moveTo(w.key, 0, t.get(w.key)!!.topDp)
        show()
        choose(label)
        card(label).performTouchInput {
            down(Offset(width + 4.dp.toPx(), height / 2f))
            repeat(5) { moveBy(Offset(width / 10f, 0f)) }
            up()
        }
        compose.waitForIdle()
        assertTrue("wider: ${t.get(w.key)!!.span}", t.get(w.key)!!.span in 8..10)
        val h = t.get(w.key)!!.heightDp
        // A finger's move on the screen is a larger one on the page, drawn smaller: 10 dp of the page each.
        val s = scale()
        card(label).performTouchInput {
            down(Offset(width / 2f, height + 4.dp.toPx()))
            repeat(4) { moveBy(Offset(0f, 10.dp.toPx() * s)) }
            up()
        }
        compose.waitForIdle()
        // 40 dp down, to the nearest 8 dp step.
        assertEquals((h + 40).toFloat(), t.get(w.key)!!.heightDp.toFloat(), 4f)
        compose.onNode(isChosen()).assertExists()
    }

    /**
     * The lowest widget of a full page, resized: the page makes room for the snackbar that offers
     * Undo, and the widget's bottom handle stays above it, so a second resize works while it shows.
     */
    @Test
    fun theLowestWidgetResizesAgainWhileTheSnackbarShows() {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        // Far down, below the frame: chosen as it was just placed, the page scrolls until it is at the
        // foot of the frame. A tap could not reach it there.
        widgets.moveTo(w.key, 0, 1600)
        show(fresh = true)
        compose.waitForIdle()
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertExists()
        val s = scale()
        // Its bottom handle, on the middle of its bottom edge: just under the card.
        fun drag() = card(label).performTouchInput {
            down(Offset(width / 2f, height + 2.dp.toPx()))
            repeat(4) { moveBy(Offset(0f, 4.dp.toPx() * s)) }
            up()
        }
        val h = t.get(w.key)!!.heightDp
        drag()
        compose.waitForText("Widget resized")
        compose.waitForIdle()
        val resized = t.get(w.key)!!.heightDp
        assertTrue("taller: $h to $resized", resized > h)
        val snack = compose.onNodeWithTag(ARRANGE_SNACKBAR_TAG).getUnclippedBoundsInRoot()
        assertTrue("the snackbar shows: $snack", snack.height > 0.dp)
        val at = onScreen(card(label).getUnclippedBoundsInRoot(), s)
        assertTrue("the bottom handle of $at is under the snackbar $snack", at.bottom + 2.dp <= snack.top)
        // Again, while the snackbar shows: the handle takes the touch.
        drag()
        compose.waitForIdle()
        compose.onNodeWithText("Widget resized").assertExists()
        assertTrue("taller again: $resized to ${t.get(w.key)!!.heightDp}", t.get(w.key)!!.heightDp > resized)
    }

    /**
     * In a page longer than the screen, the chosen widget stays in view as it moves: each Move down
     * scrolls it back, with its top on the screen and above the toolbar.
     */
    @Test
    fun aMovedWidgetStaysInView() {
        val clocks = t.clocks()
        assumeTrue("no clock widget on this device", clocks.isNotEmpty())
        t.allowBinding(clocks[0])
        val placed = List(5) { t.place(clocks[0]) }
        // Tall, so five of them are much longer than the screen.
        placed.forEach { widgets.resize(it.key, 300) }
        val label = t.label(clocks[0])
        show()
        compose.onAllNodes(hasClickLabel("change $label"))[0].performClick()
        compose.waitForIdle()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        repeat(placed.size - 1) { step ->
            compose.onNode(isChosen()).act("Move down")
            compose.waitForIdle()
            val card = chosenCard()
            val bar = compose.onNodeWithTag(TOOLBAR_DONE_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                "step $step: card $card, screen $screen",
                card.top >= screen.top && card.bottom > screen.top
            )
            assertTrue("step $step: card $card, toolbar $bar", card.top < bar.top)
        }
    }

    /** Remove asks first; Cancel keeps the widget, Remove deletes it and frees its id. */
    @Test
    fun removeAsksFirst() {
        val (w, label) = placeClock()
        show()
        choose(label)
        compose.onNodeWithTag(TOOLBAR_REMOVE_TAG).performClick()
        compose.onNodeWithText("Remove $label?").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Remove $label?").assertDoesNotExist()
        assertNotNull(t.get(w.key))
        compose.onNodeWithTag(TOOLBAR_REMOVE_TAG).performClick()
        compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        assertNull(t.get(w.key))
        assertFalse(w.id in t.ids())
        card(label).assertDoesNotExist()
        compose.onNodeWithTag(TOOLBAR_REMOVE_TAG).assertDoesNotExist()
    }

    /**
     * The page called [title] is in the frame: the button under it names it, or, while a widget is chosen
     * and its toolbar takes the button's place, no page beside the frame is that page.
     */
    private fun arrangingPage(title: String) {
        compose.waitForIdle()
        if (compose.onAllNodesWithTag(PAGE_OPTIONS_TAG).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(hasTestTag(PAGE_OPTIONS_TAG) and hasText(title, substring = true)).assertExists()
        } else {
            compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertExists()
            compose.onNodeWithTag("arrange-peek $title").assertDoesNotExist()
        }
    }

    /** Where [bounds] of a node in the frame show on the screen: their place, and their size scaled down. */
    private fun onScreen(bounds: androidx.compose.ui.unit.DpRect, s: Float = scale()) =
        androidx.compose.ui.unit.DpRect(bounds.left, bounds.top, bounds.left + bounds.width * s, bounds.top + bounds.height * s)

    /**
     * The frame draws home's page smaller, never larger than [ArrangeFrame.MAX_SCALE], and choosing a
     * widget doesn't move it or change its size: the toolbar sits in the room under it.
     */
    @Test
    fun choosingAWidgetLeavesTheFrameWhereItIs() {
        val (_, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        val before = frame()
        assertTrue("scale ${scale()}", scale() <= ArrangeFrame.MAX_SCALE + 0.01f && scale() >= ArrangeFrame.MIN_SCALE)
        choose(label)
        assertEquals(before, frame())
        card(label).assertExists()
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).performClick()
        assertEquals(before, frame())
    }

    /**
     * With pages beside the frame, choosing a widget, choosing another and putting the toolbar away leave
     * the screen on the page it arranges: the pager doesn't turn to the next page. On page 1, at the end
     * of the default order, and on page 2, between the card that adds a page and page 1.
     */
    @Test
    fun choosingWidgetsKeepsThePage() {
        widgets.addTo = WidgetLocation.PANEL
        val (battery, batteryLabel) = placeBuiltin(WidgetSource.BATTERY)
        val (todos, todosLabel) = placeBuiltin(WidgetSource.TODOS)
        val (shortcuts, shortcutsLabel) = placeBuiltin(WidgetSource.SHORTCUTS)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        widgets.moveToPage(shortcuts.key, second!!)
        show()
        arrangingPage("Page 1")
        val before = frame()

        fun stays(title: String, other: String) {
            assertEquals(before, frame())
            arrangingPage(title)
            compose.onNodeWithTag("arrange-peek $other").assertExists()
        }
        choose(batteryLabel)
        stays("Page 1", "Page 2")
        choose(todosLabel)
        stays("Page 1", "Page 2")
        card(todosLabel).assert(isChosen())
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).performClick()
        stays("Page 1", "Page 2")
        assertEquals(WidgetLocation.PANEL, t.get(battery.key)?.location)
        assertEquals(WidgetLocation.PANEL, t.get(todos.key)?.location)

        compose.onNodeWithTag("arrange-peek Page 2").performClick()
        arrangingPage("Page 2")
        choose(shortcutsLabel)
        stays("Page 2", "Page 1")
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).performClick()
        stays("Page 2", "Page 1")
        assertEquals(second, t.get(shortcuts.key)?.location)
    }

    /**
     * With two pages, the page beside the frame is named for a screen reader, and it is where home has it:
     * page 2 left of page 1, as the default order puts it. The chosen widget's
     * Move to… lists the other page: a tap moves it there, the screen goes with it, and the widget is
     * still chosen. A screen reader has "Move to Page 1" on it then.
     */
    @Test
    fun moveToMovesAWidgetToAnotherPage() {
        widgets.addTo = WidgetLocation.PANEL
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        assertEquals(WidgetLocation.PANEL, w.location)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        show()
        arrangingPage("Page 1")
        compose.onNodeWithTag("arrange-peek Page 2")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Page 2")))
        val beside = compose.onNodeWithTag("arrange-peek Page 2").getUnclippedBoundsInRoot()
        assertTrue("page 2 $beside left of the frame ${frame()}", beside.right <= frame().left)
        choose(label)
        compose.onNodeWithTag(MOVE_TO_TAG).performClick()
        compose.onNodeWithTag("move-to Page 1").assertDoesNotExist()
        compose.onNodeWithTag("move-to Page 2").performClick()
        compose.waitFor("the widget isn't on page 2") { t.get(w.key)?.location == second }
        arrangingPage("Page 2")
        card(label).assert(isChosen())
        val labels = card(label).fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertTrue("$labels", "Move to Page 1" in labels && "Move to Page 2" !in labels)
    }

    /**
     * A held widget over the page beside the frame, page 2 on the left as on home, lights it with "Move to
     * Page 2"; let go there, the widget moves to it, the screen goes with it, and Undo takes it back to page 1.
     */
    @Test
    fun aWidgetDroppedOnThePageBesideMovesThere() {
        widgets.addTo = WidgetLocation.PANEL
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        show(fresh = true)
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val at = onScreen(card(label).getUnclippedBoundsInRoot())
        val y = ((at.top + at.bottom) / 2)
        compose.onRoot().performTouchInput {
            down(Offset(((at.left + at.right) / 2).toPx(), y.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, 8.dp.toPx()))
            moveTo(Offset((screen.left + 8.dp).toPx(), y.toPx()))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("arrange-drop Page 2").assertExists()
        compose.onNodeWithText("Move to").assertExists()
        compose.onRoot().performTouchInput { up() }
        compose.waitFor("the widget isn't on page 2") { t.get(w.key)?.location == second }
        arrangingPage("Page 2")
        compose.onNodeWithTag("arrange-drop Page 2").assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't take it back") { t.get(w.key)?.location == WidgetLocation.PANEL }
    }

    /**
     * A held widget kept over the page beside the frame turns the pager to it after a moment, and on to
     * the next one: page 2, then page 3, left of page 1 as on home. Still held, it is let go over the
     * frame: it lands on page 3, and Undo takes it back to page 1, where it was.
     */
    @Test
    fun aHeldWidgetTurnsThePagesAndLandsOnAnyPage() {
        widgets.addTo = WidgetLocation.PANEL
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        val second = widgets.addPage()
        val third = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null && third != null)
        show(fresh = true)
        val before = t.get(w.key)!!.let { it.column to it.topDp }
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val at = onScreen(card(label).getUnclippedBoundsInRoot())
        val y = (at.top + at.bottom) / 2
        compose.onRoot().performTouchInput {
            down(Offset(((at.left + at.right) / 2).toPx(), y.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, 8.dp.toPx()))
            moveTo(Offset((screen.left + 8.dp).toPx(), y.toPx()))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("arrange-drop Page 2").assertExists()
        // Kept there: the pager turns to page 2, and page 3 is beside it.
        compose.mainClock.advanceTimeBy(ArrangeFrame.TURN_MS + 100)
        compose.waitForIdle()
        arrangingPage("Page 2")
        compose.onNodeWithTag("arrange-drop Page 3").assertExists()
        compose.mainClock.advanceTimeBy(ArrangeFrame.TURN_MS + 100)
        compose.waitForIdle()
        arrangingPage("Page 3")
        // Still held, over the frame.
        val framed = frame()
        compose.onRoot().performTouchInput {
            moveTo(Offset(((framed.left + framed.right) / 2).toPx(), ((framed.top + framed.bottom) / 3).toPx()))
        }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { up() }
        compose.waitFor("the widget isn't on page 3") { t.get(w.key)?.location == third }
        arrangingPage("Page 3")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't take it back") { t.get(w.key)?.location == WidgetLocation.PANEL }
        assertEquals(before, t.get(w.key)!!.let { it.column to it.topDp })
    }

    /**
     * An empty page's message goes up to the page's top while a widget is held, out of the finger's way:
     * held over page 2 until the pager turns to it, "Nothing on Page 2 yet" is above the frame's middle.
     * Let go beside the frame, over the card that adds a page, it lands on page 2, and the message is gone.
     */
    @Test
    fun anEmptyPagesMessageGoesUpWhileAWidgetIsHeld() {
        widgets.addTo = WidgetLocation.PANEL
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        show(fresh = true)
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val at = onScreen(card(label).getUnclippedBoundsInRoot())
        val y = (at.top + at.bottom) / 2
        compose.onRoot().performTouchInput {
            down(Offset(((at.left + at.right) / 2).toPx(), y.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, 8.dp.toPx()))
            moveTo(Offset((screen.left + 8.dp).toPx(), y.toPx()))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("arrange-drop Page 2").assertExists()
        compose.mainClock.advanceTimeBy(ArrangeFrame.TURN_MS + 100)
        compose.waitForIdle()
        arrangingPage("Page 2")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val framed = frame()
        val held = compose.onNodeWithText("Nothing on Page 2 yet").getUnclippedBoundsInRoot()
        assertTrue("held: $held in $framed", held.top >= framed.top && held.top < framed.top + framed.height / 3)
        // Over the card that adds a page, where it can't go: it lands on page 2, the page in the frame.
        compose.onRoot().performTouchInput { up() }
        compose.waitFor("the widget isn't on page 2") { t.get(w.key)?.location == second }
        arrangingPage("Page 2")
        compose.onNodeWithText("Nothing on Page 2 yet").assertDoesNotExist()
    }

    /**
     * Add page sits where home would show a new page, beyond the last one (left of it, with the default
     * order), adds one and arranges it. With nine pages it is still there; the tenth takes its place.
     */
    @Test
    fun addPageBeyondTheLastPageAddsOneUpToTen() {
        assumeTrue("there were pages before the test", widgets.pages.value.size == 1)
        repeat(WidgetPages.MAX - 2) { assertNotNull(widgets.addPage()) }
        widgets.addTo = widgets.pages.value.last().location
        show()
        arrangingPage("Page ${WidgetPages.MAX - 1}")
        val card = compose.onNodeWithTag("page-add").getUnclippedBoundsInRoot()
        assertTrue("Add page $card left of the frame ${frame()}", card.right <= frame().left)
        compose.onNodeWithTag("page-add")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("no page was added") { widgets.pages.value.size == WidgetPages.MAX }
        arrangingPage("Page ${WidgetPages.MAX}")
        compose.waitFor("Add page is still there at ten pages") {
            compose.onAllNodesWithTag("page-add").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(widgets.pages.value.last().location, widgets.addTo)
    }

    /**
     * The page's name under the frame opens its options in a sheet: a name that can't be one says why and
     * Done waits; a good one is kept, and the button shows it. From page 2 on, Remove page removes an
     * empty page at once; the only page has none.
     */
    @Test
    fun thePageOptionsNameAndRemoveAPage() {
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        val index = WidgetPages.indexOf(widgets.pages.value, second!!)
        widgets.addTo = second
        show()
        compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
        compose.onNodeWithTag("page-name").performTextReplacement("12")
        compose.onNodeWithText("A name can't be only digits").assertExists()
        compose.onNodeWithTag(PAGE_OPTIONS_DONE_TAG).assertIsNotEnabled()
        compose.onNodeWithTag("page-name").performTextReplacement("Travel")
        compose.onNodeWithTag(PAGE_OPTIONS_DONE_TAG).assertIsEnabled().performClick()
        compose.waitFor("the page isn't named Travel") { widgets.pages.value[index].name == "Travel" }
        compose.onNodeWithTag("page-name").assertDoesNotExist()
        arrangingPage("Travel")
        compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
        compose.onNodeWithText("Remove page").performScrollTo().performClick()
        compose.waitFor("the page is still there") { WidgetPages.indexOf(widgets.pages.value, second) == -1 }
        arrangingPage("Page 1")
        compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
        compose.onNodeWithTag("page-name").assertExists()
        if (widgets.pages.value.size == 1) compose.onNodeWithText("Remove page").assertDoesNotExist()
    }

    /**
     * The page options' Background row: None is chosen, a tap on a shader sets it behind the page's cards at
     * once, drawn in the frame while the sheet is open, and it is then the chosen one; None takes it away in
     * one tap. Every page keeps its own. Still shaders, so the test's clock settles.
     */
    @Test
    fun theBackgroundChoiceSetsAPagesShader() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        val index = WidgetPages.indexOf(widgets.pages.value, second!!)
        val firstBefore = widgets.pages.value[0].shader
        widgets.addTo = second
        show()
        compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
        compose.onNodeWithTag("background-none").assertIsSelected()
        // The list is read off the main thread; Paper is further along it.
        compose.waitFor("Paper isn't among the shaders", 10_000) {
            runCatching {
                compose.onNodeWithTag("background-choices").performScrollToNode(hasTestTag("background-choice paper"))
            }.isSuccess
        }
        compose.onNodeWithTag("background-choice paper").assertIsNotSelected().performClick()
        compose.waitFor("the page's shader isn't paper") { widgets.pages.value[index].shader == "paper" }
        compose.onNodeWithTag("background-choice paper").assertIsSelected()
        // None is first in the row, scrolled out of it: back to it.
        compose.onNodeWithTag("background-choices").performScrollToNode(hasTestTag("background-none"))
        compose.onNodeWithTag("background-none").assertIsNotSelected()
        compose.onNodeWithTag(FRAME_SHADER_TAG, useUnmergedTree = true).assertExists()
        assertEquals(firstBefore, widgets.pages.value[0].shader)
        compose.onNodeWithTag("background-none").performClick()
        compose.waitFor("the page still has a shader") { widgets.pages.value[index].shader == null }
        compose.onNodeWithTag("background-none").assertIsSelected()
        compose.onNodeWithTag(FRAME_SHADER_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    /**
     * The page options' Home opens here: on, home opens on this page (widgets.start is its id) and its name
     * under the frame has a house; off, home opens on the log. Without the app selector it can't be turned on.
     */
    @Test
    fun homeOpensHereChoosesThePageHomeOpensOn() {
        val second = widgets.addPage()
        assumeTrue("there are as many pages as there may be", second != null)
        widgets.addTo = second!!
        try {
            config.reset(Keys.SELECTOR_RAIL)
            show()
            compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
            compose.onNodeWithTag(PAGE_START_TAG).assertIsOff().assertIsNotEnabled()
            compose.onNodeWithText("Needs the app selector", substring = true).assertExists()
            config.set(Keys.SELECTOR_RAIL, "on")
            compose.onNodeWithTag(PAGE_START_TAG).assertIsEnabled().performClick()
            compose.waitFor("home doesn't open on page 2") { config[Keys.WIDGETS_START] == WidgetsStart.of(widgets.pages.value[1]) }
            compose.onNodeWithTag(PAGE_START_TAG).assertIsOn()
            compose.onNodeWithTag(PAGE_OPTIONS_DONE_TAG).performClick()
            compose.onNode(hasTestTag(PAGE_OPTIONS_TAG) and hasContentDescription("Home opens here", substring = true)).assertExists()
            compose.onNodeWithTag(PAGE_OPTIONS_TAG).performClick()
            compose.onNodeWithTag(PAGE_START_TAG).performClick()
            compose.waitFor("home still opens on page 2") { config[Keys.WIDGETS_START] == WidgetsStart.OFF }
            compose.onNodeWithTag(PAGE_START_TAG).assertIsOff()
        } finally {
            config.reset(Keys.WIDGETS_START)
            config.reset(Keys.SELECTOR_RAIL)
        }
    }

    /** Back puts the toolbar away before it leaves the screen. */
    @Test
    fun backPutsTheToolbarAwayBeforeLeaving() {
        val (_, label) = placeClock()
        val vm = show()
        choose(label)
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag(TOOLBAR_DONE_TAG).assertDoesNotExist()
        compose.onNode(isChosen()).assertDoesNotExist()
        compose.onNodeWithText("Add widget").assertExists()
        assertEquals(Screen.WIDGETS, vm.screen.value)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(Screen.TERMINAL, vm.screen.value) }
    }

    /**
     * A widget whose id Android no longer has says it's unavailable, and a tap still reaches its
     * controls. What the card shows is drawn, not read out: a screen reader hears its name once.
     */
    @Test
    fun anUnavailableWidgetSaysSoAndCanStillBeChanged() {
        val clock = t.clocks().first()
        // An id given out and never bound, as one whose app took it back.
        val id = widgets.allocate()
        widgets.place(id, clock.info)
        val fallback = clock.flat.substringAfterLast('.')
        show()
        compose.onNodeWithText("Widget unavailable").assertDoesNotExist()
        // Named by its provider's class, with no app to ask for a name.
        card(fallback).assertExists()
        compose.onNodeWithText(fallback).assertDoesNotExist()
        card(fallback).performClick()
        val placed = t.get("w$id")!!
        compose.onNodeWithText(WidgetLayout.sizeLine(placed.span, placed.heightDp)).assertExists()
        // In the toolbar.
        compose.onAllNodesWithText(fallback).assertCountEquals(1)
    }

    /**
     * A screen reader stops once on each card, on its name: an app widget's own view, and its
     * buttons, are hidden from it here.
     */
    @Test
    fun anAppWidgetsButtonsAreHiddenFromAScreenReader() {
        val (w, label) = placeClock()
        show()
        compose.waitForIdle()
        card(label).assertExists()
        fun hosted(): android.view.View? = compose.runOnUiThread {
            fun find(v: android.view.View): android.view.View? = when {
                v is android.appwidget.AppWidgetHostView && v.appWidgetId == w.id -> v
                v is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
                else -> null
            }
            find(compose.activity.window.decorView)
        }
        assertEquals(
            android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
            checkNotNull(hosted()) { "the clock's view isn't shown" }.importantForAccessibility
        )
    }

    /** A widget restored from a backup waits under "Restored from backup"; Add again hands it to the add flow. */
    @Test
    fun aRestoredWidgetIsAddedAgainInOneTap() {
        val clock = t.clocks().first()
        val pending = t.restore(clock.flat, clock.serial, height = 160)
        var readded: Pair<ProviderEntry, PlacedWidget>? = null
        show { e, w -> readded = e to w }
        compose.onNodeWithText("Restored from backup").performScrollTo()
        compose.onNodeWithText("Full width · 160 dp tall").assertExists()
        compose.onNodeWithText(t.label(clock)).assertExists()
        compose.onNodeWithText("Add again").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(clock.flat, readded?.first?.flat)
            assertEquals(pending.key, readded?.second?.key)
        }
    }

    /** One whose app isn't installed can't be added again, only forgotten. */
    @Test
    fun aRestoredWidgetWhoseAppIsGoneCanOnlyBeForgotten() {
        val serial = widgets.serialOf(android.os.Process.myUserHandle())
        val pending = t.restore("com.example.kolahal.gone/.ClockWidget", serial, height = 120)
        show()
        compose.onNodeWithText("App not installed").performScrollTo()
        compose.onNodeWithText("Add again").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Forget").performClick()
        compose.waitForIdle()
        assertNull(t.get(pending.key))
        compose.onNodeWithText("App not installed").assertDoesNotExist()
        compose.onNodeWithText("Restored from backup").assertDoesNotExist()
    }

    /** A chosen widget's toolbar comes up from the foot, with Android's animations on: a frame in, it is lower than at rest. */
    @Test
    fun theToolbarComesUpFromTheFoot() = withAnimations {
        val (_, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        card(label).performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        val during = compose.onNodeWithTag(TOOLBAR_DONE_TAG).getUnclippedBoundsInRoot().top
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = compose.onNodeWithTag(TOOLBAR_DONE_TAG).getUnclippedBoundsInRoot().top
        assertTrue("on its way up: $during, at rest $after", during > after + 4.dp)
        compose.onNodeWithTag("arrange-bar").assertDoesNotExist()
    }

    /** After Close gaps, with Android's animations on, a widget slides up to its new place rather than jumping there. */
    @Test
    fun closeGapsSlidesTheWidgetsUp() = withAnimations {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        widgets.moveTo(w.key, t.get(w.key)!!.column, t.get(w.key)!!.topDp + 400)
        compose.waitForIdle()
        val down = card(label).getUnclippedBoundsInRoot().top
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Close gaps").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        val during = card(label).getUnclippedBoundsInRoot().top
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val up = card(label).getUnclippedBoundsInRoot().top
        assertTrue("it ends higher: $up, from $down", up < down - 8.dp)
        assertTrue("on its way: $during, between $down and $up", during > up + 4.dp && during <= down)
    }

    /** A widget removed, with Android's animations on, fades out where it was for a moment, then it is gone. */
    @Test
    fun aRemovedWidgetFadesOut() = withAnimations {
        val (w, label) = placeBuiltin(WidgetSource.BATTERY)
        show()
        choose(label)
        compose.onNodeWithTag(TOOLBAR_REMOVE_TAG).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertNull(t.get(w.key))
        // Its name is gone with it: any card on the page.
        val cards = SemanticsMatcher("a card") { it.config.getOrNull(SemanticsActions.OnClick)?.label?.startsWith("change ") == true }
        assertEquals(1, compose.onAllNodes(cards).fetchSemanticsNodes().size)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(cards).fetchSemanticsNodes().size)
    }
}
