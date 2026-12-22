// LAST_UPDATED: [2026-12-22 Tue 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a gesture's setting means, as it is typed ([Gestures.action]). */
class GesturesTest {
    @Test
    fun noneInAnyCaseAndNothingAreOff() {
        for (value in listOf("none", "None", " none ", "NONE", "", "  ")) {
            assertEquals("“$value”", Gestures.NONE, Gestures.action(value))
            assertFalse("“$value”", Gestures.isSet(value))
        }
    }

    /** The built-in actions are found in any case; a command keeps its own, as its words may be a name or a text. */
    @Test
    fun actionsAndCommands() {
        assertEquals(Gestures.SHADE, Gestures.action(" Shade"))
        assertEquals(Gestures.LOCK, Gestures.action("Lock"))
        assertEquals(Gestures.QUICK, Gestures.action("Quick"))
        assertEquals("note Buy milk", Gestures.action(" note Buy milk "))
        assertTrue(Gestures.isSet("Shade"))
        assertTrue(Gestures.isSet("note none"))
    }
}
