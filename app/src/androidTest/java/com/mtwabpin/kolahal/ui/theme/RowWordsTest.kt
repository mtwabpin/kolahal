// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.terminal.LogAction
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.AccessNeeds
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.ComposerBar
import com.mtwabpin.kolahal.ui.DayPickDialog
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.FoldHeader
import com.mtwabpin.kolahal.ui.GuiDialog
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.ValueRow
import com.mtwabpin.kolahal.ui.feeds.ItemDetails
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.inComposer
import com.mtwabpin.kolahal.ui.scripts.CopiesBanner
import com.mtwabpin.kolahal.ui.settings.ChoiceLabels
import com.mtwabpin.kolahal.ui.settings.SettingItem
import com.mtwabpin.kolahal.ui.todo.TagChip
import com.mtwabpin.kolahal.ui.widgets.WidgetToolbar
import com.mtwabpin.kolahal.widgets.PlacedWidget
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The grey and red words on the app's grouped rows and on what has another color than the page, as sheets, dialogs, menus and boxes
 * ([OnGround]), read in every built-in theme, dark and light.
 */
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

    @Test
    fun aDialogReads() {
        compose.setContent {
            GuiTheme {
                GuiDialog(
                    onDismissRequest = {},
                    title = { Text("The question") },
                    text = {
                        Column {
                            Text("What it does")
                            Text("A note", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("What is wrong", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    confirmButton = { ErrorTextButton(onClick = {}) { Text("Delete it") } },
                )
            }
        }
        val dialog = { p: Palette -> schemeOf(p).surfaceContainerHigh }
        reads("The question" to dialog, "What it does" to dialog, "A note" to dialog, "What is wrong" to dialog, "Delete it" to dialog)
    }

    @Test
    fun theDayPickerReads() {
        compose.setContent {
            GuiTheme { DayPickDialog("Pick a day", day = null, opens = LocalDate.of(2026, 1, 1), onDismiss = {}, onPick = {}) }
        }
        reads("Pick a day" to { schemeOf(it).surfaceContainerHigh })
    }

    @Test
    fun aSheetReads() {
        compose.setContent {
            GuiTheme {
                GuiSheet(onDismiss = {}, scroll = true, foot = { Text("Its foot", color = MaterialTheme.colorScheme.error) }) {
                    Text("A note", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("What is wrong", color = MaterialTheme.colorScheme.error)
                    SwitchRow("A switch", "What it switches", checked = false) {}
                    ValueRow("A value", "What it is for", "12", MaterialTheme.colorScheme.onSurfaceVariant) {}
                    PageHint("A hint")
                }
            }
        }
        val sheet = { p: Palette -> schemeOf(p).surfaceContainerLow }
        reads(
            "A note" to sheet, "What is wrong" to sheet, "What it switches" to sheet, "What it is for" to sheet, "12" to sheet,
            "A hint" to sheet, "Its foot" to sheet,
        )
    }

    @Test
    fun aMenuReads() {
        compose.setContent {
            GuiTheme {
                MenuPopup(expanded = true, onDismissRequest = {}) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Remove it") },
                            trailingContent = { Text("3") },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                            onClick = {},
                        )
                    }
                }
            }
        }
        val menu = { p: Palette -> schemeOf(p).surfaceContainerLow }
        reads("Remove it" to menu, "3" to menu)
    }

    @Test
    fun theBoxesInTheRowsColorRead() {
        val widget = PlacedWidget(id = 1, provider = "a.b/.C", profileSerial = 0, heightDp = 100, order = 0)
        compose.setContent {
            GuiTheme {
                Column {
                    CopiesBanner(newer = 2, edited = 0, canUpdate = true, onReview = {}, onUpdateAll = {}, onHide = {})
                    ComposerBar("composer") {
                        TextField(
                            state = rememberTextFieldState(),
                            placeholder = { Text("Write here") },
                            shape = TextFieldDefaults.roundedShape,
                            colors = fieldColors().inComposer(),
                        )
                    }
                    WidgetToolbar(widget, "A widget", kind = null, onLook = {}, edit = null, onRemove = {}, onDone = {})
                }
            }
        }
        val box = { p: Palette -> schemeOf(p).surfaceContainerHigh }
        reads(
            "2 new versions" to box, "Write here" to box, "Long-press and drag to move. Drag a handle to resize." to box, "Remove" to box,
        )
    }

    /** Words in one of the accents: on a row, on a box in the rows' color and on a tag's chip. */
    @Test
    fun theAccentWordsRead() {
        val key = Keys.FONT_SIZE
        val vm = vms.terminal(app)
        val widget = PlacedWidget(id = 1, provider = "a.b/.C", profileSerial = 0, heightDp = 100, order = 0)
        compose.setContent {
            GuiTheme {
                Column {
                    SettingItem(vm, key, vm.config.version.collectAsState(), 0, 1)
                    ItemDetails(feed = null, author = null, time = "2 h", comments = 214, read = false)
                    TagChip("work")
                    CopiesBanner(newer = 2, edited = 0, canUpdate = true, onReview = {}, onUpdateAll = {}, onHide = {})
                    WidgetToolbar(widget, "A widget", kind = null, onLook = {}, edit = null, onRemove = {}, onDone = {})
                }
            }
        }
        val row = { p: Palette -> schemeOf(p).surfaceContainerHigh }
        reads(
            ChoiceLabels.of(key, vm.config[key]) to row, " · " + FeedWords.comments(214) to row, "Review" to row, "Done" to row,
            "#work" to { schemeOf(it).surfaceContainerHighest },
        )
    }
}
