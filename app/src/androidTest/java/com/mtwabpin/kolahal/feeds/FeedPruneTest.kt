// LAST_UPDATED: [2026-12-04 Fri 15:35]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What a feed keeps when it holds more than [FeedDb.MAX_ITEMS_PER_FEED] items. */
@RunWith(AndroidJUnit4::class)
class FeedPruneTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    // Switched off, so the scheduler doesn't fetch it from example.com meanwhile.
    private val feed = repo.add("https://example.com/prune-test-${System.nanoTime()}.xml")
        .also { repo.setEnabled(it.id, false) }

    /** Unsaved first, so removing deletes every item and the feed, not a removed feed holding them. */
    @After
    fun tearDown() {
        repo.items(feed.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
        repo.remove(feed.id)
    }

    private fun items(range: IntRange) = range.map {
        FeedRepository.NewItem(
            "g$it",
            "Item $it",
            "https://example.com/$it",
            null,
            null
        )
    }

    @Test
    fun aReadItemTheFeedStillListsIsNotNewAgain() {
        // 300 unread items fill the feed; the newest five are what the feed lists, and you read them.
        repo.insertItems(feed.id, items(1..300))
        val listed = items(296..300)
        repo.markRead(
            repo.items(feed.id, limit = 400).filter { it.guid in listed.map { l -> l.guid } }
                .map { it.id })
        // A new post: the prune drops older unread items, never the ones the feed still lists.
        val fresh = repo.insertItems(feed.id, listed + items(301..301))
        assertEquals(listOf("g301"), fresh.map { it.guid })
        val kept = repo.items(feed.id, limit = 400).associateBy { it.guid }
        assertTrue(listed.all { it.guid in kept })
        // The next fetch of the same list finds nothing new.
        assertTrue(repo.insertItems(feed.id, listed + items(301..301)).isEmpty())
    }

    /** A saved item is never dropped, read and old as it may be, and the limit counts only the others. */
    @Test
    fun aSavedItemIsNeverPrunedAndIsNotCounted() {
        repo.insertItems(feed.id, items(1..300))
        // The five oldest, read and saved: the first a prune would drop.
        val oldest = repo.items(feed.id, limit = 400).filter { it.guid in (1..5).map { n -> "g$n" } }
        repo.markRead(oldest.map { it.id })
        oldest.forEach { repo.setSaved(it.id, true) }
        // Fifty new posts, the feed listing only them.
        repo.insertItems(feed.id, items(301..350))
        val stored = repo.items(feed.id, limit = 1000)
        assertTrue("the saved ones stay", (1..5).all { n -> stored.any { it.guid == "g$n" && it.saved } })
        assertEquals("300 besides the saved", FeedDb.MAX_ITEMS_PER_FEED, stored.count { !it.saved })
        assertEquals(5, repo.items(feed.id, limit = 1000, savedOnly = true).size)
        assertEquals(5, repo.all().single { it.id == feed.id }.saved)
    }
}
