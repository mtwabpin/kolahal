// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.LogAction
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.AccessNeeds
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.FoldHeader
import com.mtwabpin.kolahal.ui.settings.SettingItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The grey and red words on the app's grouped rows and on the long-press sheet read in every built-in theme, dark and light. */
@RunWith(AndroidJUnit4::class)
class RowWordsTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val before = Term.palette

    @After
    fun tearDown() {
        Term.palette = before
    }

    /** The color the text [words] is drawn in. */
    private fun ink(words: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(words, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }

    /** Each of [words], a text on a ground of the theme, with [WORDS_CONTRAST] at least in every theme. */
    private fun reads(vararg words: Pair<String, (Palette) -> Color>) {
        val faint = mutableListOf<String>()
        for (name in Keys.BUILT_IN_THEMES) for (dark in listOf(true, false)) {
            compose.runOnUiThread { Term.palette = Palettes.named(name, dark) }
            compose.waitForIdle()
            for ((text, ground) in words) {
                val contrast = contrastRatio(ink(text), ground(Term.palette))
                if (contrast < WORDS_CONTRAST) faint += "$name, ${if (dark) "dark" else "light"}, $text: $contrast"
            }
        }
        assertEquals("", faint.joinToString("\n"))
    }

    @Test
    fun theWordsAroundATitleReadOnARow() {
        compose.setContent {
            GuiTheme {
                Column {
                    SegmentedListItem(
                        shapes = segShapes(0, 1),
                        colors = segColors(),
                        overlineContent = { Text("Over it") },
                        supportingContent = { Text("Under it") },
                        trailingContent = { Text("Its value") },
                    ) { Text("Title") }
                    FoldHeader("Done", open = false, shapes = segShapes(0, 1), tag = "fold") {}
                    AccessNeeded(Accesses.USAGE, onAsk = {})
                }
            }
        }
        val row = { p: Palette -> schemeOf(p).surfaceContainerHigh }
        val needs = AccessNeeds.line(Accesses.find(Accesses.USAGE)!!)
        reads("Over it" to row, "Under it" to row, "Its value" to row, "Done" to row, needs to row)
    }

    /** A switch's row turns another color while it is on: the setting's name in small letters reads on both. */
    @Test
    fun aSettingsNameReadsOnItsRowOnAndOff() {
        val key = Keys.SUGGEST_IDLE
        val config = Config.get(app)
        val vm = vms.terminal(app)
        compose.setContent {
            GuiTheme { SettingItem(vm, key, vm.config.version.collectAsState(), 0, 1) }
        }
        compose.runOnUiThread { config.set(key, "off") }
        reads(key.key to { schemeOf(it).surfaceContainerHigh })
        compose.runOnUiThread { config.set(key, "on") }
        reads(key.key to { schemeOf(it).secondaryContainer })
    }

    @Test
    fun theLongPressSheetReads() {
        val menu = ActionMenu(
            "Llwords line", listOf(LogAction("Llwords open") {}, LogAction("Llwords delete", destructive = true) {}), null,
            detail = "Llwords detail",
        )
        compose.setContent { KolahalTheme { ActionSheet(menu, onDismiss = {}) } }
        val sheet = { p: Palette -> p.surface }
        reads("Llwords line" to sheet, "Llwords detail" to sheet, "Llwords delete" to sheet)
    }
}
