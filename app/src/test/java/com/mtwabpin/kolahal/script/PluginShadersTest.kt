// LAST_UPDATED: [2026-12-23 Wed 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The shaders a plugin brings: which a list may name, and how their files change ([PluginShaders], [ScriptCatalog.packShaders]). */
class PluginShadersTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sha = "a".repeat(64)

    private fun listed(name: Any? = "shells", path: String = "scripts/atoms/shaders/$name.agsl", size: Any? = 100, sha: String = this.sha) =
        mapOf("name" to name, "path" to path, "size" to size, "sha256" to sha)

    private fun read(vararg items: Map<String, Any?>) = ScriptCatalog.packShaders("atoms", items.toList())

    @Test
    fun aListNamesThem() {
        assertEquals(emptyList<ScriptCatalog.PackShader>(), ScriptCatalog.packShaders("atoms", null))
        assertEquals(
            listOf(ScriptCatalog.PackShader("shells", "scripts/atoms/shaders/shells.agsl", 100, sha)),
            read(listed()),
        )
    }

    /** One that Kolahal can't install as it is written keeps the whole plugin out. */
    @Test
    fun whatCantBeInstalledIsRefused() {
        for (name in listOf("../shells", "Shells", "a/b", "", "-a", "a_b", "a".repeat(41), null)) assertNull("$name", read(listed(name)))
        assertNull(read(listed(path = "scripts/other/shaders/shells.agsl")))
        assertNull(read(listed(path = "shaders/shells/shells.agsl")))
        assertNull(read(listed(sha = "abc")))
        assertNull(read(listed(size = null)))
        assertNull(read(listed(size = 64 * 1024 + 1)))
        assertNull(read(listed(), listed()))
        assertNull(ScriptCatalog.packShaders("atoms", "shells"))
        val names = (1..9).map { "s$it" }
        assertNull(read(*names.map { listed(it) }.toTypedArray()))
        assertEquals(8, read(*names.take(8).map { listed(it) }.toTypedArray())?.size)
        // 256 KB together: four of 64 KB, and no byte more.
        val large = names.take(4).map { listed(it, size = 64 * 1024) }
        assertEquals(4, read(*large.toTypedArray())?.size)
        assertNull(read(*(large + listed("s5", size = 1)).toTypedArray()))
    }

    private fun entry(vararg shaders: Pair<String, String>) = ScriptCatalog.Entry(
        "atoms", ScriptLang.LUA, "scripts/atoms/atoms.lua", title = "Atoms", desc = "", author = "", version = "1.0",
        tags = emptyList(), uses = emptyList(), on = emptyList(), command = false, every = null, at = emptyList(),
        requires = null, sha256 = sha,
        shaders = shaders.map { (name, hash) -> ScriptCatalog.PackShader(name, "scripts/atoms/shaders/$name.agsl", 1, hash) },
    )

    /** Without shaders the stamp is the file's hash, as every plugin installed before is recorded. */
    @Test
    fun aChangedShaderIsAnotherVersion() {
        val b = "b".repeat(64)
        assertEquals(sha, entry().stamp)
        val one = entry("shells" to sha, "lattice" to b)
        assertEquals("the order doesn't count", one.stamp, entry("lattice" to b, "shells" to sha).stamp)
        assertNotEquals(one.stamp, entry("shells" to b, "lattice" to b).stamp)
        assertNotEquals(one.stamp, entry("shells" to sha).stamp)
        assertNotEquals(sha, one.stamp)
    }

    @Test
    fun theHeaderNamesThem() {
        assertEquals(listOf("shells", "lattice", "spectrum"), ScriptMeta.shaders("-- @shaders shells, lattice, ../x\n-- @shaders spectrum shells\n"))
        assertEquals(emptyList<String>(), ScriptMeta.shaders("-- @title Atoms\n"))
        val said = ScriptCheck.check("-- @shaders ../x\n-- @shaders\n", ScriptLang.LUA).map { it.line to it.text }
        assertEquals(
            listOf(
                1 to "@shaders ../x isn't a name: small letters, digits and -, at most 40",
                2 to "@shaders needs the names of the shaders it brings, such as rings, waves",
            ),
            said,
        )
    }

    private fun all() = PluginShaders.all(folder.root, "atoms")
    private fun put(vararg shaders: Pair<String, String>, change: () -> Unit = {}) =
        PluginShaders.put(folder.root, "atoms", mapOf(*shaders), change)

    /** The new ones take the place of all the old ones, and nothing is left beside them. */
    @Test
    fun theyAreSwappedTogether() {
        put("shells" to "one", "lattice" to "two")
        assertEquals(mapOf("lattice" to "two", "shells" to "one"), all())
        put("shells" to "three") { assertEquals("in place when the plugin changes", mapOf("shells" to "three"), all()) }
        assertEquals(mapOf("shells" to "three"), all())
        assertEquals(listOf("atoms"), folder.root.list()?.toList())
        put()
        assertEquals(emptyMap<String, String>(), all())
        assertEquals(emptyList<String>(), folder.root.list()?.toList())
    }

    /** When the plugin can't be changed, the old ones are as they were. */
    @Test
    fun aFailureLeavesTheOldOnes() {
        val fails = { throw IllegalStateException("no") }
        assertThrows(IllegalStateException::class.java) { put("shells" to "one", change = fails) }
        assertFalse(folder.root.resolve("atoms").exists())
        put("shells" to "one")
        assertThrows(IllegalStateException::class.java) { put("lattice" to "two", change = fails) }
        assertThrows(IllegalStateException::class.java) { put(change = fails) }
        assertThrows(IllegalArgumentException::class.java) { put("../x" to "two") }
        assertEquals(mapOf("shells" to "one"), all())
        assertEquals(listOf("atoms"), folder.root.list()?.toList())
        assertTrue(PluginShaders.valid("shells-2"))
    }
}
