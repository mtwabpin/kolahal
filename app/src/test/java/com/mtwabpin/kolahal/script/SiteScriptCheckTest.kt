// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.widgets.FormChecks
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The website's Script check (site/src/content/docs/tools/script-check.mdx) says what the editor says, from:
 * - site/src/data/api-names.json, the API's names in each language, which it checks calls against as
 *   [ScriptCheck] does. When it is stale, this writes it as it should be to app/build/api-names.json: copy that
 *   over the site's file.
 * - site/src/lib/rules.mjs, kolahal-scripts' rules, copied by site/scripts/copy-rules.mjs. Its lists must be the
 *   app's. When they aren't, change tools/rules.mjs in kolahal-scripts (on the branch of this version), then
 *   copy it again.
 * - site/scripts/plugin-cases.json, plugins, some with modules, and what each is read to use. The app reads them here, and rules.mjs in
 *   site/scripts/check-rules.mjs, so that the page says what a run may do.
 */
class SiteScriptCheckTest {
    /** A file of the site, from where the tests run: `app/` under Gradle, the repository's root in some IDEs. */
    private fun site(path: String): File =
        listOf(File("../site/$path"), File("site/$path")).firstOrNull { it.exists() }
            ?: error("site/$path isn't here or one folder up")

    /** The names [ScriptCheck] checks calls against, in each language: every entry, and the namespaces. */
    private fun apiNames(): JSONObject = JSONObject().apply {
        for (lang in ScriptLang.entries) {
            val docs = ApiDocs.all.filter { lang in it.langs }
            put(
                lang.ext,
                JSONObject()
                    .put("namespaces", JSONArray(docs.filter { it.kind == ApiDoc.Kind.NAMESPACE }.map { it.name }.distinct().sorted()))
                    .put("names", JSONArray(docs.map { it.name }.distinct().sorted())),
            )
        }
    }

    /** Each list of [json] by `<lang>.<list>`, to compare whatever the order of the keys. */
    private fun lists(json: JSONObject): Map<String, List<String>> = buildMap {
        for (lang in json.keys()) {
            val inner = json.getJSONObject(lang)
            for (key in inner.keys()) {
                val array = inner.getJSONArray(key)
                put("$lang.$key", List(array.length()) { array.getString(it) })
            }
        }
    }

    @Test
    fun theSiteHasTheApisNames() {
        val want = apiNames()
        val have = JSONObject(site("src/data/api-names.json").readText())
        if (lists(want) != lists(have)) {
            File("build/api-names.json").apply { parentFile?.mkdirs() }.writeText(want.toString(2) + "\n")
        }
        assertEquals(
            "site/src/data/api-names.json is stale: copy app/build/api-names.json over it",
            lists(want), lists(have),
        )
    }

    private val rules by lazy { site("src/lib/rules.mjs").readText() }

    /** The quoted words of `export const <name> = [ … ];` in rules.mjs. */
    private fun list(name: String): List<String> {
        val m = Regex("""export const $name = \[(.*?)\];""", RegexOption.DOT_MATCHES_ALL).find(rules)
            ?: error("rules.mjs has no list $name")
        return Regex("""'([^']*)'""").findAll(m.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    /** The block of `export const <name> = { … };` in rules.mjs. */
    private fun block(name: String): String =
        Regex("""export const $name = \{(.*?)\n\};""", RegexOption.DOT_MATCHES_ALL).find(rules)?.groupValues?.get(1)
            ?: error("rules.mjs has no object $name")

    private fun number(name: String): Int =
        Regex("""export const $name = ([\d *]+);""").find(rules)?.groupValues?.get(1)
            ?.split('*')?.map { it.trim().toInt() }?.reduce(Int::times) ?: error("rules.mjs has no number $name")

    @Test
    fun theRulesHaveTheScriptsLists() {
        assertEquals("USES", ScriptMeta.USES, list("USES"))
        assertEquals("EVENTS", ScriptMeta.EVENTS, list("EVENTS"))
        assertEquals("DIRECTIVES", ScriptCheck.DIRECTIVES.toList(), list("DIRECTIVES"))
        assertEquals("SCREEN_REFUSES", ScriptCheck.SCREEN_REFUSES, list("SCREEN_REFUSES").toSet())
        val needs = Regex("""\['(\w+)', /(.*)/]""").findAll(
            Regex("""export const NEEDS = \[(.*?)\n];""", RegexOption.DOT_MATCHES_ALL).find(rules)!!.groupValues[1]
        ).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals("NEEDS", ScriptCheck.NEEDS.mapValues { it.value.pattern }, needs)
        assertEquals("NEEDS order", ScriptCheck.NEEDS.keys.toList(), needs.keys.toList())
    }

    @Test
    fun theRulesHaveTheAccessesWords() {
        fun words(name: String) = Regex("""(\w+): '([^']*)'""").findAll(block(name)).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val labels = (listOf(ScriptAccess.HEADER) + ScriptMeta.USES).associateWith(ScriptAccess::label)
        assertEquals("ACCESS_LABELS", labels, words("ACCESS_LABELS").toMap() - "notify")
        assertEquals("PRIVATE", ScriptAccess.PRIVATE.map { (item, reads) -> item to reads.what }, words("PRIVATE"))
    }

    /** What an option takes, as the cases write it (site/scripts/check-rules.mjs): `text`, `choice`, `number 0..20 kg 0`, `date today..`. */
    private fun takes(option: ScriptMeta.Option): String = when (val field = option.field) {
        is FormField.Number -> {
            fun text(limit: Double?) = limit?.let(FormChecks::numberText).orEmpty()
            "number ${text(field.min)}..${text(field.max)} ${field.unit.orEmpty()} ${field.decimals}"
        }

        is FormField.Date -> "date ${field.min.orEmpty()}..${field.max.orEmpty()}"
        is FormField.Time -> "time"
        is FormField.App -> "app"
        else -> if (option.choices.isEmpty()) "text" else "choice"
    }

    /** What each of the cases uses, the events that run it, what it asks for and what the editor and the access dialogs say of it. */
    @Test
    fun thePluginCasesAreReadAsTheSiteReadsThem() {
        val cases = JSONArray(site("scripts/plugin-cases.json").readText())
        fun JSONObject.words(name: String) = optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        assertTrue(cases.length() > 100)
        for (k in 0 until cases.length()) {
            val case = cases.getJSONObject(k)
            val code = case.getString("code")
            val about = "${case.getString("about")} (${case.getString("lang")})\n$code\n"
            val reads = case.words("reads")
            val uses = case.words("uses")
            val events = case.words("events")
            if (!case.has("modules")) assertEquals(about, reads, listOfNotNull(
                "status".takeIf { ScriptMeta.setsStatus(code) },
                "notify".takeIf { ScriptMeta.postsNotifications(code) },
            ))
            // One read of the code for both of them. A case's `modules` are the plugin's other code files, by name.
            val texts = case.optJSONObject("modules")
            val modules = texts?.let { t -> ScriptMeta.modules(code).filter(t::has).associateWith { t.getString(it) } }.orEmpty()
            val parsed = ScriptMeta.Parsed(code, modules.values)
            assertEquals(about, listOf("status", "notify").map { it in reads }, listOf(parsed.setsStatus, parsed.postsNotifications))
            assertEquals(about, events, parsed.events)
            // The app's switches end with the events, which the site lists by themselves.
            val (internet, others) = uses.partition { it == ScriptAccess.INTERNET }
            assertEquals(about, internet + listOfNotNull(ScriptAccess.HEADER.takeIf { "status" in reads }) + others + events,
                ScriptAccess.switchable(code, modules = modules))
            val lang = ScriptLang.entries.first { it.ext == case.getString("lang") }
            val issues = ScriptCheck.check(code, lang, if (texts == null) null else ScriptMeta.modules(code).associateWith { modules[it] })
            val said = issues.map { it.text }
            case.optJSONArray("options")?.let { a ->
                val options = List(a.length()) { i -> a.getJSONArray(i).let { o -> List(o.length()) { o.getString(it) } } }
                assertEquals(about, options, ScriptMeta.options(code).map { listOf(it.name, it.default, takes(it), it.desc) })
            }
            if (case.has("says")) assertEquals(about, case.words("says"), issues.map { "${it.file?.plus(":").orEmpty()}${it.line}: ${it.text}" })
            assertEquals(about, case.words("needs"), ScriptMeta.USES.filter { use -> said.any { it.endsWith("@uses $use` line") } })
            assertEquals(about, case.optString("warning").ifEmpty { null },
                ScriptAccess.warning(ScriptAccess.privateWithInternet(ScriptAccess.asksFor(code))))
        }
    }

    /**
     * The names no shared plugin may take: the built-in commands and their other names, the screens' too, but
     * `t`, a command only once it is turned on (a plugin may have the name until then). And the size of a
     * plugin's file that Get plugins downloads.
     */
    @Test
    fun theRulesHaveTheReservedNamesAndTheLargestFile() {
        assertEquals("RESERVED", TtyCommands.reserved(tty = true, turnedOn = emptySet()).sorted(), list("RESERVED").sorted())
        assertEquals("MAX_BYTES", ScriptCatalog.MAX_SCRIPT, number("MAX_BYTES").toLong())
    }

    @Test
    fun theRulesHaveTheWidgets() {
        assertEquals("WIDGET_KINDS", WidgetKind.forWidgets.map { it.id }, list("WIDGET_KINDS"))
        assertEquals("WIDGET_SIZES", WidgetSize.entries.map { it.id }, list("WIDGET_SIZES"))
        val sizeOf = Regex("""(\w+): '(\w+)'""").findAll(block("WIDGET_SIZE_OF")).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals("WIDGET_SIZE_OF", WidgetKind.forWidgets.associate { it.id to it.size.id }, sizeOf)
        val sizesOf = Regex("""(\w+): \[([^\]]*)]""").findAll(block("WIDGET_SIZES_OF")).associate { m ->
            m.groupValues[1] to Regex("""'([^']*)'""").findAll(m.groupValues[2]).map { it.groupValues[1] }.toList()
        }
        assertEquals("WIDGET_SIZES_OF", WidgetKind.forWidgets.associate { k -> k.id to k.sizes.map { it.id } }, sizesOf)
    }

    @Test
    fun theRulesHaveTheShadersLists() {
        assertEquals("SHADER_WORDS", ShaderCatalog.WORDS, list("SHADER_WORDS"))
        assertEquals("SHADER_COLORS", ShaderMeta.COLORS, list("SHADER_COLORS"))
        // The uniforms Kolahal sets, by how many numbers each holds: the theme's colors four each.
        val uniforms = Regex("""(\w+): (\d+)""").findAll(block("UNIFORMS")).associate { it.groupValues[1] to listOf(it.groupValues[2].toInt()) } +
                ShaderMeta.COLORS.associateWith { listOf(4) }
        assertEquals("UNIFORMS", ShaderMeta.KNOWN, uniforms)
        assertEquals("PARAMS_MAX", ShaderParam.MAX, number("PARAMS_MAX"))
        assertEquals("MAX_BYTES", ShaderMeta.MAX_BYTES, number("MAX_BYTES"))
    }
}
