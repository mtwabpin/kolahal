// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.terminal.commands.ScriptCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is asked before a backup is restored: from when it is, and what it replaces. And what is said once one is written. */
class BackupQuestionTest {
    /** One plugin is "1 plugin", in a backup and in the plugin folder. */
    @Test
    fun aSavedBackupCountsWhatItHas() {
        fun saved(plugins: Int, databases: Int = 0) = BackupActions.saved(Backup.Exported(plugins, databases, emptyList(), damaged = false)).lines()
        assertEquals(
            listOf("Backup saved", "Settings, apps, 1 plugin, todos, notes, reminders, feeds and the log", "With the database of 1 plugin", "Without notifications and calls"),
            saved(1, databases = 1),
        )
        assertEquals("Settings, apps, 0 plugins, todos, notes, reminders, feeds and the log", saved(0)[1])
        assertEquals("Settings, apps, 12 plugins, todos, notes, reminders, feeds and the log", saved(12)[1])
        assertEquals("Exported 1 plugin + kolahal.json", ScriptCommands.exported(1, 0))
        assertEquals("Exported 2 plugins + kolahal.json + 1 shader", ScriptCommands.exported(2, 1))
        assertEquals("Exported 0 plugins + kolahal.json + 3 shaders", ScriptCommands.exported(0, 3))
    }

    private fun about(text: String, made: Long? = null) = Backup.about(Backup.rootOf(text), made)
    private fun question(about: Backup.About) = BackupActions.question(about) { "day $it" }

    @Test
    fun aFullBackupSaysItsDayAndWhatItReplaces() {
        val about = about("""{"kolahal":3,"data":{"tables":{"logs":[{"ts":5},{"ts":9}]}}}""", made = 20)
        assertEquals(Backup.About(20, full = true, damaged = false), about)
        assertEquals(
            "It is from day 20.\n\nThe settings, todos, notes, reminders, feeds and log on this phone are replaced by the backup's. " +
                    "So are the plugins, shaders and plugin databases that it has. This can't be undone.",
            question(about),
        )
    }

    /** An older JSON has no time of its own: the last line of its log tells. */
    @Test
    fun anOlderJsonIsAsOldAsItsLastLine() {
        assertEquals(9L, about("""{"kolahal":2,"data":{"tables":{"logs":[{"ts":5},{"ts":9},{}]}}}""").made)
        assertEquals(null, about("""{"kolahal":2,"data":{"tables":{"logs":[]}}}""").made)
    }

    /** A file with settings only replaces no todo, and has no day to tell. */
    @Test
    fun aFileOfSettingsSaysSo() {
        assertEquals(
            "The settings, aliases, plugins and shaders in it replace yours of the same name. This can't be undone.",
            question(about("""{"kolahal":3,"config":{}}""")),
        )
    }

    /** One made while a damaged database was set aside lacks the older data: that is said before it is restored. */
    @Test
    fun oneWithoutTheDamagedDatabaseSaysSo() {
        val text = question(about("""{"kolahal":3,"damaged":true,"data":{}}""", made = 20))
        assertTrue(text, text.startsWith("It is from day 20.\nWithout what was in the damaged database.\n\n"))
    }

    @Test
    fun whatIsntABackupIsRefused() {
        for ((text, why) in listOf("[1, 2]" to "not a Kolahal backup", "{}" to "not a Kolahal backup (missing \"kolahal\")")) {
            assertEquals(why, runCatching { Backup.rootOf(text) }.exceptionOrNull()?.message)
        }
    }
}
