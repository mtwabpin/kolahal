// LAST_UPDATED: [2026-12-21 Mon 13:38]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "No shader 'x'" is written in one place, [CommandGroup.noShader], so every command that names a
 * shader that isn't there says it the same way, and Copy gives `shader` on each.
 */
class NoShaderLineTest {
    private val line = Regex("""No shader '\$\{?\w+}?'\\n'shader' lists them""")

    @Test
    fun theLineIsWrittenOnceWithItsCopy() {
        val dir = sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands")
        val found = dir.listFiles().orEmpty().filter { it.name.endsWith(".kt") }
            .flatMap { f -> f.readLines().filter { line.containsMatchIn(it) }.map { f.name to it.trim() } }
        assertEquals(found.toString(), listOf("CommandGroup.kt"), found.map { it.first })
        assertTrue(found.single().second, "LogContext.COPY to \"shader\"" in found.single().second)
    }
}
