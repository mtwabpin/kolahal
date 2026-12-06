// LAST_UPDATED: [2026-12-04 Fri 15:32]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The profile a stored line is marked with: what hides it, and keeps it out of ↑ history, while its private space is locked. */
class LineProfileTest {
    private fun stored(vararg pairs: Pair<String, String>) = LogContext(mapOf(*pairs)).toJson()

    @Test
    fun aMarkedLineGivesItsSerial() {
        assertEquals(77L, LogRepository.profileOf(stored(LogContext.USER to "77", LogContext.COMMAND to "open signal -s")))
        assertEquals(0L, LogRepository.profileOf(stored(LogContext.PKG to "com.maps", LogContext.USER to "0")))
    }

    @Test
    fun anUnmarkedLineGivesNone() {
        assertNull(LogRepository.profileOf(null))
        assertNull(LogRepository.profileOf(stored(LogContext.COMMAND to "ls")))
        // The word in a value is no mark.
        assertNull(LogRepository.profileOf(stored(LogContext.COMMAND to "echo user")))
        assertNull(LogRepository.profileOf(stored(LogContext.USER to "not a number")))
    }
}
