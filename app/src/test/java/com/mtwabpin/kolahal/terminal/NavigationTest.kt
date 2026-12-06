// LAST_UPDATED: [2026-12-05 Sat 03:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.pageWay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * How the open screen last changed ([Navigation.move]), which the transition between two screens
 * follows: open, back, another tab, or home.
 */
class NavigationTest {
    private val navigation = Navigation(object : Navigation.Host {
        override fun clearNotice() = Unit
        override fun clearPeek() = Unit
        override fun refreshSetup() = Unit
        override fun refreshScripts() = Unit
        override fun loadSharedScripts() = Unit
        override fun hasSharedSources() = true
    })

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
}
