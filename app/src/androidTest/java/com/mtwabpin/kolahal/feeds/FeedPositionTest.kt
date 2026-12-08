// LAST_UPDATED: [2026-12-08 Tue 10:48]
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
 * The order of the feeds ([FeedRepository.move]): every list of feeds follows it, a new feed goes
 * last, and removing one leaves the others' order. The phone's own feeds keep their order among
 * themselves whatever the test's do.
 */
@RunWith(AndroidJUnit4::class)
class FeedPositionTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    /** The phone's own feeds, in their order, before the test. */
    private val others = theirs()

    @After
    fun tearDown() {
        repo.all(withRemoved = true).filter { MARK in it.url }.forEach { f ->
            // Unsaved first, or removing would keep the saved items.
            repo.items(f.id, limit = 1000, savedOnly = true).forEach { repo.setSaved(it.id, false) }
            repo.remove(f.id)
        }
        assertEquals("the phone's own feeds keep their order", others, theirs())
    }

    /** A feed of the test's, switched off, so the scheduler doesn't fetch it from example.com. */
    private fun feed(name: String): Feed =
        repo.add("https://example.com/$MARK-$name-${System.nanoTime()}.xml", name)
            .also { repo.setEnabled(it.id, false) }

    /** The test's feeds' ids, in the order [FeedRepository.all] lists them. */
    private fun mine(): List<Long> = repo.all().filter { MARK in it.url }.map { it.id }

    private fun theirs(): List<Long> = repo.all().filter { MARK !in it.url }.map { it.id }

    /** Where feed [id] is listed among every feed. */
    private fun indexOf(id: Long) = repo.all().indexOfFirst { it.id == id }

    @Test
    fun aNewFeedGoesLast() {
        val a = feed("alpha")
        val b = feed("bravo")
        val c = feed("charlie")
        assertEquals(listOf(a.id, b.id, c.id), mine())
        assertEquals(c.id, repo.all().last().id)
        assertEquals(c.id, repo.feeds().last().id)
        // Adding one already subscribed leaves it where it is.
        repo.add(a.url)
        assertEquals(listOf(a.id, b.id, c.id), mine())
    }

    /** A move changes the order of every list: the counts', the raw rows', and the OPML export's. */
    @Test
    fun aMoveChangesTheOrderEverywhere() {
        val a = feed("alpha")
        val b = feed("bravo")
        val c = feed("charlie")
        val before = repo.version.value
        assertTrue(repo.move(c.id, indexOf(a.id)))
        assertTrue("the screens read again", repo.version.value > before)
        assertEquals(listOf(c.id, a.id, b.id), mine())
        assertEquals(listOf(c.id, a.id, b.id), repo.feeds().filter { MARK in it.url }.map { it.id })
        val exported = Opml.parse(repo.exportOpml()).map { it.url }.filter { MARK in it }
        assertEquals(listOf(c.url, a.url, b.url), exported)

        // Down: to the place of the one after it.
        assertTrue(repo.move(c.id, indexOf(a.id)))
        assertEquals(listOf(a.id, c.id, b.id), mine())
        // Past the end: last.
        assertTrue(repo.move(a.id, 10_000))
        assertEquals(listOf(c.id, b.id, a.id), mine())
        assertEquals(a.id, repo.all().last().id)
        // Before the start: first.
        assertTrue(repo.move(b.id, -3))
        assertEquals(b.id, repo.all().first().id)
        assertEquals(listOf(b.id, c.id, a.id), mine())
    }

    /** A move to where the feed is already, or of a feed that isn't subscribed, changes nothing. */
    @Test
    fun aMoveThatChangesNothing() {
        val a = feed("alpha")
        feed("bravo")
        val order = mine()
        val before = repo.version.value
        assertFalse(repo.move(a.id, indexOf(a.id)))
        assertFalse(repo.move(Long.MAX_VALUE, 0))
        assertEquals(before, repo.version.value)
        assertEquals(order, mine())
    }

    /** Removing a feed leaves the others in their order; one added after goes last. */
    @Test
    fun removingAFeedKeepsTheOthersOrder() {
        val a = feed("alpha")
        val b = feed("bravo")
        val c = feed("charlie")
        val d = feed("delta")
        repo.move(d.id, indexOf(a.id))
        assertEquals(listOf(d.id, a.id, b.id, c.id), mine())
        repo.remove(b.id)
        assertEquals(listOf(d.id, a.id, c.id), mine())
        val e = feed("echo")
        assertEquals(listOf(d.id, a.id, c.id, e.id), mine())
        assertTrue(repo.move(e.id, indexOf(a.id)))
        assertEquals(listOf(d.id, e.id, a.id, c.id), mine())
    }

    /** A feed removed with a saved item and subscribed to again is a new subscription: last. */
    @Test
    fun aFeedThatComesBackGoesLast() {
        val a = feed("alpha")
        val b = feed("bravo")
        repo.insertItems(a.id, listOf(FeedRepository.NewItem("p1", "Kept", null, null, null)))
        repo.setSaved(repo.items(a.id).single().id, true)
        assertEquals(1, repo.remove(a.id))
        assertEquals(listOf(b.id), mine())
        val back = repo.add(a.url).also { repo.setEnabled(it.id, false) }
        assertEquals(a.id, back.id)
        assertEquals(listOf(b.id, a.id), mine())
    }

    /** The feeds of an OPML file come last, in the file's order. */
    @Test
    fun importedFeedsComeLastInTheFilesOrder() {
        val a = feed("alpha")
        val urls = listOf("zulu", "mike", "kilo").map { "https://example.com/$MARK-opml-$it-${System.nanoTime()}.xml" }
        val added = repo.importOpml(Opml.write(urls.map { Opml.Entry(null, it) }))
        assertEquals(3, added)
        repo.all().filter { it.url in urls }.forEach { repo.setEnabled(it.id, false) }
        assertEquals(listOf(a.url) + urls, repo.all().filter { MARK in it.url }.map { it.url })
        assertEquals(urls.last(), repo.all().last().url)
    }

    companion object {
        const val MARK = "kolahal-feed-position-test"
    }
}
