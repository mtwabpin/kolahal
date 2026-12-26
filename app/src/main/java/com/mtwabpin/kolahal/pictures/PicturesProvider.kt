// LAST_UPDATED: [2026-12-26 Sat 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mtwabpin.kolahal.script.ScriptNames
import java.io.FileNotFoundException
import kotlin.concurrent.thread

/**
 * How a computer sends a plugin to have its pictures made and gets them back, over adb (`tools/pictures.mjs` in kolahal-scripts):
 *
 *     adb exec-in content write --uri content://<package>.pictures/in/<name>.zip < zip
 *     adb exec-out content read --uri content://<package>.pictures/status/<name>
 *     adb exec-out content read --uri content://<package>.pictures/out/<name>.zip > zip
 *
 * Between them `am start` opens [com.mtwabpin.kolahal.ui.pictures.PluginPicturesActivity], where the person at the phone agrees.
 * The manifest keeps it behind `android.permission.DUMP`, which adb's shell has and no app can ask for. Nothing else can be
 * read or written: a path is one of these three, with a plugin's name, and a zip that comes is only kept until it is read
 * ([SamplePlugin.read]).
 */
class PicturesProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val made = MadePictures(requireNotNull(context))
        // Also here: the phone may have slept when the time was up.
        made.deleteOld()
        val path = Path.of(uri.pathSegments) ?: throw FileNotFoundException("$uri: there is nothing here")
        val writes = 'w' in mode
        if (writes != (path.kind == Path.Kind.IN)) throw FileNotFoundException("$uri can't be opened to ${if (writes) "write" else "read"}")
        return when (path.kind) {
            Path.Kind.IN -> ParcelFileDescriptor.open(
                made.sent(path.name),
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
            )

            Path.Kind.OUT -> ParcelFileDescriptor.open(
                made.ready(path.name).also { if (!it.exists()) throw FileNotFoundException("no pictures of ${path.name} were made") },
                ParcelFileDescriptor.MODE_READ_ONLY,
            )

            Path.Kind.STATUS -> text(made.status(path.name).json())
        }
    }

    /** [text] to read. */
    private fun text(text: String): ParcelFileDescriptor {
        val (read, write) = ParcelFileDescriptor.createPipe()
        thread(name = "pictures-status") {
            // Whoever reads may close it early.
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(text.toByteArray()) } }
        }
        return read
    }

    /** What an address here names: `in/<name>.zip`, `status/<name>` or `out/<name>.zip`. */
    internal class Path private constructor(val kind: Kind, val name: String) {
        enum class Kind(val word: String, val ending: String) { IN("in", ".zip"), STATUS("status", ""), OUT("out", ".zip") }

        companion object {
            /** Null for any other address, and for a name no plugin can have: it becomes a file's name. */
            fun of(segments: List<String>): Path? {
                if (segments.size != 2) return null
                val kind = Kind.entries.firstOrNull { it.word == segments[0] && segments[1].endsWith(it.ending) } ?: return null
                val name = segments[1].removeSuffix(kind.ending)
                return if (ScriptNames.NAME.matches(name)) Path(kind, name) else null
            }
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
