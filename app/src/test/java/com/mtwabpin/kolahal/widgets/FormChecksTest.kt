// LAST_UPDATED: [2026-12-10 Thu 16:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The checks a form's sheet runs as you type and when you save ([FormChecks]). */
class FormChecksTest {
    private val today = LocalDate.of(2026, 12, 5)

    private fun error(field: FormField, raw: String?) = FormChecks.error(field, raw, today)

    @Test
    fun anEmptyFieldIsRequiredUnlessOptional() {
        assertEquals(FormChecks.REQUIRED, error(FormField.Text("what"), null))
        assertEquals(FormChecks.REQUIRED, error(FormField.Text("what"), "   "))
        assertNull(error(FormField.Text("what", optional = true), ""))
        assertEquals(FormChecks.REQUIRED, error(FormField.Number("n"), ""))
        assertEquals(FormChecks.REQUIRED, error(FormField.App("app"), null))
        // A switch always has a value.
        assertNull(error(FormField.Switch("on"), null))
    }

    @Test
    fun textCountsCharactersAsTheyAreSeen() {
        val f = FormField.Text("what", max = 3)
        assertNull(error(f, "abc"))
        assertNull(error(f, "  abc  "))
        assertEquals("At most 3 characters", error(f, "abcd"))
        // An emoji outside the basic plane is one character, not two.
        assertNull(error(f, "a😀b"))
    }

    @Test
    fun notInIgnoresCapitalsAndSpaces() {
        val f = FormField.Text("what", notIn = listOf("Buy  milk", "Call mum"))
        assertEquals(FormChecks.IN_THE_LIST, error(f, "buy milk"))
        assertEquals(FormChecks.IN_THE_LIST, error(f, "  CALL   MUM "))
        assertNull(error(f, "buy milks"))
    }

    @Test
    fun numbersTakeAPointOrAComma() {
        val f = FormField.Number("w", decimals = 1)
        for (ok in listOf("78", "78.4", "78,4", "+3", "-2", ".5", "5.", "78.40")) assertNull(ok, error(f, ok))
        for (bad in listOf("abc", "1e3", "1.2.3", "1 000", "--1", ",")) assertEquals(bad, FormChecks.NOT_A_NUMBER, error(f, bad))
    }

    @Test
    fun decimalsAreLimited() {
        assertEquals(FormChecks.WHOLE_ONLY, error(FormField.Number("n"), "1.5"))
        assertNull(error(FormField.Number("n"), "2.0"))
        assertEquals("At most 1 decimal", error(FormField.Number("n", decimals = 1), "1.25"))
        assertEquals("At most 2 decimals", error(FormField.Number("n", decimals = 2), "1.255"))
        assertNull(error(FormField.Number("n", decimals = 2), "1.250"))
    }

    @Test
    fun numbersStayInTheirRange() {
        val both = FormField.Number("n", min = 1.0, max = 3650.0)
        assertNull(error(both, "1"))
        assertNull(error(both, "3650"))
        assertEquals("From 1 to 3650", error(both, "0"))
        assertEquals("From 1 to 3650", error(both, "3651"))
        assertEquals("At least 0.5", error(FormField.Number("n", min = 0.5, decimals = 1), "0.4"))
        assertEquals("At most 100", error(FormField.Number("n", max = 100.0), "101"))
    }

    @Test
    fun numbersTheScriptCantGetAreTooLarge() {
        val whole = FormField.Number("n")
        assertNull(error(whole, Long.MAX_VALUE.toString()))
        assertNull(error(whole, Long.MIN_VALUE.toString()))
        assertEquals(FormChecks.TOO_LARGE, error(whole, "9223372036854775808"))
        assertEquals(FormChecks.TOO_LARGE, error(whole, "-9223372036854775809"))
        assertEquals(FormChecks.TOO_LARGE, error(whole, "9".repeat(20)))
        // Past a Double's range, a decimal field's number would reach the script as nil.
        val decimal = FormField.Number("w", decimals = 1)
        assertNull(error(decimal, "9".repeat(20)))
        assertEquals(FormChecks.TOO_LARGE, error(decimal, "9".repeat(400)))
        assertEquals(FormChecks.TOO_LARGE, error(decimal, "-" + "9".repeat(400)))
        // A field with a range says its range.
        assertEquals("At most 100", error(FormField.Number("n", max = 100.0), "9".repeat(20)))
        assertNull(FormChecks.values(WidgetForm(fields = listOf(whole)), mapOf("n" to "9".repeat(20)), today))
    }

    @Test
    fun datesAreRealDaysWithinTheirBounds() {
        val f = FormField.Date("d", min = "today", max = "2027-01-31")
        assertNull(error(f, "2026-12-05"))
        assertNull(error(f, "2027-01-31"))
        assertEquals("Not before today", error(f, "2026-12-04"))
        assertEquals("Not after 31 Jan 2027", error(f, "2027-02-01"))
        assertEquals(FormChecks.NOT_A_DATE, error(f, "2027-02-30"))
        assertEquals(FormChecks.NOT_A_DATE, error(f, "5/12/2026"))
        assertEquals(FormChecks.NOT_A_DATE, error(f, "today"))
        assertEquals("Not before 2 Nov 2026", error(FormField.Date("d", min = "2026-11-02"), "2026-11-01"))
        assertEquals("Not after today", error(FormField.Date("d", max = "TODAY"), "2026-12-06"))
    }

    @Test
    fun timesAreHoursAndMinutes() {
        val f = FormField.Time("t")
        for (ok in listOf("00:00", "09:30", "23:59")) assertNull(ok, error(f, ok))
        for (bad in listOf("24:00", "9:30", "12:60", "noon")) assertEquals(bad, FormChecks.NOT_A_TIME, error(f, bad))
    }

    @Test
    fun choicesAndSwitchesTakeTheirOwnValues() {
        val f = FormField.Choice("c", choices = listOf(FormField.Choice.Option("a"), FormField.Choice.Option("b", "Bee")))
        assertNull(error(f, "b"))
        assertEquals(FormChecks.NOT_A_CHOICE, error(f, "Bee"))
        assertNull(error(FormField.Switch("s"), "true"))
        assertEquals(FormChecks.NOT_A_CHOICE, error(FormField.Switch("s"), "yes"))
        assertNull(error(FormField.App("app"), "org.example.app"))
    }

    @Test
    fun whatAFormStartsWith() {
        val form = WidgetForm(
            fields = listOf(
                FormField.Text("t", value = "milk"),
                FormField.Number("n", value = 3650.0),
                FormField.Number("w", value = 78.4, decimals = 1),
                FormField.Date("d", value = "Today"),
                FormField.Date("e", value = "2027-01-02"),
                FormField.Time("h"),
                FormField.Switch("s", value = true),
            )
        )
        assertEquals(
            mapOf("t" to "milk", "n" to "3650", "w" to "78.4", "d" to "2026-12-05", "e" to "2027-01-02", "h" to null, "s" to "true"),
            FormChecks.initial(form, today),
        )
    }

    @Test
    fun valuesHaveTheirTypes() {
        val form = WidgetForm(
            fields = listOf(
                FormField.Text("t"),
                FormField.Number("n"),
                FormField.Number("w", decimals = 1),
                FormField.Date("d"),
                FormField.Time("h", optional = true),
                FormField.Choice("c", choices = listOf(FormField.Choice.Option("a"))),
                FormField.Switch("s"),
                FormField.Text("note", optional = true),
            )
        )
        val raw = mapOf("t" to "  milk ", "n" to "+2", "w" to "78,4", "d" to "2026-12-24", "c" to "a", "s" to "true", "note" to " ")
        assertEquals(
            mapOf("t" to "milk", "n" to 2L, "w" to 78.4, "d" to "2026-12-24", "c" to "a", "s" to true),
            FormChecks.values(form, raw, today),
        )
        // A whole number in a field with decimals is still a Double.
        assertEquals(2.0, FormChecks.values(WidgetForm(fields = listOf(FormField.Number("w", decimals = 1))), mapOf("w" to "2"), today)!!["w"])
        // A switch never touched is false.
        assertEquals(mapOf("s" to false), FormChecks.values(WidgetForm(fields = listOf(FormField.Switch("s"))), emptyMap(), today))
    }

    @Test
    fun oneBadFieldGivesNoValues() {
        val form = WidgetForm(fields = listOf(FormField.Text("t"), FormField.Number("n")))
        assertNull(FormChecks.values(form, mapOf("t" to "milk", "n" to "x"), today))
        assertNull(FormChecks.values(form, mapOf("t" to "milk"), today))
    }

    @Test
    fun numbersAreShownPlainly() {
        assertEquals("3650", FormChecks.numberText(3650.0))
        assertEquals("78.4", FormChecks.numberText(78.4))
        assertEquals("1000", FormChecks.numberText(1e3))
        assertEquals("0.001", FormChecks.numberText(0.001))
    }
}
