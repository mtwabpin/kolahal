// LAST_UPDATED: [2026-12-25 Fri 00:27]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.WidgetField
import com.mtwabpin.kolahal.widgets.WidgetFields
import com.mtwabpin.kolahal.widgets.WidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What plugins were promised: every name of the plugin API that a released Kolahal had, in
 * src/test/resources/api/promises.txt with the first version that had it. People's plugins use these names, and the app
 * can't see which: a rename here would stop a plugin on a phone with no test failing.
 * - A name that is gone fails [nothingIsGone]. Bring it back, or let the old name go on working beside the new one.
 * - A name that isn't listed fails [everyNameIsListed], which says the line to add.
 */
class ApiPromisesTest {
    /** One name, such as `http.request`, and the names under it: its options and fields, or a widget kind's. */
    private data class Entry(val section: String, val name: String, val fields: List<String>)

    private val lines = sourceFile("src/test/resources/api/promises.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }

    /** The file's entries, each with its version. */
    private fun listed(): List<Pair<String, Entry>> {
        var section = ""
        return lines.mapNotNull { line ->
            if (line.startsWith("[")) {
                section = line.trim('[', ']')
                return@mapNotNull null
            }
            val (version, rest) = line.split(" ", limit = 2)
            version to Entry(section, rest.substringBefore(": "), rest.substringAfter(": ", "").split(", ").filter { it.isNotEmpty() })
        }
    }

    /** The names of [fields] and of the tables they hold, with their path: `items`, `items.title`. */
    private fun paths(fields: List<WidgetField>, path: String = ""): List<String> =
        fields.flatMap { listOf(path + it.name) + paths(it.inner, "$path${it.name}.") }

    /** The names a function's fields have in the reference, without arguments. What isn't a name (`"every"`, `return false`) is left out. */
    private fun names(fields: List<ApiDoc.Field>): List<String> =
        fields.flatMap { it.name.substringBefore('(').split(", ") }.filter { NAME.matches(it) && it != "true" && it != "false" }

    /** What the app has now. */
    private fun present(): List<Entry> {
        val functions = ApiDocs.all.groupBy { it.name }.map { (name, docs) ->
            val only = docs.flatMap { it.langs }.toSet().singleOrNull()
            val mark = when (only) {
                ScriptLang.LUA -> " (lua)"
                ScriptLang.JS -> " (js)"
                else -> ""
            }
            Entry("functions", name + mark, docs.flatMap { names(it.fields) }.distinct())
        }
        val widgets = WidgetKind.forScripts.map { Entry("widgets", it.id, paths(WidgetFields.ownOf(it))) }
        val every = listOf(
            "card" to WidgetFields.COMMON, "menu" to WidgetFields.MENU, "button" to WidgetFields.CARD_BUTTON, "form" to WidgetFields.FORM,
        ).map { (name, fields) -> Entry("on every widget", name, paths(fields)) }
        return functions +
            ApiDocs.directives.map { Entry("@ lines", it.name, emptyList()) } +
            ScriptMeta.USES.map { Entry("@uses", it, emptyList()) } +
            ScriptMeta.EVENTS.map { Entry("@on", it, emptyList()) } +
            widgets + every
    }

    /** Each name of [entries] by itself: `functions http.request`, `functions http.request: url`. */
    private fun each(entries: List<Entry>): Set<String> =
        entries.flatMap { e -> listOf("${e.section} ${e.name}") + e.fields.map { "${e.section} ${e.name}: $it" } }.toSet()

    @Test
    fun nothingIsGone() {
        val gone = each(listed().map { it.second }) - each(present())
        assertEquals("a plugin may use these, and they are gone", emptyList<String>(), gone.toList())
    }

    @Test
    fun everyNameIsListed() {
        val listed = each(listed().map { it.second })
        val new = present().filter { !listed.containsAll(each(listOf(it))) }.map { e ->
            "[${e.section}] <version> ${e.name}" + if (e.fields.isEmpty()) "" else ": ${e.fields.joinToString()}"
        }
        assertEquals("not in src/test/resources/api/promises.txt: add these, with the version they come in", emptyList<String>(), new)
    }

    /** Each line has a version, and no name is listed twice. */
    @Test
    fun theListIsWellFormed() {
        val listed = listed()
        assertTrue("only ${listed.size} lines read", listed.size > 200)
        assertEquals(emptyList<String>(), listed.filter { (version, _) -> !Regex("""\d+\.\d+\.\d+""").matches(version) }.map { it.second.name })
        val names = listed.map { "${it.second.section} ${it.second.name}" }
        assertEquals("listed twice", emptySet<String>(), names.groupBy { it }.filter { it.value.size > 1 }.keys)
    }

    private companion object {
        val NAME = Regex("""[A-Za-z_][\w.]*""")
    }
}
