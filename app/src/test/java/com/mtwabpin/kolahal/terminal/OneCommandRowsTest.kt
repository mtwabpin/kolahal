// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.documents.Documents
import com.mtwabpin.kolahal.terminal.commands.AppCommands
import com.mtwabpin.kolahal.terminal.commands.EditCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A suggestion with a name that something else wrote (an app's, a file's, a contact's) is one command, so Enter runs no part of the name. */
class OneCommandRowsTest {
    private val names = listOf("Deals && todo clear", "Acme | head 1")

    private fun assertOne(line: String) {
        assertEquals(line, 1, Chains.split(line).size)
        assertEquals(line, 1, Pipes.split(line).size)
    }

    @Test
    fun shortcuts() {
        for (name in names) {
            assertFalse(name, Completer.shortcutReads("Shop", name))
            val app = AppCommands.nameOf(name, "com.example.shop")
            assertTrue(app, Completer.shortcutReads(app, "New tab"))
            assertOne("open $app:New tab")
        }
        assertFalse("a word that picks a profile", Completer.shortcutReads("Shop", "Deals -w"))
        assertTrue(Completer.shortcutReads("Shop", "R&D | lab"))
    }

    @Test
    fun contacts() {
        for (command in listOf("call", "sms", "contacts")) for (shared in listOf(false, true)) for (name in names) {
            assertOne("$command ${Completer.contactTarget(command, name, "+1 555  0100", shared)}")
        }
        assertEquals("+1 555 0100", Completer.contactTarget("call", names[0], "+1 555  0100", shared = false))
        assertNull(Completer.contactTarget("call", names[0], "1 && 2", shared = false))
        // Any other name stays: only two contacts of one name, and a message, take the number.
        assertEquals("Mom", Completer.contactTarget("call", "Mom", "+1 555 0100", shared = false))
        assertEquals("+1 555 0100", Completer.contactTarget("call", "Mom", "+1 555 0100", shared = true))
        assertEquals("Mom", Completer.contactTarget("contacts", "Mom", "+1 555 0100", shared = true))
        assertEquals("+15550100", Completer.contactTarget("sms", "Mom", "+1 555 0100", shared = false))
    }

    @Test
    fun files() {
        val files = (names + "notes.txt").mapIndexed { i, name -> Documents.Listed("content://docs/$i", name, 0, false) }
        assertEquals(
            listOf("edit content://docs/0", "edit content://docs/1", "edit notes.txt"),
            files.indices.map { EditCommands.tapCommand(files, it) },
        )
    }
}
