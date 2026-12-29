// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.ui.home.AppIcons

/**
 * The icons of installed packages, by package and size, as [installedIcon] reads them: Usage's app icons and a card
 * row's `app` draw the same ones, so an icon is read and held once.
 */
private val installedIcons = LruCache<String, ImageBitmap>(64)

/** The app list [installedIcons] were read under. Another list (an app removed, a private space locked) drops them. */
private var readUnder: List<AppEntry>? = null

/** The apps that show now, with the icons kept under another list dropped. */
private fun currentApps(context: Context): List<AppEntry>? {
    val apps = runCatching { AppRepository.get(context).apps.value }.getOrNull()
    synchronized(installedIcons) {
        if (apps !== readUnder) {
            installedIcons.evictAll()
            readUnder = apps
        }
    }
    return apps
}

/** Drops the icons kept for [packages], which were installed or updated ([AppIcons.sync]). */
internal fun dropIcons(packages: Set<String>) =
    installedIcons.snapshot().keys.filter { it.substringBeforeLast('@') in packages }.forEach { installedIcons.remove(it) }

/** The icon [installedIcon] read last for [pkg] at [px] pixels; null where none is kept. It doesn't block. */
internal fun keptIcon(context: Context, pkg: String, px: Int): ImageBitmap? {
    currentApps(context)
    return installedIcons.get("$pkg@$px")
}

/**
 * The icon of the package [pkg] at [px] pixels where Kolahal sees it installed: the app list's icon ([AppIcons], with a
 * work or private space app's badge), the personal app's where several profiles have it ([AppRepository.byPackage]),
 * else Android's icon for the package. Null for a package that isn't installed, or that Kolahal can't see (an app of a
 * locked private space, one hidden by package visibility). One read is kept ([keptIcon]). It blocks: call it off the
 * main thread.
 */
internal fun installedIcon(context: Context, pkg: String, px: Int): ImageBitmap? {
    val key = "$pkg@$px"
    val apps = currentApps(context)
    installedIcons.get(key)?.let { return it }
    val entry = runCatching { AppRepository.get(context).byPackage()[pkg] }.getOrNull()
    val icon = entry?.let { AppIcons.load(context, it, px) }
        ?: runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap() }.getOrNull()
    // Read while the list changed: it may be of an app that no longer shows, so it isn't kept.
    if (icon != null) synchronized(installedIcons) { if (apps === readUnder) installedIcons.put(key, icon) }
    return icon
}
