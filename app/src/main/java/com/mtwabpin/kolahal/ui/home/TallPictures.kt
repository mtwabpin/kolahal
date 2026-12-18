// LAST_UPDATED: [2026-12-18 Fri 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import kotlin.math.min
import kotlin.math.roundToInt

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
 * - On a plugin's page, a tall picture shows whole, at the card's width, in slices ([slices]): no
 *   one bitmap is too large to draw.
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

    /** The height of one slice of a tall picture on a page, in decoded pixels: below every phone's largest texture. */
    const val SLICE_PX = 1024

    /** The widest a slice is decoded, in pixels: so one slice is at most 16 MB. */
    const val SLICE_WIDTH_PX = 4096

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

    /**
     * The probe a page's picture that shows whole is decoded for: a square at the card's [widthPx].
     * A picture more than [TALL] widths tall gives its top square, and the page then draws it in
     * slices ([slices]); any other gives the whole picture.
     */
    fun pagePlace(widthPx: Int): PicturePlace = PicturePlace(widthPx.coerceAtLeast(1), widthPx.coerceAtLeast(1), cover = false)

    /** The sample size of a tall picture [w] pixels wide drawn in slices [widthPx] wide: never wider than [SLICE_WIDTH_PX]. */
    fun sliceSample(w: Int, widthPx: Int): Int {
        var s = sampleSize(w, 1, widthPx, Long.MAX_VALUE)
        while (s < MAX_SAMPLE && w / s > SLICE_WIDTH_PX) s *= 2
        return s
    }

    /**
     * The slices of a picture [w] by [h] drawn [widthPx] wide, top to bottom: each [SLICE_PX]
     * decoded rows ([sliceSample]), the last one what is left.
     */
    fun slices(w: Int, h: Int, widthPx: Int): List<PicturePart> {
        if (w <= 0 || h <= 0) return emptyList()
        val rows = SLICE_PX * sliceSample(w, widthPx)
        return (0 until h step rows).map { top -> PicturePart(0, top, w, min(rows, h - top)) }
    }

    /**
     * Where a slice [part] of a picture [w] pixels wide goes when the picture is drawn [drawnPx]
     * wide: its first and its last pixel row plus one. Each slice's top is the one above it's bottom,
     * so they meet with no gap.
     */
    fun sliceRows(part: PicturePart, w: Int, drawnPx: Int): IntRange {
        val k = drawnPx.toDouble() / w.coerceAtLeast(1)
        val top = (part.top * k).roundToInt()
        val bottom = ((part.top + part.height) * k).roundToInt()
        return top until bottom.coerceAtLeast(top + 1)
    }

    /** The height of a picture [w] by [h] drawn [drawnPx] wide, in pixels. */
    fun drawnHeight(w: Int, h: Int, drawnPx: Int): Int = (h.toDouble() * drawnPx / w.coerceAtLeast(1)).roundToInt().coerceAtLeast(1)
}
