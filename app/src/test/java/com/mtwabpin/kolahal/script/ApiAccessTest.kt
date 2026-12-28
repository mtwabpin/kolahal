// LAST_UPDATED: [2026-12-28 Mon 18:24]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every function of the plugin API needs an `@uses` line ([ScriptCheck.NEEDS]) or is in [OPEN], with why it needs none.
 * A new function in neither fails here, so that one that reads or does something of yours isn't open to every plugin
 * because nobody asked.
 */
class ApiAccessTest {
    private companion object {
        /** Why functions need no access, and the functions. */
        val OPEN = mapOf(
            "writes the plugin's own lines, which the log shows as its own" to "log logs md.log print console.log console.error",
            "only turns what the plugin has into other text or values" to
                "md.escape fmt.bold fmt.italic fmt.underline fmt.strike fmt.mono fmt.code fmt.color fmt.list fmt.table fmt.tag " +
                "fmt.bar fmt.bars fmt.ranges fmt.stats fmt.plain fmt.clock fmt.day fmt.ago fmt.duration rss.parse json.encode json.decode",
            "has a switch of its own on the plugin's sheet, and no @uses item" to "notify status widget.show widget.clear page.show page.log",
            "is about the run itself" to "allowed form.error sleep require",
            "gives the plugin's own values to shaders, or draws a picture for its own cards" to "shader.give shader.redraw shader.picture",
            "keeps what is the plugin's own" to "store.get store.set db.query db.exec db.batch db.transaction db.size secrets.get",
            "makes or reads a file of its run; a name in the plugin's folder needs @uses files (ScriptCheck.namedFiles)" to
                "http.base64 db.export files.zip",
            "tells how the phone is, and nothing you did or wrote" to "device.battery device.network device.vpn",
            "is a count for a day, and the limit you set for it" to "device.unlocks device.unlockLimit",
        ).mapValues { it.value.split(" ") }
    }

    private val functions = ApiDocs.all.filter { it.kind == ApiDoc.Kind.FUNCTION }

    /** The `@uses` items a call of [name] needs, as the editor and the website's checker know them. */
    private fun needs(name: String): List<String> = ScriptCheck.NEEDS.filter { it.value.containsMatchIn("$name(") }.keys.toList()

    @Test
    fun everyFunctionNeedsAnAccessOrSaysWhyNot() {
        val open = OPEN.values.flatten()
        val names = functions.map { it.name }.distinct()
        assertEquals("needs no @uses line, and is not in OPEN with why", emptyList<String>(), names.filter { needs(it).isEmpty() && it !in open })
        assertEquals("needs an @uses line, and is in OPEN", emptyList<String>(), names.filter { needs(it).isNotEmpty() && it in open })
        assertEquals("not a function", emptyList<String>(), open - names.toSet())
        assertEquals("twice in OPEN", open.distinct(), open)
    }

    /** The reference names the line that a function needs, and no other. */
    @Test
    fun theReferenceNamesTheAccess() {
        val said = Regex("needs @uses (\\w+)")
        for (f in functions) assertEquals(f.name, needs(f.name), said.findAll(f.doc).map { it.groupValues[1] }.toList())
    }

    /**
     * [HostApi.may] is told which function asks, for its error, so a function that needs an access and has no check has
     * no name there but the one its count is read with (`listCount`), which is left out here. fmt.link makes text: its link is left out of the line without the internet ([HostApi.safeLinks]).
     */
    @Test
    fun theAppAsksForTheAccess() {
        val host = listOf("HostApi.kt", "HostData.kt")
            .joinToString("\n") { sourceFile("src/main/java/com/mtwabpin/kolahal/script/$it").readText() }
            .replace(Regex("""\blistCount\(\s*"[\w.]+""""), "")
        val names = functions.map { it.name }.distinct().filter { needs(it).isNotEmpty() } - "fmt.link"
        assertTrue("found too few functions: $names", names.size > 30)
        assertEquals("no check names it", emptyList<String>(), names.filter { "\"$it\"" !in host })
    }
}
