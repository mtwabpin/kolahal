// LAST_UPDATED: [2026-12-28 Mon 16:29]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.mtwabpin.kolahal.data.SharedText
import java.io.File
import java.io.OutputStream

/**
 * Gives a picture out of Kolahal: to the phone's gallery ([save], in Pictures/Kolahal) and to another app ([cache], then
 * [share]). A line's picture and one made from a shader both go this way. No permission is needed for any of it, but the
 * gallery needs Android 10. Not on the main thread, but for the intent.
 */
object PictureOut {
    /** The gallery's folder, under Pictures. */
    private const val FOLDER = "Kolahal"

    /** What the notice says once a picture is in the gallery. */
    const val SAVED = "Saved to Pictures/$FOLDER"

    /** The cache's folder that the app's provider shares ([SharedText.authority]). */
    private const val CACHE = "pictures"

    /** The end of a file's name for each kind of picture Android reads. */
    private val ENDS = mapOf(
        "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp",
        "image/avif" to "avif", "image/heif" to "heic", "image/heic" to "heic", "image/bmp" to "bmp", "image/x-ms-bmp" to "bmp",
    )

    /** A part of an address that is a picture's file name: "Arrakis.jpg". */
    private val PICTURE_NAME = Regex("""(.+)\.(jpe?g|png|gif|webp|avif|hei[cf]|bmp|svg)""", RegexOption.IGNORE_CASE)

    /** The kind of the picture in [file] ("image/png"), read from its first bytes; null when it is no picture. */
    fun typeOf(file: File): String? =
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }.outMimeType

    /**
     * A file name for the picture at [url]: its name there, wherever in the address it is
     * ("…/Arrakis.jpg/revision/latest" too), or "Image" when it has none. It ends as [type], what the picture is, says.
     */
    fun nameOf(url: String, type: String): String {
        val parts = runCatching { Uri.parse(url).pathSegments }.getOrNull().orEmpty()
        return nameOf(parts, type)
    }

    internal fun nameOf(parts: List<String>, type: String): String {
        val name = parts.asReversed().firstNotNullOfOrNull { PICTURE_NAME.matchEntire(it) }?.groupValues?.get(1).orEmpty()
        val end = ENDS[type]?.let { ".$it" }.orEmpty()
        return SharedText.safeName(name).ifEmpty { "Image" } + end
    }

    /**
     * Saves what [write] writes, a picture of the kind [type], in the gallery as [name], hidden from other apps while it
     * is written. Its address, which [delete] takes. Throws when it can't be written; nothing is left behind then. The
     * gallery numbers a second one of the same name itself.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun save(context: Context, name: String, type: String, write: (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, type)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IllegalStateException("the gallery refused the picture")
        try {
            (resolver.openOutputStream(uri) ?: throw IllegalStateException("the gallery refused the picture")).use(write)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    /** Deletes the picture Kolahal saved at [uri] (Undo). Whether it was there to delete. */
    fun delete(context: Context, uri: Uri): Boolean = runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    /** Writes a picture as [name] in the cache's folder, in place of the one before, and its address for other apps. */
    fun cache(context: Context, name: String, write: (OutputStream) -> Unit): Uri {
        val dir = File(context.cacheDir, CACHE)
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, name)
        file.outputStream().use(write)
        return FileProvider.getUriForFile(context, SharedText.authority(context), file)
    }

    /** Offers the picture at [uri], of the kind [type], to another app. */
    fun share(uri: Uri, type: String): Intent {
        val send = Intent(Intent.ACTION_SEND).setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }
}
