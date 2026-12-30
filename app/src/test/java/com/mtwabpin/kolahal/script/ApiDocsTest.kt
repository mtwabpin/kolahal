// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.WidgetField
import com.mtwabpin.kolahal.widgets.WidgetFields
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeps [ApiDocs] in sync with the functions the engines actually bind (parsed from their sources). */
class ApiDocsTest {
    /** The editor's reference lists every `@` line the editor accepts. */
    @Test
    fun everyDirectiveIsListed() {
        assertEquals(ScriptCheck.DIRECTIVES, ApiDocs.directives.map { it.name }.toSet())
    }


    private fun source(name: String): List<String> =
        sourceFile("src/main/java/com/mtwabpin/kolahal/script/$name").readLines()

    private fun luaBindings(): Set<String> {
        val out = mutableSetOf<String>()
        var table: String? = null
        var awaitingName = false
        val member = Regex("\"(\\w+)\" to \\{ l: Lua")
        for (line in source("LuaEngine.kt")) {
            Regex("lua\\.global\\(\"(\\w+)\"\\)").find(line)?.let { out += it.groupValues[1] }
            if (awaitingName) {
                Regex("^\\s*\"(\\w+)\",").find(line)?.let { table = it.groupValues[1] }
                awaitingName = false
            }
            if ("lua.table(" in line) {
                val same = Regex("lua\\.table\\(\"(\\w+)\"").find(line)
                if (same != null) table = same.groupValues[1] else awaitingName = true
            }
            member.findAll(line).forEach { out += "$table.${it.groupValues[1]}" }
        }
        // Names that start with __ are the preludes' own, not the API.
        return out.filterNot { it.startsWith("__") }.toSet()
    }

    private fun jsBindings(): Set<String> {
        val out = mutableSetOf<String>()
        var ns: String? = null
        for (line in source("JsEngine.kt")) {
            Regex("js\\.define\\(\"(\\w+)\"\\)").find(line)?.let { ns = it.groupValues[1] }
            Regex("js\\.(?:asyncFunction|function)\\(\"(\\w+)\"\\)").findAll(line)
                .forEach { out += it.groupValues[1] }
            Regex("(?<!js\\.)\\b(?:asyncFunction|function)\\(\"(\\w+)\"\\)").findAll(line)
                .forEach { out += "$ns.${it.groupValues[1]}" }
        }
        return out.filterNot { it.startsWith("__") }.toSet()
    }

    private fun documented(lang: ScriptLang, extra: Set<String> = emptySet()) =
        ApiDocs.all.filter { lang in it.langs && it.kind == ApiDoc.Kind.FUNCTION }.map { it.name }
            .toSet() - extra

    @Test
    fun luaApiIsDocumented() {
        val bound = luaBindings()
        assertTrue("parser found too few bindings: $bound", bound.size > 20)
        // print and require are defined by the Lua prelude, not a Kotlin binding.
        assertEquals(bound, documented(ScriptLang.LUA, setOf("print", "require")))
    }

    @Test
    fun jsApiIsDocumented() {
        val bound = jsBindings()
        assertTrue("parser found too few bindings: $bound", bound.size > 20)
        // require is defined by require.js, for a plugin with modules.
        assertEquals(bound, documented(ScriptLang.JS, setOf("require")))
    }

    @Test
    fun everyMemberHasItsNamespace() {
        for (lang in ScriptLang.entries) {
            for (d in ApiDocs.forLang(lang)) {
                val q = d.qualifier ?: continue
                assertTrue("$q missing as a namespace for $lang", ApiDocs.isNamespace(q, lang))
            }
        }
    }

    /**
     * guard.js wraps the functions of the namespaces it lists (`spaces`), so each takes a checked
     * copy of its arguments. A namespace that JsEngine defines and the list leaves out would not
     * be guarded. A name in the list that is not defined would stop every JavaScript run.
     */
    @Test
    fun everyJsNamespaceIsGuarded() {
        val lines = source("JsEngine.kt")
        val defined = lines.flatMap { line ->
            Regex("js\\.define\\(\"(\\w+)\"\\)").findAll(line).map { it.groupValues[1] }
        }
        val list =
            lines.single { "const spaces = [" in it }.substringAfter('[').substringBefore(']')
        val guarded = Regex("\"(\\w+)\"").findAll(list).map { it.groupValues[1] }.toList()
        assertTrue("parser found too few namespaces: $defined", defined.size > 10)
        assertEquals(defined.toSet(), guarded.toSet())
        assertEquals("a namespace is listed twice", guarded.size, guarded.toSet().size)
    }

    /**
     * guard.js is told apart from the bindings which functions wait (`install(o, k, …)`), as only those count towards the
     * calls that may wait at once and give a promise. One that waits and isn't told so could be started without a limit,
     * and one that doesn't would give a promise in place of its value.
     */
    @Test
    fun theGuardKnowsWhichJsFunctionsWait() {
        val lines = source("JsEngine.kt")
        val waiting = mutableSetOf<String>()
        var ns: String? = null
        for (line in lines) {
            Regex("js\\.define\\(\"(\\w+)\"\\)").find(line)?.let { ns = it.groupValues[1] }
            Regex("(js\\.)?asyncFunction\\(\"(\\w+)\"\\)").findAll(line)
                .forEach { waiting += if (it.groupValues[1].isEmpty()) "$ns.${it.groupValues[2]}" else it.groupValues[2] }
        }
        assertTrue("parser found too few functions that wait: $waiting", waiting.size > 5)
        // The condition says a namespace whose functions all wait, but for the one it names: ns === "http" && ks[i] !== "base64".
        val told = lines.single { "install(o, ks[i], " in it }.substringAfter("install(o, ks[i], ")
        val bound = jsBindings()
        val guarded = Regex("ns === \"(\\w+)\"(?: && ks\\[i] !== \"(\\w+)\")?").findAll(told).flatMap { m ->
            val (space, but) = m.destructured
            bound.filter { it.startsWith("$space.") && it != "$space.$but" }
        }.toSet() + lines.mapNotNull { Regex("install\\(g, \"(\\w+)\", true\\)").find(it)?.groupValues?.get(1) }
        assertEquals(waiting, guarded)
    }

    /** Your own lists are bound in both languages, with the same names. */
    @Test
    fun theListsAreBoundInBothLanguages() {
        val lists = setOf(
            "todos.list",
            "todos.setDone",
            "todos.add",
            "notes.list",
            "notes.add",
            "reminders.list",
            "reminders.add",
            "calendar.events",
            "feeds.unread"
        )
        assertEquals(lists, luaBindings().filter { it in lists }.toSet())
        assertEquals(lists, jsBindings().filter { it in lists }.toSet())
    }

    /**
     * A call that reads private data says which `@uses` line it needs, in the editor's reference.
     * The line has the name of the call's namespace, or `add` for one that adds, and the editor's check knows the call too.
     */
    @Test
    fun aListCallSaysWhichUsesLineItNeeds() {
        for (ns in listOf("todos", "notes", "reminders", "calendar", "feeds")) {
            assertTrue(ns, ns in ScriptMeta.USES)
            val calls = ApiDocs.all.filter { it.qualifier == ns }
            assertTrue("$ns has no calls", calls.isNotEmpty())
            for (call in calls) {
                val item = if (call.name.endsWith(".add")) PluginItems.USES else ns
                assertTrue("${call.name}: ${call.doc}", call.doc.endsWith("(needs @uses $item)"))
                assertTrue(
                    "the editor doesn't know ${call.name}",
                    ScriptCheck.NEEDS.getValue(item).containsMatchIn("${call.name}()")
                )
                assertEquals(setOf(ScriptLang.LUA, ScriptLang.JS), call.langs)
            }
        }
    }

    /** The names [fields] are listed by, without their path and arguments: `items.title` is title, `start(g)` is start. */
    private fun names(fields: List<ApiDoc.Field>): Set<String> = fields.flatMap { it.name.split(", ") }
        .map { it.substringBefore('(').substringAfterLast('.') }.toSet()

    /** The entries called [name], one for both languages or one each, all with the same fields. */
    private fun fieldsOf(name: String): List<ApiDoc.Field> {
        val lists = ApiDocs.all.filter { it.name == name }.map { it.fields }
        assertTrue("no $name", lists.isNotEmpty())
        assertEquals("$name differs between the languages", 1, lists.distinct().size)
        return lists.first()
    }

    private fun assertListed(name: String, options: Collection<String>) {
        assertTrue("no options read for $name", options.isNotEmpty())
        assertEquals("missing in $name", emptyList<String>(), options - names(fieldsOf(name)))
    }

    /** The words in quotes in the list called [name] in [file]: `val OPTIONS = listOf("id", "args")`. */
    private fun listIn(file: String, name: String): List<String> {
        val list = Regex("val $name\\b[^=]*= (?:listOf|setOf)\\(([^)]*)\\)").find(source(file).joinToString("\n"))
        assertTrue("no $name in $file", list != null)
        return Regex("\"(\\w+)\"").findAll(list!!.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    /** Every option an engine takes is in its entry's fields. Those with a list that isn't public are read from the source. */
    @Test
    fun everyOptionTheEnginesTakeIsAField() {
        assertListed("log", HostApi.ACTION_FIELDS)
        val ctx = Regex("val SCRIPT_CTX = setOf\\(([^)]*)\\)").find(source("HostApi.kt").joinToString("\n"))!!.groupValues[1]
        val keys = Regex("LogContext\\.(\\w+)").findAll(ctx).map { it.groupValues[1].lowercase() }.toList()
        assertListed("log", keys + "actions")
        assertListed("status", listIn("HostApi.kt", "STATUS_OPTIONS"))
        assertListed("schedule.at", listIn("PlannedRuns.kt", "OPTIONS"))
        assertListed("todos.add", PluginItems.TODO_OPTIONS)
        assertListed("notes.add", PluginItems.NOTE_OPTIONS)
        assertListed("reminders.add", PluginItems.REMINDER_OPTIONS)
        assertListed(
            "http.request",
            source("HostApi.kt").flatMap { line -> Regex("\\bopts\\[\"(\\w+)\"]").findAll(line).map { it.groupValues[1] } }.distinct()
                .filter { it !in listIn("HostApi.kt", "STATUS_OPTIONS") },
        )
        assertListed("page.show", PageParser.FIELDS + PageParser.BUTTON_FIELDS + PageParser.VIEW_FIELDS + PageParser.TURN_FIELDS + "size")
        assertListed("tty.screen", listOf("fps", "title") + ScreenSession.Spec.FUNCTIONS + ScreenDrawing.CALLS + listOf("cols", "rows"))
        val style = fieldsOf("tty.screen").single { it.name == "style" }.doc
        for (flag in ScreenFrame.FLAGS.keys + setOf("color", "bg")) assertTrue("$flag: $style", Regex("\\b$flag\\b").containsMatchIn(style))
    }

    /** What stands in braces in [signature]: the options a call takes and the fields it gives. */
    private fun inBraces(signature: String): List<String> {
        var depth = 0
        val inside = StringBuilder()
        for (c in signature) {
            if (c == '}') depth--
            inside.append(if (depth > 0 || c == '{') c else ' ')
            if (c == '{') depth++
        }
        return Regex("\\w+").findAll(inside).map { it.value }.toList()
    }

    /** Every name in a signature's braces is explained in the entry's fields. */
    @Test
    fun everyNameInASignatureIsAField() {
        // These two give what rss.fetch gives, and say so.
        val like = mapOf("rss.fresh" to "rss.fetch", "rss.parse" to "rss.fetch")
        val missing = mutableListOf<String>()
        for (entry in ApiDocs.all) {
            like[entry.name]?.let { assertTrue(entry.doc, it in entry.doc) }
            val fields = like[entry.name]?.let(::fieldsOf) ?: entry.fields
            val all = fields.joinToString("\n") { "${it.name}: ${it.doc}" }
            for (name in inBraces(entry.signature)) {
                if (!Regex("\\b$name\\b").containsMatchIn(all)) missing += "${entry.name}: $name"
            }
        }
        assertEquals(emptyList<String>(), missing.distinct())
    }

    /** An entry's text is one to three sentences: what doesn't fit is a field. Each field has a text, and none is longer. */
    @Test
    fun noTextIsAWallOfWords() {
        val texts = ApiDocs.all.map { it.name to it.doc } + ApiDocs.directives.map { "@${it.name}" to it.doc }
        val lists = ApiDocs.all.map { it.name to it.fields } + ApiDocs.directives.map { "@${it.name}" to it.fields } +
                WidgetKind.forScripts.map { it.id to ApiDocs.widgetFields(it) + ApiDocs.everyKindFields(it) }
        val every = texts + lists.flatMap { (name, fields) -> fields.map { "$name ${it.name}" to it.doc } }
        assertEquals(emptyList<String>(), every.filter { it.second.isBlank() }.map { it.first })
        assertEquals(emptyList<String>(), every.filter { it.second.length > 240 }.map { "${it.first}: ${it.second.length}" }.distinct())
        assertEquals(emptyList<String>(), every.filter { '—' in it.second || Regex("\\bscripts?\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.second) }.map { it.first }.distinct())
        // A field is listed once.
        assertEquals(emptyList<String>(), lists.filter { (_, fields) -> fields.map { it.name }.let { it != it.distinct() } }.map { it.first }.distinct() - WidgetKind.forScripts.map { it.id }.toSet())
    }

    /** The fields of [fields] and of the tables they hold, at every level. */
    private fun withInner(fields: List<WidgetField>): List<WidgetField> = fields + WidgetFields.innerOf(fields)

    /**
     * A widget's page lists every field its kind's parser reads ([WidgetParser.fieldsOf]), then the
     * common ones the kind takes, and names every word that a field takes ([WidgetField.choices]).
     */
    @Test
    fun aWidgetsPageListsEveryFieldOfItsKind() {
        fun lastNames(fields: List<ApiDoc.Field>) = fields.map { it.name.substringAfterLast('.') }.sorted()
        for (kind in WidgetKind.forScripts) {
            val own = ApiDocs.widgetFields(kind)
            val every = ApiDocs.everyKindFields(kind)
            assertEquals(kind.id, WidgetParser.fieldsOf(kind).sorted(), lastNames(own))
            assertEquals(kind.id, withInner(WidgetFields.commonOf(kind)).map { it.name }.sorted(), lastNames(every))
            for ((declared, listed) in listOf(WidgetFields.ownOf(kind) to own, WidgetFields.commonOf(kind) to every)) {
                for (field in withInner(declared)) for (word in field.choices) assertTrue(
                    "${kind.id}: ${field.name} $word",
                    listed.any { it.name.substringAfterLast('.') == field.name && Regex("\\b$word\\b").containsMatchIn(it.doc) }
                )
            }
        }
    }

    /** `widget.show` lists the fields every kind takes, a tap's too, and sends the reader to the kinds' pages for theirs. */
    @Test
    fun widgetShowListsTheCommonFields() {
        val show = ApiDocs.find("widget.show", ScriptLang.LUA)!!
        assertEquals(show.doc, ApiDocs.find("widget.show", ScriptLang.JS)!!.doc)
        assertTrue(show.doc, "on its page in the Widgets tab" in show.doc)
        val expected = WidgetParser.COMMON_FIELDS.flatMap { name ->
            listOf(name) + if (name == "tap") WidgetParser.TAP_FIELDS.map { "tap.$it" } else emptyList()
        }
        assertEquals(expected, fieldsOf("widget.show").map { it.name })
    }

    /** A unit other than seconds: milliseconds, or minutes that aren't a plain length such as "15 minutes". */
    private val otherUnit = Regex("""\bmillis\w*|(?<![A-Za-z])ms\b|(?<!\d )\bminutes\b""", RegexOption.IGNORE_CASE)

    /** What the skill may say all the same: a limit, the errors about milliseconds, the `@every` line's own number, and an example's option. */
    private val saysAnotherUnit = listOf(
        "a frame over 50 ms", "must be a time in seconds, not in milliseconds", "Milliseconds are an error",
        "a number of minutes, or `off`", "@option minutes 95", "options.minutes",
    )

    /**
     * The API has one unit for time: a moment is in seconds since 1970, a length in seconds. No text of
     * the reference or of skill.md gives another. The shaders' pieces are left out: a shader's values,
     * such as `screen`, are no part of the plugin API.
     */
    @Test
    fun everyTimeIsInSeconds() {
        val reference = ApiDocs.all.flatMap { d -> listOf(d.signature, d.doc) + d.fields.flatMap { listOf(it.name, it.doc) } } +
            WidgetKind.forScripts.flatMap { ApiDocs.widgetFields(it) + ApiDocs.everyKindFields(it) }.flatMap { listOf(it.name, it.doc) }
        assertEquals(emptyList<String>(), reference.filter { otherUnit.containsMatchIn(it) }.distinct())

        val skill = sourceFile("src/main/assets/skill").listFiles()!!.filter { it.extension == "md" && "shaders" !in it.name }
            .associate { it.name to it.readText() }
        assertTrue(skill.keys.toString(), skill.keys.containsAll(listOf("scripts.md", "screens.md", "widgets.md", "examples-widgets.md")))
        val wrong = skill.flatMap { (name, text) ->
            saysAnotherUnit.fold(text) { left, allowed -> left.replace(allowed, "") }.lines()
                .filter { otherUnit.containsMatchIn(it) }.map { "$name: $it" }
        }
        assertEquals(emptyList<String>(), wrong)
        assertEquals("allowed, but no longer there", emptyList<String>(), saysAnotherUnit.filter { s -> skill.values.none { s in it } })
        // The guide and the skill say the rule.
        assertTrue("Every time is in seconds since 1970" in skill.getValue("scripts.md"))
        assertTrue("Every moment is in seconds since 1970" in sourceFile("../site/src/content/docs/scripting/api.mdx").readText())
    }

    /** `allowed(what)` and `@uses` name every `@uses` item, and `@on` every event. */
    @Test
    fun everyAccessAndEventIsNamed() {
        assertTrue(names(fieldsOf("allowed")).containsAll(ScriptMeta.USES + listOf("internet", "header", "widget")))
        fun directive(name: String) = ApiDocs.directives.single { it.name == name }.fields.map { it.name }
        assertEquals(ScriptMeta.USES, directive("uses"))
        assertEquals(ScriptMeta.EVENTS, directive("on"))
    }
}
