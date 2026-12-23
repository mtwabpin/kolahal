// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.shader.SharedShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The starter sets in the sources' lists ([StarterSets]): which are kept, and what each has. */
class StarterSetsTest {
    private fun plugin(name: String, requires: String? = null) = ScriptCatalog.Entry(
        name, ScriptLang.LUA, "scripts/$name/$name.lua", title = name, desc = "", author = "", version = "1.0",
        tags = emptyList(), uses = emptyList(), on = emptyList(), command = true, every = null, at = emptyList(),
        requires = requires, sha256 = "a".repeat(64),
    )

    private fun shader(name: String, requires: String? = null, once: Boolean = false) = SharedShader(
        name, "shaders/$name/$name.agsl", title = name, desc = "", author = "", version = "1.0", license = "MIT",
        tags = emptyList(), animated = false, requires = requires, sha256 = "b".repeat(64), once = once,
    )

    private val plugins = listOf(plugin("sun"), plugin("moon"), plugin("mood"), plugin("later", requires = "1.17.0"), plugin("template-page"))
    private val shaders = listOf(shader("pond"), shader("pulse", once = true), shader("new-one", requires = "1.17.0"))

    /** The sets of an index.json's `sets`, written as [sets]. */
    private fun parsed(sets: String, kolahal: String = "1.16.0") =
        StarterSets.parse((Json.parse("""{"format":1,"sets":$sets}""") as Map<*, *>)["sets"], plugins, shaders, kolahal)

    private fun set(name: String = "calm", title: String = "A calm home", shader: String = "pond", plugins: List<String> = listOf("sun", "moon")) =
        """{"name":"$name","title":"$title","shader":"$shader","plugins":[${plugins.joinToString { "\"$it\"" }}]}"""

    @Test
    fun aSetIsReadWhole() {
        val s = parsed(
            """[{"name":"calm","title":"A calm home","desc":"A still pond","shader":"pond","plugins":["moon","sun"],
               "lines":["$ moon","First quarter"],"later":"ignored"}]""",
        ).single()
        assertEquals("calm", s.name)
        assertEquals("A calm home", s.title)
        assertEquals("A still pond", s.desc)
        assertEquals("pond", s.shader.name)
        assertEquals("in the set's order", listOf("moon", "sun"), s.plugins.map { it.name })
        assertEquals(listOf("$ moon", "First quarter"), s.lines)
        assertEquals("set ${ScriptCatalog.SOURCE}/calm", s.key)
    }

    /** Every list was one without sets before. */
    @Test
    fun aListWithoutSetsHasNone() {
        assertTrue(StarterSets.parse(null, plugins, shaders, "1.16.0").isEmpty())
        assertTrue(parsed("[]").isEmpty())
        assertTrue(parsed(""""calm"""").isEmpty())
        assertTrue(parsed("""["calm",null,3]""").isEmpty())
    }

    /** The description and the picture's lines may be missing; the name, the title, the shader and the plugins may not. */
    @Test
    fun whatASetNeeds() {
        val s = parsed("[${set()}]").single()
        assertEquals("", s.desc)
        assertTrue(s.lines.isEmpty())
        assertTrue(parsed("[${set(name = "../calm")}]").isEmpty())
        assertTrue(parsed("[${set(title = " ")}]").isEmpty())
        assertTrue(parsed("[${set(plugins = emptyList())}]").isEmpty())
        assertTrue(parsed("""[{"name":"calm","title":"A calm home","plugins":["sun"]}]""").isEmpty())
    }

    /** One part that isn't there, or can't be used, leaves the whole set out, and the others stay. */
    @Test
    fun aSetWithAPartMissingIsLeftOut() {
        for (broken in listOf(
            set(shader = "gone"), set(shader = "pulse"), set(shader = "new-one"),
            set(plugins = listOf("sun", "gone")), set(plugins = listOf("sun", "later")), set(plugins = listOf("template-page")),
        )) assertEquals(broken, listOf("whole"), parsed("[$broken,${set(name = "whole")}]").map { it.name })
        assertEquals(
            "a newer Kolahal has both", listOf("later", "new-one"),
            parsed("[${set(shader = "new-one", plugins = listOf("later"))}]", kolahal = "1.17.0").single().let { listOf(it.plugins.single().name, it.shader.name) },
        )
    }

    @Test
    fun aNameIsThereOnce() {
        assertEquals(listOf("First"), parsed("[${set(title = "First")},${set(title = "Second")}]").map { it.title })
        assertEquals(listOf("sun", "moon"), parsed("[${set(plugins = listOf("sun", "moon", "sun"))}]").single().plugins.map { it.name })
    }

    /** A list comes from outside: it can't fill the page, nor make a link of its text. */
    @Test
    fun aListsTextAndSizeAreHeld() {
        assertEquals(StarterSets.MAX_SETS, parsed((1..20).joinToString(",", "[", "]") { set(name = "set$it") }).size)
        val lines = (1..20).joinToString { "\"${"x".repeat(200)}\"" }
        val s = parsed(
            """[{"name":"calm","title":"\udbfe\udf20Calm","shader":"pond","plugins":["sun"],"lines":[$lines]}]""",
        ).single()
        assertFalse(StyledText.has(s.title))
        assertEquals(StarterSets.MAX_LINES, s.lines.size)
        assertTrue(s.lines.all { it.length == StarterSets.MAX_LINE })
    }
}
