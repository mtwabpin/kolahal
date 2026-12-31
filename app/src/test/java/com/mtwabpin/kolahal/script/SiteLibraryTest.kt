// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The website's page on Kolahal's plugins (library.mdx) is written by hand. Its tables have to say the same as the plugins' own
 * header lines: which have a widget, which have a page, and the Kolahal version each needs. The plugins are the copies in
 * src/shared/scripts, as in [LibraryFilesTest].
 */
class SiteLibraryTest {
    private val page = sourceFile("../site/src/content/docs/scripting/library.mdx").readText()

    /** The code of each plugin the page's first table names, by its name. */
    private val plugins: Map<String, String> = rows(part("\n| Plugin | Lang |", "\n## Widgets\n")).associateWith { name ->
        val files = listOf("lua", "js").map { File(sourceFile("src/shared/scripts"), "$name.$it") }
        (files.firstOrNull { it.exists() } ?: error("$name: no such plugin in src/shared/scripts")).readText()
    }

    private fun part(from: String, to: String): String {
        assertTrue("library.mdx has no part $from", from in page)
        return page.substringAfter(from).substringBefore(to)
    }

    /** The plugins that the rows of a table in [text] start with. */
    private fun rows(text: String): List<String> = ROW.findAll(text).map { it.groupValues[1] }.toList()

    @Test
    fun theWidgetsTableHasEveryPluginWithAWidget() {
        assertEquals(
            "library.mdx, the table under Widgets",
            plugins.filterValues { ScriptMeta.widget(it) != null }.keys.sorted(), rows(part("\n## Widgets\n", "\n## Pages\n")).sorted(),
        )
    }

    @Test
    fun thePagesTableHasEveryPluginWithAPage() {
        assertEquals(
            "library.mdx, the table under Pages",
            plugins.filterValues { ScriptMeta.page(it) != null }.keys.sorted(), rows(part("\n## Pages\n", "\n## hn\n")).sorted(),
        )
    }

    /** "It works in Kolahal 1.12.0 and later" is what the plugin's own line `@requires` says. */
    @Test
    fun theVersionsAreThoseThePluginsNeed() {
        val said = plugins.keys.flatMap { name ->
            val about = page.substringAfter("\n## $name\n", "").substringBefore("\n## ")
            WORKS_IN.findAll(about).map { name to it.groupValues[1] }
        }
        assertTrue("library.mdx says of no plugin which Kolahal it works in", said.isNotEmpty())
        for ((name, version) in said) assertEquals("library.mdx, $name", ScriptMeta.requires(plugins.getValue(name)), version)
    }

    private companion object {
        /** A row of a table of plugins: "| [weather](#weather) | …". */
        val ROW = Regex("""^\| \[([\w-]+)]\(#""", RegexOption.MULTILINE)
        val WORKS_IN = Regex("""works in\s+Kolahal ([\d.]*\d) and later""")
    }
}
