// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TAB_ORDER
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.feeds.FeedsScreen
import com.mtwabpin.kolahal.ui.onboarding.OnboardingScreen
import com.mtwabpin.kolahal.ui.scripts.GetMoreScreen
import com.mtwabpin.kolahal.ui.scripts.PluginDataScreen
import com.mtwabpin.kolahal.ui.scripts.ScriptSourcesScreen
import com.mtwabpin.kolahal.ui.scripts.ScriptsScreen
import com.mtwabpin.kolahal.ui.scripts.SharedKind
import com.mtwabpin.kolahal.ui.settings.AliasesScreen
import com.mtwabpin.kolahal.ui.settings.ConfigOverHome
import com.mtwabpin.kolahal.ui.settings.HeaderModuleScreen
import com.mtwabpin.kolahal.ui.settings.HeaderPartsScreen
import com.mtwabpin.kolahal.ui.settings.HomePagesScreen
import com.mtwabpin.kolahal.ui.settings.SettingsOverHome
import com.mtwabpin.kolahal.ui.settings.SetupScreen
import com.mtwabpin.kolahal.ui.settings.ShadersOverHome
import com.mtwabpin.kolahal.ui.settings.ThemeBuilderScreen
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.wallpaper.PictureScreen
import com.mtwabpin.kolahal.ui.widgets.PluginPageScreen
import com.mtwabpin.kolahal.ui.widgets.WidgetPickerScreen
import com.mtwabpin.kolahal.ui.widgets.WidgetSettingsScreen
import com.mtwabpin.kolahal.widgets.ProviderEntry

/**
 * True while the page drawn is the first page of the pages' window ([PagesActivity]): Back there is
 * Android's, which closes the window with its own animation, so the page's Back handler stands aside
 * unless it has something of its own to close first (a search, a category, a draft). False elsewhere,
 * as on a page drawn on its own (a test): Back then closes the page itself. A page's Back is [PageBack].
 */
val LocalFirstPage = compositionLocalOf { false }

/**
 * A page's Back: it runs [onBack]. On the pages' window's first page ([LocalFirstPage]) Back is
 * Android's, which closes the window with its own animation, unless the page has something of its
 * [own] to close first (a search, a sheet, a draft): then [onBack] runs and chooses what closes.
 */
@Composable
internal fun PageBack(own: Boolean = false, onBack: () -> Unit) {
    BackHandler(enabled = own || !LocalFirstPage.current, onBack = onBack)
}

/**
 * The pages of the pages' window: the open one, the way it gives way to the next ([ScreenTransition]), and the
 * tabs that follow a finger ([TabPager]).
 * - Each page keeps its state (filters, search, scroll) while another is in front of it, and loses it once it is
 *   off the stack. The tabs that were open since the window came up keep theirs too, for the way back to them.
 * - The last page stays drawn while the window closes.
 * - [onDrawn] gets the stack ([com.mtwabpin.kolahal.terminal.Navigation.Shown.stack]) of the page drawn.
 * - [onFirstPage]: whether Back on the open page is Android's ([LocalFirstPage]).
 */
@Composable
internal fun WindowPages(
    vm: TerminalViewModel,
    onPickWidget: (ProviderEntry) -> Unit,
    onDrawn: (stack: Int) -> Unit = {},
    onFirstPage: () -> Boolean = vm::onFirstPage,
) {
    val shown by vm.page.collectAsStateWithLifecycle()
    val page = lastShown(shown)
    val saved = rememberSaveableStateHolder()
    val openedTabs = remember(page?.stack) { HashSet<Screen>() }
    LaunchedEffect(shown) {
        val open = shown?.screen
        if (open == null) openedTabs.clear() else if (open in TAB_ORDER) openedTabs += open
        val stack = vm.savedPages().map { Navigation.savedPageName(it) }.toSet()
        Screen.entries.filter { it.name !in stack && it !in openedTabs }.forEach { saved.removeState(it.name) }
    }
    if (page != null) key(page.stack) {
        SideEffect { onDrawn(page.stack) }
        val places = remember { PagePlaces(page.screen) }
        val here = places.at(page.screen, vm.screenMove)
        ScreenTransition(here, move = { vm.screenMove }) { place ->
            key(place) {
                DisposableEffect(place) {
                    places.drawn(place)
                    onDispose { places.gone(place) }
                }
                val draw: @Composable (Screen) -> Unit = { screen ->
                    // Back is the open page's: a tab that only shows beside it leaves it alone.
                    val first = screen != place.screen || (place === here && onFirstPage())
                    CompositionLocalProvider(LocalFirstPage provides first) {
                        saved.SaveableStateProvider(screen.name) { PageContent(vm, screen, onPickWidget) }
                    }
                }
                if (place.screen in TAB_ORDER) TabPager(vm, place, places, here = place === here, page = draw)
                else draw(place.screen)
                // A page moving out takes Back and does nothing, as on home (MainActivity).
                if (place !== here) BackHandler { }
            }
        }
    }
}

/**
 * One of the pages ([screen]: not home's [Screen.TERMINAL] or [Screen.WIDGETS]), as the pages' window
 * shows it. A page asks for a picker or a permission through the view model's events, which the window
 * handles ([WindowAsks]). Only the widget picker gets a callback, [onPickWidget], because adding an app's
 * widget needs the window's activity ([com.mtwabpin.kolahal.widgets.WidgetBinder]).
 */
@Composable
internal fun PageContent(vm: TerminalViewModel, screen: Screen, onPickWidget: (ProviderEntry) -> Unit) {
    Box(
        // Solid over the wallpaper too. Settings, Shaders and Config are the exceptions: they show home
        // through them while you drag a look slider or hold the eye button, and as the picture of a shader's sheet.
        Modifier
            .fillMaxSize()
            .then(
                if (screen == Screen.SETTINGS || screen == Screen.SHADERS || screen == Screen.CONFIG) Modifier
                else Modifier.background(Term.bg),
            ),
    ) {
        when (screen) {
            Screen.SETTINGS -> SettingsOverHome(vm)
            Screen.SCRIPTS -> ScriptsScreen(vm)
            // One page, opened with a filter on.
            Screen.GET_SCRIPTS -> GetMoreScreen(vm, SharedKind.PLUGIN)
            Screen.GET_SHADERS -> GetMoreScreen(vm, SharedKind.SHADER)
            Screen.SCRIPT_SOURCES -> ScriptSourcesScreen(vm)
            Screen.SHADERS -> ShadersOverHome(vm)
            Screen.FEEDS -> FeedsScreen(vm)
            Screen.SETUP -> SetupScreen(vm)
            Screen.ONBOARDING -> OnboardingScreen(vm)
            Screen.WIDGET_PICKER -> WidgetPickerScreen(vm, onPick = onPickWidget)
            Screen.WIDGET_SETTINGS -> WidgetSettingsScreen(vm)
            Screen.THEME_BUILDER -> ThemeBuilderScreen(vm)
            Screen.HEADER_PARTS -> HeaderPartsScreen(vm)
            Screen.HEADER_MODULE -> HeaderModuleScreen(vm)
            Screen.HOME_PAGES -> HomePagesScreen(vm)
            // `gui config`: every setting, with its controls.
            Screen.CONFIG -> ConfigOverHome(vm)
            // `gui alias`: your aliases, to add and edit.
            Screen.ALIASES -> AliasesScreen(vm)
            // Lab's picture composer (data/Lab.kt).
            Screen.PICTURE -> PictureScreen(vm)
            // A plugin's page (page.show).
            Screen.PLUGIN_PAGE -> PluginPageScreen(vm)
            // A plugin's stored data, from its sheet.
            Screen.PLUGIN_DATA -> PluginDataScreen(vm)
            // Home's own: never a page.
            Screen.TERMINAL, Screen.WIDGETS -> Unit
        }
    }
}
