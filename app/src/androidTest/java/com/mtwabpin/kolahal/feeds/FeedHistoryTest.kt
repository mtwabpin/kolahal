// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A feed's history switch ([FeedRepository.setHistory]): off, a fetch's new items are returned for
 * the log, once, but no list or count shows them. As it is turned off or on, the items the feed has
 * go, all but the saved ones; on again, new items are kept again.
 */
@RunWith(AndroidJUnit4::class)
class FeedHistoryTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    // Switched off, so the scheduler doesn't fetch it from example.com meanwhile.
    private val feed = repo.add("https://example.com/history-test-${System.nanoTime()}.xml")
        .also { repo.setEnabled(it.id, false) }

    @After
    fun tearDown() {
        repo.items(feed.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
        repo.remove(feed.id)
    }

    private fun items(vararg ids: String) = ids.map {
        FeedRepository.NewItem(it, "Item $it", "https://example.com/$it", null, null)
    }

    private fun info() = repo.all().single { it.id == feed.id }

    @Test
    fun aNewFeedKeepsItsItems() {
        assertTrue(repo.byId(feed.id)!!.history)
        assertTrue(info().history)
        val fresh = repo.insertItems(feed.id, items("a"))
        assertFalse(fresh.single().logOnly)
        assertEquals(listOf("a"), repo.items(feed.id).map { it.guid })
        assertEquals(1, repo.unreadCount(feed.id))
    }

    /** Off: the new item comes back once, for the log, and is in no list, count or search. */
    @Test
    fun withHistoryOffANewItemIsLoggedOnceAndKeptFromFeeds() {
        repo.setHistory(feed.id, false)
        assertFalse(repo.byId(feed.id)!!.history)
        assertFalse(info().history)

        val fresh = repo.insertItems(feed.id, items("b", "a"))
        assertEquals(listOf("b", "a"), fresh.map { it.guid })
        assertTrue(fresh.all { it.logOnly && it.read })
        // The next fetch of the same list finds nothing new: nothing is logged again.
        assertTrue(repo.insertItems(feed.id, items("b", "a")).isEmpty())

        assertEquals(emptyList<FeedItem>(), repo.items(feed.id, limit = 100))
        assertEquals(emptyList<FeedItem>(), repo.items(feed.id, unreadOnly = true))
        assertTrue(repo.items(limit = 1000).none { it.feedId == feed.id })
        assertTrue(repo.items(unreadOnly = true, limit = 1000).none { it.feedId == feed.id })
        assertEquals(0, repo.countItems(feed.id))
        assertEquals(0, repo.countItems(feed.id, words = listOf("Item")))
        assertEquals(0, repo.unreadCount(feed.id))
        assertEquals(0, info().unread)
        assertEquals(0, info().total)
        // Kept all the same: so the next fetch knows the items.
        assertEquals(2, repo.itemCount(feed.id))
        // Opening the line in the log marks it read; marking it unread again doesn't bring it to the counts.
        repo.markUnread(fresh.first().id)
        assertEquals(0, repo.unreadCount(feed.id))
        assertEquals(0, info().unread)
    }

    /** Turning history off takes the feed's items out of Feeds, unread ones too; the saved one stays. A fetch doesn't bring them back. */
    @Test
    fun turningHistoryOffRemovesTheItemsItHas() {
        repo.insertItems(feed.id, items("c", "b", "a"))
        repo.setSaved(repo.items(feed.id).first { it.guid == "a" }.id, true)
        assertEquals(2, repo.setHistory(feed.id, false))
        assertEquals(listOf("a"), repo.items(feed.id).map { it.guid })
        assertEquals(listOf("a"), repo.items(feed.id, savedOnly = true).map { it.guid })
        assertEquals(1, repo.unreadCount(feed.id))
        assertEquals(1, info().saved)
        assertEquals(1, info().total)

        assertEquals(emptyList<FeedItem>(), repo.insertItems(feed.id, items("c", "b", "a")))
        assertEquals(listOf("a"), repo.items(feed.id).map { it.guid })
    }

    /** On again: new items are kept again; those it only logged stay out. */
    @Test
    fun onAgainNewItemsAreKeptAgain() {
        repo.setHistory(feed.id, false)
        repo.insertItems(feed.id, items("a"))
        repo.setHistory(feed.id, true)
        val fresh = repo.insertItems(feed.id, items("b", "a"))
        assertEquals(listOf("b"), fresh.map { it.guid })
        assertFalse(fresh.single().logOnly)
        assertEquals(listOf("b"), repo.items(feed.id).map { it.guid })
        assertEquals(1, repo.unreadCount(feed.id))
        assertEquals(1, info().total)
    }

    /**
     * On for a feed that still lists items from before it was off, as an older Kolahal left them: those go too, but not the
     * saved one. A fetch that still has them neither brings them back nor logs them again.
     */
    @Test
    fun onAgainTheEarlierItemsAreGone() {
        repo.insertItems(feed.id, items("c", "b", "a"))
        repo.setSaved(repo.items(feed.id).first { it.guid == "a" }.id, true)
        FeedDb.get(InstrumentationRegistry.getInstrumentation().targetContext).writableDatabase
            .execSQL("UPDATE feeds SET history = 0 WHERE id = ?", arrayOf<Any>(feed.id))

        assertEquals(2, repo.setHistory(feed.id, true))
        assertEquals(listOf("a"), repo.items(feed.id).map { it.guid })
        assertEquals(1, info().total)

        assertEquals(listOf("d"), repo.insertItems(feed.id, items("d", "c", "b", "a")).map { it.guid })
        assertEquals(listOf("d", "a"), repo.items(feed.id).map { it.guid })
    }

    /** On for a feed that has it on, as `feed history 2 on` typed twice, removes nothing. Nor does it touch another feed. */
    @Test
    fun onForAFeedThatHasItOnRemovesNothing() {
        repo.insertItems(feed.id, items("b", "a"))
        assertEquals(0, repo.setHistory(feed.id, true))
        assertEquals(2, repo.unreadCount(feed.id))

        val other = repo.add("https://example.com/history-other-${System.nanoTime()}.xml").also { repo.setEnabled(it.id, false) }
        try {
            repo.setHistory(other.id, false)
            repo.setHistory(other.id, true)
            assertEquals(2, repo.unreadCount(feed.id))
        } finally {
            repo.remove(other.id)
        }
    }

    /** A feed that comes back after it was removed ([FeedRepository.add]) keeps its items again, as a new one does. */
    @Test
    fun aFeedThatComesBackKeepsItsItems() {
        repo.insertItems(feed.id, items("a"))
        repo.setSaved(repo.items(feed.id).single().id, true)
        repo.setHistory(feed.id, false)
        repo.remove(feed.id)
        assertTrue(repo.add(feed.url).history)
    }
}
