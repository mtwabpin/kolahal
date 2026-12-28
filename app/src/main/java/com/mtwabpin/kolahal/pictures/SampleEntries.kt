// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.widgets.WidgetSize

/**
 * A plugin's `pictures/sample.json`: what it is given before its pictures are made on a computer ([SampleRun]), so they show
 * a full page and not an empty one. Every key is optional:
 *
 *     {"options": {"goal": "8"}, "store": {"key": "text"}, "db": ["INSERT …"],
 *      "forms": [{"args": "new", "form": {"name": "Goa"}}], "commands": ["add Floss"], "pages": ["", "stats"],
 *      "command": "today", "widgets": ["4x2", "2x2"]}
 *
 * - [options] are set first, then the plugin runs once as typed, which makes its tables. Then come [store] (the values of
 *   `store.set`), [db] (the statements of `db.exec`), [forms] (each a run as a saved form starts it) and [commands]
 *   (typed one after another, each the words after its name).
 * - [pages]: the words each page is opened with; `""` is a tap on its widget, or its `@page` line.
 * - [command]: the typed lines whose output is pictured. Null: the last of [commands] that printed something.
 * - [widgets]: the sizes its widget is pictured at. Null: that of its `@widget` line, then 2x2 or 4x2.
 *
 * Pure. The guide for authors (scripting/pictures.mdx) has the same table of keys.
 */
internal class SampleEntries(
    val options: Map<String, String> = emptyMap(),
    val store: Map<String, String> = emptyMap(),
    val db: List<String> = emptyList(),
    val forms: List<Form> = emptyList(),
    val commands: List<String> = emptyList(),
    val pages: List<String>? = null,
    val command: List<String>? = null,
    val widgets: List<WidgetSize>? = null,
) {
    /** A saved form: the words of the tap that opened it, and what was filled in, by field name. */
    class Form(val args: String, val values: Map<String, Any?>)

    companion object {
        /** Where it is in a plugin's folder. */
        const val FILE = "${PluginPictures.FOLDER}/sample.json"

        /** How many entries of one key are read, so that a run ends. */
        const val MOST = 500

        private val KEYS = listOf("options", "store", "db", "forms", "commands", "pages", "command", "widgets")
        private val FORM_KEYS = setOf("args", "form")

        /** Reads [text]. Throws an [IllegalArgumentException] with a sentence for the author when it isn't as the table says. */
        fun parse(text: String): SampleEntries {
            val raw = runCatching { Json.decode(text) }.getOrElse { bad("isn't valid JSON: ${it.message ?: "it can't be read"}") }
            // An empty object reads as an empty list too.
            val map = raw as? Map<*, *> ?: if (Json.listOrNull(raw)?.isEmpty() == true) emptyMap<Any, Any>() else bad("needs to be an object, {…}")
            (map.keys.map { it.toString() } - KEYS.toSet()).firstOrNull()?.let { bad("has no key '${it.takeWhole(40)}'. Use ${KEYS.joinToString()}") }
            return SampleEntries(
                options = words(map, "options"),
                store = words(map, "store"),
                db = texts(map, "db").orEmpty(),
                forms = list(map, "forms").orEmpty().mapIndexed { i, one -> form(i + 1, one) },
                commands = texts(map, "commands").orEmpty(),
                pages = texts(map, "pages")?.also { atMost("pages", it.size, PluginPictures.Kind.PAGE.most) },
                command = lines(map["command"]),
                widgets = texts(map, "widgets")?.map { id ->
                    WidgetSize.named(id) ?: bad("has no widget size '${id.takeWhole(20)}'. Use ${WidgetSize.entries.joinToString { it.id }}")
                }?.distinct()?.also { atMost("widgets", it.size, 2) },
            )
        }

        private fun bad(what: String): Nothing = throw IllegalArgumentException("sample.json $what")

        private fun atMost(key: String, count: Int, most: Int) {
            if (count > most) bad("has $count $key, and $most is the most")
        }

        /** A value as text: a number is written as in the JSON's own words. */
        private fun word(v: Any?): String = v as? String ?: Json.stringify(v)

        private fun words(map: Map<*, *>, key: String): Map<String, String> {
            val value = map[key] ?: return emptyMap()
            if (Json.listOrNull(value)?.isEmpty() == true) return emptyMap()
            val entries = value as? Map<*, *> ?: bad("needs $key as an object, {\"name\": \"value\"}")
            atMost(key, entries.size, MOST)
            return entries.entries.associate { it.key.toString() to word(it.value) }
        }

        private fun list(map: Map<*, *>, key: String): List<Any?>? {
            val value = map[key] ?: return null
            return (Json.listOrNull(value) ?: bad("needs $key as a list, […]")).also { atMost(key, it.size, MOST) }
        }

        private fun texts(map: Map<*, *>, key: String): List<String>? =
            list(map, key)?.map { it as? String ?: bad("needs only text in $key") }

        /** `command`: one typed line, or a list of up to 2. */
        private fun lines(value: Any?): List<String>? {
            if (value == null) return null
            val lines = if (value is String) listOf(value) else Json.listOrNull(value)?.map { it as? String ?: bad("needs only text in command") }
                ?: bad("needs command as a text, or a list of up to 2")
            atMost("command lines", lines.size, PluginPictures.Kind.COMMAND.most)
            return lines
        }

        private fun form(number: Int, raw: Any?): Form {
            val form = raw as? Map<*, *>
            val args = form?.get("args") ?: ""
            val given = form?.get("form")
            val values = given as? Map<*, *> ?: emptyMap<Any, Any>().takeIf { given != null && Json.listOrNull(given)?.isEmpty() == true }
            val unknown = form?.keys.orEmpty().map { it.toString() } - FORM_KEYS
            if (args !is String || values == null || unknown.isNotEmpty())
                bad("needs form $number as {\"args\": \"words\", \"form\": {\"field\": value}}")
            return Form(args, values.entries.associate { it.key.toString() to it.value })
        }
    }
}
