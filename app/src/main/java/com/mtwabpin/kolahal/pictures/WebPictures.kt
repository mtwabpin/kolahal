// LAST_UPDATED: [2026-12-28 Mon 16:29]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import android.util.LruCache
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.Net
import com.mtwabpin.kolahal.script.PictureReach
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/**
 * The files of the pictures from the web that Kolahal shows ([com.mtwabpin.kolahal.ui.home.LogImages] draws them), and
 * that a log line's menu saves and shares. Each is downloaded once into the cache directory, as the site gave it.
 * Android may clear that directory: the picture is then downloaded again when it is needed.
 */
object WebPictures {
    /** The most bytes downloaded for one picture. */
    const val MAX_BYTES = 10L * 1024 * 1024

    /** The disk cache is trimmed to this size. The least recently shown images are deleted first. */
    private const val DISK_BYTES = 50L * 1024 * 1024

    /** A link whose download was no picture is tried again after this long, in milliseconds. */
    private const val NOT_PICTURE_MS = 10 * 60_000L

    /**
     * Links whose download was no picture or too large, with the time; and, under [refusedFor]'s key, links refused for one script. A link that could not be
     * fetched (no network) is not here: it is tried again at once, when the network is back.
     */
    private val notPictures = LruCache<String, Long>(64)

    private fun notPicture(key: String): Boolean =
        notPictures.get(key)?.let { System.currentTimeMillis() - it < NOT_PICTURE_MS } == true

    /** The key under which [url] is noted as refused for [script] alone: another script that lists its hosts may still fetch it. */
    private fun refusedFor(script: String, url: String): String = "$script\u0000$url"

    /** Whether [url] gave no picture a short while ago, or was refused for [script]: it is not downloaded again yet. */
    fun resting(url: String, script: String?): Boolean = notPicture(url) || (script != null && notPicture(refusedFor(script, url)))

    /** Notes that what [url] gave is no picture ([resting]). */
    fun noPicture(url: String) {
        notPictures.put(url, System.currentTimeMillis())
    }

    /** Stops a request at any hop that is not https. So a redirect to plain http ends the download. */
    private val httpsHops =
        Net.HopCheck { hop -> if (!hop.url.isHttps) throw IOException("this picture is only fetched over https") }

    /**
     * The cached download of [url], fetching it first if needed. With [httpsOnly], a link that
     * isn't https has no file, and the download stops at a hop that isn't https. A download of more
     * than [maxBytes] stops, and the link is noted in [notPictures].
     *
     * With [script], redirects are followed one hop at a time ([Net.follow]), and every hop is
     * checked first ([PictureReach.check]): the https rule too. A hop that fails the check gives no file, and the
     * link is noted in [notPictures]. A script that is gone, off or without the internet gives no file either, but
     * nothing is noted: switched on again, its pictures load the next time their lines are drawn.
     *
     * This blocks. Call it off the main thread.
     */
    fun file(context: Context, url: String, httpsOnly: Boolean = false, maxBytes: Long = MAX_BYTES, script: String? = null): File? {
        val httpUrl = url.toHttpUrlOrNull()
        if (httpsOnly && httpUrl?.isHttps != true) return null
        val dir = File(context.cacheDir, "log-images").apply { mkdirs() }
        val name = sha256Hex(url.toByteArray())
        val file = File(dir, name)
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        if (httpUrl == null) return null
        // A script's picture: the hosts its `@connects` lists. A script that is gone can't say, and one that is
        // off or has its Internet off may not reach any, so nothing is fetched. Asking costs one small read, so
        // it is asked again each time, and a script switched on again gets its pictures at once.
        val connects = script?.let {
            runCatching { PictureReach.connectsOf(context, it) }.getOrNull() ?: return null
        }
        val tmp = File(dir, "$name.${System.nanoTime()}.part")
        var tooLarge = false
        var refused = false
        val ok = runCatching {
            val request =
                Request.Builder().url(httpUrl).header("User-Agent", Net.USER_AGENT)
                    .apply { if (httpsOnly && connects == null) tag(Net.HopCheck::class.java, httpsHops) }
                    .build()
            val response = if (connects == null) Net.client.newCall(request).execute() else {
                // No longer than one call may take, redirects included.
                val ends = System.currentTimeMillis() + Net.CALL_TIMEOUT_MS
                Net.follow(request, check = { hop ->
                    try {
                        PictureReach.check(hop.url, httpsOnly, connects)
                    } catch (e: PictureReach.Refused) {
                        refused = true
                        throw e
                    }
                }) { hop ->
                    val left = ends - System.currentTimeMillis()
                    if (left <= 0) throw InterruptedIOException("timeout")
                    Net.oneHop.newCall(hop).apply { timeout().timeout(left, TimeUnit.MILLISECONDS) }
                }
            }
            response.use { resp ->
                if (!resp.isSuccessful) return@use false
                // The length the server gives is checked before anything is downloaded.
                val fits = resp.body.contentLength() <= maxBytes &&
                        resp.body.byteStream().use { input ->
                            tmp.outputStream().use { out ->
                                Files.copyLimited(input, out, maxBytes)
                            }
                        }
                if (!fits) tooLarge = true
                fits
            }
        }.getOrDefault(false)
        if (tooLarge) notPictures.put(url, System.currentTimeMillis())
        if (refused && script != null) notPictures.put(refusedFor(script, url), System.currentTimeMillis())
        if (!ok || !tmp.renameTo(file)) {
            tmp.delete()
            return file.takeIf { it.exists() }
        }
        trim(dir)
        return file
    }

    private fun trim(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { f ->
            total += f.length()
            if (total > DISK_BYTES) f.delete()
        }
    }
}

