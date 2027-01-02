// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.terminal.SetupShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a plugin's page says while the plugin is set up ([SetupWords]). */
class SetupWordsTest {
    @Test
    fun thePageSaysWhatGoesOn() {
        fun of(stage: SetupShown.Stage, bytes: Long = 0, step: String? = null, why: String = "") = SetupShown(stage, bytes, step, why = why)
        assertEquals("Set up Learn", SetupWords.title(SetupShown.Stage.ASK, "Learn"))
        assertEquals("Downloads 12 MB", SetupWords.text(of(SetupShown.Stage.ASK, 12_000_000)))
        assertNull("nothing to download", SetupWords.text(of(SetupShown.Stage.ASK)))
        assertEquals("Reading words", SetupWords.text(of(SetupShown.Stage.WORKING, step = "Reading words")))
        assertEquals("Starting", SetupWords.text(of(SetupShown.Stage.WORKING)))
        assertEquals("No room", SetupWords.text(of(SetupShown.Stage.FAILED, why = "No room")))
        assertEquals(listOf("Download", "Cancel", "Try again", null), SetupShown.Stage.entries.map { SetupWords.button(of(it, 1)) })
        assertEquals("nothing to download", "Set up", SetupWords.button(of(SetupShown.Stage.ASK)))
    }
}
