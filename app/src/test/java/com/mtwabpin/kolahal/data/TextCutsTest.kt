// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Text that shows or is stored is cut with [takeWhole] ([takeSeen], [StyledText.take]), and not with `take`: that may leave half
 * an emoji at the end, which shows as a box. `take` on a list is fine.
 *
 * The test reads the source and can't tell a text from a list by its type. It goes by how the code is written: a cut inside a
 * sentence, one with words added after it, one of something named as text, a first line, or a limit named as a text's.
 * A cut that isn't of such text goes in [NOT_SHOWN], with why.
 */
class TextCutsTest {
    private val cuts = listOf(
        Regex("""\$\{[^{}"]*\.take\([^()]*\)\}"""),
        Regex("""\.take\((?:[^()]|\([^()]*\))*\) \+ (?:"|\(?if \([^)]*\) ")"""),
        Regex("""\b(?:text|title|label|summary|message|query|answer|detail|said|words)\??\.take\([A-Z0-9]"""),
        Regex("""isNotBlank\(\) \}\??(?:\.trim\(\)\??)?\??\.take\("""),
        Regex("""firstOrNull\(\)\??(?:\.trim\(\))?\??\.take\([A-Z0-9]"""),
        Regex("""\.take\((?:\w+\.)?(?:\w*_CHARS|MAX_(?:NAME|TITLE|LABEL|SHORT|ERROR|BODY|TEXT)|STATUS_MAX|SEARCH_MAX|RAW_MAX)\b"""),
    )

    private companion object {
        /** The code of each cut that may stay, and why. */
        val NOT_SHOWN = mapOf(
            "sha256Hex(uri.toByteArray()).take(32)" to "a hash",
            "text.lineSequence().filter { it.isNotBlank() }.take(max + 2)" to "whole lines of a note",
            "words.take(PluginPictures.Kind.PAGE.most)" to "a list",
            "text.take(LogRepository.MAX_FIELD + 1)" to "one more than the log keeps, so that the log sees it is too long and cuts it whole",
            "part.text.take(1).uppercase()" to "the first letter of a profile's name, in Kolahal's own words",
        )
    }

    private val lines = sourceFile("src/main/java/com/mtwabpin/kolahal").walkTopDown().filter { it.extension == "kt" }
        .flatMap { f -> f.readLines().mapIndexed { i, line -> "${f.name}:${i + 1}" to line.trim() } }
        .filter { (_, line) -> !line.startsWith("*") && !line.startsWith("//") }.toList()

    @Test
    fun shownTextIsCutWhole() {
        val found = lines.filter { (_, line) -> "StyledText.take(" !in line && cuts.any { it.containsMatchIn(line) } }
        assertEquals("cut with takeWhole", emptyList<String>(),
            found.filter { (_, line) -> NOT_SHOWN.keys.none { it in line } }.map { (at, line) -> "$at: $line" })
    }

    @Test
    fun whatMayStayIsStillThere() {
        assertEquals(emptyList<String>(), NOT_SHOWN.keys.filter { code -> lines.none { (_, line) -> code in line } })
    }
}
