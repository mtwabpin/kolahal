// LAST_UPDATED: [2026-12-24 Thu 20:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.ui.placeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The items the Feeds preview goes through ([previewItems]): the page's rows, and the item shown kept
 * among them; and the place it says the item is at ([placeOf]).
 */
class PreviewItemsTest {
    private fun item(id: Long, read: Boolean = false) = FeedItem(id, 1, "g$id", "Item $id", null, null, null, 0, read)

    private val rows = listOf(item(1), item(2), item(3))

    /** With the item shown among the rows, the rows are the items, as they are. */
    @Test
    fun theRowsAsTheyAre() {
        assertSame(rows, previewItems(rows, item(2), 1))
        // As the list has it now, read on the page: not as it was when the preview opened.
        val now = listOf(item(1), item(2, read = true), item(3))
        assertSame(now, previewItems(now, item(2), 1))
    }

    /** An item that left the list stays shown, where it last was, between the same neighbors. */
    @Test
    fun anItemThatLeftStaysWhereItWas() {
        val left = listOf(item(1), item(3))
        assertEquals(listOf(1L, 2L, 3L), previewItems(left, item(2), 1).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), previewItems(left, item(2), 0).map { it.id })
    }

    /** The preview's place counts what was read, and says so when more remain to be read ([placeOf]). */
    @Test
    fun thePlaceSaysWhenMoreRemain() {
        assertEquals("5 of 40", placeOf(4, 40))
        assertEquals("5 of 100+", placeOf(4, 100, more = true))
        assertEquals("100 of 100", placeOf(99, 100, more = false))
    }

    /** The only one has no place, unless more remain to be read; nor has an empty list. */
    @Test
    fun theOnlyOneHasNoPlace() {
        assertNull(placeOf(0, 1))
        assertNull(placeOf(0, 0))
        assertEquals("1 of 1+", placeOf(0, 1, more = true))
        assertEquals("1 of 2", placeOf(0, 2))
    }

    /** A place past the list's end, as when the list got shorter, puts it last; an empty list leaves it alone. */
    @Test
    fun aPlacePastTheEndPutsItLast() {
        assertEquals(listOf(1L, 3L, 2L), previewItems(listOf(item(1), item(3)), item(2), 7).map { it.id })
        assertEquals(listOf(2L), previewItems(emptyList(), item(2), 4).map { it.id })
    }
}
