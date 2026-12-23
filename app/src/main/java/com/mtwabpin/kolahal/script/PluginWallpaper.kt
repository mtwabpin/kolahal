// LAST_UPDATED: [2026-12-23 Wed 12:40]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.mtwabpin.kolahal.control.PictureWallpaper
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.TimeFormats
import java.io.File
import java.time.Instant

/**
 * `wallpaper.set` (`@uses wallpaper`): a picture as the wallpaper of the lock screen, the home screen or both.
 * - Android can't give the old wallpaper back, so only the screen that was asked for is set.
 * - With `home`, the lock screen and the home screen each get a picture of their own, and it is one change.
 * - A run you didn't start can change it once in [EVERY_MS]. The time of the last such change is in the database
 *   ([Stores.WORKER]), as runs are in the `:script` process and end with it.
 * - `wallpaper theme` leaves it alone afterwards: it follows the theme only while the wallpaper is still the one
 *   Kolahal's theme set ([com.mtwabpin.kolahal.control.WallpaperMatch]), and Android gives each a new id.
 */
object PluginWallpaper {
    /** The `@uses` item. */
    const val USES = "wallpaper"

    /** What a run stops with when the permission is off. */
    internal const val OFF = "Changing your wallpaper is off for this plugin"

    /** How long a plugin waits between two changes in runs you didn't start. */
    const val EVERY_MS = 15 * 60_000L

    /** The largest picture that is set: more pixels than that, or a longer side, could take more memory than a phone has. */
    internal const val MAX_PIXELS = 64_000_000L
    internal const val MAX_SIDE = 16_384

    /** The side a picture is decoded at, at most, to see that it is whole enough to show. */
    private const val PROBE_SIDE = 256

    private fun store(context: Context) = KvStore(context, Stores.WORKER)
    private fun key(scriptId: Long) = "wallpaper:$scriptId"

    /** What `opts` of `wallpaper.set` asks for: [where], and with [home] the home screen's own picture, a file as the first is. */
    internal data class Asked(val where: PictureWallpaper.Where, val home: String? = null)

    /** [opts] of `wallpaper.set`: the lock screen when it has no `where`, both with `home`. Anything else in it is an error. */
    internal fun asked(opts: Any?): Asked {
        val given = when (opts) {
            null -> emptyMap<Any?, Any?>()
            is Map<*, *> -> opts
            else -> throw IllegalArgumentException("wallpaper.set: the second value is { where, home }\nSuch as { where = \"both\" }")
        }
        val unknown = given.keys.map { it.toString() }.filter { it != "where" && it != "home" }
        require(unknown.isEmpty()) { "wallpaper.set: no option ${unknown.joinToString()}\nIts options are where and home" }
        val home = given["home"]
        val where = when (val where = given["where"]) {
            null -> if (home != null) PictureWallpaper.Where.BOTH else PictureWallpaper.Where.LOCK
            "lock" -> PictureWallpaper.Where.LOCK
            "home" -> PictureWallpaper.Where.HOME
            "both" -> PictureWallpaper.Where.BOTH
            else -> throw IllegalArgumentException("wallpaper.set: where can't be $where\nIt is \"lock\", \"home\" or \"both\"")
        }
        if (home == null) return Asked(where)
        require(home is String) { "wallpaper.set: home expects a file\nA saved answer's file, or a name in the plugin's folder" }
        require(where == PictureWallpaper.Where.BOTH) { "wallpaper.set: home is the home screen's own picture\nIt goes with where = \"both\", or without where" }
        return Asked(where, home)
    }

    /**
     * Sets the picture in [file] as the wallpaper of [where] for the plugin [scriptId] (null at the prompt), or throws
     * why not. With [home], [file] is the lock screen's and [home] the home screen's: both are checked before either is set,
     * and they count as one change. [started]: you started the run, so it may change the wallpaper as often as it asks.
     */
    @Synchronized
    internal fun set(context: Context, scriptId: Long?, file: File, where: PictureWallpaper.Where, home: File?, started: Boolean, now: TimeFormats.Now) {
        check(file)
        home?.let(::check)
        val wallpapers = WallpaperManager.getInstance(context)
        if (!wallpapers.isWallpaperSupported) throw IllegalStateException("This phone has no wallpaper to change")
        if (!wallpapers.isSetWallpaperAllowed) throw IllegalStateException("This phone doesn't allow a change of the wallpaper\nIts admin may have blocked it")
        val limited = scriptId?.takeIf { !started }
        if (limited != null) tooSoon(last(context, limited), now)?.let { throw IllegalStateException(it) }
        val parts = parts(file, where, home)
        val done = setAll(parts) { (picture, screen) -> PictureWallpaper.set(context, Uri.fromFile(picture), screen) }
        if (done > 0 && limited != null) store(context).set(key(limited), now.ms.toString())
        problem(done, parts.size)?.let { throw IllegalStateException(it) }
    }

    /**
     * What is set, in order. The lock screen's comes first: Android then needn't copy the old wallpaper to the lock screen,
     * as it does when only the home screen's changes.
     */
    internal fun parts(file: File, where: PictureWallpaper.Where, home: File?): List<Pair<File, PictureWallpaper.Where>> =
        if (home == null) listOf(file to where) else listOf(file to PictureWallpaper.Where.LOCK, home to PictureWallpaper.Where.HOME)

    /** Sets [parts] with [set] until one is refused. How many were set. */
    internal fun <T> setAll(parts: List<T>, set: (T) -> Boolean): Int = parts.takeWhile(set).size

    /** What the run stops with when only [done] of [all] pictures were set, or null. Android can't give the first one's old wallpaper back. */
    internal fun problem(done: Int, all: Int): String? = when {
        done == all -> null
        done == 0 -> "The wallpaper couldn't be set\nAndroid refused the picture"
        else -> "Only the lock screen's wallpaper was set\nAndroid refused the home screen's picture"
    }

    private fun last(context: Context, scriptId: Long): Long? = store(context).get(key(scriptId))?.toLongOrNull()

    /**
     * Why a run you didn't start can't change the wallpaper at [now], when the last such change was at [last]: null when
     * it can. A [last] still to come, from before the phone's clock was set back, doesn't count.
     */
    internal fun tooSoon(last: Long?, now: TimeFormats.Now): String? {
        if (last == null || last > now.ms || now.ms - last >= EVERY_MS) return null
        // The minute after, so that it is no longer too soon at the time it says.
        val next = Instant.ofEpochMilli(last + EVERY_MS + 59_999).atZone(now.zone)
        val clock = TimeFormats.clockFormat(now.clock24, now.locale).format(next)
        return "The wallpaper can change again at $clock\nA run you didn't start can change it every 15 minutes"
    }

    /** Throws when [file] isn't a picture that can be set. Its size is read first, so a huge one is never decoded. */
    private fun check(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        sizeProblem(bounds.outWidth, bounds.outHeight)?.let { throw IllegalArgumentException(it) }
        val small = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }
        val picture = BitmapFactory.decodeFile(file.path, small) ?: throw IllegalArgumentException(NOT_A_PICTURE)
        picture.recycle()
    }

    /** Why a picture of [width] by [height] pixels can't be set, or null. Android gives -1 for what isn't a picture. */
    internal fun sizeProblem(width: Int, height: Int): String? = when {
        width <= 0 || height <= 0 -> NOT_A_PICTURE
        width > MAX_SIDE || height > MAX_SIDE || width.toLong() * height > MAX_PIXELS ->
            "The picture is too large: $width by $height pixels\nAt most ${MAX_PIXELS / 1_000_000} megapixels, and $MAX_SIDE a side"

        else -> null
    }

    /** How much smaller to decode a picture of [width] by [height], as a power of two. */
    internal fun sample(width: Int, height: Int): Int {
        var smaller = 1
        while (maxOf(width, height) / smaller > PROBE_SIDE) smaller *= 2
        return smaller
    }

    /** Forgets when the plugin last changed the wallpaper: it was deleted, and another may get its id. */
    internal fun forget(context: Context, scriptId: Long) = store(context).set(key(scriptId), null)

    private const val NOT_A_PICTURE = "The file isn't a picture\nUse a JPEG, PNG or WebP file"
}
