// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.mtwabpin.kolahal.data.AutoBackup
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.documents.Documents
import com.mtwabpin.kolahal.script.FolderPlace
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptFolder

/**
 * Lab's Folder access ([com.mtwabpin.kolahal.data.Lab.Feature.FOLDERS]): the folders and files that Kolahal may
 * open again without asking, what uses each, and taking the access away.
 *
 * Android keeps this list, one lasting grant for each folder or file you picked
 * (`ContentResolver.persistedUriPermissions`), so it is read from there and not from what Kolahal stores. A grant
 * that nothing in Kolahal uses any more is on it too.
 */
internal object FolderAccess {
    /** What uses a folder or file. */
    sealed interface Use {
        /** Automatic backups, and Back up now. */
        data object Backups : Use

        /** The folder that plugins and shaders are exported to and imported from. */
        data object Plugins : Use

        /** The folder for the files of the plugin [name]. */
        data class Plugin(val id: Long, val name: String) : Use

        /** A file of the editor's recent list. [unsaved]: it has changes that aren't saved yet. */
        data class Recent(val unsaved: Boolean) : Use
    }

    /**
     * One folder or file: its [name], with its path where that is known; whether Kolahal may only read it
     * ([readOnly]); whether it can still be opened ([opens]); and what uses it.
     */
    data class Grant(
        val uri: Uri,
        val name: String,
        val folder: Boolean,
        val readOnly: Boolean,
        val opens: Boolean,
        val uses: List<Use>,
    )

    /** Every folder and file, by name. It asks the app of each one, so not on the main thread. */
    fun read(context: Context): List<Grant> = context.contentResolver.persistedUriPermissions.map { p ->
        val folder = DocumentsContract.isTreeUri(p.uri)
        val file = runCatching {
            if (folder) DocumentFile.fromTreeUri(context, p.uri) else DocumentFile.fromSingleUri(context, p.uri)
        }.getOrNull()
        val listed = if (folder) null else Documents.listed(context).firstOrNull { it.uri == p.uri.toString() }
        val place = if (folder) FolderPlace.of(p.uri)?.path?.takeIf { it.isNotEmpty() } else null
        Grant(
            p.uri,
            name = place ?: runCatching { file?.name }.getOrNull() ?: listed?.name ?: if (folder) "A folder" else "A file",
            folder = folder,
            readOnly = !p.isWritePermission,
            opens = runCatching { file?.exists() }.getOrNull() == true,
            uses = uses(context, p.uri),
        )
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** What uses [uri] now: several things can use one folder. */
    fun uses(context: Context, uri: Uri): List<Use> = buildList {
        if (AutoBackup.folder(context) == uri) add(Use.Backups)
        if (ScriptFolder(context).uri == uri) add(Use.Plugins)
        if (PluginFolders.uses(context, uri)) ScriptRepository.get(context).all()
            .filter { PluginFolders.of(context, it.id) == uri }
            .forEach { add(Use.Plugin(it.id, it.name)) }
        Documents.listed(context).firstOrNull { it.uri == uri.toString() }?.let { add(Use.Recent(it.unsaved)) }
    }

    /**
     * Gives [uri] back to Android. What uses it forgets it first, so that nothing tries it again and fails:
     * automatic backups are turned off, as they would have nowhere to go. No file is deleted. Not on the main thread.
     */
    fun remove(context: Context, uri: Uri) {
        for (use in uses(context, uri)) when (use) {
            Use.Backups -> {
                Config.get(context).set(Keys.BACKUP_AUTO, "off")
                AutoBackup.clearFolder(context)
            }

            Use.Plugins -> ScriptFolder(context).clearFolder()
            is Use.Plugin -> {
                // Its switch goes off too: turning it on again asks for a folder.
                ScriptRepository.get(context).setAccess(use.id, PluginFolders.USES, false)
                PluginFolders.clear(context, use.id)
            }

            is Use.Recent -> Documents.forget(context, uri.toString())
        }
        // Those released it once nothing else used it. This is for one that nothing used.
        val resolver = context.contentResolver
        if (resolver.persistedUriPermissions.any { it.uri == uri }) resolver.releasePersistableUriPermission(uri, FLAGS)
    }

    /** What the row says uses it, one to a line. */
    fun usedBy(uses: List<Use>): List<String> = uses.map {
        when (it) {
            Use.Backups -> "Backups"
            Use.Plugins -> "Your plugins and shaders, exported and imported"
            is Use.Plugin -> "Files of the plugin ${it.name}"
            is Use.Recent -> if (it.unsaved) "Recent file, with unsaved changes" else "Recent file"
        }
    }.ifEmpty { listOf("Not used") }

    /** What the question before removing [grant] says will change, then that the files stay. */
    fun consequences(grant: Grant): String {
        val changes = grant.uses.map {
            when (it) {
                Use.Backups -> "Automatic backups are turned off. Back up now asks for a folder again."
                Use.Plugins -> "Exporting and importing plugins asks for a folder again."
                is Use.Plugin -> "The plugin ${it.name} can't use its files until you pick a folder for it again."
                is Use.Recent ->
                    if (it.unsaved) "It leaves the recent files. Its unsaved changes are kept, but can't be saved to it."
                    else "It leaves the recent files."
            }
        }.ifEmpty { listOf("Nothing in Kolahal uses it.") }
        return (changes + if (grant.folder) "The files in it aren't deleted." else "The file isn't deleted.").joinToString("\n\n")
    }

    private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
}
