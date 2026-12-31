// REVIEWED: no
package com.mtwabpin.kolahal.ui.forms

import android.content.ComponentName
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A form's sheet ([FormSheet]) with a run that answers at once: the checks as you type, a choice
 * that saves on a tap, a refusal under its field with the values kept, and a run that ends closing
 * the sheet, "(optional)" or the default after an optional field's label, and a number's unit.
 */
@RunWith(AndroidJUnit4::class)
class FormSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** The values of each run, in order. */
    private val runs = CopyOnWriteArrayList<Map<String, Any>>()
    private var open by mutableStateOf(true)

    private val what = FormField.Text("what", label = "What", notIn = listOf("Watered the plants", "Haircut"))
    private val addForm = WidgetForm(title = "Add a thing", button = "Add", fields = listOf(what))

    /** The sheet of [form], whose run answers [outcome] and whose app fields offer [apps]. It shows until it closes. */
    private fun show(form: WidgetForm, outcome: FormRuns.Outcome = FormRuns.Outcome.Done, apps: List<AppEntry> = emptyList()) {
        val request = FormRequest("days-since", "add", "Add", form, widget = "days-since")
        compose.setContent {
            GuiTheme {
                if (open) FormSheet(
                    request,
                    run = { values -> runs += values; outcome },
                    onClose = { open = false },
                    apps = apps,
                )
            }
        }
        compose.waitForText(form.title ?: "Add")
    }

    private fun field(name: String) = compose.onNodeWithTag(formFieldTag(name))
    private fun save() = compose.onNodeWithTag(FORM_SAVE_TAG)

    /** A thing already in the list says so as it is typed, in other capitals, and Add stays off. */
    @Test
    fun alreadyInTheListAsYouType() {
        show(addForm)
        save().assertIsNotEnabled()
        field("what").performTextInput("haircut")
        compose.waitForText("Already in the list", substring = true)
        save().assertIsNotEnabled()
        field("what").performTextInput(" at noon")
        compose.waitFor("Add turns on") { runCatching { save().assertIsEnabled() }.isSuccess }
        assertTrue(runs.isEmpty())
    }

    /** A form of one choice has no button: a tap on a choice saves it, and the sheet closes. */
    @Test
    fun aSingleChoiceSavesOnPick() {
        val mood = FormField.Choice(
            "mood",
            label = "Mood",
            choices = listOf(FormField.Choice.Option("good", "Good"), FormField.Choice.Option("bad", "Bad")),
        )
        show(WidgetForm(title = "Today's mood", fields = listOf(mood)))
        compose.onAllNodes(hasTestTag(FORM_SAVE_TAG)).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        compose.onNodeWithText("Good").performClick()
        compose.waitFor("the sheet closes") { !open }
        assertEquals(listOf(mapOf<String, Any>("mood" to "good")), runs.toList())
    }

    /** A picked day or choice is filled and has no check mark: its chip keeps its width, so the ones after it stay in place. */
    @Test
    fun aPickedChipKeepsItsWidth() {
        val day = FormField.Date("day", label = "Day")
        val mood = FormField.Choice(
            "mood",
            label = "Mood",
            choices = listOf(FormField.Choice.Option("good", "Good"), FormField.Choice.Option("bad", "Bad")),
        )
        show(WidgetForm(title = "Add a day", button = "Add", fields = listOf(day, mood)))
        for (word in listOf("Yesterday", "Good")) {
            fun width() = compose.onNodeWithText(word).fetchSemanticsNode().size.width
            compose.onNodeWithText(word).assertIsNotSelected()
            val before = width()
            compose.onNodeWithText(word).performClick()
            compose.onNodeWithText(word).assertIsSelected()
            assertEquals(word, before, width())
        }
    }

    /** The script refused the value: its message is under the field, the value stays, and Add is on again. */
    @Test
    fun refusedShowsUnderItsField() {
        show(addForm, FormRuns.Outcome.Refused("Names are 3 words at most", "what"))
        field("what").performTextInput("Fed the cat twice")
        save().performClick()
        compose.waitForText("Names are 3 words at most")
        assertTrue(open)
        field("what").assertTextContains("Fed the cat twice")
        save().assertIsEnabled()
        assertEquals(1, runs.size)
    }

    /** A refusal of a switch shows under it, as any field's does, and goes as the switch is changed. */
    @Test
    fun refusedShowsUnderASwitch() {
        val paid = FormField.Switch("paid", label = "Paid")
        show(WidgetForm(title = "Add a bill", button = "Add", fields = listOf(paid)), FormRuns.Outcome.Refused("Pay it first", "paid"))
        save().performClick()
        compose.waitForText("Pay it first")
        assertTrue(open)
        field("paid").performClick()
        compose.waitFor("the message goes") {
            compose.onAllNodes(hasText("Pay it first")).fetchSemanticsNodes().isEmpty()
        }
    }

    /**
     * A form that a widget or a plugin's page opened names the plugin under its title, which the
     * plugin can't set.
     */
    @Test
    fun aWidgetsFormNamesItsPlugin() {
        val request = FormRequest("days-since", "add", "Add", addForm, widget = "days-since", page = true)
        compose.setContent {
            GuiTheme { FormSheet(request, run = { FormRuns.Outcome.Done }, onClose = {}, plugin = "Days since") }
        }
        compose.waitForText("Add a thing")
        compose.onNodeWithTag(FORM_PLUGIN_TAG).assertTextEquals("Days since")
    }

    /** A plugin titled "Settings" whose form is titled "Settings" too is named by its file name under it. */
    @Test
    fun aFormTitledAsItsPluginNamesItsFile() {
        val form = WidgetForm(title = "Settings", button = "Save", fields = listOf(what))
        val request = FormRequest("fakesettings", "set", "Set", form, widget = "fakesettings", page = true)
        compose.setContent {
            GuiTheme { FormSheet(request, run = { FormRuns.Outcome.Done }, onClose = {}, plugin = "Settings") }
        }
        compose.waitForText("Settings")
        compose.onNodeWithTag(FORM_PLUGIN_TAG).assertTextEquals("fakesettings")
    }

    /** A run that ends closes the sheet, with the values the script got. */
    @Test
    fun doneCloses() {
        show(addForm)
        field("what").performTextInput("  Fed the cat ")
        compose.waitFor("Add turns on") { runCatching { save().assertIsEnabled() }.isSuccess }
        save().performClick()
        compose.waitFor("the sheet closes") { !open }
        compose.onAllNodes(hasText("Add a thing")).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        assertEquals(listOf(mapOf<String, Any>("what" to "Fed the cat")), runs.toList())
    }

    private fun count(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size

    /**
     * Days since's Add a thing: the optional Due every's label ends with "(optional)", What's and
     * Last done's with nothing, and the unit shows before anything is typed.
     */
    @Test
    fun optionalFieldsSaySoAndUnitShown() {
        val last = FormField.Date("last", label = "Last done", value = "today")
        val every = FormField.Number("every", label = "Due every", unit = "days", optional = true)
        show(WidgetForm(title = "Add a thing", button = "Add", fields = listOf(what, last, every)))
        assertEquals(1, count("Due every (optional)"))
        assertEquals(1, count("What"))
        assertEquals(1, count("Last done"))
        assertEquals(0, count("What (optional)"))
        assertEquals(0, count("Last done (optional)"))
        assertEquals(1, count("days"))
    }

    /** An optional app field: once an app is picked, Clear in the list empties it, and nothing is sent for it. */
    @Test
    fun aPickedAppCanBeCleared() {
        val maps = AppEntry(
            "Maps",
            ComponentName("com.example.maps", "com.example.maps.Main"),
            Profile(Process.myUserHandle(), 0, ProfileKind.PERSONAL, quiet = false),
        )
        val form = WidgetForm(title = "Add a thing", button = "Add", fields = listOf(what, FormField.App("app", optional = true)))
        show(form, apps = listOf(maps))
        field("app").performScrollTo().performClick()
        compose.waitFor("the list of apps") { count("Search apps") == 1 }
        assertEquals("Clear with no app picked", 0, count("Clear"))
        // A search that finds no app says so, and an emptied one lists them again.
        compose.onNodeWithText("Search apps").performTextInput("xyz")
        compose.waitForText("No app matches “xyz”")
        assertEquals(0, count("Maps"))
        compose.onNodeWithText("xyz").performTextReplacement("map")
        compose.waitForText("Maps")
        assertEquals(0, count("No app matches “map”"))
        compose.onNodeWithText("Maps").performClick()
        compose.waitFor("Maps is picked") { count("Search apps") == 0 && count("Maps") == 1 }
        field("app").performScrollTo().performClick()
        compose.waitForText("Clear")
        compose.onNodeWithText("Clear").performClick()
        compose.waitForText("Pick an app…")
        field("what").performTextInput("Fed the cat")
        compose.waitFor("Add turns on") { runCatching { save().assertIsEnabled() }.isSuccess }
        save().performClick()
        compose.waitFor("the sheet closes") { !open }
        assertEquals(listOf(mapOf<String, Any>("what" to "Fed the cat")), runs.toList())
    }

    /** With a default, Due every's label says it, and Add left empty sends it. */
    @Test
    fun aDefaultShowsAndIsSent() {
        val last = FormField.Date("last", label = "Last done", value = "today")
        val every = FormField.Number("every", label = "Due every", unit = "days", optional = true, default = 30.0)
        show(WidgetForm(title = "Add a thing", button = "Add", fields = listOf(what, last, every)))
        assertEquals(1, count("Due every (default: 30 days)"))
        field("what").performTextInput("Fed the cat")
        compose.waitFor("Add turns on") { runCatching { save().assertIsEnabled() }.isSuccess }
        save().performClick()
        compose.waitFor("the sheet closes") { !open }
        assertEquals(30L, runs.single()["every"])
    }
}
