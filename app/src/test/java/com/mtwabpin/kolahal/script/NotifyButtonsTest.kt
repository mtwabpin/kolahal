// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.notify.NotificationActions.Button
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** How `notify`'s `ctx.actions` are read ([HostApi.notifyButtons]), as the engines pass them: lists and maps. */
class NotifyButtonsTest {
    private fun read(raw: Any?, saved: Boolean = true) = HostApi.notifyButtons(raw, saved)
    private fun refused(vararg buttons: Any?): String =
        assertThrows(IllegalArgumentException::class.java) { read(buttons.toList()) }.message.orEmpty()

    private val done = mapOf("label" to "Done", "args" to "done 12")
    private val open = mapOf("label" to "Open", "url" to "https://example.com/")

    @Test
    fun eachRunsThePluginOrOpensALink() {
        assertEquals(listOf(Button("Done", "done 12", null), Button("Open", null, "https://example.com/")), read(listOf(done, open)))
        // The short form of a line's buttons.
        assertEquals(listOf(Button("Done", "done 12", null)), read(listOf(listOf("Done", "done 12"))))
        assertEquals(emptyList<Button>(), read(null))
        // An empty Lua table.
        assertEquals(emptyList<Button>(), read(emptyMap<Any?, Any?>()))
        // Numbers from Lua are doubles.
        assertEquals(listOf(Button("7", "12", null)), read(listOf(mapOf("label" to 7.0, "args" to 12.0))))
    }

    /** Code typed at the prompt has no plugin for a tap to run. */
    @Test
    fun typedCodeKeepsItsLinksOnly() {
        assertEquals(listOf(Button("Open", null, "https://example.com/")), read(listOf(done, open), saved = false))
    }

    @Test
    fun aMistakeSaysWhatToPass() {
        assertEquals("notify: at most 3 buttons", refused(done, done, done, done))
        assertEquals("notify: button 2 needs a label", refused(done, mapOf("args" to "x")))
        assertEquals("notify: button 1 needs args or url, not both", refused(done + open))
        assertEquals("notify: button 1 needs args or url, not both", refused(mapOf("label" to "Done")))
        assertEquals("notify: button 1 has no field 'form'\nUse label, args, url", refused(done + ("form" to emptyList<Any>())))
        assertEquals("notify: button 1: url isn't a web link", refused(mapOf("label" to "Call", "url" to "tel:123")))
        assertEquals(
            "notify: button 1: args is over 200 characters\nKeep the long part in store and pass its key",
            refused(mapOf("label" to "Done", "args" to "x".repeat(201))),
        )
        assertEquals("notify: actions expects a list of buttons, each { label, args } or { label, url }", refused("Done"))
    }
}
