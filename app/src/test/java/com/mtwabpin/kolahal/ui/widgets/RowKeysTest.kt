// LAST_UPDATED: [2026-12-11 Fri 15:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** A card's rows are kept by what they show, not by their place, so rows that come, go or move slide. */
class RowKeysTest {
    @Test
    fun aRowKeepsItsKeyWhenARowAboveItGoes() {
        val before = rowKeys(listOf("Buy milk", "Call the bank", "Renew the passport"))
        // "Buy milk" ticked off and gone: the two others keep their keys.
        val after = rowKeys(listOf("Call the bank", "Renew the passport"))
        assertEquals(before.drop(1), after)
    }

    @Test
    fun aRowKeepsItsKeyWhenTheRowsChangePlaces() {
        val before = rowKeys(listOf("Mon", "Tue", "Wed"))
        val after = rowKeys(listOf("Wed", "Mon", "Tue"))
        assertEquals(before.toSet(), after.toSet())
        assertEquals(before[2], after[0])
    }

    @Test
    fun rowsWithTheSameWordsHaveKeysOfTheirOwn() {
        val keys = rowKeys(listOf("Water", "Water", "Stretch", "Water"))
        assertEquals(keys.size, keys.toSet().size)
        assertNotEquals(keys[0], keys[1])
    }

    @Test
    fun anEventIsKeptByItsTitleAndStart() {
        // The 9:00 stand-up gone: the 14:00 one keeps its key though both have the same title.
        val before = rowKeys(listOf("Stand-up" to 900L, "Stand-up" to 1400L, "Dentist" to 1600L))
        val after = rowKeys(listOf("Stand-up" to 1400L, "Dentist" to 1600L))
        assertEquals(before.drop(1), after)
    }
}
