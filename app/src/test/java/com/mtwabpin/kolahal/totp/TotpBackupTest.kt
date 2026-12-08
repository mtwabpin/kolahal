// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 2FA data never leaves the phone. It is all in a folder of noBackupFilesDir, which Android's
 * cloud backup and its transfer to a new phone never copy. Kolahal's own backups copy preferences and
 * database tables only, and never read that folder. FullBackup has no seam to run an export in a JVM
 * test, so this reads the sources.
 */
class TotpBackupTest {
    private fun source(path: String) = sourceFile("src/main/java/com/mtwabpin/kolahal/$path").readText()

    @Test
    fun theStoreIsInNoBackupFilesDir() {
        assertTrue(source("totp/TotpStore.kt").contains("FolderFiles(File(context.noBackupFilesDir, FOLDER))"))
    }

    @Test
    fun kolahalsBackupsNeverReadIt() {
        for (file in listOf("data/FullBackup.kt", "data/Backup.kt", "data/AutoBackup.kt")) {
            val text = source(file)
            assertFalse(file, "noBackupFilesDir" in text)
            assertFalse(file, "totp" in text.lowercase())
            assertFalse(file, "TotpStore" in text)
        }
    }

    /** The settings too are the store's, not Kolahal's preferences, which backups and `config` carry. */
    @Test
    fun noPreferencesFileOrScopeHoldsIt() {
        val stores = source("data/Stores.kt").lowercase()
        assertFalse("totp" in stores)
        assertFalse("2fa" in stores)
        val totpSources = sourceFile("src/main/java/com/mtwabpin/kolahal/totp").walkTopDown()
            .filter { it.extension == "kt" }.toList()
        assertTrue(totpSources.isNotEmpty())
        for (f in totpSources) {
            val text = f.readText()
            assertFalse(f.name, "getSharedPreferences" in text)
            assertFalse(f.name, "KvStore" in text)
            assertFalse(f.name, "Stores." in text)
        }
    }

    /** Neither backup rule file brings the folder back in. */
    @Test
    fun theBackupRulesIncludeNothing() {
        for (xml in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val text = sourceFile("src/main/res/xml/$xml").readText()
            assertFalse(xml, "<include" in text)
            assertFalse(xml, "no_backup\"" in text)
        }
    }

    @Test
    fun itsKeyIsItsOwn() {
        assertEquals("kolahal-totp", KeystoreWrapper.TOTP_ALIAS)
        assertNotEquals("kolahal-script-secrets", KeystoreWrapper.TOTP_ALIAS)
        assertTrue(source("script/SecretStore.kt").contains("\"kolahal-script-secrets\""))
    }

    /** Nothing in the 2FA code writes to Android's log or prints. */
    @Test
    fun nothingLogs() {
        val found = sourceFile("src/main/java/com/mtwabpin/kolahal/totp").walkTopDown()
            .filter { it.extension == "kt" }
            .filter { f -> f.readText().let { "android.util.Log" in it || "Log." in it || "println(" in it || "printStackTrace" in it } }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
