// REVIEWED: no
package com.mtwabpin.kolahal.productivity

/**
 * Lists in a note's body. They stay plain text, so the `note` command, backups, plugins, the log and
 * widgets read them as typed; the Notes editor shows and edits them as lists.
 * - A line that starts `- ` is a bullet, `1. ` (any number) a numbered item, `- [ ] ` a checklist
 *   item and `- [x] ` (or `- [X] `) a checked one. The marker is the start of the line, no space
 *   before it.
 * - Offsets are into the body's text. A line runs from its first character to its `\n` (or the end).
 */
object NoteLists {
    enum class Kind { BULLET, NUMBER, CHECKLIST }

    /**
     * A list item: its line from [start] to [end], its marker from [start] to [markerEnd]. [number]
     * is a numbered item's, [checked] says whether a checklist item is checked.
     */
    data class Item(
        val start: Int,
        val markerEnd: Int,
        val end: Int,
        val kind: Kind,
        val number: Int = 0,
        val checked: Boolean = false,
    )

    /** A body's text after a change, and its selection from [start] to [end]. */
    data class Edit(val text: String, val start: Int, val end: Int = start)

    private const val UNCHECKED = "- [ ] "
    private const val BULLET = "- "

    /** The marker a line of [kind] starts with; [number] for a numbered one. */
    private fun marker(kind: Kind, number: Int): String = when (kind) {
        Kind.BULLET -> BULLET
        Kind.NUMBER -> "$number. "
        Kind.CHECKLIST -> UNCHECKED
    }

    /** The item on the line of [text] from [start] to [end], or null for a plain line. */
    fun item(text: CharSequence, start: Int, end: Int): Item? {
        fun has(marker: String) = end - start >= marker.length && text.regionMatches(start, marker, 0, marker.length)
        if (has(UNCHECKED)) return Item(start, start + UNCHECKED.length, end, Kind.CHECKLIST)
        if (has("- [x] ") || has("- [X] ")) return Item(start, start + UNCHECKED.length, end, Kind.CHECKLIST, checked = true)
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
     * is. Numbers count on from a numbered item just above, or from 1; a checklist item keeps its
     * check. The selection keeps to the same words.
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
            val marker = when {
                off -> ""
                kind == Kind.CHECKLIST && old?.kind == Kind.CHECKLIST -> text.substring(line.first, oldEnd)
                else -> marker(kind, number++)
            }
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
     * the next marker of its kind: `- `, the next number (and the numbers under it count on), or an
     * unchecked `- [ ] `. On an empty item it ends the list instead: the marker and the line break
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

    /** [text] with the checklist item on the line starting at [line] checked, or unchecked when it was. Null for another line. */
    fun toggle(text: String, line: Int): String? {
        val item = item(text, line, lineEnd(text, line))?.takeIf { it.kind == Kind.CHECKLIST } ?: return null
        return text.replaceRange(line + 3, line + 4, if (item.checked) " " else "x")
    }

    /** Whether [text] has a checked checklist item. */
    fun hasChecked(text: CharSequence): Boolean = items(text).any { it.checked }

    /** [text] with every checklist item unchecked, and the lines (counted from 0) that were checked. */
    data class Reset(val text: String, val lines: List<Int>)

    /** Unchecks every checklist item in [text]. The rest of it stays as it is. */
    fun reset(text: String): Reset {
        val out = StringBuilder(text)
        val lines = ArrayList<Int>()
        var line = 0
        var start = 0
        while (start <= text.length) {
            val end = lineEnd(text, start)
            if (item(text, start, end)?.checked == true) {
                out.setCharAt(start + 3, ' ')
                lines += line
            }
            line++
            start = end + 1
        }
        return Reset(out.toString(), lines)
    }

    /** [text] with the checklist items on [lines] (counted from 0) checked: Undo of [reset]. */
    fun check(text: String, lines: Collection<Int>): String {
        val out = StringBuilder(text)
        var line = 0
        var start = 0
        while (start <= text.length) {
            val end = lineEnd(text, start)
            val item = item(text, start, end)
            if (line in lines && item?.kind == Kind.CHECKLIST && !item.checked) out.setCharAt(start + 3, 'x')
            line++
            start = end + 1
        }
        return out.toString()
    }

    /**
     * Undo of [reset] on the body's [text] now: the items it unchecked checked again ([check]). Null
     * when [text] has changed since, as its lines may have moved and other boxes would be checked.
     */
    fun undo(text: String, reset: Reset): String? = if (text == reset.text) check(text, reset.lines) else null

    /** [text] with its checklist markers as ☐ and ☑, for a short look at a note in a list. */
    fun withBoxes(text: String): String = text.lines().joinToString("\n") { line ->
        when (item(line, 0, line.length)?.takeIf { it.kind == Kind.CHECKLIST }?.checked) {
            false -> "☐ " + line.substring(UNCHECKED.length)
            true -> "☑ " + line.substring(UNCHECKED.length)
            null -> line
        }
    }

    /**
     * How the editor shows [text]'s lists. The text it shows is [text] with each [Swap] made, and
     * the ranges are in that text:
     * - A bullet's `-` shows as `•`, and a bullet's or number's space after it as a wider one: same
     *   lengths, so offsets don't move there.
     * - A checklist item's marker shows as one zero-width space, where the editor draws a checkbox
     *   ([boxes]). Its line is a paragraph of its own ([paragraphs]), so it can be taller and start
     *   further in; the line breaks next to it show as zero-width spaces too, as the paragraphs break
     *   the lines there already. When the text ends with an item's line break, one more zero-width
     *   space after it holds the empty last line.
     * - [muted]: the bullets and numbers. [done]: the words of checked items.
     */
    class Look(
        val swaps: List<Swap>,
        val muted: List<IntRange>,
        val paragraphs: List<IntRange>,
        val done: List<IntRange>,
        val boxes: List<Box>,
        private val checklistEnds: IntArray,
    ) {
        /** Where offset [offset] of the text is in the text shown. */
        fun shown(offset: Int): Int {
            // How many markers end at or before it. They are in order, and [look] asks for each item.
            val at = checklistEnds.binarySearch(offset)
            val before = if (at >= 0) at + 1 else -at - 1
            return offset - before * (UNCHECKED.length - 1)
        }
    }

    /** One change from the text to the text shown: from [start] to [end] (in the text) shows as [text]. */
    data class Swap(val start: Int, val end: Int, val text: String)

    /** A checklist item's box: its line's start in the text, its marker's offset in the text shown, its state and words. */
    data class Box(val line: Int, val shown: Int, val checked: Boolean, val words: String)

    /**
     * A key for each checklist item's box, which an item keeps as the text changes: a box whose place in the text
     * moved is the same box, and one that came is new. Items are told by their words from both ends of the list;
     * those between, whose words were typed in, by their order.
     */
    class BoxKeys {
        private var boxes = emptyList<Box>()
        private var keys = emptyList<Int>()
        private var next = 0

        /** The keys of [now], the text's boxes after a change. */
        fun of(now: List<Box>): List<Int> {
            val was = boxes
            val old = keys
            val most = minOf(was.size, now.size)
            var head = 0
            while (head < most && was[head].words == now[head].words) head++
            var tail = 0
            while (tail < most - head && was[was.size - 1 - tail].words == now[now.size - 1 - tail].words) tail++
            boxes = now
            keys = List(now.size) { i ->
                when {
                    i >= now.size - tail -> old[was.size - now.size + i]
                    i < was.size - tail -> old[i]
                    else -> next++
                }
            }
            return keys
        }
    }

    /** Zero-width space: what a checklist marker and the line breaks around its item show as. */
    const val HIDDEN = '\u200B'

    /** [Look] of [text]. */
    fun look(text: String): Look {
        val all = items(text)
        val swaps = ArrayList<Swap>()
        val muted = ArrayList<IntRange>()
        val paragraphs = ArrayList<IntRange>()
        val done = ArrayList<IntRange>()
        val boxes = ArrayList<Box>()
        val ends = all.filter { it.kind == Kind.CHECKLIST }.map { it.markerEnd }.toIntArray()
        val look = Look(swaps, muted, paragraphs, done, boxes, ends)
        var lastBreak = -1
        for (item in all) {
            val s = look.shown(item.start)
            when (item.kind) {
                Kind.BULLET -> {
                    swaps += Swap(item.start, item.markerEnd, "•\u2003")
                    muted += s until s + 1
                }
                Kind.NUMBER -> {
                    swaps += Swap(item.markerEnd - 1, item.markerEnd, "\u2002")
                    muted += s until s + (item.markerEnd - item.start - 1)
                }
                Kind.CHECKLIST -> {
                    if (item.start > 0 && lastBreak != item.start - 1) swaps += Swap(item.start - 1, item.start, HIDDEN.toString())
                    swaps += Swap(item.start, item.markerEnd, HIDDEN.toString())
                    val end = look.shown(item.end)
                    if (item.end < text.length) {
                        swaps += Swap(item.end, item.end + 1, HIDDEN.toString())
                        lastBreak = item.end
                        // A line break that ends the text leaves an empty last line. One more hidden
                        // space after it, outside the item's paragraph, makes that line, so the cursor
                        // after the break shows there and not at the end of the item.
                        if (item.end == text.length - 1) swaps += Swap(text.length, text.length, HIDDEN.toString())
                    }
                    paragraphs += s until end + if (item.end < text.length) 1 else 0
                    if (item.checked && end > s + 1) done += s + 1 until end
                    boxes += Box(item.start, s, item.checked, text.substring(item.markerEnd, item.end))
                }
            }
        }
        return look
    }
}
