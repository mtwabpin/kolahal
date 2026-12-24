// LAST_UPDATED: [2026-12-25 Fri 03:47]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The app that `hide maps`, `unpin ma` and the like act on ([NamedApp]). */
class NamedAppTest {
    /** The names of the phone's apps that match [q], ranked by tier as the search does, in this order. */
    private fun ranked(q: String, vararg apps: String) = apps.mapNotNull { name ->
        val lower = name.substringBefore(" [").lowercase()
        AppRepository.tierOf(lower, lower.split(' '), "", "", q)?.let { name to it }
    }.sortedBy { it.second }

    private val apps = arrayOf("Mail", "Maps Go", "Maps", "Clock")

    /** `hide maps` a second time finds Maps hidden, and leaves Maps Go alone. */
    @Test
    fun typedAgainItIsTheSameApp() {
        val hidden = mutableSetOf<String>()
        fun hide(q: String) = NamedApp.best(ranked(q, *apps)) { it !in hidden }
        assertEquals("Maps", hide("maps"))
        hidden += "Maps"
        assertEquals("Maps", hide("maps"))
        // Not the whole name: still the match it was.
        assertEquals("Mail", hide("ma"))
        hidden += "Mail"
        assertEquals("Mail", hide("ma"))
        assertNull(hide("camera"))
    }

    /** Two apps with that very name: the one that is left. */
    @Test
    fun anAppsCopyHasTheNameToo() {
        val both = ranked("maps", "Maps", "Maps [W]", "Maps Go")
        assertEquals("Maps", NamedApp.best(both) { true })
        assertEquals("Maps [W]", NamedApp.best(both) { it != "Maps" })
        assertEquals("Maps", NamedApp.best(both) { it == "Maps Go" })
        assertEquals("Maps [W]", NamedApp.among(both) { it == "Maps [W]" })
    }

    /** `unpin ma` takes the pinned one of the matches; `unpin maps` only an app called so, pinned or not. */
    @Test
    fun aFewAppsAreLookedThrough() {
        fun unpin(q: String, vararg pinned: String) = NamedApp.among(ranked(q, *apps)) { it in pinned }
        assertEquals("Maps Go", unpin("ma", "Maps Go"))
        assertEquals("Maps", unpin("maps", "Maps Go"))
        assertEquals("Maps", unpin("maps", "Maps Go", "Maps"))
        assertNull(unpin("ma", "Clock"))
    }
}
