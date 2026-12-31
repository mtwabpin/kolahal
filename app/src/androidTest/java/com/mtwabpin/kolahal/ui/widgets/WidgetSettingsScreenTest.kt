// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.forms.formFieldTag
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.AlbumArt
import com.mtwabpin.kolahal.widgets.CardScenes
import com.mtwabpin.kolahal.widgets.MediaArt
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetPages
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetShape
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The settings page of one of Kolahal's own cards: Settings in the chosen card's toolbar in Arrange
 * widgets opens it, and Back returns there with the card still chosen. A script widget's options are
 * there (a further widget's values are its own, the first widget's are the script's, and a saved
 * value runs that widget again), and the card's color, shape and what shows, kept for that card.
 */
@RunWith(AndroidJUnit4::class)
class WidgetSettingsScreenTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val t = TestScriptWidgets("wopts")
    private val options = ScriptOptions(app)

    /** Not a first run: right after an install, the welcome tour would open over the screens a moment after the view model starts. */
    @Before
    fun setUp() {
        app.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
    }

    @After
    fun tearDown() = t.close()

    private val title = "Wopts Weather"
    private val code =
        "-- @title $title\n-- @widget stat 2x1\n-- @option city London The city to show\nwidget.show{ value = options.city }"
    private val declared = ScriptMeta.options(code)

    /**
     * A view model on the Widgets screen that has read [scripts], and the screens as home draws them:
     * Arrange widgets, and a card's settings page once it opens. [height], when given, is the screens'
     * height, as on a short wide screen.
     */
    private fun show(vararg scripts: Script, height: Dp? = null): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.WIDGETS)
        }
        waitUntil("the view model hasn't read the scripts") {
            vm.widgetScripts.value?.keys?.containsAll(
                scripts.map { it.name }) == true
        }
        compose.setContent {
            // Each screen keeps what it saved while another is open, as home's screens do.
            val saved = rememberSaveableStateHolder()
            val screen = vm.screen.collectAsState().value
            // A given height is the window's too, as the page asks for it on a phone on its side.
            val window = LocalWindowInfo.current
            val size = with(LocalDensity.current) { height?.let { IntSize(window.containerSize.width, it.roundToPx()) } }
            val shown = remember(size) {
                if (size == null) window else object : WindowInfo {
                    override val isWindowFocused: Boolean get() = window.isWindowFocused
                    override val containerSize: IntSize get() = size
                }
            }
            CompositionLocalProvider(LocalWindowInfo provides shown) {
                Box(if (height != null) Modifier.height(height) else Modifier) {
                    saved.SaveableStateProvider(screen.name) {
                        if (screen == Screen.WIDGET_SETTINGS) WidgetSettingsScreen(vm)
                        else WidgetsScreen(vm) { _, _ -> }
                    }
                }
            }
        }
        return vm
    }

    /** Chooses the widget the screen calls [name], as a tap on its card does, and opens its settings page. */
    private fun open(vm: TerminalViewModel, name: String) {
        compose.waitForNode(hasClickLabel("change $name"))
        compose.onAllNodes(hasClickLabel("change $name")).onFirst().performClick()
        compose.onNodeWithTag("widget-settings").performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGET_SETTINGS, vm.screen.value) }
        compose.onNodeWithTag("widget-preview").assertExists()
    }

    private fun back() {
        compose.pressBack()
        compose.waitForIdle()
    }

    /**
     * Places Kolahal's own card [id] at [size], with nothing chosen for it yet: one already on the page,
     * as a stopped run leaves it, is taken away first.
     */
    private fun placeFresh(id: String, size: WidgetSize) {
        val source = WidgetSource.builtin(id)
        t.host.widgets.value.firstOrNull { it.source == source }?.let { t.host.remove(it.key) }
        assertTrue("the ${WidgetSource.builtinTitle(id)} card wasn't placed", t.host.placeBuiltin(id, size))
    }

    private fun inDialog(text: String) =
        compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    /** The value the widget [ref] shows, or null. */
    private fun value(ref: WidgetRef) = (t.stored(ref).spec as? WidgetSpec.Stat)?.value

    private fun city(value: String) = hasTestTag("option city") and hasText(value)

    /** A value set on a further widget's page is for that widget only, and its card is filled again with it. */
    @Test
    fun aFurtherWidgetHasOptionsOfItsOwn() {
        val s = t.place(t.create("-weather", code))
        val first = WidgetRef(s.name)
        val second = t.placeAnother(s)
        assertEquals("London", value(second))
        val vm = show(s)

        // The second widget is named by its script's title and its id.
        open(vm, "$title 2")
        compose.waitForText(WidgetOptionWords.WIDGET)

        // It follows the script's value until one is set for it.
        compose.onNode(city("London")).performClick()
        compose.onNodeWithText("city for $title 2").assertExists()
        inDialog("Reset").assertDoesNotExist()
        compose.onNodeWithTag("option-value").performTextReplacement("Tokyo")
        inDialog("Save").performClick()
        compose.waitFor("the widget's own value isn't stored") {
            options.values(s.name, declared, "2")["city"] == "Tokyo"
        }
        assertEquals(setOf("city"), options.changed(s.name, declared, "2"))
        // The script's own value is as it was.
        assertEquals("London", options.values(s.name, declared)["city"])
        assertEquals(emptySet<String>(), options.changed(s.name, declared))
        compose.waitForNode(city("Tokyo"))
        // The saved value asked for one run of that widget, and only of that one.
        waitUntil("the second widget wasn't filled again with its own value", 30_000) { value(second) == "Tokyo" }
        assertEquals("London", value(first))

        // Reset takes the widget's own value away: it follows the script again.
        compose.onNode(city("Tokyo")).performClick()
        inDialog("Reset").performClick()
        compose.waitFor("the widget's own value isn't gone") {
            options.changed(s.name, declared, "2").isEmpty()
        }
        compose.waitForNode(city("London"))
        waitUntil("the second widget wasn't filled again with the script's value", 30_000) {
            value(second) == "London"
        }
    }

    /**
     * A further widget's dialog names what Reset gives it: the script's own value (Tokyo), not the
     * declared default (London), which the first widget's dialog names.
     */
    @Test
    fun aFurtherWidgetsDialogNamesTheScriptsValue() {
        val s = t.place(t.create("-weather", code))
        t.placeAnother(s)
        options.set(s.name, "city", "Tokyo")
        val vm = show(s)

        open(vm, "$title 2")
        compose.waitForNode(city("Tokyo"))
        compose.onNode(city("Tokyo")).performClick()
        compose.waitForNode(hasText("${WidgetOptionWords.SCRIPTS_VALUE}: Tokyo") and hasAnyAncestor(isDialog()))
        inDialog("Default: London").assertDoesNotExist()
        inDialog("Cancel").performClick()
        back()

        open(vm, title)
        compose.waitForNode(city("Tokyo"))
        compose.onNode(city("Tokyo")).performClick()
        inDialog("Default: London").assertExists()
    }

    /**
     * An option that is a number has a form's box: it says what is wrong, and Save waits until it is right. A value from
     * before the plugin asked for a number is still there: the row says that it isn't used, and the box starts with it.
     */
    @Test
    fun anOptionThatIsANumberIsCheckedAndKeepsWhatWasSet() {
        val s = t.place(
            t.create("-goal", "-- @title $title\n-- @widget stat 2x1\n-- @option goal 8 [number 0..20 glasses] What you aim for\nwidget.show{ value = options.goal }")
        )
        val declared = ScriptMeta.options(s.code)
        options.set(s.name, "goal", "8 a day")
        val vm = show(s)
        open(vm, title)

        val row = hasTestTag("option goal")
        compose.waitForNode(row and hasText("“8 a day” isn't used", substring = true))
        compose.onNode(row and hasText("8 glasses")).performScrollTo().performClick()
        val box = compose.onNodeWithTag(formFieldTag("goal"))
        box.assert(hasText("8 a day"))
        inDialog("Not a number").assertExists()
        inDialog("Save").assertIsNotEnabled()
        box.performTextReplacement("21")
        inDialog("From 0 to 20").assertExists()
        inDialog("Save").assertIsNotEnabled()
        box.performTextReplacement("12")
        inDialog("Save").assertIsEnabled().performClick()
        compose.waitFor("the number isn't stored") { options.values(s.name, declared)["goal"] == "12" }
        compose.waitForNode(row and hasText("12 glasses"))
        compose.onAllNodesWithText("isn't used", substring = true).assertCountEquals(0)
    }

    /** An option that is an app opens the list of apps at once, and a tap on one saves it: its package is stored, its name shows. */
    @Test
    fun anOptionThatIsAnAppIsPickedFromTheList() {
        val s = t.place(
            t.create("-app", "-- @title $title\n-- @widget stat 2x1\n-- @option app \"\" [app] The app it counts\nwidget.show{ value = #options.app }")
        )
        val declared = ScriptMeta.options(s.code)
        val vm = show(s)
        waitUntil("the app list is empty") { vm.apps.value.any { !it.hidden } }
        val picked = vm.apps.value.filterNot { it.hidden }.distinctBy { it.pkg }.minBy { it.label.lowercase() }
        open(vm, title)

        compose.onNodeWithTag("option app").performScrollTo().performClick()
        inDialog("Reset").assertDoesNotExist()
        compose.onAllNodes(hasText(picked.label) and hasClickAction() and hasAnyAncestor(isDialog())).onFirst().performClick()
        compose.waitFor("the app isn't stored") { options.values(s.name, declared)["app"] == picked.pkg }
        compose.waitForNode(hasTestTag("option app") and hasText(picked.label))
        compose.onNodeWithTag("option app").performClick()
        inDialog("Reset").performClick()
        compose.waitFor("the app is still stored") { options.changed(s.name, declared).isEmpty() }
    }

    /**
     * The first widget's page shows the script's own options, and a value set there is the script's.
     * Every widget that reads the script's value is filled again: the first, and a further one that
     * follows the script. A further widget with a value of its own keeps showing its own. A script
     * with no option has no This card group; Back returns to Arrange widgets with the card still chosen.
     */
    @Test
    fun theFirstWidgetHasTheScriptsOptions() {
        val s = t.place(t.create("-weather", code))
        val first = WidgetRef(s.name)
        val follows = t.placeAnother(s)
        val own = t.placeAnother(s)
        options.set(s.name, "city", "Tokyo", own.id)
        t.refresh(s, own)
        assertEquals(listOf("London", "London", "Tokyo"), listOf(first, follows, own).map(::value))
        val ownTried = t.stored(own).triedAt
        val plain = t.place(
            t.create("-plain", "-- @title Wopts Plain\n-- @widget stat 2x1\nwidget.show{ value = 1 }")
        )
        val vm = show(s, plain)

        // A widget whose script declares no option starts with Color: no group for options.
        open(vm, "Wopts Plain")
        compose.waitForText("Color")
        listOf("widget-options", "option city").forEach { tag ->
            assertTrue(tag, compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty())
        }
        back()
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
        compose.onNode(isSelected() and hasClickLabel("change Wopts Plain")).assertExists()

        open(vm, title)
        compose.waitForText(WidgetOptionWords.SCRIPT)
        compose.onNode(city("London")).performClick()
        compose.onNodeWithText("city for $title").assertExists()
        compose.onNodeWithTag("option-value").performTextReplacement("Paris")
        inDialog("Save").performClick()
        compose.waitFor("the script's value isn't stored") {
            options.values(s.name, declared)["city"] == "Paris"
        }
        assertEquals(setOf("city"), options.changed(s.name, declared))
        waitUntil("the first widget wasn't filled again", 30_000) { value(first) == "Paris" }
        waitUntil("the widget that follows the script wasn't filled again", 30_000) { value(follows) == "Paris" }
        // The widget with its own value reads nothing that changed: it got no run.
        assertTrue("the queue didn't empty", t.runEnded(s.id))
        assertEquals("Tokyo", value(own))
        assertEquals(ownTried, t.stored(own).triedAt)
    }

    /**
     * A tap on a color, on a shape (in the Shape look) and on a part's switch keeps it for that card
     * at once; Reset to default takes them all away and leaves the look. Undo, in the snackbar
     * that follows, puts them all back.
     */
    @Test
    fun colorShapeAndWhatShowsAreKeptAndReset() {
        val s = t.place(
            t.create(
                "-air",
                "-- @title Wopts Air\n-- @widget stat 2x2\nwidget.show{ value = 118, label = \"AQI\", icon = \"sun\" }"
            )
        )
        val key = t.key(s.name)
        t.host.setLook(key, WidgetLook.SHAPE)
        val vm = show(s)
        open(vm, "Wopts Air")
        compose.onNodeWithTag("reset-own").assertDoesNotExist()

        // Default (its own color) is chosen until another is.
        compose.onNodeWithTag("color own").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("color link").performScrollTo().performClick()
        compose.waitFor("the color isn't kept") { t.entry(s.name)?.color == ColorRole.LINK }
        compose.onNodeWithTag("color link").assertIsSelected()

        // In the Shape look, a stat has every shape; its own is a 12-sided cookie.
        compose.onNodeWithTag("shape own").performScrollTo().assertIsSelected()
        WidgetShape.entries.filter { it != WidgetShape.COOKIE12 }
            .forEach { compose.onNodeWithTag("shape ${it.id}").assertExists() }
        compose.onNodeWithTag("shape clover8").performScrollTo().performClick()
        compose.waitFor("the shape isn't kept") { t.entry(s.name)?.shape == WidgetShape.CLOVER8 }

        // It has a name and an icon to hide.
        compose.waitForNode(hasTestTag("part ${WidgetParts.ICON}"))
        compose.onNodeWithTag("part ${WidgetParts.ICON}").performScrollTo().assertIsOn().performClick()
        compose.waitFor("the icon isn't hidden") { t.entry(s.name)?.hidden == setOf(WidgetParts.ICON) }
        compose.onNodeWithTag("part ${WidgetParts.ICON}").assertIsOff()
        compose.onNodeWithTag("part ${WidgetParts.NAME}").performScrollTo().performClick()
        compose.waitFor("the name isn't hidden") {
            t.entry(s.name)?.hidden == setOf(WidgetParts.ICON, WidgetParts.NAME)
        }

        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't give the card its own") {
            t.entry(s.name)?.let { it.color == null && it.shape == null && it.hidden.isEmpty() } == true
        }
        assertEquals(WidgetLook.SHAPE, t.entry(s.name)?.look)
        compose.onNodeWithTag("color own").assertIsSelected()

        compose.waitForText(WidgetSettingsWords.resetDone("Wopts Air"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't put back the color, the shape and the hidden parts") {
            t.entry(s.name)?.let {
                it.color == ColorRole.LINK && it.shape == WidgetShape.CLOVER8 &&
                    it.hidden == setOf(WidgetParts.ICON, WidgetParts.NAME)
            } == true
        }
        compose.onNodeWithTag("color link").performScrollTo().assertIsSelected()
    }

    /**
     * A page just added in Arrange widgets, still empty, stays while a card's settings page is open:
     * the person hasn't left Arrange widgets, and Back finds the page there.
     */
    @Test
    fun anEmptyPageStaysWhileACardsPageIsOpen() {
        val before = t.host.pages.value.size
        // Add page is beside page 1 then.
        assumeTrue("there were pages before the test", before == 1)
        t.host.addTo = WidgetLocation.PANEL
        val s = t.place(
            t.create("-pages", "-- @title Wopts Pages\n-- @widget stat 2x1\nwidget.show{ value = 4 }")
        )
        val vm = show(s)
        try {
            compose.waitForNode(hasClickLabel("change Wopts Pages"))
            compose.onNodeWithTag("page-add").performSemanticsAction(SemanticsActions.OnClick)
            compose.waitFor("no page was added") { t.host.pages.value.size == before + 1 }
            val added = WidgetPages.title(t.host.pages.value, before)
            // The screen goes to the page added first: then page 1 is beside it.
            compose.waitForNode(hasTestTag(PAGE_OPTIONS_TAG) and hasText(added, substring = true))
            compose.onNodeWithTag("arrange-peek ${WidgetPages.title(t.host.pages.value, 0)}").performSemanticsAction(SemanticsActions.OnClick)

            open(vm, "Wopts Pages")
            assertEquals(before + 1, t.host.pages.value.size)
            back()
            compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
            assertEquals(before + 1, t.host.pages.value.size)
            compose.onNodeWithTag("arrange-peek $added").assertExists()
        } finally {
            t.host.addTo = WidgetLocation.PANEL
            t.host.pages.value.drop(before).forEach { t.host.removePage(it.location) }
        }
    }

    /**
     * A card's page opens at its top, also after another card's page was left scrolled to its end. The
     * screens keep what they saved while another is open, as home's do: a saved scroll position would come back.
     */
    @Test
    fun aCardsPageOpensAtItsTop() {
        fun shaped(suffix: String, title: String): Script {
            val s = t.place(t.create(suffix, "-- @title $title\n-- @widget stat 2x2\nwidget.show{ value = 118, label = \"AQI\", icon = \"sun\" }"))
            t.host.setLook(t.entry(s.name)!!.key, WidgetLook.SHAPE)
            // With a color of its own the page has Reset to default at its end.
            t.host.setColor(t.entry(s.name)!!.key, ColorRole.LINK)
            return s
        }
        val vm = show(shaped("-air", "Wopts Air"), shaped("-rain", "Wopts Rain"))
        fun scrolledBy() = compose.onNodeWithTag("widget-settings-list").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

        open(vm, "Wopts Air")
        assertEquals(0f, scrolledBy())
        compose.onNodeWithText(WidgetSettingsWords.RESET).performScrollTo()
        compose.waitForIdle()
        assertTrue("the page is too short to scroll on this screen", scrolledBy() > 0f)
        back()
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }

        open(vm, "Wopts Rain")
        assertEquals(0f, scrolledBy())
    }

    /**
     * The Now playing card has Album art under What shows: None at first, then Play button and
     * Background, each one tap, kept for that card. Reset gives None again, and Undo the choice before.
     */
    @Test
    fun nowPlayingHasAlbumArt() {
        placeFresh(WidgetSource.MEDIA, WidgetSize.S4X2)
        val key = "s:" + WidgetSource.builtin(WidgetSource.MEDIA)
        fun art() = t.host.widgets.value.firstOrNull { it.key == key }?.art
        fun choice(a: AlbumArt) = compose.onNodeWithTag("$ALBUM_ART_TAG ${a.id}")
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.MEDIA)!!)
        compose.onNodeWithText(MediaArt.LABEL).performScrollTo().assertExists()
        compose.onNodeWithText(MediaArt.DETAIL).assertExists()
        choice(AlbumArt.NONE).performScrollTo().assertIsOn()
        choice(AlbumArt.BUTTON).assertIsOff()
        choice(AlbumArt.BACKGROUND).assertIsOff()
        assertEquals(AlbumArt.NONE, art())
        compose.onNodeWithTag("reset-own").assertDoesNotExist()

        for (a in listOf(AlbumArt.BUTTON, AlbumArt.BACKGROUND, AlbumArt.NONE)) {
            choice(a).performScrollTo().performClick()
            compose.waitFor("album art ${a.id} isn't kept") { art() == a }
            choice(a).assertIsOn()
            (AlbumArt.entries - a).forEach { choice(it).assertIsOff() }
        }

        choice(AlbumArt.BUTTON).performScrollTo().performClick()
        compose.waitFor("album art Play button isn't kept") { art() == AlbumArt.BUTTON }
        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't give album art None") { art() == AlbumArt.NONE }
        choice(AlbumArt.NONE).performScrollTo().assertIsOn()
        compose.waitForText(WidgetSettingsWords.resetDone(WidgetSource.builtinTitle(WidgetSource.MEDIA)!!))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't give album art Play button again") { art() == AlbumArt.BUTTON }
    }

    /**
     * Last updated: a script's card has it under What shows, off until turned on. On, the card above
     * says when its content was set; Reset turns it off, and Undo on again. At 1×1 a line under it
     * says the card leaves it out. One of Kolahal's own cards reads live data, and has none.
     */
    @Test
    fun lastUpdatedIsOfferedOnAScriptsCard() {
        val s = t.place(
            t.create(
                "-match",
                "-- @title Wopts Match\n-- @widget versus 4x1\nwidget.show{ kind = \"versus\", score = \"2–1\", badge = \"67'\", sides = { { name = \"Harbor\" }, { name = \"Ridge\" } } }"
            )
        )
        val tiny = t.place(t.create("-tiny", "-- @title Wopts Tiny\n-- @widget stat 1x1\nwidget.show{ value = 42 }"))
        val vm = show(s, tiny)
        open(vm, "Wopts Match")
        val part = "part ${WidgetParts.UPDATED}"
        compose.onNodeWithTag(part).performScrollTo().assertIsOff()
        compose.onNodeWithText(WidgetParts.label(WidgetParts.UPDATED)).assertExists()
        compose.onNodeWithText(WidgetParts.detail(WidgetParts.UPDATED)).assertExists()
        compose.onNodeWithTag("reset-own").assertDoesNotExist()

        compose.onNodeWithTag(part).performScrollTo().performClick()
        compose.waitFor("Last updated isn't kept") { t.entry(s.name)?.shown == setOf(WidgetParts.UPDATED) }
        compose.onNodeWithTag(part).assertIsOn()
        assertTrue(t.entry(s.name)!!.hidden.isEmpty())
        // The card above says when its content was set, a versus card at 4×1 too.
        compose.waitForNode(hasText("Updated ", substring = true) and hasAnyAncestor(hasTestTag("widget-preview")))

        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't turn Last updated off") { t.entry(s.name)?.shown?.isEmpty() == true }
        compose.onNodeWithTag(part).performScrollTo().assertIsOff()
        compose.waitForText(WidgetSettingsWords.resetDone("Wopts Match"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't turn Last updated on again") { t.entry(s.name)?.shown == setOf(WidgetParts.UPDATED) }

        // A 1×1 card has no room for it: the switch says so.
        back()
        open(vm, "Wopts Tiny")
        compose.onNodeWithTag(part).performScrollTo()
        compose.waitForNode(hasText("Not at 1×1", substring = true))
        back()

        // One of Kolahal's own: no Last updated.
        placeFresh(WidgetSource.BATTERY, WidgetSize.S2X1)
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        compose.waitForNode(hasTestTag("part ${WidgetParts.NAME}"))
        compose.onNodeWithTag(part).assertDoesNotExist()
    }

    /**
     * Card, on a picture's page: off, the card above is its picture alone, and the other parts and the scene go with the
     * card. It counts for this widget only, also beside another of the same plugin's kind. Reset brings the card back.
     */
    @Test
    fun aPictureHidesItsCardOnItsOwnPage() {
        fun comic(name: String, title: String) = t.place(
            t.create(name, "-- @title $title\n-- @uses internet\n-- @connects example.com\n-- @widget image 4x2\nwidget.show{ kind = \"image\", image = \"https://example.com/$name.png\", alt = \"A comic\", caption = \"Monday\" }")
        )
        val s = comic("-comic", "Wopts Comic")
        val other = comic("-other", "Wopts Other")
        val vm = show(s, other)
        open(vm, "Wopts Comic")
        val card = "part ${WidgetParts.CARD}"
        val rest = listOf(WidgetParts.NAME, WidgetParts.UPDATED).map { "part $it" }
        compose.waitForNode(hasTestTag(card))
        rest.forEach { compose.onNodeWithTag(it).assertExists() }
        val caption = hasText("Monday") and hasAnyAncestor(hasTestTag("widget-preview"))
        compose.waitForNode(caption)
        compose.onNodeWithTag(card).performScrollTo().assertIsOn().performClick()
        compose.waitFor("the card isn't hidden") { t.entry(s.name)?.hidden == setOf(WidgetParts.CARD) }
        compose.onNodeWithTag(card).assertIsOff()
        compose.waitFor("the card above keeps its caption") { compose.onAllNodes(caption).fetchSemanticsNodes().isEmpty() }
        rest.forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
        assertTrue(t.entry(other.name)!!.hidden.isEmpty())

        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't bring the card back") { t.entry(s.name)?.hidden?.isEmpty() == true }
        compose.onNodeWithTag(card).performScrollTo().assertIsOn()
        compose.waitForNode(caption)
        rest.forEach { compose.onNodeWithTag(it).assertExists() }
    }

    /** Out of the Shape look, the page has no shapes; Back returns to Arrange widgets. */
    @Test
    fun noShapesOutOfTheShapeLook() {
        val s = t.place(
            t.create("-plainlook", "-- @title Wopts Look\n-- @widget stat 2x1\nwidget.show{ value = 3 }")
        )
        val vm = show(s)
        open(vm, "Wopts Look")
        compose.onNodeWithTag("colors").assertExists()
        compose.onNodeWithTag("shapes").assertDoesNotExist()
        assertNull(t.entry(s.name)?.shape)
        // Album art is the Now playing card's alone.
        compose.onNodeWithTag(ALBUM_ART_TAG).assertDoesNotExist()
        // The Agenda's days are its own.
        compose.onNodeWithTag("days 14").assertDoesNotExist()
        back()
        compose.runOnIdle { assertEquals(Screen.WIDGETS, vm.screen.value) }
    }

    /**
     * Scene, last under What shows: None at first. A tap opens the choice, with each scene; a tap on
     * one keeps it for that card and closes it. In the Split look the row says why no scene shows.
     * Reset takes it away, and Undo puts it back.
     */
    @Test
    fun aCardHasAScene() {
        val s = t.place(
            t.create("-scene", "-- @title Wopts Scene\n-- @widget list 4x2\nwidget.show{ kind = \"list\", items = { { title = \"Keyboard\", trailing = \"Today\" }, { title = \"Books\", trailing = \"Mon\" } } }")
        )
        val key = t.key(s.name)
        val vm = show(s)
        open(vm, "Wopts Scene")
        compose.onNodeWithTag(SCENE_ROW_TAG).performScrollTo().assertExists()
        compose.onNode(hasTestTag(SCENE_ROW_TAG) and hasText(CardScenes.NONE_LABEL, substring = true)).assertExists()

        compose.onNodeWithTag(SCENE_ROW_TAG).performClick()
        compose.onNodeWithTag("scene own").assertIsSelected()
        // Each installed shader that suits a card is a choice, once they are read.
        compose.waitFor("pond is no choice") {
            runCatching { compose.onNodeWithTag("scene-choices").performScrollToNode(hasTestTag("scene pond")) }.isSuccess
        }
        compose.onNodeWithTag("scene pond").performClick()
        compose.waitFor("the scene isn't kept") { t.entry(s.name)?.scene == "pond" }
        compose.onNodeWithTag("scene-choices").assertDoesNotExist()
        compose.onNode(hasTestTag(SCENE_ROW_TAG) and hasText("Pond", substring = true)).assertExists()

        // Split keeps its tiles: the rows say why.
        compose.runOnUiThread { t.host.setLook(key, WidgetLook.SPLIT) }
        compose.waitForNode(hasText(CardScenes.why(WidgetLook.SPLIT)!!, substring = true))

        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't take the scene away") {
            t.entry(s.name)?.scene == null
        }
        compose.waitForText(WidgetSettingsWords.resetDone("Wopts Scene"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't put the scene back") {
            t.entry(s.name)?.scene == "pond"
        }
    }

    /**
     * The Agenda card's page has its days, 14 at first; a tap keeps another count with the card.
     * Reset gives it 14 again, and Undo puts the count back.
     */
    @Test
    fun theAgendaHasItsDaysOnItsPage() {
        placeFresh(WidgetSource.AGENDA, WidgetSize.S4X2)
        val agenda = WidgetSource.builtin(WidgetSource.AGENDA)
        fun days() = t.host.widgets.value.firstOrNull { it.source == agenda }?.days
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.AGENDA)!!)
        listOf("1", "3", "7", "14").forEach { compose.onNodeWithTag("days $it").performScrollTo().assertExists() }
        compose.onNodeWithTag("days 14").assertIsSelected()
        compose.onNodeWithTag("days 7").performClick()
        compose.waitFor("the days aren't kept with the card") { days() == 7 }
        compose.onNodeWithTag("days 7").assertIsSelected()
        // A scene as on every card.
        compose.onNodeWithTag(SCENE_ROW_TAG).performScrollTo().assertExists()

        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't give the card 14 days") { days() == null }
        compose.onNodeWithTag("days 14").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't put the days back") { days() == 7 }
    }

    /**
     * An Agenda card shows reminders and todos, and its page has the switch. Turned off, Reset turns it
     * on again; a new card with nothing changed has no Reset.
     */
    @Test
    fun theAgendaHasRemindersAndTodosOnItsPage() {
        placeFresh(WidgetSource.AGENDA, WidgetSize.S4X2)
        val agenda = WidgetSource.builtin(WidgetSource.AGENDA)
        fun hidden() = t.host.widgets.value.firstOrNull { it.source == agenda }?.hidden
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.AGENDA)!!)
        val part = "part ${WidgetParts.PLANS}"
        compose.waitForNode(hasTestTag(part))
        compose.onNodeWithTag("reset-own").assertDoesNotExist()
        compose.onNodeWithTag(part).performScrollTo().assertIsOn().performClick()
        compose.waitFor("Reminders and todos aren't off") { hidden() == setOf(WidgetParts.PLANS) }
        compose.onNodeWithTag(part).assertIsOff()
        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't turn them on again") { hidden() == emptySet<String>() }
    }

    /**
     * The Todos card's page has Tag: All at first, then each tag on a todo; a tap keeps one with the
     * card. Reset gives it All again, and Undo puts the tag back.
     */
    @Test
    fun theTodosCardHasItsTagOnItsPage() {
        placeFresh(WidgetSource.TODOS, WidgetSize.S4X2)
        val store = com.mtwabpin.kolahal.productivity.TodoStore.get(app)
        val id = store.add("wtagtest report", tags = listOf("wtagtest"))
        try {
            val todos = WidgetSource.builtin(WidgetSource.TODOS)
            fun tag() = t.host.widgets.value.firstOrNull { it.source == todos }?.tag
            val vm = show()
            open(vm, WidgetSource.builtinTitle(WidgetSource.TODOS)!!)
            compose.onNodeWithTag("todo-tag all").performScrollTo().assertIsSelected()
            compose.onNodeWithTag("todo-tag wtagtest").performScrollTo().performClick()
            compose.waitFor("the tag isn't kept with the card") { tag() == "wtagtest" }
            compose.onNodeWithTag("todo-tag wtagtest").assertIsSelected()

            compose.onNodeWithTag("reset-own").performScrollTo().performClick()
            compose.waitFor("Reset didn't give the card all tags") { tag() == null }
            compose.onNodeWithText("Undo").performClick()
            compose.waitFor("Undo didn't put the tag back") { tag() == "wtagtest" }
        } finally {
            store.remove(id)
        }
    }

    /**
     * A card's page has the six sizes, the card's own chosen. A tap gives the card that width and
     * height, and Undo puts the page back as it was. The page's line says the size too.
     */
    @Test
    fun theSizesAreOnACardsPage() {
        placeFresh(WidgetSource.BATTERY, WidgetSize.S2X2)
        val battery = WidgetSource.builtin(WidgetSource.BATTERY)
        fun card() = t.host.widgets.value.first { it.source == battery }
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        listOf("1×1", "2×1", "2×2", "4×1", "4×2", "4×4").forEach {
            compose.onNodeWithTag("size $it").assertIsDisplayed()
        }
        compose.onNodeWithTag("size 2×2").assertIsSelected()
        val before = card()
        compose.onNodeWithTag("size 4×1").performClick()
        compose.waitFor("the card isn't 4×1") { t.host.sizeOf(card()) == WidgetSize.S4X1 }
        assertEquals(WidgetLayout.COLUMNS, card().span)
        assertTrue("the row is shorter than 2×2", card().heightDp < before.heightDp)
        compose.onNodeWithTag("size 4×1").assertIsSelected()
        compose.onNodeWithTag("size 2×2").assertIsNotSelected()
        compose.onNodeWithText("Built-in widget · 4×1", substring = true).assertExists()
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't give the card its size back") { t.host.sizeOf(card()) == WidgetSize.S2X2 }
        assertEquals(before.span, card().span)
        assertEquals(before.heightDp, card().heightDp)
    }

    /**
     * Sizes tapped one after another share one message: Undo puts the card back as it was before the
     * first, not the one before last.
     */
    @Test
    fun quickSizesShareOneUndo() {
        placeFresh(WidgetSource.BATTERY, WidgetSize.S2X2)
        val battery = WidgetSource.builtin(WidgetSource.BATTERY)
        fun card() = t.host.widgets.value.first { it.source == battery }
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        compose.onNodeWithTag("size 4×1").performClick()
        compose.waitFor("the card isn't 4×1") { t.host.sizeOf(card()) == WidgetSize.S4X1 }
        compose.onNodeWithTag("size 1×1").performClick()
        compose.waitFor("the card isn't 1×1") { t.host.sizeOf(card()) == WidgetSize.S1X1 }
        compose.onAllNodesWithText("Widget resized").assertCountEquals(1)
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't go back to 2×2") { t.host.sizeOf(card()) == WidgetSize.S2X2 }
    }

    /**
     * The sizes are in a bar at the foot, out of the scroll: 4×4 makes the card tall, and the sizes
     * stay where they were, in view, under the card, so another is one tap away.
     */
    @Test
    fun aTallCardLeavesTheSizesInPlace() {
        placeFresh(WidgetSource.BATTERY, WidgetSize.S2X1)
        val battery = WidgetSource.builtin(WidgetSource.BATTERY)
        fun card() = t.host.widgets.value.first { it.source == battery }
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        val at = compose.onNodeWithTag("size 2×1").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("size 4×4").performClick()
        compose.waitFor("the card isn't 4×4") { t.host.sizeOf(card()) == WidgetSize.S4X4 }
        compose.waitForIdle()
        assertEquals(at, compose.onNodeWithTag("size 2×1").getUnclippedBoundsInRoot())
        val card = compose.onNodeWithTag("widget-preview").getUnclippedBoundsInRoot()
        assertTrue("the sizes $at are under the card $card", at.top >= card.top)
        compose.onNodeWithTag("size 2×1").assertIsDisplayed().performClick()
        compose.waitFor("the card isn't 2×1 again") { t.host.sizeOf(card()) == WidgetSize.S2X1 }
    }

    /**
     * The largest size shows all of the card, also with the page scrolled down before: in the card's
     * place, between the top bar and the sizes, on the screen.
     */
    @Test
    fun theLargestSizeShowsAllOfTheCard() = largestFits(null)

    /** On a short screen the card at the largest size is drawn smaller, and all of it shows. */
    @Test
    fun theLargestSizeFitsAShortScreen() = largestFits(420.dp)

    /** A narrow phone on its side: the card still shows, and the settings under it have room. */
    @Test
    fun theLargestSizeFitsAPhoneOnItsSide() {
        largestFits(360.dp)
        val list = compose.onNodeWithTag("widget-settings-list").getUnclippedBoundsInRoot()
        assertTrue("the settings have ${list.bottom - list.top}", list.bottom - list.top >= 160.dp)
    }

    private fun largestFits(height: Dp?) {
        placeFresh(WidgetSource.BATTERY, WidgetSize.S1X1)
        val battery = WidgetSource.builtin(WidgetSource.BATTERY)
        fun card() = t.host.widgets.value.first { it.source == battery }
        // With a color of its own the page has Reset to default at its end.
        t.host.setColor(card().key, ColorRole.LINK)
        val vm = show(height = height)
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        compose.onNodeWithText(WidgetSettingsWords.RESET).performScrollTo()
        compose.waitForIdle()
        val largest = WidgetSize.entries.maxBy { it.cells * it.rows }
        // In a short window the sizes scroll with the page, under the card.
        val size = compose.onNodeWithTag("size ${largest.label}")
        if (height != null) size.performScrollTo()
        size.performClick()
        compose.waitFor("the card isn't ${largest.label}") { t.host.sizeOf(card()) == largest }
        compose.waitForIdle()
        val drawn = compose.onNodeWithTag("widget-preview-card").getUnclippedBoundsInRoot()
        val place = compose.onNodeWithTag("widget-preview").getUnclippedBoundsInRoot()
        val list = compose.onNodeWithTag("widget-settings-list").getUnclippedBoundsInRoot()
        val sizes = compose.onNodeWithTag("size-bar").getUnclippedBoundsInRoot()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        fun inside(outer: DpRect) = 1.dp.let { e ->
            drawn.left >= outer.left - e && drawn.right <= outer.right + e && drawn.top >= outer.top - e && drawn.bottom <= outer.bottom + e
        }
        assertTrue("the card $drawn is out of its place $place", inside(place))
        // In a short window the card is in the list; else over it, and the list still shows.
        if (height != null) assertTrue("the card $drawn is out of the page's view $list", inside(list))
        else assertTrue("the settings $list have no room under the card $drawn", list.top >= drawn.bottom && list.bottom - list.top >= 48.dp)
        assertTrue("the card $drawn is out of the screen $screen", inside(screen))
        assertTrue("the card $drawn is under the sizes $sizes", drawn.bottom <= sizes.top + 1.dp)
        assertTrue("the card has no size", drawn.right > drawn.left && drawn.bottom > drawn.top)
    }

    /**
     * The card stays over the settings to the end of the page: a tall one gets lower as the page scrolls and keeps
     * its shape, and at the top it has its size again. A drag on the card scrolls the page too.
     */
    @Test
    fun theCardStaysInViewWhileThePageScrolls() {
        placeFresh(WidgetSource.BATTERY, WidgetSize.S4X4)
        // With a color of its own the page has Reset to default at its end.
        t.host.setColor(t.host.widgets.value.first { it.source == WidgetSource.builtin(WidgetSource.BATTERY) }.key, ColorRole.LINK)
        val vm = show()
        open(vm, WidgetSource.builtinTitle(WidgetSource.BATTERY)!!)
        fun card() = compose.onNodeWithTag("widget-preview-card").assertIsDisplayed().getUnclippedBoundsInRoot()
        fun height(r: DpRect) = r.bottom - r.top
        fun shape(r: DpRect) = (r.right - r.left) / height(r)
        fun list() = compose.onNodeWithTag("widget-settings-list").getUnclippedBoundsInRoot()
        val whole = card()
        val room = list().bottom - whole.top

        compose.onNodeWithTag("reset-own").performScrollTo()
        compose.waitForIdle()
        val small = card()
        assertEquals("the card moved up or down", whole.top.value, small.top.value, 1f)
        assertTrue("the card is still ${height(small)} of $room", height(small) <= room * 0.4f)
        assertEquals("the card lost its shape", shape(whole), shape(small), 0.02f)
        assertTrue("the settings begin over the card", list().top >= small.bottom)
        compose.onNodeWithTag("reset-own").assertIsDisplayed()

        // Back up: the first color is in view under the card, not behind it.
        compose.onNodeWithTag("color own").performScrollTo().assertIsDisplayed()
        assertTrue("the color is behind the card", compose.onNodeWithTag("color own").getUnclippedBoundsInRoot().top >= card().bottom)

        compose.onNodeWithTag("widget-preview").performTouchInput { swipeDown() }
        compose.onNodeWithTag("widget-preview").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals("the card isn't at its size again", height(whole).value, height(card()).value, 1f)
        compose.onNodeWithTag("widget-preview").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("a drag on the card didn't scroll the page", height(card()) < height(whole))
    }

    /**
     * A script's card sized by its handles to none of the six has none chosen. A tap on 1×1, its
     * smallest, makes it a quarter of the page. Reset leaves the size alone.
     */
    @Test
    fun aCardResizedByHandHasNoSizeChosen() {
        val s = t.place(t.create("-weather", code))
        t.host.resizeTo(t.key(s.name), 7, t.entry(s.name)!!.heightDp)
        assertNull(t.host.sizeOf(t.entry(s.name)!!))
        val vm = show(s)
        open(vm, title)
        listOf("1×1", "2×1", "2×2", "4×1", "4×2", "4×4").forEach {
            compose.onNodeWithTag("size $it").assertIsDisplayed().assertIsNotSelected()
        }
        // Reset first, while no message covers the foot of the list: the size by hand stays.
        compose.onNodeWithTag("color link").performScrollTo().performClick()
        compose.waitFor("the color isn't kept") { t.entry(s.name)?.color == ColorRole.LINK }
        compose.onNodeWithTag("reset-own").performScrollTo().performClick()
        compose.waitFor("Reset didn't clear the color") { t.entry(s.name)?.color == null }
        assertEquals(7, t.entry(s.name)!!.span)
        compose.onNodeWithTag("size 1×1").performClick()
        compose.waitFor("the card isn't 1×1") { t.entry(s.name)?.span == 3 }
        compose.onNodeWithTag("size 1×1").assertIsSelected()
    }
}
