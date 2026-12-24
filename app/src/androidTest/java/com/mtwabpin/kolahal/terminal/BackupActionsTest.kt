// LAST_UPDATED: [2026-12-25 Fri 04:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.AutoBackup
import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.ScriptScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Settings' Backup page: a file saved or imported says what it holds, and Back up now asks for a folder or says what is wrong with it. */
@RunWith(AndroidJUnit4::class)
class BackupActionsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val repo = ScriptRepository.get(context)

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()
    private val host = RecordingHost()
    private val scope = CoroutineScope(SupervisorJob())
    private val scripts = ScriptActions(
        context,
        SavedStateHandle(),
        scope,
        MutableStateFlow<List<Script>>(emptyList()),
        host
    )
    private val actions = BackupActions(context, scripts, host)
    private val files = File(context.cacheDir, "backup-actions-test")

    private val autoBackup = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
    private val folderWas = autoBackup.getString("folder", null)
    private val lastWas = autoBackup.getLong("last", 0L)

    @Before
    fun setUp() {
        // No folder chosen and no backup made, whatever this phone had.
        autoBackup.edit(commit = true) { remove("folder"); remove("last") }
    }

    @After
    fun tearDown() {
        scope.cancel()
        listOf("ba-al", "ba-al2", "help").forEach { prefs.setAlias(it, null) }
        listOf("ba-bk", "ba-bk2").forEach { n ->
            repo.byName(n)?.let { ScriptScheduler.cancel(context, it.id); PluginDb.delete(context, it.id); repo.delete(it.id) }
        }
        files.deleteRecursively()
        autoBackup.edit(commit = true) {
            if (folderWas != null) putString("folder", folderWas) else remove("folder")
            if (lastWas > 0) putLong("last", lastWas) else remove("last")
        }
    }

    private fun file(name: String, text: String? = null) =
        File(files.apply { mkdirs() }, name).apply { if (text != null) writeText(text) }

    /** Picks the file at [uri] and answers Restore. */
    private fun restore(uri: Uri) {
        actions.importBackup(uri)
        actions.answer(restore = true)
    }

    /** A folder Kolahal was never given (or has lost): what a picked folder is without its grant. */
    private val ungranted =
        Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AKolahalTestBackups")

    /** Export everything writes the backup to the file picked and says what it holds; nothing picked, nothing happens. */
    @Test
    fun exportSavesTheFileAndSaysWhatItHolds() {
        actions.exportBackup(null)
        assertTrue(host.notices.isEmpty())

        val out = file("kolahal-backup.zip")
        actions.exportBackup(Uri.fromFile(out))
        val text = ZipFile(out).use { zip -> zip.getInputStream(zip.getEntry("kolahal.json")).reader().readText() }
        assertTrue(text, text.startsWith("{") && "\"kolahal\":3" in text)
        assertEquals(
            RecordingHost.Notice(
                "Backup saved\nSettings, apps, ${repo.all().size} plugins, todos, notes, reminders, feeds and the log\nWithout notifications and calls",
                false,
            ),
            host.lastNotice(),
        )
    }

    /** A zip's databases are counted, and one that was left out is named with why, in the line of what was skipped. */
    @Test
    fun importSaysWhatCameOfTheDatabases() {
        val sound = file("sound.db").also { f ->
            SQLiteDatabase.openOrCreateDatabase(f, null).use { it.execSQL("CREATE TABLE t (n INTEGER)") }
        }
        val out = file("databases.zip")
        ZipOutputStream(out.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            add("kolahal.json", """{"kolahal":3,"scripts":[{"name":"ba-bk","lang":"lua","code":"return 1"}]}""".toByteArray())
            add("databases/ba-bk.db", sound.readBytes())
            add("databases/ba-gone.db", sound.readBytes())
        }
        restore(Uri.fromFile(out))
        assertEquals(
            RecordingHost.Notice(
                "Backup imported\n0 settings, 0 aliases, 1 plugin, 1 plugin database\n1 new plugin is off: turn it on in Plugins" +
                        "\nSkipped database of ba-gone (no plugin of that name)",
                false,
            ),
            host.lastNotice(),
        )
    }

    /** Nothing changes until the question is answered with Restore; Cancel, or a second answer, does nothing. */
    @Test
    fun importAsksFirst() {
        val backup = Uri.fromFile(file("settings.json", """{"kolahal":3,"aliases":{"ba-al":"echo a"}}"""))
        actions.importBackup(backup)
        assertEquals(
            "The settings, aliases, plugins and shaders in it replace yours of the same name. This can't be undone.",
            actions.picked.value?.text,
        )
        assertNull(prefs.alias("ba-al"))

        actions.answer(restore = false)
        assertNull(actions.picked.value)
        actions.answer(restore = true)
        assertNull(prefs.alias("ba-al"))
        assertTrue(host.notices.isEmpty())

        restore(backup)
        assertNull(actions.picked.value)
        assertEquals("echo a", prefs.alias("ba-al"))
    }

    /** What Export everything wrote says that it is from now, and that all of it replaces what is here. */
    @Test
    fun anExportSaysItsDayWhenItIsPicked() {
        val out = Uri.fromFile(file("kolahal-backup.zip"))
        actions.exportBackup(out)
        val about = Backup(context).look(out)
        assertTrue(about.full && !about.damaged)
        assertTrue("made ${about.made}", System.currentTimeMillis() - about.made!! in -2_000..60_000)
        actions.importBackup(out)
        val text = actions.picked.value!!.text
        assertTrue(text, text.startsWith("It is from ") && "todos, notes, reminders" in text)
        actions.answer(restore = false)
    }

    /** Importing a settings file says how much came back, and that a new script is off until turned on. */
    @Test
    fun importSaysWhatCameBack() {
        actions.importBackup(null)
        assertTrue(host.notices.isEmpty())

        val backup = file(
            "settings.json",
            """{"kolahal":3,"config":{"theme.name":"amber"},"aliases":{"ba-al":"echo a","ba-al2":"echo b"},""" +
                    """"scripts":[{"name":"ba-bk","lang":"lua","code":"return 1","enabled":true}]}""",
        )
        restore(Uri.fromFile(backup))
        assertEquals(
            RecordingHost.Notice(
                "Backup imported\n1 setting, 2 aliases, 1 plugin\n1 new plugin is off: turn it on in Plugins",
                false
            ),
            host.lastNotice(),
        )
        assertEquals("amber", config[Keys.THEME])
        assertEquals("echo b", prefs.alias("ba-al2"))
        assertFalse(repo.byName("ba-bk")!!.enabled)
        // The scripts list and the command names are read again.
        assertTrue(host.commandList!!.any { it.name == "ba-bk" })
    }

    /**
     * A file that lists one script twice can't switch it on: the second entry finds the first one's
     * code in place, but the script is still new to this phone and stays off until reviewed.
     */
    @Test
    fun aScriptListedTwiceStaysOff() {
        val entry = """{"name":"ba-bk","lang":"lua","code":"return 1","every":30,"enabled":true}"""
        restore(
            Uri.fromFile(
                file(
                    "twice.json",
                    """{"kolahal":3,"scripts":[$entry,$entry]}"""
                )
            )
        )
        assertFalse(repo.byName("ba-bk")!!.enabled)

        // And a script already here, whose code the file changes: off too, however often it's listed.
        repo.setEnabled(repo.byName("ba-bk")!!.id, true)
        val changed = """{"name":"ba-bk","lang":"lua","code":"return 2","enabled":true}"""
        restore(
            Uri.fromFile(
                file(
                    "changed.json",
                    """{"kolahal":3,"scripts":[$changed,$changed]}"""
                )
            )
        )
        assertFalse(repo.byName("ba-bk")!!.enabled)
    }

    /** What an import skipped and the settings from the file worth a look (where searches go) are named. */
    @Test
    fun importNamesWhatItSkippedAndWhatToCheck() {
        val backup = file(
            "settings.json",
            """{"kolahal":3,"config":{"search.url":"https://example.com/?q=%s","no.such.key":"x"},"aliases":{"help":"clear all","ba-fine":"echo hi","ba-calc":"= os.time()"},""" +
                    """"scripts":[{"name":"ba-bk","lang":"lua","code":"return 1"},{"name":"ba-bk2","lang":"js","code":"log(1)"}]}""",
        )
        try {
            restore(Uri.fromFile(backup))
            // An alias that runs code is worth a look too: it may have an app's name.
            assertEquals(
                RecordingHost.Notice(
                    "Backup imported\n1 setting, 2 aliases, 2 plugins\n2 new plugins are off: turn them on in Plugins" +
                            "\nSkipped config no.such.key, alias help (built-in command)" +
                            "\nCheck these from the file: search.url = https://example.com/?q=%s, alias ba-calc = = os.time()",
                    false,
                ),
                host.lastNotice(),
            )
            assertNull(prefs.alias("help"))
        } finally {
            prefs.setAlias("ba-fine", null)
            prefs.setAlias("ba-calc", null)
        }
    }

    /** A command behind a tap on the header, and `t` turned on, are named too. */
    @Test
    fun importNamesAHeaderTapFromTheFile() {
        val backup = file(
            "taps.json",
            """{"kolahal":3,"config":{"header.time.tap":"clear all","commands.on":"t"},"aliases":{"ba-al":"t uname -a"}}""",
        )
        restore(Uri.fromFile(backup))
        assertEquals(
            RecordingHost.Notice(
                "Backup imported\n2 settings, 1 alias, 0 plugins" +
                        "\nCheck these from the file: commands.on = t, header.time.tap = clear all, alias ba-al = t uname -a",
                false,
            ),
            host.lastNotice(),
        )
    }

    /** A backup from a newer Kolahal imports what this version knows, and says the rest was skipped. */
    @Test
    fun aNewerBackupSaysWhatItSkipped() {
        val backup = file(
            "newer.json",
            """{"kolahal":${com.mtwabpin.kolahal.data.Backup.VERSION + 1},"config":{"log.spacing":"20"},"later":{"x":1}}"""
        )
        restore(Uri.fromFile(backup))
        assertEquals(
            RecordingHost.Notice(
                "Backup imported\n1 setting, 0 aliases, 0 plugins\nThis backup is from a newer Kolahal, so what this version doesn't know was skipped",
                false,
            ),
            host.lastNotice(),
        )
    }

    /** A file that isn't a Kolahal backup fails, saying so, and changes nothing: not even a config section it has. */
    @Test
    fun aFileThatIsntABackupSaysSo() {
        restore(Uri.fromFile(file("list.json", "[1, 2]")))
        restore(
            Uri.fromFile(
                file(
                    "other.json",
                    """{"config":{"theme.name":"amber"},"aliases":{"ba-al":"echo a"}}"""
                )
            )
        )
        assertEquals(
            listOf(
                "import" to "not a Kolahal backup",
                "import" to "not a Kolahal backup (missing \"kolahal\")"
            ),
            host.failures.toList(),
        )
        assertNull("nothing to ask", actions.picked.value)
        assertTrue(host.notices.isEmpty())
        assertTrue(config.isDefault(Keys.THEME))
        assertNull(prefs.alias("ba-al"))
    }

    /** Back up now with no folder chosen asks for one first; a picker closed with nothing picked changes nothing. */
    @Test
    fun backUpNowWithNoFolderAsksForOne() {
        assertNull(actions.backupFolderLine())
        actions.backUpNow()
        assertEquals(listOf<UiEvent>(UiEvent.PickBackupFolder), host.events.toList())

        actions.onBackupFolderPicked(null)
        assertNull(AutoBackup.folder(context))
        assertTrue(host.notices.isEmpty())
        assertTrue(host.failures.isEmpty())
    }

    /** A folder picked that Kolahal can't keep: the pick fails, saying why, and no folder is set or backup written. */
    @Test
    fun aFolderThatCantBeKeptChangesNothing() {
        val version = actions.backupVersion.value
        actions.askBackupFolder(thenBackUp = true)
        assertEquals(listOf<UiEvent>(UiEvent.PickBackupFolder), host.events.toList())

        actions.onBackupFolderPicked(ungranted)
        val (label, why) = host.failures.single()
        assertEquals("backup folder", label)
        assertTrue(why, "permission" in why.lowercase())
        assertNull(AutoBackup.folder(context))
        assertNull(AutoBackup.last(context))
        assertEquals(version, actions.backupVersion.value)
        assertTrue(host.notices.isEmpty())
    }

    /** A backup folder Kolahal can no longer write: Settings and Back up now say to pick it again, without asking. */
    @Test
    fun aFolderThatCantBeWrittenSaysToPickItAgain() {
        autoBackup.edit(commit = true) { putString("folder", ungranted.toString()); remove("last") }
        assertEquals("Can't be written: tap to pick it again", actions.backupFolderLine())
        val version = actions.backupVersion.value
        actions.backUpNow()
        assertEquals(
            listOf("backup" to "the backup folder can't be written: run 'backup dir'"),
            host.failures.toList()
        )
        assertTrue(host.events.isEmpty())
        assertNull(AutoBackup.last(context))
        assertEquals(version, actions.backupVersion.value)
    }
}
