// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The zip a computer sends for a plugin's pictures ([SamplePlugin]). It comes from outside: what isn't as Import takes it is refused, in words for its author. */
class SamplePluginTest {
    private val main = "-- @command\n-- @option goal 8 A goal\nlog('hello')"

    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun read(vararg files: Pair<String, String>, name: String = "tally") = SamplePlugin.read(ByteArrayInputStream(zip(*files)), name, "1.19.0")
    private fun refused(vararg files: Pair<String, String>, name: String = "tally"): String =
        assertThrows(IllegalArgumentException::class.java) { read(*files, name = name) }.message.orEmpty()

    @Test
    fun aPluginComesWithItsFilesAndItsEntries() {
        val plugin = read(
            "tally.lua" to "-- @modules parts\n$main", "modules/parts.lua" to "return {}", "pictures/sample.json" to """{"options": {"goal": 9}, "commands": ["add"]}""",
        )
        assertEquals("tally" to ScriptLang.LUA, plugin.name to plugin.lang)
        assertEquals(1, plugin.files.size)
        assertEquals(mapOf("goal" to "9"), plugin.sample.options)
        assertEquals(listOf("add"), plugin.sample.commands)
        // Without a sample.json there is nothing to fill in.
        assertTrue(read("tally.lua" to main).sample.commands.isEmpty())
    }

    @Test
    fun whatCantBeUsedIsRefused() {
        assertEquals("The zip has the plugin other, not tally.", refused("other.lua" to main))
        assertTrue(refused("tally.lua" to main, "../up.lua" to "x").startsWith("The zip of tally can't be used: "))
        assertTrue(refused("tally.lua" to main, "/etc/x" to "x").startsWith("The zip of tally can't be used: "))
        assertTrue(refused("readme.txt" to "x").startsWith("The zip of tally can't be used: "))
        assertEquals("tally needs Kolahal 9.0.0 or newer, and this phone has 1.19.0.", refused("tally.lua" to "-- @requires 9.0.0\n$main"))
        assertEquals("tally names files that aren't in its folder: parts.lua.", refused("tally.lua" to "-- @modules parts\n$main"))
        assertTrue(refused("tally.lua" to "log('x')").startsWith("tally has no widget, page or command"))
        assertEquals("sample.json sets an option that tally doesn't have: city", refused("tally.lua" to main, "pictures/sample.json" to """{"options": {"city": "Goa"}}"""))
        // The name becomes a file's.
        assertTrue(refused("a b.lua" to main, name = "a b").startsWith("The zip has the plugin"))
    }

    @Test
    fun onlyWhatShowsSomethingCanBePictured() {
        assertTrue(canBePictured("-- @command"))
        assertTrue(canBePictured("-- @widget stat 2x1"))
        assertTrue(canBePictured("-- @page"))
        assertFalse(canBePictured("-- @on wifi\nlog('x')"))
        assertFalse(canBePictured("-- @command\n-- @uses tty"))
    }

    /** The computer's tool tells its user these words. */
    @Test
    fun aNameThatIsTakenIsSaidAsAgreed() {
        assertEquals("spent is on this phone with entries of its own. Use an emulator, or add --as-is to picture it as it is.", SamplePlugin.taken("spent"))
    }
}
