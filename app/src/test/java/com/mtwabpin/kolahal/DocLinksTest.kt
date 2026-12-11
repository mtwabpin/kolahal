// LAST_UPDATED: [2026-12-11 Fri 23:46]
// REVIEWED: no
package com.mtwabpin.kolahal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The developer guides in docs/ point into the code with links such as
 * `[[src:terminal/Navigation.kt::fun openScreen][…]]`: open the file, find the text. Each guide
 * that declares such a link word (`#+LINK: src file:../app/src/main/java/…`) is read, and every
 * link of that word must name a file that is there and, after `::`, text that the file holds. A
 * function renamed or moved fails here, not in a reader's editor.
 */
class DocLinksTest {
    private val docs: File by lazy { File(sourceFile("src").absoluteFile.parentFile.parentFile, "docs") }

    /** The link words a guide declares, and the folder each stands for. */
    private fun words(guide: File): Map<String, File> =
        guide.readLines().mapNotNull { Regex("""^#\+LINK: (\w+) file:(.+)$""").find(it.trim()) }
            .associate { it.groupValues[1] to File(guide.parentFile, it.groupValues[2]) }

    /** The guides with link words of their own. */
    private val guides: List<File> by lazy {
        docs.walkTopDown().filter { it.isFile && it.extension == "org" && words(it).isNotEmpty() }.toList()
    }

    /** Every link that uses one of [guide]'s words: the file it names, and the text after `::`, if any. */
    private fun links(guide: File): List<Triple<Int, File, String?>> {
        val words = words(guide)
        val link = Regex("""\[\[(\w+):([^\]:]+)(?:::([^\]]+))?]""")
        return guide.readLines().withIndex().flatMap { (i, line) ->
            link.findAll(line).mapNotNull { m ->
                val base = words[m.groupValues[1]] ?: return@mapNotNull null
                Triple(i + 1, File(base, m.groupValues[2]), m.groups[3]?.value)
            }.toList()
        }
    }

    @Test
    fun theGuidesAreRead() {
        assertTrue(guides.any { it.name == "codebase-guide.org" })
        assertTrue(guides.sumOf { links(it).size } > 200)
    }

    @Test
    fun everySourceLinkFindsItsFileAndText() {
        val broken = guides.flatMap { guide ->
            links(guide).mapNotNull { (line, file, text) ->
                when {
                    !file.exists() -> "${guide.name}:$line: no file ${file.name}"
                    text != null && file.isFile && text !in file.readText() -> "${guide.name}:$line: ${file.name} has no \"$text\""
                    else -> null
                }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }
}
