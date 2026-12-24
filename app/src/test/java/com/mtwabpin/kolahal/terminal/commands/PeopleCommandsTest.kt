// LAST_UPDATED: [2026-12-25 Fri 01:11]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.contacts.ContactsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line that a tap on a contact runs after `sms` found several ([PeopleCommands.smsLine]), and what `call` and
 * `sms` take for a number ([ContactsRepository.looksLikeNumber]).
 */
class PeopleCommandsTest {
    @Test
    fun theMessageGoesWithTheNumber() {
        val line = PeopleCommands.smsLine("+49 (170) 123-4567", "running late")
        assertEquals("sms +491701234567 running late", line)
        assertEquals(listOf("+491701234567", "running", "late"), CommandParsing.words(line).args)
        assertEquals("sms 5551234", PeopleCommands.smsLine("555 1234;9", ""))
    }

    /** What was in quotes is the message, not a second command. */
    @Test
    fun aMessageThatIsNoPlainLineIsLeftOut() {
        assertEquals("sms 5551234", PeopleCommands.smsLine("555-1234", "tea && cake"))
    }

    /** Numbers as they are written in different countries are dialed, not looked up as a name. */
    @Test
    fun aNumberMayHaveDotsAndSlashes() {
        for (n in listOf("+44 20 7946 0000", "555-1234", "(555) 123 4567", "112", "*100#", "01.23.45.67.89", "555.123.4567", "030/1234567"))
            assertTrue(n, ContactsRepository.looksLikeNumber(n))
        for (n in listOf("", " ", "mum", "12", "24/7", "24.12", "...", "sam 555.123.4567"))
            assertFalse(n, ContactsRepository.looksLikeNumber(n))
        assertEquals("0123456789", ContactsRepository.dialable("01.23.45.67.89"))
        assertEquals("0301234567", ContactsRepository.dialable("030/1234567"))
        assertEquals("+44 20 7946 0000", ContactsRepository.dialable("+44 20 7946 0000"))
    }
}
