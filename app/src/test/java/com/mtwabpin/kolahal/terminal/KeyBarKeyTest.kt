// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

/** What a screen reader says for the key bar's keys ([KeyBarKey.spoken]). */
class KeyBarKeyTest {
    @Test
    fun shortNamesAreSaidAsWords() {
        assertEquals("backspace", KeyBarKey.BKSP.spoken)
        assertEquals("keyboard", KeyBarKey.KBD.spoken)
    }

    @Test
    fun theOthersAreSaidByName() {
        assertEquals(
            listOf("esc", "tab", "up", "down", "left", "right", "home", "end", "enter", "space"),
            KeyBarKey.entries.filter { it != KeyBarKey.BKSP && it != KeyBarKey.KBD }.map { it.spoken },
        )
    }
}
