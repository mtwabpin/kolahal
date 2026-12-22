// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.data.AutoBackup
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores

/**
 * The folder each plugin has for its files (`@uses files`): one you pick, with one lasting grant for
 * reading and writing ([PluginFiles] is what a run does in it). Main and `:script` processes both read it.
 * - A folder is a row of [Stores.PLUGIN_FOLDERS], by the plugin's id. The database holds it, not a
 *   preferences file, as `:script` reads such a file once and never sees a later change. Android gives
 *   the grant to the app, so both processes have it.
 * - It is in no backup, and goes to no new phone: a grant doesn't move.
 * - A plugin never gets the folder where Kolahal keeps plugins or automatic backups, nor one inside or
 *   around it: a file written there could become a plugin's code or replace a backup ([refusal]). That is
 *   checked when the folder is picked, and again by each run, as those two can be picked later.
 * - Not on the main thread, but for [of], [clear] and [uses]: the others ask the folder's own app.
 */
object PluginFolders {
    /** The `@uses` item. */
    const val USES = "files"

    /** What a run that needs the folder stops with when the permission is off, when there is no folder, and when it can't be opened. */
    internal const val OFF = "Files are off for this plugin"
    internal const val NONE = "This plugin has no folder yet"
    internal const val LOST = "Its folder can't be opened"

    /** What it stops with when Kolahal began to keep plugins or backups there ([refusal]). */
    internal const val UNUSABLE = "Its folder can't be used"

    /** What to do about a folder a plugin can't have, under why. */
    internal const val ANOTHER = "Pick another folder"

    private const val IN_PLUGINS = "Kolahal keeps your plugins there"
    private const val IN_BACKUPS = "Kolahal keeps your backups there"

    /** The keys of Kolahal's own two folders, beside the plugins' ids: a copy for `:script` ([noteOwn]). */
    private const val OWN_PLUGINS = "own.plugins"
    private const val OWN_BACKUPS = "own.backups"

    private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun store(context: Context) = KvStore(context, Stores.PLUGIN_FOLDERS)

    /** The folder of a plugin, as the tree the picker gave, or null while it has none. */
    fun of(context: Context, scriptId: Long): Uri? = store(context).get(scriptId.toString())?.let(Uri::parse)

    /**
     * The folder's name, for the plugin's sheet: `Pictures/Wallhaven` where its path is known, else the
     * name its app gives. Null without a folder, or when it can't be opened: [of] tells the two apart.
     */
    fun name(context: Context, scriptId: Long): String? {
        val tree = of(context, scriptId) ?: return null
        val shown = PluginFiles(context, tree).displayName() ?: return null
        return FolderPlace.of(tree)?.path?.takeIf { it.isNotEmpty() } ?: shown
    }

    /**
     * Makes [tree], which the picker has just given, the plugin's folder: takes the lasting grant, stores it, and
     * lets go of the folder before. Returns null when it is done, or why not, in words for a snackbar.
     */
    fun set(context: Context, scriptId: Long, tree: Uri): String? {
        noteOwn(context)
        near(context, tree)?.let { return it }
        val resolver = context.contentResolver
        // Past its limit, Android drops the app's oldest grant without a word, and that may be the backups' folder.
        val held = resolver.persistedUriPermissions
        if (held.none { it.uri == tree } && held.size >= MOST_GRANTS)
            return "Kolahal can't keep another folder\nAndroid allows an app $MOST_GRANTS files and folders"
        try {
            resolver.takePersistableUriPermission(tree, FLAGS)
        } catch (_: SecurityException) {
            return "Kolahal can't write to this folder\n$ANOTHER"
        }
        val files = PluginFiles(context, tree)
        val why = when {
            ScriptRepository.get(context).byId(scriptId) == null -> "This plugin was deleted"
            !files.canCreate() -> "Kolahal can't write to this folder\n$ANOTHER"
            else -> refusal(context, tree, files)
        }
        if (why != null) {
            // Another plugin, or Kolahal itself, may have had this folder before: then its grant stays.
            Files.releaseFolder(context, tree)
            return why
        }
        val old = of(context, scriptId)
        remember(context, scriptId, tree)
        old?.takeIf { it != tree }?.let { Files.releaseFolder(context, it) }
        return null
    }

    /** Stores [tree] as the plugin's folder and takes no grant: [set] does, and a test's folder has none. */
    @VisibleForTesting
    internal fun remember(context: Context, scriptId: Long, tree: Uri) = store(context).set(scriptId.toString(), tree.toString())

    /** Forgets the plugin's folder, and releases its grant when nothing else uses it. The files stay. */
    fun clear(context: Context, scriptId: Long) {
        val old = of(context, scriptId) ?: return
        store(context).set(scriptId.toString(), null)
        Files.releaseFolder(context, old)
    }

    /** Whether [tree] is the folder of any plugin ([Files.releaseFolder] asks). */
    fun uses(context: Context, tree: Uri): Boolean =
        store(context).all().any { (key, value) -> key.toLongOrNull() != null && value == tree.toString() }

    /** Forgets every plugin's folder: a restored backup replaces the plugins, and each asks for its folder again. */
    internal fun forgetAll(context: Context) =
        store(context).all().keys.mapNotNull { it.toLongOrNull() }.forEach { clear(context, it) }

    /**
     * Copies where Kolahal keeps plugins and automatic backups into the database, where `:script` reads it: that
     * process sees no change of the preferences files they are in. Called when either changes, and by [set], so no
     * plugin has a folder before the copy is there. Main process.
     */
    internal fun noteOwn(context: Context) {
        if (Singleton.inScriptProcess) return
        store(context).setAll(
            mapOf(
                OWN_PLUGINS to ScriptFolder(context).uri?.toString(),
                OWN_BACKUPS to AutoBackup.folder(context)?.toString(),
            )
        )
    }

    /** Kolahal's own folders, each with why a plugin can't have it: from where they are kept, or in `:script` from the copy ([noteOwn]). */
    private fun own(context: Context): List<Pair<Uri, String>> {
        val (plugins, backups) =
            if (Singleton.inScriptProcess) store(context).let { s -> s.get(OWN_PLUGINS)?.let(Uri::parse) to s.get(OWN_BACKUPS)?.let(Uri::parse) }
            else ScriptFolder(context).uri to AutoBackup.folder(context)
        return listOfNotNull(plugins?.let { it to IN_PLUGINS }, backups?.let { it to IN_BACKUPS })
    }

    /**
     * Why a plugin can't have [tree], or null when it can: it is, holds or is inside a folder where Kolahal keeps
     * plugins or backups. [files] is that folder, opened.
     *
     * One folder can come from two apps of Android's (Files' storage and its Downloads), whose addresses may
     * not tell that they are one. So where the addresses don't say, what is in the folder does: the file that
     * Kolahal writes beside the plugins, or a backup.
     */
    internal fun refusal(context: Context, tree: Uri, files: PluginFiles): String? {
        near(context, tree)?.let { return it }
        val unsure = own(context).filter { (own, _) -> !comparable(own, tree) }
        if (unsure.isEmpty()) return null
        val names = files.names()
        return unsure.firstOrNull { (_, why) ->
            if (why == IN_PLUGINS) ScriptFolder.MANIFEST in names else names.any(AutoBackup::isBackup)
        }?.let { "${it.second}\n$ANOTHER" }
    }

    /** [refusal] by the addresses alone. */
    private fun near(context: Context, tree: Uri): String? =
        own(context).firstOrNull { (own, _) -> overlap(context, own, tree) }?.let { "${it.second}\n$ANOTHER" }

    /** Whether the addresses of [a] and [b] tell if one holds the other. */
    private fun comparable(a: Uri, b: Uri): Boolean =
        (FolderPlace.of(a) != null && FolderPlace.of(b) != null) ||
                (a.authority == b.authority && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)

    /** Whether [a] and [b] are one folder, or one is inside the other. */
    private fun overlap(context: Context, a: Uri, b: Uri): Boolean {
        if (a == b) return true
        val one = FolderPlace.of(a)
        val two = FolderPlace.of(b)
        if (one != null && two != null) return one.overlaps(two)
        if (a.authority != b.authority) return false
        val idA = DocumentsContract.getTreeDocumentId(a)
        val idB = DocumentsContract.getTreeDocumentId(b)
        if (idA == idB) return true
        // Another app's ids say nothing of what is inside what, but the app itself knows.
        return holds(context, a, idA, idB) || holds(context, b, idB, idA)
    }

    /** Whether the folder of [tree], with the id [parent], holds the one with the id [child]. False when its app doesn't say. */
    private fun holds(context: Context, tree: Uri, parent: String, child: String): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            DocumentsContract.isChildDocument(
                context.contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, parent),
                DocumentsContract.buildDocumentUriUsingTree(tree, child),
            )
        }.getOrDefault(false)

    /** How many lasting grants Android keeps for an app. */
    private val MOST_GRANTS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 512 else 128
}

/**
 * Where a picked folder is on the phone's storage: the [volume] (`primary`, or a card's id) and the [path] in
 * it, without a slash at either end. Only for the two apps of Android's whose ids say so.
 */
internal data class FolderPlace(val volume: String, val path: String) {
    private val parts get() = path.split('/').filter { it.isNotEmpty() }.map { it.lowercase() }

    /** Whether this folder is [other], or one holds the other. Android's shared storage reads names in any case. */
    fun overlaps(other: FolderPlace): Boolean {
        if (!volume.equals(other.volume, ignoreCase = true)) return false
        val shorter = minOf(parts.size, other.parts.size)
        return parts.take(shorter) == other.parts.take(shorter)
    }

    companion object {
        private const val STORAGE = "com.android.externalstorage.documents"
        private const val DOWNLOADS = "com.android.providers.downloads.documents"
        private val EMULATED = Regex("^/storage/emulated/\\d+(?:/|$)")
        private val CARD = Regex("^/storage/([^/]+)(?:/|$)")

        fun of(tree: Uri): FolderPlace? = runCatching { of(tree.authority, DocumentsContract.getTreeDocumentId(tree)) }.getOrNull()

        /** The place of the folder with the [id] that [authority] gave it, or null when the id doesn't say. */
        fun of(authority: String?, id: String): FolderPlace? = when (authority) {
            STORAGE -> {
                val path = id.substringAfter(':', "").trim('/')
                when (val volume = id.substringBefore(':')) {
                    "" -> null
                    // Documents, which older versions of Android list as a place of its own.
                    "home" -> FolderPlace(PRIMARY, "Documents/$path".trim('/'))
                    else -> FolderPlace(volume, path)
                }
            }

            DOWNLOADS -> if (id == "downloads") FolderPlace(PRIMARY, "Download") else id.removePrefix("raw:").takeIf { it != id }?.let(::ofPath)
            else -> null
        }

        private fun ofPath(path: String): FolderPlace? {
            EMULATED.find(path)?.let { return FolderPlace(PRIMARY, path.substring(it.range.last + 1).trim('/')) }
            return CARD.find(path)?.let { FolderPlace(it.groupValues[1], path.substring(it.range.last + 1).trim('/')) }
        }

        private const val PRIMARY = "primary"
    }
}
