// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.FeedFields.Picture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a feed's extra fields are read: dates, durations, authors, counts, pictures and icons. */
class FeedFieldsTest {
    /** RFC 822 as feeds write it, with its common variants, all to the same instant when they mean it. */
    @Test
    fun rfc822DatesInTheirCommonForms() {
        val at = 1796226999000L // Wed, 02 Dec 2026 15:56:39 UTC
        assertEquals(at, FeedFields.date("Wed, 02 Dec 2026 15:56:39 +0000"))
        assertEquals(at, FeedFields.date("Wed, 2 Dec 2026 15:56:39 GMT"))
        assertEquals(at, FeedFields.date("02 Dec 2026 15:56:39 UT"))
        assertEquals(at, FeedFields.date("Wednesday, 02 December 2026 15:56:39 Z"))
        assertEquals(at, FeedFields.date("  Wed,  02 Dec 2026   15:56:39 +00:00 "))
        assertEquals(at, FeedFields.date("Wed, 02 Dec 2026 10:56:39 EST"))
        assertEquals(at, FeedFields.date("Wed, 02 Dec 2026 10:56:39 -0500"))
        assertEquals(at, FeedFields.date("Wed, 02 Dec 2026 21:26:39 +0530"))
        // No seconds; no zone (UTC); a two-digit year.
        assertEquals(at - 39_000, FeedFields.date("Wed, 02 Dec 2026 15:56 +0000"))
        assertEquals(at, FeedFields.date("Wed, 02 Dec 2026 15:56:39"))
        assertEquals(915868800000L, FeedFields.date("Sat, 09 Jan 99 08:00:00 GMT"))
    }

    /** RFC 3339 and ISO 8601: a zone, an offset, fractions of a second, a space for the T, a day alone. */
    @Test
    fun isoDates() {
        assertEquals(1796226999000L, FeedFields.date("2026-12-02T15:56:39Z"))
        assertEquals(1796226999000L, FeedFields.date("2026-12-02T10:56:39-05:00"))
        assertEquals(1796226999000L, FeedFields.date("2026-12-02 15:56:39"))
        assertEquals(1796292000123L, FeedFields.date("2026-12-03T10:00:00.123456Z"))
        assertEquals(1796256000000L, FeedFields.date("2026-12-03"))
    }

    /** What isn't a date it can read is null, never a guess: the raw text stays with the item. */
    @Test
    fun anUnreadableDateIsNull() {
        for (raw in listOf(null, "", "yesterday", "Wed, 31 Feb 2026 10:00:00 GMT", "Wed, 02 Dec 2026 10:00:00 XYZ", "2026-13-01")) {
            assertNull(raw, FeedFields.date(raw))
        }
    }

    /** A title is cut, a long link is left out, and a long id becomes its hash, so two long ones stay two. */
    @Test
    fun longTextsAreNotKeptWhole() {
        assertEquals("One", FeedFields.title(" One\n"))
        assertEquals("a".repeat(500), FeedFields.title("a".repeat(500)))
        assertEquals("a".repeat(499) + "…", FeedFields.title("a".repeat(300_000)))
        val long = "https://example.com/?" + "a".repeat(3_000_000)
        assertNull(FeedFields.link(long))
        assertNull(FeedFields.link(null))
        assertEquals("https://example.com/1", FeedFields.link("https://example.com/1"))
        assertEquals("https://example.com/1", FeedFields.id("https://example.com/1"))
        assertEquals(64, FeedFields.id(long).length)
        assertEquals(FeedFields.id(long), FeedFields.id(long))
        assertTrue(FeedFields.id(long) != FeedFields.id(long + "b"))
    }

    @Test
    fun durationsInEveryForm() {
        assertEquals(1478L, FeedFields.duration("00:24:38"))
        assertEquals(3860L, FeedFields.duration("1:04:20"))
        assertEquals(1478L, FeedFields.duration("24:38"))
        assertEquals(3367L, FeedFields.duration("3367"))
        assertEquals(3367L, FeedFields.duration(" 3367.5 "))
        for (raw in listOf(null, "", "0", "abc", "1:2:3:4", "10:75", "-5")) assertNull(raw, FeedFields.duration(raw))
    }

    /** An author's name: an address's name in brackets, never the address. */
    @Test
    fun authorsAreNames() {
        assertEquals("Jane Doe", FeedFields.author("  Jane   Doe\n"))
        assertEquals("Example Media", FeedFields.author("show@example.com (Example Media)"))
        assertEquals("Jane Doe", FeedFields.author("Jane Doe <jane@example.com>"))
        assertNull(FeedFields.author("jane@example.com"))
        assertNull(FeedFields.author("   "))
        val long = FeedFields.author("a".repeat(200))!!
        assertEquals(80, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun counts() {
        assertEquals(68, FeedFields.count(" 68 "))
        assertEquals(0, FeedFields.count("0"))
        assertNull(FeedFields.count("-1"))
        assertNull(FeedFields.count("many"))
    }

    /** Hacker News's count is read only from the description hnrss.org writes, nowhere else. */
    @Test
    fun hackerNewsCommentsOnlyFromHackerNews() {
        val hn = "<p>Comments URL: <a href=\"https://news.ycombinator.com/item?id=1\">x</a></p>\n<p>Points: 63</p>\n<p># Comments: 17</p>"
        assertEquals(17, FeedFields.hackerNewsComments(hn))
        assertNull(FeedFields.hackerNewsComments("<p># Comments: 17</p>"))
        assertNull(FeedFields.hackerNewsComments("<p>Comments URL: <a href=\"https://news.ycombinator.com/item?id=1\">x</a></p>"))
    }

    /** A picture is usable over https only, not too long, and not declared tiny (an avatar, a tracking pixel). */
    @Test
    fun usablePictures() {
        assertEquals("https://example.com/a.jpg", FeedFields.usable(" https://example.com/a.jpg "))
        assertNull(FeedFields.usable("http://example.com/a.jpg"))
        assertNull(FeedFields.usable("data:image/png;base64,AAAA"))
        assertNull(FeedFields.usable("/relative.jpg"))
        assertNull(FeedFields.usable("https://example.com/" + "a".repeat(2000)))
        assertNull(FeedFields.usable("https://example.com/a.jpg", 30, 30))
        assertNull(FeedFields.usable("https://example.com/pixel.gif", 1, null))
        assertEquals("https://example.com/a.jpg", FeedFields.usable("https://example.com/a.jpg", 65, null))
    }

    /** The order: thumbnail, Media RSS picture, enclosure, iTunes image, HTML; of sizes, the smallest 200 wide or more. */
    @Test
    fun aPictureByOrderAndSize() {
        val sizes = listOf(
            Picture("https://p.example/140.jpg", 140),
            Picture("https://p.example/700.jpg", 700),
            Picture("https://p.example/460.jpg", 460),
        )
        assertEquals("https://p.example/460.jpg", FeedFields.picture(emptyList(), sizes, emptyList(), null, null))
        // None 200 wide: one of unknown size, else the largest.
        assertEquals(
            "https://p.example/unknown.jpg",
            FeedFields.picture(listOf(Picture("https://p.example/120.jpg", 120), Picture("https://p.example/unknown.jpg")), emptyList(), emptyList(), null, null),
        )
        assertEquals(
            "https://p.example/150.jpg",
            FeedFields.picture(listOf(Picture("https://p.example/120.jpg", 120), Picture("https://p.example/150.jpg", 150)), emptyList(), emptyList(), null, null),
        )
        val thumb = listOf(Picture("https://p.example/thumb.jpg", 500, 500))
        assertEquals("https://p.example/thumb.jpg", FeedFields.picture(thumb, sizes, listOf("https://p.example/e.jpg"), "https://p.example/i.jpg", Picture("https://p.example/h.jpg")))
        assertEquals("https://p.example/e.jpg", FeedFields.picture(emptyList(), emptyList(), listOf("http://p.example/no.jpg", "https://p.example/e.jpg"), "https://p.example/i.jpg", null))
        assertEquals("https://p.example/i.jpg", FeedFields.picture(emptyList(), emptyList(), emptyList(), "https://p.example/i.jpg", Picture("https://p.example/h.jpg")))
        assertEquals("https://p.example/h.jpg", FeedFields.picture(emptyList(), emptyList(), emptyList(), null, Picture("https://p.example/h.jpg")))
        // An avatar is no picture, and then nothing is.
        assertNull(FeedFields.picture(listOf(Picture("https://p.example/avatar.png", 30, 30)), emptyList(), emptyList(), null, Picture("https://p.example/px.gif", 1, 1)))
    }

    /** The first `<img>` in HTML, with its declared size and the entities WordPress writes in addresses. */
    @Test
    fun theFirstImageInHtml() {
        val html = """<p>Hi</p><figure><img alt="x" data-x="1" src="https://p.example/a.jpg?q=90&#038;strip=all" width="800"/></figure><img src='https://p.example/b.jpg'>"""
        assertEquals(Picture("https://p.example/a.jpg?q=90&strip=all", 800, null), FeedFields.firstImage(html))
        assertEquals(Picture("https://p.example/c.png?a=1&b=2", null, null), FeedFields.firstImage("<IMG SRC=\"https://p.example/c.png?a=1&amp;b=2\">"))
        assertNull(FeedFields.firstImage("<p>No picture</p><img alt=\"none\">"))
        // One without an address is passed over.
        assertEquals(
            Picture("https://p.example/a.jpg", null, 90),
            FeedFields.firstImage("<img alt='x'><img src=''><img src=https://p.example/a.jpg height=90>"),
        )
    }

    /** As much text as a feed's item keeps, all of it tags that never close: read once, not once for each tag. */
    @Test(timeout = 2_000)
    fun tagsThatNeverCloseAreReadOnce() {
        val open = "<img ".repeat(256 * 1024 / 5)
        assertNull(FeedFields.firstImage(open))
        assertNull(FeedFields.firstImage("$open>"))
    }

    /** An item without a title (a Mastodon post) takes its text's first sentence, or its first 80 characters cut at a word. */
    @Test
    fun aTitleFromTheSummary() {
        assertEquals("Version 4.3 is out!", FeedFields.titleFrom("Version 4.3 is out! Read the notes at the link."))
        assertEquals("Version 4.3 is out.", FeedFields.titleFrom("  Version 4.3   is out. More soon"))
        assertEquals("Just a short note", FeedFields.titleFrom("Just a short note"))
        // A dot inside a number or an address ends no sentence.
        assertEquals("See example.com/v4.3 for more", FeedFields.titleFrom("See example.com/v4.3 for more"))
        val long = "We spent the whole week moving the servers to a new building and the coffee machine came along with them"
        val title = FeedFields.titleFrom(long)!!
        assertEquals("We spent the whole week moving the servers to a new building and the coffee…", title)
        assertTrue(title.length <= 80)
        val word = "a".repeat(120)
        assertEquals("a".repeat(79) + "…", FeedFields.titleFrom(word))
        assertNull(FeedFields.titleFrom("   "))
        assertNull(FeedFields.titleFrom(null))
    }

    @Test
    fun picturesByTheirFileName() {
        assertTrue(FeedFields.looksLikePicture("https://i.example/master/5000.jpg?width=140&s=1"))
        assertTrue(FeedFields.looksLikePicture("https://i.example/a.WEBP"))
        assertFalse(FeedFields.looksLikePicture("https://example.com/v/video?version=3"))
        assertFalse(FeedFields.looksLikePicture("https://example.com/audio.mp3"))
        assertFalse(FeedFields.looksLikePicture(null))
    }

    /** A feed's icon: Atom's icon, a small square RSS image, podcast art, then the site's own favicon.ico. */
    @Test
    fun aFeedsIcon() {
        assertEquals("https://a.example/icon.png", FeedFields.icon("https://a.example/icon.png", Picture("https://a.example/rss.png", 60, 60), null, "https://a.example/"))
        assertEquals("https://a.example/rss.png", FeedFields.icon(null, Picture("https://a.example/rss.png", 32, 32), "https://a.example/art.jpg", "https://a.example/"))
        // A wordmark (2:1 or wider), an image of unknown size, or one too large is no icon.
        assertEquals("https://a.example/art.jpg", FeedFields.icon(null, Picture("https://a.example/wide.gif", 120, 60), "https://a.example/art.jpg", null))
        assertEquals("https://a.example/art.jpg", FeedFields.icon(null, Picture("https://a.example/unknown.png"), "https://a.example/art.jpg", null))
        assertEquals("https://a.example/art.jpg", FeedFields.icon(null, Picture("https://a.example/big.png", 512, 512), "https://a.example/art.jpg", null))
        // The site's own favicon.ico, over https, from the host of the feed's link: never a service's.
        assertEquals("https://www.bbc.co.uk/favicon.ico", FeedFields.icon(null, Picture("https://a.example/wide.gif", 120, 60), null, "https://www.bbc.co.uk/news"))
        assertEquals("https://news.example/favicon.ico", FeedFields.icon("http://news.example/plain.png", null, null, "http://news.example/"))
        assertNull(FeedFields.icon(null, null, null, null))
        assertNull(FeedFields.icon(null, null, null, "not a link"))
    }
}
