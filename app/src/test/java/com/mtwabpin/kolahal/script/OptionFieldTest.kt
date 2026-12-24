// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.OptionField.AppName
import com.mtwabpin.kolahal.script.OptionField.Typed
import com.mtwabpin.kolahal.ui.scripts.OptionWords
import com.mtwabpin.kolahal.widgets.FormField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/**
 * An `@option` that is a number, a day, a time or an app ([OptionField]): what its values may be, what `plugin set`
 * makes of one, and what its row says. How its line is read is in the cases that the website shares
 * (site/scripts/plugin-cases.json, [SiteScriptCheckTest]).
 */
class OptionFieldTest {
    private val today = LocalDate.of(2026, 12, 25)

    private fun option(line: String): ScriptMeta.Option = ScriptMeta.options("-- @option $line").single()
    private fun field(line: String): FormField = option(line).field!!

    private val goal = option("goal 8 [number 0..20 glasses] What you aim for")
    private val shade = option("shade 0.5 [number 0.00..1.00] How dark")
    private val until = option("until \"\" [date today..] The day it ends")
    private val at = option("at 07:30 [time] When it tells you")
    private val app = option("app \"\" [app] The app it counts")

    @Test
    fun theLineGivesAFormsField() {
        assertEquals(FormField.Number("goal", min = 0.0, max = 20.0, unit = "glasses"), goal.field)
        assertEquals("What you aim for", goal.desc)
        assertEquals("8", goal.default)
        assertEquals(FormField.Number("shade", min = 0.0, max = 1.0, decimals = 2), shade.field)
        assertEquals(FormField.Date("until", min = "today", optional = true), until.field)
        assertEquals(FormField.Time("at"), at.field)
        assertEquals(FormField.App("app", optional = true), app.field)
        assertNull(option("city London The city").field)
    }

    @Test
    fun aValueThatWasSetIsReadCleanOrNotAtAll() {
        fun read(o: ScriptMeta.Option, value: String) = ScriptOptions.values(listOf(o), mapOf(o.name to value))[o.name]
        assertEquals("12", read(goal, " 12 "))
        assertEquals("12", read(goal, "12.0"))
        assertEquals("0.25", read(shade, "0,25"))
        // Set as text, before the plugin asked for a number: the default, and the text stays where it is.
        assertEquals("8", read(goal, "8 a day"))
        assertEquals("8", read(goal, "40"))
        assertEquals("8", read(goal, ""))
        assertEquals("07:30", read(at, "25:00"))
        // An app's name from before stays the plugin's to find.
        assertEquals("YouTube", read(app, "YouTube"))
        assertEquals("", read(app, ""))
        // A day that was picked in time is still the plugin's once it has passed.
        assertEquals("2020-01-01", read(until, "2020-01-01"))
        assertEquals("", read(until, "soon"))
    }

    @Test
    fun whatIsNotUsedIsSaid() {
        val declared = listOf(goal, at, app, option("city London The city"))
        val set = mapOf("goal" to "40", "at" to "08:00", "app" to "YouTube", "city" to "Paris", "gone" to "x")
        assertEquals(mapOf("goal" to "40"), ScriptOptions.unused(declared, set))
        assertEquals(setOf("at", "app", "city"), ScriptOptions.changed(declared, set))
        // A further widget's value that isn't used falls back to the plugin's.
        assertEquals("12", ScriptOptions.values(listOf(goal), mapOf("goal" to "12"), mapOf("goal" to "many"))["goal"])
        assertEquals("What you aim for\n“40” isn't used: it must be a whole number from 0 to 20", OptionWords.detail(goal, "40"))
        assertEquals("What you aim for", OptionWords.detail(goal, null))
    }

    @Test
    fun theWordsForAValue() {
        fun words(brackets: String) = OptionField.words(field("x \"\" $brackets X"))
        assertEquals("a whole number", words("[number]"))
        assertEquals("a whole number from 0 to 20", words("[number 0..20 kg]"))
        assertEquals("a number, at least -1.5, with up to 1 decimal", words("[number -1.5..]"))
        assertEquals("a number, at most 2, with up to 2 decimals", words("[number ..2.00]"))
        assertEquals("a day from today on", words("[date today..]"))
        assertEquals("a day up to 2026-12-31", words("[date ..2026-12-31]"))
        assertEquals("a day from 2026-01-01 to today", words("[date 2026-01-01..today]"))
        assertEquals("a time", words("[time]"))
        assertEquals("an app", words("[app]"))
    }

    private val apps = listOf(
        AppName("YouTube", "com.google.android.youtube"), AppName("YouTube", "com.google.android.youtube"),
        AppName("Clock", "com.example.clock"), AppName("Clock", "org.example.clock"),
    )

    private fun typed(o: ScriptMeta.Option, text: String) = OptionField.typed(o.name, o.field!!, text, today) { apps }

    @Test
    fun aTypedValueIsCheckedAsItsFieldDoes() {
        assertEquals(Typed.Ok("12"), typed(goal, "12"))
        assertEquals(Typed.No("goal must be a whole number from 0 to 20"), typed(goal, "21"))
        assertEquals(Typed.No("goal must be a whole number from 0 to 20"), typed(goal, "2.5"))
        assertEquals(Typed.No("goal must be a whole number from 0 to 20"), typed(goal, ""))
        assertEquals(Typed.Ok("0.25"), typed(shade, "0,25"))
        assertEquals(Typed.Ok("07:05"), typed(at, "7:05"))
        assertEquals(Typed.No("at must be a time\nWrite it as 07:30"), typed(at, "soon"))
        assertEquals(Typed.Ok("2026-12-25"), typed(until, "2026-12-25"))
        assertEquals(Typed.No("until must be a day from today on\nWrite it as 2026-12-25"), typed(until, "2026-12-24"))
        assertEquals(Typed.Ok(""), typed(until, ""))
    }

    @Test
    fun aTypedAppGoesByItsNameOrItsPackage() {
        assertEquals(Typed.Ok("com.google.android.youtube"), typed(app, "youtube"))
        assertEquals(Typed.Ok("com.google.android.youtube"), typed(app, "com.google.android.youtube"))
        // One that isn't installed yet.
        assertEquals(Typed.Ok("com.example.later"), typed(app, "com.example.later"))
        assertEquals(Typed.No("No app is called My app"), typed(app, "My app"))
        assertEquals(Typed.No("2 apps are called clock\nName one by its package: com.example.clock, org.example.clock"), typed(app, "clock"))
        assertEquals(Typed.Ok(""), typed(app, ""))
    }

    @Test
    fun theRowShowsAValueAsPeopleReadIt() {
        fun shown(o: ScriptMeta.Option, value: String, clock24: Boolean = true) =
            OptionWords.shown(o, value, today, clock24, Locale.ENGLISH) { pkg -> apps.firstOrNull { it.pkg == pkg }?.name }
        assertEquals("8 glasses", shown(goal, "8"))
        assertEquals("0.5", shown(shade, "0.5"))
        assertEquals("31 Dec", shown(until, "2026-12-31"))
        assertEquals("1 Jan 2027", shown(until, "2027-01-01"))
        assertEquals("07:30", shown(at, "07:30"))
        assertFalse(shown(at, "19:30", clock24 = false) == "19:30")
        assertEquals("YouTube", shown(app, "com.google.android.youtube"))
        assertEquals("com.example.later", shown(app, "com.example.later"))
        assertEquals(OptionWords.EMPTY, shown(app, ""))
        assertTrue(shown(option("city London The city"), "Paris") == "Paris")
    }
}
