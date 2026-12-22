// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.control

import android.app.WallpaperManager
import android.content.Context
import android.net.Uri

/**
 * Sets a picture as the phone's wallpaper: for Lab's pictures (ui/wallpaper), and for a plugin's `wallpaper.set`
 * ([com.mtwabpin.kolahal.script.PluginWallpaper]). Not on the main thread.
 */
object PictureWallpaper {
    /** Where [set] puts a picture. */
    enum class Where(val label: String, val flags: Int) {
        HOME("Home screen", WallpaperManager.FLAG_SYSTEM),
        LOCK("Lock screen", WallpaperManager.FLAG_LOCK),
        BOTH("Both", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
    }

    /** Sets the picture at [uri] as the wallpaper of [where]. Android can't give the old one back. Whether it was set. */
    fun set(context: Context, uri: Uri, where: Where): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            WallpaperManager.getInstance(context).setStream(input, null, true, where.flags) != 0
        } ?: false
    }.getOrDefault(false)
}
