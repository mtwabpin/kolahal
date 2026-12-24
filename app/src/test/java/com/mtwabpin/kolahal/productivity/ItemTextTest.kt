// LAST_UPDATED: [2026-12-25 Fri 00:48]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a subcommand's word starts an item's text instead ([isItemText]). */
class ItemTextTest {
    private fun text(line: String, more: Boolean = false) = isItemText(line.split(' '), more)

    @Test
    fun wordsThatAreNoNumberAreText() {
        assertTrue(text("cancel the gym at 6pm"))
        assertTrue(text("done with taxes"))
        assertTrue(text("rm 3 old chairs"))
        assertTrue(text("tag the boxes", more = true))
        assertTrue(text("undo #work stuff"))
    }

    @Test
    fun aNumberIsTheSubcommands() {
        for (line in listOf("done", "done 3", "done #12", "done 3 4", "rm #12 #13")) assertFalse(line, text(line))
        assertFalse(text("edit 3 oat milk", more = true))
        assertFalse(text("due #12 fri 18:30", more = true))
    }

    /** One word that is no number is a slip, not a text. */
    @Test
    fun oneWordIsAskedAbout() {
        assertFalse(text("done milk"))
        assertFalse(text("cancel gym"))
        assertFalse(text("edit photos", more = true))
    }
}
