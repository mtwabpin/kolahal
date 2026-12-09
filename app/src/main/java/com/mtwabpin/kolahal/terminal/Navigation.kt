// LAST_UPDATED: [2026-12-09 Wed 21:11]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which page is open, and the way back from it. The view model holds one as `navigation`. Its own
 * [openScreen], [closeScreen] and the rest hand over to it.
 */
class Navigation(private val host: Host) {
    /** What the pages need from the view model. */
    interface Host {
        /** Clears the message on the GUI pages. */
        fun clearNotice()

        /** Ends Settings' look at home through itself. */
        fun clearPeek()

        /** Runs the setup checks again, for the Setup page and the tour. */
        fun refreshSetup()

        /** Reads the scripts again, for the pages that list them. */
        fun refreshScripts()

        /** Reads the lists of Get more scripts and Get more shaders. */
        fun loadSharedScripts()

        /** Whether those lists have any source yet. */
        fun hasSharedSources(): Boolean
    }

    private val _screen = MutableStateFlow(Screen.TERMINAL)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /**
     * How [screen] last changed, for the transition between two screens. Each change sets it just
     * before it sets [screen]. So the screen that is read from [screen] comes with the move that
     * brought it, or with a newer one when another change is already on its way.
     */
    @Volatile
    var move: ScreenMove = ScreenMove.HOME
        private set

    /** Pages opened from other pages (Settings → Script manager). Back returns through them in order. */
    private val backStack = ArrayDeque<Screen>()

    fun openScreen(screen: Screen) {
        host.clearNotice()
        host.clearPeek()
        synchronized(backStack) {
            val current = _screen.value
            if (screen == Screen.TERMINAL) backStack.clear()
            else if (current != Screen.TERMINAL && current != screen) backStack.addLast(current)
            move = moveTo(screen, ScreenMove.OPEN)
            _screen.value = screen
        }
        if (screen == Screen.SCRIPTS || screen == Screen.SCRIPT_LIBRARY || screen == Screen.GET_SCRIPTS) host.refreshScripts()
        // Get more shaders reads the same lists.
        if (screen == Screen.GET_SCRIPTS || screen == Screen.GET_SHADERS) host.loadSharedScripts()
        if (screen == Screen.SCRIPT_SOURCES && !host.hasSharedSources()) host.loadSharedScripts()
        if (screen == Screen.SETUP || screen == Screen.ONBOARDING) host.refreshSetup()
    }

    /** Settings, Scripts, Shaders and Feeds are tabs of one place. Switching replaces the screen, so Back leaves all of them. */
    fun switchTab(screen: Screen) = switchTo(screen, ScreenMove.TAB)

    /**
     * A sideways swipe on tab [from]: switches to the tab beside it, the next one in the bar's order
     * when [next], else the one before ([tabBeside]). At either end it does nothing. The move says
     * which way, so the new page comes in from the side the finger came from.
     * - A swipe on a tab that is no longer the open screen (one still moving out) does nothing.
     */
    fun swipeTab(from: Screen, next: Boolean) {
        if (_screen.value != from) return
        val to = tabBeside(from, next) ?: return
        switchTo(to, if (next) ScreenMove.NEXT_TAB else ScreenMove.TAB_BEFORE)
    }

    /** [switchTab], with [way] as the move. */
    private fun switchTo(screen: Screen, way: ScreenMove) {
        host.clearNotice()
        host.clearPeek()
        // Next time, Settings opens on its main page, not on the category that was open when the tab changed.
        settingsCategory.value = null
        // A tab opened from a page (Settings → Look & feel → Wallpaper → Shader) leaves that page behind it.
        synchronized(backStack) { backStack.clear() }
        move = moveTo(screen, way)
        _screen.value = screen
        if (screen == Screen.SCRIPTS) host.refreshScripts()
    }

    /** Back from a page: returns to the page it was opened from, or to the terminal. */
    fun closeScreen() {
        host.clearNotice()
        val previous = synchronized(backStack) { backStack.removeLastOrNull() } ?: Screen.TERMINAL
        // A category stays open only while a manager screen opened from it is on top, not after going home.
        if (_screen.value == Screen.SETTINGS && previous == Screen.TERMINAL) settingsCategory.value =
            null
        move = moveTo(previous, ScreenMove.BACK)
        _screen.value = previous
        if (previous == Screen.SCRIPTS) host.refreshScripts()
        if (previous == Screen.SETUP || previous == Screen.ONBOARDING) host.refreshSetup()
    }

    /** Whether [closeScreen] goes to home: no page is waiting under the open one. */
    fun closesToHome(): Boolean = synchronized(backStack) { backStack.isEmpty() }

    /** [way], or [ScreenMove.HOME] when [screen] is home. */
    private fun moveTo(screen: Screen, way: ScreenMove) = if (screen == Screen.TERMINAL) ScreenMove.HOME else way

    /** The open Settings category page. It is kept while a manager screen opened from it is on top. */
    val settingsCategory = mutableStateOf<String?>(null)

    /** The custom theme that the theme builder edits. Null while it creates a new one. */
    val themeBuilderName = mutableStateOf<String?>(null)

    fun openThemeBuilder(name: String?) {
        themeBuilderName.value = name
        openScreen(Screen.THEME_BUILDER)
    }

    /** The placed widget, by its key, whose settings page is open ([Screen.WIDGET_SETTINGS]). */
    val widgetSettingsKey = mutableStateOf<String?>(null)

    /** Opens the settings page of the placed widget [key]. Back returns to the page it was opened from. */
    fun openWidgetSettings(key: String) {
        widgetSettingsKey.value = key
        openScreen(Screen.WIDGET_SETTINGS)
    }

    /** The header module, as `header.left` names it, whose page is open ([Screen.HEADER_MODULE]). */
    val headerModule = mutableStateOf<String?>(null)

    /** Opens the page of header module [module]: its options. Back returns to the page it was opened from. */
    fun openHeaderModule(module: String) {
        headerModule.value = module
        openScreen(Screen.HEADER_MODULE)
    }
}

/** The tabs of one place, in the order of the bar at their bottom. */
internal val TAB_ORDER = listOf(Screen.SETTINGS, Screen.SCRIPTS, Screen.SHADERS, Screen.FEEDS)

/**
 * The tab beside [screen] in [TAB_ORDER]: the next one when [next], else the one before. Null past
 * either end (no wrap-around), and for a screen that is no tab.
 */
internal fun tabBeside(screen: Screen, next: Boolean): Screen? {
    val at = TAB_ORDER.indexOf(screen)
    if (at < 0) return null
    return TAB_ORDER.getOrNull(if (next) at + 1 else at - 1)
}

/** How the open screen last changed ([Navigation.move]). The transition between two screens follows it. */
enum class ScreenMove {
    /** A screen opened from another one ([Navigation.openScreen]): it comes in forward. */
    OPEN,

    /** Back to the screen it was opened from ([Navigation.closeScreen]). */
    BACK,

    /** Another of the tabs Settings, Scripts, Shaders and Feeds ([Navigation.switchTab]). */
    TAB,

    /** The next tab in the bar's order, by a swipe ([Navigation.swipeTab]): it comes in forward. */
    NEXT_TAB,

    /** The tab before, by a swipe ([Navigation.swipeTab]): it comes in as Back does. */
    TAB_BEFORE,

    /** Home, by any of the three. Home comes and goes without a transition. */
    HOME,
}
