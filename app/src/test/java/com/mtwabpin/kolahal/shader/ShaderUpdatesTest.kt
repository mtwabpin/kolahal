// LAST_UPDATED: [2026-12-23 Wed 21:23]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.shader.SharedShaders.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which installed shaders update by themselves ([ShaderUpdates]), and the record of a version that waits. */
class ShaderUpdatesTest {
    private val old = "// @version 1.0\nuniform shader content;"
    private val next = "// @version 1.1\nuniform shader content;"

    private fun entry(name: String = "rain", code: String = next, requires: String? = null, source: String = ScriptCatalog.SOURCE) = SharedShader(
        name, "shaders/$name/$name.agsl", "Rain", "", "Kolahal", "1.1", "MIT", emptyList(),
        animated = true, requires = requires, sha256 = Origin.shared(code).sha256, source = source,
    )

    private fun updated(
        code: String? = old, origin: Origin? = Origin.shared(old), list: List<SharedShader> = listOf(entry()), waiting: String? = null,
    ) = ShaderUpdates.toUpdate(listOf("rain"), { code }, { origin }, list, "1.16.0", { waiting }).map { it.name }

    /** One from kolahal-scripts that nobody edited, whose list has another file: also one that came with Kolahal 1.15. */
    @Test
    fun oneWithANewerVersionUpdates() {
        assertEquals(listOf("rain"), updated())
        assertTrue("it is the list's", updated(code = next, origin = Origin.shared(next)).isEmpty())
        assertTrue("the list has it no more", updated(list = emptyList()).isEmpty())
    }

    @Test
    fun theUsersWorkStays() {
        assertTrue("edited", updated(code = "$old\n// mine").isEmpty())
        assertTrue("their own", updated(origin = null).isEmpty())
        assertTrue("it can't be read", updated(code = null).isEmpty())
    }

    /** A source the user added doesn't update by itself, nor does its shader of the same name take the place of kolahal-scripts'. */
    @Test
    fun onlyFromKolahalScripts() {
        assertTrue(updated(origin = Origin.shared(old).copy(source = "owner/shaders"), list = listOf(entry(source = "owner/shaders"))).isEmpty())
        assertTrue(updated(origin = Origin.shared(old).copy(source = "owner/shaders")).isEmpty())
        assertTrue(updated(list = listOf(entry(source = "owner/shaders"))).isEmpty())
    }

    @Test
    fun oneThatNeedsANewerKolahalWaits() {
        assertTrue(updated(list = listOf(entry(requires = "1.17.0"))).isEmpty())
        assertEquals(listOf("rain"), updated(list = listOf(entry(requires = "1.16.0"))))
    }

    /** A version that waits for a still picture isn't fetched again each day; the one after it is. */
    @Test
    fun aVersionThatWaitsIsntFetchedAgain() {
        assertTrue(updated(waiting = entry().sha256).isEmpty())
        assertEquals(listOf("rain"), updated(waiting = Origin.shared("another").sha256))
    }

    @Test
    fun oneLineNamesThem() {
        assertNull(ShaderUpdates.line(emptyList()))
        assertEquals("Shaders updated: Rain 1.1, Pond 1.2", ShaderUpdates.line(listOf("Rain 1.1", "Pond 1.2")))
    }

    /** A record keeps how often the still picture had been drawn again, and reads back as the plain one. */
    @Test
    fun theRecordOfAVersionThatWaits() {
        val origin = Origin.shared(next)
        assertEquals(origin, Origin.read(origin.text()))
        assertNull(Origin.redrawOf(origin.text()))
        assertEquals(origin, Origin.read(origin.text(redraw = 7)))
        assertEquals(7, Origin.redrawOf(origin.text(redraw = 7)))
        assertNull(Origin.redrawOf(null))
        assertTrue(origin.isCode(next) && !origin.isCode(old))
        assertEquals(ScriptCatalog.SOURCE, origin.source)
    }
}
