// LAST_UPDATED: [2026-12-01 Tue 22:23]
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
     * something, and [preview] the lines after it, on one line each joined by spaces.
     */
    fun rowTitle(text: String): String =
        text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    /** What a row shows under its title ([rowTitle]): the rest of the note, its line breaks as spaces. Empty for a title alone. */
    fun preview(text: String): String {
        val lines = text.lines()
        val first = lines.indexOfFirst { it.isNotBlank() }
        if (first < 0) return ""
        return lines.drop(first + 1).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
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
     * A note's row from a backup, as this version stores it. One from a backup made before 0.5.29
     * has no edit time (`updated`): it was never edited, so its edit time is when it was made.
     */
    fun withUpdated(row: Map<*, *>): Map<*, *> =
        if (row["updated"] != null || row["created"] == null) row
        else row.toMutableMap().apply { put("updated", row["created"]) }

    /** The editor's top bar: "Edited 10:51", "Edited yesterday", "Edited 28 Nov". */
    fun edited(
        time: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): String = date(time, now, zone, clock24, locale).let { if (it == "Yesterday") "Edited yesterday" else "Edited $it" }
}
