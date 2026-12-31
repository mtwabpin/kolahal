// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A note's words as the Notes screen shows them. A note is one text: its first line is the title,
 * the lines after it the body. `note buy milk` makes a note that is all title.
 */
object NoteText {
    /** [text]'s title (its first line) and body (the rest, without the line break between them). */
    fun split(text: String): Pair<String, String> =
        text.substringBefore('\n') to text.substringAfter('\n', "")

    /** The note's text from the editor's [title] and [body]: one line break between them, none without a body. */
    fun join(title: String, body: String): String = if (body.isEmpty()) title else "$title\n$body"

    /** Whether a note of [title] and [body] has no words: one left so is not kept. */
    fun isBlank(title: CharSequence, body: CharSequence): Boolean = title.isBlank() && body.isBlank()

    /**
     * A row's title: the first line with words, so a note whose title line is empty still shows
     * something, and [preview] the lines after it. A checklist item has its box, ☐ or ☑. A long note
     * isn't read past that line.
     */
    fun rowTitle(text: String): String =
        text.lineSequence().firstOrNull { it.isNotBlank() }?.let(NoteLists::withBoxes)?.trim().orEmpty()

    /**
     * One line of a row's preview: its [words], without a list item's marker. [kind] is the item's
     * kind ([NoteLists.Kind]), null for a plain line; [number] a numbered item's, [checked] whether a
     * checklist item is checked.
     */
    data class PreviewLine(
        val words: String,
        val kind: NoteLists.Kind? = null,
        val number: Int = 0,
        val checked: Boolean = false,
    )

    /** A row's preview: its [lines], and the [rows] each may wrap to. */
    data class Preview(val lines: List<PreviewLine>, val rows: Int)

    /** The most lines a row's preview shows. */
    const val PREVIEW_LINES = 4

    /**
     * What a row shows under its title ([rowTitle]): the lines after it, each list item as an item,
     * up to [max]. Blank lines are left out. A note with more lines than that ends the last one
     * shown with `…`. One or two lines may wrap to two rows each, more lines keep to one row each,
     * so a preview is at most four rows tall. No lines for a title alone. A long note is read only as
     * far as its preview needs.
     */
    fun preview(text: String, max: Int = PREVIEW_LINES): Preview {
        // The title, the lines shown, and one more that says whether there are others.
        val first = text.lineSequence().filter { it.isNotBlank() }.take(max + 2).toList()
        if (first.isEmpty()) return Preview(emptyList(), 0)
        val rest = first.drop(1)
        val shown = rest.take(max).map { line ->
            NoteLists.item(line, 0, line.length)
                ?.let { PreviewLine(line.substring(it.markerEnd).trim(), it.kind, it.number, it.checked) }
                ?: PreviewLine(line.trim())
        }
        val lines = if (rest.size > shown.size && shown.isNotEmpty()) shown.dropLast(1) + shown.last().let { it.copy(words = it.words + "…") } else shown
        return Preview(lines, if (lines.size <= 2) 2 else 1)
    }

    /**
     * When a note was edited, short: the time if it was today (`10:51`), `Yesterday`, the day
     * (`28 Nov`) this year, and with the year before it (`28 Nov 2025`).
     */
    fun date(
        time: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): String {
        val at = Instant.ofEpochMilli(time).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = at.toLocalDate()
        return when {
            day == today -> TimeFormats.clockFormat(clock24, locale).format(at)
            day == today.minusDays(1) -> "Yesterday"
            day.year == today.year -> DateTimeFormatter.ofPattern("d MMM", locale).format(at)
            else -> DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(at)
        }
    }

    /**
     * The notes' order: the pinned ones first, then the most recently edited, the later made first
     * at the same time. Unpinned, a note goes back to its place by its last edit. [byCreated]: the
     * pinned ones first, then the newest made, as scripts' `notes.list` has them.
     */
    fun order(notes: List<Note>, byCreated: Boolean = false): List<Note> =
        notes.sortedWith(
            compareByDescending<Note> { it.pinned }
                .thenByDescending { if (byCreated) it.created else it.updated }
                .thenByDescending { it.id }
        )

    /**
     * A note's row from a backup, as this version stores it.
     * - One from a backup made before 0.5.29 has no edit time (`updated`): it was never edited, so
     *   its edit time is when it was made.
     * - One from a backup made before 1.2.0 has no `pinned`: it isn't pinned (the column's default).
     */
    fun withUpdated(row: Map<*, *>): Map<*, *> {
        val noUpdated = row["updated"] == null && row["created"] != null
        val emptyPinned = "pinned" in row && row["pinned"] == null
        if (!noUpdated && !emptyPinned) return row
        val out = row.toMutableMap()
        if (noUpdated) out["updated"] = row["created"]
        // An empty value would fail the insert: the column's default stands in for it.
        if (emptyPinned) out.remove("pinned")
        return out
    }

    /** The editor's top bar: "Edited 10:51", "Edited yesterday", "Edited 28 Nov". */
    fun edited(
        time: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): String = date(time, now, zone, clock24, locale).let { if (it == "Yesterday") "Edited yesterday" else "Edited $it" }
}
