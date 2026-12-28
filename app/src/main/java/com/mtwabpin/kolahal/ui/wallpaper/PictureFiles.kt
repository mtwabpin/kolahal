// LAST_UPDATED: [2026-12-28 Mon 16:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.mtwabpin.kolahal.data.SharedText
import com.mtwabpin.kolahal.pictures.PictureOut
import java.io.OutputStream

/**
 * Shares pictures with other apps ([PictureOut.share]) and with Android's crop-and-set screen, and a text that
 * is too long for a share ([SharedText]), from the app's cache: only the last of each is there. Kept apart from the provider of the full build's updates,
 * which the Play build doesn't have, so both builds have this one.
 */
class PictureProvider : FileProvider()

/**
 * Where Lab's pictures go: the gallery ([save], in Pictures/Kolahal), a file for sharing ([cache]), and the
 * wallpaper ([cropAndSet], or [com.mtwabpin.kolahal.control.PictureWallpaper] where the phone has no screen of its own for it). No permission is
 * needed for any of them on Android 13, which pictures need. Not on the main thread, but for the intents.
 */
object PictureFiles {
    private const val PNG = "image/png"

    /** Writes [bitmap] as a PNG to [out]. */
    private fun write(bitmap: Bitmap, out: OutputStream) {
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IllegalStateException("the picture couldn't be written")
    }

    /**
     * Saves [bitmap] in the gallery as [name] ([PictureOut.save]). Its address, which [delete] takes. Throws when it
     * can't be written; nothing is left behind then.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun save(context: Context, bitmap: Bitmap, name: String): Uri = PictureOut.save(context, name, PNG) { write(bitmap, it) }

    /** Deletes the picture Kolahal saved at [uri] (Undo). Whether it was there to delete. */
    fun delete(context: Context, uri: Uri): Boolean = PictureOut.delete(context, uri)

    /** Writes [bitmap] as [name] in the cache's folder, in place of the one before, and its address for other apps. */
    fun cache(context: Context, bitmap: Bitmap, name: String): Uri = PictureOut.cache(context, name) { write(bitmap, it) }

    /** Offers the picture at [uri] to another app. */
    fun share(uri: Uri): Intent = PictureOut.share(uri, PNG)

    /** Opens the picture at [uri] in the phone's gallery or another viewer. */
    fun open(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, PNG)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Android's own screen that crops the picture at [uri] and sets it as the wallpaper, where it asks home screen,
     * lock screen or both; null where the phone has none.
     */
    fun cropAndSet(context: Context, uri: Uri): Intent? = runCatching {
        WallpaperManager.getInstance(context).getCropAndSetWallpaperIntent(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }.getOrNull()
}
