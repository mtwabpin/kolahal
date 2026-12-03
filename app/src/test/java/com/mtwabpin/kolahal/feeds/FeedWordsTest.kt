package com.mtwabpin.kolahal.feeds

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

    @Test
    fun lengthsAsAClock() {
        assertEquals("0:45", FeedWords.clock(45))
        assertEquals("12:48", FeedWords.clock(768))
        assertEquals("1:04:20", FeedWords.clock(3860))
        assertEquals("24:38", FeedWords.clock(1478))
    }
}
