// REVIEWED: no
package com.mtwabpin.kolahal.terminal.tty.screens

import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.tty.CellBuffer
import com.mtwabpin.kolahal.terminal.tty.CellStyle
import com.mtwabpin.kolahal.terminal.tty.CellWidth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The time in big digits made of block cells, as tty-clock shows it, with the date under it, in the middle of a grid of
 * [cols] × [rows]. The digits are as big as the grid allows.
 * - Without `clock.24h`, the hours run 1 to 12 with AM or PM beside them.
 * - The digits are centered as they are drawn, so a one-digit hour is in the middle too.
 *
 * The empty log of the TTY style draws with it.
 */
class BigClock(private val cols: Int, private val rows: Int, private val locale: Locale, pattern: String) {
    private val pixelW: Int
    private val pixelH: Int

    /** Whether the grid has room for the smallest digits and the date. */
    val fits: Boolean = width(1) <= cols && DIGIT_ROWS + 2 <= rows
    private val longDate = DateTimeFormatter.ofPattern(pattern, locale)
    private val shortDate = DateTimeFormatter.ofPattern(pattern.replace("EEEE", "EEE").replace("MMMM", "MMM"), locale)

    init {
        // The biggest digits that fit; a pixel is twice as wide as it is tall, since a cell is about
        // twice as tall as it is wide.
        val fit = (3 downTo 1).map { it * 2 to it }
            .firstOrNull { (w, h) -> width(w) <= cols && DIGIT_ROWS * h + 2 <= rows } ?: (1 to 1)
        pixelW = fit.first
        pixelH = fit.second
    }

    /** Clears [grid] and draws [time] on it. */
    fun draw(grid: CellBuffer, time: ZonedDateTime, clock24: Boolean) {
        var hour = time.hour
        val pm = hour >= 12
        if (!clock24) hour = (hour % 12).let { if (it == 0) 12 else it }
        grid.clear()
        val bigWidth = width(pixelW)
        val height = DIGIT_ROWS * pixelH + 2
        val top = ((rows - height) / 2).coerceAtLeast(0)
        // The time is centered as it is drawn: in 12-hour time a one-digit hour leaves out the
        // tens' place, and a 1 has two empty columns on its left.
        val tens = if (clock24 || hour >= 10) hour / 10 else -1
        val skip = (if (tens >= 0) blankColumns(tens) else 4 + blankColumns(hour % 10)) * pixelW
        val drawn = bigWidth - skip
        val left = ((cols - drawn) / 2).coerceAtLeast(0)
        var x = left - skip
        x = digit(grid, tens, x, top)
        x = digit(grid, hour % 10, x, top)
        x = colon(grid, x, top)
        x = digit(grid, time.minute / 10, x, top)
        digit(grid, time.minute % 10, x, top)
        // AM or PM hangs beside the digits, outside their centering, when it would fit beside the
        // widest time too: so it doesn't move to the date line and back as the hour changes.
        val half = if (pm) "PM" else "AM"
        val beside = !clock24 && (cols - bigWidth) / 2 + bigWidth + 1 + half.length <= cols
        if (beside) grid.put(left + drawn + 1, top, half, DATE)
        var date = time.format(longDate)
        if (CellWidth.total(date) > cols) date = time.format(shortDate)
        if (!clock24 && !beside) date = "$half · $date"
        val row = top + DIGIT_ROWS * pixelH + 1
        grid.put(((cols - CellWidth.total(date)) / 2).coerceAtLeast(0), row, date, DATE)
    }

    /** Draws digit [d] (or nothing for -1) with its left edge at [x]; returns where the next one starts. */
    private fun digit(grid: CellBuffer, d: Int, x: Int, top: Int): Int {
        if (d >= 0) {
            val font = FONT[d]
            for (r in 0 until DIGIT_ROWS) for (c in 0 until 3) {
                if (font[r * 3 + c] == '#') {
                    grid.fill(x + c * pixelW, top + r * pixelH, pixelW, pixelH, BLOCK, DIGIT)
                }
            }
        }
        return x + (3 + 1) * pixelW
    }

    /** How many columns on the left of digit [d] have no pixel: two for a 1, none for the others. */
    private fun blankColumns(d: Int): Int {
        val font = FONT[d]
        return (0 until 3).firstOrNull { c -> (0 until DIGIT_ROWS).any { r -> font[r * 3 + c] == '#' } } ?: 3
    }

    private fun colon(grid: CellBuffer, x: Int, top: Int): Int {
        grid.fill(x, top + 1 * pixelH, pixelW, pixelH, BLOCK, DIGIT)
        grid.fill(x, top + 3 * pixelH, pixelW, pixelH, BLOCK, DIGIT)
        return x + (1 + 1) * pixelW
    }

    companion object {
        private const val DIGIT_ROWS = 5
        private const val BLOCK = 0x2588
        private val DIGIT = CellStyle.of(Ink.PROMPT)
        private val DATE = CellStyle.of(Ink.DIM)

        /** Each digit is 3 × 5 pixels, row by row. */
        private val FONT = listOf(
            "#### ## ## ####", "  #  #  #  #  #", "###  #####  ###", "###  ####  ####", "# ## ####  #  #",
            "####  ###  ####", "####  #### ####", "###  #  #  #  #", "#### ##### ####", "#### ####  ####",
        )

        /** Cells across "HH:MM" with pixels [pixelW] cells wide: a gap of one pixel between parts. */
        private fun width(pixelW: Int): Int = (4 * 3 + 1 + 4) * pixelW
    }
}
