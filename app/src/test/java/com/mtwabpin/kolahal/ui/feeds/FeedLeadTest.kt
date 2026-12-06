// LAST_UPDATED: [2026-12-04 Fri 15:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import com.mtwabpin.kolahal.feeds.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which item leads the Feeds window as the larger card ([leadOf]), and how long it stays the lead. */
class FeedLeadTest {
    private fun item(id: Long, read: Boolean = false, picture: Boolean = true) =
        FeedItem(id, 1, "g$id", "Item $id", null, null, null, 0, read, image = if (picture) "https://example.com/$id.png" else null)

    /** With none held, the newest unread item with a picture leads: the list is newest first. */
    @Test
    fun theNewestUnreadPictureLeads() {
        val items = listOf(item(1, picture = false), item(2, read = true), item(3), item(4))
        assertEquals(3L, leadOf(items)?.id)
        assertNull(leadOf(listOf(item(1, picture = false), item(2, read = true))))
        assertNull(leadOf(emptyList()))
    }

    /** The lead held so far stays the lead once it is read, though a newer unread picture comes before the next. */
    @Test
    fun aHeldLeadStaysOnceRead() {
        val items = listOf(item(1, picture = false), item(3, read = true), item(4))
        assertEquals(3L, leadOf(items, held = 3)?.id)
        // A fetch brought a newer unread picture: the held lead still leads.
        assertEquals(3L, leadOf(listOf(item(9)) + items, held = 3)?.id)
    }

    /** A held lead that left the list gives way to the newest unread picture of what is left. */
    @Test
    fun aHeldLeadGoneFromTheListIsReplaced() {
        val items = listOf(item(1, picture = false), item(4), item(5))
        assertEquals(4L, leadOf(items, held = 3)?.id)
        assertNull(leadOf(listOf(item(1, picture = false)), held = 3))
    }
}
