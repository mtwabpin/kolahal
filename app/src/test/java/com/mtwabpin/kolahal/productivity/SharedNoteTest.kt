// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.documents.TextFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The note Add to Notes makes from another app's text: the subject and the text, trimmed, cut when too long, none when empty. */
class SharedNoteTest {
    @Test
    fun aWebPageIsItsTitleThenItsLink() {
        assertEquals(
            SharedNote("Kolahal: a launcher\nhttps://example.org/kolahal"),
            SharedNote.of("https://example.org/kolahal", "Kolahal: a launcher"),
        )
    }

    @Test
    fun textAloneIsTheNote() {
        assertEquals(SharedNote("buy oat milk"), SharedNote.of("buy oat milk"))
        assertEquals(SharedNote("buy oat milk"), SharedNote.of("buy oat milk", null))
        assertEquals(SharedNote("buy oat milk"), SharedNote.of("buy oat milk", "  "))
    }

    /** An app that puts the subject at the start of the text too: it isn't there twice. */
    @Test
    fun aSubjectTheTextStartsWithIsntRepeated() {
        assertEquals(SharedNote("Groceries\noat milk"), SharedNote.of("Groceries\noat milk", "Groceries"))
        assertEquals(SharedNote("Groceries: oat milk"), SharedNote.of("Groceries: oat milk", "Groceries"))
    }

    @Test
    fun aSubjectAloneIsTheNote() {
        assertEquals(SharedNote("Kolahal"), SharedNote.of(null, "Kolahal"))
        assertEquals(SharedNote("Kolahal"), SharedNote.of(" \n ", "Kolahal"))
    }

    /** The subject is the title, so it stays on one line. */
    @Test
    fun aSubjectOnSeveralLinesIsOneLine() {
        assertEquals(SharedNote("Two lines\nbody"), SharedNote.of("body", "Two\r\nlines"))
    }

    @Test
    fun spacesAndBlankLinesAroundAreTrimmedNotInside() {
        assertEquals(SharedNote("a\n\n  b"), SharedNote.of("\n  \n a\n\n  b \n\n"))
        assertEquals(SharedNote("Title\nlink"), SharedNote.of("  link\n", "  Title "))
    }

    /** Line breaks as the Notes editor writes them, so the first line is the title. */
    @Test
    fun lineBreaksBecomeNewlines() {
        assertEquals(SharedNote("a\nb\nc"), SharedNote.of("a\r\nb\rc"))
    }

    @Test
    fun nothingToSave() {
        assertNull(SharedNote.of(null))
        assertNull(SharedNote.of(""))
        assertNull(SharedNote.of(" \n\t\r\n "))
        assertNull(SharedNote.of(null, null))
        assertNull(SharedNote.of("  ", "\n"))
    }

    @Test
    fun upToTheLimitItIsKeptWhole() {
        val text = "x".repeat(SharedNote.MAX_CHARS)
        val note = SharedNote.of(text)!!
        assertEquals(text, note.text)
        assertFalse(note.cut)
    }

    @Test
    fun pastTheLimitTheRestIsCut() {
        val note = SharedNote.of("x".repeat(SharedNote.MAX_CHARS + 10))!!
        assertEquals(SharedNote.MAX_CHARS, note.text.length)
        assertTrue(note.cut)
        // The subject counts too.
        val titled = SharedNote.of("y".repeat(SharedNote.MAX_CHARS), "Title")!!
        assertTrue(titled.cut)
        assertTrue(titled.text.startsWith("Title\nyyy"))
        assertEquals(SharedNote.MAX_CHARS, titled.text.length)
    }

    /** An emoji is two chars: one at the limit is left out whole, not split in half. */
    @Test
    fun theCutNeverSplitsACharacter() {
        val note = SharedNote.of("x".repeat(SharedNote.MAX_CHARS - 1) + "😀" + "tail")!!
        assertTrue(note.cut)
        assertEquals("x".repeat(SharedNote.MAX_CHARS - 1), note.text)
        assertFalse(Character.isHighSurrogate(note.text.last()))
    }

    private fun file(text: String, name: String? = "Groceries.txt") = SharedNote.ofFile(text.toByteArray(), name)

    /** A shared text file is a note under its name, without the ending. */
    @Test
    fun aFileIsItsNameThenItsText() {
        assertEquals(SharedFile.Note(SharedNote("Groceries\noat milk\neggs")), file("oat milk\r\neggs\r\n"))
        assertEquals(SharedFile.Note(SharedNote("Trip plan\n- pack")), file("- pack", "Trip plan.MD"))
        // What isn't a text file's ending stays, and a file without a name has none.
        assertEquals(SharedFile.Note(SharedNote("notes.2026\noat milk")), file("oat milk", "notes.2026"))
        assertEquals(SharedFile.Note(SharedNote("oat milk")), file("oat milk", null))
    }

    /** A text with a title of its own keeps it: a heading, or the file's name. */
    @Test
    fun aFileWithATitleKeepsIt() {
        assertEquals(SharedFile.Note(SharedNote("# Trip plan\n\nPack")), file("\uFEFF\n# Trip plan\n\nPack\n", "notes.md"))
        assertEquals(SharedFile.Note(SharedNote("Groceries\noat milk")), file("Groceries\noat milk"))
        // A tag, or a number sign alone, is no heading.
        assertEquals(SharedFile.Note(SharedNote("Groceries\n#home eggs")), file("#home eggs"))
    }

    /** What is no text, too large or empty is refused, and says why. */
    @Test
    fun aFileThatCantBeANoteSaysWhy() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        assertEquals(SharedFile.None(SharedFile.NOT_TEXT), SharedNote.ofFile(png, "photo.txt"))
        assertEquals(SharedFile.None(SharedFile.NOT_TEXT), SharedNote.ofFile("ä".toByteArray(Charsets.ISO_8859_1), "old.txt"))
        assertEquals(SharedFile.None(SharedFile.TOO_LARGE), SharedNote.ofFile(ByteArray(TextFiles.MAX_BYTES + 1) { 'x'.code.toByte() }, "log.txt"))
        assertEquals(SharedFile.None(SharedFile.TOO_LARGE), file("\n".repeat(TextFiles.MAX_LINES)))
        // Its name alone is no note.
        assertEquals(SharedFile.None(SharedFile.EMPTY), file(""))
        assertEquals(SharedFile.None(SharedFile.EMPTY), file(" \n\n"))
    }

    /** Longer than a note keeps, but a file the editor would open: cut as a shared text is. */
    @Test
    fun aLongFileIsCut() {
        val read = file("x".repeat(SharedNote.MAX_CHARS + 10)) as SharedFile.Note
        assertTrue(read.note.cut)
        assertEquals(SharedNote.MAX_CHARS, read.note.text.length)
        assertTrue(read.note.text.startsWith("Groceries\nxxx"))
    }

    /** What the cut leaves ends in no spaces. */
    @Test
    fun theCutTextIsTrimmedAtItsEnd() {
        val note = SharedNote.of("x".repeat(SharedNote.MAX_CHARS - 3) + "   more")!!
        assertEquals("x".repeat(SharedNote.MAX_CHARS - 3), note.text)
    }
}
