// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.NoteLists.Edit
import com.mtwabpin.kolahal.productivity.NoteLists.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lists in a note's body: which lines are items, Enter and Backspace in them, the list buttons'
 * changes, checking and Reset checklist, and how the editor shows them.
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
        assertEquals(Kind.CHECKLIST, kind("- [ ] milk"))
        assertEquals(Kind.CHECKLIST, kind("- [x] milk"))
        assertEquals(Kind.CHECKLIST, kind("- [X] milk"))
        assertTrue(NoteLists.item("- [X] milk", 0, 10)!!.checked)
        assertFalse(NoteLists.item("- [ ] milk", 0, 10)!!.checked)
        assertEquals(6, NoteLists.item("- [ ] milk", 0, 10)?.markerEnd)
        // Not a marker: no space after it, a space before it, another mark.
        assertNull(kind("-milk"))
        assertNull(kind(" - milk"))
        assertNull(kind("1.milk"))
        assertNull(kind("1) milk"))
        assertNull(kind("* milk"))
        assertNull(kind("milk - eggs"))
        assertNull(kind(""))
        // `- [ ]` without the space after it is a bullet with `[ ]` in its words.
        assertEquals(Kind.BULLET, kind("- [ ]"))
    }

    @Test
    fun itemsAreFoundOnTheirLines() {
        val text = "Plan\n- one\n2. two\n- [x] three\n"
        assertEquals(listOf(Kind.BULLET, Kind.NUMBER, Kind.CHECKLIST), NoteLists.items(text).map { it.kind })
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
    fun enterStartsAnUncheckedItemAfterAChecklistItem() {
        assertEquals(Edit("- [x] eggs\n- [ ] ", 17), NoteLists.enter("- [x] eggs\n", 10))
        assertEquals(Edit("- [ ] eggs\n- [ ] ", 17), NoteLists.enter("- [ ] eggs\n", 10))
    }

    @Test
    fun enterOnAnEmptyItemEndsTheList() {
        assertEquals(Edit("- milk\n", 7), NoteLists.enter("- milk\n- \n", 9))
        assertEquals(Edit("1. a\n", 5), NoteLists.enter("1. a\n2. \n", 8))
        assertEquals(Edit("- [ ] a\n", 8), NoteLists.enter("- [ ] a\n- [ ] \n", 14))
        // With words after the cursor the item isn't empty: an empty item goes above them.
        assertEquals(Edit("- \n- milk", 5), NoteLists.enter("- \nmilk", 2))
    }

    @Test
    fun backspaceJustAfterAMarkerRemovesIt() {
        assertEquals(Edit("a\nmilk", 2), NoteLists.backspace("a\n- [ ] milk", 8))
        assertEquals(Edit("milk", 0), NoteLists.backspace("- milk", 2))
        assertEquals(Edit("x\n", 2), NoteLists.backspace("x\n3. ", 5))
        assertNull(NoteLists.backspace("- milk", 3))
        assertNull(NoteLists.backspace("milk", 2))
    }

    @Test
    fun theCursorIsKeptOutOfMarkers() {
        val text = "a\n- [ ] milk"
        // Put at the line's start or in the marker: after the marker.
        assertEquals(8, NoteLists.snap(text, 2, null))
        assertEquals(8, NoteLists.snap(text, 5, 1))
        // Moving left from after the marker: to the end of the line above.
        assertEquals(1, NoteLists.snap(text, 7, 8))
        // After the marker, or on a plain line: it stays.
        assertNull(NoteLists.snap(text, 8, null))
        assertNull(NoteLists.snap(text, 1, null))
        // The first line has none above: after the marker.
        assertEquals(2, NoteLists.snap("- milk", 1, 2))
    }

    @Test
    fun aButtonTurnsTheLineIntoAListAndBack() {
        assertEquals(Edit("- milk", 5), NoteLists.convert("milk", 3, 3, Kind.BULLET))
        assertEquals(Edit("1. milk", 6), NoteLists.convert("milk", 3, 3, Kind.NUMBER))
        assertEquals(Edit("- [ ] milk", 9), NoteLists.convert("milk", 3, 3, Kind.CHECKLIST))
        // An empty line becomes an empty item, with the cursor after its marker.
        assertEquals(Edit("a\n- ", 4), NoteLists.convert("a\n", 2, 2, Kind.BULLET))
        // The same kind again: back to plain text.
        assertEquals(Edit("milk", 1), NoteLists.convert("- milk", 3, 3, Kind.BULLET))
        assertEquals(Edit("milk", 0), NoteLists.convert("- [x] milk", 6, 6, Kind.CHECKLIST))
        // Another kind: its marker takes the place of the old one.
        assertEquals(Edit("- [ ] milk", 9), NoteLists.convert("- milk", 5, 5, Kind.CHECKLIST))
        assertEquals(Edit("- milk", 2), NoteLists.convert("12. milk", 1, 1, Kind.BULLET))
        // The kind the line has, for the buttons.
        assertEquals(Kind.CHECKLIST, NoteLists.kindAt("a\n- [x] b", 5))
        assertNull(NoteLists.kindAt("a\n- [x] b", 1))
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
        // Mixed kinds all become the one; a checked item keeps its check.
        assertEquals(
            "- [ ] a\n- [x] b\n- [ ] c",
            NoteLists.convert("- a\n- [x] b\n3. c", 0, 15, Kind.CHECKLIST).text,
        )
        // A selection that ends at the start of a line doesn't take that line.
        assertEquals("- a\nb", NoteLists.convert("a\nb", 0, 2, Kind.BULLET).text)
    }

    @Test
    fun numbersCountOnFromANumberedItemAbove() {
        assertEquals("1. a\n2. b\n3. c", NoteLists.convert("1. a\nb\nc", 5, 8, Kind.NUMBER).text)
    }

    @Test
    fun aTapOnABoxChecksTheItemOrUnchecksIt() {
        val text = "Shop\n- [ ] milk\n- [X] eggs"
        assertEquals("Shop\n- [x] milk\n- [X] eggs", NoteLists.toggle(text, 5))
        assertEquals("Shop\n- [ ] milk\n- [ ] eggs", NoteLists.toggle(text, 16))
        assertNull(NoteLists.toggle(text, 0))
        assertNull(NoteLists.toggle("- milk", 0))
    }

    @Test
    fun resetUnchecksEveryItemAndLeavesTheRestAsItIs() {
        val text = "Trip\n- [x] passport\n- [ ] tickets\nnotes: [x] stays\n- [X] charger\n- [x] "
        assertTrue(NoteLists.hasChecked(text))
        val reset = NoteLists.reset(text)
        assertEquals("Trip\n- [ ] passport\n- [ ] tickets\nnotes: [x] stays\n- [ ] charger\n- [ ] ", reset.text)
        assertEquals(listOf(1, 4, 5), reset.lines)
        assertFalse(NoteLists.hasChecked(reset.text))
        assertFalse(NoteLists.hasChecked("notes: [x] stays\n- [ ] a"))
        // Undo checks the same lines again.
        assertEquals(text.replace("[X]", "[x]"), NoteLists.check(reset.text, reset.lines))
        // A line that is no longer an item is left alone.
        assertEquals("plain\n- [x] b", NoteLists.check("plain\n- [ ] b", listOf(0, 1)))
    }

    /** Undo of Reset checklist checks the items again only while the body is as the reset left it. */
    @Test
    fun undoOfAResetIsForTheTextItLeft() {
        val reset = NoteLists.reset("- [x] a\n- [ ] b")
        assertEquals("- [x] a\n- [ ] b", NoteLists.undo(reset.text, reset))
        // A line added above since: line 0 is no longer a, and b would be checked.
        assertNull(NoteLists.undo("\n" + reset.text, reset))
        assertNull(NoteLists.undo("- [ ] a\n- [x] b", reset))
    }

    @Test
    fun aListOfNotesShowsChecklistItemsAsBoxes() {
        assertEquals("Shop\n☐ milk\n☑ eggs\n- bread", NoteLists.withBoxes("Shop\n- [ ] milk\n- [x] eggs\n- bread"))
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
        val z = NoteLists.HIDDEN
        assertEquals("•\u2003milk\n12.\u2002eggs", shown(look, text))
        assertEquals(listOf(0..0, 7..9), look.muted)
        assertTrue(look.boxes.isEmpty())
        assertTrue(look.paragraphs.isEmpty())
        assertEquals(3, look.shown(3))
        assertFalse(z in shown(look, text))
    }

    @Test
    fun theEditorShowsAChecklistItemAsAParagraphWithABox() {
        val text = "Shop\n- [ ] milk\n- [x] eggs\nend"
        val look = NoteLists.look(text)
        val z = NoteLists.HIDDEN
        val shown = shown(look, text)
        // Each marker is one hidden space; the line breaks around the items are hidden too.
        assertEquals("Shop${z}${z}milk${z}${z}eggs${z}end", shown)
        assertEquals(listOf(5 until 11, 11 until 17), look.paragraphs)
        // The words of the checked item are struck through.
        assertEquals(listOf(12 until 16), look.done)
        assertEquals("eggs", shown.substring(12, 16))
        assertEquals(
            listOf(NoteLists.Box(5, 5, false, "milk"), NoteLists.Box(16, 11, true, "eggs")),
            look.boxes,
        )
        // Offsets in the text map to the text shown.
        assertEquals(6, look.shown(text.indexOf("milk")))
        assertEquals(12, look.shown(text.indexOf("eggs")))
        assertEquals(17, look.shown(text.indexOf("end")))
    }

    /** The editor makes the look at each key, on the main thread: a long checklist takes no longer for each item. */
    @Test(timeout = 5_000)
    fun aChecklistOfThousandsIsShownAtOnce() {
        val count = 20_000
        val text = "- [ ] a\n".repeat(count).trimEnd()
        repeat(10) {
            val look = NoteLists.look(text)
            assertEquals(count, look.boxes.size)
            // Each item shows as its box, its word and its line break.
            assertEquals(NoteLists.Box((count - 1) * 8, (count - 1) * 3, false, "a"), look.boxes.last())
        }
    }

    /** A box keeps its key while its item is the same one, wherever the text moves it. */
    @Test
    fun aBoxIsTheSameAsTheTextChanges() {
        val keys = NoteLists.BoxKeys()
        fun of(text: String) = keys.of(NoteLists.look(text).boxes)
        val (milk, eggs, bread) = of("- [ ] milk\n- [ ] eggs\n- [ ] bread")
        assertEquals(3, setOf(milk, eggs, bread).size)
        // A line over the list, a check, and a word typed in an item.
        assertEquals(listOf(milk, eggs, bread), of("Shop\n- [ ] milk\n- [ ] eggs\n- [ ] bread"))
        assertEquals(listOf(milk, eggs, bread), of("Shop\n- [ ] milk\n- [x] eggs\n- [ ] bread"))
        assertEquals(listOf(milk, eggs, bread), of("Shop\n- [ ] milk\n- [x] six eggs\n- [ ] bread"))
        // An item that comes gets a key of its own, and one that goes takes its key with it.
        val four = of("Shop\n- [ ] milk\n- [ ] tea\n- [x] six eggs\n- [ ] bread")
        assertEquals(listOf(milk, eggs, bread), four - four[1])
        assertEquals(4, four.toSet().size)
        assertEquals(listOf(four[1], eggs, bread), of("Shop\n- [ ] tea\n- [x] six eggs\n- [ ] bread"))
        assertEquals(emptyList<Int>(), of("Shop"))
    }

    @Test
    fun anEmptyChecklistItemAtTheEndStillHasItsLine() {
        val text = "a\n- [ ] "
        val look = NoteLists.look(text)
        assertEquals("a${NoteLists.HIDDEN}${NoteLists.HIDDEN}", shown(look, text))
        assertEquals(listOf(2 until 3), look.paragraphs)
        assertEquals(listOf(NoteLists.Box(2, 2, false, "")), look.boxes)
    }

    /**
     * A line break after the last item, as Enter on an empty item leaves it: the break is hidden in
     * the item's paragraph, and one more hidden space after that paragraph is the empty last line,
     * where the cursor after the break is.
     */
    @Test
    fun anEmptyLineAfterAChecklistItemAtTheEndHasALineOfItsOwn() {
        val z = NoteLists.HIDDEN
        val text = "- [ ] a\n"
        val look = NoteLists.look(text)
        assertEquals("${z}a${z}${z}", shown(look, text))
        assertEquals(listOf(0 until 3), look.paragraphs)
        assertEquals(3, look.shown(text.length))

        val two = "- [ ] a\n- [x] b\n"
        val both = NoteLists.look(two)
        assertEquals("${z}a${z}${z}b${z}${z}", shown(both, two))
        assertEquals(listOf(0 until 3, 3 until 6), both.paragraphs)
        assertEquals(6, both.shown(two.length))
        // A line after the item: nothing more is added.
        assertEquals("${z}a${z}b", shown(NoteLists.look("- [ ] a\nb"), "- [ ] a\nb"))
    }
}
