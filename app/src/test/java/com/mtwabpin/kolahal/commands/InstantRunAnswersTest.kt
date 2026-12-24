// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** What `InstantRun` reads with Lab's Answers ([Lab.Feature.ANSWERS]). InstantRunTest has what it reads without. */
class InstantRunAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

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

    /** What takes a pipe's output changes the clipboard or the notes, or opens an app: a plugin may not send that. */
    @Test
    fun aPipeThatHandsItsOutputOnIsSensitive() {
        for (line in listOf("help | copy", "help | grep feed | share", "date|note", "date && help | copy")) assertTrue(line, InstantRun.isSensitive(line))
        assertFalse(InstantRun.isSensitive("help | grep copy"))
    }
}
