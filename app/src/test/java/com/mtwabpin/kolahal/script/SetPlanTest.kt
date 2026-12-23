// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScriptCatalog.State
import com.mtwabpin.kolahal.shader.SharedShader
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** What installing a starter set does on a phone ([SetPlan]), and that several things go in together or not at all ([AllOrNothing]). */
class SetPlanTest {
    private fun plugin(name: String) = ScriptCatalog.Entry(
        name, ScriptLang.LUA, "scripts/$name/$name.lua", title = name, desc = "", author = "", version = "1.0",
        tags = emptyList(), uses = emptyList(), on = emptyList(), command = true, every = null, at = emptyList(),
        requires = null, sha256 = "a".repeat(64),
    )

    private val pond = SharedShader(
        "pond", "shaders/pond/pond.agsl", title = "Pond", desc = "", author = "", version = "1.0", license = "MIT",
        tags = emptyList(), animated = true, requires = null, sha256 = "b".repeat(64),
    )
    private val set = StarterSet("calm", "A calm home", "", pond, listOf(plugin("sun"), plugin("moon")), emptyList(), ScriptCatalog.SOURCE)

    /** The plan where each part stands as [states] says, by its name; those not named aren't installed. */
    private fun plan(vararg states: Pair<String, State?>, inUse: Boolean = false, draws: Boolean = true): SetPlan {
        val there = states.toMap()
        return SetPlan.of(set, inUse, draws) { if (it.name in there) there[it.name] else State.NOT_INSTALLED }
    }

    private fun SetPlan.names() = items.map { it.name }

    @Test
    fun withNothingInstalledAllOfItComes() {
        val p = plan()
        assertEquals(listOf("sun", "moon", "pond"), p.names())
        assertTrue(p.use)
        assertFalse(p.nothing)
    }

    /** What is there stays as it is, whatever its state: an update of it isn't the set's to install. */
    @Test
    fun whatIsThereStays() {
        for (state in listOf(State.INSTALLED, State.UPDATE_AVAILABLE, State.MODIFIED, State.NAME_TAKEN, State.NEEDS_NEWER, null)) {
            assertEquals("$state", listOf("moon", "pond"), plan("sun" to state).names())
            assertEquals("$state", listOf("sun", "moon"), plan("pond" to state).names())
        }
    }

    /** A shader over home stays, and the set's is installed beside it. */
    @Test
    fun aShaderInUseStays() {
        val p = plan(inUse = true)
        assertEquals(pond, p.shader)
        assertFalse(p.use)
    }

    /** The user's copy of the set's shader is turned on when none is, but never another one that only has its name. */
    @Test
    fun aShaderThatIsThereIsTurnedOnWhenNoneIs() {
        for (state in listOf(State.INSTALLED, State.UPDATE_AVAILABLE, State.MODIFIED)) assertTrue("$state", plan("pond" to state).use)
        for (state in listOf(State.NAME_TAKEN, State.NEEDS_NEWER, null)) assertFalse("$state", plan("pond" to state).use)
    }

    /** On Android 12 and older a set is its plugins. */
    @Test
    fun aPhoneThatCantDrawShadersGetsThePlugins() {
        val p = plan(draws = false)
        assertEquals(listOf("sun", "moon"), p.names())
        assertNull(p.shader)
        assertFalse(p.use)
        assertTrue(plan("sun" to State.INSTALLED, "moon" to State.NAME_TAKEN, draws = false).nothing)
    }

    @Test
    fun aSetThatIsAllThereHasNothingToOffer() {
        val all = arrayOf<Pair<String, State?>>("sun" to State.INSTALLED, "moon" to State.INSTALLED, "pond" to State.INSTALLED)
        assertTrue(plan(*all).nothing)
    }

    // ---- all, or none ----

    /** What happened, in order. */
    private val did = ArrayList<String>()

    private fun install(vararg items: String, fetch: (String) -> String = { it }, put: (String) -> Unit = {}): List<String> = runBlocking {
        AllOrNothing.run(
            items.toList(),
            fetch = { did += "get $it"; fetch(it) },
            put = { item, file -> put(item); did += "put $file"; file },
            takeBack = { did += "back $it" },
        )
    }

    @Test
    fun everythingIsFetchedBeforeAnythingIsPut() {
        assertEquals(listOf("sun", "moon"), install("sun", "moon"))
        assertEquals(listOf("get sun", "get moon", "put sun", "put moon"), did)
    }

    @Test
    fun aDownloadThatFailsHalfwayChangesNothing() {
        val lost = IOException("no network")
        try {
            install("sun", "moon", "pond", fetch = { if (it == "moon") throw lost else it })
            fail("it didn't fail")
        } catch (e: IOException) {
            assertSame(lost, e)
        }
        assertEquals(listOf("get sun", "get moon"), did)
    }

    @Test
    fun anInstallThatFailsTakesBackThoseBefore() {
        try {
            install("sun", "moon", "pond", put = { check(it != "pond") { "the storage is full" } })
            fail("it didn't fail")
        } catch (e: IllegalStateException) {
            assertEquals("the storage is full", e.message)
        }
        assertEquals(listOf("put sun", "put moon", "back moon", "back sun"), did.filterNot { it.startsWith("get") })
    }

    /** One that can't be taken back doesn't keep the others, and the first error is the one that is said. */
    @Test
    fun oneThatStaysDoesntKeepTheOthers() {
        val back = ArrayList<Int>()
        try {
            runBlocking {
                AllOrNothing.run(
                    listOf(1, 2, 3),
                    fetch = { it },
                    put = { n, _ -> if (n == 3) throw IOException("full") else n },
                    takeBack = { n: Int -> back += n; if (n == 2) throw IOException("busy") },
                )
            }
            fail("it didn't fail")
        } catch (e: IOException) {
            assertEquals("full", e.message)
        }
        assertEquals(listOf(2, 1), back)
    }
}
