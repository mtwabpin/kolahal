// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.WidgetsStart
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.widgets.KolahalWidgetView
import com.mtwabpin.kolahal.widgets.TestWidgets
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetPages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The widgets page beside the log ([WidgetPanel]): a hold on any widget opens Arrange widgets with it
 * chosen, on the line that stands for a widget that can't show too, and a screen reader has it. A hold
 * where no widget is opens Arrange widgets on the page with nothing chosen. A page
 * with widgets ends with its last card; one without shows the empty page and its Add a widget, unless it
 * has a shader behind its cards: then it shows the shader alone.
 */
@RunWith(AndroidJUnit4::class)
class WidgetPanelTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val t = TestWidgets()
    private val widgets = t.host

    @After
    fun tearDown() {
        t.close()
        widgets.releaseViews(compose.activity)
    }

    /** The page, with nothing chosen yet. */
    private fun show(location: String = com.mtwabpin.kolahal.widgets.WidgetLocation.PANEL): TerminalViewModel {
        widgets.chosen()
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread { vm = vms.terminal(app) }
        compose.setContent { WidgetPanel(vm, location) }
        return vm
    }

    /**
     * The line that stands for a widget whose app took its id back takes a hold, as a card does:
     * Arrange widgets opens with it chosen. A screen reader hears the hold as "arrange widgets".
     */
    @Test
    fun aPlaceholderTakesTheHold() {
        val clock = t.clocks().first()
        // An id given out and never bound, as one whose app took it back.
        val id = widgets.allocate()
        widgets.place(id, clock.info)
        val vm = show()
        // Named once the profiles are read: its profile is listed, and not a private space.
        compose.waitForText("[${WidgetWords.UNAVAILABLE}] ${clock.packageName}")
        val line = compose.onNodeWithText("[${WidgetWords.UNAVAILABLE}] ${clock.packageName}")
        line.performScrollTo()
        line.assert(SemanticsMatcher("long-click label \"arrange widgets\"") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "arrange widgets"
        })
        line.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(Screen.WIDGETS, vm.screen.value)
            assertEquals("w$id", widgets.toChoose.value)
        }
    }

    /** An app's widget has the hold for a screen reader, said as "arrange widgets", and it opens Arrange widgets. */
    @Test
    fun anAppWidgetHasTheHoldForAScreenReader() {
        val clock = t.clocks().first()
        t.allowBinding(clock)
        val w = t.place(clock)
        val vm = show()
        compose.waitForIdle()
        val view = compose.runOnUiThread {
            fun find(v: View): KolahalWidgetView? = when {
                v is KolahalWidgetView && v.appWidgetId == w.id -> v
                v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
                else -> null
            }
            find(compose.activity.window.decorView)
        }
        checkNotNull(view) { "the clock's view isn't shown" }
        val action = compose.runOnUiThread {
            view.createAccessibilityNodeInfo().actionList
                .single { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }
        }
        assertEquals("arrange widgets", action.label?.toString())
        compose.runOnUiThread {
            view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null)
        }
        compose.runOnIdle {
            assertEquals(Screen.WIDGETS, vm.screen.value)
            assertEquals(w.key, widgets.toChoose.value)
        }
    }

    /** The clock's view on the page, found among the window's views by its widget id. */
    private fun viewOf(id: Int): KolahalWidgetView = checkNotNull(compose.runOnUiThread {
        fun find(v: View): KolahalWidgetView? = when {
            v is KolahalWidgetView && v.appWidgetId == id -> v
            v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        find(compose.activity.window.decorView)
    }) { "the widget's view isn't shown" }

    /**
     * A hold on the page where no widget is opens Arrange widgets on this page, with nothing chosen: below the
     * cards, and on a page with none.
     */
    @Test
    fun aHoldWhereNoWidgetIsOpensArrangeWidgets() {
        val clock = t.clocks().first()
        t.allowBinding(clock)
        t.place(clock)
        widgets.addTo = "elsewhere"
        val vm = show()
        compose.waitForIdle()
        compose.onNodeWithTag("widgets-page").performTouchInput { longClick(Offset(centerX, height * 0.9f)) }
        compose.runOnIdle {
            assertEquals(Screen.WIDGETS, vm.screen.value)
            assertEquals(WidgetLocation.PANEL, widgets.addTo)
            assertNull(widgets.toChoose.value)
        }
    }

    /** On an added page with no widgets, a hold away from its buttons opens Arrange widgets on that page. */
    @Test
    fun aHoldOnAnEmptyPageOpensArrangeWidgetsOnIt() {
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        try {
            val vm = show(location!!)
            compose.onNodeWithText("No widgets yet").assertExists()
            val tag = "widgets-page-${WidgetPages.indexOf(widgets.pages.value, location) + 1}"
            compose.onNodeWithTag(tag).performTouchInput { longClick(Offset(centerX, height * 0.95f)) }
            compose.runOnIdle {
                assertEquals(Screen.WIDGETS, vm.screen.value)
                assertEquals(location, widgets.addTo)
                assertNull(widgets.toChoose.value)
            }
        } finally {
            widgets.removePage(location!!)
        }
    }

    /**
     * A hold on a widget is the widget's: Arrange widgets opens with it chosen, and the page's own hold doesn't run.
     * The widget's view times its hold on the real clock, so the hold is a real one, sent as the screen sends it.
     */
    @Test
    fun aHoldOnAWidgetIsTheWidgets() {
        val clock = t.clocks().first()
        t.allowBinding(clock)
        val w = t.place(clock)
        widgets.addTo = "elsewhere"
        val vm = show()
        compose.waitForIdle()
        val view = viewOf(w.id!!)
        val (x, y) = compose.runOnUiThread {
            val at = IntArray(2).also { view.getLocationOnScreen(it) }
            at[0] + view.width / 2f to at[1] + view.height / 2f
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val start = SystemClock.uptimeMillis()
        instrumentation.sendPointerSync(MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x, y, 0))
        Thread.sleep(ViewConfiguration.getLongPressTimeout() + 400L)
        instrumentation.sendPointerSync(MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
        compose.runOnIdle {
            assertEquals(Screen.WIDGETS, vm.screen.value)
            assertEquals(w.key, widgets.toChoose.value)
            assertEquals("elsewhere", widgets.addTo)
        }
    }

    /** A page with no widgets: the empty page's title and Add a widget, which opens the picker; no Arrange button. */
    @Test
    fun anEmptyPageOffersToAddOne() {
        assumeTrue("widgets were placed before the test", widgets.widgets.value.isEmpty())
        val vm = show()
        compose.onNodeWithText("No widgets yet").assertExists()
        // The only page stays.
        if (widgets.pages.value.size == 1) compose.onNodeWithText(REMOVE_PAGE).assertDoesNotExist()
        compose.onNodeWithContentDescription(ARRANGE_WIDGETS).assertDoesNotExist()
        compose.onNodeWithText(ADD_WIDGET).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Screen.WIDGET_PICKER, vm.screen.value) }
    }

    /** A page with widgets ends with its last card: no Arrange button and no Add a widget under it. */
    @Test
    fun aPageWithWidgetsEndsWithItsLastCard() {
        val clock = t.clocks().first()
        t.allowBinding(clock)
        t.place(clock)
        show()
        compose.onNodeWithText("No widgets yet").assertDoesNotExist()
        compose.onNodeWithText(ADD_WIDGET).assertDoesNotExist()
        compose.onNodeWithContentDescription(ARRANGE_WIDGETS).assertDoesNotExist()
    }

    /**
     * A page added and left empty stays, with the empty page: "No widgets yet", Add a widget for that
     * page, and Remove page, which removes it at once.
     */
    @Test
    fun anAddedPageLeftEmptyStaysAndCanBeRemoved() {
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        val vm = show(location!!)
        compose.onNodeWithText("No widgets yet").assertExists()
        compose.onNodeWithText(ADD_WIDGET).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(Screen.WIDGET_PICKER, vm.screen.value)
            assertEquals(location, widgets.addTo)
        }
        compose.onNodeWithText(REMOVE_PAGE).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(-1, com.mtwabpin.kolahal.widgets.WidgetPages.indexOf(widgets.pages.value, location)) }
    }

    /**
     * Removing the page home opens on from its empty page sends home to page 1 and takes it out of Page order,
     * and a page added later, which gets the same id, doesn't become the page home opens on or take its place.
     */
    @Test
    fun removingTheStartPageFromHomeOpensHomeOnPageOne() {
        val config = Config.get(app)
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        var again: String? = null
        try {
            config.set(Keys.WIDGETS_START, HomeOrder.idOf(location!!))
            config.set(Keys.HOME_PAGES, "${HomeOrder.idOf(location)},log,widgets")
            show(location)
            compose.onNodeWithText(REMOVE_PAGE).performScrollTo().performClick()
            compose.runOnIdle { assertEquals("widgets", config[Keys.WIDGETS_START]) }
            assertEquals("log,widgets", config[Keys.HOME_PAGES])
            again = widgets.addPage()
            assertEquals("the new page has the removed page's id", location, again)
            assertEquals(0, WidgetsStart.index(config[Keys.WIDGETS_START], widgets.pages.value))
        } finally {
            config.reset(Keys.WIDGETS_START)
            config.reset(Keys.HOME_PAGES)
            again?.let { widgets.removePage(it) }
        }
    }

    /** Whether the shader behind the page's cards is drawn ([PAGE_SHADER_TAG]). */
    private fun shaderDrawn(): Boolean =
        compose.onAllNodes(hasTestTag(PAGE_SHADER_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /**
     * An added page with a shader behind its cards and none on it is the shader alone: the shader is drawn, and
     * there is no "No widgets yet" and no Add a widget. A hold still opens Arrange widgets on it. A still shader,
     * so the test's clock settles.
     */
    @Test
    fun anEmptyPageWithAShaderShowsTheShaderAlone() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        val index = WidgetPages.indexOf(widgets.pages.value, location!!)
        widgets.setPageShader(index, "paper")
        val vm = show(location)
        // Read and compiled off the main thread: the page draws it once it is ready.
        compose.waitFor("the page never drew its shader", 10_000) { shaderDrawn() }
        compose.onNodeWithText("No widgets yet").assertDoesNotExist()
        compose.onNodeWithText(ADD_WIDGET).assertDoesNotExist()
        compose.onNodeWithText(REMOVE_PAGE).assertDoesNotExist()
        compose.onNodeWithTag("widgets-page-${index + 1}").performTouchInput { longClick(Offset(centerX, height * 0.6f)) }
        compose.runOnIdle {
            assertEquals(Screen.WIDGETS, vm.screen.value)
            assertEquals(location, widgets.addTo)
        }
    }

    /** A page with a widget and a shader draws both: the shader under the card. */
    @Test
    fun aPageWithAShaderDrawsItUnderItsCards() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val clock = t.clocks().first()
        t.allowBinding(clock)
        widgets.addTo = WidgetLocation.PANEL
        val w = t.place(clock)
        widgets.setPageShader(0, "starry")
        show()
        compose.waitFor("the page never drew its shader", 10_000) { shaderDrawn() }
        viewOf(w.id!!)
    }

    /** Taking the shader away (None) takes it off the page at once, and the empty page is back. */
    @Test
    fun noneTakesTheShaderAway() {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        val index = WidgetPages.indexOf(widgets.pages.value, location!!)
        widgets.setPageShader(index, "paper")
        show(location)
        compose.waitFor("the page never drew its shader", 10_000) { shaderDrawn() }
        compose.runOnUiThread { widgets.setPageShader(index, null) }
        compose.waitFor("the shader is still drawn") { !shaderDrawn() }
        compose.waitForText("No widgets yet")
        assertNull(widgets.pages.value[index].shader)
    }

    /**
     * A shader of the user's own behind a page, with code no test drew before, so it isn't proven: [block] gets its
     * id and the page's index. The shader, what was turned off and `screen.shader` are as they were after.
     */
    private fun withOwnPageShader(block: (id: String, location: String, index: Int) -> Unit) {
        assumeTrue("shaders need Android 13", Shaders.supported)
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        val index = WidgetPages.indexOf(widgets.pages.value, location!!)
        val code = "uniform shader content;\nhalf4 main(float2 p) { return half4(0.2, 0.3, 0.4, 1.0); }\n// ${System.nanoTime()}\n"
        val safety = ShaderSafety.get(app)
        val config = Config.get(app)
        val on = config[Keys.SCREEN_SHADER]
        try {
            Shaders.save(app, OWN_SHADER, code)
            block(ShaderSafety.id(OWN_SHADER, code), location, index)
        } finally {
            safety.turnedOn()
            Shaders.remove(app, OWN_SHADER)
            config.set(Keys.SCREEN_SHADER, on)
        }
    }

    /**
     * A page's shader of the user's own has home's crash guard: it is marked while the page draws it, so a crash then
     * is found at the next start, and one found is no longer drawn, until a shader is turned on again.
     */
    @Test
    fun aPageShaderIsMarkedWhileItIsDrawn() = withOwnPageShader { id, location, index ->
        val safety = ShaderSafety.get(app)
        widgets.setPageShader(index, OWN_SHADER)
        show(location)
        compose.waitFor("the page never drew its shader", 10_000) { shaderDrawn() }
        // What the next start finds, if Kolahal crashes now.
        val found = safety.pageRecover(ShaderSafety.Exit.CRASH)
        assertTrue("$found", id in found)
        compose.waitFor("the page still draws it") { !shaderDrawn() }
        assertTrue(safety.keptFromPages(id))
        // It stays the page's, and is drawn again once a shader is turned on.
        assertEquals(OWN_SHADER, widgets.pages.value[index].shader)
        safety.turnedOn()
        compose.waitFor("the page never drew it again", 10_000) { shaderDrawn() }
    }

    /**
     * A page's shader that was marked when Kolahal crashed is turned off at the next start, as home's is: it isn't
     * drawn behind the page, and it is off for home too. Several found after one crash are one crash: home's own
     * `screen.shader` stays.
     */
    @Test
    fun aPageShaderMarkedAtACrashIsTurnedOffAtTheNextStart() = withOwnPageShader { id, location, index ->
        val safety = ShaderSafety.get(app)
        val config = Config.get(app)
        config.set(Keys.SCREEN_SHADER, "crt")
        // No other mark from earlier tests: only these are found.
        safety.recover(ShaderSafety.Exit.OTHER)
        safety.pageRecover(ShaderSafety.Exit.OTHER)
        // As a process that crashed while other pages and this page drew them leaves the store.
        val others = (0..ShaderSafety.MAX_TRIPS).map { ShaderSafety.id("$OWN_SHADER-$it", "half4 main() {}") }
        others.forEach { safety.begin(it, ShaderSafety.Mark.PAGE) }
        safety.begin(id, ShaderSafety.Mark.PAGE)
        Shaders.recoverFrom(app, ShaderSafety.Exit.CRASH)
        assertTrue(safety.isTripped(id))
        assertTrue(safety.pageBarred(id))
        assertTrue(others.all(safety::pageBarred))
        assertEquals("crt", config[Keys.SCREEN_SHADER])
        widgets.setPageShader(index, OWN_SHADER)
        show(location)
        compose.waitForIdle()
        // Read and compiled in the background, which Compose's idle doesn't wait for: it must not show at any moment.
        holdsFor(3_000) { assertFalse("the page drew a shader marked at a crash", shaderDrawn()) }
    }

    /** A shader that isn't there (its file was removed) is drawn as none: the empty page shows. */
    @Test
    fun aShaderThatIsGoneIsNone() {
        val location = widgets.addPage()
        assumeTrue("there are as many pages as there may be", location != null)
        val index = WidgetPages.indexOf(widgets.pages.value, location!!)
        widgets.setPageShader(index, "not-a-shader-here")
        show(location)
        compose.onNodeWithText("No widgets yet").assertExists()
        assertFalse(shaderDrawn())
        // It stays named: a shader of that name shows when it is back.
        assertEquals("not-a-shader-here", widgets.pages.value[index].shader)
    }
}

/** The user's own shader that [WidgetPanelTest] puts behind a page. */
private const val OWN_SHADER = "zz-page-guard"
