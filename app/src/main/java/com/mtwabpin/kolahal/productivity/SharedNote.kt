// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.documents.TextFiles

/**
 * A note made from text or a text file another app shares, or text selected in it and given to Add to
 * Notes ([com.mtwabpin.kolahal.ui.notes.ShareToNotesActivity]): its [text], and whether it was [cut] to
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

        /**
         * The note for a text file ([bytes], read up to [TextFiles.MAX_BYTES] and one more) called [name].
         * - Its name without its ending is the first line ("Groceries" for Groceries.txt), unless the text has a
         *   title: a heading ("# Trip"), or the name itself.
         * - It is cut where a shared text is ([of]). A file the text editor wouldn't open is refused: one that is
         *   no UTF-8 text, or is too large.
         */
        fun ofFile(bytes: ByteArray, name: String?): SharedFile = when (val read = TextFiles.decode(bytes)) {
            is TextFiles.Decoded.Refused -> SharedFile.None(if (read.large) SharedFile.TOO_LARGE else SharedFile.NOT_TEXT)
            is TextFiles.Decoded.Text -> {
                val title = name?.replace(ENDING, "").takeUnless { HEADING.containsMatchIn(read.text) }
                val note = if (read.text.isBlank()) null else of(read.text, title)
                if (note == null) SharedFile.None(SharedFile.EMPTY) else SharedFile.Note(note)
            }
        }

        private val ENDING = Regex("""\.(txt|text|md|markdown)$""", RegexOption.IGNORE_CASE)

        /** A Markdown heading as the first line with words. */
        private val HEADING = Regex("""\A\s*#{1,6}[ \t]+\S""")

        private fun lines(s: String) = s.replace("\r\n", "\n").replace('\r', '\n')
    }
}

/** What a shared file gives: its [Note], or [None] and why, in words for the person. */
sealed interface SharedFile {
    data class Note(val note: SharedNote) : SharedFile
    data class None(val why: String) : SharedFile

    companion object {
        const val TOO_LARGE = "The file is too large for a note"
        const val NOT_TEXT = "Couldn't read the file as text"
        const val EMPTY = "The file is empty"
        const val NOT_OPENED = "Couldn't open the file"
    }
}
