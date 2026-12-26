// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.widgets.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A plugin's `pictures/sample.json` ([SampleEntries]): every key, what is there without one, and what its author is told when it is wrong. */
class SampleEntriesTest {
    private fun refused(json: String): String = assertThrows(IllegalArgumentException::class.java) { SampleEntries.parse(json) }.message.orEmpty()

    @Test
    fun everyKeyIsRead() {
        val sample = SampleEntries.parse(
            """
            {"options": {"goal": "8", "most": 12, "loud": true}, "store": {"key": "text"}, "db": ["INSERT INTO a VALUES (1)"],
             "forms": [{"args": "new", "form": {"name": "Goa", "back": true}}], "commands": ["add Floss", "add Walk"],
             "pages": ["", "stats"], "command": "today", "widgets": ["4x2", "2x2"]}
            """
        )
        assertEquals(mapOf("goal" to "8", "most" to "12", "loud" to "true"), sample.options)
        assertEquals(mapOf("key" to "text"), sample.store)
        assertEquals(listOf("INSERT INTO a VALUES (1)"), sample.db)
        assertEquals("new", sample.forms.single().args)
        assertEquals(mapOf<String, Any?>("name" to "Goa", "back" to true), sample.forms.single().values)
        assertEquals(listOf("add Floss", "add Walk"), sample.commands)
        assertEquals(listOf("", "stats"), sample.pages)
        assertEquals(listOf("today"), sample.command)
        assertEquals(listOf(WidgetSize.S4X2, WidgetSize.S2X2), sample.widgets)
    }

    @Test
    fun everyKeyIsOptional() {
        val sample = SampleEntries.parse("{}")
        assertTrue(sample.options.isEmpty() && sample.store.isEmpty() && sample.db.isEmpty() && sample.forms.isEmpty() && sample.commands.isEmpty())
        assertNull(sample.pages)
        assertNull(sample.command)
        assertNull(sample.widgets)
        assertEquals(listOf("today", "week"), SampleEntries.parse("""{"command": ["today", "week"]}""").command)
    }

    @Test
    fun whatIsWrongIsSaid() {
        assertTrue(refused("{").startsWith("sample.json isn't valid JSON"))
        assertEquals("sample.json needs to be an object, {…}", refused("[1]"))
        assertTrue(refused("""{"page": [""]}""").startsWith("sample.json has no key 'page'. Use options, store, db"))
        assertEquals("sample.json has 4 pages, and 3 is the most", refused("""{"pages": ["", "a", "b", "c"]}"""))
        assertEquals("sample.json has 3 command lines, and 2 is the most", refused("""{"command": ["a", "b", "c"]}"""))
        assertTrue(refused("""{"widgets": ["3x3"]}""").startsWith("sample.json has no widget size '3x3'. Use 1x1"))
        assertEquals("sample.json needs only text in commands", refused("""{"commands": [1]}"""))
        assertEquals("sample.json needs commands as a list, […]", refused("""{"commands": "add"}"""))
        assertTrue(refused("""{"forms": [{"args": "new", "values": {}}]}""").startsWith("sample.json needs form 1 as"))
    }
}
