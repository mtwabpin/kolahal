// LAST_UPDATED: [2026-12-24 Thu 11:58]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.productivity.TodoTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tags on feeds in the database ([FeedRepository.changeTags]): kept with the subscription, and what the items are read by. */
@RunWith(AndroidJUnit4::class)
class FeedTagsStoreTest {
    private val repo = FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    @After
    fun tearDown() {
        repo.all(withRemoved = true).filter { MARK in it.url }.forEach { f ->
            // Unsaved first, or removing would keep the saved items.
            repo.items(f.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
            repo.remove(f.id)
        }
    }

    /** A feed of the test's, switched off, so the scheduler doesn't fetch it from example.com, with [items] unread items. */
    private fun feed(name: String, items: Int = 0): Feed {
        val f = repo.add("https://example.com/$MARK-$name-${System.nanoTime()}.xml", name)
        repo.setEnabled(f.id, false)
        if (items > 0) repo.insertItems(f.id, (1..items).map { FeedRepository.NewItem("$name$it", "$name $it", null, null, null) })
        return f
    }

    private fun titles(items: List<FeedItem>) = items.map { it.title }.sorted()

    /** Added after those it has, each once; taken away; the same again writes nothing. */
    @Test
    fun aFeedKeepsItsTags() {
        val f = feed("alpha")
        assertEquals(emptyList<String>(), repo.byId(f.id)!!.tags)
        assertEquals(listOf("fttech", "ftlinux"), repo.changeTags(f.id, add = listOf("fttech", "ftlinux")))
        assertEquals(listOf("fttech", "ftlinux"), repo.byId(f.id)!!.tags)
        assertEquals(listOf("fttech", "ftlinux"), repo.all().single { it.id == f.id }.tags)
        val before = repo.version.value
        assertEquals(listOf("fttech", "ftlinux"), repo.changeTags(f.id, add = listOf("ftlinux"), remove = listOf("ftnone")))
        assertEquals("nothing written", before, repo.version.value)
        assertEquals(listOf("ftlinux", "ftnews"), repo.changeTags(f.id, add = listOf("ftnews"), remove = listOf("fttech")))
        assertTrue("the screens read again", repo.version.value > before)
        assertEquals(emptyList<String>(), repo.changeTags(f.id, remove = listOf("ftlinux", "ftnews")))
        assertEquals(emptyList<String>(), repo.byId(f.id)!!.tags)
        assertNull("no such feed", repo.changeTags(Long.MAX_VALUE, add = listOf("fttech")))
        assertEquals(TodoTags.MAX, repo.changeTags(f.id, add = (1..12).map { "ft$it" })!!.size)
    }

    /** Items and counts of one tag: those of every feed that has it, whole words only, with unread, saved and words besides. */
    @Test
    fun itemsAreReadByTag() {
        val a = feed("alpha", 2)
        val b = feed("bravo", 2)
        val c = feed("charlie", 1)
        repo.changeTags(a.id, add = listOf("ftother", "fttech"))
        repo.changeTags(b.id, add = listOf("fttech"))
        repo.changeTags(c.id, add = listOf("fttechno"))
        assertEquals(listOf("alpha 1", "alpha 2", "bravo 1", "bravo 2"), titles(repo.items(tag = "fttech")))
        assertEquals(listOf("alpha 1", "alpha 2"), titles(repo.items(tag = "ftother")))
        assertEquals(emptyList<String>(), titles(repo.items(tag = "ftgone")))
        assertEquals(4, repo.unreadCount(null, "fttech"))

        val read = repo.items(feedId = a.id).single { it.title == "alpha 1" }
        repo.markRead(read.id)
        repo.setSaved(read.id, true)
        assertEquals(listOf("alpha 2", "bravo 1", "bravo 2"), titles(repo.items(unreadOnly = true, tag = "fttech")))
        assertEquals(3, repo.unreadCount(null, "fttech"))
        assertEquals(listOf("alpha 1"), titles(repo.items(savedOnly = true, tag = "fttech")))
        assertEquals(listOf("alpha 1", "bravo 1"), titles(repo.items(words = listOf("1"), tag = "fttech")))
        assertEquals(2, repo.countItems(words = listOf("1"), tag = "fttech"))

        // Only the feeds that are on, as the Feeds window asks.
        assertEquals(emptyList<String>(), titles(repo.items(enabledOnly = true, tag = "fttech")))
        repo.setEnabled(b.id, true)
        assertEquals(listOf("bravo 1", "bravo 2"), titles(repo.items(enabledOnly = true, tag = "fttech")))
        repo.setEnabled(b.id, false)
    }

    /** A removed feed kept for its saved items is under no tag, and comes back as a new subscription: without any. */
    @Test
    fun aRemovedFeedHasNoTags() {
        val a = feed("alpha", 1)
        repo.changeTags(a.id, add = listOf("fttech"))
        repo.setSaved(repo.items(a.id).single().id, true)
        assertEquals(1, repo.remove(a.id))
        assertEquals(emptyList<String>(), titles(repo.items(savedOnly = true, tag = "fttech")))
        assertNull(repo.changeTags(a.id, add = listOf("ftnews")))
        val back = repo.add(a.url).also { repo.setEnabled(it.id, false) }
        assertEquals(a.id, back.id)
        assertEquals(emptyList<String>(), repo.byId(a.id)!!.tags)
    }

    /** An export gives an import its tags back; a feed there already keeps its own. */
    @Test
    fun opmlCarriesTheTags() {
        val a = feed("alpha")
        val b = feed("bravo")
        repo.changeTags(a.id, add = listOf("fttech", "ftnews"))
        repo.changeTags(b.id, add = listOf("ftold"))
        val exported = Opml.parse(repo.exportOpml()).filter { MARK in it.url }
        assertEquals(listOf(listOf("fttech", "ftnews"), listOf("ftold")), exported.map { it.tags })

        repo.remove(a.id)
        repo.changeTags(b.id, add = listOf("ftmine"), remove = listOf("ftold"))
        assertEquals(1, repo.importOpml(Opml.write(exported)))
        val back = repo.byUrl(a.url)!!.also { repo.setEnabled(it.id, false) }
        assertEquals(listOf("fttech", "ftnews"), back.tags)
        assertEquals(listOf("ftmine"), repo.byId(b.id)!!.tags)
    }

    private companion object {
        const val MARK = "kolahal-feed-tags-test"
    }
}
