// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import com.mtwabpin.kolahal.script.PluginPack
import java.io.File

/**
 * The files that the plugin editor keeps of a plugin's text while it can't be saved, by the plugin's id, so a rename and new
 * code leave them alone. They are in noBackupFilesDir: no backup, cloud backup or transfer to another phone has them.
 * - [unsaved]: what the last save didn't write ([com.mtwabpin.kolahal.terminal.UnsavedTexts]). It goes with the plugin, and comes
 *   back with an Undo ([ScriptRepository.deleteForUndo]).
 * - [drafts]: long texts of a window's saved state ([com.mtwabpin.kolahal.ui.editor.EditorDrafts]). A window that is still open
 *   when its plugin is deleted may need them, so they go when it closes, or at the next start ([sweep]).
 *
 * An id is never given to another plugin.
 *
 * The shader editor keeps what its last save didn't write too ([unsavedShader]), by the shader's name. It goes with the shader
 * ([com.mtwabpin.kolahal.shader.Shaders.remove]).
 */
object EditorTexts {
    private const val UNSAVED = "editor-unsaved"
    private const val DRAFTS = "editor-drafts"
    private const val UNSAVED_SHADERS = "editor-unsaved-shaders"

    /** The id at the start of a file's name: `12.json`, `12.json.part`, `12`. */
    private val ID = Regex("""(\d{1,18})(?:\..*)?""")

    fun unsaved(context: Context, id: Long) = File(context.noBackupFilesDir, "$UNSAVED/$id.json")

    fun unsavedShader(context: Context, name: String) = File(context.noBackupFilesDir, "$UNSAVED_SHADERS/$name.json")

    fun drafts(context: Context, id: Long) = File(context.noBackupFilesDir, "$DRAFTS/$id")

    /** The plugin [id] was deleted. A save of its editor under way ends first ([PluginPack.holding]), and a later one finds no plugin. */
    internal fun delete(context: Context, id: Long) {
        PluginPack.holding { unsaved(context, id).delete() }
    }

    /** What [unsaved] has of the plugin [id], for [putBack], or null for nothing. */
    internal fun take(context: Context, id: Long): String? =
        unsaved(context, id).let { file -> runCatching { if (file.isFile) file.readText() else null }.getOrNull() }

    /** The plugin [id] is there again, so [text], what [take] gave, is too, unless its editor has kept another one since. */
    internal fun putBack(context: Context, id: Long, text: String?) {
        if (text == null) return
        PluginPack.holding { unsaved(context, id).let { if (!it.exists()) runCatching { Saving.file(it, text) } } }
    }

    /**
     * Deletes the files of plugins that are gone. Until 1.17.0 a delete left them. Home calls this in the background as it starts.
     *
     * With kolahal.db set aside as damaged ([DamagedDb.held]), the empty one in its place knows no plugin, and none may go. That
     * is asked after each plugin is looked up, as in [com.mtwabpin.kolahal.script.PluginDb.sweep].
     */
    internal fun sweep(context: Context) {
        val scripts = ScriptRepository.get(context)
        sweep(listOf(UNSAVED, DRAFTS).map { File(context.noBackupFilesDir, it) }) { id ->
            scripts.accessOf(id) != null || DamagedDb.held(context, DamagedDb.MAIN)
        }
    }

    /** Deletes what [folders] have by an id that [stays] says no to. */
    internal fun sweep(folders: List<File>, stays: (Long) -> Boolean) {
        for (file in folders.flatMap { it.listFiles().orEmpty().toList() }) {
            val id = ID.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            PluginPack.holding { if (!stays(id)) file.deleteRecursively() }
        }
    }
}
