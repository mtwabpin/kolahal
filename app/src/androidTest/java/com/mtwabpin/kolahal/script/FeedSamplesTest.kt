// LAST_UPDATED: [2026-12-25 Fri 01:54]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the parser reads from real feeds' shapes: pieces of feeds as sites publish them (BBC, the
 * Guardian, Ars Technica, The Verge, YouTube, GitHub, Hacker News, a podcast, Substack), with
 * made-up names, in the test's assets under `feeds/`.
 */
@RunWith(AndroidJUnit4::class)
class FeedSamplesTest {
    private fun sample(name: String): RssParser.Feed =
        InstrumentationRegistry.getInstrumentation().context.assets.open("feeds/$name").use {
            RssParser.parse(it.readBytes().toString(Charsets.UTF_8))
        }

    /** A Media RSS thumbnail; a wordmark logo is no icon, so the site's favicon.ico is. */
    @Test
    fun bbc() {
        val feed = sample("bbc.xml")
        assertEquals("BBC News", feed.title)
        assertEquals("https://www.bbc.co.uk/favicon.ico", feed.icon)
        val item = feed.items.first()
        assertEquals("https://ichef.bbci.co.uk/ace/standard/240/cpsprodpb/29e4/live/example-one.jpg", item.image)
        assertEquals("Thu, 03 Dec 2026 17:04:01 GMT", item.date)
        assertEquals(1796317441000L, item.published)
        assertNull(item.author)
        assertNull(item.comments)
        assertNull(item.duration)
        assertEquals(2, feed.items.size)
    }

    /** Media RSS pictures with no type, in three widths: the smallest at least 200 wide. */
    @Test
    fun guardian() {
        val feed = sample("guardian.xml")
        val item = feed.items.single()
        assertEquals(
            "https://i.guim.co.uk/img/media/0000example/0_0_5000_4000/master/5000.jpg?width=460&quality=85&auto=format&fit=max&s=bbbb",
            item.image,
        )
        assertEquals("Ada Okafor in Lagos", item.author)
        assertEquals(1796314395000L, item.published)
        assertEquals("https://www.theguardian.com/favicon.ico", feed.icon)
    }

    /** WordPress: the thumbnail over the larger picture, the author in spaces and CDATA, slash:comments, a small square logo. */
    @Test
    fun arsTechnica() {
        val feed = sample("ars.xml")
        val item = feed.items.single()
        assertEquals("https://cdn.arstechnica.net/wp-content/uploads/2026/12/example-500x500.jpg", item.image)
        assertEquals("Jordan Q. Lee", item.author)
        assertEquals(68, item.comments)
        assertEquals(1796310002000L, item.published)
        assertEquals("https://cdn.arstechnica.net/wp-content/uploads/2016/10/cropped-ars-logo-512_480-60x60.png", feed.icon)
        assertEquals("Ars Technica", feed.title)
    }

    /** Atom: the picture only in the HTML, the author's name, Atom threading's count and the feed's icon. */
    @Test
    fun theVerge() {
        val feed = sample("verge.xml")
        val item = feed.items.single()
        assertEquals("A new studio will build the next big space shooter", item.title)
        assertEquals(
            "https://platform.theverge.com/wp-content/uploads/sites/2/2026/12/example-shot.jpg?quality=90&strip=all&crop=0,0,100,100",
            item.image,
        )
        assertEquals("Riley Moss", item.author)
        assertEquals(12, item.comments)
        // Its <published>, not its <updated>.
        assertEquals("2026-12-03T12:05:00-05:00", item.date)
        assertEquals(1796317500000L, item.published)
        assertEquals("https://www.theverge.com/news/1000001/new-studio-space-shooter", item.link)
        assertEquals(
            "https://platform.theverge.com/wp-content/uploads/sites/2/2025/01/verge-rss-large_80b47e.png?w=150&h=150&crop=1",
            feed.icon,
        )
    }

    /** RSS without a <link>: a guid that is the item's address is what opens; one that says it isn't, or is only a name, isn't. */
    @Test
    fun aGuidThatIsTheAddress() {
        fun link(item: String) = RssParser.parse(
            "<rss version=\"2.0\"><channel><title>T</title><item><title>P</title>$item</item></channel></rss>"
        ).items.single().link
        assertEquals("https://example.com/1", link("<guid>https://example.com/1</guid>"))
        assertEquals("https://example.com/1", link("<guid isPermaLink=\"true\">https://example.com/1</guid>"))
        assertNull(link("<guid isPermaLink=\"false\">https://example.com/1</guid>"))
        assertNull(link("<guid>post-1</guid>"))
        assertEquals("https://example.com/a", link("<guid>https://example.com/1</guid><link>https://example.com/a</link>"))
    }

    /** A podcast's episode without a page opens its file; its page comes first, and a picture is no file. */
    @Test
    fun anEpisodeWithOnlyItsFile() {
        fun item(item: String) = RssParser.parse(
            "<rss version=\"2.0\"><channel><title>T</title><item>$item</item></channel></rss>"
        ).items.single()
        val file = "<enclosure url=\"https://example.com/1.mp3\" type=\"audio/mpeg\" length=\"9\"/>"
        val episode = item("<title>P</title><guid isPermaLink=\"false\">e1</guid>$file")
        assertEquals("https://example.com/1.mp3", episode.link)
        assertEquals("e1", episode.id)
        // Without a guid it stays known by its title.
        assertEquals("P", item("<title>P</title>$file").id)
        assertEquals("https://example.com/1", item("<title>P</title>$file<link>https://example.com/1</link>").link)
        assertNull(item("<title>P</title><enclosure url=\"https://example.com/1.jpg\" type=\"image/jpeg\"/>").link)
        val entry = RssParser.parse(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>T</title><entry><title>P</title><id>e1</id>" +
                    "<link rel=\"enclosure\" type=\"audio/mpeg\" href=\"https://example.com/1.mp3\"/></entry></feed>"
        ).items.single()
        assertEquals("https://example.com/1.mp3", entry.link)
    }

    /** Atom: when an entry was published, whichever of the two dates comes first; when it changed, without the other. */
    @Test
    fun anEntrysDateIsWhenItWasPublished() {
        fun date(dates: String) = RssParser.parse(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>T</title><entry><title>P</title>$dates</entry></feed>"
        ).items.single().date
        val published = "<published>2026-12-01T10:00:00Z</published>"
        val updated = "<updated>2026-12-03T10:00:00Z</updated>"
        assertEquals("2026-12-01T10:00:00Z", date(updated + published))
        assertEquals("2026-12-01T10:00:00Z", date(published + updated))
        assertEquals("2026-12-03T10:00:00Z", date(updated))
    }

    /** YouTube: the thumbnail in a media group, not the video; the channel as the author. */
    @Test
    fun youTube() {
        val feed = sample("youtube.xml")
        val item = feed.items.single()
        assertEquals("https://i2.ytimg.com/vi/EXAMPLE0001/hqdefault.jpg", item.image)
        assertEquals("Workbench Labs", item.author)
        assertEquals(1796133619000L, item.published)
        assertNull(item.duration)
        assertEquals("https://www.youtube.com/favicon.ico", feed.icon)
    }

    /** GitHub's thumbnail is a 30 px avatar: no picture. */
    @Test
    fun gitHubAvatarsAreNoPicture() {
        val feed = sample("github.xml")
        val item = feed.items.single()
        assertNull(item.image)
        assertEquals("example-bot", item.author)
        assertEquals("https://github.com/favicon.ico", feed.icon)
    }

    /** Hacker News writes the comment count in the description, 0 included. */
    @Test
    fun hackerNews() {
        val feed = sample("hn.xml")
        assertEquals(listOf(17, 0), feed.items.map { it.comments })
        assertEquals(listOf("quietkettle", "bluefinch"), feed.items.map { it.author })
        assertEquals(listOf(null, null), feed.items.map { it.image })
        assertEquals(1796315864000L, feed.items.first().published)
        assertEquals("https://news.ycombinator.com/favicon.ico", feed.icon)
    }

    /**
     * A podcast: durations as a clock and as seconds; the episode's thumbnail, else its iTunes art;
     * iTunes' author before an RSS author's address; the show's art as the icon.
     */
    @Test
    fun aPodcast() {
        val feed = sample("podcast.xml")
        val (first, second) = feed.items
        assertEquals(1478L, first.duration)
        assertEquals("https://image.simplecastcdn.com/images/example/episode-312.jpg", first.image)
        assertEquals("Jordan Lee", first.author)
        assertEquals(1796294700000L, first.published)
        assertEquals(3367L, second.duration)
        assertEquals("https://image.simplecastcdn.com/images/example/3000x3000/episode-311.jpg?aid=rss_feed", second.image)
        assertEquals("Example Media", second.author)
        assertEquals(1796208300000L, second.published)
        assertEquals("https://image.simplecastcdn.com/images/example/3000x3000/signal-path-album-art.jpg?aid=rss_feed", feed.icon)
    }

    /** Substack: the enclosure that is a picture, before the first picture in the post. */
    @Test
    fun substack() {
        val feed = sample("substack.xml")
        val item = feed.items.single()
        assertEquals("https://substack-post-media.s3.amazonaws.com/public/images/00000000-example_2183x1436.jpeg", item.image)
        assertEquals("Jane Doe", item.author)
        assertEquals(1796275949000L, item.published)
        assertEquals("https://bitsandbytes.example.com/favicon.ico", feed.icon)
    }

    /** Extensions are found by their namespace's address: another prefix works, and an undeclared usual one too. */
    @Test
    fun namespacesByAddressNotPrefix() {
        val renamed = RssParser.parse(
            """<rss xmlns:m="http://search.yahoo.com/mrss/" xmlns:who="http://purl.org/dc/elements/1.1/" xmlns:media="urn:not-media"><channel>
               <item><title>One</title><link>https://example.com/1</link><who:creator>Jane Doe</who:creator>
               <media:thumbnail url="https://p.example/wrong.jpg" width="300"/>
               <m:thumbnail url="https://p.example/right.jpg" width="300"/></item></channel></rss>""",
        ).items.single()
        assertEquals("https://p.example/right.jpg", renamed.image)
        assertEquals("Jane Doe", renamed.author)

        val undeclared = RssParser.parse(
            """<rss><channel><item><title>Two</title><link>https://example.com/2</link><dc:creator>Sam Rivera</dc:creator>
               <itunes:duration>12:00</itunes:duration><slash:comments>4</slash:comments></item></channel></rss>""",
        ).items.single()
        assertEquals("Sam Rivera", undeclared.author)
        assertEquals(720L, undeclared.duration)
        assertEquals(4, undeclared.comments)
    }

    /** A Mastodon post has no title: its text's first sentence stands in, not its link. With no text either, the link. */
    @Test
    fun anItemWithoutATitleTakesItsTextsStart() {
        val items = RssParser.parse(
            """<rss version="2.0"><channel><title>Example</title>
               <item><guid isPermaLink="true">https://social.example/@news/1</guid><link>https://social.example/@news/1</link>
               <description>&lt;p&gt;Version 4.3 is out! Read the notes at the link.&lt;/p&gt;</description></item>
               <item><link>https://social.example/@news/2</link></item></channel></rss>""",
        ).items
        assertEquals("Version 4.3 is out!", items[0].title)
        assertEquals("https://social.example/@news/1", items[0].id)
        assertEquals("https://social.example/@news/2", items[1].title)
    }

    /** Pictures over plain http are not kept; an item without anything extra reads as before. */
    @Test
    fun plainHttpPicturesAreDropped() {
        val item = RssParser.parse(
            """<rss xmlns:media="http://search.yahoo.com/mrss/"><channel><item><title>T</title><link>https://example.com/t</link>
               <pubDate>not a date</pubDate><media:thumbnail url="http://p.example/t.jpg" width="300"/></item></channel></rss>""",
        ).items.single()
        assertNull(item.image)
        assertEquals("not a date", item.date)
        assertNull(item.published)
    }

    /** An item's summary is kept to 1,000 characters, for the feed page's preview. */
    @Test
    fun aLongSummaryIsKeptTo1000Characters() {
        val text = (1..400).joinToString(" ") { "w$it" }
        val feed = RssParser.parse(
            "<rss><channel><title>T</title><item><title>One</title><guid>g1</guid>" +
                    "<description>$text</description></item></channel></rss>"
        )
        val summary = feed.items.single().summary!!
        assertEquals(1000, summary.length)
        assertEquals(text.take(999) + "…", summary)
        // A script gets it cut to 280, at most: a space at the cut goes.
        val short = feed.items.single().toMap()["summary"] as String
        assertTrue(short, short.length in RssParser.SHORT_SUMMARY_MAX - 1..RssParser.SHORT_SUMMARY_MAX && short.endsWith("…"))
    }
}
