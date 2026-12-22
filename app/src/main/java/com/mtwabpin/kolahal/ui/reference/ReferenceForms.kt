// LAST_UPDATED: [2026-12-22 Tue 21:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import com.mtwabpin.kolahal.data.ScriptLang

/**
 * What the reference page's Forms tab lists ([ReferenceSearch.Tab.FORMS]): the fields of a form, of
 * an action, a card's button and menus, and each field kind with its settings and the value the
 * script gets, then a short example in each language. The site's Forms page has the whole of it.
 * No Compose here, so unit tests can check it.
 */
internal object ReferenceForms {
    /**
     * One line of the tab: its [group], its [name], how it is written in Lua ([lua]) and JavaScript
     * ([js]), and what it is ([doc]). A tap puts [code] in.
     */
    class Entry(val group: String, val name: String, val lua: String, val js: String, val doc: String) {
        fun code(lang: ScriptLang): String = if (lang == ScriptLang.LUA) lua else js
    }

    const val FORM = "Form"
    const val ACTION = "Action"
    const val CARD = "Card"
    const val FIELD = "Every field"
    const val KINDS = "Field kinds"
    const val RUN = "The run"

    /** The tab's groups, in order, each with its line. */
    val groups: List<Pair<String, String>> = listOf(
        ACTION to "An action that runs the plugin can carry a form: a tap opens a sheet, Save runs it",
        FORM to "The sheet's title, its button and its fields",
        CARD to "A button in the card's title row, and menus that a long-press shows",
        FIELD to "What every field has",
        KINDS to "Seven kinds, each with its settings and the value the plugin gets",
        RUN to "What the run that Save starts gets, and how it refuses the values",
    )

    val entries: List<Entry> = listOf(
        Entry(ACTION, "args", "args = \"add\"", "args: \"add\"",
            "Needed with a form. The plugin runs with these arguments on Save"),
        Entry(ACTION, "label", "label = \"Add a thing\"", "label: \"Add a thing\"",
            "Up to 24 characters. A menu entry's words, and the sheet's title when the form has none"),
        Entry(ACTION, "form", "form = { fields = {} }", "form: { fields: [] }",
            "The values to ask for before the run. Not on a link (url) or a switch"),
        Entry(ACTION, "danger", "danger = true", "danger: true",
            "The action removes something: its menu entry and its form's button are red"),

        Entry(FORM, "title", "title = \"Add a thing\"", "title: \"Add a thing\"",
            "Up to 40 characters. Without it: the action's label, else Save"),
        Entry(FORM, "button", "button = \"Add\"", "button: \"Add\"",
            "Up to 16 characters. Without it: Save"),
        Entry(FORM, "fields", "fields = {}", "fields: []",
            "None to 6. With none, the form is a confirmation. With one choice alone, a tap on a choice saves it"),

        Entry(CARD, "button", "button = { icon = \"add\", tap = { args = \"add\", label = \"Add a thing\", form = {} } }",
            "button: { icon: \"add\", tap: { args: \"add\", label: \"Add a thing\", form: {} } }",
            "An icon button at the end of a card's title row, such as a list's. Its tap needs a label"),
        Entry(CARD, "menu", "menu = { { label = \"Rename\", args = \"rename 1\", form = {} } }",
            "menu: [{ label: \"Rename\", args: \"rename 1\", form: {} }]",
            "Up to 6 actions on the card, a list row or an agenda event. A long-press shows them, Arrange widgets last"),

        Entry(FIELD, "name", "name = \"what\"", "name: \"what\"",
            "Needed. Letters, digits and _, up to 24. The value's name in event.values"),
        Entry(FIELD, "kind", "kind = \"text\"", "kind: \"text\"",
            "Needed. text, number, date, time, choice, switch or app"),
        Entry(FIELD, "label", "label = \"What\"", "label: \"What\"",
            "Up to 24 characters, over the field. Without it: the name"),
        Entry(FIELD, "value", "value = \"today\"", "value: \"today\"",
            "What the field starts with"),
        Entry(FIELD, "optional", "optional = true", "optional: true",
            "Fields are needed unless it says so. Its label ends with (optional). Empty and optional: absent from event.values"),
        Entry(FIELD, "default", "default = 30", "default: 30",
            "With optional, not on a switch: what event.values gets when the field is left empty. Its label shows it"),

        Entry(KINDS, "text",
            "{ name = \"what\", kind = \"text\", max = 80, hint = \"Watered the plants\", notIn = names }",
            "{ name: \"what\", kind: \"text\", max: 80, hint: \"Watered the plants\", notIn: names }",
            "One line. Gets the text, trimmed. max up to 200 (80), hint up to 60, notIn: texts it must not match, without capitals and extra spaces"),
        Entry(KINDS, "number",
            "{ name = \"weight\", kind = \"number\", min = 20, max = 300, decimals = 1, unit = \"kg\" }",
            "{ name: \"weight\", kind: \"number\", min: 20, max: 300, decimals: 1, unit: \"kg\" }",
            "Gets a number, a whole one when decimals is 0 (0 to 6). min, max, unit up to 8 characters"),
        Entry(KINDS, "date",
            "{ name = \"since\", kind = \"date\", value = \"today\", max = \"today\" }",
            "{ name: \"since\", kind: \"date\", value: \"today\", max: \"today\" }",
            "Today, Yesterday and Pick a day. Gets \"2026-12-05\". min, max: a day or \"today\""),
        Entry(KINDS, "time",
            "{ name = \"at\", kind = \"time\", value = \"07:30\" }",
            "{ name: \"at\", kind: \"time\", value: \"07:30\" }",
            "The time picker. Gets \"07:30\""),
        Entry(KINDS, "choice",
            "{ name = \"mood\", kind = \"choice\", choices = { { value = \"good\", label = \"Good\", icon = \"sun\" }, \"fine\" } }",
            "{ name: \"mood\", kind: \"choice\", choices: [{ value: \"good\", label: \"Good\", icon: \"sun\" }, \"fine\"] }",
            "Chips, 1 to 12 choices: words or { value, label, icon }. Gets the choice's value"),
        Entry(KINDS, "switch",
            "{ name = \"yearly\", kind = \"switch\", value = false }",
            "{ name: \"yearly\", kind: \"switch\", value: false }",
            "On or off. Gets true or false. Never empty"),
        Entry(KINDS, "app",
            "{ name = \"app\", kind = \"app\" }",
            "{ name: \"app\", kind: \"app\" }",
            "Pick an app from your apps. Gets its package name"),

        Entry(RUN, "event.values", "local v = event and event.values", "const v = event && event.values",
            "The values by field name, in the run that Save starts. event.name is \"action\", args the action's"),
        Entry(RUN, "form.error", "return form.error(\"The list is full\", \"what\")",
            "return form.error(\"The list is full\", \"what\");",
            "form.error(message, field?): the sheet stays open with the message under the field. Elsewhere: an error line in the log"),
    )

    /** A short example in [lang]: a card's + that adds a row, the run that Save starts, and the rows it keeps in store. */
    fun example(lang: ScriptLang): String = if (lang == ScriptLang.LUA) LUA else JS

    private val LUA = """
        -- @widget list
        local things = json.decode(store.get("things") or "[]")
        local v = event and event.values
        if v and args[1] == "add" then
          if #things >= 12 then return form.error("The list is full", "what") end
          things[#things + 1] = { what = v.what, since = v.since }
          store.set("things", json.encode(things))
        end
        local rows, names = {}, {}
        for i, t in ipairs(things) do
          rows[i] = { title = t.what, detail = "Since " .. t.since }
          names[i] = t.what
        end
        widget.show{
          kind = "list",
          items = rows,
          empty = "Nothing yet",
          button = { icon = "add", tap = {
            args = "add", label = "Add a thing",
            form = { button = "Add", fields = {
              { name = "what", kind = "text", label = "What", max = 80, notIn = names },
              { name = "since", kind = "date", label = "Last done", value = "today", max = "today" },
            } },
          } },
        }
    """.trimIndent()

    private val JS = """
        // @widget list
        const things = JSON.parse(store.get("things") ?? "[]");
        const v = event && event.values;
        if (v && args[0] === "add") {
          if (things.length >= 12) return form.error("The list is full", "what");
          things.push({ what: v.what, since: v.since });
          store.set("things", JSON.stringify(things));
        }
        const names = things.map((t) => t.what);
        widget.show({
          kind: "list",
          items: things.map((t) => ({ title: t.what, detail: "Since " + t.since })),
          empty: "Nothing yet",
          button: { icon: "add", tap: {
            args: "add", label: "Add a thing",
            form: { button: "Add", fields: [
              { name: "what", kind: "text", label: "What", max: 80, notIn: names },
              { name: "since", kind: "date", label: "Last done", value: "today", max: "today" },
            ] },
          } },
        });
    """.trimIndent()
}
