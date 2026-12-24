// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Stores] is the one list of preferences files and kv scopes. Nothing opens a file or names a scope
 * past it, and the backup rules in res/xml leave out exactly the files it says stay out.
 */
class StoresTest {
    private val sources = sourceFile("src/main/java").walkTopDown()
        .filter { it.extension == "kt" && !it.path.endsWith("data/Stores.kt") }.toList()

    @Test
    fun preferencesFilesAreOpenedOnlyThroughStores() {
        val opened = sources.filter { "getSharedPreferences(" in it.readText() }.map { it.name }
        assertEquals("open them with Stores.<FILE>.open(context)", emptyList<String>(), opened)
    }

    @Test
    fun kvScopesAreNamedOnlyInStores() {
        val literal = Regex("""KvStore\([^,()]+, "[^"]*"\)""")
        val scoped = Regex("""const val \w*SCOPE\w* = """")
        val found = sources.flatMap { f ->
            f.readLines().filter { literal.containsMatchIn(it) || scoped.containsMatchIn(it) }
                .map { "${f.name}: ${it.trim()}" }
        }
        assertEquals("name the scope in Stores", emptyList<String>(), found)
    }

    @Test
    fun namesAreUnique() {
        assertEquals(Stores.PREFS.size, Stores.PREFS.map { it.name }.toSet().size)
        assertEquals(Stores.SCOPES.size, Stores.SCOPES.toSet().size)
    }

    /** The files each backup leaves out, as the XML says: `<exclude domain="sharedpref" path="logs.xml" />`. */
    private fun excluded(xml: String, section: String?): Set<String> {
        val text = sourceFile("src/main/res/xml/$xml").readText()
        val part = if (section == null) text else text.substringAfter("<$section>")
            .substringBefore("</$section>")
        return Regex("""<exclude domain="sharedpref" path="([^"]+)\.xml"""").findAll(part)
            .map { it.groupValues[1] }.toSet()
    }

    @Test
    fun theCloudBackupLeavesOutWhatStoresSays() {
        val notToCloud = Stores.PREFS.filter { !it.toCloud }.map { it.name }.toSet()
        assertEquals(notToCloud, excluded("data_extraction_rules.xml", "cloud-backup"))
        // Android 11 and older read backup_rules.xml instead.
        assertEquals(notToCloud, excluded("backup_rules.xml", null))
    }

    /**
     * Every table of kolahal.db and feeds.db is in a backup file, or is left out here with a reason. One that is in neither
     * would be lost on the way to another phone, and nobody would know.
     */
    @Test
    fun everyTableIsInABackupOrLeftOutOnPurpose() {
        val made = listOf("data/Db.kt", "feeds/FeedDb.kt").flatMap { file ->
            Regex("""CREATE TABLE IF NOT EXISTS (\S+)""").findAll(sourceFile("src/main/java/com/mtwabpin/kolahal/$file").readText()).map { it.groupValues[1] }
        }.map {
            when {
                "PlannedRuns.TABLE" in it -> PlannedRuns.TABLE
                "ReminderStore.PAST" in it -> ReminderStore.PAST
                else -> it
            }
        }
        val leftOut = setOf(
            // In a readable section of their own, "scripts".
            "scripts",
            // The runs plugins set: a restore clears them, as what the plugins stored is the backup's then.
            PlannedRuns.TABLE,
        )
        assertEquals("add it to FullBackup.TABLES, or here with why not", made.toSet() - leftOut, FullBackup.tableNames.toSet())
    }

    /** A place under `filesDir`: the source file that names it, and whether it goes to Android's cloud backup and in a transfer to a new phone. */
    private class Folder(val source: String, val path: String?, val toCloud: Boolean, val toNewPhone: Boolean = true)

    /** Where Kolahal keeps files of its own. What is in noBackupFilesDir never leaves the phone, and isn't here. */
    private val folders = listOf(
        Folder("CrashReports.kt", "crash/", toCloud = false, toNewPhone = false),
        Folder("Documents.kt", "editor-drafts/", toCloud = false),
        Folder("FontFiles.kt", "fonts/", toCloud = true),
        Folder("NotifIcons.kt", "notif-icons/", toCloud = false),
        Folder("PluginPack.kt", "plugin-shaders/", toCloud = false),
        // The lists of Get more: files of the folder itself, read again anyway.
        Folder("ScriptCatalog.kt", null, toCloud = true),
        Folder("ShaderImages.kt", "shader-images/", toCloud = false),
        Folder("Shaders.kt", "shaders/", toCloud = true),
        Folder("Themes.kt", "themes/", toCloud = true),
        // Its count of the times the wallpaper stopped, in WallpaperState's folder.
        Folder("WallpaperGuard.kt", "wallpaper/", toCloud = false, toNewPhone = false),
        Folder("WallpaperState.kt", "wallpaper/", toCloud = false, toNewPhone = false),
    )

    /** A new folder under `filesDir` goes to the cloud unless res/xml says otherwise, so each must be in [folders], and the rules must say the same. */
    @Test
    fun everyFolderSaysWhereItGoes() {
        val used = sources.filter { f -> f.readLines().any { Regex("""File\([^)]*\bfilesDir\b""").containsMatchIn(it) || it.trim() == "context.filesDir," } }
        assertEquals("add its folder to the list here, and to res/xml when it stays out", folders.map { it.source }.toSet(), used.map { it.name }.toSet())
        fun out(xml: String, section: String? = null): Set<String> {
            val text = sourceFile("src/main/res/xml/$xml").readText()
            val part = if (section == null) text else text.substringAfter("<$section>").substringBefore("</$section>")
            return Regex("""<exclude domain="file" path="([^"]+)"""").findAll(part).map { it.groupValues[1] }.toSet()
        }
        val notToCloud = folders.filter { !it.toCloud }.map { it.path }.toSet()
        assertEquals(notToCloud, out("data_extraction_rules.xml", "cloud-backup"))
        assertEquals(notToCloud, out("backup_rules.xml"))
        assertEquals(folders.filter { !it.toNewPhone }.map { it.path }.toSet(), out("data_extraction_rules.xml", "device-transfer"))
    }

    /** The plugins' databases are a folder beside kolahal.db, and go where it goes: to a new phone, not to the cloud. */
    @Test
    fun thePluginsDatabasesStayOutOfTheCloud() {
        val rule = """<exclude domain="database" path="plugins" />"""
        val rules = sourceFile("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(rule in rules.substringBefore("</cloud-backup>"))
        assertFalse(rule in rules.substringAfter("<device-transfer>"))
        assertTrue(rule in sourceFile("src/main/res/xml/backup_rules.xml").readText())
    }

    /** A damaged kolahal.db is set aside in a folder beside it, and goes where it goes. */
    @Test
    fun aDamagedDatabaseStaysOutOfTheCloud() {
        val rule = """<exclude domain="database" path="damaged" />"""
        val rules = sourceFile("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(rule in rules.substringBefore("</cloud-backup>"))
        assertFalse(rule in rules.substringAfter("<device-transfer>"))
        assertTrue(rule in sourceFile("src/main/res/xml/backup_rules.xml").readText())
    }

    /** Lab's safety copies are for this phone alone. Android leaves noBackupFilesDir out of the cloud and of a transfer. */
    @Test
    fun theSafetyCopiesStayOnThisPhone() {
        val source = sourceFile("src/main/java/com/mtwabpin/kolahal/data/SafetyCopy.kt").readText()
        assertTrue("private val folder = File(context.noBackupFilesDir, " in source)
        assertEquals("they are only there", 1, Regex("private val folder").findAll(source).count())
    }

    /** What a safety copy leaves out of the key-value rows, said for each scope about this phone. A new one is left out until it is added here. */
    @Test
    fun aSafetyCopyHasWhatTheNewDatabaseCantKnow() {
        assertEquals(setOf(Stores.PLUGIN_FOLDERS, Stores.PLUGIN_FILES), Stores.THIS_PHONE.toSet() - SafetyCopy.LEFT_OUT.toSet())
        assertEquals("the marks of the log, which isn't in it", setOf(Stores.LOG_MARKS), SafetyCopy.LEFT_OUT.toSet() - Stores.THIS_PHONE.toSet())
    }

    /** The shaders plugins brought go where the plugins do: to a new phone, not to the cloud. */
    @Test
    fun thePluginsShadersStayOutOfTheCloud() {
        val rule = """<exclude domain="file" path="plugin-shaders/" />"""
        val rules = sourceFile("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(rule in rules.substringBefore("</cloud-backup>"))
        assertFalse(rule in rules.substringAfter("<device-transfer>"))
        assertTrue(rule in sourceFile("src/main/res/xml/backup_rules.xml").readText())
    }

    @Test
    fun aTransferToANewPhoneLeavesOutWhatStoresSays() {
        assertEquals(
            Stores.PREFS.filter { !it.toNewPhone }.map { it.name }.toSet(),
            excluded("data_extraction_rules.xml", "device-transfer")
        )
    }

    /**
     * What a script's widgets show, and the copy of the placed list, are this phone's. A backup
     * leaves them out, and a new phone clears them: the placed list writes its copy again at start.
     */
    @Test
    fun theWidgetScopesStayOnThisPhone() {
        assertEquals("widget.placed", Stores.WIDGET_PLACED)
        assertEquals(
            emptyList<String>(),
            listOf(
                Stores.WIDGET,
                Stores.WIDGET_META,
                Stores.WIDGET_PLACED
            ) - Stores.THIS_PHONE.toSet()
        )
    }
}
