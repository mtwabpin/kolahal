// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * No more of the screen takes the whole [com.mtwabpin.kolahal.terminal.TerminalViewModel]. A test of such a function has to build all
 * of it, which starts the media listener, a receiver and the log's reload, though most use five things of it or fewer.
 *
 * [TODAY] has the files that did on 28 December 2026. A new file takes what it needs: a value, a function, or one of the view model's
 * helpers (`vm.scriptActions`). An activity whose window shares the view model holds all of it, so it is here too. When a file here no longer takes it, take the file off the list, so that it stays so.
 */
class WholeViewModelTest {
    private companion object {
        val TODAY = """
            assistant/AssistantSettings.kt
            FeatureTabs.kt
            feeds/FeedsScreen.kt
            forms/FormSheet.kt
            GuiComponents.kt
            home/AppsPage.kt
            home/GhostText.kt
            home/HomeScreens.kt
            home/HomeState.kt
            home/LogDayDialog.kt
            home/PageMenu.kt
            home/PickedLinesBar.kt
            home/Prompt.kt
            home/TerminalScreen.kt
            home/WindowQuestions.kt
            onboarding/OnboardingScreen.kt
            onboarding/TourPreviews.kt
            PagesActivity.kt
            PagesContent.kt
            PluginPageActivity.kt
            scripts/GetMoreScreen.kt
            scripts/PluginDataScreen.kt
            scripts/ScriptCompare.kt
            scripts/ScriptDialogs.kt
            scripts/ScriptSheet.kt
            scripts/ScriptSourcesScreen.kt
            scripts/ScriptsScreen.kt
            scripts/ServiceNoticePage.kt
            settings/AliasesScreen.kt
            settings/CommandsPage.kt
            settings/ConfigScreen.kt
            settings/HeaderModuleScreen.kt
            settings/HeaderPartsScreen.kt
            settings/HeaderPreview.kt
            settings/HeaderRowPreview.kt
            settings/HomePagesScreen.kt
            settings/SettingItem.kt
            settings/SettingsScreen.kt
            settings/SetupScreen.kt
            settings/ThemeBuilder.kt
            TabPages.kt
            wallpaper/PictureScreen.kt
            widgets/CardPreview.kt
            widgets/HostedWidgets.kt
            widgets/PluginPageScreen.kt
            widgets/ShortcutsEditor.kt
            widgets/WidgetPickerScreen.kt
            widgets/WidgetSettingsScreen.kt
            widgets/WidgetsPagePreview.kt
            widgets/WidgetsScreen.kt
        """.trimIndent().lines().toSet()
    }

    private val takes = Regex(""":\s*TerminalViewModel\b(?!\.)""")

    @Test
    fun noNewFileTakesTheWholeViewModel() {
        val ui = sourceFile("src/main/java/com/mtwabpin/kolahal/ui")
        val now = ui.walkTopDown().filter { it.extension == "kt" }.filter { f ->
            f.readLines().any { line -> line.trimStart().let { !it.startsWith("*") && !it.startsWith("/") } && takes.containsMatchIn(line) }
        }.map { it.relativeTo(ui).invariantSeparatorsPath }.toSet()
        assertEquals("pass what the function needs, not the whole view model", emptySet<String>(), now - TODAY)
        assertEquals("no longer takes it: take it off the list", emptySet<String>(), TODAY - now)
    }
}
