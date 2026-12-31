// REVIEWED: no
package com.mtwabpin.kolahal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.apps.PackageEvents
import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.control.WallpaperMatch
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeEntry
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.WidgetsStart
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.UsageWatch
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.RuleDraft
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.HiddenBars
import com.mtwabpin.kolahal.ui.HidesBars
import com.mtwabpin.kolahal.ui.PagesActivity
import com.mtwabpin.kolahal.ui.WindowAsks
import com.mtwabpin.kolahal.ui.editor.ScriptEditorActivity
import com.mtwabpin.kolahal.ui.editor.ShaderEditorActivity
import com.mtwabpin.kolahal.ui.CONFIG_ASSETS_PATHS
import com.mtwabpin.kolahal.ui.UserInput
import com.mtwabpin.kolahal.ui.barIcons
import com.mtwabpin.kolahal.ui.barIconsAgain
import com.mtwabpin.kolahal.ui.hideBars
import com.mtwabpin.kolahal.ui.home.HomeClock
import com.mtwabpin.kolahal.ui.home.HomeScreenOverlay
import com.mtwabpin.kolahal.ui.home.HomeWindow
import com.mtwabpin.kolahal.ui.home.LocalHomeWindow
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.home.LaterPickSheet
import com.mtwabpin.kolahal.ui.home.PageTurn
import com.mtwabpin.kolahal.ui.home.ResumeProfileDialog
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.ui.home.rememberPageTurns
import com.mtwabpin.kolahal.ui.home.turnTo
import com.mtwabpin.kolahal.ui.home.turnedBy
import com.mtwabpin.kolahal.ui.rules.RuleSheetOverHome
import com.mtwabpin.kolahal.ui.theme.HomePage
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.LocalHomePage
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.TermFonts
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import com.mtwabpin.kolahal.ui.theme.darkTheme
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import com.mtwabpin.kolahal.ui.widgets.LocalWidgetsShown
import com.mtwabpin.kolahal.ui.widgets.WidgetPanel
import com.mtwabpin.kolahal.ui.widgets.WidgetsStrip
import com.mtwabpin.kolahal.ui.widgets.WidgetsScreen
import com.mtwabpin.kolahal.widgets.WidgetBinder
import com.mtwabpin.kolahal.widgets.WidgetHost
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Home: the log, the widgets pages and the Assistant, and Arrange widgets ([Screen.WIDGETS]). Every
 * other page opens in the pages' window ([PagesActivity]), and each plugin's page in one of its own
 * ([com.mtwabpin.kolahal.ui.PluginPageActivity]). They share this window's view model ([SharedTerminal]).
 */
class MainActivity : ComponentActivity(), HidesBars {
    private val vm: TerminalViewModel by lazy { SharedTerminal.of(this) }

    // Every sheet and dialog over home and the other screens hides what home hides (DialogBars).
    override val hiddenBars: HiddenBars get() = HiddenBars.of(vm.config[Keys.SCREEN_HIDE_BARS])

    /** Pickers and permissions that home's screens ask for ([WindowAsks]). */
    private val asks = WindowAsks(this, { Navigation.Window.HOME }) { vm }

    /** The add-a-widget flow (bind permission and configure activity). */
    private val widgetBinder = WidgetBinder(this) { _ -> vm.widgetPlaced() }

    override fun onStart() {
        super.onStart()
        SharedTerminal.homes.start(this)
        (application as? LauncherApp)?.homeShown()
        WidgetHost.get(this).startListening()
        DeviceStatus.get(this).watchBattery(true)
        DeviceStatus.get(this).homeShown()
        // Show the current time from the first frame back.
        HomeClock.acquire(this)
        // A window of its own (Notes, the text editor) applies the kept theme when it shows. Settings
        // may be showing another one here before it is kept, so home applies that one again.
        if (vm.previewed != null) applyTheme()
        vm.onStarted(true)
        // After the clean screen is applied (at the lock, or just above), so the first frame shows it.
        showContent()
    }

    override fun onStop() {
        hideIfScreenGoesOff()
        super.onStop()
        stoppedSinceResume = true
        HomeClock.release(this)
        // Another window of home shows already ([StartedWindows]): the log, the battery and the widgets go on for it.
        if (!SharedTerminal.homes.stop(this)) return
        WidgetHost.get(this).stopListening()
        DeviceStatus.get(this).watchBattery(false)
        vm.onStarted(false)
    }

    override fun onDestroy() {
        // Release the widget views kept for a return to home, because this activity created them.
        WidgetHost.get(this).releaseViews(this)
        SharedTerminal.release(this)
        super.onDestroy()
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult, which reports here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        widgetBinder.onActivityResult(requestCode, resultCode)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        shownConfig = android.content.res.Configuration(resources.configuration)
        asks.start()
        // A widget was being added when Android stopped the launcher. Its result is still coming.
        widgetBinder.restore(savedInstanceState)
        if (vm.ruleSheet.value == null) vm.ruleSheet.value = savedInstanceState?.getStringArrayList(RULE_SHEET)?.let(RuleDraft::restored)
        // Use a translucent surface from the start, so the phone's wallpaper can show behind home
        // (log.wallpaper, widgets.wallpaper). The format can't change after the surface exists. (When
        // we tried, the window kept an opaque surface, and the pages' faint color piled up over old
        // frames.) When no wallpaper shows, the page color behind everything keeps home looking solid.
        window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        // The first frame's text waits for the terminal font: read it ahead on another thread.
        Thread({ TermFonts.preload(applicationContext, Config.get(applicationContext)[Keys.FONT]) }, "font").start()
        followTheme()
        handleEvents()
        followNavigation()
        setHomeContent()
    }

    /**
     * Does what navigation asks of home's window ([Navigation.windowAsk]): it brings the pages' window
     * up when a page opens from home, also while home is behind another app (a script's
     * `launcher.run`). What is the pages' window's to do waits for it while it exists.
     */
    private fun followNavigation() {
        lifecycleScope.launch {
            vm.windowAsk.collect { ask ->
                when (ask) {
                    Navigation.WindowAsk.SHOW_PAGES -> if (vm.takeWindowAsk(ask)) runCatching {
                        PagesActivity.open(this@MainActivity, fresh = vm.page.value?.stack != PagesActivity.drawnStack)
                    }
                    Navigation.WindowAsk.SHOW_HOME -> if (PagesActivity.alive == 0 && vm.takeWindowAsk(ask)) {
                        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                            runCatching { startActivity(Intent(this@MainActivity, MainActivity::class.java)) }
                        }
                    }

                    Navigation.WindowAsk.CLOSE_PAGES -> if (PagesActivity.alive == 0) vm.takeWindowAsk(ask)
                    null -> Unit
                }
            }
        }
    }

    /**
     * Applies the theme now, and again whenever settings, a previewed value or the screen change.
     * Also writes what the live wallpaper draws with, for its own process.
     */
    private fun followTheme() {
        applyPhoneColors()
        // The theme follows settings without reading config state in composition. Reading it there
        // would recompose the whole tree on every settings change.
        lifecycleScope.launch { vm.config.version.collect { applyTheme() } }
        // What the live wallpaper draws with, for its own process.
        // Not in a plain start, which draws no shader: the live wallpaper keeps what it has ([PlainStart]).
        if (WallpaperChoice.supported && !PlainStart.on) {
            lifecycleScope.launch { WallpaperWriter.run(applicationContext) }
            lifecycleScope.launch { WallpaperWriter.look(applicationContext, lifecycle) }
        }
        // Unlocks, screen time and the open to-dos for the shaders that follow them, here and in the live wallpaper.
        if (Shaders.supported && !PlainStart.on) lifecycleScope.launch {
            UsageWatch.run(applicationContext, lifecycle)
        }
        // The window for a one-off shader over another app, in a build that has it (app/build.gradle.kts).
        if (BuildConfig.SHADER_OVER_APPS) com.mtwabpin.kolahal.ui.shaders.ShaderOverlay.install(application)
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow { vm.previewed }.collect { applyTheme() }
        }
        lifecycleScope.launch { vm.screen.collect { if (vm.livePreview != null) applyTheme() } }
    }

    /**
     * A run from the script editor's window can ask home for a question or a screen of its own while
     * that window is in front. Home comes to the front for it: nobody would see it behind the window.
     */
    private fun handleEvents() {
        lifecycleScope.launch {
            vm.asksForHome.collect { asks ->
                if (asks && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    runCatching { startActivity(Intent(this@MainActivity, MainActivity::class.java)) }
                }
            }
        }
    }

    /**
     * The window's content: home, Arrange widgets, and the dialogs over them. The pages ([PagesActivity])
     * and the script and shader editors ([ScriptEditorActivity], [ShaderEditorActivity]) are windows of
     * their own.
     */
    private fun setHomeContent() {
        setContent {
            KolahalTheme {
                // A launcher never "goes back" from the home screen.
                BackHandler { }
                val screen by vm.homeScreen.collectAsStateWithLifecycle()
                // Kept here, above home: home is built again when Arrange widgets closes, and comes back as it was left.
                val homeReturn = androidx.compose.runtime.remember { com.mtwabpin.kolahal.ui.home.HomeReturn() }
                if (screen == Screen.TERMINAL) HomePager(vm) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                        TerminalScreen(vm, back = homeReturn)
                        // `top`, `decode`, the screensaver and the other screens run over the log page until a key or a tap.
                        HomeScreenOverlay(vm)
                    }
                } else androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    // Arrange widgets draws its own background, with the window showing through its pages
                    // as it does through home's widgets pages. Adding a widget needs this activity.
                    WidgetsScreen(
                        vm,
                        onSettings = { widgetBinder.reconfigure(it) },
                        onReAdd = { entry, w -> widgetBinder.add(entry, w.key) })
                }
                // A widget's or a log line's form, over the widgets pages and the log alike, in either style.
                if (screen == Screen.TERMINAL) com.mtwabpin.kolahal.ui.forms.FormHost(vm)
                // `api`: the script editor's reference over home, in either style. Each language keeps
                // where its page was, as the editor does for a script.
                val referenceLang by vm.reference.collectAsStateWithLifecycle()
                val homeReferences = androidx.compose.runtime.remember {
                    HashMap<com.mtwabpin.kolahal.data.ScriptLang, com.mtwabpin.kolahal.ui.reference.ReferenceState>()
                }
                // It comes in and goes as the pages opened from home do (shared axis), showing its last language
                // while it goes.
                val shownLang = com.mtwabpin.kolahal.ui.lastShown(referenceLang)
                val pageMotion = com.mtwabpin.kolahal.ui.rememberPageMotion()
                androidx.compose.animation.AnimatedVisibility(
                    visible = referenceLang != null,
                    enter = pageMotion.enter,
                    exit = pageMotion.exit,
                ) {
                    shownLang?.let { lang ->
                        com.mtwabpin.kolahal.ui.reference.ReferenceOverHome(
                            lang,
                            homeReferences.getOrPut(lang) { com.mtwabpin.kolahal.ui.reference.ReferenceState() },
                            onClose = vm::closeReference,
                            onCopy = vm::copyFromReference,
                        )
                    }
                }
                // The access questions, while home is the window in front; the pages' window asks them itself.
                val front by vm.front.collectAsStateWithLifecycle()
                if (front == Navigation.Window.HOME) WindowQuestions(vm, overHome = screen == Screen.TERMINAL)
                // A tap on an app whose profile is paused or locked, on any page of home: resume it and open the app?
                val resuming by vm.resumeAsk.collectAsStateWithLifecycle()
                resuming?.let { app ->
                    ResumeProfileDialog(
                        app,
                        onResume = { vm.answerResume(true) },
                        onDismiss = { vm.answerResume(false) })
                }
                // Pick… in a log line's sheet.
                val picking by vm.timePick.collectAsStateWithLifecycle()
                picking?.let { picked -> LaterPickSheet(onDismiss = vm::closeTimePick, onDone = picked) }
                // Next time… in a log line's sheet.
                RuleSheetOverHome(vm.ruleSheet, onSave = vm::addRule)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        widgetBinder.save(outState)
        // The rule in an open sheet: Android may stop the process behind another app.
        vm.ruleSheet.value?.let { outState.putStringArrayList(RULE_SHEET, it.saved()) }
    }

    override fun onResume() {
        super.onResume()
        stoppedSinceResume = false
        showContent()
        vm.onResume()
        if (hasWindowFocus()) vm.onWindowFocused()
        PackageEvents.get(this).recheck()
        CallEvents.get(this).check()
    }

    override fun onPause() {
        hideIfScreenGoesOff()
        super.onPause()
        vm.onPause()
    }

    // Each touch and key, for the idle screensaver's wait (screen.saver-after) and for what stands still without one.
    override fun onUserInteraction() {
        super.onUserInteraction()
        vm.onUserInput()
        UserInput.came()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            // Only a Home press while home is showing resets the prompt ([isHomePress]).
            // Returning from another app keeps what was typed.
            val press = isHomePress(
                focused = hasWindowFocus(),
                broughtToFront = (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) != 0,
                stopped = stoppedSinceResume,
                ownWindowOpen = vm.homeWindowOpen,
            )
            // As a stock launcher closes its menus, every Home intent closes home's sheets, and a
            // sheet that is still waiting for the keyboard doesn't open.
            vm.closeSheets()
            if (press) vm.onHomePressed()
        }
    }

    /** Whether home's content is hidden as the screen goes off ([hideIfScreenGoesOff]). */
    private var contentHidden = false

    /**
     * log.fresh-on-lock: as the screen goes off, home's content (the log, the header, the prompt) is hidden
     * at once, so the frames drawn while the keyguard comes in, and the picture of home Android (or the
     * phone's own lock screen) keeps to show as the keyguard goes away, show home empty: its page color,
     * or the wallpaper when home shows it. Hidden at the View level, so the next frame draws it, with no
     * recomposition. Called first in onPause and onStop
     * ([com.mtwabpin.kolahal.terminal.HomeSession.hidesAsScreenGoesOff]).
     * [showContent] undoes it as home comes back, after the clean screen is applied.
     */
    private fun hideIfScreenGoesOff() {
        if (contentHidden) return
        val interactive = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        if (!com.mtwabpin.kolahal.terminal.HomeSession.hidesAsScreenGoesOff(vm.config[Keys.LOG_FRESH_ON_LOCK], interactive)) return
        findViewById<android.view.View>(android.R.id.content)?.alpha = 0f
        contentHidden = true
    }

    /** Home shows again (onStart, or onResume after a pause alone): its content comes back, clean if it was locked. */
    private fun showContent() {
        if (!contentHidden) return
        findViewById<android.view.View>(android.R.id.content)?.alpha = 1f
        contentHidden = false
    }

    /** Whether home was stopped since it was last resumed: another app or Recents covered it. */
    private var stoppedSinceResume = false

    /** Applies `screen.hide-bars`: none, status (the status bar only) or both (the status and navigation bars). */
    private fun applyBars() {
        window.barIcons(dark = lightPage())
        // A swipe from the edge shows hidden bars for a moment, then they hide again.
        window.hideBars(hiddenBars)
    }

    private fun lightPage(): Boolean = Term.bg.luminance() > 0.5f

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Dialogs and other apps can bring the bars back, so apply the setting again when home gets focus.
        if (hasFocus) applyBars()
        if (hasFocus) vm.onWindowFocused()
    }

    /** The configuration home last had, so [onConfigurationChanged] can tell what changed. */
    private var shownConfig: android.content.res.Configuration? = null

    // uiMode, assetsPaths and density are in configChanges. So a dark mode change, a new wallpaper's
    // colors or another Display size calls this instead of restarting the activity.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyPhoneColors()
        val changed = shownConfig?.diff(newConfig) ?: 0
        window.barIconsAgain(shownConfig, newConfig, ::lightPage)
        shownConfig = android.content.res.Configuration(newConfig)
        if (remakesAppWidgets(changed)) WidgetHost.get(this).redraw()
    }

    /**
     * Applies the theme when the phone's own colors may have changed: at start and on a
     * configuration change. The material-you theme takes its colors from the wallpaper, and
     * Android reports new wallpaper colors as a configuration change.
     */
    private fun applyPhoneColors() {
        MaterialYouPalettes.refresh(this)
        applyTheme()
    }

    private fun applyTheme() {
        // A value that Settings shows before it is kept takes the setting's place.
        val live = vm.previewed
        val theme = live?.theme ?: vm.config[Keys.THEME]
        val font = live?.font ?: vm.config[Keys.FONT]
        val loaded = applyTermSettings(
            this,
            vm.config,
            darkTheme(vm.config, resources.configuration),
            theme,
            live?.fontSize ?: vm.config[Keys.FONT_SIZE],
            font,
        )
        if (!loaded) vm.onFontUnavailable(font)
        // Skip this for a preview. The wallpaper changes only after the theme is kept.
        // - The wallpaper takes the theme's color fully opaque: a wallpaper can't be see-through.
        // - A Material You theme took its colors from the wallpaper, so the wallpaper doesn't follow it.
        if (live == null) WallpaperMatch.follow(
            this,
            Term.bg.copy(alpha = 1f).toArgb(),
            fromWallpaper = MaterialYou.isOne(theme) && MaterialYou.supported,
        )
        // log.wallpaper, widgets.wallpaper: the window shows the phone's wallpaper, and each home page
        // draws its color over it, as faintly as its setting says (Modifier.page).
        val wallpaper = vm.config[Keys.LOG_WALLPAPER] > 0 ||
                (vm.config[Keys.WIDGETS_SHOW] && vm.config[Keys.WIDGETS_WALLPAPER] > 0)
        // Change the window only when the look changes. Each flag change lays out the window again,
        // and dragging a slider in Settings previews (and calls this) on almost every frame.
        val look = wallpaper to Term.bg.toArgb()
        if (look != windowLook) {
            windowLook = look
            if (wallpaper) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                window.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                window.setBackgroundDrawable(Term.bg.toArgb().toDrawable())
            }
        }
        applyBars()
    }

    /** The last wallpaper flag and page color set on the window ([applyTheme]). */
    private var windowLook: Pair<Boolean, Int>? = null
}

/**
 * `widgets.show`: the terminal with the widgets pages beside it, page 1 nearest the log, then page 2
 * and so on outward ([com.mtwabpin.kolahal.widgets.WidgetPages]), in the order `home.pages` sets.
 * - Swipe sideways on home to reach them, a page at a time. Back or Home returns to the terminal
 *   from any page, in one step.
 * - A swipe that starts on a log line still belongs to the line (copy / delete, `log.swipe-left` and
 *   `log.swipe-right`). So the page swipe works from the header, empty space or the prompt, and from a
 *   line on a side set to none. With the log first and both swipes the defaults, the line's swipes are
 *   swapped: a swipe toward them copies, never deletes ([com.mtwabpin.kolahal.terminal.LineSwipes]).
 * - With `widgets.start`, a widgets page is home's first page instead (page 1 when the one it names is
 *   gone, [WidgetsStart]). Home opens on it, and Back and Home return to it.
 * - A key typed on a hardware keyboard on another page brings up the log and shows the key in it.
 * - `home.pages` puts the pages in an order of its own ([HomeOrder]). Every place below comes from
 *   that one list, the default order while the setting is empty.
 * - After crashes in a row, home is the log alone until it starts again ([PlainStart]).
 * - The Apps page (`apps.page`, GUI style only, [HomeOrder.appsPage]) is one more page of that list, right of
 *   the log unless the order puts it elsewhere.
 */
@androidx.compose.runtime.Composable
private fun HomePager(
    vm: TerminalViewModel,
    terminal: @androidx.compose.runtime.Composable () -> Unit
) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    val widgetsOn = androidx.compose.runtime.remember(version) { vm.config[Keys.WIDGETS_SHOW] }
    // The Assistant's page (`assistant.page`, full build only), placed by the page order (`home.pages`).
    val assistant = androidx.compose.runtime.remember(version) { BuildConfig.ASSISTANT && vm.config[Keys.ASSISTANT_PAGE] }
    // The Apps page: its switch on, in the GUI style. Placed by the page order too.
    val apps = androidx.compose.runtime.remember(version) { HomeOrder.appsPage(vm.config) }
    // A plain start has the log alone: one of the other pages may be what stopped home ([PlainStart]).
    if (PlainStart.on || (!widgetsOn && !assistant && !apps)) {
        terminal()
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val widgets = androidx.compose.runtime.remember { WidgetHost.get(context) }
    val widgetPages by widgets.pages.collectAsStateWithLifecycle()
    val pages = if (widgetsOn) widgetPages else emptyList()
    val listed = androidx.compose.runtime.remember(version) { vm.config[Keys.HOME_PAGES] }
    val order = HomeOrder.of(HomeOrder.listed(listed), pages, assistant, apps)
    // A page added or removed (a backup's), or a new order, lays home out again: each page's place on the pager moves.
    androidx.compose.runtime.key(pages.size, assistant, apps, listed) {
        HomePages(vm, widgets, pages, order, terminal)
    }
}

/**
 * Whether a Home intent is a Home press while home is in front, which resets home
 * ([TerminalViewModel.onHomePressed]), rather than a return from another app, which keeps what was
 * typed. As in Launcher3, home is in front when its window has the focus ([focused]) and Android
 * didn't bring its task to the front for this intent ([broughtToFront]). A sheet or dialog of home's
 * own ([ownWindowOpen]) is a window of its own that takes the focus: then home is in front unless it
 * was stopped since it was last resumed ([stopped]), when another app covered it.
 */
internal fun isHomePress(focused: Boolean, broughtToFront: Boolean, stopped: Boolean, ownWindowOpen: Boolean): Boolean =
    !broughtToFront && (focused || ownWindowOpen && !stopped)

/**
 * Whether other apps' widgets are made again after the [changed] parts of the configuration (ActivityInfo's `CONFIG_`
 * values). Their views took their colors, and the sizes of their text and pictures, from the configuration they were
 * made in. Not for a rotation: it would make all of them again each time, and few have another layout for it.
 */
internal fun remakesAppWidgets(changed: Int): Boolean = changed and
    (android.content.pm.ActivityInfo.CONFIG_UI_MODE or CONFIG_ASSETS_PATHS or android.content.pm.ActivityInfo.CONFIG_DENSITY) != 0

/**
 * The place home's pager opens on. [keptId] is the page it showed last ([TerminalViewModel.homePageShown]),
 * null after a Home press: then [homePage], home's first page. A page that is gone by now (widgets
 * pages turned off while a screen was open) opens the log. Never a place outside the pager.
 */
internal fun homeStartPlace(keptId: String?, order: HomeOrder, homePage: Int): Int {
    val log = order.logPlace.coerceAtLeast(0)
    val place = if (keptId == null) homePage else order.placeOf(keptId)
    return place.takeIf { it in 0 until order.count } ?: log
}

/**
 * Which of home's [count] pages may compose their content yet, when home is laid out with [start] in
 * front ([homeStartPlace]). In the first frame only [start]; then, a frame at a time, the pages one
 * further from it on each side, until all are. A widgets page's app widgets are made and their views
 * inflated where it is composed: home opening on the log (after a restart, a Back from a screen) shows
 * it without waiting for them, and ten pages don't all come in the same frame. The next pages are
 * there a frame or two later, long before a swipe can reach them. [start] is read once: home moving
 * to another page never takes a page's content away.
 */
@androidx.compose.runtime.Composable
internal fun rememberPagesComposed(count: Int, start: Int): (Int) -> Boolean {
    val from = androidx.compose.runtime.remember { start }
    val far = maxOf(from, count - 1 - from)
    var reach by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(far) {
        while (reach < far) {
            androidx.compose.runtime.withFrameNanos { }
            reach++
        }
    }
    // Read where a page composes its content, so a page is composed again when its turn comes.
    return { page -> reach >= far || kotlin.math.abs(page - from) <= reach }
}

/** [HomePager] for [pages] in [order]. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class) // LocalBringIntoViewSpec
@androidx.compose.runtime.Composable
private fun HomePages(
    vm: TerminalViewModel,
    widgets: WidgetHost,
    pages: List<com.mtwabpin.kolahal.widgets.WidgetPage>,
    order: HomeOrder,
    terminal: @androidx.compose.runtime.Composable () -> Unit
) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    val count = order.count
    val assistantPlace = order.assistantPlace
    val appsPlace = order.appsPlace
    val terminalPage = order.logPlace
    // The pager's place of the widgets page at [index] (from 0).
    fun placeOf(index: Int): Int = order.placeOf(index)
    val widgetsFirst = androidx.compose.runtime.remember(version) { Keys.widgetsFirst(vm.config) }
    // The widgets page home opens on (widgets.start), by its index: page 1 when that page is gone.
    val startIndex = androidx.compose.runtime.remember(version, pages) {
        if (widgetsFirst) WidgetsStart.index(vm.config[Keys.WIDGETS_START], pages) else null
    }
    // The page that home opens on, and that Home and Back return to. The log while that page isn't there yet.
    val homePage = startIndex?.let { placeOf(it) }?.takeIf { it >= 0 } ?: terminalPage
    // Home is laid out again each time a screen closes, and for a new order or a page added. It opens
    // on the page it showed before (vm.homePageShown), wherever that is now: Back from Arrange widgets
    // returns to that widgets page, and from the Assistant's settings to the Assistant.
    val startPage = homeStartPlace(vm.homePageShown, order, homePage)
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startPage) { count }
    // The page home opens on comes in the first frame, the log too; the widgets pages beside it a frame later.
    val composed = rememberPagesComposed(count, startPage)
    androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }
            .collect { place ->
                vm.homePageShown = order.at(place)?.id
                // The page shown last is where `widget add` puts a new widget.
                (order.at(place) as? HomeEntry.Widgets)?.page?.let { widgets.addTo = it.location }
            }
    }
    // How a page is drawn on its way (home.page-turn). Null: pages slide, as the pager places them.
    val turns = rememberPageTurns(pager, androidx.compose.runtime.remember(version) { PageTurn.of(vm.config[Keys.HOME_PAGE_TURN]) })
    // The effects below keep running when the setting changes.
    val turnsNow by androidx.compose.runtime.rememberUpdatedState(turns)
    val homePresses by vm.homePresses.collectAsStateWithLifecycle()
    // A Home press, or a change of home's first page, returns to it. Not the first run:
    // that is home appearing again, on the page it had.
    val firstRun =
        androidx.compose.runtime.remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    androidx.compose.runtime.LaunchedEffect(homePresses, widgetsFirst, startIndex) {
        if (firstRun.getAndSet(false)) return@LaunchedEffect
        if (pager.currentPage != homePage) pager.turnTo(homePage, turnsNow)
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // From any page, Back goes straight to home's first page, in one step.
    BackHandler(enabled = pager.currentPage != homePage) {
        scope.launch { pager.turnTo(homePage, turnsNow) }
    }
    // A widget's tap whose run prints in the log turns home to the log.
    // Each turn runs in its own coroutine, as Back's does. A swipe during the turn cancels it, and
    // that must not end this collector: later taps must still turn the page.
    androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
        vm.logTurns.collect { this@LaunchedEffect.launch { pager.turnTo(terminalPage, turnsNow) } }
    }
    // `widget page` and `widget page 2` turn home to a widgets page.
    androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
        vm.widgetsTurns.collect { page ->
            if (pages.isEmpty()) return@collect
            val to = placeOf((page - 1).coerceIn(0, pages.size - 1))
            this@LaunchedEffect.launch { pager.turnTo(to, turnsNow) }
        }
    }
    // Arrange widgets from the log (the `widgets` command, the Widgets quick action, a log line's action):
    // home turns to the widgets page it opens on, then Arrange zooms out of that page, as after a long-press
    // there. That page is the one with the widget Arrange is asked to choose, else the page a new widget
    // goes on (the widgets page home showed last). A swipe that stops the turn opens Arrange at once.
    androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
        vm.arrangeTurns.collect {
            this@LaunchedEffect.launch {
                val chosen = widgets.toChoose.value?.let { key -> widgets.widgets.value.firstOrNull { it.key == key } }
                val index = com.mtwabpin.kolahal.widgets.WidgetPages.indexOf(pages, chosen?.location ?: widgets.addTo).coerceAtLeast(0)
                val to = if (pages.isEmpty()) -1 else placeOf(index)
                // Arrange opens as the page lands, within a hundredth of a page: the spring's last, unseen
                // part doesn't hold it back. The turn is the pager's own, as for Back.
                fun near() = pager.currentPage == to && kotlin.math.abs(pager.currentPageOffsetFraction) < 0.01f
                var landed = false
                try {
                    if (to >= 0) {
                        val turn = this@LaunchedEffect.launch { pager.turnTo(to, turnsNow) }
                        while (turn.isActive && !near()) androidx.compose.runtime.withFrameNanos { }
                        landed = near()
                    }
                } finally {
                    if (landed) {
                        val location = pages[index].location
                        widgets.addTo = location
                        vm.homePageShown = HomeOrder.idOf(location)
                        widgets.openingFromHome()
                    }
                    vm.openArrangeNow()
                }
            }
        }
    }
    // The page actions a screen reader or Switch Access offers: the swipe is the only other way across.
    // Each names the page it turns to: "Log", "Widgets" while there is one page, else the page's name.
    // Left is the page before, as on the pager's own actions; in a right-to-left layout, the page after.
    val rtl =
        androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    fun nameOf(place: Int): String = HomeOrder.name(order.at(place) ?: HomeEntry.Log, pages)
    val before = (pager.currentPage - 1).takeIf { it >= 0 }
    val after = (pager.currentPage + 1).takeIf { it < count }
    val leftOf = if (rtl) after else before
    val rightOf = if (rtl) before else after
    fun turnTo(place: Int): () -> Boolean = {
        scope.launch { pager.turnTo(place, turnsNow) }
        true
    }
    if (widgetsFirst) {
        androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
            androidx.compose.runtime.snapshotFlow { pager.settledPage }
                .collect { page -> vm.onHomePageShown(log = page == terminalPage) }
        }
    } else {
        androidx.compose.runtime.SideEffect { vm.onHomePageShown(log = true, opened = false) }
    }
    // The prompt keeps the focus on the other pages, so a key typed on one goes into the prompt, whichever page
    // comes first. Then the log page comes in to show it. Text that is there already as home is laid out
    // (a draft, on the way back from Arrange widgets) turns nothing. This turn has its own coroutine too, for the same reason.
    androidx.compose.runtime.LaunchedEffect(pager, terminalPage) {
        androidx.compose.runtime.snapshotFlow { vm.input.text }.drop(1).collect { text ->
            // A turn to the log that a key before this one began goes on.
            val away = pager.currentPage != terminalPage && pager.targetPage != terminalPage
            if (text.isNotEmpty() && away) this@LaunchedEffect.launch {
                pager.turnTo(terminalPage, turnsNow)
            }
        }
    }
    // The pager's own scrolling takes touches before its children do, so the app selector got none.
    // Our detector runs after the children instead. A swipe that the selector or a log line already
    // consumed never turns the page.
    // The page turns only when Kolahal turns it. When home is laid out again with a hardware keyboard, the prompt
    // takes the focus at once, and the pager would bring it into view: Back from Arrange widgets ended on the log.
    // The pages get the usual behavior back, so the log's own list still scrolls to what has the focus.
    val pageFocusSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides StayOnPage) {
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                // Every page stays composed, the log too. A turn of more than one page (`widget page 3`)
                // would otherwise drop the log while it is measured, prompt and keyboard with it, and
                // Compose stops with "performMeasureAndLayout called during measure layout". At most eleven.
                // Each page is there from the first frame; a widgets page's content comes when its turn does
                // (rememberPagesComposed).
                beyondViewportPageCount = count - 1,
                userScrollEnabled = false,
                key = { it },
                modifier = androidx.compose.ui.Modifier
                    .fillMaxSize()
                    .testTag("home-pager")
                    .semantics {
                        customActions = listOfNotNull(before, after).map { CustomAccessibilityAction(nameOf(it), turnTo(it)) }
                        leftOf?.let { pageLeft(nameOf(it), turnTo(it)) }
                        rightOf?.let { pageRight(nameOf(it), turnTo(it)) }
                    }
                    .pointerInput(pager, rtl, turns) {
                        // In a right-to-left layout the next page is on the left, so a drag means the other way.
                        val sign = if (rtl) -1 else 1
                        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        // The page the drag started on: a fling turns one page from there. The pager's own
                        // current page has moved on already once the drag passed half a page, and a fling
                        // from that would skip one.
                        var from = pager.currentPage
                        detectHorizontalDragGestures(
                            onDragStart = { at ->
                                tracker.resetTracking()
                                from = pager.currentPage
                                turns?.touched(at)
                            },
                            onDragEnd = {
                                val v = tracker.calculateVelocity().x * sign
                                val target = when {
                                    v < -800f -> from + 1
                                    v > 800f -> from - 1
                                    else -> (pager.currentPage + pager.currentPageOffsetFraction).let {
                                        kotlin.math.round(
                                            it
                                        ).toInt()
                                    }
                                }.coerceIn(0, count - 1)
                                scope.launch { pager.turnTo(target, turns, speed = -v) }
                            },
                            onDragCancel = { scope.launch { pager.turnTo(pager.currentPage, turns) } },
                        ) { change, dx ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                            pager.dispatchRawDelta(-dx * sign)
                        }
                    },
            ) { page ->
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pageFocusSpec) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().turnedBy(turns, page)) {
                        val entry = order.at(page)
                        if (BuildConfig.ASSISTANT && entry == HomeEntry.Assistant) {
                            com.mtwabpin.kolahal.ui.assistant.AssistantPage(vm.config, onSettings = {
                                vm.openSettingsCategory(com.mtwabpin.kolahal.ui.settings.ASSISTANT_CATEGORY)
                            })
                        } else if (entry == HomeEntry.Log) {
                            // The prompt and the header measure the screen's corners from where they are on this page,
                            // which slides while home turns, not from where they are in the window.
                            val homePage = androidx.compose.runtime.remember { HomePage() }
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalTerminalShown provides (pager.currentPage == terminalPage),
                                // The Assistant and the Apps page have fields of their own: the keyboard there is theirs.
                                com.mtwabpin.kolahal.ui.home.LocalPageTypes provides (pager.currentPage == assistantPlace || pager.currentPage == appsPlace),
                                LocalHomePage provides homePage,
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    androidx.compose.ui.Modifier
                                        .fillMaxSize()
                                        .onPlaced { homePage.coordinates = it },
                                ) { terminal() }
                            }
                        } else if (entry == HomeEntry.Apps && composed(page)) {
                            // Every app, A–Z. Until its turn ([rememberPagesComposed]) the page is empty: it is off screen then.
                            com.mtwabpin.kolahal.ui.home.AppsPage(vm, shown = pager.settledPage == page)
                        } else if (entry is HomeEntry.Widgets && composed(page)) {
                            // The pager keeps the pages next to the one shown composed. A page's cards move and ask
                            // for runs only while the pager has settled on it. Until its turn ([rememberPagesComposed])
                            // the page is empty: it is off screen then.
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalWidgetsShown provides (pager.settledPage == page),
                                LocalHomeWindow provides { close -> HomeWindow(vm, close) },
                            ) {
                                WidgetPanel(vm, entry.page.location)
                            }
                        }
                    }
                }
            }
        }
        // The widgets pages' name and marks: one line over the pager, so it stays put while the pages move. It
        // shows over the widgets pages only, and its actions work on the page it names.
        val showName = androidx.compose.runtime.remember(version) { vm.config[Keys.WIDGETS_PAGE_NAME] }
        if (pages.isNotEmpty()) WidgetsStrip(
            pager,
            order,
            pages,
            showName = showName,
            fade = { vm.widgetsSelectorFade.floatValue },
            onAdd = { location -> widgets.addTo = location; vm.openScreen(Screen.WIDGET_PICKER) },
            onArrange = { location -> widgets.addTo = location; widgets.openingFromHome(); vm.openScreen(Screen.WIDGETS) },
        )
    }
}

/** The key of the rule in an open sheet ([RuleDraft.saved]) in the saved state. */
private const val RULE_SHEET = "rule-sheet"

/** Home's pager never scrolls to bring something into view: it moves only when Kolahal turns it. */
private object StayOnPage : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        0f
}

