// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedLinkTest {
    private val base = "https://example.com/blog/feed.xml"

    @Test
    fun keepsAbsoluteHttpLinks() {
        assertEquals(
            "https://a.example/post?id=1",
            FeedFetcher.safeLink("https://a.example/post?id=1", base)
        )
        assertEquals("http://a.example/x", FeedFetcher.safeLink("  http://a.example/x \n", base))
        assertEquals("https://a.example/", FeedFetcher.safeLink("HTTPS://A.example/", base))
    }

    @Test
    fun resolvesRelativeLinksAgainstTheFeed() {
        assertEquals("https://example.com/blog/post-1", FeedFetcher.safeLink("post-1", base))
        assertEquals("https://example.com/p/2", FeedFetcher.safeLink("/p/2", base))
        assertEquals("https://other.example/x", FeedFetcher.safeLink("//other.example/x", base))
        assertEquals(
            "https://example.com/blog/feed.xml?page=2",
            FeedFetcher.safeLink("?page=2", base)
        )
    }

    /** A name and password in the address go to the server as a login; an address without them sends none. */
    @Test
    fun anAddressesLoginIsSent() {
        // "me:secret" and "me:p@ss:é", in base64.
        assertEquals("Basic bWU6c2VjcmV0", FeedFetcher.login("https://me:secret@example.com/feed"))
        assertEquals("Basic bWU6cEBzczrDqQ==", FeedFetcher.login("https://me:p%40ss%3A%C3%A9@example.com/feed"))
        assertNull(FeedFetcher.login(base))
    }

    /** They stay with the feed: an item's link is shared and copied. */
    @Test
    fun anAddressesLoginIsInNoLink() {
        val address = "https://me:secret@example.com/blog/feed.xml"
        assertEquals("https://example.com/p/2", FeedFetcher.safeLink("/p/2", address))
        assertEquals("https://example.com/blog/post-1", FeedFetcher.safeLink("post-1", address))
        assertEquals("https://example.com/blog/feed.xml?page=2", FeedFetcher.safeLink("?page=2", address))
    }

    @Test
    fun dropsNonHttpSchemes() {
        assertNull(FeedFetcher.safeLink("javascript:alert(1)", base))
        assertNull(FeedFetcher.safeLink("JavaScript:alert(1)", base))
        assertNull(FeedFetcher.safeLink("intent://scan/#Intent;scheme=zxing;end", base))
        assertNull(FeedFetcher.safeLink("file:///sdcard/x", base))
        assertNull(FeedFetcher.safeLink("content://com.example/x", base))
        assertNull(FeedFetcher.safeLink("mailto:a@b.c", base))
        assertNull(FeedFetcher.safeLink("data:text/html,<b>x</b>", base))
    }

    @Test
    fun dropsEmptyAndUnresolvable() {
        assertNull(FeedFetcher.safeLink(null, base))
        assertNull(FeedFetcher.safeLink("   ", base))
        assertNull(FeedFetcher.safeLink("relative", "not a url"))
        assertEquals("https://a.example/", FeedFetcher.safeLink("https://a.example/", "not a url"))
    }

    @Test
    fun notificationIdIsStablePerFeed() {
        // The same id on every run, so a feed's new notification replaces its last one; and after an update,
        // so the one posted before it is replaced too.
        assertEquals(-1278411429, FeedWorker.notificationId(7))
        assertNotEquals(FeedWorker.notificationId(7), FeedWorker.notificationId(8))
    }

    @Test
    fun schedulerPeriodHonorsTheMinimumInterval() {
        assertEquals(FeedScheduler.MIN_INTERVAL_MIN.toLong(), FeedScheduler.PERIOD_MIN)
    }
}
