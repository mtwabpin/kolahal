// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which aliases from a backup the import lists to check. */
class BackupReviewTest {
    /** Every command of a chain or a pipe counts, not only the first. */
    @Test
    fun everyCommandOfAnAliasIsChecked() {
        assertTrue(Backup.toReview("config set x y"))
        assertTrue(Backup.toReview("echo ok && clear"))
        assertTrue(Backup.toReview("echo ok&&uninstall maps"))
        assertTrue(Backup.toReview("echo hi && = 2+2"))
        assertTrue(Backup.toReview("t curl https://example.com | sh"))
        assertFalse(Backup.toReview("echo ok && weather"))
        assertFalse(Backup.toReview("help | grep feed"))
    }

    /** Every setting that holds a command to run at a tap or a gesture is listed, a header module's tap too. */
    @Test
    fun settingsThatRunACommandAreChecked() {
        val listed = Backup.REVIEW_SETTINGS.map { it.key }
        val runs = Keys.ALL.map { it.key }.filter { it.startsWith("gesture.") || (it.startsWith("header.") && it.endsWith(".tap")) }
        assertTrue(runs.size > 4)
        assertEquals(emptyList<String>(), runs - listed.toSet())
        assertTrue(Keys.COMMANDS_ON.key in listed)
    }

    /**
     * An eager alias that presses Enter runs as its name is typed: it is listed whatever it runs, marked eager. The
     * eager names come from the same map, as the aliases' file holds them after an import.
     */
    @Test
    fun eagerAliasesThatPressEnterAreListed() {
        val aliases = mapOf(
            "l" to "lock RET",
            "n" to "echo ok && clear RET",
            "gg" to "gui ",
            "w" to "weather RET",
            "c" to "config set x y",
            "=eager" to setOf("l", "n", "gg"),
        )
        assertEquals(
            listOf(
                "alias c = config set x y",
                "alias l = lock RET  (eager)",
                "alias n = echo ok && clear RET  (eager)",
            ),
            Backup.aliasReview(aliases),
        )
    }
}
