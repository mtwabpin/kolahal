// LAST_UPDATED: [2026-12-28 Mon 18:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.pictures

import com.mtwabpin.kolahal.script.ScriptMeta
import org.junit.Assert.assertEquals
import org.junit.Test

/** A plugin that a computer sent for its pictures gets no access that nobody thought about. */
class SampleRunTest {
    /** What a sample run may use. A new `@uses` item fails here until it is in this list, or in [SampleRun.WITHHELD]. */
    @Test
    fun everyAccessIsGivenOrWithheldOnPurpose() {
        val given = setOf(
            "internet", "notifications", "apps", "todos", "notes", "reminders", "calendar", "feeds", "usage", "tty", "schedule",
        )
        assertEquals(given, ScriptMeta.USES.toSet() - SampleRun.WITHHELD)
        assertEquals("withheld, but no access", emptySet<String>(), SampleRun.WITHHELD - ScriptMeta.USES.toSet())
    }
}
