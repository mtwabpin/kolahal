// LAST_UPDATED: [2026-12-25 Fri 00:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.forms

import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.widgets.FormChecks
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/**
 * A form's sheet apart from drawing it ([FormFill], [FormDays], [FormTimes]): when a field says what
 * is wrong, what each outcome of the run does to the sheet, the title and button words, the date
 * chips and the day on Pick a day…, and what a label ends with: "(optional)" or the default.
 */
class FormFillTest {
    private val today = LocalDate.of(2026, 12, 5)
    private val what = FormField.Text("what", notIn = listOf("Watered the plants", "Haircut"))
    private val days = FormField.Number("days", optional = true)
    private val form = WidgetForm(title = "Add a thing", button = "Add", fields = listOf(what, days))

    private fun fill() = FormFill(form, today, mapOf("what" to null, "days" to null))

    /** A field that is needed and empty says nothing until it was changed or Save was asked for. */
    @Test
    fun anEmptyFieldWaitsUntilTouchedOrTried() {
        val start = fill()
        assertNull(start.message(what))
        assertNotNull(start.set("what", "").message(what))
        assertNotNull(start.tried().message(what))
        assertNull(start.values)
        assertFalse(start.canSave)
    }

    /** A thing already in the list says so at once, in any capitals and spacing, and Save is off. */
    @Test
    fun alreadyInTheListShowsAtOnce() {
        val typed = fill().copy(raw = mapOf("what" to "  haircut ", "days" to null))
        assertEquals("Already in the list", typed.message(what))
        assertEquals("Already in the list", fill().set("what", "watered   THE plants").message(what))
        assertNull(fill().set("what", "Hair").message(what))
        assertFalse(typed.canSave)
    }

    /** A text over its length says so at once; one at its length doesn't. */
    @Test
    fun tooLongShowsAtOnce() {
        val short = FormField.Text("t", max = 5)
        fun message(raw: String?) = FormFill(WidgetForm(fields = listOf(short)), today, mapOf("t" to raw)).message(short)
        assertEquals("At most 5 characters", message("abcdef"))
        assertNull(message(" abcde "))
        assertNull(message(null))
    }

    /**
     * A card shown yesterday starts its form with a day that is too early by now: Save is off, and the
     * field says why before it is touched.
     */
    @Test
    fun aStartingValueThatIsWrongSaysSo() {
        val day = FormField.Date("day", value = "2026-12-04", min = "today")
        val start = FormFill.start(WidgetForm(fields = listOf(day)), today)
        assertFalse(start.canSave)
        assertEquals("Not before today", start.message(day))
        val picked = start.set("day", "2026-12-06")
        assertNull(picked.message(day))
        assertTrue(picked.canSave)
    }

    /** Right values turn Save on; a run waiting turns it off. */
    @Test
    fun saveFollowsTheValues() {
        val right = fill().set("what", "Watered the roses")
        assertEquals("Watered the roses", right.values!!["what"])
        assertFalse("days" in right.values!!)
        assertTrue(right.canSave)
        assertFalse(right.saving().canSave)
    }

    /** It ran, or goes on past the wait: the sheet closes. */
    @Test
    fun doneAndLateClose() {
        val saving = fill().set("what", "x").saving()
        assertNull(saving.answered(FormRuns.Outcome.Done))
        assertNull(saving.answered(FormRuns.Outcome.Late(UUID.randomUUID())))
    }

    /** The script refused a field: its message is under that field, the values stay, Save is on again. */
    @Test
    fun refusedGoesUnderItsField() {
        val saving = fill().set("what", "Haircut2").saving()
        val back = saving.answered(FormRuns.Outcome.Refused("Not on Sundays", "what"))!!
        assertFalse(back.running)
        assertEquals("Haircut2", back.raw["what"])
        assertEquals("Not on Sundays", back.message(what))
        assertNull(back.top)
        assertTrue(back.canSave)
        // A change to the field takes the message away.
        assertNull(back.set("what", "Haircut3").message(what))
    }

    /** A refusal for no field, or one the form doesn't have, goes under the title. */
    @Test
    fun refusedWithoutAFieldGoesUnderTheTitle() {
        val saving = fill().set("what", "x").saving()
        assertEquals("Full", saving.answered(FormRuns.Outcome.Refused("Full", null))!!.top)
        assertEquals("Full", saving.answered(FormRuns.Outcome.Refused("Full", "nope"))!!.top)
    }

    /** A failed run says "Failed:" and the error's first line; a run that didn't start says why. */
    @Test
    fun failedAndNotRunGoUnderTheTitle() {
        val saving = fill().set("what", "x").saving()
        assertEquals("Failed: boom", saving.answered(FormRuns.Outcome.Failed("boom"))!!.top)
        assertEquals("Script not found", saving.answered(FormRuns.Outcome.NotRun("Script not found"))!!.top)
        // Save again: the message goes.
        assertNull(saving.answered(FormRuns.Outcome.Failed("boom"))!!.saving().top)
    }

    /** The title is the form's, else the action's label, else Save; the button is the form's, else Save. */
    @Test
    fun titleAndButton() {
        val bare = WidgetForm(fields = listOf(what))
        assertEquals("Add a thing", FormFill.title(FormRequest("s", "add", "Add", form)))
        assertEquals("Add", FormFill.title(FormRequest("s", "add", "Add", bare)))
        assertEquals("Save", FormFill.title(FormRequest("s", "add", null, bare)))
        assertEquals("Add", FormFill.button(form))
        assertEquals("Save", FormFill.button(bare))
    }

    /** The first text or number field takes the keyboard; Enter on the last one saves. */
    @Test
    fun typedFields() {
        val mixed = WidgetForm(fields = listOf(FormField.Date("d"), what, FormField.Switch("s"), days))
        assertEquals(listOf(what, days), FormFill.typed(mixed))
    }

    /** The counter shows near the limit only. It counts as the field's check does: an emoji is one, the spaces around none. */
    @Test
    fun counter() {
        assertNull(FormFill.counter("a".repeat(69), 80))
        assertEquals("70/80", FormFill.counter("a".repeat(70), 80))
        assertEquals("81/80", FormFill.counter("a".repeat(81), 80))
        val field = FormField.Text("t", max = 12)
        val emoji = " " + "🔦".repeat(12) + " "
        assertEquals("12/12", FormFill.counter(emoji, 12))
        assertNull(FormChecks.error(field, emoji, today))
    }

    /** Today and Yesterday show where the limits allow them. */
    @Test
    fun dateChipsInsideTheLimits() {
        assertEquals(listOf("Today", "Yesterday"), FormDays.chips(FormField.Date("d"), today).map { it.first })
        assertEquals(listOf("Today"), FormDays.chips(FormField.Date("d", min = "today"), today).map { it.first })
        assertEquals(listOf("Yesterday"), FormDays.chips(FormField.Date("d", max = "2026-12-04"), today).map { it.first })
        assertEquals(emptyList<String>(), FormDays.chips(FormField.Date("d", min = "2027-01-01"), today).map { it.first })
    }

    /** A day no chip stands for shows on Pick a day…'s chip, short. */
    @Test
    fun pickedDay() {
        val field = FormField.Date("d")
        assertNull(FormDays.picked(field, "2026-12-05", today))
        assertNull(FormDays.picked(field, "today", today))
        assertEquals(LocalDate.of(2026, 12, 2), FormDays.picked(field, "2026-12-02", today))
        assertEquals("2 Dec", FormDays.short(LocalDate.of(2026, 12, 2), today, Locale.UK))
        assertEquals("2 Dec 2025", FormDays.short(LocalDate.of(2025, 12, 2), today, Locale.UK))
    }

    /** The calendar's milliseconds are the day's start in UTC, both ways; its years follow the limits. */
    @Test
    fun calendarDays() {
        val day = LocalDate.of(2026, 12, 2)
        assertEquals(day, FormDays.of(FormDays.millis(day)))
        assertEquals(1_796_169_600_000L, FormDays.millis(day))
        assertEquals(2026..2100, FormDays.years(FormField.Date("d", min = "today"), today))
        assertEquals(1900..2026, FormDays.years(FormField.Date("d", max = "today"), today))
    }

    /** Times are raw "07:30", shown in the clock's form. */
    @Test
    fun times() {
        assertEquals("07:05", FormTimes.raw(7, 5))
        assertEquals("19:30", FormTimes.shown("19:30", clock24 = true, Locale.UK))
        assertNull(FormTimes.shown("soon", clock24 = true, Locale.UK))
        assertNull(FormTimes.time(null))
    }

    private fun suffix(field: FormField) = FormFill.suffix(field, today, clock24 = true, Locale.UK) { pkg ->
        if (pkg == "org.example.maps") "Maps" else null
    }

    /** An optional field's label ends with "(optional)"; a needed field's and a switch's end with nothing. */
    @Test
    fun optionalFieldsSaySo() {
        val every = FormField.Number("every", label = "Due every", unit = "days", optional = true)
        assertEquals(" (optional)", suffix(every))
        assertEquals("Due every (optional)", FormFill.label(every, today, clock24 = true))
        assertEquals("What", FormFill.label(FormField.Text("what", label = "What"), today, clock24 = true))
        assertEquals("days (optional)", FormFill.label(days, today, clock24 = true))
        assertEquals("", suffix(what))
        assertEquals("", suffix(FormField.Date("last", value = "today")))
        assertEquals("", suffix(FormField.Switch("done", label = "Done")))
        assertEquals(" (optional)", suffix(FormField.App("app", optional = true)))
    }

    /** With a default, the label ends with it as the field shows it, in each kind's form. */
    @Test
    fun aDefaultShowsInTheLabel() {
        val every = FormField.Number("every", label = "Due every", unit = "days", optional = true, default = 30.0)
        assertEquals("Due every (default: 30 days)", FormFill.label(every, today, clock24 = true))
        assertEquals(" (default: 2.5)", suffix(FormField.Number("n", decimals = 1, optional = true, default = 2.5)))
        assertEquals(" (default: Today)", suffix(FormField.Date("d", optional = true, default = "today")))
        assertEquals(" (default: Today)", suffix(FormField.Date("d", optional = true, default = "2026-12-05")))
        assertEquals(" (default: Yesterday)", suffix(FormField.Date("d", optional = true, default = "2026-12-04")))
        assertEquals(" (default: 2 Dec)", suffix(FormField.Date("d", optional = true, default = "2026-12-02")))
        assertEquals(" (default: 07:30)", suffix(FormField.Time("t", optional = true, default = "07:30")))
        val shop = FormField.Choice(
            "shop",
            choices = listOf(FormField.Choice.Option("market", "Market"), FormField.Choice.Option("web", "On the web")),
            optional = true, default = "web",
        )
        assertEquals(" (default: On the web)", suffix(shop))
        assertEquals(" (default: Milk)", suffix(FormField.Text("t", optional = true, default = "Milk")))
        assertEquals(
            " (default: Watered the pla…)",
            suffix(FormField.Text("t", optional = true, default = "Watered the plants")),
        )
        assertEquals(" (default: Maps)", suffix(FormField.App("app", optional = true, default = "org.example.maps")))
        assertEquals(" (default: org.example.x)", suffix(FormField.App("app", optional = true, default = "org.example.x")))
    }

    /** An optional field left empty sends its default, typed as its kind's value; without one it is absent. */
    @Test
    fun anEmptyOptionalFieldSendsItsDefault() {
        val every = FormField.Number("every", unit = "days", optional = true, default = 30.0)
        val since = FormField.Date("since", optional = true, default = "today")
        val note = FormField.Text("note", optional = true)
        val added = WidgetForm(fields = listOf(what, every, since, note))
        val empty = FormFill.start(added, today).set("what", "Haircuts")
        assertEquals(
            mapOf<String, Any>("what" to "Haircuts", "every" to 30L, "since" to "2026-12-05"),
            empty.values,
        )
        val filled = empty.set("every", "14").set("since", "2026-12-01").set("note", "x")
        assertEquals(
            mapOf<String, Any>("what" to "Haircuts", "every" to 14L, "since" to "2026-12-01", "note" to "x"),
            filled.values,
        )
        // The field starts empty: a default is not a value.
        assertNull(FormFill.start(added, today).raw["every"])
    }
}
