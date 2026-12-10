// LAST_UPDATED: [2026-12-10 Thu 15:04]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCommandsTest {
    @Test
    fun versionsCompareByNumberNotByText() {
        assertTrue(UpdateCommands.isNewer("0.4.10", "0.4.9"))
        assertFalse(UpdateCommands.isNewer("0.4.9", "0.4.10"))
        assertTrue(UpdateCommands.isNewer("1.0.0", "0.99.99"))
        assertFalse(UpdateCommands.isNewer("0.4.10", "0.4.10"))
    }

    /** A release replaces the -dev build that led up to it, and a -dev build is ahead of the release before it. */
    @Test
    fun aDevBuildComesBeforeItsRelease() {
        assertTrue(UpdateCommands.isNewer("0.4.11", "0.4.11-dev"))
        assertFalse(UpdateCommands.isNewer("0.4.11-dev", "0.4.11"))
        assertFalse(UpdateCommands.isNewer("0.4.10", "0.4.11-dev"))
        assertTrue(UpdateCommands.isNewer("0.4.11-dev", "0.4.10"))
    }

    @Test
    fun progressIsInWholePercents() {
        assertEquals(0, UpdateCommands.Progress(0, 1000).percent)
        assertEquals(49, UpdateCommands.Progress(499, 1000).percent)
        assertEquals(100, UpdateCommands.Progress(1000, 1000).percent)
        // The largest APK it accepts: this would overflow in an Int.
        assertEquals(50, UpdateCommands.Progress(50L * 1024 * 1024, 100L * 1024 * 1024).percent)
    }

    /** Every build has `update`: the full build checks GitHub, the Play build opens Google Play. */
    @Test
    fun updateIsInEveryBuildWithItsOwnText() {
        assertFalse("update" in CommandCatalog.UNAVAILABLE)
        val full = CommandCatalog.updateSpec(true)
        val play = CommandCatalog.updateSpec(false)
        assertEquals("update [install]", full.usage)
        assertEquals("update", play.usage)
        assertEquals("Open Kolahal on Google Play", play.help)
        assertEquals("Open Kolahal on Google Play", play.short)
        assertEquals("", play.args)
        assertEquals(CommandCatalog.updateSpec(BuildConfig.SELF_UPDATE), CommandCatalog.COMMANDS.single { it.name == "update" })
        assertTrue(play.sensitive && full.sensitive)
    }

    /** The package is Kolahal's own: the debug build's id has no page. */
    @Test
    fun theGooglePlayPageIsKolahals() {
        assertEquals("market://details?id=com.mtwabpin.kolahal", PlayUpdate.MARKET_URL)
        assertEquals("https://play.google.com/store/apps/details?id=com.mtwabpin.kolahal", PlayUpdate.WEB_URL)
    }

    /** Only when you ask: not by a prefix or from a script, with or without a pipe. */
    @Test
    fun itsSensitive() {
        for (line in listOf("update", "update install", "update|head", "update install | head")) {
            assertTrue(line, InstantRun.isSensitive(line))
        }
    }
}
