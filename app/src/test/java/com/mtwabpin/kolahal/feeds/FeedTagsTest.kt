// LAST_UPDATED: [2026-12-24 Thu 11:58]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tags on feeds: what the Feeds window's picker shows of them, and what a feed's sheet offers. */
class FeedTagsTest {
    private fun feed(id: Long, unread: Int, vararg tags: String) = FeedInfo(
        id, "https://example.com/$id", "F$id", unread = unread, total = 9, lastFetch = null, lastStatus = null,
        notify = false, intervalMin = 60, enabled = true, tags = tags.toList(),
    )

    private val feeds = listOf(feed(1, 3, "tech", "linux"), feed(2, 4, "news"), feed(3, 5), feed(4, 0, "tech"), feed(5, 0, "comics"))

    /** The filter keeps the feeds' order; without a tag it keeps every feed. */
    @Test
    fun theFilterKeepsTheFeedsOrder() {
        assertEquals(listOf(1L, 4L), FeedTags.filter(feeds, "tech").map { it.id })
        assertEquals(feeds, FeedTags.filter(feeds, null))
        // A whole tag, not a part of one.
        assertEquals(emptyList<FeedInfo>(), FeedTags.filter(feeds, "tec"))
    }

    /** Each tag once, in the order of the alphabet, with the unread items of all its feeds. */
    @Test
    fun thePickersTagsAndCounts() {
        assertEquals(listOf("comics" to 0, "linux" to 3, "news" to 4, "tech" to 3), FeedTags.unreadCounts(feeds))
        assertEquals(emptyList<Pair<String, Int>>(), FeedTags.unreadCounts(listOf(feed(3, 5))))
    }

    /** A tag no feed has any more shows every feed. */
    @Test
    fun aTagThatIsGoneIsNotShown() {
        assertEquals("tech", FeedTags.shown(feeds, "tech"))
        assertNull(FeedTags.shown(feeds, "gone"))
        assertNull(FeedTags.shown(feeds, null))
        assertNull(FeedTags.shown(emptyList(), "tech"))
    }

    /** The sheet offers the most used first. */
    @Test
    fun theMostUsedComeFirst() {
        assertEquals(listOf("tech", "comics", "linux", "news"), FeedTags.byUse(feeds))
    }
}
