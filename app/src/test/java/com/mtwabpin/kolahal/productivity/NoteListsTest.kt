// LAST_UPDATED: [2026-12-11 Fri 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.NoteLists.Edit
import com.mtwabpin.kolahal.productivity.NoteLists.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Lists in a note's body: which lines are items, Enter and Backspace in them, the list buttons'
 * changes, and how the editor shows them.
 */
class NoteListsTest {
    private fun kind(line: String) = NoteLists.item(line, 0, line.length)?.kind

    @Test
    fun aLineIsAnItemByItsMarker() {
        assertEquals(Kind.BULLET, kind("- milk"))
        assertEquals(Kind.BULLET, kind("- "))
        assertEquals(Kind.NUMBER, kind("1. milk"))
        assertEquals(Kind.NUMBER, kind("12. milk"))
        assertEquals(12, NoteLists.item("12. milk", 0, 8)?.number)
        // Not a marker: no space after it, a space before it, another mark.
        assertNull(kind("-milk"))
        assertNull(kind(" - milk"))
        assertNull(kind("1.milk"))
        assertNull(kind("1) milk"))
        assertNull(kind("* milk"))
        assertNull(kind("milk - eggs"))
        assertNull(kind(""))
    }

    @Test
    fun itemsAreFoundOnTheirLines() {
        val text = "Plan\n- one\n2. two\n"
        assertEquals(listOf(Kind.BULLET, Kind.NUMBER), NoteLists.items(text).map { it.kind })
        assertEquals(text.indexOf("2."), NoteLists.itemAt(text, text.indexOf("two"))?.start)
        assertNull(NoteLists.itemAt(text, 2))
    }

    @Test
    fun enterContinuesABulletList() {
        val text = "- milk\n"
        assertEquals(Edit("- milk\n- ", 9), NoteLists.enter(text, 6))
        // In the middle of the words, the rest goes to the next item.
        assertEquals(Edit("- mi\n- lk", 7), NoteLists.enter("- mi\nlk", 4))
        // After a plain line nothing changes.
        assertNull(NoteLists.enter("milk\n", 4))
    }

    @Test
    fun enterCountsOnInANumberedList() {
        assertEquals(Edit("1. a\n2. ", 8), NoteLists.enter("1. a\n", 4))
        assertEquals(Edit("9. a\n10. ", 9), NoteLists.enter("9. a\n", 4))
        // The items under the new one count on from it.
        assertEquals(Edit("1. a\n2. \n3. b\n4. c\nend", 8), NoteLists.enter("1. a\n\n2. b\n3. c\nend", 4))
    }

    @Test
    fun enterOnAnEmptyItemEndsTheList() {
        assertEquals(Edit("- milk\n", 7), NoteLists.enter("- milk\n- \n", 9))
        assertEquals(Edit("1. a\n", 5), NoteLists.enter("1. a\n2. \n", 8))
        // With words after the cursor the item isn't empty: an empty item goes above them.
        assertEquals(Edit("- \n- milk", 5), NoteLists.enter("- \nmilk", 2))
    }

    @Test
    fun backspaceJustAfterAMarkerRemovesIt() {
        assertEquals(Edit("a\nmilk", 2), NoteLists.backspace("a\n- milk", 4))
        assertEquals(Edit("milk", 0), NoteLists.backspace("- milk", 2))
        assertEquals(Edit("x\n", 2), NoteLists.backspace("x\n3. ", 5))
        assertNull(NoteLists.backspace("- milk", 3))
        assertNull(NoteLists.backspace("milk", 2))
    }

    @Test
    fun theCursorIsKeptOutOfMarkers() {
        val text = "a\n12. milk"
        // Put at the line's start or in the marker: after the marker.
        assertEquals(6, NoteLists.snap(text, 2, null))
        assertEquals(6, NoteLists.snap(text, 4, 1))
        // Moving left from after the marker: to the end of the line above.
        assertEquals(1, NoteLists.snap(text, 5, 6))
        // After the marker, or on a plain line: it stays.
        assertNull(NoteLists.snap(text, 6, null))
        assertNull(NoteLists.snap(text, 1, null))
        // The first line has none above: after the marker.
        assertEquals(2, NoteLists.snap("- milk", 1, 2))
    }

    @Test
    fun aButtonTurnsTheLineIntoAListAndBack() {
        assertEquals(Edit("- milk", 5), NoteLists.convert("milk", 3, 3, Kind.BULLET))
        assertEquals(Edit("1. milk", 6), NoteLists.convert("milk", 3, 3, Kind.NUMBER))
        // An empty line becomes an empty item, with the cursor after its marker.
        assertEquals(Edit("a\n- ", 4), NoteLists.convert("a\n", 2, 2, Kind.BULLET))
        // The same kind again: back to plain text.
        assertEquals(Edit("milk", 1), NoteLists.convert("- milk", 3, 3, Kind.BULLET))
        // Another kind: its marker takes the place of the old one.
        assertEquals(Edit("1. milk", 6), NoteLists.convert("- milk", 5, 5, Kind.NUMBER))
        assertEquals(Edit("- milk", 2), NoteLists.convert("12. milk", 1, 1, Kind.BULLET))
        // The kind the line has, for the buttons.
        assertEquals(Kind.BULLET, NoteLists.kindAt("a\n- b", 3))
        assertNull(NoteLists.kindAt("a\n- b", 1))
    }

    @Test
    fun aButtonTurnsEveryLineOfASelection() {
        val text = "Plan\nmilk\n\neggs\nbread"
        val start = text.indexOf("milk")
        val end = text.indexOf("eggs") + 2
        // Blank lines among them stay blank; the line after the selection stays as it is.
        val numbered = NoteLists.convert(text, start, end, Kind.NUMBER)
        assertEquals("Plan\n1. milk\n\n2. eggs\nbread", numbered.text)
        assertEquals(numbered.text.indexOf("milk"), numbered.start)
        assertEquals(numbered.text.indexOf("eggs") + 2, numbered.end)
        assertEquals(Kind.NUMBER, NoteLists.kindAt(numbered.text, numbered.start, numbered.end))
        // Every line already numbered: back to plain lines.
        assertEquals(text, NoteLists.convert(numbered.text, numbered.start, numbered.end, Kind.NUMBER).text)
        // Mixed kinds all become the one.
        assertEquals("1. a\n2. b\n3. c", NoteLists.convert("- a\n7. b\nc", 0, 10, Kind.NUMBER).text)
        // A selection that ends at the start of a line doesn't take that line.
        assertEquals("- a\nb", NoteLists.convert("a\nb", 0, 2, Kind.BULLET).text)
    }

    @Test
    fun numbersCountOnFromANumberedItemAbove() {
        assertEquals("1. a\n2. b\n3. c", NoteLists.convert("1. a\nb\nc", 5, 8, Kind.NUMBER).text)
    }

    /** [text] as the editor shows it. */
    private fun shown(look: NoteLists.Look, text: String): String {
        val out = StringBuilder(text)
        look.swaps.asReversed().forEach { out.replace(it.start, it.end, it.text) }
        return out.toString()
    }

    @Test
    fun theEditorShowsBulletsAndNumbersInPlace() {
        val text = "- milk\n12. eggs"
        val look = NoteLists.look(text)
        assertEquals("•\u2003milk\n12.\u2002eggs", shown(look, text))
        assertEquals(listOf(0..0, 7..9), look.muted)
    }
}
