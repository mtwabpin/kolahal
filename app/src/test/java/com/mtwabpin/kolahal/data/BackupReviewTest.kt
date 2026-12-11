// LAST_UPDATED: [2026-12-11 Fri 23:41]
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
        assertFalse(Backup.toReview("echo ok && weather"))
        assertFalse(Backup.toReview("help | grep feed"))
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
