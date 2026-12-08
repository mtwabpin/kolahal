// LAST_UPDATED: [2026-12-08 Tue 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Searching items ([FeedRepository.items] and [FeedRepository.countItems] with words), as the Feeds
 * page does: every word in the title or the summary, in any order, ignoring case, within the same
 * filter and order as the list.
 */
@RunWith(AndroidJUnit4::class)
class FeedSearchTest {
    private val repo =
        FeedRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)

    /** Every test feed's address starts so; a port nothing listens on, so nothing is fetched. */
    private val base = "http://127.0.0.1:9/feed-search-test/"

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

    /** Items titled and summarized as given, the first the newest. */
    private fun items(feed: Feed, vararg titleAndSummary: Pair<String, String?>): List<FeedItem> =
        repo.insertItems(
            feed.id,
            titleAndSummary.mapIndexed { i, (t, s) -> FeedRepository.NewItem("g$i", t, null, null, s) },
        )

    private fun titles(feed: Feed, query: String, unreadOnly: Boolean = false, savedOnly: Boolean = false) =
        repo.items(feed.id, unreadOnly = unreadOnly, savedOnly = savedOnly, words = feedSearchWords(query)).map { it.title }

    @Test
    fun everyWordMustBeInTheTitleOrTheSummaryInAnyOrder() {
        val f = feed("words")
        items(
            f,
            "Rust 2.0 released" to "The compiler is faster",
            "A faster compiler" to "Rust news",
            "Rust only" to null,
            "Nothing here" to "Nor here",
        )
        assertEquals(listOf("Rust 2.0 released", "A faster compiler"), titles(f, "faster rust"))
        assertEquals(listOf("Rust 2.0 released", "A faster compiler", "Rust only"), titles(f, "RUST"))
        assertEquals(emptyList<String>(), titles(f, "rust missing"))
        assertEquals(2, repo.countItems(f.id, words = feedSearchWords("faster rust")))
        // No words: every item, as without a search.
        assertEquals(4, titles(f, "  ").size)
    }

    /** `%` and `_` are no wildcards: they match only themselves. */
    @Test
    fun wildcardsMatchOnlyThemselves() {
        val f = feed("wildcards")
        items(f, "Up 50% today" to null, "Up 500 today" to null, "snake_case names" to null, "snakeXcase names" to null)
        assertEquals(listOf("Up 50% today"), titles(f, "50%"))
        assertEquals(listOf("snake_case names"), titles(f, "snake_case"))
    }

    /** The search keeps the list's filter: Unread leaves out read items, Saved keeps the saved ones. */
    @Test
    fun theSearchStaysWithinTheFilter() {
        val f = feed("filter")
        val stored = items(f, "Kiwi read" to null, "Kiwi unread" to null, "Kiwi saved" to null)
        repo.markRead(stored.first { it.title == "Kiwi read" }.id)
        repo.setSaved(stored.first { it.title == "Kiwi saved" }.id, true)
        assertEquals(listOf("Kiwi unread", "Kiwi saved"), titles(f, "kiwi", unreadOnly = true))
        assertEquals(listOf("Kiwi saved"), titles(f, "kiwi", savedOnly = true))
        assertEquals(emptyList<String>(), titles(f, "read", savedOnly = true))
        assertEquals(1, repo.countItems(f.id, savedOnly = true, words = feedSearchWords("kiwi")))
        assertEquals(2, repo.countItems(f.id, unreadOnly = true, words = feedSearchWords("kiwi")))
    }
}
