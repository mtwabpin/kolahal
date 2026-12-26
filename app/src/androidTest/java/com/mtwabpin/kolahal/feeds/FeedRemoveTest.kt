// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Removing a feed ([FeedRepository.remove]): its saved items stay, under a feed marked removed that
 * is no subscription anywhere, until they are unsaved or the feed is subscribed to again.
 */
@RunWith(AndroidJUnit4::class)
class FeedRemoveTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    /** Every test feed's address starts so; a port nothing listens on, so nothing is fetched. */
    private val base = "http://127.0.0.1:9/feed-remove-test/"

    @After
    fun tearDown() {
        repo.all(withRemoved = true).filter { it.url.startsWith(base) }.forEach { f ->
            repo.items(f.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
            repo.remove(f.id)
        }
    }

    // Switched off, so the scheduler doesn't try to fetch it meanwhile.
    private fun feed(name: String): Feed =
        repo.add("$base$name-${System.nanoTime()}.xml", name).also { repo.setEnabled(it.id, false) }

    /** [n] unread items, `g1` the newest; those in [saved] saved for later. */
    private fun items(feed: Feed, n: Int, saved: Set<String> = emptySet()) {
        repo.insertItems(feed.id, (1..n).map { FeedRepository.NewItem("g$it", "Item $it", null, null, null) })
        repo.items(feed.id, limit = 1000).filter { it.guid in saved }.forEach { repo.setSaved(it.id, true) }
    }

    private fun saved(feedId: Long) = repo.items(feedId, limit = 1000, savedOnly = true)

    /** A feed with nothing saved goes whole, as it always did. */
    @Test
    fun aFeedWithNothingSavedGoesWhole() {
        val f = feed("plain")
        items(f, 3)
        assertEquals(0, repo.remove(f.id))
        assertTrue(repo.all(withRemoved = true).none { it.id == f.id })
        assertEquals(0, repo.itemCount(f.id))
    }

    /** Removing keeps the saved items and deletes the rest; the feed is no subscription anywhere. */
    @Test
    fun removingKeepsTheSavedItemsOnly() {
        val f = feed("kept")
        items(f, 4, saved = setOf("g2", "g4"))
        repo.recordFetch(f.id, "ok", etag = "\"v1\"")
        assertEquals(2, repo.remove(f.id))

        assertEquals(listOf("g2", "g4"), saved(f.id).map { it.guid })
        assertEquals(2, repo.itemCount(f.id))
        // Not a subscription: not fetched, listed, exported or counted.
        assertNull(repo.byId(f.id))
        assertNull(repo.byUrl(f.url))
        assertTrue(repo.feeds().none { it.id == f.id })
        assertTrue(repo.all().none { it.id == f.id })
        assertFalse(f.url in repo.exportOpml())
        assertEquals("its unread saved items not counted", 0, repo.unreadCount(f.id))
        assertTrue(repo.items(unreadOnly = true, limit = 1000).none { it.feedId == f.id })
        assertTrue(repo.items(limit = 1000).none { it.feedId == f.id })
        assertTrue(repo.items(f.id, limit = 1000).isEmpty())
        assertTrue(repo.items(enabledOnly = true, limit = 1000).none { it.feedId == f.id })
        // Saved lists them, and the feed still names them.
        assertEquals(2, repo.items(savedOnly = true, limit = 1000).count { it.feedId == f.id })
        val info = repo.all(withRemoved = true).single { it.id == f.id }
        assertTrue(info.removed)
        assertEquals("kept", info.title)
        assertEquals(2, info.saved)
        // A fetch that was under way stores nothing, and records nothing.
        assertTrue(repo.insertItems(f.id, listOf(FeedRepository.NewItem("g9", "Item 9", null, null, null))).isEmpty())
        repo.recordFetch(f.id, "ok")
        assertEquals(2, repo.itemCount(f.id))
        assertNull(repo.all(withRemoved = true).single { it.id == f.id }.lastStatus)
    }

    /** A fetch that was under way when its feed was removed whole stores nothing, and doesn't fail for it. */
    @Test
    fun aFetchOfAFeedThatIsGoneStoresNothing() {
        val f = feed("under-way")
        repo.remove(f.id)
        assertTrue(repo.insertItems(f.id, listOf(FeedRepository.NewItem("g1", "Item 1", null, null, null))).isEmpty())
        assertEquals(0, repo.itemCount(f.id))
    }

    /** Unsaving a removed feed's item deletes it; the last one takes the feed with it. */
    @Test
    fun unsavingARemovedFeedsItemDeletesIt() {
        val f = feed("unsave")
        items(f, 3, saved = setOf("g1", "g2"))
        repo.remove(f.id)
        val (first, second) = saved(f.id)
        repo.setSaved(first.id, false)
        assertEquals(listOf(second.id), repo.items(f.id, limit = 1000, savedOnly = true).map { it.id })
        assertTrue(repo.all(withRemoved = true).any { it.id == f.id })
        repo.setSaved(second.id, false)
        assertEquals(0, repo.itemCount(f.id))
        assertTrue(repo.all(withRemoved = true).none { it.id == f.id })
    }

    /** Subscribing again brings the feed back with its saved items, fetched again in full, and no item twice. */
    @Test
    fun subscribingAgainBringsItBack() {
        val f = feed("again")
        items(f, 3, saved = setOf("g1"))
        repo.recordFetch(f.id, "ok", etag = "\"v1\"")
        repo.remove(f.id)

        val back = repo.add(f.url)
        assertEquals(f.id, back.id)
        assertTrue(back.enabled)
        assertNull("fetched again in full", back.etag)
        assertNull(back.lastFetch)
        assertEquals("kept", "again", back.title)
        repo.setEnabled(back.id, false)
        assertTrue(repo.all().any { it.id == f.id })
        assertTrue(f.url in repo.exportOpml())
        // The feed lists its items again: the saved one is not stored twice.
        repo.insertItems(f.id, (1..3).map { FeedRepository.NewItem("g$it", "Item $it", null, null, null) })
        val stored = repo.items(f.id, limit = 1000)
        assertEquals(listOf("g1", "g2", "g3"), stored.map { it.guid }.sorted())
        assertTrue(stored.single { it.guid == "g1" }.saved)
        // Adding it once more gives the same feed, as for any subscription.
        assertEquals(f.id, repo.add(f.url).id)
    }

    /**
     * A new subscription doesn't notify until its own switch is turned on, and a removed feed that
     * notified comes back as a new subscription does, not notifying.
     */
    @Test
    fun aNewSubscriptionDoesntNotify() {
        val f = feed("quiet")
        assertFalse(f.notify)
        assertFalse(repo.byId(f.id)!!.notify)
        repo.setNotify(f.id, true)
        assertTrue(repo.byId(f.id)!!.notify)

        items(f, 1, saved = setOf("g1"))
        repo.remove(f.id)
        val back = repo.add(f.url)
        repo.setEnabled(back.id, false)
        assertEquals(f.id, back.id)
        assertFalse(back.notify)
    }

    /**
     * Undo of a removal ([FeedRepository.take], [FeedRepository.restore]): the feed is as it was, its place among the others,
     * its login, its settings, and every item with what was read, saved or only logged. The next fetch finds none of them new.
     */
    @Test
    fun undoBringsAFeedBackAsItWas() {
        val f = repo.add("http://me:secret@127.0.0.1:9/feed-remove-test/undo-${System.nanoTime()}.xml", "undo", intervalMin = 120)
        try {
            val after = feed("after")
            repo.setEnabled(f.id, false)
            repo.setNotify(f.id, true)
            repo.changeTags(f.id, add = listOf("linux", "tech"))
            repo.setHistory(f.id, false)
            repo.insertItems(f.id, listOf(FeedRepository.NewItem("only-logged", "Only logged", null, null, null)))
            repo.setHistory(f.id, true)
            items(f, 4, saved = setOf("g2"))
            repo.items(f.id).first { it.guid == "g3" }.let { repo.markRead(it.id) }
            // History off with items still listed, as an older Kolahal left it: turning it off here would take them out.
            FeedDb.get(InstrumentationRegistry.getInstrumentation().targetContext).writableDatabase
                .execSQL("UPDATE feeds SET history = 0 WHERE id = ?", arrayOf<Any>(f.id))
            repo.recordFetch(f.id, "ok", etag = "\"v1\"", lastModified = "yesterday", icon = "https://example.com/icon.png")
            fun state() = Triple(repo.byId(f.id), repo.all().map { it.id }, repo.items(f.id, limit = 1000))
            val before = state()

            val gone = repo.take(f.id)!!
            assertEquals(1, gone.kept)
            assertNull(repo.byId(f.id))
            assertEquals(listOf("g2"), saved(f.id).map { it.guid })
            assertNull("removed already", repo.take(f.id))
            // What is left of it can go meanwhile, the row with the last saved item.
            repo.setSaved(saved(f.id).single().id, false)
            assertTrue(repo.all(withRemoved = true).none { it.id == f.id })

            repo.restore(gone)
            assertEquals(before, state())
            assertTrue(before.second.indexOf(f.id) < before.second.indexOf(after.id))
            assertFalse(repo.neverFetched(f.id))
            val listed = listOf("g1", "g2", "g3", "g4", "only-logged").map { FeedRepository.NewItem(it, it, null, null, null) }
            assertTrue(repo.insertItems(f.id, listed).isEmpty())
        } finally {
            repo.items(f.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
            repo.remove(f.id)
        }
    }

    /** Undo after the address was subscribed to again: one feed, the first one, with the post that came since, and what was read stays read. */
    @Test
    fun undoAfterSubscribingAgainLeavesOneFeed() {
        for (kept in listOf(emptySet<String>(), setOf("g1"))) {
            val f = feed("twice")
            items(f, 2, saved = kept)
            repo.markFeedRead(f.id)
            val gone = repo.take(f.id)!!
            val again = repo.add(f.url)
            repo.setEnabled(again.id, false)
            repo.insertItems(again.id, listOf("g0", "g1", "g2").map { FeedRepository.NewItem(it, it, null, null, null) })

            repo.restore(gone)
            assertEquals(f.id, repo.byUrl(f.url)!!.id)
            assertEquals("twice", repo.byUrl(f.url)!!.title)
            assertEquals(1, repo.all(withRemoved = true).count { it.url == f.url })
            val now = repo.items(f.id, limit = 1000)
            assertEquals(listOf("g0", "g1", "g2"), now.map { it.guid }.sorted())
            assertEquals(listOf("g0"), now.filter { !it.read }.map { it.guid })
            assertEquals(kept, now.filter { it.saved }.map { it.guid }.toSet())
        }
    }

    /** A feed moved to a removed feed's address takes its saved items. */
    @Test
    fun movingToARemovedFeedsAddressTakesItsSavedItems() {
        val gone = feed("gone")
        items(gone, 2, saved = setOf("g1", "g2"))
        repo.remove(gone.id)
        val f = feed("moved")
        items(f, 1)
        val moved = repo.setUrl(f.id, gone.url)
        assertEquals(f.id, moved.id)
        assertTrue(repo.all(withRemoved = true).none { it.id == gone.id })
        val stored = repo.items(f.id, limit = 1000)
        assertEquals(listOf("g1", "g2"), stored.map { it.guid }.sorted())
        // The item both had is saved here; the other came over, saved.
        assertTrue(stored.all { it.saved })
    }
}
