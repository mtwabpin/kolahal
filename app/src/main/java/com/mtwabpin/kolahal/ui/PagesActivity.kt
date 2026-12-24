// LAST_UPDATED: [2026-12-24 Thu 15:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.PluginPageStack
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.ui.settings.PEEK_FADE_MS
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.WidgetBinder
import com.mtwabpin.kolahal.widgets.WidgetHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The pages' window: Settings, Plugins, Shaders, Feeds, `gui config`, the tour, Setup and every other
 * page that isn't home's, in a window of its own with one card in Recents, as Android's own Settings.
 * Home (MainActivity) keeps the log, the widgets pages, the Assistant and Arrange widgets.
 *
 * - It shares home's view model ([SharedTerminal]): the same settings, scripts, notices and navigation.
 *   Navigation decides which page shows and when the window comes up, goes behind home or closes
 *   ([Navigation.windowAsk]); this window carries out what is its to do.
 * - Its pages move on Material's shared axis ([ScreenTransition]). Back on its first page is Android's:
 *   the window closes with Android's own animation ([LocalFirstPage]), and its card goes.
 * - Home's Home button leaves it as it is: its card in Recents returns to the page that was open.
 *   Built again in a new process (from Recents, after Android stopped Kolahal), it opens on that page.
 * - Settings, Shaders and `gui config` draw home under themselves while the eye is held or a look
 *   slider dragged ([com.mtwabpin.kolahal.ui.settings.HomeUnder]), and a shader's sheet has home as its picture for as long
 *   as it is open ([com.mtwabpin.kolahal.ui.settings.HomePicture]). Then the window shows the phone's
 *   wallpaper behind it, as home does, when home's look shows the wallpaper; at rest it is solid, so no
 *   wallpaper draws behind it.
 */
class PagesActivity : WindowActivity() {
    private val vm: TerminalViewModel by lazy { SharedTerminal.of(this) }

    private val asks = WindowAsks(this, Navigation.Window.PAGES) { vm }

    /** Adds an app's widget from the picker. Once placed, home shows it in Arrange widgets. */
    private val widgetBinder = WidgetBinder(this) { _ -> vm.widgetPlaced() }

    /** Whether the wallpaper shows behind the window now (a look at home through a page). */
    private var showsWallpaper = false

    /** Whether a page has home as its picture and the wallpaper shows through home there ([homePicture]). */
    private val pictureWallpaper = MutableStateFlow(false)

    /**
     * The stack ([Navigation.Shown.stack]) this window shows, the last navigation gave it before it
     * began to close. A stack that comes after is the next window's ([onDestroy]). Main thread.
     */
    private var shownStack: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A surface that can be see-through, for the wallpaper behind a look at home. It can't change once the surface exists.
        window.setFormat(PixelFormat.TRANSLUCENT)
        // Android's starting window (its color, while the window draws its first page) goes the moment the
        // page is drawn, not in a fade over it: the page shows at once.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { it.remove() }
        vm.page // Holds the shared view model from here on (SharedTerminal.of).
        alive += 1
        // A page's widget was being added when Android stopped Kolahal. Its result is still coming.
        widgetBinder.restore(savedInstanceState)
        asks.start()
        if (savedInstanceState != null) restore(savedInstanceState)
        if (savedInstanceState == null) openAsked(intent)
        // Nothing asked and nothing kept: Settings.
        if (vm.page.value == null) vm.openScreen(Screen.SETTINGS)
        followNavigation()
        followPeek()
        setWindowContent { Pages() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openAsked(intent)
    }

    /** A page asked for from outside ([open] with a screen): the feed reader's Settings. */
    private fun openAsked(intent: Intent) {
        val name = intent.getStringExtra(EXTRA_SCREEN) ?: return
        val screen = runCatching { Screen.valueOf(name) }.getOrNull() ?: return
        if (screen != Screen.TERMINAL && screen != Screen.WIDGETS) vm.openScreen(screen)
    }

    /**
     * Does what navigation asks of this window. A window that is closing takes no ask: what is asked
     * then is for the window that opens next, or for home.
     */
    private fun followNavigation() {
        lifecycleScope.launch {
            vm.page.collect { shown -> if (shown != null && !isFinishing) shownStack = shown.stack }
        }
        lifecycleScope.launch {
            vm.windowAsk.collect { ask ->
                if (isFinishing) return@collect
                when (ask) {
                    // Home comes up over this window, which waits behind it with its card.
                    Navigation.WindowAsk.SHOW_HOME -> if (vm.takeWindowAsk(ask)) {
                        runCatching { startActivity(Intent(this@PagesActivity, MainActivity::class.java)) }
                    }

                    Navigation.WindowAsk.CLOSE_PAGES -> if (vm.takeWindowAsk(ask)) close()
                    // In front already: nothing to bring up. Behind home, home brings it up.
                    Navigation.WindowAsk.SHOW_PAGES ->
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.takeWindowAsk(ask)

                    null -> Unit
                }
            }
        }
    }

    /**
     * While a page shows home through itself ([TerminalViewModel.peek]), the window shows the phone's
     * wallpaper behind it when home's look does: also once a slider being dragged turns it on. It goes
     * after the look ends and home has faded out. The same while a page's picture is home ([homePicture]).
     */
    private fun followPeek() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(vm.peek, config.version, pictureWallpaper) { peek, _, picture ->
                    picture || (peek != null && homeShowsWallpaper())
                }.collectLatest { shows ->
                    if (!shows && showsWallpaper) delay(PEEK_FADE_MS.toLong())
                    showWallpaper(shows)
                }
            }
        }
    }

    /**
     * A page draws home as its picture, and the phone's [wallpaper] shows through it, or doesn't: with a shader that brings its
     * own ground nothing of it does, and no live wallpaper needs to draw. False once the page's picture is another.
     */
    internal fun homePicture(wallpaper: Boolean) {
        pictureWallpaper.value = wallpaper
    }

    /** Whether home's window shows the phone's wallpaper: `log.wallpaper` or `widgets.wallpaper`. */
    private fun homeShowsWallpaper(): Boolean =
        config[Keys.LOG_WALLPAPER] > 0 || (config[Keys.WIDGETS_SHOW] && config[Keys.WIDGETS_WALLPAPER] > 0)

    private fun showWallpaper(on: Boolean) {
        if (on == showsWallpaper) return
        showsWallpaper = on
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        applyTheme()
    }

    override fun windowBackground(): Int =
        if (showsWallpaper) android.graphics.Color.TRANSPARENT else Term.bg.toArgb()

    /** The pages, one at a time, and the questions over them while this window is in front. */
    @androidx.compose.runtime.Composable
    private fun Pages() {
        val shown by vm.page.collectAsStateWithLifecycle()
        // The last page stays drawn while the window closes.
        val page = lastShown(shown)
        // Each page keeps its state (filters, search, scroll) while another is in front of it, and
        // loses it once it is off the stack.
        val saved = rememberSaveableStateHolder()
        LaunchedEffect(shown) {
            val stack = vm.savedPages().map { Navigation.savedPageName(it) }.toSet()
            Screen.entries.filter { it.name !in stack }.forEach { saved.removeState(it.name) }
        }
        if (page != null) key(page.stack) {
            SideEffect { drawnStack = page.stack }
            ScreenTransition(page.screen, move = { vm.screenMove }) { drawn ->
                CompositionLocalProvider(LocalFirstPage provides (drawn == page.screen && vm.onFirstPage())) {
                    saved.SaveableStateProvider(drawn.name) { PageContent(vm, drawn) { widgetBinder.add(it) } }
                }
                // A page moving out takes Back and does nothing, as on home (MainActivity).
                if (drawn != page.screen) BackHandler { }
            }
        }
        val front by vm.front.collectAsStateWithLifecycle()
        if (front == Navigation.Window.PAGES) WindowQuestions(vm, overHome = false)
    }

    override fun onStart() {
        super.onStart()
        vm.onPagesStarted(true)
    }

    override fun onStop() {
        super.onStop()
        vm.onPagesStarted(false)
    }

    override fun onResume() {
        super.onResume()
        vm.onPagesResumed()
    }

    override fun onPause() {
        super.onPause()
        vm.onPagesPaused()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_PAGES, vm.savedPages())
        outState.putString(KEY_CATEGORY, vm.settingsCategory.value)
        outState.putString(KEY_THEME, vm.themeBuilderName.value)
        outState.putString(KEY_WIDGET, vm.widgetSettingsKey.value)
        outState.putString(KEY_MODULE, vm.headerModule.value)
        // A plugin's page as it shows: its plugin, the run's words, the page, the widget whose options
        // its taps have, and when it was shown, for its age, and the plugin's pages under it. One still
        // loading gives way to the page under it, or isn't kept.
        PluginPageStack.kept(vm.pluginPage.value)?.let { p ->
            PluginPageStack.savedTop(p)?.let { top ->
                outState.putStringArray(KEY_PLUGIN_PAGE, top)
                outState.putLong(KEY_PLUGIN_PAGE_AT, p.shownAt)
                outState.putStringArrayList(KEY_PLUGIN_PAGES_UNDER, PluginPageStack.saved(p))
            }
        }
        widgetBinder.save(outState)
    }

    /** The pages kept by [onSaveInstanceState], when this process didn't have them any more. */
    private fun restore(state: Bundle) {
        val pages = state.getStringArrayList(KEY_PAGES) ?: return
        // Without its page, a plugin page is left off the stack. Its plugin's pages under it come back
        // with it, for its widget too.
        val pluginPage = PluginPageStack.restoredTop(state.getStringArray(KEY_PLUGIN_PAGE), state.getLong(KEY_PLUGIN_PAGE_AT, 0))
            ?.let { PluginPageStack.restored(it, state.getStringArrayList(KEY_PLUGIN_PAGES_UNDER)) }
        if (!vm.restorePages(pages, pluginPage)) return
        vm.settingsCategory.value = state.getString(KEY_CATEGORY)
        vm.themeBuilderName.value = state.getString(KEY_THEME)
        vm.widgetSettingsKey.value = state.getString(KEY_WIDGET)
        vm.headerModule.value = state.getString(KEY_MODULE)
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult, which reports here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        widgetBinder.onActivityResult(requestCode, resultCode)
    }

    override fun onDestroy() {
        alive -= 1
        // A window opened while this one closed may be up already: what it drew stays.
        if (alive == 0) drawnStack = null
        // Closed for good (Back on the first page, or a close asked for): navigation forgets the pages
        // this window showed. A page opened while it closed is in the next window, and stays.
        if (isFinishing) shownStack?.let { vm.onPagesClosed(it) }
        // Release the widget views a look at the widgets page made here, as home does.
        WidgetHost.get(this).releaseViews(this)
        SharedTerminal.release(this)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SCREEN = "com.mtwabpin.kolahal.extra.SCREEN"
        private const val EXTRA_FRESH = "com.mtwabpin.kolahal.extra.FRESH"
        private const val KEY_PAGES = "pages"
        private const val KEY_CATEGORY = "pages.category"
        private const val KEY_THEME = "pages.theme"
        private const val KEY_WIDGET = "pages.widget"
        private const val KEY_PLUGIN_PAGE = "pages.plugin-page"
        private const val KEY_PLUGIN_PAGE_AT = "pages.plugin-page-at"
        private const val KEY_PLUGIN_PAGES_UNDER = "pages.plugin-pages-under"
        private const val KEY_MODULE = "pages.module"

        /** How many of these windows exist now (0 or 1). Main thread. */
        @Volatile
        var alive = 0
            private set

        /**
         * The stack ([Navigation.Shown.stack]) whose page the window drew last, while it exists. Main thread.
         * Android shows the window's last picture as it comes back, so a page that is not this stack's
         * must not come up with that picture ([open]).
         */
        @Volatile
        var drawnStack: Int? = null
            private set

        /**
         * Brings the window up: on the page navigation has open, or on [screen] when given (from
         * outside home, as the feed reader's Settings). A task of its own, found again if it exists.
         * - [fresh]: the page isn't the one the window drew last (a page opened from home starts the
         *   stack again). Android brings a window back showing its last picture until it draws again:
         *   the page it had (Settings → Widgets) would show before the page asked for (the widget
         *   picker). Android shows that picture only for an intent that carries nothing new, so this
         *   one carries a mark, and the window comes up once it has drawn the page asked for.
         */
        fun open(context: Context, screen: Screen? = null, fresh: Boolean = false) {
            val intent = Intent(context, PagesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (screen != null) intent.putExtra(EXTRA_SCREEN, screen.name)
            if (fresh) intent.putExtra(EXTRA_FRESH, true)
            context.startActivity(intent)
        }
    }
}
