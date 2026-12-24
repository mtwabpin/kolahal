// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns

/** Storage Access Framework helpers shared by backup, script import/export and folder sync. */
object Files {
    /** Large enough for any script. The limit protects against picking a huge file by mistake. */
    const val MAX_BYTES = 2 * 1024 * 1024

    /** The largest text of a backup allowed. It holds the log, feed items, script stores and an imported font. */
    const val MAX_BACKUP_BYTES = 64 * 1024 * 1024

    fun readText(context: Context, uri: Uri, maxBytes: Int = MAX_BYTES): String {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("can't open the file")
        val out = java.io.ByteArrayOutputStream()
        if (!stream.use {
                copyLimited(
                    it,
                    out,
                    maxBytes.toLong()
                )
            }) throw IllegalStateException("File is larger than ${maxBytes / (1024 * 1024)} MB")
        return out.toString(Charsets.UTF_8.name())
    }

    /**
     * Copies [input] to [out] if it holds at most [max] bytes.
     * Returns false and stops copying when there is more.
     * Used for files, feeds and pictures, because their stated length can be missing or wrong.
     * It has its own loop because InputStream.readNBytes needs API 33.
     */
    fun copyLimited(input: java.io.InputStream, out: java.io.OutputStream, max: Long): Boolean {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return true
            total += n
            if (total > max) return false
            out.write(buffer, 0, n)
        }
    }

    /** The picked file's name as its provider gives it, or null if the provider gives none. */
    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
    }.getOrNull()

    fun writeText(context: Context, uri: Uri, text: String) =
        openToWrite(context, uri).use { it.write(text.toByteArray()) }

    /** Writes what [block] puts out to [uri], and closes it. */
    fun write(context: Context, uri: Uri, block: (java.io.OutputStream) -> Unit) = openToWrite(context, uri).use(block)

    /** Writes [file] to [uri], a part at a time. When this returns, all of it is written and [uri] is closed. */
    fun writeFile(context: Context, uri: Uri, file: java.io.File) = openToWrite(context, uri).use { out ->
        file.inputStream().use { it.copyTo(out, 64 * 1024) }
        out.flush()
        // Onto the disk, where the provider gives a real file. One that passes the bytes on has nothing to sync.
        if (out is java.io.FileOutputStream) runCatching { out.fd.sync() }
        Unit
    }

    /** Some providers reject the truncate mode "wt", so this falls back to "w". */
    private fun openToWrite(context: Context, uri: Uri): java.io.OutputStream {
        val resolver = context.contentResolver
        return runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: throw IllegalStateException("can't write the file")
    }

    /**
     * How many bytes the file at [uri] holds, or null when its provider doesn't say: it passes the bytes on as they
     * come, or reports an empty file.
     */
    fun sizeOf(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    }.getOrNull()?.takeIf { it > 0 }

    /**
     * Releases the grant to [old], a folder picked earlier, unless something still uses it ([inUse]): one
     * folder can have several users, and then they share one grant.
     * Android limits the number of persisted grants per app.
     * Call this after the new folder is saved, or the old one forgotten.
     */
    fun releaseFolder(context: Context, old: Uri) {
        if (inUse(context, old)) return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) }
    }

    /**
     * Whether [folder] is the backup folder, the script folder, or the folder a plugin has for its files. The one
     * place that knows every user of a picked folder: add a new kind of user here.
     */
    internal fun inUse(context: Context, folder: Uri): Boolean =
        folder == com.mtwabpin.kolahal.data.AutoBackup.folder(context) || folder == ScriptFolder(
            context
        ).uri || PluginFolders.uses(context, folder)
}
