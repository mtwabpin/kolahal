// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What a plugin's process is held to while a setup fills its data: how much memory ([RunWatchdog]), and which journal ([RunDb]). */
class RunWatchdogLimitTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val setup = RunWatchdog.SETUP_LIMIT_MB

    @Test
    fun aStatementOfASetupMayUseMore() {
        assertEquals(128L, RunWatchdog.limitMb(128, own = false, any = false))
        assertEquals(setup, RunWatchdog.limitMb(128, own = true, any = true))
        assertEquals("another plugin's run isn't blamed for it", setup, RunWatchdog.limitMb(128, own = false, any = true))
        assertEquals("nor held to less than its own", 900L, RunWatchdog.limitMb(900, own = true, any = true))
    }

    /** JavaScript has a limit of its own, but SQLite's memory isn't in it. */
    @Test
    fun aSetupInJavaScriptIsWatchedDuringAStatement() {
        assertNull(RunWatchdog.limitMb(null, own = false, any = false))
        assertNull("another plugin's", RunWatchdog.limitMb(null, own = false, any = true))
        assertEquals(setup, RunWatchdog.limitMb(null, own = true, any = true))
    }

    @Test
    fun theJournalOfADatabaseIsReadFromItsHeader() {
        fun file(version: Int, size: Int = 100) = folder.newFile().apply { writeBytes(ByteArray(size).also { if (size > 19) it[18] = version.toByte() }) }
        assertTrue(RunDb.isWal(file(2)))
        assertFalse(RunDb.isWal(file(1)))
        assertFalse("an empty file is no database yet", RunDb.isWal(file(2, size = 0)))
    }
}
