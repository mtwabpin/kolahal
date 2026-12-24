// LAST_UPDATED: [2026-12-24 Thu 21:14]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The website describes the features in Lab with a tag on each heading, list item and table row about them:
 * `<Lab feature="quick-menu" />` (site/src/lib/lab-tag.mjs). Its name is the feature's in [Lab.Feature], in lower case with "-"
 * for "_". The Lab page (site/src/content/docs/reference/lab.md) has a line for each, which starts with the same tag.
 * So a feature can't come to Lab without a word on the website, and can't leave it and keep its tags.
 */
class SiteLabTest {
    /** The site's pages, from where the tests run: `app/` under Gradle, the repository's root in some IDEs. */
    private val docs: File = listOf(File("../site/$DOCS"), File("site/$DOCS")).firstOrNull { it.exists() }
        ?: error("site/$DOCS isn't here or one folder up")

    private val labPage = docs.resolve("reference/lab.md")

    /** Plugins with several files are leaving Lab, and are described without a tag. */
    private val inLab: Set<String> =
        Lab.Feature.entries.map { it.name }.filter { it != "PLUGIN_FILES" }.map { it.lowercase().replace('_', '-') }.toSet()

    /** The features tagged in each page, by the page's path. */
    private val tags: Map<File, List<String>> =
        docs.walkTopDown().filter { it.extension == "md" || it.extension == "mdx" }
            .associateWith { page -> TAG.findAll(page.readText()).map { it.groupValues[1] }.toList() }
            .filterValues { it.isNotEmpty() }

    @Test
    fun everyFeatureInLabIsDescribedWithItsTag() {
        val missing = inLab - tags.filterKeys { it != labPage }.values.flatten().toSet()
        assertTrue(
            "In Lab, but no page of the website has a tag for: ${missing.sorted().joinToString()}.\n" +
                    "Describe the feature in the page where it belongs, and put <Lab feature=\"…\" /> on its heading, list items and table rows " +
                    "(site/README.md, Features in Lab)",
            missing.isEmpty(),
        )
    }

    @Test
    fun everyTagIsOfAFeatureInLab() {
        val old = tags.flatMap { (page, names) -> (names.toSet() - inLab).map { "$it in ${page.relativeTo(docs)}" } }
        assertTrue(
            "The website has a Lab tag for a feature that isn't in Lab:\n${old.sorted().joinToString("\n")}\n" +
                    "If the feature is public now, delete its tags and its line in reference/lab.md, and keep the text. " +
                    "If its name changed in Lab.kt, change the tags",
            old.isEmpty(),
        )
    }

    @Test
    fun theLabPageHasALineForEachFeature() {
        val lines = labPage.readLines().mapNotNull { LINE.find(it)?.groupValues?.get(1) }
        assertEquals(
            "site/$DOCS/reference/lab.md lists each feature in Lab once, as a line that starts with - <Lab feature=\"…\" />",
            inLab.sorted(), lines.sorted(),
        )
    }

    private companion object {
        const val DOCS = "src/content/docs"
        val TAG = Regex("<Lab\\s+feature=\"([^\"]*)\"\\s*/>")
        val LINE = Regex("^- <Lab feature=\"([^\"]*)\" />")
    }
}
