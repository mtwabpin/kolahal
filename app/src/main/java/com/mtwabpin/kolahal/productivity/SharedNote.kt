// LAST_UPDATED: [2026-12-18 Fri 16:51]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.documents.TextFiles

/**
 * A note made from text another app shares, or text selected in it and given to Add to Notes
 * ([com.mtwabpin.kolahal.ui.notes.ShareToNotesActivity]): its [text], and whether it was [cut] to
 * [MAX_CHARS].
 */
data class SharedNote(val text: String, val cut: Boolean = false) {
    companion object {
        /**
         * The most characters a shared note keeps. The Notes editor is one text field that lays out
         * the whole text at each key, as the text editor's does: up to this length a key takes less
         * than about a tenth of a second there ([TextFiles.SLOW_FROM]).
         */
        const val MAX_CHARS = TextFiles.SLOW_FROM

        /**
         * The note for [text] and its [subject], or null when neither has words.
         * - The subject is the first line (a shared web page: its title, then its link), on one line,
         *   unless the text already starts with it. A subject alone is the note.
         * - Line breaks become `\n`, as the Notes editor writes them; spaces and blank lines around
         *   the whole are trimmed.
         * - Over [MAX_CHARS] characters the rest is cut, never in the middle of a character.
         */
        fun of(text: CharSequence?, subject: CharSequence? = null): SharedNote? {
            val body = lines(text?.toString().orEmpty()).trim()
            val title = lines(subject?.toString().orEmpty()).replace('\n', ' ').trim()
            val whole = when {
                title.isEmpty() || body.startsWith(title) -> body
                body.isEmpty() -> title
                else -> "$title\n$body"
            }
            if (whole.isEmpty()) return null
            if (whole.length <= MAX_CHARS) return SharedNote(whole)
            // A character outside the BMP is two chars: cut before it, not between them.
            val end = if (Character.isHighSurrogate(whole[MAX_CHARS - 1])) MAX_CHARS - 1 else MAX_CHARS
            return SharedNote(whole.substring(0, end).trimEnd(), cut = true)
        }

        private fun lines(s: String) = s.replace("\r\n", "\n").replace('\r', '\n')
    }
}
