// LAST_UPDATED: [2026-12-11 Fri 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

/**
 * Lists in a note's body. They stay plain text, so the `note` command, backups, plugins, the log and
 * widgets read them as typed; the Notes editor shows and edits them as lists.
 * - A line that starts `- ` is a bullet and `1. ` (any number) a numbered item. The marker is the
 *   start of the line, no space before it.
 * - Offsets are into the body's text. A line runs from its first character to its `\n` (or the end).
 */
object NoteLists {
    enum class Kind { BULLET, NUMBER }

    /**
     * A list item: its line from [start] to [end], its marker from [start] to [markerEnd]. [number]
     * is a numbered item's.
     */
    data class Item(
        val start: Int,
        val markerEnd: Int,
        val end: Int,
        val kind: Kind,
        val number: Int = 0,
    )

    /** A body's text after a change, and its selection from [start] to [end]. */
    data class Edit(val text: String, val start: Int, val end: Int = start)

    private const val BULLET = "- "

    /** The marker a line of [kind] starts with; [number] for a numbered one. */
    private fun marker(kind: Kind, number: Int): String = when (kind) {
        Kind.BULLET -> BULLET
        Kind.NUMBER -> "$number. "
    }

    /** The item on the line of [text] from [start] to [end], or null for a plain line. */
    fun item(text: CharSequence, start: Int, end: Int): Item? {
        fun has(marker: String) = end - start >= marker.length && text.regionMatches(start, marker, 0, marker.length)
        if (has(BULLET)) return Item(start, start + BULLET.length, end, Kind.BULLET)
        var i = start
        while (i < end && i - start < 9 && text[i] in '0'..'9') i++
        if (i == start || end - i < 2 || text[i] != '.' || text[i + 1] != ' ') return null
        return Item(start, i + 2, end, Kind.NUMBER, number = text.substring(start, i).toInt())
    }

    /** Where the line [offset] is on starts. */
    fun lineStart(text: CharSequence, offset: Int): Int = text.lastIndexOf('\n', offset - 1) + 1

    /** Where the line [offset] is on ends: at its `\n`, or the end of [text]. */
    fun lineEnd(text: CharSequence, offset: Int): Int = text.indexOf('\n', offset).let { if (it < 0) text.length else it }

    /** The item on the line [offset] is on, if that line is one. */
    fun itemAt(text: CharSequence, offset: Int): Item? {
        val start = lineStart(text, offset)
        return item(text, start, lineEnd(text, start))
    }

    /** Every item in [text], in order. */
    fun items(text: CharSequence): List<Item> {
        val found = ArrayList<Item>()
        var start = 0
        while (start <= text.length) {
            val end = lineEnd(text, start)
            item(text, start, end)?.let(found::add)
            start = end + 1
        }
        return found
    }

    /**
     * The lines a selection from [start] to [end] covers, as ranges of their text. A selection that
     * ends at the start of a line doesn't take that line.
     */
    private fun lines(text: CharSequence, start: Int, end: Int): List<IntRange> {
        val last = if (end > start && end == lineStart(text, end)) end - 1 else end
        val found = ArrayList<IntRange>()
        var s = lineStart(text, start)
        while (true) {
            val e = lineEnd(text, s)
            found += s until e
            if (e >= last || e >= text.length) break
            s = e + 1
        }
        return found
    }

    /** The lines that a kind is given to: the one line, or of several those with words. */
    private fun chosen(text: CharSequence, start: Int, end: Int): List<IntRange> {
        val all = lines(text, start, end)
        return if (all.size == 1) all else all.filter { r -> r.any { !text[it].isWhitespace() } }
    }

    /** The kind of list the selection from [start] to [end] is in: the one every line of it has, or null. */
    fun kindAt(text: CharSequence, start: Int, end: Int = start): Kind? {
        val kinds = chosen(text, start, end).map { item(text, it.first, it.last + 1)?.kind }.distinct()
        return kinds.singleOrNull()
    }

    /**
     * Turns the lines of a selection from [start] to [end] into items of [kind], or back into plain
     * lines when every one of them is of that kind already. A blank line among several stays as it
     * is. Numbers count on from a numbered item just above, or from 1. The selection keeps to the same words.
     */
    fun convert(text: String, start: Int, end: Int, kind: Kind): Edit {
        val chosen = chosen(text, start, end)
        val off = kindAt(text, start, end) == kind
        var number = chosen.firstOrNull()?.first?.takeIf { it > 0 }
            ?.let { itemAt(text, it - 1) }?.takeIf { it.kind == Kind.NUMBER }?.number?.plus(1) ?: 1

        // Each line changed: where it starts, where its old marker ends, and its marker now.
        data class Change(val start: Int, val markerEnd: Int, val marker: String)
        val changes = chosen.map { line ->
            val old = item(text, line.first, line.last + 1)
            val oldEnd = old?.markerEnd ?: line.first
            val marker = if (off) "" else marker(kind, number++)
            Change(line.first, oldEnd, marker)
        }
        val out = StringBuilder()
        var at = 0
        for (c in changes) {
            out.append(text, at, c.start).append(c.marker)
            at = c.markerEnd
        }
        out.append(text, at, text.length)

        fun map(p: Int): Int {
            var shift = 0
            for (c in changes) {
                if (p < c.start) break
                if (p <= c.markerEnd) return c.start + shift + c.marker.length
                shift += c.marker.length - (c.markerEnd - c.start)
            }
            return p + shift
        }
        return Edit(out.toString(), map(start), map(end))
    }

    /**
     * Enter: [text] with a line break just typed at [newline]. After a list item the next line gets
     * the next marker of its kind: `- `, or the next number (and the numbers under it count on). On an empty item it ends the list instead: the marker and the line break
     * go. Null after a plain line.
     */
    fun enter(text: String, newline: Int): Edit? {
        val start = lineStart(text, newline)
        val item = item(text, start, newline) ?: return null
        val restEnd = lineEnd(text, newline + 1)
        if (item.markerEnd == newline && restEnd == newline + 1) {
            return Edit(text.removeRange(start, newline + 1), start)
        }
        val marker = marker(item.kind, item.number + 1)
        val cursor = newline + 1 + marker.length
        val out = text.substring(0, newline + 1) + marker + text.substring(newline + 1)
        return Edit(if (item.kind == Kind.NUMBER) renumber(out, cursor, item.number + 2) else out, cursor)
    }

    /** The numbered items right after the line [offset] is on, numbered on from [next]. */
    private fun renumber(text: String, offset: Int, next: Int): String {
        val out = StringBuilder(text)
        var n = next
        var start = lineEnd(text, offset) + 1
        while (start <= out.length) {
            val item = item(out, start, lineEnd(out, start))?.takeIf { it.kind == Kind.NUMBER } ?: break
            val marker = marker(Kind.NUMBER, n++)
            out.replace(item.start, item.markerEnd, marker)
            start = lineEnd(out, start) + 1
        }
        return out.toString()
    }

    /**
     * Backspace with the cursor at [cursor], just after an item's marker: the marker goes and the
     * line stays, as plain text. Null anywhere else.
     */
    fun backspace(text: String, cursor: Int): Edit? {
        val item = itemAt(text, cursor)?.takeIf { it.markerEnd == cursor } ?: return null
        return Edit(text.removeRange(item.start, item.markerEnd), item.start)
    }

    /**
     * Where a cursor put at [cursor] goes so that it is never in a marker or before it, where typing
     * would break the item: just after the marker, or, coming from there ([from]), to the end of the
     * line above. Null when it can stay.
     */
    fun snap(text: CharSequence, cursor: Int, from: Int?): Int? {
        val item = itemAt(text, cursor) ?: return null
        if (cursor >= item.markerEnd) return null
        return if (from == item.markerEnd && item.start > 0) item.start - 1 else item.markerEnd
    }

    /**
     * How the editor shows [text]'s lists. The text it shows is [text] with each [Swap] made, and
     * [muted] (the bullets and numbers) is in that text: a bullet's `-` shows as `•`, and a bullet's
     * or number's space after it as a wider one. The lengths stay, so offsets don't move.
     */
    class Look(val swaps: List<Swap>, val muted: List<IntRange>)

    /** One change from the text to the text shown: from [start] to [end] (in the text) shows as [text]. */
    data class Swap(val start: Int, val end: Int, val text: String)

    /** [Look] of [text]. */
    fun look(text: String): Look {
        val swaps = ArrayList<Swap>()
        val muted = ArrayList<IntRange>()
        for (item in items(text)) {
            when (item.kind) {
                Kind.BULLET -> {
                    swaps += Swap(item.start, item.markerEnd, "•\u2003")
                    muted += item.start until item.start + 1
                }
                Kind.NUMBER -> {
                    swaps += Swap(item.markerEnd - 1, item.markerEnd, "\u2002")
                    muted += item.start until item.markerEnd - 1
                }
            }
        }
        return Look(swaps, muted)
    }
}
