// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The app `open -` goes back to ([PreviousApp]). */
class PreviousAppTest {
    private val opened = mutableMapOf("maps" to 0L, "mail" to 0L, "clock" to 0L)
    private val hidden = mutableSetOf<String>()

    private fun previous() = PreviousApp.of(opened.keys.toList(), opened::getValue) { it !in hidden }

    @Test
    fun itSwitchesBetweenTheLastTwo() {
        assertNull(previous())
        opened["maps"] = 1
        assertNull("the only one opened is this one", previous())
        opened["mail"] = 2
        assertEquals("maps", previous())
        // Opened again by `open -`, it is the last one: the next goes back.
        opened["maps"] = 3
        assertEquals("mail", previous())
        opened["clock"] = 4
        assertEquals("maps", previous())
    }

    /** A hidden app is never named. As the last one opened it still is this one. */
    @Test
    fun aHiddenAppIsPassedOver() {
        opened.putAll(mapOf("maps" to 1, "mail" to 2, "clock" to 3))
        hidden += "mail"
        assertEquals("maps", previous())
        hidden += "clock"
        hidden -= "mail"
        assertEquals("mail", previous())
    }
}
