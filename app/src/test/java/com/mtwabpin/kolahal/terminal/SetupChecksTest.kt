// LAST_UPDATED: [2026-12-10 Thu 22:18]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setup checklist's home app row ([SetupChecks.homeCheck]). */
class SetupChecksTest {
    /** Where this user can make Kolahal its home app, the row is there and says whether it is. */
    @Test
    fun thePersonalProfileHasTheRow() {
        val home = SetupChecks.homeCheck(canBeHome = true) { false }!!
        assertEquals("Default home app", home.title)
        assertEquals("home", home.fix)
        assertFalse(home.ok)
        assertTrue(SetupChecks.homeCheck(canBeHome = true) { true }!!.ok)
    }

    /** A work profile, private space or clone can't choose its home app: no row, and the role isn't even asked. */
    @Test
    fun aProfileHasNoRow() {
        var asked = false
        assertNull(SetupChecks.homeCheck(canBeHome = false) { asked = true; false })
        assertFalse(asked)
    }
}
