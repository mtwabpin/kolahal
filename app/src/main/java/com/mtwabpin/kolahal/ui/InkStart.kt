// LAST_UPDATED: [2026-12-23 Wed 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import kotlin.math.ceil
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/**
 * How far right of its start a line of text [height] px high has its first ink, in px: each font leaves some room before a
 * letter, more in a larger text, so lines of several sizes don't start on one edge by themselves. [draw] draws the text at
 * 0, 0. It is measured on what is drawn, as Android's versions place a letter spacing differently. 0 for a line without ink.
 */
internal fun inkStart(height: Int, draw: (Canvas) -> Unit): Int {
    if (height <= 0) return 0
    // Ink may also start before 0, as a slanted letter's does.
    val before = height / 2
    val width = before + height * 2
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
    try {
        draw(Canvas(bitmap).apply { translate(before.toFloat(), 0f) })
        val column = IntArray(height)
        for (x in 0 until width) {
            bitmap.getPixels(column, 0, 1, x, 0, 1, height)
            if (column.any { it ushr 24 >= INK }) return x - before
        }
        return 0
    } finally {
        bitmap.recycle()
    }
}

/** The least alpha, of 255, that counts as ink: less is a letter's soft edge. */
private const val INK = 64

/** Draws a `Text` with its first line's ink exactly at its start: [modifier] on it, and [read] as its `onTextLayout`. */
internal class InkEdge {
    private var ink by mutableIntStateOf(0)

    val modifier = Modifier.drawWithContent { translate(left = -ink.toFloat()) { this@drawWithContent.drawContent() } }

    val read: (TextLayoutResult) -> Unit = { text ->
        ink = if (text.lineCount == 0 || text.getParagraphDirection(0) == ResolvedTextDirection.Rtl) 0
        else inkStart(ceil(text.getLineBottom(0)).toInt()) { text.multiParagraph.paint(ComposeCanvas(it), Color.Black) }
    }
}

@Composable
internal fun rememberInkEdge(): InkEdge = remember { InkEdge() }
