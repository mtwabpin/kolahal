// LAST_UPDATED: [2026-12-26 Sat 09:54]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** More that `InstantRun` reads: lines that ask something without a command. InstantRunTest has the rest. */
class InstantRunAnswersTest {
    private val commands = mapOf(
        "settings" to "settings",
        "setup" to "setup [text]",
        "call" to "call <name|number>",
        "help" to "help",
        "history" to "history",
        "home" to "home",
        "theme" to "theme <name>",
        "system" to "system",
    )

    /** An app opens as you type, also with a name that a question starts with: `days until …` is answered only when nothing has the name. */
    @Test
    fun anAppGoesBeforeAnAnswer() {
        fun target(text: String, vararg apps: Pair<String, Int>) = InstantRun.target(
            text, InstantRun.APPS, 2, rankedApps = { apps.toList() }, appLabel = { it },
            commands = commands, aliases = emptyMap(), scriptCommands = emptyList(), isOn = { true },
        )
        assertEquals(InstantRun.Target.App("Days Matter"), target("days", "Days Matter" to 1))
        assertEquals(InstantRun.Target.App("2048"), target("20", "2048" to 1))
        assertNull(target("days"))
    }

    /** What takes a pipe's output changes the clipboard or the notes, or opens an app: a plugin may not send that. */
    @Test
    fun aPipeThatHandsItsOutputOnIsSensitive() {
        for (line in listOf("help | copy", "help | grep feed | share", "date|note", "date && help | copy")) assertTrue(line, InstantRun.isSensitive(line))
        assertFalse(InstantRun.isSensitive("help | grep copy"))
    }
}
