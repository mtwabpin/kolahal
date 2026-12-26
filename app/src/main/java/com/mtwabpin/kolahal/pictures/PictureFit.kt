// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.scale
import com.mtwabpin.kolahal.script.PluginPictures
import java.io.ByteArrayOutputStream

/** Makes a plugin's pictures small enough to share ([PluginPictures.MAX_BYTES], [PluginPictures.MAX_ALL]): as good as fits. */
internal object PictureFit {
    /** The qualities tried, the best first. Text stays sharp in the first ones. */
    private val QUALITIES = listOf(90, 80, 70, 60, 50, 40, 30, 20, 10)

    /** What a picture is made smaller to when even the lowest quality is too large: a scene full of noise. */
    private val SCALES = listOf(1f, 0.75f, 0.5f)

    /** [picture] as a WebP file of at most [most] bytes. Throws when that can't be. */
    fun webp(picture: Bitmap, most: Long = PluginPictures.MAX_BYTES): ByteArray {
        for (scale in SCALES) {
            val drawn = if (scale == 1f) picture else picture.scale((picture.width * scale).toInt(), (picture.height * scale).toInt())
            try {
                for (quality in QUALITIES) {
                    val out = ByteArrayOutputStream()
                    check(drawn.compress(format(), quality, out)) { "the picture couldn't be written" }
                    if (out.size() <= most) return out.toByteArray()
                }
            } finally {
                if (drawn !== picture) drawn.recycle()
            }
        }
        throw IllegalStateException("the picture is over ${most / 1024} KB")
    }

    /**
     * The most bytes one picture may have so that pictures of these [sizes] are at most [all] together, or null when they are
     * already. The small ones keep theirs: only what is over the answer is made smaller.
     */
    fun share(sizes: List<Long>, all: Long = PluginPictures.MAX_ALL): Long? {
        if (sizes.sum() <= all) return null
        var left = all
        sizes.sorted().forEachIndexed { i, size ->
            val each = left / (sizes.size - i)
            if (size > each) return each
            left -= size
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun format() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
}
