// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tables of the website's API page are written by hand. They have to list the fields that [WidgetFields] declares, or a field
 * works and nobody can read about it, or the page tells of one that is refused.
 */
class SiteWidgetFieldsTest {
    private val page = sourceFile("../site/src/content/docs/scripting/api.mdx").readText()

    /** What the page says of [kind]: from its name to the next kind's, or to the next section. */
    private fun part(kind: WidgetKind): String =
        if (kind == WidgetKind.WEB) page.substringAfter("\n### A web card on a page\n", "").substringBefore("\n### ")
        else if (kind == WidgetKind.CONTENTS) page.substringAfter("\n### A table of contents on a page\n", "").substringBefore("\n### ")
        else page.substringAfter("\n### Kinds and their fields\n").substringAfter("\n**`${kind.id}`**", "").substringBefore("\n### ").substringBefore("\n**`")

    /** The first column of the first table of fields in [text]. A cell may name two: "`min`, `max`". */
    private fun rows(text: String): List<String> = text.substringAfter("\n| Field | Value | What it is |\n", "").lines().drop(1)
        .takeWhile { it.startsWith("| ") }.flatMap { row -> NAME.findAll(row.split('|')[1]).map { it.groupValues[1] } }

    @Test
    fun eachKindsTableHasItsFields() {
        for (kind in WidgetKind.forScripts) {
            val declared = WidgetFields.namesOf(WidgetFields.ownOf(kind))
            // A field that every kind takes may have a row of its own here too, as a score's badge has.
            val every = WidgetFields.namesOf(WidgetFields.commonOf(kind)) - declared.toSet()
            assertEquals("${kind.id}: the first table of its part in api.mdx", declared.sorted(), (rows(part(kind)) - every.toSet()).sorted())
        }
    }

    /** A row's fields, or a side's, have a table of their own, or stand in the words of the field that holds them. */
    @Test
    fun theFieldsInsideAreNamed() {
        for (kind in WidgetKind.forScripts) {
            val named = NAME.findAll(part(kind)).map { it.groupValues[1] }.toSet()
            for (field in WidgetFields.ownOf(kind).filter { it.name !in TAPS }) {
                val inside = field.inner + WidgetFields.innerOf(field.inner.filter { it.name !in TAPS })
                val missing = WidgetFields.namesOf(inside).filter { it !in named }
                assertTrue("${kind.id}: ${field.name}: not in its part of api.mdx: $missing", missing.isEmpty())
            }
        }
    }

    private companion object {
        /** Tables that are the same in every kind: the page's part Taps has their fields. */
        val TAPS = setOf("tap", "menu", "button")

        /** A name in code: `value`, and those in a table in words: `{ value, label }`. */
        val NAME = Regex("""(?<=[`{ ])(\w+)(?=[`,} ])""")
    }
}
