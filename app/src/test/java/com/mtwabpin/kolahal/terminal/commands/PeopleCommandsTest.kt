// LAST_UPDATED: [2026-12-25 Fri 00:19]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.CommandParsing
import org.junit.Assert.assertEquals
import org.junit.Test

/** The line that a tap on a contact runs after `sms` found several ([PeopleCommands.smsLine]). */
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
}
