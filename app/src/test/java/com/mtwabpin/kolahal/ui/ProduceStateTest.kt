// LAST_UPDATED: [2026-12-22 Tue 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `produceState` keeps its value when its keys change. A block that loads only while the value is
 * null then never loads for the new key, and shows the last one's picture. [rememberLoaded] is for that.
 */
class ProduceStateTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    private val loadsOnce = Regex("""produceState\b[^{}]*(?:\{[^{}]*\}[^{}]*)*?\{\s*if \(value == null""")

    @Test
    fun noBlockLoadsOnlyWhileItsValueIsNull() {
        val files = root.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("no sources at ${root.absolutePath}", files.size > 20)
        val found = files.filter { loadsOnce.containsMatchIn(it.readText()) }.map { it.name }
        assertEquals("Use rememberLoaded (ui/RememberLoaded.kt)", emptyList<String>(), found)
    }

    @Test
    fun theCheckFindsWhatItShould() {
        assertTrue(loadsOnce.containsMatchIn("val a by produceState(cached(key), key) {\n    if (value == null) value = load(key)\n}"))
        assertTrue(loadsOnce.containsMatchIn("val a by produceState(kept(key)?.let { Load(it) }, key) {\n    if (value == null && b) value = load(key)\n}"))
        assertTrue(!loadsOnce.containsMatchIn("val a by produceState(cached(key), key) {\n    value = cached(key) ?: load(key)\n}"))
    }
}
