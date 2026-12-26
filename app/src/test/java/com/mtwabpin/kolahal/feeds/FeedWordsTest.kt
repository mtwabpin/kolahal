// LAST_UPDATED: [2026-12-26 Sat 10:38]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.data.LogContext
import org.junit.Assert.assertEquals
import org.junit.Test

/** How a feed item's comment count and length are written. */
class FeedWordsTest {
    @Test
    fun commentCounts() {
        assertEquals("0 comments", FeedWords.comments(0))
        assertEquals("1 comment", FeedWords.comments(1))
        assertEquals("214 comments", FeedWords.comments(214))
        assertEquals("999 comments", FeedWords.comments(999))
        assertEquals("1k comments", FeedWords.comments(1000))
        assertEquals("3.1k comments", FeedWords.comments(3150))
        assertEquals("9.9k comments", FeedWords.comments(9999))
        assertEquals("12k comments", FeedWords.comments(12_400))
        assertEquals("1.2M comments", FeedWords.comments(1_250_000))
    }

    /** A log line of an item keeps its author, its comment count and its time: the published one, else when it was fetched. */
    @Test
    fun aLogLineKeepsWhatItsGreyLineNeeds() {
        val item = FeedItem(7, 1, "g", "Title", "https://example.com/a", null, null, 5_000, false, author = "Jane Doe", comments = 3, published = 4_000)
        assertEquals(
            mapOf(
                LogContext.AUTHOR to "Jane Doe",
                LogContext.COMMENTS to "3",
                LogContext.PUBLISHED to "4000",
            ),
            FeedWords.lineContext(item),
        )
        assertEquals(
            mapOf(LogContext.PUBLISHED to "5000"),
            FeedWords.lineContext(item.copy(author = null, comments = null, published = null)),
        )
    }

    @Test
    fun lengthsAsAClock() {
        assertEquals("0:45", FeedWords.clock(45))
        assertEquals("12:48", FeedWords.clock(768))
        assertEquals("1:04:20", FeedWords.clock(3860))
        assertEquals("24:38", FeedWords.clock(1478))
    }

    /** The Remove dialog names what goes and, when there are any, the saved items that stay. */
    @Test
    fun removingSaysWhatIsKept() {
        assertEquals(
            "Unsubscribes and deletes its 42 stored items. Export OPML first to keep your list.",
            FeedWords.removeNote(42, 0),
        )
        assertEquals(
            "Unsubscribes and deletes its 42 stored items. Its 3 saved items are kept. Export OPML first to keep your list.",
            FeedWords.removeNote(45, 3),
        )
        assertEquals(
            "Unsubscribes and deletes its 1 stored item. Its saved item is kept. Export OPML first to keep your list.",
            FeedWords.removeNote(2, 1),
        )
        assertEquals(
            "Unsubscribes. Its 2 saved items are kept. Export OPML first to keep your list.",
            FeedWords.removeNote(2, 2),
        )
        assertEquals("Its saved item is kept", FeedWords.savedKept(1))
        assertEquals("Its 3 saved items are kept", FeedWords.savedKept(3))
        assertEquals("Its earlier item is removed from Feeds", FeedWords.earlierRemoved(1))
        assertEquals("Its 3 earlier items are removed from Feeds", FeedWords.earlierRemoved(3))
    }
}
