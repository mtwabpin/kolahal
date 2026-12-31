// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.pageWay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the open screen last changed ([Navigation.move]), which the transition between two screens
 * follows: open, back, another tab, or home. And which of the windows shows what: home's (the log
 * and Arrange widgets), the pages' window, with its own stack and its card in Recents, and a plugin's.
 */
class NavigationTest {
    private val host = object : Navigation.Host {
        override fun clearNotice() = Unit
        override fun clearPeek() = Unit
        override fun refreshSetup() = Unit
        override fun refreshScripts() = Unit
        override fun loadSharedScripts() = Unit
        override fun hasSharedSources() = true
    }
    private val navigation = Navigation(host)

    @Test
    fun aScreenOpenedFromAnotherGoesForward() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        assertEquals(Screen.WIDGETS, navigation.screen.value)
        assertEquals(ScreenMove.OPEN, navigation.move)
    }

    @Test
    fun backGoesBackToTheScreenBefore() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        navigation.openScreen(Screen.WIDGET_PICKER)
        navigation.closeScreen()
        assertEquals(Screen.WIDGETS, navigation.screen.value)
        assertEquals(ScreenMove.BACK, navigation.move)
        navigation.closeScreen()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        assertEquals(ScreenMove.BACK, navigation.move)
    }

    @Test
    fun aTabIsASwitchNotAnOpen() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.switchTab(Screen.SCRIPTS)
        assertEquals(Screen.SCRIPTS, navigation.screen.value)
        assertEquals(ScreenMove.TAB, navigation.move)
        // A screen opened from a tab goes forward again.
        navigation.openScreen(Screen.GET_SCRIPTS)
        assertEquals(ScreenMove.OPEN, navigation.move)
    }

    /** A page opened from home is the pages' window's first; one opened from a page goes on its stack. */
    @Test
    fun pagesHaveAWindowAndAStackOfTheirOwn() {
        navigation.openScreen(Screen.SETTINGS)
        assertEquals(Screen.SETTINGS, navigation.page.value?.screen)
        assertEquals(Navigation.Window.PAGES, navigation.front.value)
        assertEquals(Screen.TERMINAL, navigation.homeScreen.value)
        assertEquals(Navigation.WindowAsk.SHOW_PAGES, navigation.windowAsk.value)
        assertTrue(navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))
        assertFalse("an ask is taken once", navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))
        assertTrue(navigation.onFirstPage())
        navigation.openScreen(Screen.CONFIG)
        assertEquals(Screen.CONFIG, navigation.screen.value)
        assertFalse(navigation.onFirstPage())
        assertNull("in front already: nothing to bring up", navigation.windowAsk.value)
        navigation.closeScreen()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        // Back on the first page closes the window.
        navigation.closeScreen()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        assertNull(navigation.page.value)
        assertEquals(Navigation.WindowAsk.CLOSE_PAGES, navigation.windowAsk.value)
    }

    /** Home leaves the pages as they are; a page opened from home starts the window's stack again. */
    @Test
    fun homeKeepsThePagesAndAPageFromHomeStartsAgain() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.settingsCategory.value = "look"
        navigation.openScreen(Screen.SCRIPT_SOURCES)
        // The Home button.
        navigation.homeToLog()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        assertEquals(Screen.SCRIPT_SOURCES, navigation.page.value?.screen)
        assertEquals("look", navigation.settingsCategory.value)
        // Back to the window from Recents: the same page.
        navigation.pagesInFront()
        assertEquals(Screen.SCRIPT_SOURCES, navigation.screen.value)
        navigation.homeInFront()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        // `gui config` from home: the window comes up on Config alone, and Back closes it.
        val before = navigation.page.value!!.stack
        navigation.openScreen(Screen.CONFIG)
        assertEquals(Screen.CONFIG, navigation.screen.value)
        assertTrue("shown at once, not moved to", navigation.page.value!!.stack != before)
        assertNull(navigation.settingsCategory.value)
        assertEquals(listOf("CONFIG"), navigation.savedPages())
        navigation.closeScreen()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
    }

    /** Android goes home when Kolahal is made the home app from the tour or Setup: that page comes back. Another one stays. */
    @Test
    fun theTourComesBackOverHome() {
        navigation.openScreen(Screen.ONBOARDING)
        assertTrue(navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))
        val stack = navigation.page.value!!.stack
        navigation.backToSetup()
        assertNull("in front already", navigation.windowAsk.value)
        navigation.homeInFront()
        navigation.backToSetup()
        assertEquals(Navigation.WindowAsk.SHOW_PAGES, navigation.windowAsk.value)
        assertEquals(Navigation.Window.PAGES, navigation.front.value)
        assertEquals("the same page, where it was left", Navigation.Shown(Screen.ONBOARDING, stack), navigation.page.value)
        assertTrue(navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))

        navigation.openScreen(Screen.CONFIG)
        navigation.homeInFront()
        navigation.backToSetup()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        assertNull(navigation.windowAsk.value)
    }

    /** Arrange widgets is home's: opened from a page, its Back brings that page back. */
    @Test
    fun arrangeWidgetsFromAPageReturnsToIt() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        assertEquals(Screen.WIDGETS, navigation.homeScreen.value)
        assertEquals(Navigation.Window.HOME, navigation.front.value)
        assertEquals(Navigation.WindowAsk.SHOW_HOME, navigation.windowAsk.value)
        assertEquals("the window waits behind home", Screen.SETTINGS, navigation.page.value?.screen)
        assertFalse(navigation.closesToHome())
        // The picker from there goes on the window's stack, and its Back returns to Arrange widgets.
        navigation.openScreen(Screen.WIDGET_PICKER)
        assertEquals(Screen.WIDGET_PICKER, navigation.screen.value)
        assertEquals(listOf("SETTINGS", "WIDGET_PICKER!"), navigation.savedPages())
        navigation.closeScreen()
        assertEquals(Screen.WIDGETS, navigation.screen.value)
        assertEquals(Navigation.WindowAsk.SHOW_HOME, navigation.windowAsk.value)
        navigation.closeScreen()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        assertEquals(Navigation.WindowAsk.SHOW_PAGES, navigation.windowAsk.value)
        assertEquals(Screen.TERMINAL, navigation.homeScreen.value)
    }

    /** Arrange widgets from home goes back to home's page; a widget placed from the picker shows there. */
    @Test
    fun aWidgetPlacedShowsInArrangeWidgets() {
        navigation.openScreen(Screen.WIDGET_PICKER)
        assertTrue(navigation.closesToHome())
        navigation.widgetPlaced()
        assertEquals(Screen.WIDGETS, navigation.screen.value)
        assertNull("the picker was the window's only page", navigation.page.value)
        assertEquals(Navigation.WindowAsk.CLOSE_PAGES, navigation.windowAsk.value)
        assertTrue(navigation.closesToHome())
        navigation.closeScreen()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
    }

    /** The tour's Try one goes to the log: the window closes. */
    @Test
    fun theLogFromAPageClosesTheWindow() {
        navigation.openScreen(Screen.ONBOARDING)
        navigation.openScreen(Screen.TERMINAL)
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        assertNull(navigation.page.value)
        assertEquals(Navigation.WindowAsk.CLOSE_PAGES, navigation.windowAsk.value)
    }

    /** Built again in a new process, the window opens on the pages it had; one closed by Android has none. */
    @Test
    fun thePagesComeBackInANewProcess() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        navigation.openScreen(Screen.WIDGET_SETTINGS)
        val saved = navigation.savedPages()
        val again = Navigation(host)
        assertTrue(again.restorePages(saved))
        assertEquals(Screen.WIDGET_SETTINGS, again.page.value?.screen)
        assertEquals(Screen.TERMINAL, again.screen.value)
        again.pagesInFront()
        assertEquals(Screen.WIDGET_SETTINGS, again.screen.value)
        assertFalse("pages there already stay", again.restorePages(listOf("FEEDS")))
        assertFalse(Navigation(host).restorePages(listOf("TERMINAL", "NO_SUCH_PAGE")))
        again.pagesClosed(again.page.value!!.stack)
        assertNull(again.page.value)
        assertEquals(Screen.TERMINAL, again.screen.value)
    }

    /** Up to 1.27.0 a plugin's page was one of the pages. An update leaves it out of what the window kept: it has a window of its own. */
    @Test
    fun aPluginsPageKeptByAnOlderVersionIsLeftOut() {
        assertTrue(navigation.restorePages(listOf("SCRIPTS", "PLUGIN_PAGE")))
        assertEquals(listOf("SCRIPTS"), navigation.savedPages())
        assertFalse("nothing else to show", Navigation(host).restorePages(listOf("PLUGIN_PAGE")))
    }

    /** A plugin's window in front changes neither home nor the pages, and has a Back of its own. */
    @Test
    fun aPluginsWindowLeavesTheOthersAsTheyAre() {
        navigation.openScreen(Screen.SETTINGS)
        assertTrue(navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))
        navigation.pluginInFront("elements")
        assertEquals(Navigation.Window.Plugin("elements"), navigation.front.value)
        assertEquals(Screen.PLUGIN_PAGE, navigation.screen.value)
        assertEquals(listOf("SETTINGS"), navigation.savedPages())
        navigation.closeScreen()
        assertEquals("Back there is the plugin's own", listOf("SETTINGS"), navigation.savedPages())
        navigation.pluginInFront("molecules")
        navigation.pluginClosed("elements")
        assertEquals("another one is in front", Navigation.Window.Plugin("molecules"), navigation.front.value)
        navigation.pagesInFront()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        navigation.pluginInFront("molecules")
        navigation.pluginClosed("molecules")
        assertEquals(Navigation.Window.HOME, navigation.front.value)
        assertNull("no window has anything to do", navigation.windowAsk.value)
    }

    /** What a plugin's window asks of the others: a page brings the pages' window up, the log and Arrange widgets bring home up. */
    @Test
    fun aPluginsWindowBringsUpPagesAndHome() {
        navigation.pluginInFront("elements")
        navigation.openScreen(Screen.SETTINGS)
        assertEquals(Navigation.Window.PAGES, navigation.front.value)
        assertTrue(navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_PAGES))
        for (screen in listOf(Screen.TERMINAL, Screen.WIDGETS)) {
            navigation.pluginInFront("elements")
            navigation.openScreen(screen)
            assertEquals(screen, navigation.screen.value)
            assertTrue("home comes up for $screen", navigation.takeWindowAsk(Navigation.WindowAsk.SHOW_HOME))
            assertEquals("the pages' window keeps its page", listOf("SETTINGS"), navigation.savedPages())
        }
        assertTrue("Back there goes to the log", navigation.closesToHome())
    }

    /**
     * The tour's `plugins` button: the log closes the tour's window, and Plugins opens in the next one.
     * The tour's window reports its close after that: Plugins stays, in front, with its own Back.
     */
    @Test
    fun aCloseReportedLateLeavesTheNextWindowsPages() {
        navigation.openScreen(Screen.ONBOARDING)
        val tour = navigation.page.value!!.stack
        navigation.openScreen(Screen.TERMINAL)
        assertEquals(Navigation.WindowAsk.CLOSE_PAGES, navigation.windowAsk.value)
        navigation.openScreen(Screen.SCRIPTS)
        navigation.openScreen(Screen.SCRIPT_SOURCES)
        navigation.pagesClosed(tour)
        assertEquals(Screen.SCRIPT_SOURCES, navigation.page.value?.screen)
        assertEquals(Navigation.Window.PAGES, navigation.front.value)
        assertEquals("the next window's ask stays", Navigation.WindowAsk.SHOW_PAGES, navigation.windowAsk.value)
        navigation.closeScreen()
        assertEquals(Screen.SCRIPTS, navigation.screen.value)
        // The next window's own close is heard.
        navigation.pagesClosed(navigation.page.value!!.stack)
        assertNull(navigation.page.value)
        assertEquals(Screen.TERMINAL, navigation.screen.value)
    }

    /** The tab beside each tab, both ways, in the bar's order; nothing past either end, and nothing for a screen that is no tab. */
    @Test
    fun theTabBesideEachTab() {
        assertEquals(Screen.SCRIPTS, tabBeside(Screen.SETTINGS, next = true))
        assertEquals(Screen.SHADERS, tabBeside(Screen.SCRIPTS, next = true))
        assertEquals(Screen.FEEDS, tabBeside(Screen.SHADERS, next = true))
        assertNull(tabBeside(Screen.FEEDS, next = true))
        assertEquals(Screen.SHADERS, tabBeside(Screen.FEEDS, next = false))
        assertEquals(Screen.SCRIPTS, tabBeside(Screen.SHADERS, next = false))
        assertEquals(Screen.SETTINGS, tabBeside(Screen.SCRIPTS, next = false))
        assertNull(tabBeside(Screen.SETTINGS, next = false))
        assertNull(tabBeside(Screen.WIDGETS, next = true))
        assertNull(tabBeside(Screen.TERMINAL, next = false))
    }

    /** A swipe goes to the tab beside, with the move that says which way; at the ends it does nothing. */
    @Test
    fun aSwipeGoesToTheTabBeside() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.swipeTab(Screen.SETTINGS, next = false)
        assertEquals("nothing before Settings", Screen.SETTINGS, navigation.screen.value)
        assertEquals(ScreenMove.OPEN, navigation.move)
        navigation.swipeTab(Screen.SETTINGS, next = true)
        assertEquals(Screen.SCRIPTS, navigation.screen.value)
        assertEquals(ScreenMove.NEXT_TAB, navigation.move)
        navigation.swipeTab(Screen.SCRIPTS, next = true)
        navigation.swipeTab(Screen.SHADERS, next = true)
        assertEquals(Screen.FEEDS, navigation.screen.value)
        navigation.swipeTab(Screen.FEEDS, next = true)
        assertEquals("nothing after Feeds", Screen.FEEDS, navigation.screen.value)
        assertEquals(ScreenMove.NEXT_TAB, navigation.move)
        navigation.swipeTab(Screen.FEEDS, next = false)
        assertEquals(Screen.SHADERS, navigation.screen.value)
        assertEquals(ScreenMove.TAB_BEFORE, navigation.move)
        // A swipe on a tab that is no longer open (one still moving out) does nothing.
        navigation.swipeTab(Screen.FEEDS, next = false)
        assertEquals(Screen.SHADERS, navigation.screen.value)
        // Back leaves all the tabs, as after a tap on the bar.
        navigation.closeScreen()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
    }

    /** The next tab comes in as an opened page does, the one before as Back does; a tap on the bar cross-fades. */
    @Test
    fun aSwipedTabMovesTheWayTheFingerDid() {
        assertEquals(PageWay.FORWARD, pageWay(ScreenMove.NEXT_TAB))
        assertEquals(PageWay.BACK, pageWay(ScreenMove.TAB_BEFORE))
        assertEquals(PageWay.ACROSS, pageWay(ScreenMove.TAB))
    }

    /** Swiping leaves Settings' category behind, as a tap on the bar does. */
    @Test
    fun aSwipeClosesTheSettingsCategory() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.settingsCategory.value = "look"
        navigation.swipeTab(Screen.SETTINGS, next = true)
        assertNull(navigation.settingsCategory.value)
    }

    /** The gear on a tab opens Settings on its category, and Back there returns to the tab, not to Settings' main page. */
    @Test
    fun aCategoryOpenedFromATabGoesBackToIt() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.switchTab(Screen.SHADERS)
        navigation.openSettingsCategory("shaders")
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        assertEquals("shaders", navigation.settingsCategory.value)
        assertTrue(navigation.categoryClosesToPage())
        navigation.closeScreen()
        assertEquals(Screen.SHADERS, navigation.screen.value)
        assertEquals(ScreenMove.BACK, navigation.move)
        assertNull(navigation.settingsCategory.value)
        assertFalse(navigation.categoryClosesToPage())
    }

    /**
     * A tab opened from a Settings page (Look & feel → Wallpaper) keeps that page under it, with its category:
     * the gear's category gives way to it again. So it does when the window is built again in a new process.
     */
    @Test
    fun theCategoryUnderATabComesBackAfterTheGears() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.settingsCategory.value = "look"
        navigation.openScreen(Screen.SHADERS)
        navigation.openSettingsCategory("shaders")
        val saved = navigation.savedPages()
        assertEquals(listOf("SETTINGS", "SHADERS", "SETTINGS"), saved.map { Navigation.savedPageName(it) })
        val again = Navigation(host)
        assertTrue(again.restorePages(saved))
        again.settingsCategory.value = "shaders"
        again.pagesInFront()
        for (n in listOf(navigation, again)) {
            assertTrue(n.categoryClosesToPage())
            n.closeScreen()
            assertEquals(Screen.SHADERS, n.screen.value)
            n.closeScreen()
            assertEquals(Screen.SETTINGS, n.screen.value)
            assertEquals("look", n.settingsCategory.value)
            assertFalse(n.categoryClosesToPage())
        }
    }

    /** From home (the Assistant's gear), Settings is the first page: Back on the category goes to its main page. */
    @Test
    fun aCategoryOpenedFromHomeGoesBackToSettings() {
        navigation.openSettingsCategory("assistant")
        assertEquals("assistant", navigation.settingsCategory.value)
        assertFalse(navigation.categoryClosesToPage())
        assertEquals(listOf("SETTINGS"), navigation.savedPages())
    }

    @Test
    fun homeIsHomeHoweverItIsReached() {
        assertEquals(ScreenMove.HOME, navigation.move)
        navigation.openScreen(Screen.SETTINGS)
        assertEquals(ScreenMove.OPEN, navigation.move)
        // Back from the first screen.
        navigation.closeScreen()
        assertEquals(Screen.TERMINAL, navigation.screen.value)
        assertEquals(ScreenMove.HOME, navigation.move)
        // Home from a screen opened from another (the Home button).
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        navigation.openScreen(Screen.TERMINAL)
        assertEquals(ScreenMove.HOME, navigation.move)
        // A screen opened from home is an open.
        navigation.openScreen(Screen.SHADERS)
        assertEquals(ScreenMove.OPEN, navigation.move)
    }

    /** The move is set before the screen: whoever sees a new screen reads the move that brought it. */
    @Test
    fun theMoveIsSetBeforeTheScreen(): Unit = runBlocking {
        // A watcher of the screen notes each one it gets, with the move it reads then. It is
        // unconfined, so it runs at once, while the screen is being set.
        val seen = ArrayList<Pair<Screen, ScreenMove>>()
        val watching = launch(Dispatchers.Unconfined) {
            navigation.screen.collect { seen += it to navigation.move }
        }
        navigation.openScreen(Screen.SETTINGS)
        navigation.openScreen(Screen.WIDGETS)
        navigation.closeScreen()
        navigation.switchTab(Screen.FEEDS)
        navigation.swipeTab(Screen.FEEDS, next = false)
        navigation.swipeTab(Screen.SHADERS, next = true)
        navigation.closeScreen()
        watching.cancel()
        assertEquals(
            listOf(
                Screen.TERMINAL to ScreenMove.HOME,
                Screen.SETTINGS to ScreenMove.OPEN,
                Screen.WIDGETS to ScreenMove.OPEN,
                Screen.SETTINGS to ScreenMove.BACK,
                Screen.FEEDS to ScreenMove.TAB,
                Screen.SHADERS to ScreenMove.TAB_BEFORE,
                Screen.FEEDS to ScreenMove.NEXT_TAB,
                Screen.TERMINAL to ScreenMove.HOME,
            ),
            seen,
        )
    }

    /**
     * A window's ask comes after the page it is for: the window that acts on it at once (home
     * bringing the pages' window up) reads the page it is to show, not the one before.
     */
    @Test
    fun theAskComesAfterThePage(): Unit = runBlocking {
        val seen = ArrayList<Pair<Navigation.WindowAsk, Screen?>>()
        val watching = launch(Dispatchers.Unconfined) {
            navigation.windowAsk.collect { ask ->
                if (ask != null) seen += ask to navigation.page.value?.screen
                navigation.takeWindowAsk(ask ?: return@collect)
            }
        }
        navigation.openScreen(Screen.SETTINGS)
        navigation.homeToLog()
        // Arrange widgets, then its Add widget: the window comes up on the picker alone.
        navigation.openScreen(Screen.WIDGETS)
        navigation.openScreen(Screen.WIDGET_PICKER)
        watching.cancel()
        assertEquals(
            listOf(
                Navigation.WindowAsk.SHOW_PAGES to Screen.SETTINGS,
                Navigation.WindowAsk.SHOW_PAGES to Screen.WIDGET_PICKER,
            ),
            seen,
        )
    }
}
