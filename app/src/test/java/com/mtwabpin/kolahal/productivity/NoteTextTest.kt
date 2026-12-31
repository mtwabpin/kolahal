// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** A note's title and body, its row on the Notes screen, the time it shows, and a backup's row. */
class NoteTextTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private val now = at(2026, 12, 1, 18, 30)
    private fun date(time: Long, clock24: Boolean = true) =
        NoteText.date(time, now, zone, clock24, Locale.UK)

    @Test
    fun theFirstLineIsTheTitleAndTheRestTheBody() {
        assertEquals("Groceries" to "oat milk\neggs", NoteText.split("Groceries\noat milk\neggs"))
        // `note buy milk`: all title.
        assertEquals("buy milk" to "", NoteText.split("buy milk"))
        assertEquals("" to "", NoteText.split(""))
        // An empty first line keeps the body as it is, blank lines too.
        assertEquals("" to "body\n\nmore", NoteText.split("\nbody\n\nmore"))
    }

    @Test
    fun joiningPutsOneLineBreakBetweenTitleAndBody() {
        assertEquals("Groceries\noat milk", NoteText.join("Groceries", "oat milk"))
        assertEquals("buy milk", NoteText.join("buy milk", ""))
        assertEquals("\nbody", NoteText.join("", "body"))
        // A split note joins back to the same text.
        for (text in listOf("a", "a\nb", "a\n\nb\n", "\nb")) {
            val (title, body) = NoteText.split(text)
            assertEquals(text, NoteText.join(title, body))
        }
        // A title with an empty body after it keeps no line break.
        assertEquals("title", NoteText.join(NoteText.split("title\n").first, NoteText.split("title\n").second))
    }

    @Test
    fun aNoteWithNoWordsIsBlank() {
        assertTrue(NoteText.isBlank("", ""))
        assertTrue(NoteText.isBlank("  ", "\n\n "))
        assertFalse(NoteText.isBlank("", "x"))
        assertFalse(NoteText.isBlank("x", ""))
    }

    private fun plain(vararg words: String) = words.map { NoteText.PreviewLine(it) }

    @Test
    fun aRowShowsTheFirstLineWithWordsAndTheRestUnderIt() {
        assertEquals("Groceries", NoteText.rowTitle("Groceries\noat milk\neggs"))
        assertEquals(plain("oat milk", "eggs"), NoteText.preview("Groceries\noat milk\n\neggs").lines)
        assertEquals("buy milk", NoteText.rowTitle("buy milk"))
        assertEquals(emptyList<NoteText.PreviewLine>(), NoteText.preview("buy milk").lines)
        // An empty title line: the body's first line stands in.
        assertEquals("body", NoteText.rowTitle("\n  body\nmore"))
        assertEquals(plain("more"), NoteText.preview("\n  body\nmore").lines)
        assertEquals("", NoteText.rowTitle(""))
        assertEquals(emptyList<NoteText.PreviewLine>(), NoteText.preview("").lines)
    }

    @Test
    fun aChecklistItemAsATitleHasItsBox() {
        assertEquals("☐ oat milk", NoteText.rowTitle("- [ ] oat milk\n- [x] eggs"))
        assertEquals("☑ eggs", NoteText.rowTitle("\n- [x] eggs\n- [ ] oat milk"))
        assertEquals("- bread", NoteText.rowTitle("- bread"))
    }

    /**
     * A row is drawn often, and a note may hold 150,000 characters: its title and preview are those of its first lines, and
     * come without a look at the rest. Reading all of it 100,000 times would take minutes.
     */
    @Test(timeout = 20_000)
    fun aLongNotesRowReadsOnlyItsFirstLines() {
        val top = "- [ ] Plan\na\n\nb\nc\nd\n"
        val long = top + "one more line\n".repeat(10_700)
        repeat(100_000) {
            NoteText.rowTitle(long)
            NoteText.preview(long)
        }
        assertEquals("☐ Plan", NoteText.rowTitle(long))
        assertEquals(NoteText.Preview(plain("a", "b", "c", "d…"), 1), NoteText.preview(long))
    }

    @Test
    fun aPreviewShowsListItemsByKindWithoutTheirMarkers() {
        val lines = NoteText.preview("Plan\n- [ ] oat milk\n- [x] eggs\n- bread\n3. call").lines
        assertEquals(
            listOf(
                NoteText.PreviewLine("oat milk", NoteLists.Kind.CHECKLIST),
                NoteText.PreviewLine("eggs", NoteLists.Kind.CHECKLIST, checked = true),
                NoteText.PreviewLine("bread", NoteLists.Kind.BULLET),
                NoteText.PreviewLine("call", NoteLists.Kind.NUMBER, number = 3),
            ),
            lines,
        )
    }

    @Test
    fun aPreviewSkipsBlankLinesAndEndsWithAnEllipsisPastItsLimit() {
        assertEquals(plain("a", "b"), NoteText.preview("T\n\n  \na\n\nb\n").lines)
        // Four lines shown, the last ending in … as there is more.
        val long = NoteText.preview("T\na\nb\n- c\nd\ne")
        assertEquals(plain("a", "b") + NoteText.PreviewLine("c", NoteLists.Kind.BULLET) + plain("d…"), long.lines)
        // Exactly four: nothing more, no ….
        assertEquals(plain("a", "b", "c", "d"), NoteText.preview("T\na\nb\nc\nd").lines)
        assertEquals(NoteText.PREVIEW_LINES, long.lines.size)
    }

    @Test
    fun oneOrTwoLinesWrapToTwoRowsMoreKeepToOne() {
        assertEquals(2, NoteText.preview("T\na long line").rows)
        assertEquals(2, NoteText.preview("T\na\nb").rows)
        assertEquals(1, NoteText.preview("T\na\nb\nc").rows)
        assertEquals(1, NoteText.preview("T\na\nb\nc\nd\ne").rows)
    }

    @Test
    fun theDateIsTheTimeTodayYesterdayOrTheDay() {
        assertEquals("10:51", date(at(2026, 12, 1, 10, 51)))
        assertEquals("10:51 am", date(at(2026, 12, 1, 10, 51), clock24 = false).lowercase())
        assertEquals("00:05", date(at(2026, 12, 1, 0, 5)))
        assertEquals("Yesterday", date(at(2026, 11, 30, 23, 59)))
        assertEquals("28 Nov", date(at(2026, 11, 28, 9, 0)))
        assertEquals("2 Jan", date(at(2026, 1, 2, 9, 0)))
        // Another year says which.
        assertEquals("28 Nov 2025", date(at(2025, 11, 28, 9, 0)))
    }

    @Test
    fun theEditorSaysWhenTheNoteWasEdited() {
        fun edited(time: Long) = NoteText.edited(time, now, zone, true, Locale.UK)
        assertEquals("Edited 10:51", edited(at(2026, 12, 1, 10, 51)))
        assertEquals("Edited yesterday", edited(at(2026, 11, 30, 8, 0)))
        assertEquals("Edited 28 Nov", edited(at(2026, 11, 28, 8, 0)))
    }

    /** A backup from before the edit time: its notes were never edited, so they were last edited when made. */
    @Test
    fun anOlderBackupsNoteGetsItsMadeTimeAsItsEditTime() {
        val old = mapOf("id" to 3L, "text" to "gate code", "created" to 1_700_000_000_000L)
        assertEquals(old + ("updated" to 1_700_000_000_000L), NoteText.withUpdated(old))
        val edited = old + ("updated" to 1_800_000_000_000L)
        assertSame(edited, NoteText.withUpdated(edited))
        // A row without a made time is left for the import to judge.
        val odd = mapOf("id" to 3L, "text" to "x")
        assertSame(odd, NoteText.withUpdated(odd))
    }

    /** A backup made before pins has no `pinned`: the column's default stands in. An empty one is left out too. */
    @Test
    fun aBackupsNoteWithoutAPinIsntPinned() {
        val old = mapOf("id" to 3L, "text" to "gate code", "created" to 1L, "updated" to 2L)
        assertSame(old, NoteText.withUpdated(old))
        val pinned = old + ("pinned" to 1L)
        assertSame(pinned, NoteText.withUpdated(pinned))
        assertEquals(old, NoteText.withUpdated(old + ("pinned" to null)))
    }

    private fun note(id: Long, updated: Long, pinned: Boolean = false, created: Long = id) =
        Note(id, "note $id", created, updated, pinned)

    /** Pinned notes come first, the most recently edited of them first; then the others by their last edit. */
    @Test
    fun pinnedNotesComeFirstThenByLastEdit() {
        val a = note(1, updated = 100)
        val b = note(2, updated = 300)
        val c = note(3, updated = 200, pinned = true)
        val d = note(4, updated = 50, pinned = true)
        assertEquals(listOf(3L, 4L, 2L, 1L), NoteText.order(listOf(a, b, c, d)).map { it.id })
        // At the same time, the later made first.
        val e = note(5, updated = 300)
        assertEquals(listOf(5L, 2L), NoteText.order(listOf(b, e)).map { it.id })
        // Without pins: by last edit alone.
        assertEquals(listOf(2L, 1L), NoteText.order(listOf(a, b)).map { it.id })
    }

    /** Editing a pinned note keeps it in the Pinned group: an older pinned note doesn't fall below a newer edit. */
    @Test
    fun anEditedPinnedNoteStaysOnTop() {
        val pinned = note(1, updated = 100, pinned = true)
        val fresh = note(2, updated = 500)
        assertEquals(listOf(1L, 2L), NoteText.order(listOf(fresh, pinned)).map { it.id })
        val edited = pinned.copy(updated = 900)
        assertEquals(listOf(1L, 2L), NoteText.order(listOf(fresh, edited)).map { it.id })
    }

    /** Unpinned, a note goes back to its place by its last edit, not to the top. */
    @Test
    fun anUnpinnedNoteGoesBackToItsPlaceByDate() {
        val notes = listOf(note(1, updated = 300), note(2, updated = 100, pinned = true), note(3, updated = 200))
        assertEquals(listOf(2L, 1L, 3L), NoteText.order(notes).map { it.id })
        val unpinned = notes.map { if (it.id == 2L) it.copy(pinned = false) else it }
        assertEquals(listOf(1L, 3L, 2L), NoteText.order(unpinned).map { it.id })
    }

    /** Scripts' order: the pinned ones first, then the newest made, whatever was edited last. */
    @Test
    fun byCreatedPutsPinnedFirstThenTheNewestMade() {
        val old = note(1, updated = 900, created = 10)
        val new = note(2, updated = 20, created = 20)
        val pinned = note(3, updated = 5, created = 5, pinned = true)
        assertEquals(listOf(3L, 2L, 1L), NoteText.order(listOf(old, new, pinned), byCreated = true).map { it.id })
    }
}
