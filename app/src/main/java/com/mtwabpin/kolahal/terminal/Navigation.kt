// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which page is open, and the way back from it. The view model holds one as `navigation`. Its own
 * [openScreen], [closeScreen] and the rest hand over to it.
 *
 * Kolahal shows its screens in these windows:
 * - home's (MainActivity): the log, the widgets pages and the Assistant ([Screen.TERMINAL]), and
 *   Arrange widgets ([Screen.WIDGETS]);
 * - the pages' window (PagesActivity), a task of its own with its own card in Recents: every other
 *   screen, with its own back stack ([page]);
 * - a window for each plugin's page (PluginPageActivity), a task of its own too. What it shows is
 *   [PluginWindows]'; navigation knows only that it is in front.
 *
 * [front] says which of them is in front, as navigation last moved it or as Android last showed
 * it (each window reports itself when it comes to the front). [screen] is what the window in front shows.
 * When a window has to come up, go behind or close, [windowAsk] says so, and the window that can do
 * it takes the ask ([takeWindowAsk]).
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

        /** Reads the lists of Get more. */
        fun loadSharedScripts()

        /** Whether those lists have any source yet. */
        fun hasSharedSources(): Boolean
    }

    /** One of the windows that share the view model. */
    sealed interface Window {
        /** Home's. */
        data object HOME : Window

        /** The pages'. */
        data object PAGES : Window

        /** The window of the plugin [script]'s page ([PluginWindows]). */
        data class Plugin(val script: String) : Window
    }

    /** What navigation needs a window to do ([windowAsk]). */
    enum class WindowAsk {
        /** The pages' window comes up, on its page. */
        SHOW_PAGES,

        /** Home comes up. The pages' window stays behind it, with its card. */
        SHOW_HOME,

        /** The pages' window closes, and its card goes. */
        CLOSE_PAGES,
    }

    /**
     * The page the pages' window shows, and the stack it is part of ([stack]). A page that comes while
     * the window is behind starts a stack of its own number, so the window shows it at once instead of
     * moving to it from the page it showed before.
     */
    data class Shown(val screen: Screen, val stack: Int)

    /**
     * A page on the pages' stack. [fromHome]: Back from it returns to home, which opened it.
     * [direct]: Settings, opened on one of its categories by the page under it ([openSettingsCategory]):
     * Back on the category returns to that page. [before] is the category that was open until then, for a
     * Settings page further down the stack.
     */
    private class Entry(val screen: Screen, val fromHome: Boolean, val direct: Boolean = false, val before: String? = null)

    /** Guards the fields below, which change together. */
    private val lock = Any()

    /** The pages' back stack, the open page last. Empty while the pages' window is closed. */
    private val pages = ArrayList<Entry>()

    /** Home's own screen: [Screen.TERMINAL] or [Screen.WIDGETS]. */
    private var home = Screen.TERMINAL

    /** Arrange widgets was opened from a page: its Back brings the pages' window back. */
    private var arrangeFromPages = false

    private var frontWindow: Window = Window.HOME
    private var stackNumber = 0

    private val _screen = MutableStateFlow(Screen.TERMINAL)

    /** What the window in front shows: home's screen, or the open page. */
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _homeScreen = MutableStateFlow(Screen.TERMINAL)

    /** Home's own screen: [Screen.TERMINAL] or [Screen.WIDGETS] (Arrange widgets). */
    val homeScreen: StateFlow<Screen> = _homeScreen.asStateFlow()

    private val _page = MutableStateFlow<Shown?>(null)

    /** The page the pages' window shows. Null while that window is closed. */
    val page: StateFlow<Shown?> = _page.asStateFlow()

    private val _front = MutableStateFlow<Window>(Window.HOME)

    /** The window in front. */
    val front: StateFlow<Window> = _front.asStateFlow()

    private val _windowAsk = MutableStateFlow<WindowAsk?>(null)

    /** What a window has to do now, until one takes it ([takeWindowAsk]). A later ask takes its place. */
    val windowAsk: StateFlow<WindowAsk?> = _windowAsk.asStateFlow()

    /** Takes [ask] when it is still the one waiting: true when this caller is the one to carry it out. */
    fun takeWindowAsk(ask: WindowAsk): Boolean = _windowAsk.compareAndSet(ask, null)

    /**
     * How the pages' window's page last changed, for the transition between two pages. Each change
     * sets it just before it sets [screen]. So the screen that is read from [screen] comes with the
     * move that brought it, or with a newer one when another change is already on its way.
     */
    @Volatile
    var move: ScreenMove = ScreenMove.HOME
        private set

    /** The ask the change being made has for a window, made known by [publish]. */
    private var asked: WindowAsk? = null

    /**
     * Sets the flows from the fields. Called with [lock] held, after each change. The window's ask
     * comes last: a window that follows it may act at once, and it reads the page it is to show.
     */
    private fun publish() {
        val top = pages.lastOrNull()
        if (top == null && frontWindow == Window.PAGES) frontWindow = Window.HOME
        _homeScreen.value = home
        _page.value = top?.let { Shown(it.screen, stackNumber) }
        _front.value = frontWindow
        _screen.value = when (frontWindow) {
            Window.HOME -> home
            Window.PAGES -> top?.screen ?: home
            is Window.Plugin -> Screen.PLUGIN_PAGE
        }
        asked?.let {
            asked = null
            _windowAsk.value = it
        }
    }

    /** Asks a window for [ask], once the change is published ([publish]). [lock] is held. */
    private fun ask(ask: WindowAsk) {
        asked = ask
    }

    fun openScreen(screen: Screen) {
        host.clearNotice()
        host.clearPeek()
        synchronized(lock) {
            when (screen) {
                // The log: the pages' window closes, and home forgets Arrange widgets.
                Screen.TERMINAL -> {
                    // From a plugin's window home comes up over it, and the pages' window stays as it is.
                    if (frontWindow is Window.Plugin) ask(WindowAsk.SHOW_HOME)
                    else if (pages.isNotEmpty()) {
                        clearPages()
                        ask(WindowAsk.CLOSE_PAGES)
                    }
                    home = Screen.TERMINAL
                    arrangeFromPages = false
                    frontWindow = Window.HOME
                    move = ScreenMove.HOME
                }
                // Arrange widgets is home's. Opened from a page, the pages' window waits behind it.
                Screen.WIDGETS -> {
                    if (frontWindow == Window.PAGES && pages.isNotEmpty()) {
                        arrangeFromPages = true
                        ask(WindowAsk.SHOW_HOME)
                    } else {
                        if (home != Screen.WIDGETS) arrangeFromPages = false
                        if (frontWindow is Window.Plugin) ask(WindowAsk.SHOW_HOME)
                    }
                    home = Screen.WIDGETS
                    frontWindow = Window.HOME
                    move = ScreenMove.OPEN
                }

                else -> openPage(screen)
            }
            publish()
        }
        if (screen == Screen.SCRIPTS || screen == Screen.GET_SCRIPTS || screen == Screen.GET_SHADERS) host.refreshScripts()
        // Get plugins and Get shaders: one page, Get more, with one filter or the other.
        if (screen == Screen.GET_SCRIPTS || screen == Screen.GET_SHADERS) host.loadSharedScripts()
        if (screen == Screen.SCRIPT_SOURCES && !host.hasSharedSources()) host.loadSharedScripts()
        if (screen == Screen.SETUP || screen == Screen.ONBOARDING) host.refreshSetup()
    }

    /**
     * Opens [screen], a page. From the pages' window it is opened from the open page. From home it
     * starts the window's stack again, on that page alone, and the window comes up: except from an
     * Arrange widgets that a page opened, where it goes on that page's stack, and Back returns to
     * Arrange widgets. [lock] is held.
     */
    private fun openPage(screen: Screen) {
        val top = pages.lastOrNull()
        if (frontWindow == Window.PAGES && top != null) {
            if (top.screen != screen) pages.add(Entry(screen, fromHome = false))
            move = ScreenMove.OPEN
            return
        }
        if (home == Screen.WIDGETS && arrangeFromPages && top != null) {
            if (top.screen != screen) pages.add(Entry(screen, fromHome = true))
        } else {
            // The pages the window had are left behind. (With none, a category set just before stays.)
            if (pages.isNotEmpty()) clearPages()
            pages.add(Entry(screen, fromHome = false))
        }
        stackNumber++
        frontWindow = Window.PAGES
        move = ScreenMove.OPEN
        ask(WindowAsk.SHOW_PAGES)
    }

    /** Empties the pages' stack. Settings opens on its main page next time. [lock] is held. */
    private fun clearPages() {
        pages.clear()
        stackNumber++
        settingsCategory.value = null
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
        synchronized(lock) {
            val shown = frontWindow == Window.PAGES && pages.isNotEmpty()
            // A tab opened from a page (Settings → Look & feel → Wallpaper → Shader) leaves that page behind it.
            pages.clear()
            pages.add(Entry(screen, fromHome = false))
            if (!shown) {
                stackNumber++
                frontWindow = Window.PAGES
                ask(WindowAsk.SHOW_PAGES)
            }
            move = way
            publish()
        }
        if (screen == Screen.SCRIPTS) host.refreshScripts()
    }

    /**
     * Back, in the window in front. On a page: the page it was opened from, home when home opened it,
     * and the window closes after its last page. On Arrange widgets: the page that opened it, or the log.
     * A plugin's window has a Back of its own ([PluginPageRuns.left]).
     */
    fun closeScreen() {
        host.clearNotice()
        val shown = synchronized(lock) {
            if (frontWindow == Window.PAGES && pages.isNotEmpty()) closePage()
            else if (frontWindow == Window.HOME && home == Screen.WIDGETS) {
                home = Screen.TERMINAL
                if (arrangeFromPages && pages.isNotEmpty()) {
                    frontWindow = Window.PAGES
                    move = ScreenMove.BACK
                    ask(WindowAsk.SHOW_PAGES)
                } else move = ScreenMove.HOME
                arrangeFromPages = false
            }
            publish()
            _screen.value
        }
        if (shown == Screen.SCRIPTS) host.refreshScripts()
        if (shown == Screen.SETUP || shown == Screen.ONBOARDING) host.refreshSetup()
    }

    /** Back on the open page. [lock] is held. */
    private fun closePage() {
        val closed = pages.removeAt(pages.size - 1)
        if (pages.isEmpty()) {
            // A category stays open only while a manager screen opened from it is on top, not after going home.
            if (closed.screen == Screen.SETTINGS) settingsCategory.value = null
            stackNumber++
            frontWindow = Window.HOME
            move = ScreenMove.HOME
            ask(WindowAsk.CLOSE_PAGES)
        } else if (closed.fromHome) {
            // Home opened it: home comes back, and the window waits behind it on the page below.
            stackNumber++
            frontWindow = Window.HOME
            move = ScreenMove.BACK
            ask(WindowAsk.SHOW_HOME)
        } else move = ScreenMove.BACK
        if (closed.direct && pages.isNotEmpty()) settingsCategory.value = closed.before
    }

    /**
     * For Arrange widgets: whether its Back goes to the log (and it zooms into its page), not to the
     * page that opened it.
     */
    fun closesToHome(): Boolean = synchronized(lock) { !(arrangeFromPages && pages.isNotEmpty()) }

    /**
     * A widget was placed from the picker: the picker closes and home shows Arrange widgets. The
     * pages' window closes when the picker was its only page, and otherwise waits behind home.
     */
    fun widgetPlaced() {
        host.clearNotice()
        synchronized(lock) {
            if (pages.lastOrNull()?.screen == Screen.WIDGET_PICKER) {
                pages.removeAt(pages.size - 1)
                stackNumber++
                if (pages.isEmpty()) {
                    settingsCategory.value = null
                    ask(WindowAsk.CLOSE_PAGES)
                } else ask(WindowAsk.SHOW_HOME)
            }
            // Opened from the log or a widgets page, Arrange widgets goes back there.
            if (home != Screen.WIDGETS || pages.isEmpty()) arrangeFromPages = false
            home = Screen.WIDGETS
            frontWindow = Window.HOME
            move = ScreenMove.OPEN
            publish()
        }
    }

    /** A Home press: home returns to the log. The pages' window keeps its pages, and its card. */
    fun homeToLog() {
        synchronized(lock) {
            home = Screen.TERMINAL
            arrangeFromPages = false
            frontWindow = Window.HOME
            publish()
        }
    }

    /** Home's window is in front (it resumed): Home, Recents or the pages' window closing brought it. */
    fun homeInFront() {
        synchronized(lock) {
            if (frontWindow == Window.HOME) return
            frontWindow = Window.HOME
            publish()
        }
    }

    /** The pages' window is in front (it resumed): from Recents, or after navigation asked for it. */
    fun pagesInFront() {
        synchronized(lock) {
            if (frontWindow == Window.PAGES || pages.isEmpty()) return
            frontWindow = Window.PAGES
            publish()
        }
    }

    /** The window of the plugin [script]'s page is in front: it resumed, or it was touched beside another window. */
    fun pluginInFront(script: String) {
        synchronized(lock) {
            frontWindow = Window.Plugin(script)
            publish()
        }
    }

    /**
     * The window of the plugin [script]'s page closed for good. If nothing of Kolahal's came to the front since, home
     * counts as in front: what is asked of a window then is home's to do.
     */
    fun pluginClosed(script: String) {
        synchronized(lock) {
            if (frontWindow != Window.Plugin(script)) return
            frontWindow = Window.HOME
            publish()
        }
    }

    /**
     * Brings the pages' window back over home, on the page it was left on. For the tour and Setup: Android goes to
     * home by itself when Kolahal is made the home app from there. Nothing when another page or none is open.
     */
    fun backToSetup() {
        synchronized(lock) {
            val top = pages.lastOrNull()?.screen
            if (frontWindow == Window.PAGES || (top != Screen.ONBOARDING && top != Screen.SETUP)) return
            frontWindow = Window.PAGES
            move = ScreenMove.BACK
            ask(WindowAsk.SHOW_PAGES)
            publish()
        }
    }

    /**
     * The pages' window that showed stack [stack] ([Shown.stack]) closed for good: Back on its first
     * page, which Android handles, or a close asked for. A window reports this late, once it is gone.
     * A newer stack is the next window's, opened while this one was closing: it stays.
     */
    fun pagesClosed(stack: Int) {
        synchronized(lock) {
            if (pages.isEmpty() || stack != stackNumber) return
            clearPages()
            arrangeFromPages = false
            publish()
        }
        takeWindowAsk(WindowAsk.CLOSE_PAGES)
        takeWindowAsk(WindowAsk.SHOW_HOME)
    }

    /** Whether the open page is the first on the pages' stack: Back there closes the window. */
    fun onFirstPage(): Boolean = synchronized(lock) { pages.size <= 1 }

    /**
     * The pages' stack as words, for the window to keep when Android may stop the process: each
     * page's name, with [FROM_HOME] after it when home opened it, then [DIRECT] and the category before
     * for Settings opened on a category ([Entry]).
     */
    fun savedPages(): ArrayList<String> = synchronized(lock) {
        pages.mapTo(ArrayList()) {
            it.screen.name + (if (it.fromHome) FROM_HOME else "") + if (it.direct) DIRECT + it.before.orEmpty() else ""
        }
    }

    /**
     * Puts back the pages' stack that [savedPages] gave, when the window is built again in a new
     * process. Nothing changes when the stack has pages already (the process lived on), or when
     * [saved] names none. A plugin's page is left out: up to 1.27.0 it was one of these pages, and it
     * has a window of its own now. Returns whether it put them back.
     */
    fun restorePages(saved: List<String>): Boolean {
        val entries = saved.mapNotNull { word ->
            val fromHome = word.substringBefore(DIRECT).endsWith(FROM_HOME)
            runCatching { Screen.valueOf(savedPageName(word)) }.getOrNull()
                ?.takeIf { it != Screen.TERMINAL && it != Screen.WIDGETS && it != Screen.PLUGIN_PAGE }
                ?.let { Entry(it, fromHome, direct = DIRECT in word, before = word.substringAfter(DIRECT, "").ifEmpty { null }) }
        }
        if (entries.isEmpty()) return false
        synchronized(lock) {
            if (pages.isNotEmpty()) return false
            pages.addAll(entries)
            stackNumber++
            move = ScreenMove.HOME
            publish()
        }
        return true
    }

    /** The open Settings category page. It is kept while a manager screen opened from it is on top. */
    val settingsCategory = mutableStateOf<String?>(null)

    /**
     * Opens Settings on category [id]. From a page (the gear on the Plugins and Shaders tabs), Back on the
     * category returns to that page ([categoryClosesToPage]). From home (the Assistant's settings), it goes
     * to Settings' main page.
     */
    fun openSettingsCategory(id: String) {
        val before = settingsCategory.value
        val under = synchronized(lock) { pages.size }
        openScreen(Screen.SETTINGS)
        synchronized(lock) {
            // One more page than before: Settings is over the page that asked. From home the stack starts again.
            if (under > 0 && pages.size == under + 1) {
                val top = pages.removeAt(under)
                pages.add(Entry(top.screen, top.fromHome, direct = true, before = before))
            }
        }
        settingsCategory.value = id
    }

    /** Whether Back on Settings' open category returns to the page that opened it ([openSettingsCategory]), not to Settings' main page. */
    fun categoryClosesToPage(): Boolean = synchronized(lock) { pages.lastOrNull()?.direct == true }

    /** The custom theme that the theme builder edits. Null while it creates a new one. */
    val themeBuilderName = mutableStateOf<String?>(null)

    /** A theme in the theme builder with changes that aren't saved: its name and its colors, as typed and picked. */
    data class UnsavedTheme(val name: String, val colors: Map<String, Int>)

    /**
     * What the theme builder has not saved, by the theme it edits (null: a new one). It outlives the builder's page, which
     * goes without a question when home opens another page. Main thread.
     */
    val unsavedThemes = HashMap<String?, UnsavedTheme>()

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

    /** The id of the plugin whose stored data is open ([Screen.PLUGIN_DATA]). */
    val pluginData = mutableStateOf<Long?>(null)

    /** Opens the Stored data page of the plugin [id]. Back returns to the page it was opened from. */
    fun openPluginData(id: Long) {
        pluginData.value = id
        openScreen(Screen.PLUGIN_DATA)
    }

    companion object {
        /** Marks a saved page that home opened ([savedPages]). */
        private const val FROM_HOME = "!"

        /** Marks a saved Settings page opened on a category by the page under it. The category open before follows it. */
        private const val DIRECT = ">"

        /** The screen's name in a word of [savedPages]. */
        fun savedPageName(word: String): String = word.substringBefore(DIRECT).removeSuffix(FROM_HOME)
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
