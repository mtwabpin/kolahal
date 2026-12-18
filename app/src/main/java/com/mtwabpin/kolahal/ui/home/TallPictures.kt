// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import kotlin.math.min

/**
 * A place a picture is drawn in: [widthPx] by [heightPx], and whether the picture covers it
 * ([cover], a cropped picture) or shows whole in it (fit).
 */
data class PicturePlace(val widthPx: Int, val heightPx: Int, val cover: Boolean) {
    /** What tells two places apart for a decode: their shape and how they show a picture. */
    val key: String
        get() = "${if (cover) 'c' else 'f'}${heightPx.coerceAtLeast(1).toLong() * 1000 / widthPx.coerceAtLeast(1)}"
}

/** A part of a picture, in its own pixels: [width] by [height] from its pixel [left], [top]. */
data class PicturePart(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * The size math for very tall and very wide pictures, such as a long comic (xkcd 3338 is 740 by
 * 12,433 pixels) or an infographic: every place that shows a plugin's or a feed's picture asks here.
 * - A picture far taller than its place shows its top at the place's width, and is decoded so: only
 *   that part ([part]). It is never shrunk to a sliver.
 * - In a place it covers, a picture far wider than the place shows its start, the same way. A
 *   picture that shows whole keeps fitting the width: a strip is a low strip.
 * - Each decode is capped by its pixels ([sampleSize]), so a huge picture takes no more memory than
 *   its place needs.
 */
object TallPictures {
    /**
     * A picture is very tall once it is more than this many times as tall as it is wide, and more
     * than this many times as tall, for its width, as its place is. So a comic of 1:17 shows its top
     * in a 4x2 card, and a portrait photo still shows whole.
     */
    const val TALL = 3

    /** Whether a picture [w] by [h] is very tall for [place]: it shows its top there. */
    fun isTall(w: Int, h: Int, place: PicturePlace): Boolean =
        w > 0 && h > 0 && place.widthPx > 0 && place.heightPx > 0 &&
                h.toLong() > TALL.toLong() * w &&
                h.toLong() * place.widthPx > TALL.toLong() * place.heightPx * w

    /** Whether a picture [w] by [h] is very wide for a [place] it covers: it shows its start there. A picture that shows whole is never. */
    fun isWide(w: Int, h: Int, place: PicturePlace): Boolean =
        place.cover && w > 0 && h > 0 && place.widthPx > 0 && place.heightPx > 0 &&
                w.toLong() > TALL.toLong() * h &&
                w.toLong() * place.heightPx > TALL.toLong() * place.widthPx * h

    /**
     * The part of a picture [w] by [h] that is decoded for [place]: its top, at the place's shape,
     * for a very tall one ([isTall]); its start for a very wide one in a place it covers ([isWide]);
     * null for the whole picture.
     */
    fun part(w: Int, h: Int, place: PicturePlace): PicturePart? = when {
        isTall(w, h, place) ->
            PicturePart(0, 0, w, (w.toLong() * place.heightPx / place.widthPx).toInt().coerceIn(1, h))

        isWide(w, h, place) ->
            PicturePart(0, 0, (h.toLong() * place.widthPx / place.heightPx).toInt().coerceIn(1, w), h)

        else -> null
    }

    /**
     * The sample size for decoding a part [partW] by [partH] for a place [widthPx] wide: the largest
     * power of two that still leaves it at least [widthPx] wide (a small picture is never shrunk), then
     * larger until it has at most [maxPixels] pixels. A huge picture thus costs what its place needs.
     */
    fun sampleSize(partW: Int, partH: Int, widthPx: Int, maxPixels: Long): Int {
        var s = 1
        while (s < MAX_SAMPLE && partW / (s * 2) >= widthPx.coerceAtLeast(1)) s *= 2
        while (s < MAX_SAMPLE && (partW / s).toLong() * (partH / s) > maxPixels) s *= 2
        return s
    }

    /** The largest sample size: 1 of 4096 pixels each way. */
    private const val MAX_SAMPLE = 4096

    /**
     * The place a log line gives a picture that shows its top: the log's [widthPx], and as tall as
     * that width (about as tall as a photo there), never taller than [maxHeightPx].
     */
    fun logPlace(widthPx: Int, maxHeightPx: Int): PicturePlace =
        PicturePlace(widthPx.coerceAtLeast(1), min(widthPx, maxHeightPx).coerceAtLeast(1), cover = false)
}
