// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.ui.reference.ReferenceExamples
import com.mtwabpin.kolahal.ui.reference.ReferenceForms
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reference's example of each function, value and `@` line ([ApiExamples], [ApiDocs.Directive.example]). */
class ApiExamplesTest {
    /** The functions and values of [lang], which the reference shows an example under. */
    private fun entries(lang: ScriptLang): List<ApiDoc> = ApiDocs.forLang(lang)
        .filter { it.kind == ApiDoc.Kind.FUNCTION || it.kind == ApiDoc.Kind.VALUE }

    /** As the page finds it: a `fmt` sample's code, or the example here. */
    private fun example(name: String, lang: ScriptLang): String? =
        ReferenceExamples.fmtSample(name)?.code(lang) ?: ApiExamples.of(name, lang)

    private fun comment(lang: ScriptLang) = if (lang == ScriptLang.LUA) "--" else "//"

    @Test
    fun everyFunctionAndValueHasAnExampleThatNamesIt() {
        for (lang in ScriptLang.entries) for (d in entries(lang)) {
            val code = example(d.name, lang)
            assertNotNull("${d.name} has no example in $lang", code)
            assertTrue(
                "${d.name} isn't in its example in $lang",
                Regex("""(?<![.\w])${Regex.escape(d.name)}\b""")
                    .containsMatchIn(CodeText.codeOnly(code!!, lang)),
            )
        }
    }

    /** No example is left for a name the API doesn't have, and none hides behind a `fmt` sample. */
    @Test
    fun everyExampleIsForAnEntry() {
        val names = ScriptLang.entries.flatMap { entries(it) }.map { it.name }.toSet()
        assertEquals(emptySet<String>(), ApiExamples.names - names)
        assertEquals(
            emptyList<String>(),
            ApiExamples.names.filter { ReferenceExamples.fmtSample(it) != null })
    }

    /** The editor finds nothing wrong in an example: no missing `@uses` line, no name the API doesn't have. */
    @Test
    fun theEditorFindsNothingWrongInThem() {
        for (lang in ScriptLang.entries) {
            for (d in entries(lang)) {
                assertEquals(
                    "${d.name} in $lang",
                    emptyList<ScriptCheck.Issue>(),
                    ScriptCheck.check(example(d.name, lang).orEmpty(), lang)
                )
            }
            assertEquals(
                "the Forms tab's example in $lang",
                emptyList<ScriptCheck.Issue>(),
                ScriptCheck.check(ReferenceForms.example(lang), lang)
            )
        }
    }

    /** Short enough to read on a phone: a glance, not a program. */
    @Test
    fun theyAreShort() {
        for (lang in ScriptLang.entries) for (name in ApiExamples.names) {
            val lines = ApiExamples.of(name, lang)?.lines() ?: continue
            assertTrue("$name in $lang has ${lines.size} lines", lines.size in 2..18)
            lines.forEach { assertTrue("$name in $lang: $it", it.length <= 54) }
        }
    }

    /** Each `@` line's example is that line, and the editor accepts it in both languages. */
    @Test
    fun everyDirectivesExampleIsAccepted() {
        for (d in ApiDocs.directives) {
            assertEquals(d.name, d.example.removePrefix("@").substringBefore(' '))
            assertEquals("${d.name} shows its arguments", d.args.isEmpty(), ' ' !in d.example)
            for (lang in ScriptLang.entries) assertEquals(
                d.example,
                emptyList<ScriptCheck.Issue>(),
                ScriptCheck.check("${comment(lang)} ${d.example}", lang)
            )
        }
    }

    /** A plugin with every `@` line's example has what they say. */
    @Test
    fun theDirectivesAreReadBack() {
        for (lang in ScriptLang.entries) {
            val code = ApiDocs.directives.joinToString("\n") { "${comment(lang)} ${it.example}" }
            assertTrue(ScriptMeta.isCommand(code))
            assertEquals("The weather in one city", ScriptMeta.description(code))
            assertEquals("weather [<city>]", ScriptMeta.usage(code, "weather"))
            assertEquals(
                ScriptMeta.Widget(WidgetKind.LIST, WidgetSize.S4X2),
                ScriptMeta.widget(code)
            )
            assertEquals("list", ScriptMeta.page(code))
            assertEquals(setOf("charger", "unplug"), ScriptMeta.events(code).toSet())
            assertEquals(setOf("todos", "reminders"), ScriptMeta.uses(code).toSet())
            assertEquals(
                listOf(ScriptMeta.Option("city", "Tokyo", emptyList(), "The city to show")),
                ScriptMeta.options(code)
            )
            assertEquals(
                listOf(ScriptMeta.Secret("API_KEY", listOf("api.example.com"), "Your key")),
                ScriptMeta.secrets(code)
            )
            assertEquals(
                setOf("api.example.com", "*.example.org"),
                ScriptMeta.connects(code).hosts.toSet()
            )
            assertEquals("Example Weather", ScriptMeta.service(code).name)
            assertEquals("https://example.com/terms", ScriptMeta.terms(code))
            assertEquals(ScriptMeta.Content.DATA, ScriptMeta.service(code).content)
            assertEquals(listOf("battery", "steps"), ScriptMeta.gives(code))
            assertEquals(listOf("rings", "waves"), ScriptMeta.shaders(code))
            assertEquals(listOf("lesson.html", "lesson.css", "quiz.js"), ScriptMeta.web(code))
            assertEquals(listOf("forecast", "icons"), ScriptMeta.modules(code))
            assertEquals(listOf("words.json", "birds.jsonl"), ScriptMeta.data(code))
            assertEquals(2, ScriptMeta.setup(code))
            assertEquals(setOf("link", "image"), ScriptMeta.shares(code))
            assertEquals(30, ScriptMeta.every(code))
            assertEquals(listOf("07:30", "21:00"), ScriptMeta.at(code))
            assertTrue(ScriptMeta.notifies(code))
            assertEquals("Weather", ScriptMeta.title(code))
            assertEquals("sun", ScriptMeta.icon(code))
            assertEquals("Your name", ScriptMeta.author(code))
            assertEquals("1.0", ScriptMeta.version(code))
            assertEquals("1.12.0", ScriptMeta.requires(code))
        }
    }
}
