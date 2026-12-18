// LAST_UPDATED: [2026-12-18 Fri 16:51]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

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

    /** What the cut leaves ends in no spaces. */
    @Test
    fun theCutTextIsTrimmedAtItsEnd() {
        val note = SharedNote.of("x".repeat(SharedNote.MAX_CHARS - 3) + "   more")!!
        assertEquals("x".repeat(SharedNote.MAX_CHARS - 3), note.text)
    }
}
