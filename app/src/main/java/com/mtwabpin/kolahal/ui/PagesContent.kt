// LAST_UPDATED: [2026-12-20 Sun 10:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.feeds.FeedsScreen
import com.mtwabpin.kolahal.ui.onboarding.OnboardingScreen
import com.mtwabpin.kolahal.ui.scripts.GetScriptsScreen
import com.mtwabpin.kolahal.ui.scripts.PluginDataScreen
import com.mtwabpin.kolahal.ui.scripts.ScriptLibraryScreen
import com.mtwabpin.kolahal.ui.scripts.ScriptSourcesScreen
import com.mtwabpin.kolahal.ui.scripts.ScriptsScreen
import com.mtwabpin.kolahal.ui.settings.AliasesScreen
import com.mtwabpin.kolahal.ui.settings.ConfigOverHome
import com.mtwabpin.kolahal.ui.settings.HeaderModuleScreen
import com.mtwabpin.kolahal.ui.settings.HeaderPartsScreen
import com.mtwabpin.kolahal.ui.settings.HomePagesScreen
import com.mtwabpin.kolahal.ui.settings.SettingsOverHome
import com.mtwabpin.kolahal.ui.settings.SetupScreen
import com.mtwabpin.kolahal.ui.settings.ShadersOverHome
import com.mtwabpin.kolahal.ui.settings.ThemeBuilderScreen
import com.mtwabpin.kolahal.ui.shaders.GetShadersScreen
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
 * One of the pages ([screen]: not home's [Screen.TERMINAL] or [Screen.WIDGETS]), as the pages' window
 * shows it. A page asks for a picker or a permission through the view model's events, which the window
 * handles ([WindowAsks]). Only the widget picker gets a callback, [onPickWidget], because adding an app's
 * widget needs the window's activity ([com.mtwabpin.kolahal.widgets.WidgetBinder]).
 */
@Composable
internal fun PageContent(vm: TerminalViewModel, screen: Screen, onPickWidget: (ProviderEntry) -> Unit) {
    Box(
        // Solid over the wallpaper too. Settings, Shaders and Config are the exceptions: they show home
        // through them while you drag a look slider or hold the eye button.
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
            Screen.GET_SCRIPTS -> GetScriptsScreen(vm)
            Screen.SCRIPT_SOURCES -> ScriptSourcesScreen(vm)
            Screen.SHADERS -> ShadersOverHome(vm)
            Screen.GET_SHADERS -> GetShadersScreen(
                vm.shaderActions,
                vm.notice,
                open = vm::openScreen,
                onBack = vm::closeScreen
            )

            Screen.SCRIPT_LIBRARY -> ScriptLibraryScreen(vm)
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
