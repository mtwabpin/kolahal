package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
        navigation.closeScreen()
        watching.cancel()
        assertEquals(
            listOf(
                Screen.TERMINAL to ScreenMove.HOME,
                Screen.SETTINGS to ScreenMove.OPEN,
                Screen.WIDGETS to ScreenMove.OPEN,
                Screen.SETTINGS to ScreenMove.BACK,
                Screen.FEEDS to ScreenMove.TAB,
                Screen.TERMINAL to ScreenMove.HOME,
            ),
            seen,
        )
    }
}
