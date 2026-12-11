// LAST_UPDATED: [2026-12-12 Sat 02:01]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Forms on a widget's actions, the card's button and the menus, as `widget.show` reads them ([WidgetParser]). */
class WidgetFormParserTest {
    private fun parse(raw: Map<String, Any?>, kind: WidgetKind = WidgetKind.STAT) =
        WidgetParser.parse(raw, kind, { it }, { it })

    private fun refused(raw: Map<String, Any?>, kind: WidgetKind = WidgetKind.STAT): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw, kind) }.message

    private fun stat(tap: Map<String, Any?>) = parse(mapOf("value" to "1", "tap" to tap)) as WidgetSpec.Stat

    /** The form of a stat's tap with [fields]. */
    private fun formOf(vararg fields: Map<String, Any?>) =
        stat(mapOf("args" to "add", "form" to mapOf("fields" to fields.toList()))).base.tap!!.form!!

    /** Why a stat's tap with a form of [fields] is refused. */
    private fun fieldRefused(vararg fields: Map<String, Any?>) =
        refused(mapOf("value" to "1", "tap" to mapOf("args" to "add", "form" to mapOf("fields" to fields.toList()))))

    // ---- taps ---------------------------------------------------------------------------------

    @Test
    fun aTapTakesAFormAndDanger() {
        val tap = stat(
            mapOf(
                "args" to "add", "label" to "Add", "danger" to true,
                "form" to mapOf("title" to "add a thing", "button" to "add", "fields" to listOf(mapOf("name" to "what", "kind" to "text"))),
            )
        ).base.tap!!
        assertEquals(
            WidgetTap(
                args = "add", label = "Add", danger = true,
                form = WidgetForm(title = "Add a thing", button = "Add", fields = listOf(FormField.Text("what"))),
            ),
            tap,
        )
        assertTrue(stat(mapOf("url" to "https://example.com", "danger" to true)).base.tap!!.danger)
    }

    @Test
    fun aFormGoesOnlyWithArgs() {
        assertEquals(
            "widget: tap: form goes with args, not with url: a link opens no form",
            refused(mapOf("value" to "1", "tap" to mapOf("url" to "https://example.com", "form" to mapOf<String, Any>()))),
        )
        assertEquals("widget: tap: danger must be true or false, not 'yes'", refused(mapOf("value" to "1", "tap" to mapOf("args" to "a", "danger" to "yes"))))
    }

    @Test
    fun aSwitchTakesNoForm() {
        val toggle = mapOf("label" to "Mute", "on" to true, "tap" to mapOf("args" to "mute", "form" to mapOf("fields" to emptyList<Any>())))
        assertEquals(
            "widget: item 1 of items: tap takes no form on a switch: a switch runs this plugin at once",
            refused(mapOf("items" to listOf(toggle)), WidgetKind.TOGGLES),
        )
    }

    // ---- fields -------------------------------------------------------------------------------

    @Test
    fun eachKindOfField() {
        val fields = formOf(
            mapOf("name" to "what", "kind" to "text", "label" to "what", "hint" to "milk", "max" to 40, "notIn" to listOf("bread", " ")),
            mapOf("name" to "kg", "kind" to "number", "value" to 78.4, "min" to 0, "max" to 500, "decimals" to 1, "unit" to "kg"),
            mapOf("name" to "due", "kind" to "date", "value" to "Today", "min" to "TODAY", "max" to "2030-12-31", "optional" to true),
            mapOf("name" to "at", "kind" to "time", "value" to "09:30"),
            mapOf("name" to "shop", "kind" to "choice", "choices" to listOf("market", 7, mapOf("value" to "web", "label" to "on the web", "icon" to "🛒"))),
            mapOf("name" to "urgent", "kind" to "switch", "value" to true),
        ).fields
        assertEquals(
            listOf(
                FormField.Text("what", label = "What", hint = "milk", max = 40, notIn = listOf("bread")),
                FormField.Number("kg", value = 78.4, min = 0.0, max = 500.0, decimals = 1, unit = "kg"),
                FormField.Date("due", value = "today", min = "today", max = "2030-12-31", optional = true),
                FormField.Time("at", value = "09:30"),
                FormField.Choice(
                    "shop",
                    choices = listOf(
                        FormField.Choice.Option("market", "Market"),
                        FormField.Choice.Option("7", "7"),
                        FormField.Choice.Option("web", "On the web", "🛒"),
                    ),
                ),
                FormField.Switch("urgent", value = true),
            ),
            fields,
        )
        assertEquals(listOf(FormField.App("app")), formOf(mapOf("name" to "app", "kind" to "app")).fields)
    }

    @Test
    fun aFieldNeedsANameAndAKind() {
        assertEquals(
            "widget: tap: form: item 1 of fields: name is needed: what event.values calls the field, in letters, digits and _",
            fieldRefused(mapOf("kind" to "text")),
        )
        assertTrue(fieldRefused(mapOf("name" to "2nd", "kind" to "text"))!!.contains("name must be letters, digits and _"))
        assertTrue(fieldRefused(mapOf("name" to "a b", "kind" to "text"))!!.contains("name must be letters, digits and _"))
        assertEquals(
            "widget: tap: form: item 1 of fields: kind is needed: text, number, date, time, choice, switch or app",
            fieldRefused(mapOf("name" to "x")),
        )
        assertTrue(fieldRefused(mapOf("name" to "x", "kind" to "color"))!!.startsWith("widget: tap: form: item 1 of fields: kind must be"))
    }

    @Test
    fun eachKindTakesItsOwnSettings() {
        assertEquals(
            "widget: tap: form: item 1 of fields: a number field has no field 'hint'; use name, kind, label, value, optional, default, min, max, decimals, unit",
            fieldRefused(mapOf("name" to "n", "kind" to "number", "hint" to "kg")),
        )
        assertEquals(
            "widget: tap: form: item 1 of fields: a switch field has no field 'optional'; use name, kind, label, value",
            fieldRefused(mapOf("name" to "s", "kind" to "switch", "optional" to true)),
        )
        assertTrue(fieldRefused(mapOf("name" to "c", "kind" to "choice"))!!.contains("choices is needed"))
    }

    @Test
    fun aFieldsOwnValuePassesItsChecks() {
        assertEquals(
            "widget: tap: form: item 1 of fields: value '9' doesn't pass the field's own check: From 1 to 5",
            fieldRefused(mapOf("name" to "n", "kind" to "number", "value" to 9, "min" to 1, "max" to 5)),
        )
        assertTrue(fieldRefused(mapOf("name" to "n", "kind" to "number", "value" to 1.5))!!.endsWith("Whole numbers only"))
        // A starting text in its own notIn is the sheet's to point out, not a reason to take the card away.
        val kept = formOf(mapOf("name" to "t", "kind" to "text", "value" to "Milk", "notIn" to listOf("milk"))).fields.single()
        assertEquals(listOf("milk"), (kept as FormField.Text).notIn)
        assertTrue(fieldRefused(mapOf("name" to "t", "kind" to "text", "value" to "x".repeat(81)))!!.endsWith("At most 80 characters"))
        assertTrue(fieldRefused(mapOf("name" to "t", "kind" to "time", "value" to "9:30"))!!.endsWith("Not a valid time"))
        assertTrue(fieldRefused(mapOf("name" to "c", "kind" to "choice", "value" to "z", "choices" to listOf("a")))!!.endsWith("Not one of the choices"))
        // A day against "today" is only checked when the sheet opens.
        assertEquals("2020-01-01", (formOf(mapOf("name" to "d", "kind" to "date", "value" to "2020-01-01", "min" to "today")).fields[0] as FormField.Date).value)
    }

    /** An optional field of every kind but a switch takes a default, in its kind's form. */
    @Test
    fun anOptionalFieldTakesADefault() {
        val choices = listOf("market", "web")
        val fields = formOf(
            mapOf("name" to "t", "kind" to "text", "optional" to true, "default" to "Milk"),
            mapOf("name" to "n", "kind" to "number", "optional" to true, "default" to 30, "min" to 1, "max" to 3650, "unit" to "days"),
            mapOf("name" to "d", "kind" to "date", "optional" to true, "default" to "Today", "max" to "today"),
            mapOf("name" to "at", "kind" to "time", "optional" to true, "default" to "07:30"),
            mapOf("name" to "c", "kind" to "choice", "optional" to true, "default" to "web", "choices" to choices),
            mapOf("name" to "app", "kind" to "app", "optional" to true, "default" to "org.example.maps"),
        ).fields
        assertEquals(
            listOf(
                FormField.Text("t", optional = true, default = "Milk"),
                FormField.Number("n", min = 1.0, max = 3650.0, unit = "days", optional = true, default = 30.0),
                FormField.Date("d", max = "today", optional = true, default = "today"),
                FormField.Time("at", optional = true, default = "07:30"),
                FormField.Choice(
                    "c",
                    choices = listOf(FormField.Choice.Option("market", "Market"), FormField.Choice.Option("web", "Web")),
                    optional = true, default = "web",
                ),
                FormField.App("app", optional = true, default = "org.example.maps"),
            ),
            fields,
        )
    }

    /** A default goes only on an optional field, not on a switch, and passes the checks a value passes. */
    @Test
    fun aDefaultIsRefusedWhereItCantBe() {
        assertEquals(
            "widget: tap: form: item 1 of fields: default needs optional = true: the plugin gets it when the field is left empty",
            fieldRefused(mapOf("name" to "n", "kind" to "number", "default" to 30)),
        )
        assertEquals(
            "widget: tap: form: item 1 of fields: a switch field has no field 'default'; use name, kind, label, value",
            fieldRefused(mapOf("name" to "s", "kind" to "switch", "default" to true)),
        )
        assertEquals(
            "widget: tap: form: item 1 of fields: default '9' doesn't pass the field's own check: From 1 to 5",
            fieldRefused(mapOf("name" to "n", "kind" to "number", "optional" to true, "default" to 9, "min" to 1, "max" to 5)),
        )
        assertTrue(fieldRefused(mapOf("name" to "n", "kind" to "number", "optional" to true, "default" to 1.5))!!.endsWith("Whole numbers only"))
        assertTrue(fieldRefused(mapOf("name" to "c", "kind" to "choice", "optional" to true, "default" to "z", "choices" to listOf("a")))!!.endsWith("Not one of the choices"))
        assertTrue(fieldRefused(mapOf("name" to "d", "kind" to "date", "optional" to true, "default" to "2030-02-30"))!!.contains("default must be a day such as"))
        assertTrue(fieldRefused(mapOf("name" to "d", "kind" to "date", "optional" to true, "default" to "2030-01-01", "max" to "2029-12-31"))!!.endsWith("Not after 31 Dec 2029"))
        assertTrue(fieldRefused(mapOf("name" to "t", "kind" to "time", "optional" to true, "default" to "7:30"))!!.endsWith("Not a valid time"))
        assertTrue(fieldRefused(mapOf("name" to "t", "kind" to "text", "optional" to true, "default" to "x".repeat(81)))!!.endsWith("At most 80 characters"))
    }

    @Test
    fun settingsInTheirRanges() {
        assertTrue(fieldRefused(mapOf("name" to "n", "kind" to "number", "min" to 5, "max" to 1))!!.endsWith("min must not be above max"))
        assertTrue(fieldRefused(mapOf("name" to "d", "kind" to "date", "min" to "2030-01-02", "max" to "2030-01-01"))!!.endsWith("min must not be after max"))
        assertTrue(fieldRefused(mapOf("name" to "d", "kind" to "date", "max" to "2030-02-30"))!!.contains("max must be a day such as"))
        assertTrue(fieldRefused(mapOf("name" to "n", "kind" to "number", "decimals" to 7))!!.contains("decimals must be a whole number from 0 to 6"))
        assertTrue(fieldRefused(mapOf("name" to "t", "kind" to "text", "max" to 0))!!.contains("max must be a whole number from 1 to 200"))
        assertTrue(fieldRefused(mapOf("name" to "c", "kind" to "choice", "choices" to listOf("a", "a")))!!.contains("choices has the value 'a' twice"))
        assertTrue(fieldRefused(mapOf("name" to "c", "kind" to "choice", "choices" to (1..13).toList()))!!.contains("choices has 13 choices: give 12 at most"))
    }

    @Test
    fun sixFieldsEachNamedOnce() {
        val f = mapOf("name" to "a", "kind" to "text")
        assertEquals(
            "widget: tap: form: fields has the name 'a' twice: each field needs a name of its own",
            fieldRefused(f, f),
        )
        assertEquals(
            "widget: tap: form: fields has 7 fields: give 6 at most",
            fieldRefused(*(1..7).map { mapOf("name" to "f$it", "kind" to "text") }.toTypedArray()),
        )
    }

    // ---- the card's button --------------------------------------------------------------------

    private val add = mapOf("icon" to "add", "tap" to mapOf("args" to "add", "label" to "Add a thing"))

    @Test
    fun theButtonIsOnCardsWithATitleRow() {
        assertEquals(listOf(WidgetKind.LIST, WidgetKind.TEXT), WidgetParser.TITLED)
        val text = parse(mapOf("text" to "hi", "button" to add), WidgetKind.TEXT) as WidgetSpec.Text
        assertEquals(WidgetButton("add", WidgetTap(args = "add", label = "Add a thing")), text.base.button)
        assertEquals(
            "widget: button needs a card with a title row (list or text); use tap",
            refused(mapOf("value" to "1", "button" to add)),
        )
    }

    @Test
    fun theButtonRunsThisScriptAndIsNamed() {
        fun r(button: Map<String, Any?>) = refused(mapOf("text" to "hi", "button" to button), WidgetKind.TEXT)
        assertEquals(
            "widget: button: tap must be { args }, not { url }: the button runs this plugin",
            r(mapOf("icon" to "add", "tap" to mapOf("url" to "https://example.com", "label" to "Open"))),
        )
        assertEquals(
            "widget: button: tap needs a label: what a screen reader says for the button, such as \"Add a thing\"",
            r(mapOf("icon" to "add", "tap" to mapOf("args" to "add"))),
        )
        assertTrue(r(mapOf("tap" to mapOf("args" to "add", "label" to "Add")))!!.startsWith("widget: button: icon is needed"))
        assertTrue(r(mapOf("icon" to "add"))!!.startsWith("widget: button: tap is needed"))
    }

    // ---- menus --------------------------------------------------------------------------------

    @Test
    fun menusOnTheCardRowsAndEvents() {
        val menu = listOf(
            mapOf("label" to "clear done", "args" to "clear", "danger" to true),
            mapOf("label" to "Docs", "url" to "https://example.com/docs"),
        )
        val list = parse(mapOf("menu" to menu, "items" to listOf(mapOf("title" to "a", "menu" to menu))), WidgetKind.LIST) as WidgetSpec.Rows
        val want = listOf(
            WidgetTap(args = "clear", label = "Clear done", danger = true),
            WidgetTap(url = "https://example.com/docs", label = "Docs"),
        )
        assertEquals(want, list.base.menu)
        assertEquals(want, list.items[0].menu)
        val agenda = parse(mapOf("events" to listOf(mapOf("title" to "a", "starts" to 1, "menu" to menu))), WidgetKind.AGENDA) as WidgetSpec.Agenda
        assertEquals(want, agenda.events[0].menu)
    }

    @Test
    fun aMenuHasOneToSixNamedActions() {
        assertEquals(
            "widget: item 1 of menu: label is needed: the action's words in the menu",
            refused(mapOf("value" to "1", "menu" to listOf(mapOf("args" to "a")))),
        )
        assertTrue(refused(mapOf("value" to "1", "menu" to emptyList<Any>()))!!.startsWith("widget: menu is empty"))
        assertEquals(
            "widget: menu has 7 actions: give 6 at most",
            refused(mapOf("value" to "1", "menu" to (1..7).map { mapOf("label" to "A$it", "args" to "a") })),
        )
        assertEquals(
            "widget: item 1 of menu: give args or url",
            refused(mapOf("value" to "1", "menu" to listOf(mapOf("label" to "A")))),
        )
    }

    /**
     * A menu's action takes a tap's `page`: with "plugin" the plugin's page opens at once, loading, as
     * the menu closes; with "log" home turns to the log. It goes with args, and is kept in the stored form.
     */
    @Test
    fun aMenuActionMayOpenThePage() {
        val menu = listOf(
            mapOf("label" to "Month", "args" to "month", "page" to "plugin"),
            mapOf("label" to "Log it", "args" to "log", "page" to "log"),
            mapOf("label" to "Clear", "args" to "clear"),
        )
        val list = parse(mapOf("menu" to menu, "items" to listOf(mapOf("title" to "a", "menu" to menu))), WidgetKind.LIST) as WidgetSpec.Rows
        val want = listOf(
            WidgetTap(args = "month", label = "Month", toPage = true),
            WidgetTap(args = "log", label = "Log it", toLog = true),
            WidgetTap(args = "clear", label = "Clear"),
        )
        assertEquals(want, list.base.menu)
        assertEquals(want, list.items[0].menu)
        assertEquals(list, WidgetJson.decode(WidgetJson.encode(list)))
        assertEquals(
            "widget: item 1 of menu: page must be 'log' or 'plugin', not 'home'",
            refused(mapOf("value" to "1", "menu" to listOf(mapOf("label" to "A", "args" to "a", "page" to "home")))),
        )
        assertEquals(
            "widget: item 1 of menu: page goes with args, not with url",
            refused(mapOf("value" to "1", "menu" to listOf(mapOf("label" to "A", "url" to "https://example.com", "page" to "plugin")))),
        )
    }

    // ---- the stored form ----------------------------------------------------------------------

    @Test
    fun formsButtonsAndMenusAreStored() {
        val form = mapOf(
            "title" to "Log weight", "button" to "Save",
            "fields" to listOf(
                mapOf("name" to "kg", "kind" to "number", "value" to 78.4, "min" to 20, "max" to 300, "decimals" to 1, "unit" to "kg"),
                mapOf("name" to "on", "kind" to "date", "value" to "today", "max" to "today"),
                mapOf("name" to "note", "kind" to "text", "optional" to true, "notIn" to listOf("x")),
                mapOf("name" to "how", "kind" to "choice", "choices" to listOf("scale", mapOf("value" to "guess", "icon" to "?"))),
                mapOf("name" to "fast", "kind" to "switch"),
                mapOf("name" to "app", "kind" to "app", "optional" to true),
            ),
        )
        val spec = parse(
            mapOf(
                "button" to mapOf("icon" to "add", "tap" to mapOf("args" to "log", "label" to "Log weight", "form" to form)),
                "menu" to listOf(mapOf("label" to "Clear", "args" to "clear", "danger" to true, "form" to mapOf("title" to "Sure?"))),
                "items" to listOf(mapOf("title" to "78", "tap" to mapOf("args" to "edit 1", "form" to form), "menu" to listOf(mapOf("label" to "Remove", "args" to "rm 1")))),
            ),
            WidgetKind.LIST,
        )
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
        val read = spec as WidgetSpec.Rows
        assertEquals(read.base.button!!.tap.form, WidgetJson.readForm(WidgetJson.formMap(read.base.button!!.tap.form!!)))
    }

    @Test
    fun aStoredFormThatIsntOneReadsAsNone() {
        assertNull(WidgetJson.readForm("not a form"))
        assertNull(WidgetJson.readForm(mapOf("fields" to listOf(mapOf("name" to "x")))))
        assertNull(WidgetJson.readForm(null))
    }

    // ---- a log line's button ------------------------------------------------------------------

    @Test
    fun aLineButtonsFormSaysWhereItIsWrong() {
        assertNull(WidgetParser.lineForm(null, "button 1: ") { it })
        assertEquals(
            WidgetForm(fields = listOf(FormField.Text("what"))),
            WidgetParser.lineForm(mapOf("fields" to listOf(mapOf("name" to "what", "kind" to "text"))), "button 1: ") { it },
        )
        val e = assertThrows(IllegalArgumentException::class.java) {
            WidgetParser.lineForm(mapOf("fields" to listOf(mapOf("kind" to "text"))), "button 2: ") { it }
        }
        assertTrue(e.message, e.message!!.startsWith("ctx.actions: button 2: form: item 1 of fields: name is needed"))
    }
}
