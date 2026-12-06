// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Test

/** The log lines the editors' windows write as they close after a save: each part on a line of its own, no ` · `. */
class SavedLinesTest {
    private val clock = Script(1, "clock", ScriptLang.LUA, "", 0, enabled = false, notify = false, lastRun = null, lastStatus = null)

    @Test
    fun aScriptsChangesGoOneToALine() {
        assertEquals("Saved clock.lua", ScriptEdits.savedLine(clock, null))
        assertEquals("Saved clock.lua\nRuns every 1h", ScriptEdits.savedLine(clock, "runs every 1h"))
        assertEquals(
            "Saved clock.lua\nRuns every 1h\nDaily at 08:00\nOnce it's on",
            ScriptEdits.savedLine(clock, "runs every 1h · daily at 08:00 · once it's on"),
        )
    }

    @Test
    fun aShadersProblemGoesUnderTheSavedLine() {
        assertEquals("Saved rain.agsl", ShaderEditorViewModel.savedLine("rain", null))
        assertEquals(
            "Saved rain.agsl\nCan't be used: line 3",
            ShaderEditorViewModel.savedLine("rain", "can't be used: line 3"),
        )
    }
}
