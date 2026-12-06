// LAST_UPDATED: [2026-12-04 Fri 13:38]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The order of [FeedRepository.items] across feeds: by the items' time, newest first, not by fetch. */
@RunWith(AndroidJUnit4::class)
class FeedOrderTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    // Switched off, so the scheduler doesn't fetch them from example.com meanwhile.
    private val feeds = mutableListOf<Feed>()

    private fun feed(name: String) =
        repo.add("https://example.com/order-test-$name-${System.nanoTime()}.xml", name)
            .also { repo.setEnabled(it.id, false); feeds += it }

    @After
    fun tearDown() = feeds.forEach { repo.remove(it.id) }

    private val hour = 3_600_000L

    /** An item named [title], published [hoursAgo] hours ago, or with no date when null. */
    private fun item(title: String, hoursAgo: Long?) = FeedRepository.NewItem(
        guid = title,
        title = title,
        link = null,
        publishedText = null,
        summary = null,
        published = hoursAgo?.let { System.currentTimeMillis() - it * hour },
    )

    /** The titles [FeedRepository.items] gives for this test's feeds, in its order. */
    private fun titles(unreadOnly: Boolean = false): List<String> {
        val mine = feeds.map { it.id }.toSet()
        return repo.items(unreadOnly = unreadOnly, limit = 1000).filter { it.feedId in mine }.map { it.title }
    }

    @Test
    fun twoFeedsFetchedInTurnComeOutNewestFirst() {
        // As seen on the page: one feed fetched, then the next. A feed lists its newest item first.
        val road = feed("Road")
        val kitchen = feed("Kitchen")
        repo.insertItems(road.id, listOf(item("road 3 h", 3), item("road 1 d", 24), item("road 3 d", 72)))
        repo.insertItems(kitchen.id, listOf(item("kitchen 4 h", 4), item("kitchen 1 d", 25), item("kitchen 2 d", 48)))
        val expected = listOf("road 3 h", "kitchen 4 h", "road 1 d", "kitchen 1 d", "kitchen 2 d", "road 3 d")
        assertEquals(expected, titles())
        assertEquals("the log and scripts read unread items the same way", expected, titles(unreadOnly = true))
        // One feed's items alone keep that order too.
        assertEquals(listOf("kitchen 4 h", "kitchen 1 d", "kitchen 2 d"), repo.items(kitchen.id).map { it.title })
    }

    @Test
    fun anItemWithoutADateCountsFromItsFirstFetch() {
        val dated = feed("Dated")
        val undated = feed("Undated")
        repo.insertItems(dated.id, listOf(item("dated 1 h", 1), item("dated 2 h", 2)))
        // Stored now, after the dated feed: without a date they are the newest, in the feed's order.
        repo.insertItems(undated.id, listOf(item("undated first", null), item("undated second", null)))
        assertEquals(listOf("undated first", "undated second", "dated 1 h", "dated 2 h"), titles())
    }

    @Test
    fun aDateAheadCountsAsTheFirstFetch() {
        val ahead = feed("Ahead")
        val later = feed("Later")
        // Dated a day ahead: it counts as when it was stored, not as a day from now.
        repo.insertItems(ahead.id, listOf(item("ahead", -24)))
        Thread.sleep(5)
        repo.insertItems(later.id, listOf(item("stored later", null)))
        assertEquals(listOf("stored later", "ahead"), titles())
    }
}
