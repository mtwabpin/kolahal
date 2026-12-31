// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.net.Uri
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Backup
import com.mtwabpin.kolahal.data.BackupZip
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.terminal.commands.reason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import java.text.DateFormat
import java.util.Date

/** Handles backup files and the folder for automatic backups. The view model holds one as `backupActions`. */
class BackupActions(
    private val context: Context,
    private val scripts: ScriptActions,
    private val host: ScriptActions.Host,
) {
    private fun fileOp(label: String, block: suspend () -> Unit) = host.fileOp(label, block)
    private fun notice(text: String) = host.notice(text)

    fun exportBackup(uri: Uri?) {
        if (uri == null) return
        fileOp("backup") {
            notice(saved(Backup(context).export(uri)))
        }
    }

    /** A backup that was picked and waits for an answer. [text]: from when it is, and what it replaces. */
    class Picked(val uri: Uri, val text: String)

    private val _picked = MutableStateFlow<Picked?>(null)

    /** The backup that Settings asks about, or null. */
    val picked: StateFlow<Picked?> = _picked.asStateFlow()

    /**
     * Reads the picked file and asks before it replaces anything ([picked]): there is no way back from a restore. A file that
     * isn't a backup says so at once.
     */
    fun importBackup(uri: Uri?) {
        if (uri == null) return
        fileOp("import") { _picked.value = Picked(uri, question(Backup(context).look(uri), ::dayAndTime)) }
    }

    /** The answer to [picked]: Restore, or Cancel. A second tap finds nothing to restore. */
    fun answer(restore: Boolean) {
        val picked = _picked.getAndUpdate { null } ?: return
        if (restore) restore(picked.uri)
    }

    private fun restore(uri: Uri) {
        fileOp("import") {
            val r = try {
                Backup(context).import(uri, restarts = true)
            } catch (e: Backup.StoppedPartway) {
                host.notice(
                    "Import stopped partway, restarting\n${e.reason()}\nSome of what was here is replaced\nImport the file again to finish",
                    error = true,
                )
                com.mtwabpin.kolahal.LauncherApp.restart(context, afterMs = 2_000)
                return@fileOp
            }
            AppRepository.get(context).refresh()
            scripts.refreshScriptCaches()
            // What happened first, then one line for each count or note.
            notice(
                listOfNotNull(
                    if (r.full) "Backup imported, restarting to load it all" else "Backup imported",
                    "${count(r.settings, "setting")}, ${count(r.aliases, "alias", "aliases")}, ${count(r.scripts, "plugin")}" +
                            (if (r.shaders > 0) ", ${count(r.shaders, "shader")}" else "") +
                            (if (r.databases > 0) ", ${count(r.databases, "plugin database")}" else "") +
                            if (r.full) ", ${count(r.restored, "saved item")} (todos, notes, reminders, feeds, log…)" else "",
                    when {
                        r.disabled == 1 -> "1 new plugin is off: turn it on in Plugins"
                        r.disabled > 1 -> "${r.disabled} new plugins are off: turn them on in Plugins"
                        else -> null
                    },
                    r.skipped.takeIf { it.isNotEmpty() }?.let { "Skipped ${it.joinToString()}" },
                    r.review.takeIf { it.isNotEmpty() }?.let { "Check these from the file: ${it.joinToString()}" },
                    if (r.damaged) DamagedDb.WITHOUT + (if (DamagedDb.held(context)) "\nImport an older backup to get that back" else "") else null,
                    if (r.newer) "This backup is from a newer Kolahal, so what this version doesn't know was skipped" else null,
                ).joinToString("\n")
            )
            // A full restore replaced the preferences and tables, so every in-memory cache is now stale.
            // Restart the app to load everything again.
            if (r.full) {
                com.mtwabpin.kolahal.LauncherApp.restart(context, afterMs = 2_000)
            }
        }
    }

    private val _backupVersion = MutableStateFlow(0)

    /** Goes up by one when the backup folder changes or a backup is written. Settings uses it to refresh its backup line. */
    val backupVersion: StateFlow<Int> = _backupVersion.asStateFlow()

    @Volatile
    private var backUpOncePicked = false

    fun askBackupFolder(thenBackUp: Boolean) {
        backUpOncePicked = thenBackUp
        host.emit(UiEvent.PickBackupFolder)
    }

    /** Returns the backup folder and the time of the last backup, for Settings. Returns null when no folder is set. */
    fun backupFolderLine(): String? {
        if (com.mtwabpin.kolahal.data.AutoBackup.folder(context) == null) return null
        // The folder is saved, but Kolahal may not be able to open it any more. For example, the backup was
        // restored on another phone, or the folder was deleted. Backups fail until the user picks it again.
        val name = com.mtwabpin.kolahal.data.AutoBackup.folderName(context)
            ?: return "Can't be written: tap to pick it again"
        val last = com.mtwabpin.kolahal.data.AutoBackup.last(context)?.let {
            "last backup " + dayAndTime(it) +
                    if (com.mtwabpin.kolahal.data.AutoBackup.lastIncomplete(context)) ", incomplete" else ""
        }
        return listOfNotNull(name, last ?: "no backup yet").joinToString(" · ")
    }

    fun onBackupFolderPicked(uri: Uri?) {
        val thenBackUp = backUpOncePicked
        backUpOncePicked = false
        if (uri == null) return
        fileOp("setting the backup folder") {
            com.mtwabpin.kolahal.data.AutoBackup.setFolder(context, uri)
            _backupVersion.value++
            notice("Backups now save to ${com.mtwabpin.kolahal.data.AutoBackup.folderName(context) ?: "that folder"}")
            if (thenBackUp) backUp()
        }
    }

    /** Settings' "Back up now": writes today's backup to the folder. If no folder is set, asks for one first. */
    fun backUpNow() {
        if (com.mtwabpin.kolahal.data.AutoBackup.folder(context) == null) return askBackupFolder(
            true
        )
        fileOp("backup") { backUp() }
    }

    private fun backUp() {
        val saved = com.mtwabpin.kolahal.data.AutoBackup.backUp(context)
        _backupVersion.value++
        notice(
            listOfNotNull(
                "Backed up: ${saved.name}",
                "Folder: ${com.mtwabpin.kolahal.data.AutoBackup.folderName(context) ?: "the backup folder"}",
                saved.missing,
            ).joinToString("\n")
        )
    }

    companion object {
        private fun dayAndTime(ms: Long): String =
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

        private fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

        /** What is said of a backup that was written: what it has, and what it is without. */
        internal fun saved(saved: Backup.Exported): String = listOfNotNull(
            "Backup saved",
            "Settings, apps, ${count(saved.plugins, "plugin")}, todos, notes, reminders, feeds and the log",
            when (saved.databases) {
                0 -> null
                1 -> "With the database of 1 plugin"
                else -> "With the databases of ${saved.databases} plugins"
            },
            "Without notifications and calls",
            BackupZip.without(saved.leftOut),
            DamagedDb.WITHOUT.takeIf { saved.damaged },
        ).joinToString("\n")

        /** What the question before a restore says of the backup [about]. [day] writes a time as the user reads it. */
        internal fun question(about: Backup.About, day: (Long) -> String): String = listOfNotNull(
            listOfNotNull(
                about.made?.let { "It is from ${day(it)}." },
                "${DamagedDb.WITHOUT}.".takeIf { about.damaged },
            ).joinToString("\n").ifEmpty { null },
            if (about.full) "The settings, todos, notes, reminders, feeds and log on this phone are replaced by the backup's. " +
                    "So are the plugins, shaders and plugin databases that it has. This can't be undone."
            else "The settings, aliases, plugins and shaders in it replace yours of the same name. This can't be undone.",
        ).joinToString("\n\n")
    }
}
