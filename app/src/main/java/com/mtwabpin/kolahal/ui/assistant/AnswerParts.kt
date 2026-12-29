// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/** A part of a plain answer: prose, a fenced code block or a table. Each is drawn on its own. */
internal sealed interface Part {
    /** Markdown, read as [answerText] reads it. */
    data class Prose(val text: String) : Part

    /** A fenced block's lines as they came: nothing in them is styled. */
    data class Code(val code: String) : Part

    /** A table's rows, its header first, each a list of cells (Markdown within a line). */
    data class Table(val rows: List<List<String>>) : Part
}

/**
 * A plain answer's Markdown, [text], in parts. A fenced code block (three or more ``` or ~~~, closed by
 * the same fence or by the end) and a table (a row of cells between `|`, then a row of dashes with as
 * many cells) are parts of their own. The lines between them are prose, without blank lines at its ends;
 * so are those of a table too large to line up ([linesUp]).
 */
internal fun answerParts(text: String): List<Part> {
    val lines = text.lines()
    val parts = mutableListOf<Part>()
    val prose = mutableListOf<String>()
    fun flush() {
        val kept = prose.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        if (kept.isNotEmpty()) parts += Part.Prose(kept.joinToString("\n"))
        prose.clear()
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val fence = FENCE.find(line)
        if (fence != null) {
            flush()
            val indent = fence.groupValues[1]
            val mark = fence.groupValues[2]
            val code = mutableListOf<String>()
            i++
            while (i < lines.size && !closes(lines[i], mark)) {
                code += lines[i].removePrefix(indent)
                i++
            }
            i++ // The closing fence.
            parts += Part.Code(code.joinToString("\n"))
            continue
        }
        if ('|' in line && i + 1 < lines.size && isSeparator(lines[i + 1], cells(line).size)) {
            val from = i
            val rows = mutableListOf(cells(line))
            i += 2
            while (i < lines.size && '|' in lines[i]) {
                rows += cells(lines[i])
                i++
            }
            if (linesUp(rows)) {
                flush()
                parts += Part.Table(rows)
            } else prose += lines.subList(from, i)
            continue
        }
        prose += line
        i++
    }
    flush()
    return parts
}

/**
 * An opening fence: three or more ``` or ~~~, indented as far as the list item it is in. One of ``` has no
 * other ` on its line: "```npm install```" is code within a line, and opens nothing.
 */
private val FENCE = Regex("^(\\s*)(`{3,}(?=[^`]*$)|~{3,})")

/** A table's cell of dashes, `:` at either end for its alignment. */
private val DASHES = Regex(":?-+:?")

/** The most cells, and the most characters with the spaces between them, that a table lines up. */
private const val TABLE_CELLS = 5_000L
private const val TABLE_CHARACTERS = 500_000L

/**
 * Whether [rows] are few enough to line up. Each row gets as many cells as the longest one, each as wide as
 * its column, so a short answer with one long row, or one long cell, could make a table of millions.
 */
private fun linesUp(rows: List<List<String>>): Boolean {
    val widths = IntArray(rows.maxOf { it.size })
    for (row in rows) row.forEachIndexed { c, cell -> widths[c] = maxOf(widths[c], cell.length) }
    return rows.size * widths.size.toLong() <= TABLE_CELLS && rows.size * widths.sumOf { it + 2L } <= TABLE_CHARACTERS
}

/** A cell's `|`, unless a backslash escapes it. */
private val BAR = Regex("""(?<!\\)\|""")

/** Whether [line] closes a block opened by [mark]: at least as many of its character, and nothing else. */
private fun closes(line: String, mark: String): Boolean {
    val t = line.trim()
    return t.length >= mark.length && t.all { it == mark[0] }
}

/** Whether [line] is the row of dashes under a header of [columns] cells. */
private fun isSeparator(line: String, columns: Int): Boolean =
    '|' in line && cells(line).let { c -> c.size == columns && c.all { DASHES.matches(it) } }

/** A table row's cells: between its `|`, the outer ones optional, each trimmed. */
internal fun cells(line: String): List<String> {
    var t = line.trim()
    if (t.startsWith("|")) t = t.substring(1)
    if (t.endsWith("|") && !t.endsWith("\\|")) t = t.dropLast(1)
    return t.split(BAR).map { it.trim().replace("\\|", "|") }
}

/**
 * [rows] as aligned columns, for a monospace font: each cell as [cell] gives it (Markdown read), padded
 * with spaces to its column's width, two spaces between columns. The header is bold, with a line of `─`
 * under it. A row with fewer cells gets empty ones.
 */
internal fun tableText(rows: List<List<String>>, cell: (String) -> AnnotatedString): AnnotatedString {
    val columns = rows.maxOf { it.size }
    val shown = rows.map { r -> (0 until columns).map { c -> cell(r.getOrElse(c) { "" }) } }
    val widths = (0 until columns).map { c -> shown.maxOf { it[c].length } }
    return buildAnnotatedString {
        shown.forEachIndexed { i, row ->
            if (i > 0) append('\n')
            row.forEachIndexed { c, text ->
                if (c > 0) append("  ")
                if (i == 0) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) } else append(text)
                if (c < columns - 1) append(" ".repeat(widths[c] - text.length))
            }
            if (i == 0) append("\n" + "─".repeat(widths.sum() + 2 * (columns - 1)))
        }
    }
}
