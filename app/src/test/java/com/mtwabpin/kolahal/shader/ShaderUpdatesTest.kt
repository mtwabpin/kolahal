// LAST_UPDATED: [2026-12-25 Fri 00:34]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.UndoneUpdate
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
        refused: String? = null,
    ) = ShaderUpdates.toUpdate(listOf("rain"), { code }, { origin }, list, "1.16.0", { waiting }, { refused }).map { it.name }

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

    /** A version this phone couldn't draw isn't downloaded again each day; the next one is, and that one once Android was updated. */
    @Test
    fun aVersionThePhoneCouldntDrawIsntFetchedAgain() {
        assertTrue(updated(refused = entry().sha256).isEmpty())
        assertEquals(listOf("rain"), updated(refused = Origin.shared("another").sha256))
        val kept = ShaderStore.refusal(entry().sha256, "phone/16/A1 b")
        assertEquals(entry().sha256, ShaderStore.refusedOn(kept, "phone/16/A1 b"))
        assertNull("Android was updated", ShaderStore.refusedOn(kept, "phone/17/B1 b"))
        assertNull(ShaderStore.refusedOn(null, "phone/16/A1 b"))
    }

    /** The version that Undo took away isn't installed again by itself; the next one is. Its record comes back from a backup with that. */
    @Test
    fun aVersionThatWasUndoneStaysAway() {
        val undone = Origin.read(UndoneUpdate.mark(Origin.shared(old).text(), entry().sha256))!!
        assertEquals(Origin.shared(old).copy(undone = entry().sha256), undone)
        assertTrue(updated(origin = undone).isEmpty())
        assertEquals(listOf("rain"), updated(origin = undone, list = listOf(entry(code = "$next\n// 1.2"))))
        assertEquals(undone, Origin.read(undone.text()))
        // While another version's file is about to come, the record of the one before keeps it.
        assertEquals(undone, Origin.read(Origin.shared(next).text(before = undone)) { old })
    }

    /** A shader of a backup that the list lacks stays wanted: it is given up after three days of this version's own list, not before. */
    @Test
    fun oneTheListLacksIsGivenUpAfterThreeDays() {
        val koi = listOf("koi")
        fun after(vararg lists: Pair<Long, Boolean>) = lists.fold(emptyMap<String, ShaderUpdates.Absence>()) { before, (day, well) ->
            ShaderUpdates.absences(before, koi, well, day)
        }["koi"]?.times ?: 0
        assertEquals("the general list, while this version's isn't there", 0, after(1L to false, 2L to false, 3L to false, 4L to false))
        assertEquals("a day counts once", 1, after(1L to true, 1L to true, 1L to true))
        assertEquals(2, after(1L to true, 2L to false, 2L to true))
        assertEquals(ShaderUpdates.MAX_ABSENCES, after(1L to true, 2L to true, 3L to true))
        // The list has it again: what was counted is gone.
        val twice = mapOf("koi" to ShaderUpdates.Absence(2, 2))
        assertTrue(ShaderUpdates.absences(twice, emptyList(), true, 3).isEmpty())
    }

    /** What a backup named and didn't come is named in one line, with the reasons under it. */
    @Test
    fun whatDidntComeIsNamedWithTheReason() {
        assertEquals(
            "Not restored from your backup: koi, rain\nkoi needs Kolahal 1.17.0\nYou have your own shader named rain",
            ShaderUpdates.notRestored(listOf("koi", "rain"), listOf("koi needs Kolahal 1.17.0", "You have your own shader named rain")),
        )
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
