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

    /** A log line of an item keeps its feed's icon, its author, its comment count and its time: the published one, else when it was fetched. */
    @Test
    fun aLogLineKeepsWhatItsGreyLineNeeds() {
        val item = FeedItem(7, 1, "g", "Title", "https://example.com/a", null, null, 5_000, false, author = "Jane Doe", comments = 3, published = 4_000)
        assertEquals(
            mapOf(
                LogContext.SITE_ICON to "https://example.com/icon.png",
                LogContext.AUTHOR to "Jane Doe",
                LogContext.COMMENTS to "3",
                LogContext.PUBLISHED to "4000",
            ),
            FeedWords.lineContext(item, "https://example.com/icon.png"),
        )
        assertEquals(
            mapOf(LogContext.PUBLISHED to "5000"),
            FeedWords.lineContext(item.copy(author = null, comments = null, published = null), null),
        )
    }

    @Test
    fun lengthsAsAClock() {
        assertEquals("0:45", FeedWords.clock(45))
        assertEquals("12:48", FeedWords.clock(768))
        assertEquals("1:04:20", FeedWords.clock(3860))
        assertEquals("24:38", FeedWords.clock(1478))
    }
}
